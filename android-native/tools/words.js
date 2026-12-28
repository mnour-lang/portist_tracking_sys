// يبني قاموسي التطبيق من قاموس الموقع (src/js/00-i18n.js) وترجمات tools/ui-words.tsv:
//   core/…/Words.kt             كلمات التقارير المطبوعة
//   core/…/resources/ui.tsv     نصوص الواجهة ورسائل الخادم وأسماء العمليات
// node tools/words.js           يبنيهما، ويذكر كل نص لا ترجمة له
// node tools/words.js --check   يتحقق فقط، ويفشل إن نقصت ترجمة أو كان ملف قديماً
const fs = require('fs'), path = require('path'), { walk, scan, AR } = require('./texts.js');
const app = path.join(__dirname, '..'), root = path.join(app, '..'), read = f => fs.readFileSync(f, 'utf8'), check = process.argv.includes('--check');
const core = path.join(app, 'core/src/main/kotlin/com/portist/core'), bad = [];
const js = read(path.join(root, 'src/js/00-i18n.js')), SITE = new Function('localStorage', js.slice(0, js.indexOf('const _AR=')) + ';return I18')({ getItem: () => null });
const put = (f, s) => { if (check) { if (!fs.existsSync(f) || read(f) !== s) bad.push('ملف قديم: ' + path.relative(app, f)) } else { fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, s) } };

// ---------- كلمات التقارير ----------
{
  const text = read(path.join(core, 'Reports.kt')), q = s => '"' + s.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\$/g, '\\$') + '"';
  const costs = read(path.join(root, 'src/js/60-costs-currency.js')).match(/const COSTT=\[(.*?)\]/)[1].split(',').map(x => x.slice(1, -1));
  const keys = [...new Set([...costs, ...[...text.matchAll(/\bg\.[rx]\("((?:[^"\\]|\\.)*)"\)/g), ...text.matchAll(/\/\*r\*\/"((?:[^"\\]|\\.)*)"/g)].map(m => m[1])])];
  keys.filter(k => !SITE[k]).forEach(k => console.log('كلمة تقرير بلا ترجمة في الموقع: ' + k));
  put(path.join(core, 'Words.kt'), `package com.portist.core

/** كلمات التقارير بالإنجليزية والتركية كما في قاموس الموقع (src/js/00-i18n.js)، ويتحقق اختبار InternalReportTest من مطابقتها. يبنيه tools/words.js */
internal val WORDS: Map<String, Pair<String, String>> = mapOf(
${keys.filter(k => SITE[k]).map(k => `    ${q(k)} to (${q(SITE[k][0])} to ${q(SITE[k][1])})`).join(',\n')}
)
`);
}

