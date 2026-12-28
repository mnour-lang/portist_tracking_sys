// خادم تطوير محلي: الواجهة + /api فوق Postgres داخل الذاكرة (PGlite).
//   APP_PASSWORD=k PORT=8790 node tests/devserver.js
//   FAKE_GOOGLE=1 يضع بديلاً محلياً لـ Google (fake-google.js): ما أُرسل إلى الجوالات يُقرأ من /google، ويُضبط ردّه بـ POST كـ {"say":[…]} أو {"key":0}
const http = require('http'), fs = require('fs'), path = require('path');
const { PGlite } = require('@electric-sql/pglite');
const { makeHandler } = require('../lib/core');
(async () => {
  const pg = new PGlite();
  const google = process.env.FAKE_GOOGLE ? require('./fake-google') : null;
  const start = key => makeHandler({ sql: async (t, p) => (await pg.query(t, p || [])).rows, env: { APP_PASSWORD: process.env.APP_PASSWORD || 'k', __TEST: 1, STRICT_AUTH: '1', FIREBASE_SERVICE_ACCOUNT: key } });
  let H = start(google ? google.file : '');
  async function control(req, res) {
    let b = ''; for await (const c of req) b += c;
    if (b) { const j = JSON.parse(b); if ('key' in j) H = start(j.key ? google.file : ''); if (j.say) google.say.push(...j.say); if (j.loginSay) google.loginSay.push(...j.loginSay); }
    res.end(JSON.stringify(google.sent));
  }
  const page = fs.readFileSync(path.join(__dirname, '..', 'public', 'index.html'));
  http.createServer((req, res) => {
    if (req.url.split('?')[0] === '/api') return H.handler(req, res);
    if (google && req.url === '/google') return control(req, res);
    res.setHeader('Content-Type', 'text/html; charset=utf-8'); res.end(page);
  }).listen(+process.env.PORT || 8790, () => console.log('dev server up'));
})();
