// يشغّل دوال الحساب الأصلية من مصدر الموقع كما هي، لتُقارن نتائجها بنتائج التطبيق
const fs = require('fs'), path = require('path'), src = path.join(process.env.PORTIST_REPO, 'src/js');
const files = Object.fromEntries(fs.readdirSync(src).map(f => [f, fs.readFileSync(path.join(src, f), 'utf8').split('\n')]));
// التعريف = سطر بدايته وما يليه من أسطر مُزاحة
const grab = start => { for (const f in files) { const L = files[f], i = L.findIndex(x => x.startsWith(start)); if (i < 0) continue; let j = i + 1; while (j < L.length && (/^\s+\S/.test(L[j]) || /^\{id:/.test(L[j]))) j++; return L.slice(i, j).join('\n'); } throw new Error('لم يُعثر على ' + start); };
const starts = ['function normNum(', 'const num=', 'const r2=', 'const DEF=', 'function val(', 'const quickCols', 'const nk=', 'const isNote=', 'function custMap(', 'const cKey=', 'const rcAlMap', 'function rcSvMap(', 'const finKey=', 'function shShares(', 'let SHIXC', 'function shIx(', 'let SHCXC', 'function shCx(', 'function shLinks(', 'const COSTT=', 'const cstPaid=', 'const cstRem=', 'function dist(', 'const revPol=', 'function shFin(', 'const finOf=', 'const qtLineT=', 'function qtCalc(',
  // الأوراق المطبوعة وكشف الحساب ورسائل واتساب
  'const U0=', 'function w3(', 'function wordsAr(', 'const CN=', 'function hash(', 'const f=', 'const fm=', 'const esc=', 'const sub=', 'function L(', 'function Lt(', 'const RTX=', 'const RM=', 'function wl(', 'function rcCopy(', 'const rcEnt=', 'const rcCvMap=', 'const rcFor=', 'const rcIsMoney=', 'const rcUn=',
  'let CRC=', 'function crMap(', 'const invCr=', 'function docsOf(', 'function sumOf(', 'function ledgerOf(', 'const SX=', 'function sDraw(', 'function consInvs(', 'const consIdx=', 'const pkDone=', 'const dlKey=', 'function shStat(', 'function shStage(', 'function routeH(', 'const shHdr=', 'const shKV=', 'const shFt=',
  'function noteSheet(', 'function shReceipt(', 'function shStatusSheet(', 'function qtBankHtml(', 'const qtNl=', 'function qtDoc(', 'const r3=', 'function whCalc(', 'function whState(', 'function whPay(', 'const whPayTxt=', 'const whStLabel=', 'const whDlLine=', 'function whStLine(', 'function whMsg(', 'function whMsgCons(', 'const byCode=', 'function findCust('];
const code = starts.map(grab).join('\n');
const run = new Function('cases', `
  let DB = {}, ALL = null, IXV = 0, S = { cols: [], rows: [], lang: 'ar' }, CURL = 'ar', V = {};
  const out = {}, el = k => out[k] || (out[k] = { value: '', src: '', style: {}, getAttribute: () => '' }), $ = el, document = { querySelector: () => el('x') }, rid = k => ({ value: V[k] == null ? '' : V[k], checked: !!V[k] }), rv = k => rid(k).value, R = { items: [] }, SHS = { get: () => DB.pst_ship || {} }, WHS = () => DB.pst_wh || {}, BANKS = [];
  const SHST = [['ld', 'محمّلة'], ['tr', 'في الطريق'], ['ar', 'وصلت'], ['cu', 'تخليص جمركي'], ['dn', 'سُلّمت'], ['fs', 'تخليص الذمم المالية']], SHN = Object.fromEntries(SHST), SHM = { sea: 'بحري', air: 'جوي', land: 'بري' }, shToday = () => DB.today;
  const _t = x => x, LS = { get: (k, d) => DB[k] === undefined ? d : DB[k] }, lsInv = () => DB.pst_inv || {}, shAI = lsInv, RCL = () => DB.pst_rc || {}, CU = { get: () => DB.pst_cust || {} };
  let CKM = { v: -1, m: {} };
  ${code}
  return cases.map(c => { IXV++; DB = c.db || {}; SHIXC = { ref: null, v: -1, m: null }; SHCXC = { ref: null, v: -1, m: null };
    if (c.kind === 'num') return c.v.map(num);
    if (c.kind === 'dist') return dist(c.total, c.w);
    if (c.kind === 'inv') { S.cols = c.cols; return r2(c.rows.reduce((a, r) => a + c.cols.filter(x => x.v && x.s && x.t !== 'text').reduce((b, x) => b + x.s * val(r, x.id), 0), 0)); }
    if (c.kind === 'cols') return { d: DEF(), q: quickCols() };
    if (c.kind === 'qt') return qtCalc(c.q);
    S.lang = c.lang || 'ar'; CURL = S.lang === 'en' || S.lang === 'tr' ? S.lang : 'ar'; CRC = { ref: null, v: -1, m: null }; ALL = { I: DB.pst_inv || {}, Rc: DB.pst_rc || {} };
    if (c.kind === 'words') return c.v.map(v => wl(v, c.cur));
    if (c.kind === 'hash') return c.v.map(hash);
    if (c.kind === 'account') { const cu = CU.get()[c.id], d = docsOf(cu, ALL), M = sumOf(d); S.sheetFn = null; S.stmt = { c: cu, d: d }; sDraw(); return { inv: d.inv.map(x => x.code), rc: d.rc.map(x => x.code), sum: M, html: el('spaper').innerHTML, led: Object.keys(M).map(k => ledgerOf(d, k)) }; }
    if (c.kind === 'note') return noteSheet(c.d);
    if (c.kind === 'quote') return qtDoc(c.d);
    if (c.kind === 'receipt') { V = c.d; R.items = c.d.items || []; return rcCopy(0, 'one'); }
    if (c.kind === 'delivery') return shReceipt(c.h, c.i, c.j);
    if (c.kind === 'status') return shStatusSheet(c.h, c.i);
    if (c.kind === 'load') return whMsg(c.r);
    if (c.kind === 'cargo') return whMsgCons(c.h, c.h.cons[c.i]);
    const F = shFin(c.h), L = shLinks(c.h);
    return { T: F.T, per: F.per.map(p => ({ inv: p.inv, col: p.col, rev: p.rev, fx: p.fx, cost: p.cost, net: p.net, ptR: p.ptR, mg: p.mg })), other: F.other.slice().sort(), auto: F.autoFr, fxInv: F.fxInv.map(x => ({ code: x.code, rate: x.rate })), links: Object.keys(L) }; });
`);
const [inp, out] = process.argv.slice(2);
fs.writeFileSync(out, JSON.stringify(run(JSON.parse(fs.readFileSync(inp, 'utf8')))));