// ---------- نصوص الواجهة ----------
const un = s => s.replace(/\\n/g, '\n'), own = new Map(), hidden = new Set();
read(path.join(__dirname, 'ui-words.tsv')).split('\n').forEach((l, n) => {
  if (!l || l[0] === '#') return;
  if (l[0] === '-') { hidden.add(un(l.slice(1))); return }
  const p = l.split('\t').map(un); if (p.length !== 3 || p.some(x => !x)) { bad.push(`سطر ناقص ${n + 1}: ${l}`); return }
  const as = p[0], k = as.replace(/\{#\}/g, '{}'); if (own.has(k)) bad.push('مكرر: ' + k); own.set(k, { as, w: p.slice(1) });
});
const PAPER = new Set(['Paper.kt', 'Reports.kt', 'Words.kt', 'PaperDraw.kt']), out = new Map(), used = new Set(), miss = new Map(), counts = new Map();
/** قطعة تُلصق بآخر جملة أو أولها: تصبح قالباً كاملاً مكان الباقي فيه قيمة */
const whole = (k, w) => { const shift = s => s.replace(/\{(\d)\}/g, (_, d) => `{${+d + 1}}`);
  if (/^[\s،.؛]/.test(k)) { k = '{}' + k; w = w.map(x => '{1}' + shift(x)) }
  if (/\s$/.test(k)) { const n = k.split('{').length; k += '{}'; w = w.map(x => x + `{${n}}`) }
  return [k, w] };
/** قيمتان متلاصقتان قيمة واحدة */
const join = (k, w) => { for (let i; (i = k.search(/\{\}\{\}/)) >= 0;) { const n = k.slice(0, i).split('{').length; k = k.replace('{}{}', '{}'); w = w.map(x => { if (!x.includes(`{${n}}{${n + 1}}`)) bad.push('ترتيب قيمتين متلاصقتين: ' + k); return x.replace(`{${n}}{${n + 1}}`, `{${n}}`).replace(/\{(\d)\}/g, (_, d) => `{${+d > n ? d - 1 : d}}`) }) } return [k, w] };
const add = (k0, w0) => { const [k, w] = join(...whole(k0, w0)), n = k.split(/\{#?\}/).length - 1; w.forEach(x => { for (let i = 1; i <= n; i++) if (!x.includes(`{${i}}`)) bad.push(`القيمة ${i} ناقصة: ${x}`) }); out.set(k, w.map(x => x.replace(/«/g, '“').replace(/»/g, '”'))) };
const take = (t, must) => { used.add(t); if (hidden.has(t) || !/[ء-ي]/.test(t.replace(/\{\}/g, ''))) return; const o = own.get(t); if (o) add(o.as, o.w); else if (SITE[t]) add(t, SITE[t]); else if (must) miss.set(t, must) };
for (const f of [...walk(path.join(app, 'app/src/main/kotlin')), ...walk(path.join(app, 'core/src/main/kotlin'))]) {
  const b = path.basename(f), must = PAPER.has(b) ? null : b, x = scan(read(f)); x.texts.forEach(t => take(t, must));
  x.counts.forEach(c => used.add(c) && counts.set(c, b));
}
// رسائل الخادم، وأسماء العمليات التي يسجلها الموقع
const lits = s => [...s.matchAll(/(['"`])((?:(?!\1)[^\\\n]|\\.)*?[ء-ي](?:(?!\1)[^\\\n]|\\.)*?)\1/g)].map(m => m[2]);
['core.js', 'docs.js', 'fcm.js'].forEach(f => lits(read(path.join(root, 'lib', f))).forEach(t => take(t)));
fs.readdirSync(path.join(root, 'src/js')).filter(f => f !== '00-i18n.js').forEach(f => { for (const m of read(path.join(root, 'src/js', f)).matchAll(/logAct\(([^;]{0,200})/g)) lits(m[1]).forEach(t => take(t)) });
// ما كُتب في الملف ولا يظهر حرفياً في الشيفرة: جمل الخادم المركّبة ووحدات العدّ
const loose = []; own.forEach((o, k) => { if (!used.has(k)) { if (!k.includes('|')) add(o.as, o.w); if (!/\{/.test(k)) loose.push(k) } });
// صيغ العدد آخراً: «يوماً» وحدها تعني يوماً واحداً. و{1} في صيغة الجمع لمن يسبق العددَ كلام
counts.forEach((b, c) => { const o = own.get(c); if (!o) { miss.set(c, b); return } const [one, two, few, many] = c.split('|'), w = o.w.map(y => y.split('|')), n = (y, v) => y[1].includes('{1}') ? y[1].replace('{1}', v) : v + ' ' + y[1];
  if (one) add(one, w.map(y => y[0])); if (two) add(two, w.map(y => n(y, 2))); for (const k of [few, many]) add('{#} ' + k, w.map(y => n(y, '{1}'))) });
const esc = s => s.replace(/\n/g, '\\n');
put(path.join(app, 'core/src/main/resources/ui.tsv'), [...out].map(([k, w]) => [k, ...w].map(esc).join('\t')).sort().join('\n') + '\n');
miss.forEach((f, t) => bad.push(`بلا ترجمة (${f}): ${esc(t)}`));
bad.forEach(x => console.log(x)); console.log(`${out.size} نصاً${check ? '' : `، وفي ui-words.tsv ${loose.length} لا يظهر حرفياً في الشيفرة`}`);
if (process.argv.includes('--loose')) console.log(loose.join('\n'));
if (bad.length && check) process.exit(1);
