// يشغّل دوال الحساب الأصلية من مصدر الموقع كما هي، لتُقارن نتائجها بنتائج التطبيق
const fs = require('fs'), path = require('path'), src = path.join(process.env.PORTIST_REPO, 'src/js');
const files = Object.fromEntries(fs.readdirSync(src).map(f => [f, fs.readFileSync(path.join(src, f), 'utf8').split('\n')]));
// التعريف = سطر بدايته وما يليه من أسطر مُزاحة
const grab = start => { for (const f in files) { const L = files[f], i = L.findIndex(x => x.startsWith(start)); if (i < 0) continue; let j = i + 1; while (j < L.length && (/^\s+\S/.test(L[j]) || /^\{id:/.test(L[j]))) j++; return L.slice(i, j).join('\n'); } throw new Error('لم يُعثر على ' + start); };
const starts = ['function normNum(', 'const num=', 'const r2=', 'const DEF=', 'function val(', 'const quickCols', 'const nk=', 'const isNote=', 'function custMap(', 'const cKey=', 'const rcAlMap', 'function rcSvMap(', 'const finKey=', 'function shShares(', 'let SHIXC', 'function shIx(', 'let SHCXC', 'function shCx(', 'function shLinks(', 'const COSTT=', 'const cstPaid=', 'const cstRem=', 'function dist(', 'const revPol=', 'function shFin(', 'const finOf=', 'const qtLineT=', 'function qtCalc('];
const code = starts.map(grab).join('\n');
const run = new Function('cases', `
  let DB = {}, ALL = null, IXV = 0, S = { cols: [], rows: [] };
  const _t = x => x, LS = { get: (k, d) => DB[k] === undefined ? d : DB[k] }, lsInv = () => DB.pst_inv || {}, shAI = lsInv, RCL = () => DB.pst_rc || {}, CU = { get: () => DB.pst_cust || {} };
  let CKM = { v: -1, m: {} };
  ${code}
  return cases.map(c => { IXV++; DB = c.db || {}; SHIXC = { ref: null, v: -1, m: null }; SHCXC = { ref: null, v: -1, m: null };
    if (c.kind === 'num') return c.v.map(num);
    if (c.kind === 'dist') return dist(c.total, c.w);
    if (c.kind === 'inv') { S.cols = c.cols; return r2(c.rows.reduce((a, r) => a + c.cols.filter(x => x.v && x.s && x.t !== 'text').reduce((b, x) => b + x.s * val(r, x.id), 0), 0)); }
    if (c.kind === 'cols') return { d: DEF(), q: quickCols() };
    if (c.kind === 'qt') return qtCalc(c.q);
    const F = shFin(c.h), L = shLinks(c.h);
    return { T: F.T, per: F.per.map(p => ({ inv: p.inv, col: p.col, rev: p.rev, fx: p.fx, cost: p.cost, net: p.net, ptR: p.ptR, mg: p.mg })), other: F.other.slice().sort(), auto: F.autoFr, fxInv: F.fxInv.map(x => ({ code: x.code, rate: x.rate })), links: Object.keys(L) }; });
`);
const [inp, out] = process.argv.slice(2);
fs.writeFileSync(out, JSON.stringify(run(JSON.parse(fs.readFileSync(inp, 'utf8')))));
