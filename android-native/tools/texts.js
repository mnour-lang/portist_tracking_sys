// يستخرج النصوص العربية من مصادر كوتلن: كل نص حرفي، والقوالب التي فيها قيم (تظهر القيمة {} )، وصيغ العدد في counted(…)
const fs = require('fs'), path = require('path'), AR = /[\u0600-\u06FF]/;
const walk = d => fs.readdirSync(d).flatMap(f => { const p = path.join(d, f); return fs.statSync(p).isDirectory() ? walk(p) : p.endsWith('.kt') ? [p] : [] });
function scan(s) {
  const out = [], counts = []; let i = 0;
  const str = () => { // يقف على علامة الاقتباس الأولى، ويعيد النص بعد حل الهروب
    const raw = s.startsWith('"""', i); i += raw ? 3 : 1; let t = '';
    while (i < s.length) {
      if (raw ? s.startsWith('"""', i) : s[i] === '"') { i += raw ? 3 : 1; break }
      if (!raw && s[i] === '\\') { if (s[i + 1] === 'u') { t += String.fromCharCode(parseInt(s.substr(i + 2, 4), 16)); i += 6 } else { t += ({ n: '\n', t: '\t', r: '\r' })[s[i + 1]] || s[i + 1]; i += 2 } continue }
      if (s[i] === '$' && s[i + 1] === '{') { i += 2; t += '{}'; code('}'); continue }
      if (s[i] === '$' && /[A-Za-z_]/.test(s[i + 1] || '')) { i++; t += '{}'; while (/[A-Za-z0-9_]/.test(s[i] || '')) i++; continue }
      t += s[i++];
    }
    return t;
  };
  const code = end => { let depth = 0;
    while (i < s.length) {
      if (s.startsWith('//', i)) { while (i < s.length && s[i] !== '\n') i++; continue }
      if (s.startsWith('/*', i)) { i = s.indexOf('*/', i) + 2; continue }
      if (s[i] === "'") { i += s[i + 1] === '\\' ? (s[i + 2] === 'u' ? 8 : 4) : 3; continue }
      if (s.startsWith('counted(', i) && !/[A-Za-z]/.test(s[i - 1] || '') && s.slice(i - 4, i) !== 'fun ') { const from = out.length; i += 8; let d = 1; while (d > 0) { if (s[i] === '"') { out.push(str()); continue } if (s[i] === '(') d++; if (s[i] === ')') d--; i++ } const w = out.splice(from); if (w.length >= 4) counts.push(w.splice(-4).join('|')); out.push(...w); continue }
      if (s[i] === '"') { const at = out.length, t = str(); out.splice(at, 0, t); continue }
      if (s[i] === '{') depth++;
      if (s[i] === '}') { if (end && depth === 0) { i++; return } depth-- }
      i++;
    } };
  code(); return { texts: out.filter(t => AR.test(t)), counts };
}
module.exports = { walk, scan, AR };
