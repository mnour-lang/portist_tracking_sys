// Portist — الخادم: نفس بروتوكول Code.gs لكن فوق Postgres (Neon). يُستدعى من api/index.js
// sql(text, params) => Promise<rows[]>
const crypto = require('crypto');
const zlib = require('zlib');
const makeFcm = require('./fcm'), makeDocs = require('./docs');

const NEED = { list: ['inv', 'rc', 'cust', 'bal', 'cost', 'audit'], get: ['inv', 'rc', 'cust', 'bal', 'cost', 'audit'], rlist: ['rc', 'cust', 'audit'], rget: ['rc', 'cust', 'audit'],
  save: 'inv', next: 'inv', del: 'inv_cancel', adj: 'rc', rsave: 'rc', rnext: 'rc', rdel: 'rc_void',
  shsave: ['ship', 'deliver', 'cost'], phlist: ['ship', 'deliver', 'cost', 'inv', 'wh'], phget: ['ship', 'deliver', 'cost', 'inv', 'wh'], phadd: ['ship', 'deliver', 'wh'], phdel: ['ship', 'deliver', 'wh'], phmove: ['ship', 'wh'], whnext: 'wh', xslist: 'xs', xssave: 'xs', xspost: 'xs', xsrestore: 'xs', xshslist: 'xs', xshssave: 'xs', xshsdel: 'xs', xshsclear: 'xs', xshsimport: 'xs', blobstat: 'backup', blobmigrate: 'backup', snaplist: 'backup', snapnow: 'backup', snapget: 'backup', snaprestore: 'backup', resetall: 'reset', syslog: 'users', sysclear: 'users', xsdel: 'xs', xsclose: 'xs', xsfput: 'xs', xsfget: 'xs', shnext: 'ship', shdel: 'ship_del', udel: 'users',
  dlvprep: 'ship', dlvsend: 'ship', dlvvoid: 'ship', dlvlist: ['ship', 'deliver', 'bal'], dlvseen: ['ship', 'deliver'], dlvcall: ['ship', 'deliver'],
  dclist: ['ship', 'wh', 'inv', 'cost'], dcmiss: ['ship', 'wh', 'inv', 'cost'], dcget: ['ship', 'wh', 'inv', 'cost', 'backup'], dcadd: ['ship', 'wh'], dcset: ['ship', 'wh'], dcdel: ['ship', 'wh'], dcneed: ['ship', 'wh'], dcall: 'backup', dcback: 'backup' };
const AUTH_ERR = 'دخول غير مصرّح — سجّل الدخول من جديد';
const can_ = (au, p) => !!au && (au.open || au.admin || (au.perms || []).indexOf(p) >= 0);
let SUPER_NAME = 'noursrouji.m@gmail.com';   // المدير الأعلى: الوحيد الذي يضيف مديراً أو يلغيه (يمكن تغييره بمتغير SUPER_ADMIN)
const isSup = u => !!u && String(u.user || '').toLowerCase() === SUPER_NAME;
const strip = u => { const x = Object.assign({}, u); delete x.hash; delete x.hash2; delete x.super; if (isSup(u)) x.super = true; return x; };
const r2 = x => Math.round((+x || 0) * 100) / 100;
const safeEq = (a, b) => { const x = Buffer.from(String(a == null ? '' : a)), y = Buffer.from(String(b == null ? '' : b)); return x.length === y.length && crypto.timingSafeEqual(x, y); };
// أول رابط قاعدة بيانات موجود: DATABASE_URL/POSTGRES_URL أو أي متغير ينتهي بهما (إن استُعملت بادئة مخصصة مثل STORAGE_DATABASE_URL)
const dbUrl = env => { if (env.DATABASE_URL) return env.DATABASE_URL; if (env.POSTGRES_URL) return env.POSTGRES_URL; const k = Object.keys(env).find(x => /(^|_)DATABASE_URL$/.test(x) && env[x]) || Object.keys(env).find(x => /(^|_)POSTGRES_URL$/.test(x) && env[x]); return k ? env[k] : ''; };
const sha = t => crypto.createHash('sha256').update(t, 'utf8').digest('hex');

