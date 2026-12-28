'use strict';
/*
 * مستندات الحمولات والشحنات: فاتورة البضاعة، البيان الجمركي، بوليصة الشحن… كل مستند ملف PDF أو صورة، مع رقمه وتاريخه إن كُتبا.
 *
 * صاحب المستند لا يتغير: حمولة المستودع برقمها أينما كانت (ship = WH)، فتبقى مستنداتها معها حين تُحمَّل في شحنة وحين تعود منها؛
 * والحمولة التي كُتبت في الشحنة مباشرة برقم الشحنة ورقمها؛ ومستند الشحنة كلها برقم الشحنة وcid فارغ.
 * الواجهة تسأل دائماً بالمكان كما تراه (رقم الشحنة والحمولة، أو WH)، وowner تعرف صاحبه.
 *
 * داخلية: في الفواتير أسعار، فلا تصل إلى بوابة العميل ولا إلى من ليس معه إلا «تسجيل التسليم». القاعدة هنا لا في الواجهة وحدها.
 */
const MIME = /^(application\/pdf|image\/jpeg|image\/png)$/, EXT = { 'application/pdf': '.pdf', 'image/jpeg': '.jpg', 'image/png': '.png' };
const KINDS = ['inv', 'dec', 'pl', 'bl', 'coo', 'oth'];   // الترتيب نفسه في الموقع والتطبيق
const PART = 4200000, PARTS = 5, MAX = 15000000, LIMIT = 40;   // الطلب إلى Vercel والرد منه لا يتجاوزان 4.5 ميغابايت، فالملف الكبير يصل ويعود على أجزاء
const TYPE = { err: 'ملف غير مدعوم (PDF أو صورة فقط)' }, BIG = { err: 'الملف أكبر من 15 ميغابايت' }, GONE = { err: 'المستند غير موجود' }, NO = { err: 'لا تملك صلاحية هذه العملية' }, BAD = { err: 'بيانات ناقصة' };
const txt = (v, n) => String(v == null ? '' : v).trim().slice(0, n), day = v => /^\d{4}-\d{2}-\d{2}$/.test(String(v || '')) ? String(v) : '';
const kinds = l => KINDS.filter(k => (Array.isArray(l) ? l : String(l || '').split(',')).includes(k));
/** محتوى الملف يطابق نوعه المعلن */
function looks(b64, mime) {
  const b = Buffer.from(b64.slice(0, 1400), 'base64'); if (b.length < 8) return false;
  return mime === 'application/pdf' ? b.includes('%PDF-') : mime === 'image/png' ? b.readUInt32BE(0) === 0x89504e47 : b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff;
}

