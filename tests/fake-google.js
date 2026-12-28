// بديل محلي لطلبَي Google اللذين يحتاجهما lib/fcm.js: رمز الدخول بمفتاح الخدمة، وإرسال رسالة FCM.
// يتحقق من التوقيع ومن شكل الرسالة كما في وصف الواجهة المنشور (fcm.googleapis.com/$discovery/rest?version=v1)، ويسجّل ما وصله في sent.
const crypto = require('crypto'), real = globalThis.fetch;
const { privateKey, publicKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048, privateKeyEncoding: { type: 'pkcs8', format: 'pem' }, publicKeyEncoding: { type: 'spki', format: 'pem' } });
const MAIL = 'firebase-adminsdk-test@demo-app.iam.gserviceaccount.com', LOGIN = 'https://oauth2.googleapis.com/token', SEND = 'https://fcm.googleapis.com/v1/projects/demo-app/messages:send';
const file = JSON.stringify({ type: 'service_account', project_id: 'demo-app', private_key_id: 'kid-1', private_key: privateKey, client_email: MAIL, client_id: '1', auth_uri: 'https://accounts.google.com/o/oauth2/auth', token_uri: LOGIN, universe_domain: 'googleapis.com' }, null, 2);
// say: ردود الطلبات القادمة بترتيبها بدل القبول، كـ {code, why} أو 'down' لانقطاع الشبكة
const g = { file, sent: [], logins: 0, live: '', say: [], loginSay: [] };
const reply = (code, j) => new Response(JSON.stringify(j), { status: code, headers: { 'Content-Type': 'application/json; charset=UTF-8' } });
const error = (code, status, message, details) => reply(code, { error: { code, message, status, details } });
const only = (o, keys) => Object.keys(o).every(k => keys.includes(k));
function login(o) {
  const b = new URLSearchParams(o.body), [h, c, s] = String(b.get('assertion')).split('.'), J = x => JSON.parse(Buffer.from(x, 'base64url')), now = Date.now() / 1000;
  const good = b.get('grant_type') === 'urn:ietf:params:oauth:grant-type:jwt-bearer' && J(h).alg === 'RS256' && J(h).kid === 'kid-1' && crypto.verify('RSA-SHA256', Buffer.from(h + '.' + c), publicKey, Buffer.from(s, 'base64url'));
  const x = J(c); if (!good || x.iss !== MAIL || x.aud !== LOGIN || x.scope !== 'https://www.googleapis.com/auth/firebase.messaging' || x.iat > now + 1 || x.exp - x.iat > 3600 || x.exp < now) return reply(400, { error: 'invalid_grant', error_description: 'Invalid JWT Signature.' });
  g.logins++; g.live = 'ya29.test-' + g.logins; return reply(200, { access_token: g.live, expires_in: 3599, token_type: 'Bearer' });
}
function send(o) {
  if (o.headers.Authorization !== 'Bearer ' + g.live) return error(401, 'UNAUTHENTICATED', 'Request had invalid authentication credentials.');
  const b = JSON.parse(o.body), m = b.message || {}, a = m.android || {}, to = m.fid || m.token;
  const good = only(b, ['message']) && only(m, ['fid', 'token', 'data', 'android']) && !!m.fid !== !!m.token && only(a, ['priority', 'ttl', 'collapseKey', 'restrictedPackageName']) && ['HIGH', 'NORMAL'].includes(a.priority) && /^\d+s$/.test(a.ttl) && Object.entries(m.data).every(([k, v]) => typeof v === 'string' && !/^(from|message_type|google\.|gcm\.)/.test(k)) && (m.fid ? !m.fid.includes(':') : m.token.includes(':'));
  if (!good) return error(400, 'INVALID_ARGUMENT', 'Invalid JSON payload received.', [{ '@type': 'type.googleapis.com/google.rpc.BadRequest', fieldViolations: [{ field: 'message', description: 'Invalid' }] }]);
  g.sent.push({ to, data: m.data, raw: o.body }); return reply(200, { name: 'projects/demo-app/messages/0:' + g.sent.length });
}
globalThis.fetch = async (url, o = {}) => {
  const u = String(url); if (u !== LOGIN && u !== SEND) return real(url, o);
  const x = (u === LOGIN ? g.loginSay : g.say).shift(); if (x === 'down') throw new TypeError('fetch failed');
  if (x && u === LOGIN) return reply(x.code, { error: x.why, error_description: x.text });
  if (x) return error(x.code, x.status || x.why, x.text || x.why, x.field ? [{ '@type': 'type.googleapis.com/google.rpc.BadRequest', fieldViolations: [{ field: x.field, description: 'Invalid registration token' }] }] : [{ '@type': 'type.googleapis.com/google.firebase.fcm.v1.FcmError', errorCode: x.why }]);
  return u === LOGIN ? login(o) : send(o);
};
module.exports = g;
