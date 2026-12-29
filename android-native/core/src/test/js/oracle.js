// يشغّل دوال الحساب الأصلية من مصدر الموقع كما هي، لتُقارن نتائجها بنتائج التطبيق
const fs = require('fs'), path = require('path'), src = path.join(process.env.PORTIST_REPO, 'src/js');
const files = Object.fromEntries(fs.readdirSync(src).map(f => [f, fs.readFileSync(path.join(src, f), 'utf8').split('\n')]));
// التعريف = سطر بدايته وما يليه من أسطر مُزاحة
const grab = start => { for (const f in files) { const L = files[f], i = L.findIndex(x => x.startsWith(start)); if (i < 0) continue; let j = i + 1; while (j < L.length && (/^\s+\S/.test(L[j]) || /^\{id:/.test(L[j]))) j++; return L.slice(i, j).join('\n'); } throw new Error('لم يُعثر على ' + start); };
const starts = ['function normNum(', 'const num=', 'const r2=', 'const DEF=', 'function val(', 'const quickCols', 'const nk=', 'const isNote=', 'function custMap(', 'const cKey=', 'const rcAlMap', 'function rcSvMap(', 'const finKey=', 'function shShares(', 'let SHIXC', 'function shIx(', 'let SHCXC', 'function shCx(', 'function shLinks(', 'const COSTT=', 'const cstPaid=', 'const cstRem=', 'function dist(', 'const revPol=', 'function shFin(', 'const finOf=', 'const qtLineT=', 'function qtCalc(',
  // الأوراق المطبوعة وكشف الحساب ورسائل واتساب
  'const U0=', 'function w3(', 'function wordsAr(', 'const CN=', 'function hash(', 'const f=', 'const fm=', 'const esc=', 'const footT=', 'const sub=', 'function L(', 'function Lt(', 'const RTX=', 'const RM=', 'function wl(', 'function rcCopy(', 'const rcEnt=', 'const rcCvMap=', 'const rcFor=', 'const rcIsMoney=', 'const rcUn=',
  'let CRC=', 'function crMap(', 'const invCr=', 'function docsOf(', 'function sumOf(', 'function ledgerOf(', 'const SX=', 'function sDraw(', 'function consInvs(', 'const consIdx=', 'const pkDone=', 'const dlKey=', 'function shStat(', 'function shStage(', 'function routeH(', 'const shHdr=', 'const shKV=', 'const shFt=',
  'function noteSheet(', 'function shReceipt(', 'function shStatusSheet(', 'function qtBankHtml(', 'const qtNl=', 'function qtDoc(', 'const r3=', 'function whCalc(', 'function whState(', 'function whPay(', 'const whPayTxt=', 'const whStLabel=', 'const whDlLine=', 'function whStLine(', 'function whMsg(', 'function whMsgCons(', 'const byCode=', 'function findCust(',
  // توزيع الوصولات وتحصيلات التسليم
  'function rcFxSv(', 'function rConv(', 'const rLeft=', 'function rAllocRows(', 'function rAuto(', 'const curGet=', 'function curRate(', 'function codInvs(', 'function codAlloc(',
  // لوحة المؤشرات
  'const DS=', 'function dRange(', 'const dIn=', 'function dashData(',
  // التكاليف والتدقيق
  'const IC_K=', 'const icMap=', 'function icInvCur(', 'function ccLines(', 'function ccEq(',
  // تعديل الأعمدة وأسعار الصرف
  'function colEv(', 'function fxCompute(',
  // التقارير الداخلية وتصفية مركز التكاليف
  'const DSTC=', 'const balDue=', 'const dlTxt=', 'function consBal(', 'function shBalDue(', 'function shFinOf(', 'function shFinCell(', 'function shFinTotal(', 'function shOpsReport0(', 'const ALB=', 'function shWarn(', 'function shProfitAll0(', 'function shProfitReport0(',
  // ما يحتاج إجراء، والبحث العام، ومراجعة ربط الفواتير، والأسماء القريبة
  'function shTodo(', 'const COD_K=', 'function codRcDoc(', 'const codRems=', 'const codHeld=', 'const codList=', 'const codRcVoid=', 'const codNoRc=', 'const codHolder=', 'function gsDo(', 'function lkReview(', 'function lev(', 'function custNear(', 'function shStepDates(', 'const custOf=', 'const rcvList=', 'const rcvFind=', 'function rcvSave(',
  // مستندات الحمولات والشحنات
  'const DCK=', 'const dcK=', 'const dcSep=', 'const dcOpenShip=', 'function dcTodo(', 'function jpgSize(', 'function pdfPages(',
  // إشعارات التسليم
  'const shDate=', 'const chTime=', 'const dnL=', 'const DNK=', 'const DNF=', 'const DNI=', 'const dnEnd=', 'const dnTime=', 'const dnAmt=', 'const dnLeft=', 'const dnAddr=', 'const dnPk=', 'const dnWhy=', 'function dnMsg(', 'function dnHello(', 'function dnPaper(',
  'const CCS=', 'function ccFiltered(', 'function ccTotals(', 'function ccLedgerReport(', 'function ccProfitData(', 'function ccSup(', 'function icProfit('];
const sync = s => s.replace(/\basync /g, '').replace(/\bawait /g, '');
const all = Object.values(files).map(l => l.join('\n')).join('\n'), between = (a, b) => { const i = all.indexOf(a), j = all.indexOf(b, i); if (i < 0 || j < 0) throw new Error('لم يُعثر على ' + a); return all.slice(i, j); };
// إشعارات التسليم المنتظرة يرسلها الخادم، ولها في التطبيق سطرها الخاص فوق قوائم «ما يحتاج إجراء»
const code = 'const dnTodo=()=>[],DC={miss:[]},dcCan=()=>true;class Blob{constructor(l){this.b=Buffer.concat(l.map(x=>Buffer.from(x)))}}\n' + starts.map(grab).join('\n') + '\n' + sync(grab('async function runAudit(')) + '\nconst ACX=(()=>{' + between(' const inR=d=>{const a=$(', ' const FN={inv:') + 'return D})();';
const i18 = files['00-i18n.js'].join('\n'), words = i18.slice(0, i18.indexOf('const docBase='));
const click = "$('colList').addEventListener('click',", colClick = 'const colClick=' + between(click, "$('addCol')").slice(click.length).trim().replace(/\);$/, ';');
const run = new Function('cases', `
  let DB = {}, ALL = null, IXV = 0, S = { cols: [], rows: [], lang: 'ar' }, CURL = 'ar', V = {};
  const out = {}, el = k => out[k] || (out[k] = { value: '', src: '', style: {}, classList: { add() {}, remove() {} }, getAttribute: () => '' }), $ = el, document = { querySelector: () => el('x') }, rid = k => ({ value: V[k] == null ? '' : V[k], checked: !!V[k] }), rv = k => rid(k).value, R = { items: [] }, SHS = { get: () => DB.pst_ship || {} }, WHS = () => DB.pst_wh || {}, BANKS = [];
  // الترجمة من قاموس الموقع للتقارير وحدها (TR)، وغيرها يُقارن بالعربية
  let TR = 'ar'; const tr = (() => { const localStorage = { getItem: () => null }; ${words}; return (g, s) => { CURL = g; return _t(s); }; })(), _t = x => TR === 'ar' ? x : tr(TR, x);
  const SHST = [['ld', 'محمّلة'], ['tr', 'في الطريق'], ['ar', 'وصلت'], ['cu', 'تخليص جمركي'], ['dn', 'سُلّمت'], ['fs', 'تخليص الذمم المالية']].map(([k, a]) => Object.defineProperty([k], 1, { get: () => _t(a), enumerable: true })), named = m => new Proxy(m, { get: (o, k) => typeof o[k] === 'string' ? _t(o[k]) : o[k] }), SHN = named(Object.fromEntries(SHST.map(x => [x[0], x[1]]))), SHM = named({ sea: 'بحري', air: 'جوي', land: 'بري' }), shToday = () => DB.today;
  const LS = { get: (k, d) => DB[k] === undefined ? d : DB[k] }, lsInv = () => DB.pst_inv || {}, shAI = lsInv, RCL = () => DB.pst_rc || {}, CU = { get: () => DB.pst_cust || {}, set: v => { DB.pst_cust = v; CKM.v = -1; } };
  let CKM = { v: -1, m: {} }; const can = p => !(DB.deny || []).includes(p), need = can, loadAll = () => ALL, curList = () => Object.values(DB.pst_curr || {});
  const render = () => {}, colPanel = render, TODO = {}, CL = { u: () => '' }; let SHTODO_G = [], SHTODO_N = 0, SH = null, ME = null;
  ${code}
  ${colClick}
  return cases.map(c => { IXV++; DB = c.db || {}; SHIXC = { ref: null, v: -1, m: null }; SHCXC = { ref: null, v: -1, m: null };
    if (c.kind === 'num') return c.v.map(num);
    if (c.kind === 'dist') return dist(c.total, c.w);
    if (c.kind === 'inv') { S.cols = c.cols; return r2(c.rows.reduce((a, r) => a + c.cols.filter(x => x.v && x.s && x.t !== 'text').reduce((b, x) => b + x.s * val(r, x.id), 0), 0)); }
    if (c.kind === 'cols') return { d: DEF(), q: quickCols() };
    if (c.kind === 'qt') return qtCalc(c.q);
    TR = c.tr || 'ar'; S.lang = c.lang || TR; CURL = S.lang === 'en' || S.lang === 'tr' ? S.lang : 'ar'; CRC = { ref: null, v: -1, m: null }; ALL = { I: DB.pst_inv || {}, Rc: DB.pst_rc || {} };
    if (c.kind === 'words') return c.v.map(v => wl(v, c.cur));
    if (c.kind === 'hash') return c.v.map(hash);
    if (c.kind === 'account') { const cu = CU.get()[c.id], d = docsOf(cu, ALL), M = sumOf(d); S.sheetFn = null; S.stmt = { c: cu, d: d }; sDraw(); return { inv: d.inv.map(x => x.code), rc: d.rc.map(x => x.code), sum: M, html: el('spaper').innerHTML, led: Object.keys(M).map(k => ledgerOf(d, k)) }; }
    if (c.kind === 'note') return noteSheet(c.d);
    if (c.kind === 'quote') return qtDoc(c.d);
    if (c.kind === 'receipt') { V = c.d; R.items = c.d.items || []; return rcCopy(0, 'one'); }
    if (c.kind === 'delivery') return shReceipt(c.h, c.i, c.j);
    if (c.kind === 'status') return shStatusSheet(c.h, c.i);
    if (c.kind === 'alloc') { V = c.d; R.al = {}; R.alCv = c.cv; R.alApplied = {}; R.alx = {}; R.prio = c.prio || []; const rows = rAllocRows(); rAuto(); return { rows, al: R.al }; }
    if (c.kind === 'fx') { R.alx = { X: c.x }; return { cv: rConv('X', c.amt), sv: rcFxSv(c.code, c.amt, c.cur) }; }
    if (c.kind === 'cash') { const inv = codInvs(c.h, c.h.cons[c.i]); return { inv, al: codAlloc(inv, c.amt, c.cur, c.eq) }; }
    if (c.kind === 'dash') { DS.cu = c.cur; DS.per = c.per; const D = dashData(); return { curs: D.curs, cu: D.cu, n: [D.rev, D.revP, D.col, D.colP, D.recv, D.credit, D.odAmt, D.odN, D.shActive, D.late, D.net, D.netRev, D.pay], debt: D.debt.map(x => [x.c.id, x.bal, x.od]), age: D.age.map(x => x[1]), top: D.top.map(x => [x.n, r2(x.v)]), T: D.T.map(t => [t.key, r2(t.rev), r2(t.col)]), sh: D.sh, P: D.P.map(p => [p.h.code, p.net, p.mg]) }; }
    if (c.kind === 'ops') return shOpsReport0(c.h);
    if (c.kind === 'profit') return shProfitReport0(c.h);
    if (c.kind === 'profits') return shProfitAll0();
    if (c.kind === 'ledger') { CCS.f = c.f; return { html: ccLedgerReport(), list: ccFiltered().map(x => x._h + '/' + x.id), sup: ccSup() }; }
    if (c.kind === 'picked') { Object.assign(CCS, { cu: c.cur, per: c.per, q: c.q, sort: c.sort }); const D = ccProfitData(); return { cu: CCS.cu, curs: D.curs, list: D.rows.map(x => x.h.code), nets: [...icProfit().matchAll(/<tr><td dir="ltr"><b>(.*?)<\\/tr>/g)].map(m => m[1].replace(/<\\/td>/g, '|').replace(/<[^>]*>/g, '').trim()) }; }
    if (c.kind === 'pdf') return pdfPages(c.pages.map(x => new Uint8Array(Buffer.from(x, 'base64')))).b.toString('base64');
    if (c.kind === 'todo') { DC.miss = DB.miss || []; shTodo(Object.values(DB.pst_ship).map(h => Object.assign({}, h, { cons: h.cons || [] }))); return SHTODO_G.map(([t, l]) => [t, l.map(x => x.k)]); }
    if (c.kind === 'find') { el('gs').value = c.q; el('gsBox').innerHTML = ''; gsDo(); return [...el('gsBox').innerHTML.matchAll(/data-gt="(.*?)" data-gi="(.*?)"/g)].map(m => [m[1], m[2]]); }
    if (c.kind === 'links2') { const r = lkReview(); return { a: r.A.map(x => [x.code, x.h.cons[x.ci].id]), b: r.B.map(x => [x.code, x.why]) }; }
    if (c.kind === 'near') return c.v.map(n => custNear(n).map(x => x.id));
    if (c.kind === 'order') { SH = c.h; return shStepDates(); }
    if (c.kind === 'recv') { for (const o of c.v) rcvSave(DB.pst_cust[c.id], o); return DB.pst_cust[c.id].recv || []; }
    if (c.kind === 'audit') { runAudit(); return el('auditBody').innerHTML; }
    if (c.kind === 'csv') { el('acx_from').value = c.from; el('acx_to').value = c.to; return Object.fromEntries(Object.keys(ACX).map(k => [k, ACX[k](ALL)])); }
    if (c.kind === 'rates') { const r = fxCompute({ rates: c.rates }); return { rows: r.rows.map(x => [x.c.tok, x.old, x.nw, x.ch]), miss: r.miss }; }
    if (c.kind === 'edit') { S.cols = c.cols; for (const [k, i, v] of c.steps) if (k === 'mu' || k === 'md') colClick({ target: { closest: () => ({ dataset: { [k]: i } }) } }); else colEv({ target: { dataset: { k }, value: v, checked: v, closest: () => ({ dataset: { c: i } }) } }, true); return S.cols; }
    if (c.kind === 'noticepaper') return dnPaper(c.n);
    if (c.kind === 'notice') { ME = { name: c.me }; return { msg: dnMsg(c.n), hello: dnHello(c.n), paper: dnPaper(c.n) }; }
    if (c.kind === 'load') return whMsg(c.r);
    if (c.kind === 'cargo') return whMsgCons(c.h, c.h.cons[c.i]);
    const F = shFin(c.h), L = shLinks(c.h);
    return { T: F.T, per: F.per.map(p => ({ inv: p.inv, col: p.col, rev: p.rev, fx: p.fx, cost: p.cost, net: p.net, ptR: p.ptR, mg: p.mg })), other: F.other.slice().sort(), auto: F.autoFr, fxInv: F.fxInv.map(x => ({ code: x.code, rate: x.rate })), links: Object.keys(L) }; });
`);
const [inp, out] = process.argv.slice(2);
fs.writeFileSync(out, JSON.stringify(run(JSON.parse(fs.readFileSync(inp, 'utf8')))));