/** can: فحص الصلاحية. files: مخزن الملفات (Blob، أو لا شيء فتبقى في القاعدة) */
module.exports = function makeDocs({ sql, can, files, logErr }) {
  const COLS = 'id,ship,cid,kind,title,no,date,name,mime,parts,size,who,ts';
  const view = (r, cid) => ({ id: r.id, cid, k: r.kind, t: r.title, no: r.no, date: r.date, name: r.name, mime: r.mime, parts: r.parts, size: r.size, by: r.who, ts: r.ts });
  const office = au => can(au, 'ship') || can(au, 'inv') || can(au, 'cost');
  const reads = (au, o) => office(au) || (o.ship === 'WH' && can(au, 'wh'));
  const writes = (au, o) => can(au, 'ship') || (o.ship === 'WH' && can(au, 'wh'));   // موظف المستودع: حمولات المستودع، ولو حُمّلت في شحنة

  async function owner(ship, cid) {
    if (ship === 'WH') {
      const w = cid && (await sql("SELECT 1 FROM kv WHERE k='pst_wh' AND id=$1 AND coalesce(del,false)=false", [cid]))[0];
      return w ? { ship, cid } : { err: 'حمولة المستودع غير موجودة — احفظها أولاً' };
    }
    const sh = (await sql('SELECT data FROM shipments WHERE code=$1', [ship]))[0]; if (!sh) return { err: 'الشحنة غير موجودة' };
    if (!cid) return { ship, cid: '' };
    const c = (sh.data.cons || []).find(x => x.id === cid); if (!c) return { err: 'الحمولة غير موجودة — احفظ الشحنة أولاً' };
    return c.wid ? { ship: 'WH', cid: String(c.wid) } : { ship, cid };
  }
  const rowOf = async id => (await sql('SELECT ' + COLS + ',ready FROM ship_docs WHERE id=$1', [txt(id, 44)]))[0];

  /** حذف نهائي للمستندات وملفاتها. where على ship وcid */
  async function drop(where, p) {
    const f = await sql('SELECT blob FROM ship_docf WHERE blob IS NOT NULL AND doc IN (SELECT id FROM ship_docs WHERE ' + where + ')', p);
    await sql('DELETE FROM ship_docf WHERE doc IN (SELECT id FROM ship_docs WHERE ' + where + ')', p);
    await sql('DELETE FROM ship_docs WHERE ' + where, p);
    await files.del(f.map(r => r.blob));
  }
  const dropAt = async (where, p) => { await drop(where, p); await sql('DELETE FROM ship_need WHERE ' + where, p); };

  /** حمولة حُذف سجلها من المستودع وليست في أي شحنة لا يبقى لمستنداتها صاحب */
  async function unload(id) {
    const w = (await sql("SELECT del FROM kv WHERE k='pst_wh' AND id=$1", [id]))[0]; if (!w || !w.del) return;
    if (!(await sql("SELECT 1 FROM shipments WHERE data->'cons' @> $1::jsonb LIMIT 1", [JSON.stringify([{ wid: id }])])).length) await dropAt("ship='WH' AND cid=$1", [id]);
  }

  /** يحفظ جزءاً من الملف، ويظهر المستند حين تكتمل أجزاؤه. إعادة إرسال الجزء نفسه لا تكرر شيئاً */
  async function store(r, n, b64) {
    if (!MIME.test(r.mime) || !/^[A-Za-z0-9+/]+=*$/.test(b64) || (n === 0 && !looks(b64, r.mime))) return TYPE;
    if (b64.length > PART || r.parts > PARTS || r.size > MAX) return BIG;
    if (r.parts < 1 || n < 0 || n >= r.parts) return BAD;
    await sql('INSERT INTO ship_docs(' + COLS + ',upd,ready) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,false) ON CONFLICT(id) DO NOTHING', [r.id, r.ship, r.cid, r.kind, r.title, r.no, r.date, r.name, r.mime, r.parts, 0, r.who, r.ts, Date.now()]);
    const path = 'docs/' + r.id + (r.parts > 1 ? '-' + n : '') + EXT[r.mime], inBlob = await files.put(path, b64, r.parts > 1 ? 'application/octet-stream' : r.mime);
    await sql('INSERT INTO ship_docf(doc,n,size,b64,blob) VALUES($1,$2,$3,$4,$5) ON CONFLICT(doc,n) DO UPDATE SET size=excluded.size,b64=excluded.b64,blob=excluded.blob', [r.id, n, Buffer.byteLength(b64, 'base64'), inBlob ? null : b64, inBlob ? path : null]);
    const got = (await sql('SELECT count(*)::int AS n, coalesce(sum(size),0)::int AS size FROM ship_docf WHERE doc=$1', [r.id]))[0];
    if (got.size > MAX) { await drop('id=$1', [r.id]); return BIG; }
    if (got.n < r.parts) return { ok: 1, left: r.parts - got.n };
    await sql('UPDATE ship_docs SET ready=true,size=$2,upd=$3 WHERE id=$1', [r.id, got.size, Date.now()]);
    return { ok: 1, done: await rowOf(r.id) };
  }

  async function api(q, au) {
    const a = q.a, ship = txt(q.ship, 40), cid = txt(q.cid, 60), now = Date.now(), me = au.name || au.user || '';
    if (a === 'dclist') {   // مستندات الشحنة وحمولاتها، أو حمولات المستودع كلها (WH) أو واحدة منها (cid)، وما حُدّد مطلوباً لكل منها
      const at = new Map(); let loads = null;
      if (ship !== 'WH') {
        const sh = (await sql('SELECT data FROM shipments WHERE code=$1', [ship]))[0]; if (!sh) return { items: [], need: [] };
        at.set(ship + '|', ''); (sh.data.cons || []).forEach(c => at.set(c.wid ? 'WH|' + c.wid : ship + '|' + c.id, c.id));
        loads = (sh.data.cons || []).filter(c => c.wid).map(c => String(c.wid));
      }
      const where = "(ship=$1 OR (ship='WH' AND cid=ANY($2::text[])))", p = ship === 'WH' && cid ? ['', [cid]] : [ship, loads || []], cidOf = r => ship === 'WH' ? r.cid : at.get(r.ship + '|' + r.cid), mine = r => cidOf(r) !== undefined && reads(au, r);
      return {
        items: (await sql('SELECT ' + COLS + ' FROM ship_docs WHERE ready AND ' + where + ' ORDER BY ts', p)).filter(mine).map(r => view(r, cidOf(r))),
        need: (await sql('SELECT ship,cid,kinds FROM ship_need WHERE ' + where, p)).filter(mine).map(r => ({ cid: cidOf(r), k: kinds(r.kinds) })).filter(x => x.k.length)
      };
    }
    if (a === 'dcmiss') {   // ما حُدّد مطلوباً ولم يُضف بعد، بمكانه الآن
      const need = (await sql('SELECT ship,cid,kinds FROM ship_need')).filter(r => reads(au, r)); if (!need.length) return { items: [] };
      const have = new Set((await sql('SELECT DISTINCT ship,cid,kind FROM ship_docs WHERE ready')).map(r => r.ship + '|' + r.cid + '|' + r.kind)), at = {};
      const lack = need.map(r => ({ ship: r.ship, cid: r.cid, k: kinds(r.kinds).filter(k => !have.has(r.ship + '|' + r.cid + '|' + k)) })).filter(r => r.k.length);
      if (lack.some(r => r.ship === 'WH')) (await sql('SELECT code,data FROM shipments')).forEach(s => (s.data.cons || []).forEach(c => { if (c.wid) at[c.wid] = { ship: s.code, cid: c.id }; }));
      return { items: lack.map(r => r.ship === 'WH' && at[r.cid] ? Object.assign(r, at[r.cid]) : r) };
    }
    if (a === 'dcget') {
      const r = await rowOf(q.id); if (!r || !r.ready || !(reads(au, r) || can(au, 'backup'))) return GONE;
      const n = Math.trunc(+q.n) || 0, f = (await sql('SELECT b64,blob FROM ship_docf WHERE doc=$1 AND n=$2', [r.id, n]))[0]; if (!f) return GONE;
      return { name: r.name, mime: r.mime, size: r.size, parts: r.parts, n, d: f.blob ? await files.get(f.blob) : f.b64 };
    }
    if (a === 'dcadd') {   // id يختاره الجهاز، فإعادة المحاولة بعد انقطاع الرد لا تضيف المستند مرتين
      const id = txt(q.id, 44); if (!/^DC-[A-Za-z0-9-]{6,40}$/.test(id) || !KINDS.includes(q.k)) return BAD;
      const o = await owner(ship, cid); if (o.err) return o; if (!writes(au, o)) return NO;
      const parts = Math.trunc(+q.parts) || 1; let was = await rowOf(id);
      if (was && (was.ship !== o.ship || was.cid !== o.cid)) return BAD;
      if (was && was.ready) return { ok: 1, item: view(was, cid) };
      if (was && was.parts !== parts) { await drop('id=$1', [id]); was = null; }
      if (!was) {
        await drop('ready=false AND upd<$1', [now - 864e5]);   // ملف انقطع رفعه ولم يُستأنف
        if ((await sql('SELECT count(*)::int AS n FROM ship_docs WHERE ship=$1 AND cid=$2', [o.ship, o.cid]))[0].n >= LIMIT) return { err: 'بلغت الحد الأقصى للمستندات (' + LIMIT + ')' };
      }
      const r = was || { id, ship: o.ship, cid: o.cid, kind: q.k, title: txt(q.t, 80), no: txt(q.no, 60), date: day(q.date), name: txt(q.name, 120), mime: txt(q.mime, 60), parts, size: +q.size || 0, who: me, ts: now };
      const x = await store(r, Math.trunc(+q.n) || 0, String(q.d || ''));
      return x.done ? { ok: 1, item: view(x.done, cid) } : x;
    }
    if (a === 'dcset' || a === 'dcdel') {
      const r = await rowOf(q.id); if (!r) return a === 'dcdel' ? { ok: 1 } : GONE;
      if (!writes(au, r)) return NO;
      if (a === 'dcdel') { await drop('id=$1', [r.id]); return { ok: 1 }; }
      if (!KINDS.includes(q.k)) return BAD;
      await sql('UPDATE ship_docs SET kind=$2,title=$3,no=$4,date=$5,upd=$6 WHERE id=$1', [r.id, q.k, txt(q.t, 80), txt(q.no, 60), day(q.date), now]);
      return { ok: 1, item: view(await rowOf(r.id), cid) };
    }
    if (a === 'dcneed') {   // المستندات المطلوبة من هذه الحمولة أو الشحنة
      const o = await owner(ship, cid); if (o.err) return o; if (!writes(au, o)) return NO;
      const k = kinds(q.k);
      if (k.length) await sql('INSERT INTO ship_need(ship,cid,kinds,who,ts) VALUES($1,$2,$3,$4,$5) ON CONFLICT(ship,cid) DO UPDATE SET kinds=excluded.kinds,who=excluded.who,ts=excluded.ts', [o.ship, o.cid, k.join(), me, now]);
      else await sql('DELETE FROM ship_need WHERE ship=$1 AND cid=$2', [o.ship, o.cid]);
      return { ok: 1, k };
    }
    if (a === 'dcall') {   // للنسخة الاحتياطية: كل المستندات بأصحابها، ومحتوى كل منها يُطلب بـ dcget
      return { items: (await sql('SELECT ' + COLS + ' FROM ship_docs WHERE ready ORDER BY ts')).map(r => Object.assign(view(r, r.cid), { ship: r.ship })), need: (await sql('SELECT ship,cid,kinds FROM ship_need')).map(r => ({ ship: r.ship, cid: r.cid, k: kinds(r.kinds) })) };
    }
    if (a === 'dcback') {   // الاستعادة منها تضيف ما ينقص فقط: مستند أُضيف بعد النسخة لا يُحذف بها
      let need = 0, has = 0, added = 0; const d = q.doc;
      for (const x of (Array.isArray(q.need) ? q.need : []).slice(0, 5000)) {
        const k = kinds(x && x.k); if (!k.length || !x.ship) continue;
        need += (await sql('INSERT INTO ship_need(ship,cid,kinds,who,ts) VALUES($1,$2,$3,$4,$5) ON CONFLICT(ship,cid) DO NOTHING RETURNING ship', [txt(x.ship, 40), txt(x.cid, 60), k.join(), me, now])).length;
      }
      if (d) {
        const id = txt(d.id, 44); if (!/^DC-[A-Za-z0-9-]{6,40}$/.test(id) || !KINDS.includes(d.k) || !txt(d.ship, 40)) return BAD;
        const was = await rowOf(id); if (was && was.ready) has = 1;
        else {
          const x = await store({ id, ship: txt(d.ship, 40), cid: txt(d.cid, 60), kind: d.k, title: txt(d.t, 80), no: txt(d.no, 60), date: day(d.date), name: txt(d.name, 120), mime: txt(d.mime, 60), parts: Math.trunc(+d.parts) || 1, size: +d.size || 0, who: txt(d.by, 80), ts: +d.ts || now }, Math.trunc(+q.n) || 0, String(q.d || ''));
          if (x.err) return x; added = x.done ? 1 : 0;
        }
      }
      return { ok: 1, need, has, added };
    }
    return { err: 'أمر غير معروف' };
  }

  return {
    api,
    /** تغيّر عدد المستندات أو أحدها يغيّر توقيع المزامنة، فتتحدّث الأجهزة المفتوحة */
    SIG: "(SELECT count(*)||':'||coalesce(max(upd),0) FROM ship_docs WHERE ready)||':'||(SELECT count(*)||':'||coalesce(max(ts),0) FROM ship_need)",
    /** بعد حفظ شحنة أو حذفها (d فارغ): ما كُتب فيها مباشرة وحُذف منها تُحذف مستنداته، وحمولة المستودع تعود إليه بمستنداتها */
    async kept(code, old, d) {
      try {
        const now = new Set(((d && d.cons) || []).map(c => c.id)), out = ((old && old.cons) || []).filter(c => !now.has(c.id)), own = out.filter(c => !c.wid).map(c => c.id);
        if (!d) await dropAt('ship=$1', [code]); else if (own.length) await dropAt('ship=$1 AND cid=ANY($2::text[])', [code, own]);
        for (const c of out) if (c.wid) await unload(String(c.wid));
      } catch (e) { await logErr('server', { a: 'docs' }, null, e); }   // لا يُفشل حفظ الشحنة
    },
    /** حُذفت حمولة من المستودع */
    async gone(id) { try { await unload(id); } catch (e) { await logErr('server', { a: 'docs' }, null, e); } },
    wipe: () => dropAt('true', []),
    // نقل ما بقي في القاعدة إلى Blob، مع الصور وملفات التصدير
    waiting: async () => (await sql('SELECT count(*)::int AS n FROM ship_docf WHERE blob IS NULL AND b64 IS NOT NULL'))[0].n,
    async migrate() {
      let moved = 0;
      for (const r of await sql('SELECT f.doc,f.n,f.b64,d.mime,d.parts FROM ship_docf f JOIN ship_docs d ON d.id=f.doc WHERE f.blob IS NULL AND f.b64 IS NOT NULL LIMIT 2')) {
        const p = 'docs/' + r.doc + (r.parts > 1 ? '-' + r.n : '') + EXT[r.mime];
        if (await files.put(p, r.b64, r.parts > 1 ? 'application/octet-stream' : r.mime)) { await sql('UPDATE ship_docf SET blob=$3,b64=NULL WHERE doc=$1 AND n=$2', [r.doc, r.n, p]); moved++; }
      }
      return moved;
    }
  };
};
