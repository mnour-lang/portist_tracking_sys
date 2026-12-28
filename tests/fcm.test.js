// التنبيهات الفورية لتطبيق أندرويد (lib/fcm.js) على بديل محلي لخادم Google: node tests/fcm.test.js
const G = require('./fake-google'), { PGlite } = require('@electric-sql/pglite'), { makeHandler } = require('../lib/core');
(async () => {
  let fails = 0; const ck = (t, c) => { if (!c) fails++; console.log((c ? 'PASS ' : 'FAIL ') + t); };
  const pg = new PGlite(), sql = async (t, p) => (await pg.query(t, p || [])).rows, make = v => makeHandler({ sql, env: Object.assign({ APP_PASSWORD: 'k', __TEST: 1 }, v === undefined ? {} : { FIREBASE_SERVICE_ACCOUNT: v }) });
  let H = make(G.file); const as = (u, o) => H.run(Object.assign({ pw: 'k', u, uh: 'h-' + u }, o));
  const mkU = (id, user, perms, extra) => Object.assign({ id, user, name: 'اسم ' + user, salt: 's' + id, hash: 'h-' + user, admin: false, perms, active: true }, extra || {});
  const U = { boss: mkU('BO', 'boss', [], { admin: true }), d1: mkU('D1', 'd1', ['deliver', 'ch', 'cm', 'tk']), d2: mkU('D2', 'd2', ['deliver', 'ch']), cu: mkU('CU', 'cu', [], { role: 'cust', custIds: ['k1'] }) };
  for (const u of Object.values(U)) if (!(await as('boss', { a: 'usave', user: u })).ok) ck('user ' + u.user, false);
  const fid = n => 'cAbCdEfGhIjKlMnOpQrS' + String(n).padStart(2, '0'), rows = async () => (await sql("SELECT ep,uid FROM push_subs ORDER BY ep")).map(r => r.ep.slice(4) + '=' + r.uid);
  const took = () => G.sent.splice(0), C = (id, o) => Object.assign({ id, cust: 'مؤسسة الريان', goods: 'سر داخلي', pk: '10', dl: [], rcN: 'ماجد', rcP: '0944', rcC: 'دمشق', rcA: 'المزة' }, o || {});
  await as('boss', { a: 'kvput', ops: [{ k: 'pst_cust', id: 'k1', v: { id: 'k1', name: 'مؤسسة الريان', aliases: [] } }] });
  await as('boss', { a: 'shsave', code: 'SH-1', isNew: true, d: { st: 'ar', stat: 'ar', hist: [], cons: ['a', 'b', 'c', 'd', 'e', 'f', 'g'].map(x => C(x)) } });
  const give = (cids, id = 'D1') => as('boss', { a: 'dlvsend', ship: 'SH-1', cids, to: { id }, note: 'اتصل به' });

  // التسجيل
  ck('phone: registers and learns that instant alerts are on', (r => r.ok === 1 && r.on === 1)(await as('d1', { a: 'pushphone', id: fid(1), v: '1.0.10' })) && (await rows()).join() === fid(1) + '=D1');
  ck('phone: a malformed identifier is refused', !!(await as('d1', { a: 'pushphone', id: 'x y' })).err && !!(await as('d1', { a: 'pushphone' })).err && !!(await as('d1', { a: 'pushphone', id: 'a'.repeat(900) })).err);
  ck('phone: needs a signed-in user', !!(await H.run({ pw: 'k', a: 'pushphone', id: fid(1) })).err);

  // إشعار التسليم لحظة صدوره، بلا أي بيانات شخصية أو مالية
  let r = await give(['a', 'b']), S = took();
  ck('notice: one message to the phone at once, with the numbers', S.length === 1 && S[0].to === fid(1) && S[0].data.k === 'dlv' && S[0].data.no === r.items.map(x => x.no).join() && r.items.length === 2);
  ck('notice: only the kind and the numbers leave through Google', Object.keys(S[0].data).sort().join() === 'k,no' && !/[\u0600-\u06FF]|0944/.test(S[0].raw));
  ck('notice: high priority, kept one day for a phone that is off', (m => m.android.priority === 'HIGH' && m.android.ttl === '86400s' && !m.notification && !m.android.notification)(JSON.parse(S[0].raw).message));
  await give(['c', 'd', 'e', 'f']); S = took();
  ck('notice: many at once in one message without numbers', S.length === 1 && JSON.stringify(S[0].data) === '{"k":"dlv"}');
  ck('google: one sign-in serves all messages', G.logins === 1);
  await as('boss', { a: 'pushphone', id: fid(9) }); await as('d1', { a: 'dlvcall', no: 'DA-0001', note: 'غداً' }); S = took();
  ck('notice: the issuer hears when the recipient was contacted', S.length === 1 && S[0].to === fid(9) && S[0].data.no === 'DA-0001');
  await as('boss', { a: 'dlvvoid', no: 'DA-0002', why: 'تأجيل' }); S = took();
  ck('notice: cancelling reaches the employee', S.length === 1 && S[0].to === fid(1) && S[0].data.no === 'DA-0002');
  await give(['g'], 'BO'); ck('notice: nothing to oneself', took().length === 0);

  // بقية تنبيهات الموقع بالطريق نفسه، بنوعها فقط
  await as('boss', { a: 'chlist' }); await as('boss', { a: 'chsend', id: 'gen', body: 'كلام خاص' }); S = took();
  ck('chat: kind only, never the text or the name', S.length === 1 && JSON.stringify(S[0].data) === '{"k":"ch"}');
  await as('boss', { a: 'cmadd', rt: 'shipment', rid: 'SH-1', body: 'انتبه @d1', men: ['D1'] }); await as('boss', { a: 'tksave', task: { title: 'مهمة', who: 'D1' } }); S = took();
  ck('mention and task: kind only', S.map(x => JSON.stringify(x.data)).join() === '{"k":"men"},{"k":"tk"}');
  ck('customer: may register their own phone', (await as('cu', { a: 'pushphone', id: fid(5) })).on === 1);
  { const d = (await as('boss', { a: 'shlist' })).items[0].d; d.st = d.stat = 'cu'; await as('boss', { a: 'shsave', code: 'SH-1', d }); } S = took();
  ck('customer: a new stage of their shipment, kind only', S.length === 1 && S[0].to === fid(5) && JSON.stringify(S[0].data) === '{"k":"sh"}');
  await as('d1', { a: 'pushtest' }); ck('the browser test button does not ring the phone', took().length === 0);

  // ما استجد يُعرف بوقته: رسالة جديدة بعد القراءة خبر جديد ولو بقي العدد نفسه
  const b1 = await as('d1', { a: 'inbox' }); await as('d1', { a: 'chmsgs', id: 'gen' }); const b2 = await as('d1', { a: 'inbox' }); await as('boss', { a: 'chsend', id: 'gen', body: 'ثانية' }); const b3 = await as('d1', { a: 'inbox' }); took();
  ck('inbox: the time of the newest item tells a new message from an old one', b1.ch === 1 && b1.at.ch > 0 && b2.ch === 0 && b2.at.ch === 0 && b3.ch === 1 && b3.at.ch > b1.at.ch && b1.men === 1 && b1.at.men > 0 && b1.tk.open === 1 && b1.at.tk > 0);
  await as('d1', { a: 'tksave', task: { title: 'لي', who: 'D1' } }); ck('inbox: my own task is not news', (await as('d1', { a: 'inbox' })).at.tk === b1.at.tk);

  // تجربة من الجوال
  ck('test: rings this phone only', (await as('d1', { a: 'pushphonetest', id: fid(1) })).ok === 1 && (x => x.length === 1 && x[0].to === fid(1) && JSON.stringify(x[0].data) === '{"k":"test"}')(took()));
  ck('test: not for the phone of someone else', !!(await as('d2', { a: 'pushphonetest', id: fid(1) })).err && took().length === 0);

  // أعطال Google
  const test1 = () => as('d1', { a: 'pushphonetest', id: fid(1) }), logs = async () => (await sql("SELECT msg FROM syslog WHERE a='fcm' ORDER BY ts")).map(x => x.msg);
  G.say.push({ code: 503, why: 'UNAVAILABLE' }); ck('google: a passing failure is retried once', (await test1()).ok === 1 && took().length === 1);
  G.say.push('down'); ck('google: so is a dropped connection', (await test1()).ok === 1 && took().length === 1);
  G.say.push('down', 'down'); ck('google: no answer twice is said plainly', /لا تستجيب/.test((await test1()).err) && took().length === 0);
  G.live = 'revoked'; ck('google: an expired sign-in is renewed', (await test1()).ok === 1 && G.logins === 2 && took().length === 1);
  G.say.push({ code: 403, why: 'SENDER_ID_MISMATCH' }); ck('google: a key of another project is said, and the phone stays registered', /لمشروع آخر/.test((await test1()).err) && (await rows()).includes(fid(1) + '=D1'));
  G.say.push({ code: 403, why: 'PERMISSION_DENIED' }); ck('google: a key without permission is said', /لا يسمح/.test((await test1()).err));
  ck('google: problems are in the system log once an hour, without the key', (l => l.length === 3 && !/PRIVATE|ya29/.test(l.join()))(await logs()));
  G.say.push({ code: 503, why: 'UNAVAILABLE' }, { code: 503, why: 'UNAVAILABLE' }); r = await give(['a']); ck('a notice is issued even when Google is down', r.ok === 1 && r.items[0].no === 'DA-0001' && took().length === 0);
  G.say.push({ code: 404, status: 'NOT_FOUND', why: 'UNREGISTERED' }); ck('google: a removed app is forgotten', /لم يعد/.test((await test1()).err) && !(await rows()).includes(fid(1) + '=D1'));
  ck('test: an unregistered phone is told to register again', /غير مسجّل/.test((await test1()).err));
  await as('d1', { a: 'pushphone', id: fid(1) }); G.say.push({ code: 400, status: 'INVALID_ARGUMENT', field: 'message.fid' }); await give(['a']); ck('google: an identifier it calls invalid is forgotten too', !(await rows()).includes(fid(1) + '=D1'));
  const old = 'cAbCdEfGhIjKlMnOpQrStU:APA91b' + 'x'.repeat(140); await as('d1', { a: 'pushphone', id: old }); await test1(); await as('d1', { a: 'pushphonetest', id: old }); S = took();
  ck('google: the older kind of identifier goes in its own field', S.length === 1 && JSON.parse(S[0].raw).message.token === old); await as('d1', { a: 'pushphoneoff', id: old });

  // لمن الجوال الآن
  await as('d1', { a: 'pushphone', id: fid(1) }); await as('d2', { a: 'pushphone', id: fid(1) }); await give(['a']);
  ck('phone: belongs to the last one who signed in on it', took().length === 0 && (await rows()).includes(fid(1) + '=D2'));
  await as('d1', { a: 'pushphoneoff', id: fid(1) }); ck('phone: only its owner takes it off', (await rows()).includes(fid(1) + '=D2'));
  await as('d2', { a: 'pushphoneoff', id: fid(1) }); ck('phone: signing out stops the alerts', !(await rows()).some(x => x.startsWith(fid(1))));
  for (let i = 20; i < 33; i++) await as('d1', { a: 'pushphone', id: fid(i) }); ck('phone: ten per person, the newest ones', (await rows()).filter(x => /=D1$/.test(x)).join() === [...Array(10)].map((_, i) => fid(23 + i) + '=D1').join());
  await give(['a']); ck('phone: every phone of the employee rings', took().map(x => x.to).sort().join() === [...Array(10)].map((_, i) => fid(23 + i)).join());
  await as('boss', { a: 'usave', user: Object.assign({}, U.d1, { active: false }) }); ck('phone: a suspended account gets nothing', !(await rows()).some(x => /=D1$/.test(x)));
  await as('d2', { a: 'pushphone', id: fid(2) }); await as('boss', { a: 'udel', id: 'D2' }); ck('phone: nor a deleted one', !(await rows()).some(x => /=D2$/.test(x)));
  await as('boss', { a: 'usave', user: U.d1 }); await as('d1', { a: 'pushphone', id: fid(1) });

  // المفتاح كما قد يُلصق في الإعدادات
  const with_ = async v => { H = make(v); const x = await test1(); return x.ok ? 'ok' + took().length : x.err; };
  ck('key: as Base64', await with_(Buffer.from(G.file).toString('base64')) === 'ok1');
  ck('key: line breaks inside the private key turned into real ones', await with_('  ' + G.file.replace(/\\n/g, '\n') + '\n') === 'ok1' && await with_(JSON.stringify(JSON.parse(G.file)).replace(/\\n/g, '\r\n')) === 'ok1');
  ck('key: the other Firebase file is recognised', /google-services\.json/.test(await with_('{"project_info":{"project_id":"x"},"client":[]}')));
  ck('key: a part of the file, or other text', /غير كامل/.test(await with_(G.file.slice(0, 300))) && /غير كامل/.test(await with_('abc')) && /غير كامل/.test(await with_('null')) && /غير كامل/.test(await with_(G.file.replace(/MII\w{40}/, 'x'))));
  G.loginSay.push({ code: 400, why: 'invalid_grant', text: 'Invalid JWT Signature.' }); ck('key: deleted in Google', /رفض Google/.test(await with_(G.file)));
  const says = async (who, v, say) => { H = make(v); if (say) G.loginSay.push(...say); const x = await as(who, { a: 'pushphone', id: fid(who === 'boss' ? 9 : 1) }); return x.on + ' ' + x.why; }, no = [{ code: 400, why: 'invalid_grant', text: 'Invalid JWT Signature.' }];
  ck('key: a wrong one is found when the phone registers, and the manager reads why', /^0 رفض Google/.test(await says('boss', G.file, no)) && /^0 مفتاح .* غير كامل/.test(await says('boss', 'abc')) && /^0 لم يُضف/.test(await says('boss')));
  ck('key: an employee only learns that alerts are not instant', await says('d1', G.file, no) === '0 ' && await says('d1') === '0 ');
  ck('key: Google not answering does not condemn it', await says('boss', G.file, ['down', 'down']) === '1 ' && await says('boss', G.file) === '1 ');
  H = make(undefined); ck('no key: the phone registers and is told so, nothing is sent and nothing breaks', (await as('d1', { a: 'pushphone', id: fid(1) })).on === 0 && /لم يُضف مفتاح/.test((await test1()).err) && (await give(['a'])).ok === 1 && took().length === 0);
  console.log(fails ? 'FAILED: ' + fails : 'FCM OK'); process.exit(fails ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
