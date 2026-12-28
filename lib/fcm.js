'use strict';
/*
 * التنبيهات الفورية لتطبيق أندرويد عبر Firebase Cloud Messaging (HTTP v1).
 * لا يمر عبر Google إلا نوع الخبر ورقم إشعار التسليم. الأسماء وبقية التفاصيل يجلبها التطبيق من /api بجلسة صاحبه.
 * المفتاح في متغير البيئة FIREBASE_SERVICE_ACCOUNT: محتوى ملف firebase-adminsdk كاملاً. من دونه لا يُرسل شيء، ويبقى فحص التطبيق الدوري.
 */
const crypto = require('crypto');
const LOGIN = 'https://oauth2.googleapis.com/token', SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';
const DAY = '86400s';   // جوال مغلق أكثر من يوم يجد الخبر عند فتح التطبيق
const b64u = s => Buffer.from(s).toString('base64url'), wait = ms => new Promise(r => setTimeout(r, ms));

/** code: none بلا مفتاح، key المتغير نفسه، auth رفض Google المفتاح، off الخدمة غير مفعّلة، project مشروع آخر، busy لا يستجيب الآن */
class FcmError extends Error { constructor(code, message) { super(message); this.code = code; } }
const SAY = {
  none: 'لم يُضف مفتاح Firebase إلى إعدادات الخادم بعد',
  key: 'مفتاح Firebase في إعدادات الخادم غير كامل. انسخ محتوى ملف firebase-adminsdk كله من جديد',
  wrong: 'الملف الموضوع في إعدادات الخادم هو google-services.json. المطلوب ملف المفتاح الذي في اسمه firebase-adminsdk',
  auth: 'رفض Google مفتاح Firebase. أنشئ مفتاحاً جديداً وضعه في إعدادات الخادم',
  off: 'لا يسمح مشروع Firebase لهذا المفتاح بإرسال التنبيهات. تأكد أن خدمة Firebase Cloud Messaging مفعّلة فيه',
  project: 'مفتاح Firebase في إعدادات الخادم لمشروع آخر غير مشروع التطبيق',
  busy: 'خدمة التنبيهات لدى Google لا تستجيب الآن. حاول بعد قليل',
};
const fail = (code, more) => new FcmError(code === 'wrong' ? 'key' : code, SAY[code] + (more ? ' (' + String(more).slice(0, 160).replace(/[.\s]+$/, '') + ')' : ''));

/** يقبل محتوى الملف كما هو، أو Base64 له، أو بعد أن حوّل اللصق \n داخل المفتاح إلى أسطر */
function readKey(v) {
  let s = String(v || '').trim(), k = null; if (s && s[0] !== '{') s = Buffer.from(s, 'base64').toString('utf8').trim();
  try { k = JSON.parse(s.replace(/-----BEGIN PRIVATE KEY-----[^"]*/, x => x.replace(/\r?\n/g, '\\n'))); } catch (e) { throw fail('key'); }
  if (k && k.project_info) throw fail('wrong');
  if (!k || !k.client_email || !k.project_id || !k.private_key) throw fail('key');
  try { return { mail: k.client_email, project: k.project_id, id: k.private_key_id, sign: crypto.createPrivateKey(k.private_key) }; } catch (e) { throw fail('key'); }
}

module.exports = function makeFcm(env) {
  const raw = String((env && env.FIREBASE_SERVICE_ACCOUNT) || '').trim(); let key = null, tok = null, asking = null;
  function ready() { if (!raw) throw fail('none'); key = key || readKey(raw); }
  /** رمز دخول من Google يصلح ساعة. يبقى في الذاكرة ولا يُحفظ في القاعدة */
  async function login(k) {
    const now = Math.floor(Date.now() / 1000), body = b64u(JSON.stringify({ alg: 'RS256', typ: 'JWT', kid: k.id })) + '.' + b64u(JSON.stringify({ iss: k.mail, scope: SCOPE, aud: LOGIN, iat: now - 5, exp: now + 3595 }));
    const r = await post(LOGIN, { 'Content-Type': 'application/x-www-form-urlencoded' }, new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: body + '.' + crypto.sign('RSA-SHA256', Buffer.from(body), k.sign).toString('base64url') }).toString());
    if (r.code >= 500 || r.code === 429) throw fail('busy', r.code); if (!r.j.access_token) throw fail('auth', r.j.error_description || r.j.error || r.code);
    return { v: r.j.access_token, till: Date.now() + (Math.min(+r.j.expires_in || 3600, 3600) - 300) * 1000 };
  }
  async function access(k) { if (tok && Date.now() < tok.till) return tok.v; asking = asking || login(k).finally(() => { asking = null; }); tok = await asking; return tok.v; }
  /** عطل عابر يستحق محاولة ثانية واحدة: صاحب الطلب ينتظر */
  async function post(url, headers, body) {
    for (let i = 0; ; i++) {
      let r = null, j = {}; try { r = await fetch(url, { method: 'POST', headers, body, signal: AbortSignal.timeout(4000) }); j = await r.json().catch(() => ({})); } catch (e) { if (i) throw fail('busy', e && e.name); }
      if (r && (i || (r.status < 500 && r.status !== 429))) return { code: r.status, j: j || {} };
      await wait(400);
    }
  }
  /** id: رقم الجوال لدى Firebase. يعيد gone إن لم يعد له وجود، فيُحذف من القاعدة */
  async function send(id, data) {
    ready(); const message = { data, android: { priority: 'HIGH', ttl: DAY } }; message[id.includes(':') ? 'token' : 'fid'] = id;   // الشكل القديم للرقم فيه نقطتان
    for (let i = 0; ; i++) {
      const t = await access(key), r = await post('https://fcm.googleapis.com/v1/projects/' + encodeURIComponent(key.project) + '/messages:send', { Authorization: 'Bearer ' + t, 'Content-Type': 'application/json' }, JSON.stringify({ message }));
      if (r.code === 200) return { ok: 1 };
      const e = r.j.error || {}, D = Array.isArray(e.details) ? e.details : [], why = (D.find(d => /FcmError$/.test(d['@type'] || '')) || {}).errorCode || e.status || '';
      if (r.code === 404 || why === 'UNREGISTERED' || (r.code === 400 && D.some(d => (d.fieldViolations || []).some(f => /^message\.(fid|token)$/.test(f.field || ''))))) return { gone: 1 };
      if (r.code === 401) { tok = null; if (!i) continue; throw fail('auth', why); }
      if (why === 'SENDER_ID_MISMATCH') throw fail('project'); if (r.code === 403) throw fail('off', why);
      if (r.code >= 500 || r.code === 429) throw fail('busy', why || r.code); throw new FcmError('bad', 'FCM ' + r.code + ' ' + why + ' ' + String(e.message || '').slice(0, 200));
    }
  }
  /** يرمي إن لم يكن المفتاح صالحاً لدى Google. والعطل العابر ليس حكماً عليه */
  async function check() { ready(); try { await access(key); } catch (e) { if (e.code !== 'busy') throw e; } }
  return { on: !!raw, send, check };
};
