// يشغّل خادم المشروع في الذاكرة ويملؤه ببيانات وهمية لاختبار الواجهات: PORT=8791 node app/src/test/seed.js
process.env.PORT = process.env.PORT || '8791'; process.env.FAKE_GOOGLE = '1';
const path = require('path'), crypto = require('crypto'), root = path.join(__dirname, '../../../..');
require(path.join(root, 'tests/devserver.js'));
const url = `http://localhost:${process.env.PORT}/api`, sha = t => crypto.createHash('sha256').update(t).digest('hex');
let tok; const call = async (a, p) => { const j = await (await fetch(url, { method: 'POST', body: JSON.stringify({ a, tok, pw: 'k', ...p }) })).json(); if (j.err) throw new Error(a + ': ' + j.err); return j; };
const day = n => new Date(Date.now() + n * 864e5).toISOString().slice(0, 10);
const JPG = require('fs').readFileSync(path.join(__dirname, 'cargo.jpg.b64'), 'utf8').trim();
setTimeout(async () => {
  try {
    const U = (id, name, login, admin, perms) => ({ id, name, user: login, salt: id, hash: sha(id + '|test1234'), admin, perms, active: true });
    await call('usave', { user: U('u1', 'سامر', 'demo', true, []) });
    tok = (await call('ulogin', { u: 'demo', uh: sha('u1|test1234') })).tok;
    await call('usave', { user: U('u2', 'ليلى', 'layla', false, ['ship', 'deliver', 'wh', 'cm', 'tk', 'ch']) });
    const C = [['c1', 'مؤسسة الريان للتجارة', 'RY-01', '+905550000001'], ['c2', 'شركة البيان', 'BN-02', '+905550000002'], ['c3', 'معرض السلام', 'SL-03', '']];
    await call('kvput', { ops: C.map(([id, name, code, phone]) => ({ k: 'pst_cust', id, v: { id, name, code, phone, aliases: [], addr: 'إسطنبول', ts: 1 } })) });
    await call('usave', { user: { ...U('u3', 'أبو خالد', 'rayan', false, []), role: 'cust', custIds: ['c1'], fin: true } });
    const cons = (id, cust, goods, pk, cbm, kg, rcN, dl = []) => ({ id, cust, goods, pk: String(pk), cbm: String(cbm), kg: String(kg), sm: '', inv: '', rcN, rcP: '+967700000001', rcC: 'عدن', dl });
    const S = [
      ['SH-0001', 'tr', -3, 'إسطنبول', 'عدن', [cons('k1', C[0][1], 'أقمشة ومفروشات', 40, 6.2, 820, 'خالد')]],
      ['SH-0002', 'ar', -1, 'مرسين', 'جدة', [cons('k2', C[1][1], 'قطع غيار', 25, 3.1, 640, 'ماجد', [{ no: 'DL-0001', date: day(0), pk: 10, by: 'ماجد' }]), cons('k3', C[2][1], 'أدوات منزلية', 12, 1.4, 210, 'هدى')]],
      ['SH-0003', 'ld', 12, 'إسطنبول', 'بنغازي', [cons('k4', C[2][1], 'أثاث مكتبي', 18, 9.8, 1500, 'هدى')]]];
    const all = (no, n) => [{ no, date: day(-2), pk: n, by: 'خالد' }];
    S.push(['SH-0004', 'dn', -9, 'إسطنبول', 'عدن', [cons('k5', C[0][1], 'ستائر', 20, 4, 400, 'خالد', all('DL-0002', 20)), cons('k6', C[1][1], 'مصابيح', 10, 2, 150, 'ماجد', all('DL-0003', 10))]]);
    for (const [code, st, eta, from, to, cs] of S) await call('shsave', { code, isNew: true, d: { code, st, stat: st, mode: 'sea', from, to, bl: 'BL-77' + code.slice(-2), cont: 'MSKU1234567', car: 'خط الأناضول', sd: day(-20), eta: day(eta), freight: '2400', cur: '$', notes: '', hist: [{ st, date: day(-5) }], costs: [], cons: cs } });
    const inv = (code, rcv, t, st, ship, con) => call('save', { code, isNew: true, d: { code, rcv, date: day(-10), due: day(-2), t, cur: '$', st, pd: 0, ship, cons: con, cols: [{ id: 'name', l: 'اسم المنتج', t: 'text', v: 1, s: 0 }, { id: 'w', l: 'الوزن (كغ)', t: 'num', v: 1, s: 0 }, { id: 'ship', l: 'أجور الشحن', t: 'num', v: 1, s: 1 }, { id: 'cus', l: 'الجمارك', t: 'num', v: 1, s: 1 }], rows: [{ name: 'أجور شحن بحري', w: '820', ship: String(t - 100), cus: '100' }] } });
    await inv('PST-0001', C[0][1], 1850, 'sent', 'SH-0001', 'k1'); await inv('PST-0002', C[1][1], 920.5, 'sent', 'SH-0002', 'k2'); await inv('PST-0003', C[2][1], 400, 'draft', 'SH-0003', 'k4');
    await inv('PST-0004', C[0][1], 2100, 'sent', 'SH-0004', 'k5'); await inv('PST-0005', C[1][1], 1300, 'sent', 'SH-0004', 'k6'); await call('adj', { code: 'PST-0004', delta: 2100, no: '', keep: false });
    const sh4 = (await call('shlist')).items.find(x => x.code === 'SH-0004').d;
    await call('shsave', { code: 'SH-0004', fin: 1, d: { ...sh4, costs: [{ id: 'x1', type: 'تخليص جمركي', desc: '', sup: 'مكتب الميناء', date: day(-6), amt: '320', cur: '$', cid: '', pays: [{ id: 'y1', date: day(-5), amt: '120' }] }, { id: 'x2', type: 'نقل داخلي', desc: 'من الميناء إلى المستودع', sup: 'النقل السريع', date: day(-4), amt: '5000', cur: '₺', fx: '0.03', cid: 'k5', pays: [] }] } });
    const CUR = [['$', 'USD', 'دولار أمريكي', '1'], ['€', 'EUR', 'يورو', '1.08'], ['₺', 'TRY', 'ليرة تركية', '0.03'], ['ر.س', 'SAR', 'ريال سعودي', '0.2667']];
    await call('kvput', { ops: CUR.map(([t, iso, ar, rate], o) => ({ k: 'pst_curr', id: t, v: { id: t, tok: t, iso, ar, en: iso, tr: iso, rate, on: 1, o } })) });
    await call('kvput', { ops: [['q1', 'QT-0001', C[2][1], 'sent', 'شحن أثاث'], ['q2', 'QT-0002', C[1][1], 'accepted', 'تخليص حاوية']].map(([id, code, cu, st, ref]) => ({ k: 'pst_qt', id, v: { id, code, date: day(-3), valid: day(12), cu, cc: '', ph: '', ad: '', ml: '', tx: '', ref, cur: '$', lines: [{ n: 'شحن بحري', q: '2', u: 'م³', p: '450' }, { n: 'تغليف', q: '1', u: '', p: '80' }], disc: '30', taxp: '', notes: '', terms: '', sb: true, bk: [true], lang: 'ar', st, inv: '', t: 950, by: 'سامر', ts: 5 } })) });
    await call('kvput', { ops: [{ k: 'pst_wh', id: 'w1', v: { id: 'w1', code: 'RY-01-001', date: day(-1), cu: C[0][1], cc: 'RY-01', rcN: 'خالد', rcC: 'عدن', goods: 'سجاد', lines: [{ n: '6', u: 'لفة', l: '200', w: '40', h: '40', kg: '180' }], pk: 6, cbm: 1.92, kg: 180, pr: '300', pd: '100', pcu: '$', ship: '', cons: '', ts: 5 } }] });
    for (let i = 0; i < 2; i++) await call('phadd', { ship: 'SH-0002', cid: 'k2', name: 'x', d: 'data:image/jpeg;base64,' + JPG, t: 'data:image/jpeg;base64,' + JPG });
    await call('tksave', { task: { title: 'متابعة التخليص الجمركي للشحنة SH-0002', who: 'u1', due: day(-1), prio: 2 } });
    await call('chlist'); await call('chsend', { id: 'gen', body: 'وصلت الحاوية إلى الميناء صباح اليوم' });
    tok = (await call('ulogin', { u: 'layla', uh: sha('u2|test1234') })).tok; await call('chlist'); await call('chsend', { id: 'gen', body: 'تمام، سأبدأ بالتسليم بعد الظهر' });
    console.log('SEEDED');
  } catch (e) { console.error('SEED FAILED', e); process.exit(1); }
}, 1500);