function makeHandler({ sql: rawSql, env = process.env, blob = null }) {
  // ذاكرة مؤقتة قصيرة لجدول المستخدمين (تُبطَل عند أي كتابة عليه) لتقليل استعلامات المصادقة
  let UC = null, INB_T = 0;
  const sql = (t, p) => { if (/users/i.test(t) && !/^\s*SELECT/i.test(t)) UC = null; return rawSql(t, p); };
  if (env && env.SUPER_ADMIN) SUPER_NAME = String(env.SUPER_ADMIN).toLowerCase();
  // مستندات الحمولات والشحنات: lib/docs.js
  const dcs = makeDocs({ sql, can: can_, files: { put: (p, b, m) => fsPut(p, b, m), get: p => fsGet(p), del: l => fsDel(l) }, logErr: (...x) => logErr(...x) });
  let ready = null, PEPPER = null;
  const init = () => ready || (ready = (async () => {
    const T = 'code text primary key, rcv text, date text, total double precision, cur text, updated double precision, data jsonb, status text, paid double precision';
    await sql('CREATE TABLE IF NOT EXISTS invoices(' + T + ')');
    await sql('CREATE TABLE IF NOT EXISTS receipts(' + T + ')');
    await sql('CREATE TABLE IF NOT EXISTS shipments(code text primary key, status text, customers text, eta text, updated double precision, data jsonb)');
    await sql('CREATE TABLE IF NOT EXISTS users(id text primary key, username text unique, data jsonb)');
    await sql('CREATE TABLE IF NOT EXISTS photos(id text primary key, ship text, cid text, name text, who text, ts double precision, th text, img text)');
    await sql('CREATE INDEX IF NOT EXISTS photos_ship ON photos(ship)');
    // نظام ستوك التصديرات: جداول مستقلة تماماً (لا مفاتيح ولا قراءة من جداول النظام الأخرى)
    await sql('CREATE TABLE IF NOT EXISTS xs_inv(id text primary key, updated double precision, data jsonb)');
    await sql('CREATE TABLE IF NOT EXISTS xs_exp(id text primary key, updated double precision, data jsonb)');
    await sql('CREATE TABLE IF NOT EXISTS xs_hs(id text primary key, updated double precision, data jsonb)');
    await sql('CREATE TABLE IF NOT EXISTS xs_file(id text primary key, owner text, name text, mime text, size int, ts double precision, b64 text)');
    await sql('CREATE TABLE IF NOT EXISTS syslog(id text primary key, ts double precision, kind text, a text, who text, msg text, info text)');
    await sql('CREATE TABLE IF NOT EXISTS snaps(id text primary key, ts double precision, kind text, n jsonb, size int, gz text)');
    await sql('CREATE TABLE IF NOT EXISTS props(k text primary key, v text)');
    await sql('CREATE TABLE IF NOT EXISTS kv(k text NOT NULL, id text NOT NULL, v jsonb, del boolean DEFAULT false, updated double precision, PRIMARY KEY(k,id))');
    await sql('CREATE TABLE IF NOT EXISTS messages(id text primary key, kind text DEFAULT \'c\', rt text, rid text, uid text, un text, body text, ts double precision, ed double precision, del boolean DEFAULT false, pin boolean DEFAULT false, men jsonb DEFAULT \'[]\', vis text DEFAULT \'int\')');
    await sql('CREATE INDEX IF NOT EXISTS messages_ref ON messages(rt, rid, ts)');
    await sql('CREATE TABLE IF NOT EXISTS msg_reads(uid text NOT NULL, k text NOT NULL, ts double precision, PRIMARY KEY(uid,k))');
    await sql('CREATE TABLE IF NOT EXISTS tasks(id text primary key, title text, body text, rt text, rid text, who text, wn text, byid text, byn text, due text, prio int DEFAULT 1, st text DEFAULT \'open\', ts double precision, upd double precision, dn double precision, ak text unique, del boolean DEFAULT false)');
    await sql('CREATE INDEX IF NOT EXISTS tasks_who ON tasks(who, st)');
    await sql('ALTER TABLE messages ADD COLUMN IF NOT EXISTS ref text');
    await sql('CREATE TABLE IF NOT EXISTS chats(id text primary key, kind text, name text, mem jsonb, cby text, ts double precision, lastts double precision, del boolean default false)');
    await sql('CREATE TABLE IF NOT EXISTS push_subs(ep text primary key, uid text, sub jsonb, ts double precision)');
    await sql('CREATE INDEX IF NOT EXISTS push_uid ON push_subs(uid)');
    await runMigrations();
  })().catch(e => { ready = null; throw e; }));
  // ---------- إطار الترحيلات (migrations) ----------
  // الجداول الأساسية أعلاه هي خط الأساس (CREATE IF NOT EXISTS). كل تغيير لاحق في البنية يُضاف هنا كعنصر جديد
  // بمعرّف فريد مرتب؛ لا يُعدَّل ولا يُحذف عنصر نُشر. تُنفَّذ مرة واحدة وتُسجَّل في schema_migrations،
  // وتؤخذ نسخة أمان تلقائية قبل أول ترحيل جديد على قاعدة فيها بيانات. يجب أن تكون العبارات آمنة لإعادة التنفيذ.
  const MIGRATIONS = [
    ['001_money_numeric', [
      'ALTER TABLE invoices ALTER COLUMN total TYPE numeric(18,4) USING round(total::numeric,4)',
      'ALTER TABLE invoices ALTER COLUMN paid TYPE numeric(18,4) USING round(paid::numeric,4)',
      'ALTER TABLE receipts ALTER COLUMN total TYPE numeric(18,4) USING round(total::numeric,4)',
      'ALTER TABLE receipts ALTER COLUMN paid TYPE numeric(18,4) USING round(paid::numeric,4)'
    ]],
    ['002_blob_columns', [
      'ALTER TABLE photos ADD COLUMN IF NOT EXISTS blob text',
      'ALTER TABLE xs_file ADD COLUMN IF NOT EXISTS blob text'
    ]],
    // الرموز الجمركية: المفتاح = الرمز + وصف المادة (المواد المختلفة قد تشترك برمز واحد)
    ['003_hs_key_code_name', [async () => {
      for (const r of await sql('SELECT id,updated,data FROM xs_hs')) {
        const x = hsClean(r.data || {}); if (!x.id || x.id === r.id) continue;
        await sql('DELETE FROM xs_hs WHERE id=$1', [r.id]);
        await sql('INSERT INTO xs_hs(id,updated,data) VALUES($1,$2,$3::jsonb) ON CONFLICT(id) DO NOTHING', [x.id, r.updated, JSON.stringify(x.d)]);
      }
    }]],
    // مستندات الحمولات والشحنات: بياناتها، وأجزاء ملفاتها (في Blob أو هنا)، والمطلوب من كل حمولة أو شحنة
    ['004_ship_docs', [
      'CREATE TABLE IF NOT EXISTS ship_docs(id text primary key, ship text, cid text, kind text, title text, no text, date text, name text, mime text, parts int, size int, who text, ts double precision, upd double precision, ready boolean DEFAULT false)',
      'CREATE INDEX IF NOT EXISTS ship_docs_at ON ship_docs(ship, cid)',
      'CREATE TABLE IF NOT EXISTS ship_docf(doc text NOT NULL, n int NOT NULL, size int, b64 text, blob text, PRIMARY KEY(doc,n))',
      'CREATE TABLE IF NOT EXISTS ship_need(ship text NOT NULL, cid text NOT NULL, kinds text, who text, ts double precision, PRIMARY KEY(ship,cid))'
    ]]
  ];
  async function runMigrations() {
    await sql('CREATE TABLE IF NOT EXISTS schema_migrations(id text primary key, at double precision)');
    const done = new Set((await sql('SELECT id FROM schema_migrations')).map(r => r.id));
    const todo = MIGRATIONS.filter(m => !done.has(m[0]));
    if (!todo.length) return;
    const has = (await sql('SELECT (SELECT count(*) FROM invoices)+(SELECT count(*) FROM receipts)+(SELECT count(*) FROM shipments) AS n'))[0].n;
    if (+has > 0 && !(env.__TEST && !env.SNAP_TEST)) { try { await takeSnap('pre-migrate'); } catch (e) { throw new Error('تعذر أخذ نسخة الأمان قبل الترحيل: ' + e.message); } }
    for (const [id, stmts] of todo) {
      for (const s of stmts) { if (typeof s === 'function') await s(); else await sql(s); }
      await sql('INSERT INTO schema_migrations(id,at) VALUES($1,$2) ON CONFLICT(id) DO NOTHING', [id, Date.now()]);
    }
  }
  const getProp = async k => { const r = await sql('SELECT v FROM props WHERE k=$1', [k]); return r[0] ? r[0].v : null; };
  const setProp = (k, v) => sql('INSERT INTO props(k,v) VALUES($1,$2) ON CONFLICT(k) DO UPDATE SET v=$2', [k, v]);
  async function pepper() {
    if (PEPPER) return PEPPER;
    if (env.PEPPER) return (PEPPER = env.PEPPER);
    await sql('INSERT INTO props(k,v) VALUES($1,$2) ON CONFLICT(k) DO NOTHING', ['PEPPER', crypto.randomUUID() + crypto.randomUUID()]);
    return (PEPPER = await getProp('PEPPER'));
  }
  const h2 = async x => sha((await pepper()) + '|' + x);
  const UC_MS = 4000;
  const loadUsers = async () => { if (UC && Date.now() - UC.t < UC_MS) return UC.v; const v = (await sql('SELECT data FROM users')).map(r => r.data); UC = { t: Date.now(), v }; return v; };
  const findUser = async name => { const k = String(name || '').toLowerCase(); return (await loadUsers()).filter(x => String(x.user).toLowerCase() === k)[0] || null; };

  // رموز الجلسة: بعد الدخول يستلم العميل رمزاً موقّعاً (HMAC) بدل إعادة إرسال مجزّأ كلمة السر مع كل طلب.
  // يبطل الرمز تلقائياً عند تغيير كلمة السر أو إيقاف الحساب. الوضع الصارم: لا يُقبل مجزّأ كلمة السر إلا عند الدخول.
  const TOK_MS = 30 * 864e5, legacyAuth = env.ALLOW_LEGACY_AUTH === '1' || (!!env.__TEST && env.STRICT_AUTH !== '1');
  const b64u = b => Buffer.from(b).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  const unb64u = s => Buffer.from(String(s).replace(/-/g, '+').replace(/_/g, '/'), 'base64').toString('utf8');
  const hmac = (k, p) => crypto.createHmac('sha256', k).update(p).digest('hex');
  const tokKey = async () => env.SESSION_SECRET || sha((await pepper()) + '|session');
  async function mkTok(u) { const p = b64u(JSON.stringify({ u: String(u.user).toLowerCase(), e: Date.now() + TOK_MS, p: String(u.hash2 || '').slice(0, 12) })); return p + '.' + hmac(await tokKey(), p); }
  async function tokUser(t) {
    const [p, s] = String(t || '').split('.'); if (!p || !s || !safeEq(s, hmac(await tokKey(), p))) return null;
    let d; try { d = JSON.parse(unb64u(p)); } catch (e) { return null; }
    if (!d || !(d.e > Date.now())) return null;
    const u = await findUser(d.u); if (!u || u.active === false || String(u.hash2 || '').slice(0, 12) !== d.p) return null;
    return strip(u);
  }
  let authMarked = false;

  // تقييد المحاولات الفاشلة لكل اسم دخول (8 محاولات / 10 دقائق)
  const LOCK_N = 8, LOCK_MS = 600000;
  const failKey = u => 'fail|' + String(u || '').toLowerCase().slice(0, 80);
  async function failState(u) { const r = await getProp(failKey(u)); const [n, ts] = String(r || '0|0').split('|').map(Number); return { n: Date.now() - ts > LOCK_MS ? 0 : n, ts }; }
  async function authUser(q) {
    const us = await loadUsers();
    if (!us.length) {
      if ((await getProp('AUTH')) === '1') return null;   // لا فتح عند الفشل بعد تفعيل المستخدمين
      return { open: true, admin: true, perms: [] };
    }
    if (!authMarked) { await setProp('AUTH', '1'); authMarked = true; }
    if (q.tok) return tokUser(q.tok);
    if (!legacyAuth && q.a !== 'ulogin') return null;
    const k = String(q.u || '').toLowerCase();
    const u = us.filter(x => String(x.user).toLowerCase() === k)[0];
    const st = await failState(k);
    if (st.n >= LOCK_N) return { locked: true };
    const bad = async () => { await setProp(failKey(k), (st.n + 1) + '|' + Date.now()); return null; };
    if (!u || u.active === false || !q.uh || !u.hash2) return bad();
    if (u.hash2 !== await h2(q.uh)) return bad();
    if (st.n) await setProp(failKey(k), '0|0');
    return strip(u);
  }

  // ---------- الفواتير والوصولات ----------
  // الإشعارات الدائنة السارية: مجموعها لكل فاتورة {رقمها: المبلغ}، لفواتير محددة أو لكلها. «المتبقي» = الإجمالي − المدفوع − هذا
  const credits = async codes => Object.fromEntries((await sql("SELECT data->>'ref' AS k, sum(-total) AS s FROM invoices WHERE data->>'note'='cr' AND coalesce(status,'') NOT IN ('void','draft')" + (codes ? " AND data->>'ref' = ANY($1::text[])" : '') + ' GROUP BY 1', codes ? [codes] : [])).map(r => [r.k, r2(+r.s || 0)]));
  async function docs(q, R) {
    const tb = R ? 'receipts' : 'invoices', prefix = R ? 'RC' : 'PST';
    const act = R ? q.a.slice(1) : q.a;
    const rowOf = async c => (await sql('SELECT * FROM ' + tb + ' WHERE code=$1', [c]))[0], crOf = async () => (await credits([String(q.code)]))[q.code] || 0;
    switch (act) {
      case 'ping': return { ok: 1 };
      case 'next': {
        let m = 0; const re = new RegExp('^' + prefix + '-(\\d+)$', 'i');
        (await sql('SELECT code FROM ' + tb)).forEach(r => { const x = re.exec(r.code); if (x) m = Math.max(m, +x[1]); });
        return { code: prefix + '-' + String(m + 1).padStart(4, '0') };
      }
      case 'list':
        return { items: (await sql('SELECT * FROM ' + tb + ' ORDER BY updated ASC')).map(r => ({ code: r.code, rcv: r.rcv, date: r.date, t: +r.total, cur: r.cur, ts: r.updated, st: r.status || (R ? 'valid' : 'draft'), pd: +r.paid || 0, cref: (r.data && r.data.cref) || '', ship: (r.data && r.data.ship) || '', cons: (r.data && r.data.cons) || '', due: (r.data && r.data.due) || '', offno: (r.data && r.data.offno) || '', note: (r.data && r.data.note) || '', ref: (r.data && r.data.ref) || '', reason: (r.data && r.data.reason) || '' })).reverse() };
      case 'get': { const r = await rowOf(q.code); return !r ? { err: 'غير موجود' } : R ? { d: r.data } : { d: r.data, cr: await crOf() }; }
      case 'save': {
        // نسخة المستند (ver) يديرها الخادم: كل حفظ يرفعها، ويُرفض الحفظ (conflict) إن كان العميل بنى تعديله على نسخة أقدم (bv).
        // في الفواتير: «المدفوع» (pd) و«الوصولات» (rcs) يملكهما الخادم (يتغيران عبر adj فقط)، فلا يمحوهما حفظ من نسخة قديمة.
        const d = q.d || {}; delete d.tok;
        if (!R) { const o = await rowOf(q.code); if (!(q.isNew && o)) { const why = await fcBlock(q.code, d, o && o.data); if (why) return { err: why }; } }
        const mk = (st, ts) => [q.code, d.rcv || '', d.date || '', +d.t || 0, d.cur || '', ts, JSON.stringify(d), st, +d.pd || 0];
        if (q.isNew) {
          d.ver = 1;
          const ins = await sql('INSERT INTO ' + tb + '(code,rcv,date,total,cur,updated,data,status,paid) VALUES($1,$2,$3,$4,$5,$6,$7::jsonb,$8,$9) ON CONFLICT(code) DO NOTHING RETURNING code', mk(d.st || (R ? 'valid' : 'draft'), Date.now()));
          return ins.length ? { ok: 1, ver: 1 } : { err: 'exists' };
        }
        for (let i = 0; i < 6; i++) {
          const old = await rowOf(q.code), cv = old ? (+(old.data && old.data.ver) || 0) : 0;
          if (old && q.bv != null && +q.bv !== cv) return Object.assign({ err: 'conflict', ver: cv, d: old.data }, R ? {} : { cr: await crOf() });
          d.ver = cv + 1; let cr = 0;
          if (old && !R) {
            d.pd = +old.data.pd || 0; d.rcs = Array.isArray(old.data.rcs) ? old.data.rcs : [];
            if ((d.st || 'draft') !== 'draft' && d.st !== 'void') {
              cr = await crOf(); const t = (+d.t || 0) - cr; d.st = d.pd >= t - 0.005 ? 'paid' : d.pd > 0.004 ? 'partial' : 'sent';
            }
          }
          const st = d.st || (R ? 'valid' : 'draft');
          if (!old) {
            const ins = await sql('INSERT INTO ' + tb + '(code,rcv,date,total,cur,updated,data,status,paid) VALUES($1,$2,$3,$4,$5,$6,$7::jsonb,$8,$9) ON CONFLICT(code) DO NOTHING RETURNING code', mk(st, Date.now()));
            if (ins.length) return { ok: 1, ver: d.ver };
            continue;
          }
          const ts = Math.max(Date.now(), +old.updated + 1), v = mk(st, ts);
          const u = await sql('UPDATE ' + tb + ' SET rcv=$2,date=$3,total=$4,cur=$5,updated=$6,data=$7::jsonb,status=$8,paid=$9 WHERE code=$1 AND updated=$10 RETURNING code', v.concat([old.updated]));
          if (u.length) return { ok: 1, ver: d.ver, pd: d.pd, st: d.st, cr };
        }
        return { err: 'تعذر الحفظ بسبب ازدحام — أعد المحاولة' };
      }
      case 'del': {
        if (!R) { const o = await rowOf(q.code); if (o) { const why = await fcBlock(q.code, null, o.data); if (why) return { err: why }; } }
        await sql('DELETE FROM ' + tb + ' WHERE code=$1', [q.code]); return { ok: 1 };
      }
      case 'adj': {   // تعديل «المدفوع» ذرّياً (تفاؤلياً مع إعادة محاولة)
        for (let i = 0; i < 6; i++) {
          const r = await rowOf(q.code);
          if (!r) return { err: 'الفاتورة ' + q.code + ' غير موجودة' };
          const d = r.data;
          d.pd = Math.max(0, r2((+d.pd || 0) + (+q.delta || 0)));
          const cr = R ? 0 : await crOf(), t = (+d.t || 0) - cr;
          if ((d.st || 'draft') !== 'draft' && d.st !== 'void') d.st = d.pd >= t - 0.005 ? 'paid' : d.pd > 0.004 ? 'partial' : 'sent';
          d.rcs = (d.rcs || []).filter(x => x !== q.no).concat(q.keep ? [q.no] : []);
          d.ts = Date.now() > r.updated ? Date.now() : r.updated + 1;
          d.ver = (+d.ver || 0) + 1;
          const u = await sql('UPDATE ' + tb + ' SET rcv=$2,date=$3,total=$4,cur=$5,updated=$6,data=$7::jsonb,status=$8,paid=$9 WHERE code=$1 AND updated=$10 RETURNING code',
            [q.code, d.rcv || '', d.date || '', +d.t || 0, d.cur || '', d.ts, JSON.stringify(d), d.st || 'draft', +d.pd || 0, r.updated]);
          if (u.length) return { ok: 1, d, cr };
        }
        return { err: 'تعذر تحديث الفاتورة بسبب ازدحام — أعد المحاولة' };
      }
    }
    return { err: 'أمر غير معروف' };
  }

  // ---------- الشحنات ----------
  const nz = v => +String(v == null ? '' : v).replace(/,/g, '') || 0;
  const finKey = h => JSON.stringify([(h.costs || []).map(x => [x.type || '', nz(x.amt), x.cur || '', x.cid || '', !!x.rb, String(x.rba || ''), String(x.fx || ''), String(x.eq || '')]), h.fin || null, h.alloc || null, h.fxi || null, h.fxe || null]);
  // فواتير الشحنة المرحَّلة بعد التخليص مثبتة: لا إضافة ولا حذف ولا تغيير للمبلغ/العملة/الربط/الإلغاء
  async function fcBlock(code, d, old) {
    const L = (await sql("SELECT code,data FROM shipments WHERE data->>'posted'='true' AND (data->'fc') IS NOT NULL")).map(r => ({ code: r.code, d: r.data }));
    if (!L.length) return '';
    const ships = [d && d.ship, old && old.ship].filter(Boolean);
    for (const x of [d, old]) if (x && x.note && x.ref) { const r = (await sql('SELECT data FROM invoices WHERE code=$1', [x.ref]))[0]; if (r && r.data && r.data.ship) ships.push(r.data.ship); }
    const hit = L.find(s => ships.indexOf(s.code) >= 0 || ((s.d.fc && s.d.fc.invs) || []).indexOf(code) >= 0);
    if (!hit) return '';
    if (d && old) {
      const dead = x => x.st === 'void' ? 2 : (x.st || 'draft') === 'draft' ? 1 : 0;
      if (nz(d.t) === nz(old.t) && (d.cur || '') === (old.cur || '') && (d.ship || '') === (old.ship || '') && (d.cons || '') === (old.cons || '') && dead(d) === dead(old)) return '';
    }
    return 'الشحنة ' + hit.code + ' مُرحَّلة وقيمها المالية مثبتة — يعيد فتحها المدير أولاً';
  }
  function shView(d, au) {
    if (can_(au, 'cost')) return d;
    const x = JSON.parse(JSON.stringify(d)); delete x.costs; delete x.fin; delete x.alloc; delete x.fxi; delete x.fxe; if (x.fc) { delete x.fc.cost; delete x.fc.net; } return x;
  }
  async function shipments(q, au) {
    const rowOf = async c => (await sql('SELECT * FROM shipments WHERE code=$1', [q.code]))[0];
    if (q.a === 'shlist') return { items: (await sql('SELECT code,data FROM shipments')).map(r => ({ code: r.code, d: shView(r.data, au) })) };
    if (q.a === 'shnext') {
      let m = 0;
      (await sql('SELECT code FROM shipments')).forEach(r => { const x = /^SH-(\d+)$/i.exec(r.code); if (x) m = Math.max(m, +x[1]); });
      return { code: 'SH-' + String(m + 1).padStart(4, '0') };
    }
    if (q.a === 'shdel') {
      const r = await rowOf();
      if (r) {
        const old = r.data;
        if (old.posted) return { err: 'الشحنة مُرحَّلة — ألغِ الترحيل أولاً' };
        if ((old.cons || []).some(c => (c.dl || []).length)) return { err: 'لا يمكن حذف شحنة فيها تسليمات مسجلة' };
        await sql('DELETE FROM shipments WHERE code=$1', [q.code]);
        // حمولات المستودع تعود إليه مع صورها ومستنداتها، وما كُتب في الشحنة مباشرة يُحذف معها بملفاته
        for (const c of old.cons || []) if (c.wid) await sql("UPDATE photos SET ship='WH',cid=$3 WHERE ship=$1 AND cid=$2", [q.code, c.id, String(c.wid)]);
        const ph = await sql('DELETE FROM photos WHERE ship=$1 RETURNING blob', [q.code]); await fsDel(ph.map(x => x.blob));
        await dcs.kept(q.code, old, null);
        await dlvSync(q.code, old, null, au);
      }
      return { ok: 1 };
    }
    if (q.a === 'shsave') {
      for (let attempt = 0; attempt < 6; attempt++) {
        const r = await rowOf(), nd = q.d || {};
        let d = nd, oldVer = 0;
        if (r) {
          if (q.isNew) return { err: 'exists' };
          const old = r.data; oldVer = +old.ver || 0;
          if ((+nd.ver || 0) !== oldVer && !q.force) return { err: 'conflict', d: shView(old, au), ver: oldVer };
          const canShip = can_(au, 'ship'), canDl = can_(au, 'deliver'), canCost = can_(au, 'cost'), canPost = can_(au, 'post');
          // القفل بالترحيل فقط: المسلَّمة تبقى قابلة للتعديل حتى تخليص ذممها المالية
          const locked = !!old.posted, done = old.stat === 'dn' || old.st === 'dn';
          const boss = !!(au.admin || au.open);
          // إعادة فتح شحنة مرحَّلة بعد التسليم للمدير فقط
          const mayPost = canPost && !(old.posted && done && !nd.posted && !boss);
          const nOld = JSON.parse(JSON.stringify(old)), nNew = JSON.parse(JSON.stringify(nd));
          const dlOf = {}; (nNew.cons || []).forEach(c => dlOf[c.id] = c.dl);
          const oldDl = {}; (nOld.cons || []).forEach(c => oldDl[c.id] = c.dl);
          d = canShip ? nNew : nOld;
          if (!canShip && canDl) { d.st = nNew.st; d.stat = nNew.stat; d.hist = nNew.hist; }
          if (canShip || canDl) {
            const base = (canShip && !locked) ? nNew.cons : nOld.cons;
            d.cons = (base || []).map(c => Object.assign({}, c, { dl: canDl ? (c.id in dlOf ? dlOf[c.id] : c.dl) : (c.id in oldDl ? oldDl[c.id] : (canShip && !locked ? [] : c.dl)) }));
          } else d.cons = nOld.cons;
          if (locked) { d.freight = old.freight; d.cur = old.cur; }
          if (canCost && q.fin) { d.costs = nNew.costs; d.fin = nNew.fin; delete d.alloc; delete d.fxi; delete d.fxe; } else { d.costs = old.costs; d.fin = old.fin; d.alloc = old.alloc; d.fxi = old.fxi; d.fxe = old.fxe; }
          const P = mayPost ? nNew : old;
          d.posted = P.posted; d.postedAt = P.postedAt; d.postedBy = P.postedBy; d.fc = P.fc; d.reopen = P.reopen;
          if (old.posted && old.fc && d.posted) {   // القيم المالية مثبتة: يُقبل سداد الموردين فقط
            d.fc = old.fc;
            if (finKey(d) !== finKey(old)) return { err: 'الشحنة مُرحَّلة — القيم المالية مثبتة، ويعيد فتحها المدير' };
          }
          if (!d.posted) delete d.fc;
        } else if (!q.isNew) return { err: 'deleted' };   // حُذفت من جهاز آخر: لا تُعاد بحفظ قديم
        else if (!can_(au, 'ship')) return { err: 'لا تملك صلاحية إنشاء شحنة' };
        d.ver = oldVer + 1;
        d.ts = r ? Math.max(Date.now(), r.updated + 1) : Date.now();
        const cu = (d.cons || []).map(c => c.cust).join('، ');
        const vals = [q.code, d.stat || d.st || '', cu, d.eta || '', d.ts, JSON.stringify(d)];
        let ok;
        if (r) ok = (await sql('UPDATE shipments SET status=$2,customers=$3,eta=$4,updated=$5,data=$6::jsonb WHERE code=$1 AND updated=$7 RETURNING code', vals.concat([r.updated]))).length;
        else ok = (await sql('INSERT INTO shipments(code,status,customers,eta,updated,data) VALUES($1,$2,$3,$4,$5,$6::jsonb) ON CONFLICT(code) DO NOTHING RETURNING code', vals)).length;
        if (ok) { if (r) { await notifyCustShip(q.code, d, pStat(r.data), pStat(d)); await dlvSync(q.code, r.data, d, au); await dcs.kept(q.code, r.data, d); } return { ok: 1, ver: d.ver, ts: d.ts, d: shView(d, au) }; }
      }
      return { err: 'تعذر الحفظ بسبب ازدحام — أعد المحاولة' };
    }
    return { err: 'أمر غير معروف' };
  }

  // ---------- المستخدمون ----------
  async function usersApi(q, au) {
    const us = await loadUsers();
    const isMgr = au.open || au.admin || (au.perms || []).indexOf('users') >= 0;
    const admins = ex => us.filter(x => x.admin && x.active !== false && x.id !== ex).length;
    const rowOf = id => us.findIndex(x => x.id === id);
    const meSup = !!au.open || isSup(au), lock = !meSup && us.some(x => isSup(x) && x.active !== false);   // lock: يوجد مدير أعلى وأنا لست هو
    if (q.a === 'ulist') return { items: (isMgr ? us : us.filter(x => x.id === au.id)).map(strip) };
    if (q.a === 'usave') {
      const u = q.user;
      if (!u || !u.id || !u.user) return { err: 'بيانات المستخدم ناقصة' };
      const i = rowOf(u.id), old = i >= 0 ? us[i] : null;
      if (!isMgr) {
        if (!old || old.id !== au.id) return { err: 'لا تملك صلاحية إدارة المستخدمين' };
        u.admin = old.admin; u.perms = old.perms; u.active = old.active; u.user = old.user; u.name = old.name; u.role = old.role; u.custIds = old.custIds; u.fin = old.fin;
      }
      delete u.tok; delete u.super;
      if (old && isSup(old) && !meSup) return { err: 'حساب المدير الأعلى لا يعدّله غيره' };
      if (old && isSup(old)) { u.admin = true; u.active = true; u.user = old.user; u.perms = []; delete u.role; delete u.custIds; delete u.fin; }
      else if (lock) {
        if (old && old.id === au.id) { u.admin = old.admin; u.active = old.active; }
        else if (old && old.admin) return { err: 'تعديل المدراء للمدير الأعلى فقط' };
        else if (u.admin) return { err: 'إضافة مدير أو إلغاؤه للمدير الأعلى فقط' };
      }
      if (u.role === 'cust') { u.admin = false; u.perms = []; u.custIds = (Array.isArray(u.custIds) ? u.custIds : []).map(x => String(x).slice(0, 60)).filter(Boolean).slice(0, 50); u.fin = !!u.fin; if (!u.custIds.length) return { err: 'اربط حساب العميل بعميل واحد على الأقل' }; }
      else { delete u.role; delete u.custIds; delete u.fin; }
      if (u.hash) { u.hash2 = await h2(u.hash); delete u.hash; }
      else if (old) { u.hash2 = old.hash2; if (old.salt && u.salt !== old.salt) u.salt = old.salt; }
      if (!u.hash2) return { err: 'كلمة السر مطلوبة' };
      delete u.hash;
      if (us.some(x => x.id !== u.id && String(x.user).toLowerCase() === String(u.user).toLowerCase())) return { err: 'اسم الدخول مستخدم' };
      if (old && old.admin && old.active !== false && (!u.admin || u.active === false) && !admins(old.id)) return { err: 'لا يمكن إيقاف آخر مدير' };
      if (!us.length && !u.admin) return { err: 'أول مستخدم يجب أن يكون مديراً' };
      u.ts = Date.now();
      await sql('INSERT INTO users(id,username,data) VALUES($1,$2,$3::jsonb) ON CONFLICT(id) DO UPDATE SET username=$2,data=$3::jsonb', [u.id, String(u.user).toLowerCase(), JSON.stringify(u)]);
      if (u.active === false) await sql('DELETE FROM push_subs WHERE uid=$1', [u.id]);
      return au.id && u.id === au.id ? { ok: 1, tok: await mkTok(u) } : { ok: 1 };
    }
    if (q.a === 'udel') {
      const i = rowOf(q.id);
      if (i < 0) return { ok: 1 };
      if (isSup(us[i])) return { err: 'لا يمكن حذف حساب المدير الأعلى' };
      if (lock && us[i].admin) return { err: 'حذف المدراء للمدير الأعلى فقط' };
      if (us[i].id === au.id) return { err: 'لا يمكنك حذف حسابك' };
      if (us[i].admin && us[i].active !== false && !admins(us[i].id)) return { err: 'لا يمكن حذف آخر مدير' };
      await sql('DELETE FROM users WHERE id=$1', [q.id]); await sql('DELETE FROM push_subs WHERE uid=$1', [q.id]);
      return { ok: 1 };
    }
    return { err: 'أمر غير معروف' };
  }

  // ---------- التخزين المشترك (العملاء، المنتجات، القوالب، الإعدادات، السجل…) + توقيع التغيّر للمزامنة اللحظية ----------
  const KV_KEYS = ['pst_cust', 'pst_prod', 'pst_tpl', 'pst_cols', 'pst_foot', 'pst_stamp', 'pst_lang', 'pst_rpage', 'pst_dseq', 'pst_log', 'pst_curr', 'pst_revpol', 'pst_icost', 'pst_wh', 'pst_qt', 'pst_cod'];
  // صلاحية الكتابة لكل مفتاح مشترك (لا يكفي أن يكون المستخدم مسجَّلاً). pst_log: إضافة فقط، لا تعديل ولا حذف.
  const KV_W = { pst_cust: ['cust', 'ship', 'inv', 'rc', 'deliver', 'wh'], pst_prod: ['inv', 'ship'], pst_tpl: ['inv'], pst_cols: ['settings'], pst_foot: ['settings'], pst_stamp: ['settings'], pst_lang: ['settings'], pst_rpage: ['settings'], pst_dseq: ['deliver', 'ship'], pst_curr: ['settings'], pst_revpol: ['settings'], pst_icost: ['cost'], pst_wh: ['wh', 'ship'], pst_qt: ['qt'], pst_cod: ['deliver', 'rc'] };
  const kvCanWrite = (au, o) => {
    if (!au) return false;
    if (o.k === 'pst_log') return !o.del;
    if (o.k === 'pst_cust' && o.del) return can_(au, 'cust');
    if (o.k === 'pst_wh' && o.del) return can_(au, 'wh');
    if (o.k === 'pst_cod' && o.del) return !!au.admin;
    return (KV_W[o.k] || []).some(p => can_(au, p));
  };
  async function sharedApi(q, au) {
    if (q.a === 'sig') {
      const r = (await sql(`SELECT
        (SELECT count(*)||':'||coalesce(max(updated),0) FROM invoices) AS a,
        (SELECT count(*)||':'||coalesce(max(updated),0) FROM receipts) AS b,
        (SELECT count(*)||':'||coalesce(max(updated),0) FROM shipments) AS c,
        (SELECT count(*)||':'||coalesce(max((data->>'ts')::float8),0) FROM users) AS d,
        (SELECT count(*)||':'||coalesce(max(updated),0) FROM kv) AS e,
        ${dcs.SIG} AS f`))[0];
      return { sig: [r.a, r.b, r.c, r.d, r.e, r.f].join('|') };
    }
    if (q.a === 'kvget') {
      const since = +q.since || 0;
      const only = Array.isArray(q.keys) ? q.keys.map(String).filter(k => KV_KEYS.indexOf(k) >= 0) : null;
      const rows = (await sql('SELECT k,id,v,del,updated FROM kv WHERE updated>=$1 ORDER BY updated ASC', [since])).filter(r => !only || only.indexOf(r.k) >= 0).filter(r => r.k !== 'pst_dlv' && (r.k !== 'pst_log' || can_(au, 'users')) && (r.k !== 'pst_icost' || can_(au, 'cost')) && (r.k !== 'pst_wh' || can_(au, 'wh') || can_(au, 'ship')) && (r.k !== 'pst_qt' || can_(au, 'qt')) && (r.k !== 'pst_cod' || can_(au, 'deliver') || can_(au, 'rc') || can_(au, 'bal')));
      return { items: rows.map(r => ({ k: r.k, id: r.id, v: r.v, del: !!r.del, u: r.updated })) };
    }
    if (q.a === 'whnext' && String(q.cc || '').trim()) {   // كود الحمولة: كود العميل-رقم تسلسلي لكل عميل (NR-01-001…)
      const cc = String(q.cc).trim(), re = new RegExp('^' + cc.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '-(\\d+)$', 'i');
      let m = 0;
      (await sql("SELECT v->>'code' AS c FROM kv WHERE k='pst_wh' AND del=false")).forEach(r => { const x = re.exec(String(r.c || '').trim()); if (x) m = Math.max(m, +x[1]); });
      return { code: cc + '-' + String(m + 1).padStart(3, '0'), n: m + 1 };
    }
    if (q.a === 'whnext') {   // كود الحمولة الداخلي WH-0001 … (أكبر رقم موجود + 1، بما فيها المحذوفة حتى لا يتكرر)
      let m = 0;
      (await sql("SELECT v->>'code' AS c FROM kv WHERE k='pst_wh'")).forEach(r => { const x = /^WH-(\d+)$/i.exec(r.c || ''); if (x) m = Math.max(m, +x[1]); });
      return { code: 'WH-' + String(m + 1).padStart(4, '0') };
    }
    if (q.a === 'kvput') {
      const ops = Array.isArray(q.ops) ? q.ops.slice(0, 500) : []; let n = 0; const denied = {};
      for (const o of ops) {
        if (!o || KV_KEYS.indexOf(o.k) < 0) continue;
        if (!kvCanWrite(au, o)) { denied[o.k] = 1; continue; }
        const id = String(o.id == null ? '' : o.id).slice(0, 200), now = Date.now();
        if (o.del) { await sql('INSERT INTO kv(k,id,v,del,updated) VALUES($1,$2,NULL,true,$3) ON CONFLICT(k,id) DO UPDATE SET v=NULL,del=true,updated=$3', [o.k, id, now]); if (o.k === 'pst_wh') await dcs.gone(id); n++; continue; }
        const v = JSON.stringify(o.v === undefined ? null : o.v);
        if (o.k === 'pst_log') { await sql('INSERT INTO kv(k,id,v,del,updated) VALUES($1,$2,$3::jsonb,false,$4) ON CONFLICT(k,id) DO NOTHING', [o.k, id, v, now]); n++; continue; }
        if (o.max) await sql(`INSERT INTO kv(k,id,v,del,updated) VALUES($1,$2,$3::jsonb,false,$4) ON CONFLICT(k,id) DO UPDATE SET v=to_jsonb(GREATEST((kv.v#>>'{}')::float8,($3::jsonb#>>'{}')::float8)),del=false,updated=$4`, [o.k, id, v, now]);
        else if (o.isNew) await sql('INSERT INTO kv(k,id,v,del,updated) VALUES($1,$2,$3::jsonb,false,$4) ON CONFLICT(k,id) DO NOTHING', [o.k, id, v, now]);
        else await sql('INSERT INTO kv(k,id,v,del,updated) VALUES($1,$2,$3::jsonb,false,$4) ON CONFLICT(k,id) DO UPDATE SET v=$3::jsonb,del=false,updated=$4', [o.k, id, v, now]);
        n++;
      }
      return { ok: 1, n, denied: Object.keys(denied) };
    }
    return { err: 'أمر غير معروف' };
  }

  // ---------- تخزين الملفات: Vercel Blob (خاص) عند توفره، وإلا قاعدة البيانات (الاحتياطي) ----------
  // الملف الثنائي الأصلي يذهب إلى Blob ويُحفظ مساره في عمود blob؛ فشل الرفع يرجع تلقائياً للقاعدة ويُسجَّل في سجل الأخطاء.
  let blobAd = blob;
  async function bAd() {
    if (blobAd) return blobAd;
    if (!env.BLOB_STORE_ID) return null;
    const m = await import('@vercel/blob');
    return (blobAd = {
      put: (p, buf, ct) => m.put(p, buf, { access: 'private', contentType: ct, addRandomSuffix: false, allowOverwrite: true }),
      get: async p => { const r = await m.get(p, { access: 'private', useCache: false }); return r && r.statusCode === 200 ? Buffer.from(await new Response(r.stream).arrayBuffer()) : null; },
      del: p => m.del(p)
    });
  }
  const fsPut = async (p, b64, mime) => { const a = await bAd(); if (!a) return false; try { await a.put(p, Buffer.from(b64, 'base64'), mime); return true; } catch (e) { await logErr('blob', { a: 'put' }, null, e); return false; } };
  const fsGet = async p => { const a = await bAd(); if (!a) throw new Error('Blob غير مفعّل'); const b = await a.get(p); if (!b) throw new Error('الملف غير موجود في Blob'); return b.toString('base64'); };
  const fsDel = async paths => { const a = await bAd(); if (!a) return; for (const p of paths.filter(Boolean)) { try { await a.del(p); } catch (e) { await logErr('blob', { a: 'del' }, null, e); } } };
  async function xsFilesDel(where, params) {   // حذف ملفات التصدير (سجلاتها وملفاتها في Blob)
    const rows = await sql('SELECT blob FROM xs_file WHERE ' + where, params);
    await sql('DELETE FROM xs_file WHERE ' + where, params);
    await fsDel(rows.map(r => r.blob));
  }
  async function blobApi(q, au) {
    const left = async () => ({ photos: (await sql('SELECT count(*)::int n FROM photos WHERE blob IS NULL AND img IS NOT NULL'))[0].n, files: (await sql('SELECT count(*)::int n FROM xs_file WHERE blob IS NULL AND b64 IS NOT NULL'))[0].n + await dcs.waiting(), inBlob: (await sql('SELECT (SELECT count(*) FROM photos WHERE blob IS NOT NULL)+(SELECT count(*) FROM xs_file WHERE blob IS NOT NULL)+(SELECT count(*) FROM ship_docf WHERE blob IS NOT NULL) AS n'))[0].n });
    const on = !!(await bAd());
    if (q.a === 'blobstat') return Object.assign({ on }, await left());
    if (!on) return { err: 'تخزين Blob غير مفعّل على الخادم' };
    if (!(au.open || au.admin)) return { err: 'النقل للمدير فقط' };
    let moved = 0;
    for (const r of await sql('SELECT id,img FROM photos WHERE blob IS NULL AND img IS NOT NULL LIMIT 4')) {
      const p = 'photos/' + r.id + '.jpg';
      if (await fsPut(p, String(r.img).replace(/^data:image\/jpeg;base64,/, ''), 'image/jpeg')) { await sql('UPDATE photos SET blob=$2, img=NULL WHERE id=$1', [r.id, p]); moved++; }
    }
    for (const r of await sql('SELECT id,mime,b64 FROM xs_file WHERE blob IS NULL AND b64 IS NOT NULL LIMIT 4')) {
      const p = 'xs/' + r.id;
      if (await fsPut(p, r.b64, r.mime)) { await sql('UPDATE xs_file SET blob=$2, b64=NULL WHERE id=$1', [r.id, p]); moved++; }
    }
    moved += await dcs.migrate();
    return Object.assign({ ok: 1, moved }, await left());
  }

  // ---------- صور الحمولات (توثيق داخلي): جدول مستقل لا يتأثر بقفل الشحنة ولا بتعارض الحفظ ----------
  const PH_MAX = 1800000, PH_LIM = 30, isImg = x => typeof x === 'string' && /^data:image\/jpeg;base64,[A-Za-z0-9+\/=]+$/.test(x);
  async function photosApi(q, au) {
    const ship = String(q.ship || '').slice(0, 40), cid = String(q.cid || '').slice(0, 60);
    if (q.a === 'phlist') {
      const rows = await sql('SELECT id,cid,name,who,ts FROM photos WHERE ship=$1 ORDER BY ts ASC', [ship]);
      return { items: rows.map(r => ({ id: r.id, cid: r.cid, name: r.name, by: r.who, ts: r.ts })) };
    }
    if (q.a === 'phget') {
      const r = (await sql('SELECT th,img,blob FROM photos WHERE id=$1', [String(q.id || '')]))[0];
      if (!r) return { err: 'الصورة غير موجودة' };
      if (q.th || !r.blob) return { d: q.th ? r.th : r.img };
      return { d: 'data:image/jpeg;base64,' + await fsGet(r.blob) };
    }
    if (q.a === 'phadd') {
      if (!ship || !cid) return { err: 'بيانات ناقصة' };
      if (!isImg(q.d) || !isImg(q.t) || q.d.length > PH_MAX || q.t.length > 200000) return { err: 'صورة غير صالحة أو كبيرة' };
      if (ship === 'WH') {
        const w = (await sql("SELECT 1 FROM kv WHERE k='pst_wh' AND id=$1 AND coalesce(del,false)=false", [cid]))[0];
        if (!w) return { err: 'حمولة المستودع غير موجودة — احفظها أولاً' };
        if (!can_(au, 'wh')) return { err: 'ليست لديك صلاحية المستودع' };
      } else {
        const sh = (await sql('SELECT data FROM shipments WHERE code=$1', [ship]))[0];
        if (!sh) return { err: 'الشحنة غير موجودة' };
        if (!(sh.data.cons || []).some(c => c.id === cid)) return { err: 'الحمولة غير موجودة — احفظ الشحنة أولاً' };
      }
      const n = (await sql('SELECT count(*)::int AS n FROM photos WHERE ship=$1 AND cid=$2', [ship, cid]))[0].n;
      if (n >= PH_LIM) return { err: 'بلغت الحد الأقصى لصور الحمولة (' + PH_LIM + ')' };
      const id = 'PH-' + crypto.randomUUID().slice(0, 12), ts = Date.now();
      const bp = 'photos/' + id + '.jpg', inBlob = await fsPut(bp, q.d.replace(/^data:image\/jpeg;base64,/, ''), 'image/jpeg');
      await sql('INSERT INTO photos(id,ship,cid,name,who,ts,th,img,blob) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9)', [id, ship, cid, String(q.name || '').slice(0, 80), au.name || '', ts, q.t, inBlob ? null : q.d, inBlob ? bp : null]);
      return { ok: 1, item: { id, cid, name: String(q.name || '').slice(0, 80), by: au.name || '', ts } };
    }
    if (q.a === 'phmove') {
      const f = [String(q.fs || '').slice(0, 40), String(q.fc || '').slice(0, 60)], t = [String(q.ts || '').slice(0, 40), String(q.tc || '').slice(0, 60)];
      if (!f[0] || !f[1] || !t[0] || !t[1]) return { err: 'بيانات ناقصة' };
      await sql('UPDATE photos SET ship=$3,cid=$4 WHERE ship=$1 AND cid=$2', [f[0], f[1], t[0], t[1]]);
      return { ok: 1 };
    }
    if (q.a === 'phdel') {
      const id = String(q.id || ''), r = (await sql('SELECT blob FROM photos WHERE id=$1', [id]))[0];
      await sql('DELETE FROM photos WHERE id=$1', [id]); if (r) await fsDel([r.blob]);
      return { ok: 1 };
    }
    return { err: 'أمر غير معروف' };
  }

  // ---------- نظام ستوك التصديرات ----------
  const XS_FILE_MAX = 4200000, XS_MIME = /^(application\/pdf|image\/jpeg|image\/png)$/, XS_DATE = /^\d{4}-\d{2}-\d{2}$/;
  const xsTb = k => k === 'exp' ? 'xs_exp' : 'xs_inv';
  const xsTxt = (v, n) => String(v == null ? '' : v).trim().slice(0, n || 200);
  // ---------- جدول الرموز الجمركية (HS) ضمن نظام ستوك التصديرات ----------
  const hsDig = s => String(s == null ? '' : s).replace(/[٠-٩]/g, d => '٠١٢٣٤٥٦٧٨٩'.indexOf(d)).replace(/[۰-۹]/g, d => '۰۱۲۳۴۵۶۷۸۹'.indexOf(d));
  const hsId = s => hsDig(s).replace(/[^0-9]/g, '');
  const hsNm = s => String(s == null ? '' : s).normalize('NFKC').replace(/[ً-ٟـ]/g, '').replace(/[أإآٱ]/g, 'ا').replace(/ى/g, 'ي').replace(/ة/g, 'ه').replace(/\s+/g, ' ').trim().toLowerCase();
  function hsClean(r) {   // يعيد { id, d } أو { why }
    const code = xsTxt(hsDig(r && r.code), 20), id = hsId(code);
    if (!/^\d{4,14}$/.test(id)) return { why: 'الرمز الجمركي يجب أن يتكون من 4 إلى 14 رقماً' };
    const name = xsTxt(r.name, 200); if (!name) return { why: 'وصف المادة مطلوب' };
    return { id: id + '|' + hsNm(name), d: { code, name, nameEn: xsTxt(r.nameEn, 200), unit: xsTxt(r.unit, 20), notes: xsTxt(r.notes, 300) } };
  }
  async function hsUpsert(rows, update) {   // دفعات متعددة الصفوف؛ الأخير يغلب عند تكرار الرمز في الملف نفسه
    const M = new Map(), bad = []; let skippedDup = 0;
    rows.slice(0, 5000).forEach((r, i) => { const x = hsClean(r); if (x.why) bad.push({ row: i + 1, why: x.why }); else { if (M.has(x.id)) skippedDup++; M.set(x.id, x.d); } });
    const ids = [...M.keys()], have = new Set();
    for (let i = 0; i < ids.length; i += 500) (await sql('SELECT id FROM xs_hs WHERE id = ANY($1::text[])', [ids.slice(i, i + 500)])).forEach(r => have.add(r.id));
    const todo = update ? ids : ids.filter(id => !have.has(id));
    for (let i = 0; i < todo.length; i += 200) {
      const ch = todo.slice(i, i + 200), ph = [], vals = [], now = Date.now();
      ch.forEach((id, k) => { ph.push('($' + (k * 3 + 1) + ',$' + (k * 3 + 2) + ',$' + (k * 3 + 3) + '::jsonb)'); vals.push(id, now, JSON.stringify(M.get(id))); });
      await sql('INSERT INTO xs_hs(id,updated,data) VALUES' + ph.join(',') + ' ON CONFLICT(id) DO UPDATE SET updated=excluded.updated,data=excluded.data', vals);
    }
    const added = todo.filter(id => !have.has(id)).length;
    return { added, updated: update ? ids.filter(id => have.has(id)).length : 0, skipped: ids.length - todo.length, dup: skippedDup, bad: bad.slice(0, 50), badN: bad.length };
  }
  async function xsApi(q, au) {
    if (q.a === 'xshslist') return { items: (await sql('SELECT id,data FROM xs_hs ORDER BY id')).map(r => Object.assign({}, r.data, { id: r.id })) };
    if (q.a === 'xshssave') {
      const x = hsClean(q); if (x.why) return { err: x.why };
      const oldId = q.id ? String(q.id) : '';
      if (oldId && oldId !== x.id) {
        if ((await sql('SELECT 1 FROM xs_hs WHERE id=$1', [x.id])).length) return { err: 'هذا الرمز بنفس الوصف مسجّل مسبقاً' };
        await sql('DELETE FROM xs_hs WHERE id=$1', [oldId]);
      } else if (!oldId && (await sql('SELECT 1 FROM xs_hs WHERE id=$1', [x.id])).length) return { err: 'هذا الرمز بنفس الوصف مسجّل مسبقاً' };
      await sql('INSERT INTO xs_hs(id,updated,data) VALUES($1,$2,$3::jsonb) ON CONFLICT(id) DO UPDATE SET updated=$2,data=$3::jsonb', [x.id, Date.now(), JSON.stringify(x.d)]);
      return { ok: 1, item: Object.assign({}, x.d, { id: x.id }) };
    }
    if (q.a === 'xshsclear') {   // حذف كل الرموز: يتطلب تأكيداً صريحاً ويأخذ نسخة أمان قبله
      if (q.confirm !== true) return { err: 'يلزم تأكيد الحذف' };
      const n = (await sql('SELECT count(*)::int n FROM xs_hs'))[0].n;
      if (n) { await takeSnap('pre-clear'); await sql('DELETE FROM xs_hs'); }
      return { ok: 1, deleted: n };
    }
    if (q.a === 'xshsdel') { await sql('DELETE FROM xs_hs WHERE id=$1', [String(q.id || '')]); return { ok: 1 }; }
    if (q.a === 'xshsimport') {
      if (!Array.isArray(q.rows)) return { err: 'لا توجد صفوف للاستيراد' };
      return Object.assign({ ok: 1 }, await hsUpsert(q.rows, q.update !== false));
    }
    if (q.a === 'xslist') {
      await xsFilesDel("owner='' AND ts < $1", [Date.now() - 86400000]);
      const inv = (await sql('SELECT id,data FROM xs_inv ORDER BY id')).map(r => Object.assign({}, r.data, { id: r.id }));
      const exp = (await sql('SELECT id,data FROM xs_exp ORDER BY id')).map(r => Object.assign({}, r.data, { id: r.id }));
      return { inv, exp };
    }
    if (q.a === 'xsfput') {
      const mime = xsTxt(q.mime, 60), b64 = String(q.d || '');
      if (!XS_MIME.test(mime) || !/^[A-Za-z0-9+\/=]+$/.test(b64)) return { err: 'ملف غير مدعوم (PDF أو صورة فقط)' };
      if (b64.length > XS_FILE_MAX) return { err: 'الملف أكبر من 3 ميغابايت' };
      const id = 'XF-' + crypto.randomUUID().slice(0, 12), size = Math.floor(b64.length * 3 / 4);
      const bp = 'xs/' + id, inBlob = await fsPut(bp, b64, mime);
      await sql("INSERT INTO xs_file(id,owner,name,mime,size,ts,b64,blob) VALUES($1,'',$2,$3,$4,$5,$6,$7)", [id, xsTxt(q.name, 120), mime, size, Date.now(), inBlob ? null : b64, inBlob ? bp : null]);
      return { ok: 1, file: { id, name: xsTxt(q.name, 120), mime, size } };
    }
    if (q.a === 'xsfget') {
      const r = (await sql('SELECT name,mime,b64,blob FROM xs_file WHERE id=$1', [xsTxt(q.id, 40)]))[0];
      return r ? { name: r.name, mime: r.mime, d: r.blob ? await fsGet(r.blob) : r.b64 } : { err: 'الملف غير موجود' };
    }
    const k = q.k === 'exp' ? 'exp' : 'inv', tb = xsTb(k), prefix = k === 'exp' ? 'XE' : 'XI';
    if (q.a === 'xsdel') {
      const id = xsTxt(q.id, 40);
      if (k === 'inv') {
        const used = (await sql('SELECT id,data FROM xs_exp')).filter(r => (r.data.lines || []).some(l => l.inv === id));
        if (used.length) return { err: 'الفاتورة مرتبطة بسجل تصدير (' + used.map(r => r.id).join('، ') + ') — احذف السجل أو أزلها منه أولاً' };
      }
      if (k === 'exp') { const o = (await sql('SELECT data FROM xs_exp WHERE id=$1', [id]))[0]; if (o && o.data.posted) return { err: 'السجل مرحَّل — ألغِ الترحيل أولاً' }; }
      await sql('DELETE FROM ' + tb + ' WHERE id=$1', [id]);
      await xsFilesDel('owner=$1', [id]);
      return { ok: 1 };
    }
    if (q.a === 'xsclose') {   // إغلاق/إعادة فتح فاتورة تصدير يدوياً (تحويل المتبقي لبيع محلي، أو غير ذلك)
      const id = xsTxt(q.id, 40), r = (await sql('SELECT data FROM xs_inv WHERE id=$1', [id]))[0];
      if (!r) return { err: 'الفاتورة غير موجودة' };
      const d = r.data; d.hist = d.hist || [];
      if (q.open) { delete d.closed; d.hist.push({ ts: Date.now(), by: au.name || '', w: 'أُعيد فتح الفاتورة' }); }
      else { d.closed = { how: xsTxt(q.how, 20) || 'manual', note: xsTxt(q.note, 400), ts: Date.now(), by: au.name || '' }; d.hist.push({ ts: Date.now(), by: au.name || '', w: 'أُغلقت الفاتورة' }); }
      d.ver = (+d.ver || 0) + 1;
      await sql('UPDATE xs_inv SET updated=$2,data=$3::jsonb WHERE id=$1', [id, Date.now(), JSON.stringify(d)]);
      return { ok: 1, d: Object.assign({}, d, { id }) };
    }
    if (q.a === 'xsrestore') {   // استعادة من النسخة الاحتياطية (دمج أو استبدال) — على دفعات
      if (!(au.open || au.admin || (au.perms || []).indexOf('backup') >= 0)) return { err: 'لا تملك صلاحية هذه العملية' };
      const rep = q.mode === 'replace';
      if (rep && q.wipe) { await sql('DELETE FROM xs_inv'); await sql('DELETE FROM xs_exp'); await sql('DELETE FROM xs_hs'); await xsFilesDel('true', []); }
      let added = 0, upd = 0, files = 0;
      if (Array.isArray(q.hs) && q.hs.length) { const h = await hsUpsert(q.hs, false); added += h.added; }
      const ok = { inv: /^XI-\d{1,9}$/, exp: /^XE-\d{1,9}$/ };
      for (const kind of ['inv', 'exp']) {
        for (const r of (Array.isArray(q[kind]) ? q[kind] : []).slice(0, 5000)) {
          if (!r || !ok[kind].test(String(r.id || ''))) continue;
          const d = Object.assign({}, r); delete d.id;
          const cur = (await sql('SELECT data FROM xs_' + kind + ' WHERE id=$1', [r.id]))[0];
          if (!cur) { await sql('INSERT INTO xs_' + kind + '(id,updated,data) VALUES($1,$2,$3::jsonb)', [r.id, Date.now(), JSON.stringify(d)]); added++; }
          else if ((+d.ver || 0) > (+cur.data.ver || 0)) { await sql('UPDATE xs_' + kind + ' SET updated=$2,data=$3::jsonb WHERE id=$1', [r.id, Date.now(), JSON.stringify(d)]); upd++; }
        }
      }
      for (const f of (Array.isArray(q.files) ? q.files : []).slice(0, 200)) {
        if (!f || !/^XF-[A-Za-z0-9-]{1,40}$/.test(String(f.id || '')) || !XS_MIME.test(String(f.mime || '')) || !/^[A-Za-z0-9+\/=]+$/.test(String(f.d || '')) || String(f.d).length > XS_FILE_MAX) continue;
        const bp = 'xs/' + f.id, inBlob = (await sql('SELECT 1 FROM xs_file WHERE id=$1', [f.id])).length ? false : await fsPut(bp, f.d, f.mime);
        const n = (await sql("INSERT INTO xs_file(id,owner,name,mime,size,ts,b64,blob) VALUES($1,$2,$3,$4,$5,$6,$7,$8) ON CONFLICT(id) DO NOTHING RETURNING id", [f.id, xsTxt(f.owner, 40), xsTxt(f.name, 120), f.mime, Math.floor(String(f.d).length * 3 / 4), Date.now(), inBlob ? null : f.d, inBlob ? bp : null])).length;
        files += n;
      }
      return { ok: 1, added, upd, files };
    }
    if (q.a === 'xspost') {   // ترحيل وقفل سجل التصدير (أو إلغاء الترحيل)
      const id = xsTxt(q.id, 40), r = (await sql('SELECT data FROM xs_exp WHERE id=$1', [id]))[0];
      if (!r) return { err: 'السجل غير موجود' };
      const d = r.data; d.hist = (d.hist || []).slice(-40);
      if (q.post) {
        if (d.posted) return { err: 'السجل مرحَّل أصلاً' };
        if (!(d.lines || []).length) return { err: 'أضف فاتورة واحدة على الأقل قبل الترحيل' };
        const invs = {}; (await sql('SELECT id,data FROM xs_inv')).forEach(x => invs[x.id] = x.data);
        const others = (await sql('SELECT id,data FROM xs_exp WHERE id<>$1', [id])).filter(x => x.data.posted);
        for (const l of d.lines) {
          const inv = invs[l.inv]; if (!inv) return { err: 'فاتورة غير موجودة في السجل' };
          if (inv.closed) return { err: 'الفاتورة ' + inv.no + ' مُغلقة' };
          const full = others.find(x => (x.data.lines || []).some(y => y.inv === l.inv && y.mode === 'full'));
          if (full) return { err: 'الفاتورة ' + inv.no + ' مصدَّرة بالكامل في السجل ' + full.id };
        }
        d.posted = true; d.postedAt = new Date().toISOString().slice(0, 10); d.postedBy = au.name || '';
        d.hist.push({ ts: Date.now(), by: au.name || '', w: 'ترحيل وقفل' });
      } else {
        if (!d.posted) return { err: 'السجل غير مرحَّل' };
        delete d.posted; delete d.postedAt; delete d.postedBy;
        d.hist.push({ ts: Date.now(), by: au.name || '', w: 'إلغاء الترحيل' });
      }
      d.ver = (+d.ver || 0) + 1;
      await sql('UPDATE xs_exp SET updated=$2,data=$3::jsonb WHERE id=$1', [id, Date.now(), JSON.stringify(d)]);
      return { ok: 1, d: Object.assign({}, d, { id }) };
    }
    if (q.a === 'xssave') {
      const nd = q.d || {}, files = (Array.isArray(nd.files) ? nd.files : []).slice(0, 12).map(f => ({ id: xsTxt(f.id, 40), name: xsTxt(f.name, 120), mime: xsTxt(f.mime, 60), size: +f.size || 0 }));
      let d, id = xsTxt(q.id, 40);
      const old = id ? (await sql('SELECT data FROM xs_' + (k === 'exp' ? 'exp' : 'inv') + ' WHERE id=$1', [id]))[0] : null;
      if (k === 'inv') {
        d = { no: xsTxt(nd.no, 60), supplier: xsTxt(nd.supplier, 120), customer: xsTxt(nd.customer, 120), kind: nd.kind === 'exp' ? 'exp' : 'dom', date: xsTxt(nd.date, 10), due: xsTxt(nd.due, 10), cur: xsTxt(nd.cur, 8), total: +nd.total || 0, notes: xsTxt(nd.notes, 1000), files };
        if (!d.no) return { err: 'اكتب رقم الفاتورة' };
        if (!d.supplier) return { err: 'اكتب اسم المورد' };
        if (!d.customer) return { err: 'اكتب اسم العميل' };
        if (!XS_DATE.test(d.date)) return { err: 'تاريخ الإصدار مطلوب' };
        if (d.kind === 'exp' && !XS_DATE.test(d.due)) return { err: 'حدد مهلة التصدير' };
        if (d.kind !== 'exp') d.due = '';
        const dup = (await sql('SELECT id,data FROM xs_inv')).find(r => r.id !== id && String(r.data.supplier).toLowerCase() === d.supplier.toLowerCase() && String(r.data.no).toLowerCase() === d.no.toLowerCase());
        if (dup) return { err: 'رقم الفاتورة مسجل لنفس المورد (' + dup.id + ')' };
        if (old && old.data.closed) d.closed = old.data.closed;
      } else if (old && old.data.posted) {   // سجل مرحَّل: لا يتغير إلا البيان الجمركي والملاحظات والمرفقات
        d = Object.assign({}, old.data, { decl: xsTxt(nd.decl, 80), notes: xsTxt(nd.notes, 1000), files });
      } else {
        d = { ref: xsTxt(nd.ref, 120), date: xsTxt(nd.date, 10), decl: xsTxt(nd.decl, 80), notes: xsTxt(nd.notes, 1000), files, lines: [] };
        if (!d.ref) return { err: 'اكتب اسم/رقم الشحنة أو التصديرة' };
        if (!XS_DATE.test(d.date)) return { err: 'تاريخ التصدير مطلوب' };
        const invs = {}; (await sql('SELECT id,data FROM xs_inv')).forEach(r => invs[r.id] = r.data);
        const seen = {};
        for (const l of (Array.isArray(nd.lines) ? nd.lines : [])) {
          const iv = xsTxt(l.inv, 40), inv = invs[iv];
          if (!inv) return { err: 'فاتورة غير موجودة في السجل' };
          if (seen[iv]) return { err: 'الفاتورة ' + inv.no + ' مكررة في السجل' };
          seen[iv] = 1;
          const mode = l.mode === 'part' ? 'part' : 'full', out = xsTxt(l.out, 600), rest = xsTxt(l.rest, 600);
          if (mode === 'part' && !out) return { err: 'اكتب ما تم تصديره من الفاتورة ' + inv.no };
          if (mode === 'part' && !rest) return { err: 'اكتب المتبقي من الفاتورة ' + inv.no };
          d.lines.push({ inv: iv, mode, out, rest: mode === 'part' ? rest : '' });
        }
        if (!d.lines.length) return { err: 'أضف فاتورة واحدة على الأقل' };
      }
      d.hist = ((old && old.data.hist) || []).slice(-40);
      d.hist.push({ ts: Date.now(), by: au.name || '', w: old ? 'تعديل' : 'إنشاء' });
      d.ver = (+(old && old.data.ver) || 0) + 1;
      if (old && (+nd.ver || 0) !== (+old.data.ver || 0) && !q.force) return { err: 'conflict' };
      if (!old) {
        let m = 0; const re = new RegExp('^' + prefix + '-(\\d+)$');
        (await sql('SELECT id FROM ' + tb)).forEach(r => { const x = re.exec(r.id); if (x) m = Math.max(m, +x[1]); });
        id = prefix + '-' + String(m + 1).padStart(4, '0');
      }
      await sql('INSERT INTO ' + tb + '(id,updated,data) VALUES($1,$2,$3::jsonb) ON CONFLICT(id) DO UPDATE SET updated=$2,data=$3::jsonb', [id, Date.now(), JSON.stringify(d)]);
      const keep = files.map(f => f.id);
      await sql("UPDATE xs_file SET owner=$1 WHERE id = ANY($2::text[]) AND (owner='' OR owner=$1)", [id, keep]);
      await xsFilesDel('owner=$1 AND NOT (id = ANY($2::text[]))', [id, keep]);
      return { ok: 1, d: Object.assign({}, d, { id }) };
    }
    return { err: 'أمر غير معروف' };
  }

  // ---------- مراقبة الأخطاء ----------
  async function logErr(kind, q, au, e, extra) {
    try {
      const id = Date.now().toString(36) + crypto.randomUUID().slice(0, 6), msg = String(e && e.message || e || '').slice(0, 400);
      console.error('[portist]', kind, q && q.a, msg);
      await sql('INSERT INTO syslog(id,ts,kind,a,who,msg,info) VALUES($1,$2,$3,$4,$5,$6,$7)', [id, Date.now(), kind, String((q && q.a) || '').slice(0, 40), String((au && au.user) || '').slice(0, 60), msg, String(extra || (e && e.stack) || '').slice(0, 1500)]);
      await sql('DELETE FROM syslog WHERE id NOT IN (SELECT id FROM syslog ORDER BY ts DESC LIMIT 300)');
    } catch (x) { /* لا نكسر الطلب بسبب فشل التسجيل */ }
  }
  // ---------- النسخ التلقائية للخادم ----------
  const SNAP = { invoices: { c: ['code', 'rcv', 'date', 'total', 'cur', 'updated', 'data', 'status', 'paid'], j: ['data'] }, receipts: { c: ['code', 'rcv', 'date', 'total', 'cur', 'updated', 'data', 'status', 'paid'], j: ['data'] }, shipments: { c: ['code', 'status', 'customers', 'eta', 'updated', 'data'], j: ['data'] }, kv: { c: ['k', 'id', 'v', 'del', 'updated'], j: ['v'] }, xs_inv: { c: ['id', 'updated', 'data'], j: ['data'] }, xs_exp: { c: ['id', 'updated', 'data'], j: ['data'] }, xs_hs: { c: ['id', 'updated', 'data'], j: ['data'] } };
  async function takeSnap(kind) {
    const T = {}, n = {};
    for (const t of Object.keys(SNAP)) { T[t] = await sql('SELECT * FROM ' + t); n[t] = T[t].length; }
    const raw = Buffer.from(JSON.stringify({ v: 1, at: new Date().toISOString(), t: T })), gz = zlib.gzipSync(raw).toString('base64'), id = 'SN-' + Date.now().toString(36);
    await sql('INSERT INTO snaps(id,ts,kind,n,size,gz) VALUES($1,$2,$3,$4::jsonb,$5,$6)', [id, Date.now(), kind, JSON.stringify(n), raw.length, gz]);
    const keep = kind === 'auto' ? 14 : 10;
    await sql('DELETE FROM snaps WHERE kind=$1 AND id NOT IN (SELECT id FROM snaps WHERE kind=$1 ORDER BY ts DESC LIMIT ' + keep + ')', [kind]);
    return { id, n, size: raw.length };
  }
  let snapChk = 0;
  async function maybeSnap() {
    if (env.__TEST && !env.SNAP_TEST) return;
    if (Date.now() - snapChk < 600000) return; snapChk = Date.now();
    try { const last = +(await getProp('SNAP_AT') || 0); if (Date.now() - last > 22 * 3600e3) { await setProp('SNAP_AT', String(Date.now())); await takeSnap('auto'); } }
    catch (e) { await logErr('snapshot', null, null, e); }
  }
  async function opsApi(q, au) {
    if (q.a === 'syslog') return { items: (await sql('SELECT id,ts,kind,a,who,msg,info FROM syslog ORDER BY ts DESC LIMIT 100')).map(r => ({ id: r.id, ts: r.ts, kind: r.kind, a: r.a, who: r.who, msg: r.msg, info: r.info })) };
    if (q.a === 'sysclear') { await sql('DELETE FROM syslog'); return { ok: 1 }; }
    if (q.a === 'snaplist') return { items: (await sql('SELECT id,ts,kind,n,size FROM snaps ORDER BY ts DESC')).map(r => ({ id: r.id, ts: r.ts, kind: r.kind, n: r.n, size: r.size })) };
    if (q.a === 'snapnow') return Object.assign({ ok: 1 }, await takeSnap('manual'));
    if (q.a === 'snapget') { const r = (await sql('SELECT gz FROM snaps WHERE id=$1', [xsTxt(q.id, 40)]))[0]; return r ? { gz: r.gz } : { err: 'النسخة غير موجودة' }; }
    if (q.a === 'resetall') {   // تصفير بيانات الخادم (للمدير فقط) بعد أخذ نسخة أمان
      if (!(au.open || au.admin)) return { err: 'التصفير للمدير فقط' };
      const snap = await takeSnap('pre-reset'), now = Date.now(), out = {};
      const ph = await sql('SELECT blob FROM photos WHERE blob IS NOT NULL'); await fsDel(ph.map(r => r.blob));
      for (const t of ['invoices', 'receipts', 'shipments', 'photos', 'xs_inv', 'xs_exp', 'xs_hs', 'messages', 'msg_reads', 'tasks', 'chats']) { out[t] = (await sql('DELETE FROM ' + t + ' RETURNING 1')).length; }
      await xsFilesDel('true', []); await dcs.wipe();
      const keys = ['pst_cust', 'pst_prod', 'pst_dseq', 'pst_icost', 'pst_wh', 'pst_qt', 'pst_cod'].concat(q.settings ? ['pst_tpl', 'pst_cols', 'pst_foot', 'pst_stamp', 'pst_lang', 'pst_rpage', 'pst_curr', 'pst_revpol'] : []);
      out.kv = (await sql('UPDATE kv SET v=NULL, del=true, updated=$1 WHERE k = ANY($2::text[]) AND del=false RETURNING 1', [now, keys])).length;
      out.dlv = (await sql("DELETE FROM kv WHERE k='pst_dlv' RETURNING 1")).length;   // ترقيم الإشعارات يبدأ من جديد كالشحنات
      return { ok: 1, snap: snap.id, deleted: out };
    }
    if (q.a === 'snaprestore') {
      if (!(au.open || au.admin)) return { err: 'استعادة النسخ للمدير فقط' };
      const r = (await sql('SELECT gz FROM snaps WHERE id=$1', [xsTxt(q.id, 40)]))[0]; if (!r) return { err: 'النسخة غير موجودة' };
      const snap = JSON.parse(zlib.gunzipSync(Buffer.from(r.gz, 'base64')).toString('utf8')), out = {};
      await takeSnap('pre-restore');   // نسخة أمان قبل الاستبدال
      for (const t of Object.keys(SNAP)) {
        const rows = snap.t && snap.t[t]; if (!Array.isArray(rows)) continue;
        const { c: cols, j } = SNAP[t]; await sql('DELETE FROM ' + t);
        for (let i = 0; i < rows.length; i += 100) {
          const ch = rows.slice(i, i + 100), ph = [], vals = [];
          ch.forEach((row, ri) => { ph.push('(' + cols.map((cn, ci) => '$' + (ri * cols.length + ci + 1) + (j.indexOf(cn) >= 0 ? '::jsonb' : '')).join(',') + ')'); cols.forEach(cn => vals.push(j.indexOf(cn) >= 0 ? (row[cn] == null ? null : JSON.stringify(row[cn])) : row[cn])); });
          await sql('INSERT INTO ' + t + '(' + cols.join(',') + ') VALUES' + ph.join(','), vals);
        }
        out[t] = rows.length;
      }
      return { ok: 1, restored: out };
    }
    return { err: 'أمر غير معروف' };
  }
  async function errRep(q, au) {
    const n = (await sql("SELECT count(*)::int AS n FROM syslog WHERE kind='client' AND who=$1 AND ts>$2", [String(au.user || ''), Date.now() - 60000]))[0].n;
    if (n >= 5) return { ok: 1 };
    await logErr('client', q, au, { message: String(q.msg || '').slice(0, 300) }, String(q.stack || '').slice(0, 1200));
    return { ok: 1 };
  }


  // ---------- بوابة العميل: قراءة فقط، ومحصورة بالعملاء المربوطين بالحساب (الفلترة هنا على الخادم) ----------
  const nkS = n => String(n == null ? '' : n).replace(/[ً-ٟـ]/g, '').replace(/[أإآٱ]/g, 'ا').replace(/ى/g, 'ي').replace(/ة/g, 'ه').replace(/\s+/g, ' ').trim().toLowerCase();
  async function ptlScope(au) {
    const ids = new Set(au.custIds || []), names = new Set(), codes = new Set(), cust = [];
    for (const r of await sql("SELECT id,v FROM kv WHERE k='pst_cust' AND del=false")) {
      if (!ids.has(r.id) || !r.v) continue;
      cust.push({ id: r.id, name: r.v.name || '', code: r.v.code || '' });
      [r.v.name].concat(r.v.aliases || []).forEach(n => { const k = nkS(n); if (k) names.add(k); });
      if (r.v.code) codes.add(nkS(r.v.code));
    }
    return { cust, names, codes, fin: !!au.fin };
  }
  const pDone = c => (c.dl || []).reduce((a, x) => a + (+x.pk || 0), 0), pStat = d => ((d.cons || []).length && (d.cons || []).every(c => (+c.pk || 0) > 0 && pDone(c) >= (+c.pk || 0))) ? 'dn' : (d.st === 'dn' ? 'cu' : (d.st || ''));
  const ptlOwnDoc = (d, sc) => !!d && (sc.names.has(nkS(d.rcv)) || (!!d.cref && sc.codes.has(nkS(d.cref))));
  // حمولات المستودع الخاصة بالعميل والتي لم تُحمَّل في شحنة بعد
  async function ptlWh(sc, au) {
    const ids = new Set(au.custIds || []), out = [], loaded = new Set();
    for (const r of await sql('SELECT data FROM shipments')) (r.data.cons || []).forEach(c => { if (c.wid) loaded.add(c.wid); });
    for (const r of await sql("SELECT id,v FROM kv WHERE k='pst_wh' AND del=false")) {
      const v = r.v || {};
      if (!(sc.names.has(nkS(v.cu)) || (v.ci && ids.has(v.ci)))) continue;
      if (loaded.has(r.id)) continue;
      let pk = 0, cbm = 0, kg = 0; (v.lines || []).forEach(l => { pk += +l.n || 0; cbm += (+l.n || 0) * (+l.l || 0) * (+l.w || 0) * (+l.h || 0) / 1e6; kg += +l.kg || 0; });
      const o = { id: r.id, code: v.code || '', date: v.date || '', cust: v.cu || '', goods: v.goods || '', pk, cbm: Math.round(cbm * 1000) / 1000, kg: Math.round(kg * 100) / 100, rcN: v.rcN || '', rcC: v.rcC || '' };
      if (sc.fin && +v.pr > 0) { o.pr = +v.pr; o.pd = +v.pd || 0; o.cur = v.pcu || ''; }
      out.push(o);
    }
    return out.sort((a, b) => String(b.date).localeCompare(String(a.date)));
  }
  async function portalApi(q, au) {
    const sc = await ptlScope(au);
    if (q.a === 'ptl') {
      const ships = [];
      for (const r of await sql('SELECT code,data FROM shipments ORDER BY updated DESC')) {
        const d = r.data || {}, all = d.cons || [];
        const mine = all.filter(c => sc.names.has(nkS(c.cust)));
        if (!mine.length) continue;
        const tc = all.reduce((a, c) => a + (+c.cbm || 0), 0), fr = +d.freight || 0;
        ships.push({
          code: r.code, mode: d.mode || '', bl: d.bl || '', cont: d.cont || '', car: d.car || '', from: d.from || '', to: d.to || '', sd: d.sd || '', eta: d.eta || '', st: pStat(d), hist: (d.hist || []).map(h => ({ st: h.st, date: h.date })),
          cons: mine.map(c => {
            const o = { id: c.id, cust: c.cust || '', goods: c.goods || '', pk: c.pk || '', cbm: c.cbm || '', kg: c.kg || '', rcN: c.rcN || '', rcC: c.rcC || '', wcode: c.wcode || '', done: pDone(c), dl: (c.dl || []).map(x => ({ no: x.no || '', date: x.date || '', n: +x.pk || 0, by: x.by || '' })) };
            if (sc.fin) { o.inv = c.inv || ''; o.share = String(c.sm == null ? '' : c.sm).trim() !== '' ? +c.sm || 0 : (tc ? fr * (+c.cbm || 0) / tc : 0); o.cur = d.cur || ''; }
            return o;
          })
        });
      }
      const out = { cust: sc.cust, fin: sc.fin, ships, wh: await ptlWh(sc, au) };
      if (sc.fin) {
        const inv = [], rc = [], bal = {}, cr = await credits();
        for (const r of await sql("SELECT code,data FROM invoices WHERE status NOT IN ('draft','void')")) {
          const d = r.data || {}; if (!ptlOwnDoc(d, sc)) continue;
          const t = +d.t || 0, pd = +d.pd || 0, cur = d.cur || '$';
          inv.push({ code: r.code, date: d.date || '', t, pd, cur, st: d.st || '', due: d.due || '', ship: d.ship || '', rcv: d.rcv || '', cr: cr[r.code] || 0, note: d.note || '', ref: d.ref || '' });
          bal[cur] = bal[cur] || { t: 0, pd: 0 }; bal[cur].t += t; bal[cur].pd += pd;
        }
        for (const r of await sql("SELECT code,data FROM receipts WHERE status<>'void'")) {
          const d = r.data || {}; if (!ptlOwnDoc(d, sc)) continue;
          rc.push({ code: r.code, date: d.date || '', t: +d.t || 0, cur: d.cur || '$', rcv: d.rcv || '' });
        }
        out.inv = inv; out.rc = rc; out.bal = bal;
      }
      return out;
    }
    if (q.a === 'ptlinv') {
      if (!sc.fin) return { err: 'لا تملك صلاحية هذه العملية' };
      const r = (await sql("SELECT code,data FROM invoices WHERE code=$1 AND status NOT IN ('draft','void')", [String(q.code || '')]))[0];
      if (!r || !ptlOwnDoc(r.data, sc)) return { err: 'غير موجود' };
      const d = r.data;
      return { d: { code: r.code, date: d.date, rcv: d.rcv, cur: d.cur, t: d.t, pd: d.pd, st: d.st, due: d.due, notes: d.notes, rows: d.rows, cols: d.cols, ship: d.ship, cr: (await credits([r.code]))[r.code] || 0, note: d.note || '', ref: d.ref || '' } };
    }
    if (q.a === 'ptlph' || q.a === 'ptlphget') {
      const whOf = async () => (await ptlWh(sc, au)).map(x => x.id);
      const shipOf = async code => { if (code === 'WH') return whOf(); const r = (await sql('SELECT data FROM shipments WHERE code=$1', [code]))[0]; return r ? (r.data.cons || []).filter(c => sc.names.has(nkS(c.cust))).map(c => c.id) : []; };
      if (q.a === 'ptlph') {
        const mine = await shipOf(String(q.ship || '').slice(0, 40));
        return { items: (await sql('SELECT id,cid,name,ts FROM photos WHERE ship=$1 ORDER BY ts ASC', [String(q.ship || '').slice(0, 40)])).filter(r => mine.indexOf(r.cid) >= 0).map(r => ({ id: r.id, cid: r.cid, name: r.name, ts: r.ts })) };
      }
      const r = (await sql('SELECT ship,cid,th,img,blob FROM photos WHERE id=$1', [String(q.id || '')]))[0];
      if (!r || (await shipOf(r.ship)).indexOf(r.cid) < 0) return { err: 'الصورة غير موجودة' };
      if (q.th || !r.blob) return { d: q.th ? r.th : r.img };
      return { d: 'data:image/jpeg;base64,' + await fsGet(r.blob) };
    }
    return { err: 'أمر غير معروف' };
  }

  // ---------- التعليقات والمهام (داخلية للموظفين فقط: حساب العميل محظور من كل أوامرها) ----------
  // vis: عمود محجوز لمرحلة لاحقة (دردشة/تعليقات للعميل). حالياً كل شيء 'int' ولا يصل للبوابة أبداً.
  const CM_MOD = { shipment: ['ship', 'deliver', 'cost', 'wh'], wh: ['wh'], invoice: ['inv'], receipt: ['rc'], customer: ['cust', 'inv', 'ship'], task: [] };
  const hasP = (au, ps) => !!au && (au.open || au.admin || [].concat(ps).some(p => (au.perms || []).indexOf(p) >= 0));

  // ---------- الإشعارات الخارجية: المتصفح (Web Push) وتطبيق أندرويد (Firebase، في lib/fcm.js) ----------
  // جدول push_subs لهما معاً: ep للمتصفح رابطه، وللجوال fcm: ثم رقمه لدى Firebase
  const SH_LBL = { ld: 'محمّلة', tr: 'في الطريق', ar: 'وصلت', cu: 'في التخليص الجمركي', dn: 'سُلّمت' };
  let WP = null; const webpush = () => WP || (WP = require('web-push'));
  async function vapid() {
    let v = null; try { v = JSON.parse((await getProp('vapid')) || 'null'); } catch (e) { }
    if (!v || !v.pub) { const k = webpush().generateVAPIDKeys(); v = { pub: k.publicKey, pri: k.privateKey }; await setProp('vapid', JSON.stringify(v)); }
    return v;
  }
  const fcm = makeFcm(env), PH = 'fcm:', FCM_LOG = {};
  const isPhone = x => x.ep.startsWith(PH);
  /** مشكلة المفتاح تظهر في سجل أخطاء النظام، مرة في الساعة */
  async function fcmBad(e) { const c = e.code || 'x', now = Date.now(); if (c !== 'none' && now - (FCM_LOG[c] || 0) > 36e5) { FCM_LOG[c] = now; await logErr('server', { a: 'fcm' }, null, e); } return e.message; }
  /** يعيد نص المشكلة، أو فارغاً إن قبلها Google */
  async function toPhone(ep, data) {
    try {
      const r = await fcm.send(ep.slice(PH.length), data); if (!r.gone) return '';
      await sql('DELETE FROM push_subs WHERE ep=$1', [ep]); return 'لم يعد هذا الجوال مسجّلاً لدى Google. أغلق التطبيق وافتحه ثم حاول من جديد';
    } catch (e) { return fcmBad(e); }
  }
  async function toWeb(subs, body) {
    const v = await vapid(), opt = { vapidDetails: { subject: env.VAPID_SUBJECT || 'https://portisttrackingsys.vercel.app', publicKey: v.pub, privateKey: v.pri }, TTL: 86400, urgency: 'high', timeout: 5000 };
    await Promise.allSettled(subs.map(x => webpush().sendNotification(x.sub, body, opt).catch(async e => { if (e && (e.statusCode === 404 || e.statusCode === 410)) await sql('DELETE FROM push_subs WHERE ep=$1', [x.ep]); })));
  }
  /** p.app: ما يصل إلى تطبيق الجوال، نوع الخبر ورقمه بلا أسماء ولا مبالغ. من دونه لا يُرسل إلى الجوالات شيء */
  async function notify(uids, p) {   // لا يرمي أبداً: الإشعار تحسين وليس شرطاً لنجاح العملية
    try {
      uids = [...new Set([].concat(uids))].filter(Boolean).slice(0, 200); if (!uids.length) return;
      const subs = await sql('SELECT ep,sub,uid FROM push_subs WHERE uid IN (' + uids.map((_, i) => '$' + (i + 1)).join(',') + ')', uids), web = subs.filter(x => !isPhone(x)), phones = p.app && fcm.on ? subs.filter(isPhone) : [];
      const body = JSON.stringify({ title: String(p.title || 'Portist').slice(0, 80), body: String(p.body || '').slice(0, 160), url: p.url || '/', tag: p.tag || '' });
      if (env.PUSH_TEST) { const L = JSON.parse((await getProp('push_log')) || '[]'); uids.forEach(u => { if (subs.some(x => x.uid === u)) L.push({ uid: u, ...JSON.parse(body) }); }); await setProp('push_log', JSON.stringify(L.slice(-80))); return; }
      const jobs = phones.map(x => toPhone(x.ep, p.app)); if (web.length) jobs.push(toWeb(web, body)); if (!jobs.length) return;
      await Promise.race([Promise.allSettled(jobs), new Promise(r => setTimeout(r, 6000))]);
    } catch (e) { }
  }
  async function pushApi(q, au) {
    if (q.a === 'pushkey') return { key: (await vapid()).pub };
    if (q.a === 'pushsub') {
      const s = q.sub || {}, ep = String(s.endpoint || ''); if (!/^https:\/\//.test(ep) || ep.length > 600 || !s.keys || !s.keys.p256dh || !s.keys.auth) return { err: 'اشتراك غير صالح' };
      await sql('INSERT INTO push_subs(ep,uid,sub,ts) VALUES($1,$2,$3::jsonb,$4) ON CONFLICT(ep) DO UPDATE SET uid=$2, sub=$3::jsonb, ts=$4', [ep, au.id, JSON.stringify({ endpoint: ep, keys: { p256dh: String(s.keys.p256dh), auth: String(s.keys.auth) } }), Date.now()]);
      return { ok: 1 };
    }
    if (q.a === 'pushunsub') { await sql('DELETE FROM push_subs WHERE ep=$1 AND uid=$2', [String(q.ep || ''), au.id]); return { ok: 1 }; }
    if (q.a === 'pushtest') { await notify([au.id], { title: 'Portist', body: 'الإشعارات تعمل على هذا الجهاز ✔', url: '/', tag: 'test' }); return { ok: 1 }; }
    // تطبيق أندرويد. الجوال لآخر من دخل منه، فلا تصل تنبيهات موظف إلى من استعمل الجوال بعده
    if (/^pushphone(off|test)?$/.test(q.a)) {
      const id = String(q.id || ''), ep = PH + id, no = { err: 'هذا الجوال غير مسجّل للتنبيهات الفورية. أغلق التطبيق وافتحه ثم حاول من جديد' }; if (!/^[\w-]{16,64}(:[\w-]{16,400})?$/.test(id)) return no;
      if (q.a === 'pushphoneoff') { await sql('DELETE FROM push_subs WHERE ep=$1 AND uid=$2', [ep, au.id]); return { ok: 1 }; }
      if (q.a === 'pushphone') {
        await sql('INSERT INTO push_subs(ep,uid,sub,ts) VALUES($1,$2,$3::jsonb,$4) ON CONFLICT(ep) DO UPDATE SET uid=$2, sub=$3::jsonb, ts=$4', [ep, au.id, JSON.stringify({ v: String(q.v || '').slice(0, 20) }), Date.now()]);
        await sql("DELETE FROM push_subs WHERE uid=$1 AND ep LIKE 'fcm:%' AND ep NOT IN (SELECT ep FROM push_subs WHERE uid=$1 AND ep LIKE 'fcm:%' ORDER BY ts DESC LIMIT 10)", [au.id]);
        const why = await fcm.check().then(() => '', fcmBad); return { ok: 1, on: why ? 0 : 1, why: au.admin ? why : '' };   // السبب لمن يستطيع إصلاحه
      }
      if (!(await sql('SELECT ep FROM push_subs WHERE ep=$1 AND uid=$2', [ep, au.id])).length) return no;
      const err = await toPhone(ep, { k: 'test' }); return err ? { err } : { ok: 1 };
    }
    return { err: 'أمر غير معروف' };
  }
  // إشعار العميل عند تغيّر حالة شحنته (بلا أي محتوى داخلي)
  async function notifyCustShip(code, d, oldSt, newSt) {
    try {
      if (!newSt || newSt === oldSt || !SH_LBL[newSt]) return;
      const custs = (await loadUsers()).filter(u => u.role === 'cust' && u.active !== false); if (!custs.length) return;
      const ids = [];
      for (const u of custs) { const sc = await ptlScope(u); if ((d.cons || []).some(c => sc.names.has(nkS(c.cust)))) ids.push(u.id); }
      if (ids.length) await notify(ids, { title: 'Portist', body: 'شحنتك ' + code + ': ' + SH_LBL[newSt], url: '/', tag: 'sh-' + code, app: { k: 'sh' } });
    } catch (e) { }
  }

  const cmRef = (au, q) => { const rt = String(q.rt || ''), rid = String(q.rid || '').slice(0, 80); if (!CM_MOD[rt] || !rid) return null; if (rt !== 'task' && !hasP(au, CM_MOD[rt])) return null; return { rt, rid, k: rt + '|' + rid }; };
  const newId = pre => pre + crypto.randomUUID().replace(/-/g, '').slice(0, 14);
  const today = () => new Date().toISOString().slice(0, 10);
  const addDays = (iso, n) => new Date(Date.parse(iso + 'T00:00:00Z') + n * 864e5).toISOString().slice(0, 10);
  const tkRow = r => ({ id: r.id, title: r.title, body: r.body || '', rt: r.rt || '', rid: r.rid || '', who: r.who || '', wn: r.wn || '', by: r.byid || '', byn: r.byn || '', due: r.due || '', prio: r.prio, st: r.st, ts: r.ts, upd: r.upd, dn: r.dn || 0, auto: !!r.ak });
  async function tkVisible(au, id) { const r = (await sql('SELECT * FROM tasks WHERE id=$1 AND del=false', [id]))[0]; if (!r) return null; if (hasP(au, ['tkm']) || r.who === au.id || r.byid === au.id) return r; if (r.rt && r.rt !== 'task' && CM_MOD[r.rt] && hasP(au, CM_MOD[r.rt]) && hasP(au, ['tk'])) return r; return null; }
  async function activeStaff() { return (await loadUsers()).filter(u => u.active !== false && u.role !== 'cust'); }
  async function tkRules() { let c = {}; try { c = JSON.parse((await getProp('tk_rules')) || '{}'); } catch (e) {} const d = { ar: { on: 0, who: '' }, ov: { on: 0, who: '' }, wh: { on: 0, who: '', days: 14 }, dl: { on: 0, who: '' } }; Object.keys(d).forEach(k => { d[k] = Object.assign(d[k], c[k] || {}); d[k].on = d[k].on ? 1 : 0; }); d.wh.days = Math.max(1, Math.min(365, +d.wh.days || 14)); return d; }

  async function tkOverPush() {   // مرة يومياً لكل موظف لديه مهام متأخرة (يُفحص بتقطيع 30 دقيقة عند نشاط أي موظف)
    const now = Date.now(), last = +(await getProp('tk_over_ts') || 0); if (now - last < 30 * 60 * 1000) return;
    await setProp('tk_over_ts', String(now)); const td = today();
    for (const r of await sql("SELECT who, count(*)::int n FROM tasks WHERE del=false AND st<>'done' AND due<>'' AND due<$1 GROUP BY who", [td])) {
      if ((await getProp('po:' + r.who)) === td) continue; await setProp('po:' + r.who, td);
      await notify([r.who], { title: 'مهام متأخرة', body: 'لديك ' + r.n + ' مهمة متأخرة بانتظار المتابعة', url: '/', tag: 'tk-over', app: { k: 'over' } });
    }
  }
  async function tkRun(force) {
    const last = +(await getProp('tk_auto_ts') || 0), now = Date.now(); if (!force && now - last < 10 * 60 * 1000) return 0;
    const R = await tkRules(); if (!Object.keys(R).some(k => R[k].on)) { await setProp('tk_auto_ts', String(now)); return 0; }
    await setProp('tk_auto_ts', String(now));
    const staff = await activeStaff(), dflt = (staff.find(u => isSup(u)) || staff.find(u => u.admin) || staff[0] || {}), td = today(); let made = 0;
    const mk = async (rule, key, title, body, rt, rid, due) => {
      const w = staff.find(u => u.id === R[rule].who) || dflt; if (!w.id) return;
      const r = await sql('INSERT INTO tasks(id,title,body,rt,rid,who,wn,byid,byn,due,prio,st,ts,upd,ak) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$13,$14) ON CONFLICT(ak) DO NOTHING RETURNING id', [newId('T'), title, body, rt, rid, w.id, w.name || w.user, 'auto', 'النظام', due, 2, 'open', now, 'auto:' + rule + ':' + key]);
      made += r.length;
    };
    const recent = d => (now - (+d || 0)) < 60 * 864e5;
    if (R.ar.on || R.dl.on) for (const r of await sql('SELECT code,data,updated FROM shipments WHERE updated > $1', [now - 60 * 864e5])) {
      const d = r.data || {};
      if (R.ar.on && (d.st === 'ar' || d.st === 'cu')) await mk('ar', r.code, 'تخليص الشحنة ' + r.code, 'وصلت الشحنة وتحتاج إلى متابعة التخليص والتسليم.', 'shipment', r.code, td);
      if (R.dl.on) for (const c of d.cons || []) if ((c.dl || []).some(x => (+x.owed || 0) > 0)) await mk('dl', r.code + ':' + c.id, 'تحصيل المتبقي من ' + (c.cust || '') + ' (' + r.code + ')', 'سُلّمت الحمولة وعليها مبلغ غير مسدد.', 'shipment', r.code, addDays(td, 3));
    }
    const cr = R.ov.on ? await credits() : {};
    if (R.ov.on) for (const r of await sql("SELECT code,data FROM invoices WHERE status NOT IN ('draft','void')")) {
      const d = r.data || {}, rem = (+d.t || 0) - (+d.pd || 0) - (cr[r.code] || 0);
      if (d.due && d.due < td && d.due > addDays(td, -60) && rem > 0.009) await mk('ov', r.code, 'متابعة تحصيل الفاتورة ' + r.code + ' — ' + (d.rcv || ''), 'تجاوزت الفاتورة تاريخ الاستحقاق (' + d.due + ') والمتبقي ' + (Math.round(rem * 100) / 100) + ' ' + (d.cur || ''), 'invoice', r.code, td);
    }
    if (R.wh.on) for (const r of await sql("SELECT id,v FROM kv WHERE k='pst_wh' AND del=false")) {
      const v = r.v || {}; if (v.ship || !v.date) continue; const age = (now - Date.parse(v.date)) / 864e5;
      if (age >= R.wh.days && age < 120) await mk('wh', r.id, 'حمولة ' + (v.code || '') + ' في المستودع منذ ' + Math.floor(age) + ' يوماً', 'حمّلها في شحنة أو أبلغ العميل (' + (v.cu || '') + ').', 'wh', r.id, td);
    }
    return made;
  }

  // ---------- الدردشة الداخلية (للموظفين فقط؛ لا تصل لحساب العميل أبداً) ----------
  const chStaff = async () => (await activeStaff()).filter(u => hasP(u, ['ch']));
  const chOk = (au, c) => !!c && !c.del && (c.kind === 'gen' || (Array.isArray(c.mem) && c.mem.indexOf(au.id) >= 0));
  async function chGen() { const r = (await sql("SELECT id FROM chats WHERE id='gen'"))[0]; if (!r) await sql("INSERT INTO chats(id,kind,name,mem,cby,ts,lastts,del) VALUES('gen','gen','عام',NULL,'',$1,$1,false) ON CONFLICT(id) DO NOTHING", [Date.now()]); }
  const chUnreadSql = "SELECT m.rid AS cid, count(*)::int AS n, max(m.ts) AS t FROM messages m JOIN chats c ON c.id=m.rid AND c.del=false WHERE m.rt='chat' AND m.del=false AND m.uid<>$1 AND (c.kind='gen' OR c.mem @> $2::jsonb) AND m.ts > COALESCE((SELECT ts FROM msg_reads r WHERE r.uid=$1 AND r.k='chat|'||m.rid),0) GROUP BY m.rid";
  async function chatApi(q, au) {
    if (!hasP(au, ['ch'])) return { err: 'لا تملك صلاحية هذه العملية' };
    const now = Date.now(), a = q.a;
    if (a === 'chlist') {
      await chGen();
      const un = {}; (await sql(chUnreadSql, [au.id, JSON.stringify([au.id])])).forEach(r => un[r.cid] = r.n);
      const cs = (await sql("SELECT * FROM chats WHERE del=false ORDER BY lastts DESC")).filter(c => chOk(au, c)), staff = await chStaff(), nm = id => { const u = staff.find(x => x.id === id); return u ? (u.name || u.user) : ''; };
      const items = [], lastBy = {};
      if (cs.length) (await sql("SELECT DISTINCT ON (rid) rid,un,body,ts FROM messages WHERE rt='chat' AND del=false AND rid=ANY($1::text[]) ORDER BY rid,ts DESC", [cs.map(c => c.id)])).forEach(r => lastBy[r.rid] = r);
      for (const c of cs) {
        const l = lastBy[c.id];
        const other = c.kind === 'dm' ? (c.mem || []).find(x => x !== au.id) : '';
        items.push({ id: c.id, kind: c.kind, name: c.kind === 'dm' ? (nm(other) || c.name) : c.name, mem: c.mem || null, un: un[c.id] || 0, last: l ? { by: l.un, b: String(l.body).slice(0, 80), ts: l.ts } : null, lastts: c.lastts });
      }
      return { items, staff: staff.map(u => ({ id: u.id, name: u.name || u.user })) };
    }
    if (a === 'chnew') {
      await chGen(); const staff = new Set((await chStaff()).map(u => u.id));
      const mem = [...new Set([au.id].concat((Array.isArray(q.mem) ? q.mem : []).map(String)))].filter(x => staff.has(x)).slice(0, 60);
      if (q.kind === 'dm') {
        if (mem.length !== 2) return { err: 'اختر زميلاً واحداً' };
        for (const c of await sql("SELECT * FROM chats WHERE kind='dm' AND del=false AND mem @> $1::jsonb", [JSON.stringify(mem)])) if ((c.mem || []).length === 2 && mem.every(x => c.mem.indexOf(x) >= 0)) return { ok: 1, id: c.id };
        const id = newId('C'); await sql("INSERT INTO chats(id,kind,name,mem,cby,ts,lastts) VALUES($1,'dm','',$2::jsonb,$3,$4,$4)", [id, JSON.stringify(mem), au.id, now]); return { ok: 1, id };
      }
      const name = String(q.name || '').trim().slice(0, 60); if (!name) return { err: 'اسم المجموعة مطلوب' }; if (mem.length < 2) return { err: 'اختر عضواً واحداً على الأقل' };
      const id = newId('C'); await sql("INSERT INTO chats(id,kind,name,mem,cby,ts,lastts) VALUES($1,'gp',$2,$3::jsonb,$4,$5,$5)", [id, name, JSON.stringify(mem), au.id, now]); return { ok: 1, id };
    }
    const c = (await sql('SELECT * FROM chats WHERE id=$1', [String(q.id || '')]))[0];
    if (!chOk(au, c)) return { err: 'غير موجود' };
    if (a === 'chmsgs') {
      const rows = (await sql("SELECT id,uid,un,body,ts,ref FROM messages WHERE rt='chat' AND rid=$1 AND del=false ORDER BY ts DESC LIMIT 150", [c.id])).reverse();
      await sql('INSERT INTO msg_reads(uid,k,ts) VALUES($1,$2,$3) ON CONFLICT(uid,k) DO UPDATE SET ts=$3', [au.id, 'chat|' + c.id, now]);
      return { items: rows.map(m => ({ id: m.id, uid: m.uid, un: m.un, b: m.body, ts: m.ts, ref: m.ref || '' })) };
    }
    if (a === 'chsend') {
      const body = String(q.body || '').trim(); if (!body) return { err: 'اكتب رسالة' }; if (body.length > 4000) return { err: 'الرسالة طويلة (الحد 4000 حرف)' };
      let ref = ''; if (q.ref && CM_MOD[String(q.ref.rt)] && String(q.ref.rt) !== 'task' && q.ref.rid) ref = String(q.ref.rt) + '|' + String(q.ref.rid).slice(0, 80);
      const id = newId('M'); await sql("INSERT INTO messages(id,kind,rt,rid,uid,un,body,ts,men,vis,ref) VALUES($1,'m','chat',$2,$3,$4,$5,$6,'[]'::jsonb,'int',$7)", [id, c.id, au.id, au.name || au.user, body, now, ref]);
      await sql('UPDATE chats SET lastts=$2 WHERE id=$1', [c.id, now]);
      await sql('INSERT INTO msg_reads(uid,k,ts) VALUES($1,$2,$3) ON CONFLICT(uid,k) DO UPDATE SET ts=$3', [au.id, 'chat|' + c.id, now]);
      const staff = await chStaff(), to = (c.kind === 'gen' ? staff.map(u => u.id) : c.mem || []).filter(x => x !== au.id && staff.some(u => u.id === x));
      await notify(to, { title: c.kind === 'dm' ? (au.name || au.user) : (c.name + ' — ' + (au.name || au.user)), body, url: '/#/chat/' + c.id, tag: 'chat-' + c.id, app: { k: 'ch' } });
      return { ok: 1, id, ts: now };
    }
    if (a === 'chdel') {
      const m = (await sql("SELECT * FROM messages WHERE id=$1 AND rt='chat' AND rid=$2 AND del=false", [String(q.mid || ''), c.id]))[0]; if (!m) return { err: 'غير موجود' };
      if (m.uid !== au.id && !au.admin) return { err: 'يمكنك حذف رسائلك فقط' };
      await sql('UPDATE messages SET del=true, ed=$2 WHERE id=$1', [m.id, now]); return { ok: 1 };
    }
    return { err: 'أمر غير معروف' };
  }

  async function collabApi(q, au) {
    const now = Date.now(), a = q.a;
    if (a === 'cmlist') {
      const ref = cmRef(au, q); if (!ref || !hasP(au, ['cm'])) return { err: 'لا تملك صلاحية هذه العملية' };
      if (ref.rt === 'task' && !(await tkVisible(au, ref.rid))) return { err: 'غير موجود' };
      const items = (await sql("SELECT id,uid,un,body,ts,ed,pin,men FROM messages WHERE rt=$1 AND rid=$2 AND del=false AND kind='c' AND vis='int' ORDER BY ts ASC LIMIT 500", [ref.rt, ref.rid])).map(r => ({ id: r.id, uid: r.uid, un: r.un, body: r.body, ts: r.ts, ed: r.ed || 0, pin: !!r.pin, men: r.men || [] }));
      await sql('INSERT INTO msg_reads(uid,k,ts) VALUES($1,$2,$3) ON CONFLICT(uid,k) DO UPDATE SET ts=$3', [au.id, ref.k, now]);
      return { items };
    }
    if (a === 'cmadd') {
      const ref = cmRef(au, q); if (!ref || !hasP(au, ['cm'])) return { err: 'لا تملك صلاحية هذه العملية' };
      if (ref.rt === 'task' && !(await tkVisible(au, ref.rid))) return { err: 'غير موجود' };
      const body = String(q.body || '').trim(); if (!body) return { err: 'اكتب نصاً' }; if (body.length > 4000) return { err: 'النص طويل (الحد 4000 حرف)' };
      const staff = new Set((await activeStaff()).map(u => u.id)), men = (Array.isArray(q.men) ? q.men : []).map(String).filter(x => staff.has(x) && x !== au.id).slice(0, 20), id = newId('M');
      await sql("INSERT INTO messages(id,kind,rt,rid,uid,un,body,ts,men,vis) VALUES($1,'c',$2,$3,$4,$5,$6,$7,$8::jsonb,'int')", [id, ref.rt, ref.rid, au.id, au.name || au.user, body, now, JSON.stringify(men)]);
      await sql('INSERT INTO msg_reads(uid,k,ts) VALUES($1,$2,$3) ON CONFLICT(uid,k) DO UPDATE SET ts=$3', [au.id, ref.k, now]);
      if (men.length) await notify(men, { title: (au.name || au.user) + ' أشار إليك', body, url: '/', tag: 'men-' + id, app: { k: 'men' } });
      return { ok: 1, id, ts: now };
    }
    if (a === 'cmedit' || a === 'cmdel' || a === 'cmpin') {
      const m = (await sql("SELECT * FROM messages WHERE id=$1 AND del=false AND kind='c'", [String(q.id || '')]))[0]; if (!m) return { err: 'غير موجود' };
      const ref = cmRef(au, { rt: m.rt, rid: m.rid }); if (!ref || !hasP(au, ['cm'])) return { err: 'لا تملك صلاحية هذه العملية' };
      if (a === 'cmpin') { if (!hasP(au, ['tkm'])) return { err: 'التثبيت لمدير المهام فقط' }; await sql('UPDATE messages SET pin=$2 WHERE id=$1', [m.id, !!q.pin]); return { ok: 1 }; }
      const mine = m.uid === au.id && now - m.ts < 15 * 60 * 1000;
      if (!mine && !au.admin) return { err: 'يمكنك تعديل تعليقك أو حذفه خلال 15 دقيقة من كتابته' };
      if (a === 'cmdel') { await sql('UPDATE messages SET del=true, ed=$2 WHERE id=$1', [m.id, now]); return { ok: 1 }; }
      const body = String(q.body || '').trim(); if (!body || body.length > 4000) return { err: 'نص غير صالح' };
      await sql('UPDATE messages SET body=$2, ed=$3 WHERE id=$1', [m.id, body, now]); return { ok: 1 };
    }
    if (a === 'cmcnt') {   // عدد التعليقات لقائمة سجلات (للشارات)
      if (!hasP(au, ['cm'])) return { err: 'لا تملك صلاحية هذه العملية' };
      const out = {}, refs = (Array.isArray(q.refs) ? q.refs : []).slice(0, 200);
      for (const x of refs) { const ref = cmRef(au, x); if (!ref || ref.rt === 'task') continue; out[ref.k] = +(await sql("SELECT count(*)::int n FROM messages WHERE rt=$1 AND rid=$2 AND del=false AND kind='c'", [ref.rt, ref.rid]))[0].n; }
      return { counts: out };
    }
    if (a === 'inbox') {
      const dlv = hasP(au, ['deliver', 'ship']) ? await dlvCount(au) : 0;
      if (!hasP(au, ['cm', 'tk', 'tkm', 'ch'])) return { men: 0, tk: { open: 0, over: 0, today: 0 }, tcm: 0, ch: 0, dlv };
      const nowMs = Date.now(), lazy = !env.__TEST && nowMs - INB_T < 60000; if (!lazy) INB_T = nowMs;   // الفحوص الدورية (قواعد المهام/التنبيهات) مرة كل دقيقة لا مع كل استطلاع
      if (!lazy) try { await tkRun(false); } catch (e) { }
      const td = today(), out = { men: 0, tk: { open: 0, over: 0, today: 0 }, tcm: 0, ch: 0, dlv, at: { ch: 0, men: 0, tk: 0 } };   // at: وقت أحدثها، يعرف به التطبيق ما استجد ولو بقي العدد نفسه
      if (hasP(au, ['ch'])) { try { (await sql(chUnreadSql, [au.id, JSON.stringify([au.id])])).forEach(r => { out.ch += r.n; out.at.ch = Math.max(out.at.ch, +r.t || 0); }); } catch (e) { } }
      if (!lazy && hasP(au, ['tk', 'tkm'])) { try { await tkOverPush(); } catch (e) { } }
      if (hasP(au, ['cm'])) {
        const m = (await sql("SELECT count(*)::int n, max(m.ts) t FROM messages m WHERE m.del=false AND m.kind='c' AND m.uid<>$1 AND m.men @> $2::jsonb AND m.ts > COALESCE((SELECT ts FROM msg_reads r WHERE r.uid=$1 AND r.k=m.rt||'|'||m.rid),0)", [au.id, JSON.stringify([au.id])]))[0]; out.men = +m.n; out.at.men = +m.t || 0;
        out.tcm = +(await sql("SELECT count(*)::int n FROM messages m JOIN tasks t ON m.rt='task' AND m.rid=t.id WHERE m.del=false AND t.del=false AND t.st<>'done' AND (t.who=$1 OR t.byid=$1) AND m.uid<>$1 AND m.ts > COALESCE((SELECT ts FROM msg_reads r WHERE r.uid=$1 AND r.k='task|'||t.id),0)", [au.id]))[0].n;
      }
      if (hasP(au, ['tk', 'tkm'])) {
        const r = (await sql("SELECT count(*)::int AS n_open, count(*) FILTER (WHERE due<>'' AND due<$2)::int AS n_over, count(*) FILTER (WHERE due=$2)::int AS n_today, max(ts) FILTER (WHERE byid<>$1) AS t FROM tasks WHERE who=$1 AND st<>'done' AND del=false", [au.id, td]))[0];
        out.tk = { open: +r.n_open, over: +r.n_over, today: +r.n_today }; out.at.tk = +r.t || 0;
      }
      return out;
    }
    if (a === 'tklist') {
      if (!hasP(au, ['tk', 'tkm'])) return { err: 'لا تملك صلاحية هذه العملية' };
      let rows;
      if (q.rt && q.rid) { const ref = cmRef(au, q); if (!ref) return { err: 'لا تملك صلاحية هذه العملية' }; rows = await sql("SELECT * FROM tasks WHERE rt=$1 AND rid=$2 AND del=false ORDER BY (st='done'), due, ts DESC LIMIT 100", [ref.rt, ref.rid]); }
      else if (q.scope === 'all') { if (!hasP(au, ['tkm'])) return { err: 'لا تملك صلاحية هذه العملية' }; rows = await sql("SELECT * FROM tasks WHERE del=false AND (st<>'done' OR dn > $1) ORDER BY (st='done'), (due=''), due, ts DESC LIMIT 600", [now - 14 * 864e5]); }
      else rows = await sql("SELECT * FROM tasks WHERE del=false AND (who=$1 OR byid=$1) AND (st<>'done' OR dn > $2) ORDER BY (st='done'), (due=''), due, ts DESC LIMIT 600", [au.id, now - 14 * 864e5]);
      return { items: rows.map(tkRow) };
    }
    if (a === 'tksave') {
      if (!hasP(au, ['tk', 'tkm'])) return { err: 'لا تملك صلاحية هذه العملية' };
      let d = q.task || {}, old = null;
      if (d.id) { old = await tkVisible(au, String(d.id)); if (!old) return { err: 'غير موجود' }; d = Object.assign({ title: old.title, body: old.body, rt: old.rt, rid: old.rid, who: old.who, due: old.due, prio: old.prio, st: old.st }, d); }
      const title = String(d.title || '').trim().slice(0, 200);
      const staff = await activeStaff();
      if (old && !hasP(au, ['tkm']) && old.byid !== au.id && !au.admin) {   // المسؤول عن المهمة يغيّر حالتها فقط
        if (old.who !== au.id) return { err: 'لا تملك صلاحية تعديل هذه المهمة' };
        const st = ['open', 'doing', 'done'].indexOf(d.st) >= 0 ? d.st : old.st;
        await sql('UPDATE tasks SET st=$2, upd=$3, dn=$4 WHERE id=$1', [old.id, st, now, st === 'done' ? now : null]); return { ok: 1, id: old.id };
      }
      if (!title) return { err: 'عنوان المهمة مطلوب' };
      const w = staff.find(u => u.id === d.who); if (!w) return { err: 'اختر المسؤول عن المهمة' };
      let rt = String(d.rt || ''), rid = String(d.rid || '').slice(0, 80); if (!rid || !CM_MOD[rt] || rt === 'task') { rt = ''; rid = ''; }
      const due = /^\d{4}-\d{2}-\d{2}$/.test(String(d.due || '')) ? d.due : '', prio = [0, 1, 2].indexOf(+d.prio) >= 0 ? +d.prio : 1, st = ['open', 'doing', 'done'].indexOf(d.st) >= 0 ? d.st : 'open', body = String(d.body || '').slice(0, 4000);
      if (old) { await sql('UPDATE tasks SET title=$2,body=$3,rt=$4,rid=$5,who=$6,wn=$7,due=$8,prio=$9,st=$10,upd=$11,dn=$12 WHERE id=$1', [old.id, title, body, rt, rid, w.id, w.name || w.user, due, prio, st, now, st === 'done' ? (old.dn || now) : null]); if (old.who !== w.id && w.id !== au.id) await notify([w.id], { title: 'أُسندت إليك مهمة من ' + (au.name || au.user), body: title, url: '/', tag: 'tk-' + old.id, app: { k: 'tk' } }); return { ok: 1, id: old.id }; }
      const id = newId('T'); await sql('INSERT INTO tasks(id,title,body,rt,rid,who,wn,byid,byn,due,prio,st,ts,upd,dn) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$13,$14)', [id, title, body, rt, rid, w.id, w.name || w.user, au.id, au.name || au.user, due, prio, st, now, st === 'done' ? now : null]);
      if (w.id !== au.id) await notify([w.id], { title: 'مهمة جديدة من ' + (au.name || au.user), body: title, url: '/', tag: 'tk-' + id, app: { k: 'tk' } }); return { ok: 1, id };
    }
    if (a === 'tkdel') {
      const t = await tkVisible(au, String(q.id || '')); if (!t) return { err: 'غير موجود' };
      if (!(hasP(au, ['tkm']) || t.byid === au.id || au.admin)) return { err: 'لا تملك صلاحية حذف هذه المهمة' };
      await sql('UPDATE tasks SET del=true, upd=$2 WHERE id=$1', [t.id, now]); return { ok: 1 };
    }
    if (a === 'tkstaff') { if (!hasP(au, ['cm', 'tk', 'tkm'])) return { err: 'لا تملك صلاحية هذه العملية' }; return { items: (await activeStaff()).map(u => ({ id: u.id, name: u.name || u.user })) }; }
    if (a === 'tkcfg') {
      if (!hasP(au, ['tkm'])) return { err: 'لا تملك صلاحية هذه العملية' };
      if (q.set) { const c = q.set || {}, R = await tkRules(); ['ar', 'ov', 'wh', 'dl'].forEach(k => { if (c[k]) { R[k].on = c[k].on ? 1 : 0; R[k].who = String(c[k].who || ''); if (k === 'wh' && c[k].days) R[k].days = Math.max(1, Math.min(365, +c[k].days || 14)); } }); await setProp('tk_rules', JSON.stringify(R)); await setProp('tk_auto_ts', '0'); }
      return { rules: await tkRules(), made: q.run ? await tkRun(true) : 0 };
    }
    return { err: 'أمر غير معروف' };
  }
  // ---------- إشعارات التسليم: إشعار مستقل لكل حمولة يُرسل لموظف التسليم النهائي ليتواصل مع المستلم ويسلّمه ----------
  // المخزَّن في kv (pst_dlv) هو الرقم والحمولة والموظف وخيار المبالغ وخطوات المتابعة فقط، ولا يُكتب إلا من هنا.
  // بيانات الشحنة والحالة المالية تُقرأ حيّة عند كل عرض. موظف التسليم لا يملك قراءة الفواتير، لذلك يحسب الخادم حالته
  // (مدفوعة / باقي جزء / غير مدفوعة / لم تصدر فاتورة) ويرسلها دائماً، ولا يرسل المبالغ إلا إذا سمح بها الإشعار.
  const nmS = v => {   // قراءة الرقم كما يقرؤه الموقع (num في src/js/10-core-utils.js)
    if (typeof v === 'number') return isFinite(v) ? v : 0;
    let s = String(v == null ? '' : v).trim(); if (!s) return 0;
    s = s.replace(/[٠-٩]/g, d => d.charCodeAt(0) - 1632).replace(/[۰-۹]/g, d => d.charCodeAt(0) - 1776).replace(/[٫]/g, '.').replace(/[٬،]/g, ',').replace(/[\s\u00A0\u202F']/g, '');
    const hc = s.includes(','), hd = s.includes('.');
    if (hc && hd) s = s.lastIndexOf(',') > s.lastIndexOf('.') ? s.replace(/\./g, '').replace(/,/g, '.') : s.replace(/,/g, '');
    else if (hc) s = /^-?0+,\d+$/.test(s) ? s.replace(',', '.') : /^-?\d{1,3}(,\d{3})+$/.test(s) ? s.replace(/,/g, '') : ((s.match(/,/g) || []).length === 1 ? s.replace(',', '.') : s.replace(/,/g, ''));
    else if (hd && /^-?\d{1,3}(\.\d{3}){2,}$/.test(s)) s = s.replace(/\./g, '');
    return parseFloat(s) || 0;
  };
  const dlvGot = c => (c.dl || []).reduce((a, x) => a + nmS(x.pk), 0), dlvFull = c => { const p = nmS(c.pk); return p > 0 && dlvGot(c) >= p; };
  const dlvTyped = c => String(c.inv || '').split(/[,،\s]+/).filter(Boolean);
  async function dlvCtx(codes) {   // ما يلزم لحساب حالة حمولات هذه الشحنات: الشحنات وفواتيرها وأسعار البضاعة وأسماء العملاء البديلة
    const ships = {}, inv = {}, cr = {}, wh = {}, ids = {}; codes = [...new Set(codes)];
    if (codes.length) {
      for (const r of await sql('SELECT code,data FROM shipments WHERE code = ANY($1::text[])', [codes])) ships[r.code] = Object.assign({}, r.data, { code: r.code });
      const cons = Object.values(ships).flatMap(h => h.cons || []), wids = cons.map(c => c.wid).filter(Boolean).map(String);
      for (const r of await sql("SELECT code,data FROM invoices WHERE data->>'ship' = ANY($1::text[]) OR data->>'cons' = ANY($2::text[]) OR code = ANY($3::text[])", [codes, cons.map(c => c.id).filter(Boolean).map(String), cons.flatMap(dlvTyped)])) inv[r.code] = r.data || {};
      if (wids.length) for (const r of await sql("SELECT id,v FROM kv WHERE k='pst_wh' AND del=false AND id = ANY($1::text[])", [wids])) wh[r.id] = r.v || {};
      Object.assign(cr, await credits(Object.keys(inv)));
      for (const r of await sql("SELECT id,v FROM kv WHERE k='pst_cust' AND del=false")) [(r.v || {}).name].concat((r.v || {}).aliases || []).forEach(n => { const k = nkS(n); if (k && !ids[k]) ids[k] = r.id; });
    }
    return { ships, inv, cr, wh, key: n => { const k = nkS(n); return ids[k] || k; } };
  }
  // نفس محرك الربط في الموقع (shLinks/consBal): رقم مكتوب في الحمولة، ثم معرّف الحمولة في الفاتورة، ثم اسم العميل للفواتير القديمة
  function dlvFin(X, h, c) {
    const cons = h.cons || [], i = cons.indexOf(c), typed = {}, at = {}, M = {};
    cons.forEach((x, j) => { if (x.id && !(x.id in at)) at[x.id] = j; dlvTyped(x).forEach(k => (typed[k] = typed[k] || []).push(j)); });
    for (const code of Object.keys(X.inv)) {
      const d = X.inv[code], st = d.st || 'draft'; if (st === 'draft' || st === 'void' || d.note === 'cr') continue;   // الإشعار الدائن يُطرح من فاتورته
      if (!(typed[code] ? typed[code].indexOf(i) >= 0 : d.cons ? at[d.cons] === i : d.ship === h.code && X.key(d.rcv) === X.key(c.cust))) continue;
      const m = M[d.cur || '$'] = M[d.cur || '$'] || { t: 0, pd: 0 }; m.t += nmS(d.t) - (X.cr[code] || 0); m.pd += nmS(d.pd);
    }
    const it = Object.keys(M).map(cur => { const { t, pd } = M[cur], rem = t - pd; return { k: 'ship', cur, t: r2(t), pd: r2(pd), rem: rem > .004 ? r2(rem) : 0, st: rem <= .004 ? 'paid' : pd > .004 ? 'part' : 'unpaid' }; });
    const w = c.wid ? X.wh[c.wid] : null, P = w ? nmS(w.pr) : 0, D = w ? nmS(w.pd) : 0;
    if (P > 0) { const st = !(D > 0) ? 'unpaid' : D >= P - .005 ? 'paid' : 'part'; it.push({ k: 'goods', cur: w.pcu || '$', t: r2(P), pd: r2(Math.max(0, D)), rem: st === 'paid' ? 0 : r2(P - Math.max(0, D)), st }); }
    return { k: !it.length ? 'none' : it.every(x => x.st === 'paid') ? 'paid' : it.every(x => x.st === 'unpaid') ? 'unpaid' : 'part', it, at: Date.now() };
  }
  const dlvHide = f => ({ k: f.k, it: f.it.map(x => ({ k: x.k, st: x.st })), at: f.at });   // الحالة بلا مبالغ
  const dlvBal = au => can_(au, 'bal');
  function dlvView(au, v, X) {
    const h = X.ships[v.ship], c = h && (h.cons || []).find(x => x.id === v.cid), to = v.to || {}, mine = !!au.id && to.id === au.id;
    const o = { no: v.no, ship: v.ship, cid: v.cid, to, by: v.by || '', byn: v.byn || '', ts: v.ts, n: v.n || 1, note: v.note || '', fin: !!v.fin, seen: v.seen || 0, call: v.call || null, void: v.void || null, mine };
    if (!c) return Object.assign(o, { k: 'void', void: v.void || { ts: v.ts, k: 'gone' } });
    const pk = nmS(c.pk), got = dlvGot(c), last = (c.dl || [])[(c.dl || []).length - 1] || {}, ar = (h.hist || []).find(x => x.st === 'ar');
    o.k = v.st === 'void' ? 'void' : dlvFull(c) ? 'done' : got > (v.d0 || 0) ? 'part' : v.call ? 'call' : v.seen ? 'seen' : 'new';
    o.c = { cust: c.cust || '', goods: c.goods || '', pk, got, left: Math.max(0, pk - got), cbm: c.cbm || '', kg: c.kg || '', wcode: c.wcode || '', nt: c.nt || '', rcN: c.rcN || '', rcP: c.rcP || '', rcC: c.rcC || '', rcA: c.rcA || '', snN: c.snN || '', snP: c.snP || '' };
    o.h = { code: h.code, mode: h.mode || '', bl: h.bl || '', cont: h.cont || '', car: h.car || '', from: h.from || '', to: h.to || '', st: pStat(h), eta: h.eta || '', ar: (ar && ar.date) || '' };
    if (o.k === 'done' || o.k === 'part') o.dl = { no: last.no || '', date: last.date || '', by: last.by || '' };
    if (o.k !== 'void') { const f = dlvFin(X, h, c); o.due = v.fin && (mine || dlvBal(au)) ? f : dlvHide(f); }
    return o;
  }
  const dlvRows = async (w, p) => (await sql("SELECT id,v FROM kv WHERE k='pst_dlv' AND del=false AND " + w, p)).map(r => r.v);
  const dlvSet = async (no, patch, w) => (await sql("UPDATE kv SET v = v || $2::jsonb, updated=$3 WHERE k='pst_dlv' AND del=false AND id=$1" + (w ? ' AND ' + w : '') + ' RETURNING v', [no, JSON.stringify(patch), Date.now()])).map(r => r.v)[0];
  const dlvPush = (uids, no, title, c, more, app = { k: 'dlv', no }) => notify(uids, { title: title + ' ' + no, body: [c && c.cust, c && nmS(c.pk) ? nmS(c.pk) + ' طرد' : '', c && c.rcC, more].filter(Boolean).join(' · '), url: '/#/notice/' + no, tag: 'dlv-' + no, app });
  const dlvCan = u => hasP(u, ['deliver']);   // من يصلح مستلماً للإشعار: موظف فعّال يملك صلاحية التسليم
  const dlvCount = async au => au.id ? (await sql("SELECT count(*)::int AS n FROM kv WHERE k='pst_dlv' AND del=false AND v->>'st'='open' AND v->'to'->>'id'=$1 AND coalesce((v->>'seen')::float8,0)=0", [au.id]))[0].n : 0;
  // بعد كل حفظ للشحنة: يُقفل الإشعار عند اكتمال تسليم حمولته، ويعود مفتوحاً إن أُلغي التسليم، ويُلغى إن حُذفت الحمولة. ومن أصدره يعلم بالتسليم
  async function dlvSync(code, old, d, au) {
    try {
      for (const v of await dlvRows("v->>'ship'=$1 AND v->>'st' IN ('open','done')", [code])) {
        const c = d && (d.cons || []).find(x => x.id === v.cid), o = old && (old.cons || []).find(x => x.id === v.cid), me = (au && au.id) || '';
        if (!c) { if (v.st === 'open') { await dlvSet(v.no, { st: 'void', void: { ts: Date.now(), byn: (au && (au.name || au.user)) || '', k: 'gone' } }); if (v.to.id && v.to.id !== me) await dlvPush([v.to.id], v.no, 'أُلغي إشعار التسليم', o); } continue; }
        const st = dlvFull(c) ? 'done' : 'open'; if (st !== v.st) await dlvSet(v.no, { st, dn: st === 'done' ? Date.now() : 0 });
        if (dlvGot(c) > (o ? dlvGot(o) : 0) && v.by && v.by !== me) await dlvPush([v.by], v.no, st === 'done' ? 'سُلّمت الحمولة' : 'تسليم جزئي', c, dlvGot(c) + ' من ' + nmS(c.pk));
      }
    } catch (e) { await logErr('server', { a: 'dlvsync' }, au, e); }   // المتابعة لا تُفشل حفظ الشحنة
  }
  async function dlvApi(q, au) {
    const a = q.a, now = Date.now(), me = au.name || au.user || '', ship = String(q.ship || '').slice(0, 40), no = String(q.no || '').slice(0, 20);
    if (a === 'dlvlist') {   // المفتوحة كلها، والمنتهية خلال 60 يوماً؛ من لا يملك صلاحية الشحنات أو الأرصدة يرى إشعاراته هو فقط
      const L = (await dlvRows(no ? 'id=$1' : ship ? "v->>'ship'=$1" : "(v->>'st'='open' OR (v->>'ts')::float8 > $1)", [no || ship || now - 60 * 864e5])).filter(v => can_(au, 'ship') || dlvBal(au) || (v.to || {}).id === au.id);
      const X = await dlvCtx(L.map(v => v.ship)), end = x => x.k === 'void' || x.k === 'done' ? 1 : 0;
      return { items: L.map(v => dlvView(au, v, X)).sort((x, y) => end(x) - end(y) || y.ts - x.ts || String(y.no).localeCompare(String(x.no))).slice(0, 500), at: now };
    }
    if (a === 'dlvprep') {   // ما تحتاجه نافذة الإصدار: موظفو التسليم وأرقامهم من آخر إشعار، وحالة كل حمولة
      const X = await dlvCtx([ship]), h = X.ships[ship]; if (!h) return { err: 'الشحنة غير موجودة' };
      const open = await dlvRows("v->>'ship'=$1 AND v->>'st'='open'", [ship]), was = (await sql("SELECT v->'to' AS t FROM kv WHERE k='pst_dlv' AND del=false ORDER BY (v->>'ts')::float8 DESC LIMIT 600")).map(r => r.t || {}), out = [];
      was.forEach(t => { if (!t.id && t.n && out.length < 12 && !out.some(x => nkS(x.n) === nkS(t.n))) out.push({ n: t.n, p: t.p || '' }); });
      return {
        staff: (await activeStaff()).filter(dlvCan).map(u => ({ id: u.id, name: u.name || u.user, p: (was.find(t => t.id === u.id && t.p) || {}).p || '' })), out, bal: dlvBal(au),
        cons: (h.cons || []).map(c => { const f = dlvFin(X, h, c), v = open.find(x => x.cid === c.id); return { id: c.id, due: dlvBal(au) ? f : dlvHide(f), open: v ? { no: v.no, to: v.to, seen: v.seen || 0, call: !!v.call } : null }; })
      };
    }
    if (a === 'dlvsend') {
      const X = await dlvCtx([ship]), h = X.ships[ship]; if (!h) return { err: 'الشحنة غير موجودة' };
      const ids = [...new Set((Array.isArray(q.cids) ? q.cids : []).map(String))].slice(0, 100), L = []; if (!ids.length) return { err: 'اختر حمولة واحدة على الأقل' };
      const t = q.to || {}, p = String(t.p || '').replace(/[^\d+٠-٩۰-۹() -]/g, '').trim().slice(0, 40); let to;
      if (t.id) { const u = (await activeStaff()).find(x => x.id === String(t.id)); if (!u || !dlvCan(u)) return { err: 'اختر موظفاً يملك صلاحية التسليم' }; to = { id: u.id, n: u.name || u.user, p }; }
      else { const n = String(t.n || '').trim().slice(0, 80); if (!n) return { err: 'اختر موظف التسليم أو اكتب اسمه' }; to = { id: '', n, p }; }
      for (const id of ids) {
        const c = (h.cons || []).find(x => x.id === id); if (!c) return { err: 'الحمولة غير موجودة في الشحنة — حدّث الصفحة' };
        if (!(nmS(c.pk) > 0)) return { err: 'اكتب عدد الطرود أولاً — ' + (c.cust || '') };
        if (dlvFull(c)) return { err: 'سُلّمت هذه الحمولة بالكامل — ' + (c.cust || '') };
        L.push(c);
      }
      const base = { to, fin: !!q.fin && dlvBal(au), note: String(q.note || '').trim().slice(0, 1000), by: au.id || '', byn: me, ts: now, seen: 0 }, items = [];
      for (const c of L) {
        const cur = await dlvRows("v->>'ship'=$1 AND v->>'cid'=$2 AND v->>'st'='open'", [ship, c.id]), same = cur.find(v => to.id ? v.to.id === to.id : !v.to.id && nkS(v.to.n) === nkS(to.n)); let v;
        // إعادة الإرسال للموظف نفسه تُبقي الرقم؛ ولموظف آخر إشعار جديد ويُلغى السابق
        if (same) v = await dlvSet(same.no, Object.assign({}, base, { n: (same.n || 1) + 1, d0: dlvGot(c) }));
        else for (let i = 0; i < 8 && !v; i++) {
          const m = +((await sql("SELECT max(substring(id from '^DA-([0-9]+)$')::int) AS m FROM kv WHERE k='pst_dlv'"))[0] || {}).m || 0, nn = 'DA-' + String(m + 1).padStart(4, '0'), x = Object.assign({ no: nn, ship, cid: c.id, st: 'open', n: 1, d0: dlvGot(c) }, base);
          if ((await sql("INSERT INTO kv(k,id,v,del,updated) VALUES('pst_dlv',$1,$2::jsonb,false,$3) ON CONFLICT(k,id) DO NOTHING RETURNING id", [nn, JSON.stringify(x), now])).length) v = x;
        }
        if (!v) return { err: 'تعذر الحفظ بسبب ازدحام — أعد المحاولة' };
        for (const x of cur) if (x !== same) { await dlvSet(x.no, { st: 'void', void: { ts: now, byn: me, k: 'repl', no: v.no } }); if (x.to.id && x.to.id !== au.id && x.to.id !== to.id) await dlvPush([x.to.id], x.no, 'أُلغي إشعار التسليم', c); }
        items.push(v);
      }
      if (to.id && to.id !== au.id) {
        // المتصفح يأخذ تنبيهاً لكل إشعار، والجوال رسالة واحدة بأرقامها كلها: يجلبها معاً ويعرض لكل إشعار تنبيهه
        if (items.length <= 3) for (const [i, v] of items.entries()) await dlvPush([to.id], v.no, 'إشعار تسليم', L.find(c => c.id === v.cid), '', i ? null : { k: 'dlv', no: items.map(x => x.no).join() });
        else await notify([to.id], { title: items.length + ' إشعار تسليم جديد', body: ship + ' · ' + me, url: '/#/notices', tag: 'dlv-' + ship, app: { k: 'dlv' } });
      }
      return { ok: 1, items: items.map(v => dlvView(au, v, X)) };
    }
    if (a === 'dlvseen') {   // الموظف فتح إشعاراته
      const nos = (Array.isArray(q.nos) ? q.nos : []).map(String).slice(0, 200); if (!nos.length || !au.id) return { ok: 1, n: 0 };
      return { ok: 1, n: (await sql("UPDATE kv SET v = v || jsonb_build_object('seen',$2::float8), updated=$2 WHERE k='pst_dlv' AND del=false AND id=ANY($1::text[]) AND v->'to'->>'id'=$3 AND coalesce((v->>'seen')::float8,0)=0 RETURNING id", [nos, now, au.id])).length };
    }
    const v = (await dlvRows('id=$1', [no]))[0]; if (!v || !(can_(au, 'ship') || (v.to || {}).id === au.id)) return { err: 'الإشعار غير موجود' };
    if (v.st === 'void') return { err: 'هذا الإشعار ملغى' };
    if (a === 'dlvcall') {   // تم التواصل مع المستلم، مع الموعد أو الملاحظة إن وُجدت
      const x = await dlvSet(no, q.undo ? { call: null } : Object.assign({ call: { ts: now, by: me, note: String(q.note || '').trim().slice(0, 300) } }, v.to.id === au.id && !v.seen ? { seen: now } : {})), X = await dlvCtx([v.ship]);
      if (!q.undo && v.by && v.by !== au.id) await dlvPush([v.by], no, 'تم التواصل مع المستلم', ((X.ships[v.ship] || {}).cons || []).find(c => c.id === v.cid), x.call.note);
      return { ok: 1, d: dlvView(au, x, X) };
    }
    if (a === 'dlvvoid') {
      if (!can_(au, 'ship')) return { err: 'لا تملك صلاحية هذه العملية' };
      const x = await dlvSet(no, { st: 'void', void: { ts: now, byn: me, k: '', why: String(q.why || '').trim().slice(0, 300) } }, "v->>'st'='open'"); if (!x) return { err: 'سُلّمت الحمولة، فلا يُلغى إشعارها' };
      const X = await dlvCtx([v.ship]);
      if (v.to.id && v.to.id !== au.id) await dlvPush([v.to.id], no, 'أُلغي إشعار التسليم', ((X.ships[v.ship] || {}).cons || []).find(c => c.id === v.cid), x.void.why);
      return { ok: 1, d: dlvView(au, x, X) };
    }
    return { err: 'أمر غير معروف' };
  }

  async function run(q) {
    await init();
    // الدخول العادي بالمستخدم وكلمة سره فقط. رمز الإعداد (APP_PASSWORD) يُطلب فقط قبل وجود أي مستخدم (إنشاء أول مدير)
    const nUsers = (await sql('SELECT count(*)::int AS n FROM users'))[0].n;
    if (!nUsers) {
      if (!env.APP_PASSWORD) return { err: 'لم يُضبط APP_PASSWORD (رمز الإعداد) في إعدادات Vercel (Environment Variables)' };
      if (!safeEq(q.pw, env.APP_PASSWORD)) return { err: 'رمز الإعداد غير صحيح' };
    }
    if (q.a === 'usalt') { const x = await findUser(q.user); return { salt: x && x.active !== false ? x.salt : (await h2('salt|' + String(q.user || '').toLowerCase())).slice(0, 16) }; }
    const au = await authUser(q);
    if (au && au.locked) return { err: 'محاولات كثيرة — حاول بعد 10 دقائق' };
    if (!au) return { err: AUTH_ERR };
    if (q.a === 'ulogin') return au.open ? { err: 'لا يوجد مستخدمون في القاعدة بعد' } : { user: au, tok: await mkTok(await findUser(q.u)) };
    if (au.role === 'cust' && !au.open) {   // حساب عميل: لا يصل إلا إلى البوابة وتغيير كلمة سره
      if (['ptl', 'ptlinv', 'ptlph', 'ptlphget', 'usave', 'errrep', 'pushkey', 'pushsub', 'pushunsub', 'pushphone', 'pushphoneoff', 'pushphonetest'].indexOf(q.a) < 0) return { err: 'لا تملك صلاحية هذه العملية' };
      if (/^push/.test(q.a)) return pushApi(q, au);
      if (q.a === 'errrep') return errRep(q, au);
      if (q.a === 'usave') return usersApi(q, au);
      return portalApi(q, au);
    }
    if (!au.open) {
      const n = NEED[q.a];
      if (n && !au.admin && ![].concat(n).some(p => (au.perms || []).indexOf(p) >= 0)) return { err: 'لا تملك صلاحية هذه العملية' };
    }
    maybeSnap();
    if (q.a === 'errrep') return errRep(q, au);
    if (q.a === 'blobstat' || q.a === 'blobmigrate') return blobApi(q, au);
    if (['snaplist', 'snapnow', 'snapget', 'snaprestore', 'resetall', 'syslog', 'sysclear'].indexOf(q.a) >= 0) { UC = null; return opsApi(q, au); }
    if (/^push/.test(String(q.a))) return pushApi(q, au);
    if (/^ch[a-z]+$/.test(String(q.a))) return chatApi(q, au);
    if (/^(cm|tk)[a-z]+$/.test(String(q.a)) || q.a === 'inbox') return collabApi(q, au);
    if (/^dlv[a-z]+$/.test(String(q.a))) return dlvApi(q, au);
    if (/^dc[a-z]+$/.test(String(q.a))) return dcs.api(q, au);
    if (q.a === 'sig' || q.a === 'kvget' || q.a === 'kvput' || q.a === 'whnext') return sharedApi(q, au);
    if (q.a === 'ulist' || q.a === 'usave' || q.a === 'udel') return usersApi(q, au);
    if (String(q.a).indexOf('xs') === 0) return xsApi(q, au);
    if (String(q.a).indexOf('ph') === 0) return photosApi(q, au);
    if (String(q.a).indexOf('sh') === 0) return shipments(q, au);
    return docs(q, ['rsave', 'rlist', 'rget', 'rdel', 'rnext'].indexOf(q.a) >= 0);
  }

  // معالج HTTP (Vercel/Node)
  async function handler(req, res) {
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    const send = (o, code) => { res.statusCode = code || 200; res.end(JSON.stringify(o)); };
    let qq = null;
    try {
      if (req.method === 'GET') {   // فحص توفر الخادم (تستعمله الواجهة لاكتشاف الربط التلقائي)
        if (!dbUrl(env) && !env.__TEST) return send({ ok: 0, err: 'قاعدة البيانات غير مربوطة' });
        const t0 = Date.now(); await init(); const n = (await sql('SELECT count(*)::int AS n FROM users'))[0].n;
        return send({ ok: 1, app: 'portist', users: n > 0, ms: Date.now() - t0 });
      }
      if (req.method !== 'POST') return send({ err: 'method' }, 405);
      let body = req.body;
      if (body === undefined || body === null) { body = ''; for await (const c of req) body += c; }
      if (Buffer.isBuffer(body)) body = body.toString('utf8');
      const q = typeof body === 'string' ? JSON.parse(body || '{}') : body; qq = q;
      return send(await run(q));
    } catch (e) { await logErr('server', qq, null, e); return send({ err: String(e && e.message || e) }); }
  }
  return { handler, run };
}
module.exports = { makeHandler, dbUrl };
