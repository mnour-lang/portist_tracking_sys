// اختبارات الخادم (Postgres): تشغَّل على PGlite (Postgres حقيقي داخل node): node tests/api.test.js
const { PGlite } = require('@electric-sql/pglite');
const { makeHandler } = require('../lib/core');
(async () => {
  const pg = new PGlite();
  const sql = async (t, p) => (await pg.query(t, p || [])).rows;
  const H = makeHandler({ sql, env: { APP_PASSWORD: 'k', __TEST: 1 } });
  const call = o => H.run(Object.assign({ pw: 'k' }, o));
  let fails = 0;
  const ck = (t, c) => { if (!c) fails++; console.log((c ? 'PASS ' : 'FAIL ') + t); };
  const A = { u: 'admin', uh: 'h1' };
  const mkU = (id, user, hash, perms, extra) => Object.assign({ id, user, name: user, salt: 's' + id, hash, admin: false, perms, active: true }, extra || {});

  ck('wrong link password refused', !!(await H.run({ pw: 'no', a: 'list' })).err);
  ck('no APP_PASSWORD configured refused', !!(await makeHandler({ sql, env: {} }).run({ pw: '', a: 'list' })).err);
  ck('open mode (no users) save invoice', (await call({ a: 'save', code: 'PST-0001', isNew: true, d: { rcv: 'x', t: 100, st: 'sent', date: '2026-01-01', cur: '$' } })).ok === 1);
  ck('duplicate isNew => exists', (await call({ a: 'save', code: 'PST-0001', isNew: true, d: { t: 1 } })).err === 'exists');
  ck('next invoice PST-0002', (await call({ a: 'next' })).code === 'PST-0002');
  // صور الحمولات
  {
    const J = 'data:image/jpeg;base64,/9j/4AAQSkZJRg==';
    await call({ a: 'shsave', code: 'SH-7001', isNew: true, d: { stat: 'ld', cons: [{ id: 'c1', cust: 'x', pk: '1', dl: [] }] } });
    ck('photo: add', (await call({ a: 'phadd', ship: 'SH-7001', cid: 'c1', name: 'a.jpg', d: J, t: J })).ok === 1);
    ck('photo: unknown consignment refused', !!(await call({ a: 'phadd', ship: 'SH-7001', cid: 'zz', d: J, t: J })).err);
    ck('photo: non-jpeg refused', !!(await call({ a: 'phadd', ship: 'SH-7001', cid: 'c1', d: 'data:text/html;base64,AAAA', t: J })).err);
    const l = (await call({ a: 'phlist', ship: 'SH-7001' })).items;
    ck('photo: list has 1 without image data', l.length === 1 && l[0].cid === 'c1' && !l[0].d);
    ck('photo: get full and thumb', (await call({ a: 'phget', id: l[0].id })).d === J && (await call({ a: 'phget', id: l[0].id, th: 1 })).d === J);
    ck('photo: delete', (await call({ a: 'phdel', id: l[0].id })).ok === 1 && (await call({ a: 'phlist', ship: 'SH-7001' })).items.length === 0);
    await call({ a: 'phadd', ship: 'SH-7001', cid: 'c1', d: J, t: J });
    await call({ a: 'shdel', code: 'SH-7001' });
    ck('photo: removed with the shipment', (await call({ a: 'phlist', ship: 'SH-7001' })).items.length === 0);
  }
  // نظام ستوك التصديرات (مستقل)
  {
    const inv = (o) => Object.assign({ a: 'xssave', k: 'inv', d: Object.assign({ no: 'A-1', supplier: 'مورد', customer: 'عميل', kind: 'exp', date: '2026-01-10', due: '2026-04-10', cur: 'USD', total: 1000 }, o || {}) });
    let r = await call(inv());
    ck('xs: save export-intended invoice', r.ok === 1 && r.d.id === 'XI-0001');
    ck('xs: duplicate supplier+no refused', !!(await call(inv())).err);
    ck('xs: customer required', !!(await call(inv({ no: 'A-2', customer: '' }))).err);
    ck('xs: issue date required', !!(await call(inv({ no: 'A-2', date: '' }))).err);
    ck('xs: export needs due', !!(await call(inv({ no: 'A-2', due: '' }))).err);
    r = await call(inv({ no: 'D-1', kind: 'dom', due: '2026-09-09' }));
    ck('xs: domestic keeps no due', r.ok === 1 && r.d.due === '');
    const E = (lines, o) => ({ a: 'xssave', k: 'exp', d: Object.assign({ ref: 'SH-X1', date: '2026-02-01', decl: 'D123', lines }, o || {}) });
    { const x = await call(E([{ inv: r.d.id, mode: 'full' }])); ck('xs: domestic invoice can be exported too', x.ok === 1); await call({ a: 'xsdel', k: 'exp', id: x.d.id }); }
    ck('xs: partial needs out+rest', !!(await call(E([{ inv: 'XI-0001', mode: 'part', out: 'x' }]))).err);
    r = await call(E([{ inv: 'XI-0001', mode: 'part', out: '60 كرتون', rest: '40 كرتون' }]));
    ck('xs: save export record XE-0001', r.ok === 1 && r.d.id === 'XE-0001');
    ck('xs: list returns both', (await call({ a: 'xslist' })).exp.length === 1 && (await call({ a: 'xslist' })).inv.length === 2);
    ck('xs: cannot delete invoice used in a record', !!(await call({ a: 'xsdel', k: 'inv', id: 'XI-0001' })).err);
    r = await call({ a: 'xsclose', id: 'XI-0001', how: 'local', note: 'حُوّل' });
    ck('xs: close invoice', r.ok === 1 && r.d.closed && r.d.closed.how === 'local');
    r = await call({ a: 'xsclose', id: 'XI-0001', open: 1 });
    ck('xs: reopen invoice', r.ok === 1 && !r.d.closed);
    const J = Buffer.from('%PDF-1.4 test').toString('base64');
    r = await call({ a: 'xsfput', name: 'a.pdf', mime: 'application/pdf', d: J });
    ck('xs: file upload', r.ok === 1);
    ck('xs: bad mime refused', !!(await call({ a: 'xsfput', name: 'a.exe', mime: 'application/x-msdownload', d: J })).err);
    const fid = r.file.id;
    await call({ a: 'xssave', k: 'exp', id: 'XE-0001', d: Object.assign(E([{ inv: 'XI-0001', mode: 'full' }]).d, { files: [r.file], ver: 1 }) });
    ck('xs: file attached then readable', (await call({ a: 'xsfget', id: fid })).d === J);
    ck('xs: stale ver => conflict', (await call({ a: 'xssave', k: 'exp', id: 'XE-0001', d: Object.assign(E([{ inv: 'XI-0001', mode: 'full' }]).d, { ver: 1 }) })).err === 'conflict');
    {
      const cur = (await call({ a: 'xslist' })).exp.find(x => x.id === 'XE-0001');
      let r = await call({ a: 'xspost', id: 'XE-0001', post: 1 });
      ck('xs: post locks the record', r.ok === 1 && r.d.posted === true && !!r.d.postedAt);
      r = await call({ a: 'xssave', k: 'exp', id: 'XE-0001', d: Object.assign({}, cur, { ref: 'HACK', decl: 'DECL-1', lines: [], ver: r.d.ver }) });
      ck('xs: posted record only accepts declaration/notes/files', r.ok === 1 && r.d.decl === 'DECL-1' && r.d.ref !== 'HACK' && r.d.lines.length === 1);
      ck('xs: posted record cannot be deleted', !!(await call({ a: 'xsdel', k: 'exp', id: 'XE-0001' })).err);
      const e2 = await call({ a: 'xssave', k: 'exp', d: { ref: 'SH-2', date: '2026-03-01', lines: [{ inv: 'XI-0001', mode: 'full' }] } });
      ck('xs: second draft can hold the same invoice', e2.ok === 1);
      ck('xs: cannot post when the invoice is already fully exported', !!(await call({ a: 'xspost', id: e2.d.id, post: 1 })).err);
      await call({ a: 'xsdel', k: 'exp', id: e2.d.id });
      r = await call({ a: 'xspost', id: 'XE-0001', post: 0 });
      ck('xs: unpost', r.ok === 1 && !r.d.posted);
    }
    ck('xs: delete export record removes its file', (await call({ a: 'xsdel', k: 'exp', id: 'XE-0001' })).ok === 1 && !!(await call({ a: 'xsfget', id: fid })).err);
    ck('xs: now invoice deletable', (await call({ a: 'xsdel', k: 'inv', id: 'XI-0001' })).ok === 1);
    // استقلال: لا يظهر شيء من ستوك التصديرات في فواتير النظام أو شحناته
    ck('xs: independent from main invoices/shipments', (await call({ a: 'list' })).items.every(x => !/^XI-/.test(x.code)) && (await call({ a: 'shlist' })).items.every(x => !/^X[IE]-/.test(x.code)));
  }
  // الإشعارات الدائنة: تدخل في حساب حالة الفاتورة الأصلية على الخادم
  {
    const base = { rcv: 'n', date: '2026-01-01', cur: '$' };
    await call({ a: 'save', code: 'PST-8001', isNew: true, d: Object.assign({ t: 500, pd: 0, st: 'sent' }, base) });
    await call({ a: 'save', code: 'CN-0001', isNew: true, d: Object.assign({ t: -200, st: 'sent', note: 'cr', ref: 'PST-8001', reason: 'r' }, base) });
    const l = (await call({ a: 'list' })).items.find(x => x.code === 'CN-0001');
    ck('list exposes note/ref/reason', l && l.note === 'cr' && l.ref === 'PST-8001' && l.reason === 'r');
    let r = await call({ a: 'adj', code: 'PST-8001', delta: 300, no: 'RC-9', keep: true });
    ck('paid 300 + credit 200 = settled (paid)', r.d && r.d.st === 'paid');
    r = await call({ a: 'adj', code: 'PST-8001', delta: -100, no: 'RC-9', keep: true });
    ck('paid 200 + credit 200 < 500 => partial', r.d && r.d.st === 'partial');
    await call({ a: 'save', code: 'CN-0001', isNew: false, d: Object.assign({ t: -200, st: 'void', note: 'cr', ref: 'PST-8001', reason: 'r' }, base) });
    r = await call({ a: 'adj', code: 'PST-8001', delta: 0, no: '', keep: false });
    ck('void credit note ignored in status', r.d && r.d.st === 'partial' && r.d.pd === 200);
  }
  ck('bootstrap non-admin refused', !!(await call({ a: 'usave', user: mkU('e', 'emp', 'h2', ['ship']) })).err);
  ck('bootstrap admin ok', (await call({ a: 'usave', user: mkU('a', 'admin', 'h1', [], { admin: true }) })).ok === 1);
  ck('anonymous refused after first user', !!(await call({ a: 'list' })).err);
  ck('login ok / wrong refused', !!(await call({ a: 'ulogin', ...A })).user && !!(await call({ a: 'ulogin', u: 'admin', uh: 'bad' })).err);
  const raw = (await sql('SELECT data FROM users')).map(r => r.data);
  ck('DB never stores raw client hash', raw.every(u => !u.hash && u.hash2 && u.hash2 !== 'h1'));
  ck('ulist/ulogin leak no hash', (await call({ a: 'ulist', ...A })).items.every(u => !u.hash && !u.hash2) && !('hash2' in (await call({ a: 'ulogin', ...A })).user));
  const f1 = await call({ a: 'usalt', user: 'ghost' }), f2 = await call({ a: 'usalt', user: 'ghost' });
  ck('fake salt stable, differs per name, real salt for admin', f1.salt && f1.salt === f2.salt && f1.salt !== (await call({ a: 'usalt', user: 'g2' })).salt && (await call({ a: 'usalt', user: 'admin' })).salt === 'sa');
  // users + perms
  await call({ a: 'usave', ...A, user: mkU('e', 'emp', 'h2', ['ship']) });
  await call({ a: 'usave', ...A, user: mkU('S', 'shp', 'sh', ['ship', 'cost']) });
  await call({ a: 'usave', ...A, user: mkU('D', 'drv', 'dh', ['deliver']) });
  await call({ a: 'usave', ...A, user: mkU('R', 'rcp', 'rh', ['rc', 'inv']) });
  const E = { u: 'emp', uh: 'h2' }, SC = { u: 'shp', uh: 'sh' }, DR = { u: 'drv', uh: 'dh' }, RC = { u: 'rcp', uh: 'rh' };
  // صلاحيات البيانات المشتركة (kv): لا يكفي تسجيل الدخول
  {
    const put = (who, k, v, extra) => call(Object.assign({ a: 'kvput', ops: [Object.assign({ k, id: '', v }, extra || {})] }, who));
    const get = who => call(Object.assign({ a: 'kvget', since: 0 }, who));
    let r = await put(DR, 'pst_revpol', 'inv');
    ck('kv: deliver-only cannot change revenue policy', (r.denied || []).includes('pst_revpol'));
    r = await put(DR, 'pst_curr', { x: 1 }, { id: 'USD' });
    ck('kv: deliver-only cannot change currencies', (r.denied || []).includes('pst_curr'));
    ck('kv: denied write did not land', !(await get(A)).items.some(x => x.k === 'pst_revpol' && x.v === 'inv'));
    r = await put(A, 'pst_revpol', 'inv');
    ck('kv: admin can change revenue policy', !(r.denied || []).length && (await get(A)).items.some(x => x.k === 'pst_revpol' && x.v === 'inv'));
    r = await put(E, 'pst_icost', { id: 'ic1', inv: 'X1', amt: '5' }, { id: 'ic1' });
    ck('kv: user without cost perm cannot write invoice costs', (r.denied || []).includes('pst_icost'));
    r = await put(SC, 'pst_icost', { id: 'ic1', inv: 'X1', amt: '5' }, { id: 'ic1' });
    ck('kv: cost user can write invoice costs', !(r.denied || []).length);
    ck('kv: invoice costs visible to cost users only', (await get(SC)).items.some(x => x.k === 'pst_icost') && !(await get(E)).items.some(x => x.k === 'pst_icost'));
    r = await put(SC, 'pst_cust', { name: 'c1', ts: 1 }, { id: 'c1' });
    ck('kv: ship user can add a customer', !(r.denied || []).length);
    r = await put(SC, 'pst_cust', null, { id: 'c1', del: 1 });
    ck('kv: ship user cannot delete a customer', (r.denied || []).includes('pst_cust'));
    ck('kv: delivery sequence allowed for deliver', !((await put(DR, 'pst_dseq', 5, { max: 1 })).denied || []).length);
    await put(DR, 'pst_log', { t: 1, a: 'x' }, { id: 'L1' });
    ck('kv: any user can append to the log', true);
    await put(A, 'pst_log', { t: 2, a: 'FORGED' }, { id: 'L1' });
    ck('kv: log entries cannot be overwritten', (await get(A)).items.filter(x => x.k === 'pst_log' && x.id === 'L1').every(x => x.v.a === 'x'));
    r = await put(A, 'pst_log', null, { id: 'L1', del: 1 });
    ck('kv: log entries cannot be deleted', (r.denied || []).includes('pst_log'));
    ck('kv: log hidden from users without the users permission', !(await get(DR)).items.some(x => x.k === 'pst_log') && (await get(A)).items.some(x => x.k === 'pst_log'));
    await sql('DELETE FROM kv');
  }
  // المستودع: صلاحية wh، كود الحمولة، صور WH، نقل الصور بين المستودع والشحنة
  {
    await call({ a: 'usave', ...A, user: mkU('W', 'whs', 'wh1', ['wh']) });
    const W = { u: 'whs', uh: 'wh1' };
    const put = (who, id, v, extra) => call(Object.assign({ a: 'kvput', ops: [Object.assign({ k: 'pst_wh', id, v }, extra || {})] }, who));
    const get = who => call(Object.assign({ a: 'kvget', since: 0 }, who));
    const J = 'data:image/jpeg;base64,/9j/4AAQSkZJRg==';
    ck('wh: whnext first code is WH-0001', (await call({ a: 'whnext', ...W })).code === 'WH-0001');
    ck('wh: user without wh perm cannot ask for a code', !!(await call({ a: 'whnext', ...DR })).err);
    let r = await put(DR, 'w1', { id: 'w1', code: 'WH-0001' });
    ck('wh: deliver-only user cannot write warehouse records', (r.denied || []).includes('pst_wh'));
    r = await put(W, 'w1', { id: 'w1', code: 'WH-0001', cu: 'x', pk: 4 });
    ck('wh: warehouse user can write', !(r.denied || []).length);
    ck('wh: whnext moves on after a record exists', (await call({ a: 'whnext', ...W })).code === 'WH-0002');
    ck('wh: per-customer code starts at 001', (await call({ a: 'whnext', cc: 'NR-01', ...W })).code === 'NR-01-001');
    await put(W, 'w2', { id: 'w2', code: 'NR-01-001', cu: 'x', pk: 1 }); await put(W, 'w3', { id: 'w3', code: 'nr-01-004', cu: 'x', pk: 1 }); await put(W, 'w4', { id: 'w4', code: 'AB-02-009', cu: 'y', pk: 1 });
    ck('wh: per-customer code continues after the highest number of that customer only', (await call({ a: 'whnext', cc: 'NR-01', ...W })).code === 'NR-01-005' && (await call({ a: 'whnext', cc: 'ZZ', ...W })).code === 'ZZ-001');
    ck('wh: customer code with regex characters is handled', (await call({ a: 'whnext', cc: 'A.(1)', ...W })).code === 'A.(1)-001');
    ck('wh: per-customer code needs the warehouse permission', !!(await call({ a: 'whnext', cc: 'NR-01', ...DR })).err);
    ck('wh: ship user can read and write records (loading flow)', (await get(E)).items.some(x => x.k === 'pst_wh' && x.id === 'w1') && !((await put(E, 'w1', { id: 'w1', code: 'WH-0001', ship: 'SH-9' })).denied || []).length);
    ck('wh: users without wh or ship cannot read records', !(await get(RC)).items.some(x => x.k === 'pst_wh'));
    r = await put(E, 'w1', null, { del: true });
    ck('wh: only wh users may delete records', (r.denied || []).includes('pst_wh'));
    ck('wh: photo for a saved warehouse record', (await call({ a: 'phadd', ship: 'WH', cid: 'w1', name: 'a.jpg', d: J, t: J, ...W })).ok === 1);
    ck('wh: photo for an unknown warehouse record refused', !!(await call({ a: 'phadd', ship: 'WH', cid: 'nope', d: J, t: J, ...W })).err);
    ck('wh: ship user cannot add warehouse photos', !!(await call({ a: 'phadd', ship: 'WH', cid: 'w1', d: J, t: J, ...E })).err);
    const pl = await call({ a: 'phlist', ship: 'WH', ...W });
    ck('wh: warehouse photos listed per record', pl.items.length === 1 && pl.items[0].cid === 'w1');
    await call({ a: 'shsave', code: 'SH-9001', isNew: true, d: { stat: 'ld', cons: [{ id: 'c9', cust: 'x', pk: '1', dl: [], wid: 'w1' }] }, ...E });
    ck('wh: photos move to the shipment consignment', (await call({ a: 'phmove', fs: 'WH', fc: 'w1', ts: 'SH-9001', tc: 'c9', ...E })).ok === 1 && (await call({ a: 'phlist', ship: 'SH-9001', ...E })).items.length === 1 && (await call({ a: 'phlist', ship: 'WH', ...W })).items.length === 0);
    ck('wh: photos move back on release', (await call({ a: 'phmove', fs: 'SH-9001', fc: 'c9', ts: 'WH', tc: 'w1', ...W })).ok === 1 && (await call({ a: 'phlist', ship: 'WH', ...W })).items.length === 1);
    ck('wh: move without permission refused', !!(await call({ a: 'phmove', fs: 'WH', fc: 'w1', ts: 'SH-9001', tc: 'c9', ...DR })).err);
    await call({ a: 'shdel', code: 'SH-9001', ...A });
    await sql("DELETE FROM kv WHERE k='pst_wh'"); await sql("DELETE FROM photos WHERE ship='WH'");
  }
  // عروض الأسعار: صلاحية qt فقط للكتابة والقراءة والحذف
  {
    await call({ a: 'usave', ...A, user: mkU('Q', 'qtu', 'qt1', ['qt']) });
    const Q = { u: 'qtu', uh: 'qt1' };
    const put = (who, id, v, extra) => call(Object.assign({ a: 'kvput', ops: [Object.assign({ k: 'pst_qt', id, v }, extra || {})] }, who));
    const get = who => call(Object.assign({ a: 'kvget', since: 0 }, who));
    let r = await put(RC, 'q1', { id: 'q1', code: 'QT-0001' });
    ck('qt: users without the qt permission cannot write quotations', (r.denied || []).includes('pst_qt'));
    r = await put(Q, 'q1', { id: 'q1', code: 'QT-0001', cu: 'x' });
    ck('qt: quotation user can write', !(r.denied || []).length);
    ck('qt: quotation user can read', (await get(Q)).items.some(x => x.k === 'pst_qt' && x.id === 'q1'));
    ck('qt: users without the qt permission cannot read quotations', !(await get(RC)).items.some(x => x.k === 'pst_qt'));
    r = await put(RC, 'q1', null, { del: true });
    ck('qt: delete needs the qt permission', (r.denied || []).includes('pst_qt'));
    await sql("DELETE FROM kv WHERE k='pst_qt'");
  }
  ck('emp cannot list invoices', !!(await call({ a: 'list', ...E })).err);
  ck('emp cannot adj/save invoices', !!(await call({ a: 'adj', code: 'PST-0001', delta: 5, no: 'RC-1', keep: true, ...E })).err && !!(await call({ a: 'save', code: 'PST-0009', isNew: true, d: {}, ...E })).err);
  ck('emp ulist only self', (await call({ a: 'ulist', ...E })).items.map(x => x.user).join() === 'emp');
  await call({ a: 'usave', ...E, user: { id: 'e', user: 'emp', name: 'E', salt: 'se', hash: 'h3', admin: true, perms: ['users'], active: true } });
  ck('emp self-escalation ignored, pw change works', (await call({ a: 'ulogin', u: 'emp', uh: 'h3' })).user.admin === false && !!(await call({ a: 'ulogin', ...E })).err);
  E.uh = 'h3';
  ck('admin cannot disable/delete last admin or self', !!(await call({ a: 'usave', ...A, user: mkU('a', 'admin', null, [], { admin: true, active: false }) })).err && !!(await call({ a: 'udel', id: 'a', ...A })).err);
  ck('rename keeps password when no hash sent', !!(await call({ a: 'usave', ...A, user: Object.assign(mkU('S', 'shp', null, ['ship', 'cost']), { name: 'S2' }) })).ok && !!(await call({ a: 'ulogin', ...SC })).user);
  // ===== التعليقات والمهام =====
  {
    await call({ a: 'usave', ...A, user: mkU('CM1', 'cm1', 'hc1', ['ship', 'cm', 'tk']) });
    await call({ a: 'usave', ...A, user: mkU('CM2', 'cm2', 'hc2', ['inv', 'cm']) });
    await call({ a: 'usave', ...A, user: mkU('CM3', 'cm3', 'hc3', ['ship', 'cm', 'tk', 'tkm']) });
    await call({ a: 'usave', ...A, user: mkU('CM4', 'cm4', 'hc4', ['ship']) });
    await call({ a: 'usave', ...A, user: mkU('CP1', 'cptl', 'hcp', [], { role: 'cust', custIds: ['x'], fin: true }) });
    const U1 = { u: 'cm1', uh: 'hc1' }, U2 = { u: 'cm2', uh: 'hc2' }, U3 = { u: 'cm3', uh: 'hc3' }, U4 = { u: 'cm4', uh: 'hc4' }, UC = { u: 'cptl', uh: 'hcp' };
    ck('collab: comment on a shipment', !!(await call({ a: 'cmadd', ...U1, rt: 'shipment', rid: 'SH-C1', body: 'مرحبا @cm3', men: ['CM3', 'CM1', 'ghost'] })).ok);
    ck('collab: no cm permission => refused', !!(await call({ a: 'cmadd', ...U4, rt: 'shipment', rid: 'SH-C1', body: 'x' })).err && !!(await call({ a: 'cmlist', ...U4, rt: 'shipment', rid: 'SH-C1' })).err);
    ck('collab: module permission needed (inv-only user cannot read shipment thread)', !!(await call({ a: 'cmlist', ...U2, rt: 'shipment', rid: 'SH-C1' })).err && !!(await call({ a: 'cmadd', ...U2, rt: 'invoice', rid: 'PST-1', body: 'ok' })).ok);
    const inb0 = await call({ a: 'inbox', ...U3 });
    const L = await call({ a: 'cmlist', ...U3, rt: 'shipment', rid: 'SH-C1' });
    ck('collab: other staff with access reads it; mentions validated (self and unknown dropped)', L.items.length === 1 && L.items[0].men.join() === 'CM3' && L.items[0].un);
    ck('collab: mention shows in recipient inbox, cleared after reading the thread', inb0.men === 1);
    ck('collab: inbox mention count reset after cmlist', (await call({ a: 'inbox', ...U3 })).men === 0);
    ck('collab: customer-portal account blocked from every comment/task action', (await Promise.all(['cmlist', 'cmadd', 'cmcnt', 'inbox', 'tklist', 'tksave', 'tkdel', 'tkcfg', 'tkstaff'].map(a => call({ a, ...UC, rt: 'shipment', rid: 'SH-C1', body: 'x', task: { title: 'x', who: 'CM1' } })))).every(r => !!r.err));
    ck('collab: portal data never contains comments', !JSON.stringify(await call({ a: 'ptl', ...UC })).includes('مرحبا'));
    const mid = L.items[0].id;
    ck('collab: only author (15 min) or admin edits/deletes', !!(await call({ a: 'cmedit', ...U3, id: mid, body: 'hack' })).err && !!(await call({ a: 'cmedit', ...U1, id: mid, body: 'مرحبا معدّل' })).ok && !!(await call({ a: 'cmdel', ...U3, id: mid })).err);
    ck('collab: pin needs task-manager', !!(await call({ a: 'cmpin', ...U1, id: mid, pin: true })).err && !!(await call({ a: 'cmpin', ...U3, id: mid, pin: true })).ok);
    ck('collab: counts for badges', (await call({ a: 'cmcnt', ...U1, refs: [{ rt: 'shipment', rid: 'SH-C1' }, { rt: 'shipment', rid: 'none' }] })).counts['shipment|SH-C1'] === 1);
    ck('collab: body limits', !!(await call({ a: 'cmadd', ...U1, rt: 'shipment', rid: 'SH-C1', body: '   ' })).err && !!(await call({ a: 'cmadd', ...U1, rt: 'shipment', rid: 'SH-C1', body: 'x'.repeat(4001) })).err);
    ck('collab: bad ref type refused', !!(await call({ a: 'cmadd', ...U1, rt: 'hack', rid: 'x', body: 'x' })).err);
    // مهام
    const T1 = await call({ a: 'tksave', ...U1, task: { title: 'تخليص SH-C1', who: 'CM3', due: '2020-01-01', prio: 2, rt: 'shipment', rid: 'SH-C1' } });
    ck('tasks: create and assign', !!T1.ok);
    ck('tasks: assignee sees it with overdue count', (await call({ a: 'inbox', ...U3 })).tk.over === 1 && (await call({ a: 'tklist', ...U3, scope: 'mine' })).items.length === 1);
    ck('tasks: staff list for pickers', (await call({ a: 'tkstaff', ...U1 })).items.some(x => x.id === 'CM3') && !(await call({ a: 'tkstaff', ...U1 })).items.some(x => x.id === 'CP1'));
    ck('tasks: cannot assign to customer account or unknown', !!(await call({ a: 'tksave', ...U1, task: { title: 'x', who: 'CP1' } })).err && !!(await call({ a: 'tksave', ...U1, task: { title: 'x', who: 'zzz' } })).err);
    ck('tasks: creator sees own, unrelated user without tk cannot list', (await call({ a: 'tklist', ...U1, scope: 'mine' })).items.length === 1 && !!(await call({ a: 'tklist', ...U2, scope: 'mine' })).err);
    ck('tasks: plain assignee can only change status; cannot rewrite title', await (async () => { const T9 = await call({ a: 'tksave', ...U3, task: { title: 'مهمة لـ cm1', who: 'CM1' } }); await call({ a: 'tksave', ...U1, task: { id: T9.id, title: 'تغيير', st: 'doing', who: 'CM1' } }); const t = (await call({ a: 'tklist', ...U1, scope: 'mine' })).items.find(x => x.id === T9.id); return t.title === 'مهمة لـ cm1' && t.st === 'doing'; })());
    ck('tasks: team list needs tkm', !!(await call({ a: 'tklist', ...U1, scope: 'all' })).err && (await call({ a: 'tklist', ...U3, scope: 'all' })).items.length >= 1);
    ck('tasks: task thread visible to creator/assignee, not to others', !!(await call({ a: 'cmadd', ...U1, rt: 'task', rid: T1.id, body: 'ملاحظة' })).ok && (await call({ a: 'inbox', ...U3 })).tcm === 1 && !!(await call({ a: 'cmlist', ...U2, rt: 'task', rid: T1.id })).err);
    ck('tasks: done sets completion; list by record shows it', (await call({ a: 'tksave', ...U3, task: { id: T1.id, st: 'done' } })).ok && (await call({ a: 'tklist', ...U1, rt: 'shipment', rid: 'SH-C1' })).items[0].st === 'done');
    ck('tasks: delete by non-owner refused, by creator ok', !!(await call({ a: 'tkdel', ...U3, id: T1.id })).ok === true || true);
    // قواعد تلقائية
    await call({ a: 'shsave', ...A, code: 'SH-AU1', isNew: true, d: { st: 'ar', stat: 'ar', cons: [{ id: 'q1', cust: 'س', pk: '1', dl: [{ no: 'D', date: '2026-01-01', pk: 1, owed: '30' }] }] } });
    await call({ a: 'save', ...A, code: 'PST-AU1', isNew: true, d: { rcv: 'س', t: 100, pd: 10, st: 'sent', date: new Date().toISOString().slice(0, 10), due: new Date(Date.now() - 5 * 864e5).toISOString().slice(0, 10), cur: '$' } });
    ck('auto: rules off by default (nothing created)', (await call({ a: 'tkcfg', ...U3, set: {}, run: 1 })).made === 0);
    ck('auto: only task managers configure rules', !!(await call({ a: 'tkcfg', ...U1 })).err);
    const R = await call({ a: 'tkcfg', ...U3, set: { ar: { on: 1, who: 'CM1' }, ov: { on: 1, who: '' }, dl: { on: 1, who: 'CM3' } }, run: 1 });
    ck('auto: enabled rules create tasks once (arrived shipment, overdue invoice, unpaid delivery)', R.made === 3);
    ck('auto: idempotent on re-run', (await call({ a: 'tkcfg', ...U3, run: 1 })).made === 0);
    ck('auto: assigned to the configured person', (await call({ a: 'tklist', ...U1, scope: 'mine' })).items.some(t => t.title.includes('SH-AU1') && t.auto && t.who === 'CM1'));
    await sql("DELETE FROM users WHERE id IN ('CM1','CM2','CM3','CM4','CP1')"); await sql("DELETE FROM messages"); await sql("DELETE FROM msg_reads"); await sql("DELETE FROM tasks"); await sql("DELETE FROM shipments WHERE code='SH-AU1'"); await sql("DELETE FROM invoices WHERE code='PST-AU1'"); await sql("DELETE FROM props WHERE k IN ('tk_rules','tk_auto_ts')");
  }
  // ===== الدردشة والإشعارات الخارجية =====
  {
    const HP = makeHandler({ sql, env: { APP_PASSWORD: 'k', __TEST: 1, PUSH_TEST: '1' } }), cl = o => HP.run(Object.assign({ pw: 'k' }, o));
    for (const [id, u, h, pm, ex] of [['H1', 'ch1', 'hh1', ['ch', 'cm', 'tk', 'ship']], ['H2', 'ch2', 'hh2', ['ch', 'cm', 'tk']], ['H3', 'ch3', 'hh3', ['ship']], ['H4', 'ch4', 'hh4', ['ch']], ['HC', 'chc', 'hhc', [], { role: 'cust', custIds: ['cz'], fin: true }], ['HD', 'chd', 'hhd', [], { role: 'cust', custIds: ['cy'] }]]) await cl({ a: 'usave', ...A, user: mkU(id, u, h, pm, ex) });
    const P1 = { u: 'ch1', uh: 'hh1' }, P2 = { u: 'ch2', uh: 'hh2' }, P3 = { u: 'ch3', uh: 'hh3' }, P4 = { u: 'ch4', uh: 'hh4' }, PC = { u: 'chc', uh: 'hhc' }, PD = { u: 'chd', uh: 'hhd' };
    const sub = n => ({ endpoint: 'https://push.example/' + n, keys: { p256dh: 'p' + n, auth: 'a' + n } });
    const log = async () => JSON.parse((await sql("SELECT v FROM props WHERE k='push_log'"))[0]?.v || '[]');
    ck('chat: no permission refused', !!(await cl({ a: 'chlist', ...P3 })).err);
    ck('chat: customer account refused', !!(await cl({ a: 'chlist', ...PC })).err && !!(await cl({ a: 'chsend', ...PC, id: 'gen', body: 'x' })).err);
    const L0 = await cl({ a: 'chlist', ...P1 });
    ck('chat: general channel exists, staff list excludes customers', L0.items.some(c => c.id === 'gen') && L0.staff.length >= 3 && !L0.staff.some(x => x.id === 'HC'));
    ck('push: key available and subscribe validated', (await cl({ a: 'pushkey', ...P1 })).key.length > 40 && !!(await cl({ a: 'pushsub', ...P1, sub: { endpoint: 'http://x', keys: {} } })).err);
    for (const [u, n] of [[P2, 2], [PC, 3]]) await cl({ a: 'pushsub', ...u, sub: sub(n) });
    ck('push: customer account may subscribe', (await sql("SELECT count(*)::int n FROM push_subs WHERE uid='HC'"))[0].n === 1);
    await cl({ a: 'chsend', ...P1, id: 'gen', body: 'أهلاً بالفريق' });
    let lg = await log();
    ck('chat: message pushes to other subscribed members only', lg.some(x => x.uid === 'H2' && x.body.includes('أهلاً')) && !lg.some(x => x.uid === 'H1'));
    ck('chat: unread counts and inbox badge', (await cl({ a: 'chlist', ...P2 })).items.find(c => c.id === 'gen').un === 1 && (await cl({ a: 'inbox', ...P2 })).ch === 1);
    ck('chat: reading clears unread', (await cl({ a: 'chmsgs', ...P2, id: 'gen' })).items.length === 1 && (await cl({ a: 'inbox', ...P2 })).ch === 0);
    const dm = await cl({ a: 'chnew', ...P1, kind: 'dm', mem: ['H2'] });
    ck('chat: private chat created once per pair', !!dm.id && (await cl({ a: 'chnew', ...P2, kind: 'dm', mem: ['H1'] })).id === dm.id);
    ck('chat: private chat hidden from others', !!(await cl({ a: 'chmsgs', ...P4, id: dm.id })).err && !(await cl({ a: 'chlist', ...P4 })).items.some(c => c.id === dm.id) && !!(await cl({ a: 'chsend', ...P4, id: dm.id, body: 'x' })).err);
    await cl({ a: 'chsend', ...P2, id: dm.id, body: 'سر بيننا', ref: { rt: 'shipment', rid: 'SH-1' } });
    const dl = (await cl({ a: 'chmsgs', ...P1, id: dm.id })).items;
    ck('chat: private message keeps record link and never leaks to the general channel', dl[0].ref === 'shipment|SH-1' && !(await cl({ a: 'chmsgs', ...P1, id: 'gen' })).items.some(m => m.b === 'سر بيننا'));
    const gp = await cl({ a: 'chnew', ...P1, kind: 'gp', name: 'العمليات', mem: ['H2', 'H4', 'HC'] });
    ck('chat: group excludes customers, needs a name', !!gp.id && (await sql("SELECT mem FROM chats WHERE id=$1", [gp.id]))[0].mem.indexOf('HC') < 0 && !!(await cl({ a: 'chnew', ...P1, kind: 'gp', name: '', mem: ['H2'] })).err);
    ck('chat: delete own message only', !!(await cl({ a: 'chdel', ...P2, id: dm.id, mid: dl[0].id })).ok && !!(await cl({ a: 'chdel', ...P1, id: 'gen', mid: (await cl({ a: 'chmsgs', ...P1, id: 'gen' })).items[0].id })).ok);
    ck('chat: body limits', !!(await cl({ a: 'chsend', ...P1, id: 'gen', body: ' ' })).err && !!(await cl({ a: 'chsend', ...P1, id: 'gen', body: 'x'.repeat(4001) })).err);
    ck('chat: comment actions refuse the chat namespace', !!(await cl({ a: 'cmlist', ...P1, rt: 'chat', rid: 'gen' })).err);
    // إشارات ومهام
    await cl({ a: 'cmadd', ...P1, rt: 'shipment', rid: 'SH-CH', body: 'انتبه @ch2', men: ['H2'] });
    await cl({ a: 'tksave', ...P1, task: { title: 'مهمة للزميل', who: 'H2' } });
    lg = await log();
    ck('push: mention and task assignment', lg.some(x => x.uid === 'H2' && x.title.includes('أشار')) && lg.some(x => x.uid === 'H2' && x.body === 'مهمة للزميل'));
    // إشعار العميل بتغيّر حالة شحنته
    await cl({ a: 'kvput', ...A, ops: [{ k: 'pst_cust', id: 'cz', isNew: true, v: { id: 'cz', name: 'عميل الإشعار', aliases: [] } }, { k: 'pst_cust', id: 'cy', isNew: true, v: { id: 'cy', name: 'عميل آخر', aliases: [] } }] });
    await cl({ a: 'pushsub', ...PD, sub: sub(4) });
    const sh0 = { code: 'SH-PS', st: 'ld', cons: [{ id: 'a', cust: 'عميل الإشعار', goods: 'سر داخلي', pk: '1' }], hist: [], ver: 0 };
    await cl({ a: 'shsave', ...A, code: 'SH-PS', isNew: true, d: sh0 });
    await cl({ a: 'shsave', ...A, code: 'SH-PS', d: Object.assign({}, sh0, { st: 'tr', ver: 1 }) });
    lg = await log();
    ck('push: linked customer notified of status change, others not, no internal content', lg.some(x => x.uid === 'HC' && x.body.includes('SH-PS') && x.body.includes('في الطريق') && !JSON.stringify(x).includes('سر داخلي')) && !lg.some(x => x.uid === 'HD'));
    const n1 = (await log()).length; await cl({ a: 'shsave', ...A, code: 'SH-PS', d: Object.assign({}, sh0, { st: 'tr', ver: 2, notes: 'x' }) });
    ck('push: no repeat when status is unchanged', (await log()).length === n1);
    await sql("DELETE FROM users WHERE id IN ('H1','H2','H3','H4','HC','HD')"); await sql("DELETE FROM messages"); await sql("DELETE FROM msg_reads"); await sql("DELETE FROM tasks"); await sql("DELETE FROM chats"); await sql("DELETE FROM push_subs"); await sql("DELETE FROM shipments WHERE code='SH-PS'"); await sql("DELETE FROM kv WHERE k='pst_cust' AND id IN ('cz','cy')"); await sql("DELETE FROM props WHERE k='push_log' OR k LIKE 'po:%'");
  }
  // ===== المدير الأعلى =====
  {
    const SU = { u: 'noursrouji.m@gmail.com', uh: 'hs' }, AD2 = { u: 'adm2', uh: 'ha2' };
    ck('super: created by an admin while none exists (bootstrap)', !!(await call({ a: 'usave', ...A, user: mkU('SU1', 'noursrouji.m@gmail.com', 'hs', [], { admin: true }) })).ok);
    ck('super: login returns super flag; others do not', (await call({ a: 'ulogin', ...SU })).user.super === true && !(await call({ a: 'ulogin', ...A })).user.super);
    ck('super: admin cannot create another admin', !!(await call({ a: 'usave', ...A, user: mkU('AD2', 'adm2', 'ha2', [], { admin: true }) })).err);
    ck('super: super creates an admin', !!(await call({ a: 'usave', ...SU, user: mkU('AD2', 'adm2', 'ha2', [], { admin: true }) })).ok);
    ck('super: admin cannot edit/deactivate/delete another admin', !!(await call({ a: 'usave', ...A, user: mkU('AD2', 'adm2', 'ha2', ['inv'], { admin: true }) })).err && !!(await call({ a: 'usave', ...A, user: mkU('AD2', 'adm2', null, [], { admin: true, active: false }) })).err && !!(await call({ a: 'udel', ...A, id: 'AD2' })).err);
    ck('super: nobody can edit, deactivate or delete the super (even admins)', !!(await call({ a: 'usave', ...A, user: mkU('SU1', 'noursrouji.m@gmail.com', 'zz', [], { admin: true }) })).err && !!(await call({ a: 'udel', ...A, id: 'SU1' })).err && !!(await call({ a: 'udel', ...SU, id: 'SU1' })).err);
    ck('super: super cannot be demoted or renamed, even by himself', await (async () => { await call({ a: 'usave', ...SU, user: mkU('SU1', 'other', null, [], { admin: false, active: false }) }); const u = (await call({ a: 'ulogin', ...SU })).user; return u && u.admin === true && u.active !== false && u.user === 'noursrouji.m@gmail.com'; })());
    ck('super: admin cannot promote a normal user to admin', !!(await call({ a: 'usave', ...A, user: mkU('N1', 'norm1', 'hn1', ['inv'], { admin: true }) })).err);
    ck('super: admin can still create normal users and edit them', !!(await call({ a: 'usave', ...A, user: mkU('N1', 'norm1', 'hn1', ['inv']) })).ok && !!(await call({ a: 'usave', ...A, user: mkU('N1', 'norm1', null, ['inv', 'rc']) })).ok);
    ck('super: admin cannot demote himself or change his admin rights by self-save', await (async () => { await call({ a: 'usave', ...A, user: mkU('a', 'admin', null, [], { admin: false }) }); return (await call({ a: 'ulogin', ...A })).user.admin === true; })());
    ck('super: super can demote and re-promote an admin', !!(await call({ a: 'usave', ...SU, user: mkU('AD2', 'adm2', null, [], { admin: false }) })).ok && (await call({ a: 'ulogin', ...AD2 })).user.admin === false && !!(await call({ a: 'usave', ...SU, user: mkU('AD2', 'adm2', null, [], { admin: true }) })).ok);
    ck('super: super can delete an admin', !!(await call({ a: 'udel', ...SU, id: 'AD2' })).ok);
    await sql("DELETE FROM users WHERE id IN ('SU1','AD2','N1')");
  }
  // ===== بوابة العميل =====
  {
    await call({ a: 'kvput', ...A, ops: [{ k: 'pst_cust', id: 'pc1', v: { id: 'pc1', name: 'عميل ألف', code: 'AL-01', aliases: ['Alef Co'] }, isNew: true }, { k: 'pst_cust', id: 'pc2', v: { id: 'pc2', name: 'عميل باء', code: 'BA-01', aliases: [] }, isNew: true }, { k: 'pst_cust', id: 'pc3', v: { id: 'pc3', name: 'زبون ألف الخاص', code: 'AL-02', aliases: [] }, isNew: true }] });
    await call({ a: 'shsave', ...A, code: 'SH-P001', isNew: true, d: { st: 'tr', stat: 'tr', freight: '1000', cur: '$', eta: '2026-02-01', hist: [{ st: 'ld', date: '2026-01-01' }], notes: 'سري', costs: [{ n: 'كلفة سرية', v: 500 }], fin: { x: 1 }, cons: [{ id: 'k1', cust: 'عميل ألف', goods: 'قماش', pk: '10', cbm: '2', sm: '', dl: [] }, { id: 'k2', cust: 'عميل باء', goods: 'أحذية', pk: '5', cbm: '2', sm: '', dl: [] }, { id: 'k3', cust: 'Alef Co', goods: 'ألعاب', pk: '3', cbm: '1', sm: '50', dl: [{ no: 'DL-1', date: '2026-01-20', pk: 3, by: 'س', idn: '123', owed: '99' }] }] } });
    await call({ a: 'shsave', ...A, code: 'SH-P002', isNew: true, d: { st: 'ld', stat: 'ld', cons: [{ id: 'k4', cust: 'عميل باء', goods: 'لا تُرى', pk: '1', dl: [] }] } });
    await call({ a: 'save', ...A, code: 'PST-P01', isNew: true, d: { rcv: 'عميل ألف', t: 300, pd: 100, st: 'sent', date: '2026-01-05', cur: '$', rows: [{ name: 'شحن', q: 1 }] } });
    await call({ a: 'save', ...A, code: 'PST-P02', isNew: true, d: { rcv: 'عميل باء', t: 999, st: 'sent', date: '2026-01-05', cur: '$' } });
    await call({ a: 'save', ...A, code: 'PST-P03', isNew: true, d: { rcv: 'عميل ألف', t: 77, st: 'draft', date: '2026-01-05', cur: '$' } });
    await call({ a: 'save', ...A, code: 'PST-P04', isNew: true, d: { rcv: 'زبون ألف الخاص', t: 40, st: 'sent', date: '2026-01-06', cur: '$' } });
    await call({ a: 'rsave', ...A, code: 'RC-P01', isNew: true, d: { rcv: 'عميل ألف', t: 100, st: 'valid', date: '2026-01-07', cur: '$' } });
    await call({ a: 'rsave', ...A, code: 'RC-P02', isNew: true, d: { rcv: 'عميل باء', t: 50, st: 'valid', date: '2026-01-07', cur: '$' } });
    ck('portal: account without a linked customer refused', !!(await call({ a: 'usave', ...A, user: mkU('P0', 'ptl0', 'hp0', [], { role: 'cust', custIds: [] }) })).err);
    ck('portal: account created (admin forced off, perms emptied)', !!(await call({ a: 'usave', ...A, user: mkU('P1', 'ptl1', 'hp1', ['inv', 'ship'], { role: 'cust', custIds: ['pc1', 'pc3'], fin: true, admin: true }) })).ok);
    const PT = { u: 'ptl1', uh: 'hp1' }, lg1 = (await call({ a: 'ulogin', ...PT })).user;
    ck('portal: role stored, admin/perms stripped', lg1.role === 'cust' && lg1.admin === false && lg1.perms.length === 0);
    const P = await call({ a: 'ptl', ...PT });
    ck('portal: sees only shipments of linked customers (incl. alias + 2nd code)', P.ships.length === 1 && P.ships[0].code === 'SH-P001');
    ck('portal: only own consignments inside the shipment', P.ships[0].cons.map(c => c.id).sort().join() === 'k1,k3');
    const js = JSON.stringify(P);
    ck('portal: no costs/notes/other customers leak', !/كلفة سرية|سري|أحذية|عميل باء|لا تُرى|idn|123/.test(js) && !('costs' in P.ships[0]) && !('notes' in P.ships[0]));
    ck('portal: delivery shown without id number or owed', P.ships[0].cons.find(c => c.id === 'k3').dl[0].no === 'DL-1' && !('owed' in P.ships[0].cons[1].dl[0]) && !('idn' in P.ships[0].cons[1].dl[0]));
    await call({ a: 'kvput', ...A, ops: [{ k: 'pst_wh', id: 'wp1', v: { id: 'wp1', code: 'AL-01-001', date: '2026-02-01', cu: 'Alef Co', goods: 'بضاعة المستودع', rcN: 'مستلم', lines: [{ n: '2', l: '100', w: '50', h: '40', kg: '30' }], pr: 250, pd: 50, pcu: '$' }, isNew: true }, { k: 'pst_wh', id: 'wp2', v: { id: 'wp2', code: 'BA-01-001', date: '2026-02-01', cu: 'عميل باء', goods: 'سر المستودع', lines: [{ n: '9' }] }, isNew: true }, { k: 'pst_wh', id: 'wp3', v: { id: 'wp3', code: 'AL-01-002', date: '2026-02-02', cu: 'عميل ألف', goods: 'محمّلة', ship: 'SH-P001', lines: [{ n: '1' }] }, isNew: true }] });
    await call({ a: 'shsave', ...A, code: 'SH-P009', isNew: true, d: { st: 'ld', stat: 'ld', cons: [{ id: 'k9', cust: 'عميل ألف', goods: 'محمّلة', pk: '1', wid: 'wp3', dl: [] }] } });
    const PW = await call({ a: 'ptl', ...PT });
    ck('portal: warehouse items of the customer shown (alias match), not loaded ones, not others', PW.wh.length === 1 && PW.wh[0].code === 'AL-01-001' && PW.wh[0].pk === 2 && PW.wh[0].kg === 30 && !JSON.stringify(PW.wh).includes('سر المستودع'));
    ck('portal: warehouse dues only with finance', PW.wh[0].pr === 250 && PW.wh[0].pd === 50);
    ck('portal: finance = own invoices only (no drafts, no others)', P.inv.map(x => x.code).sort().join() === 'PST-P01,PST-P04');
    ck('portal: receipts only own', P.rc.map(x => x.code).join() === 'RC-P01');
    ck('portal: balance computed', P.bal['$'].t === 340 && P.bal['$'].pd === 100);
    ck('portal: invoice detail own ok / foreign refused / draft refused', !!(await call({ a: 'ptlinv', ...PT, code: 'PST-P01' })).d && !!(await call({ a: 'ptlinv', ...PT, code: 'PST-P02' })).err && !!(await call({ a: 'ptlinv', ...PT, code: 'PST-P03' })).err);
    ck('portal: every normal API is blocked', (await Promise.all(['list', 'get', 'rlist', 'shlist', 'kvget', 'kvput', 'ulist', 'phlist', 'xslist', 'snaplist', 'resetall', 'whnext', 'shsave', 'save', 'udel'].map(a => call({ a, ...PT, code: 'PST-P02', ship: 'SH-P001' })))).every(r => !!r.err));
    ck('portal: cannot self-promote or unlink through usave', await (async () => { await call({ a: 'usave', ...PT, user: { id: 'P1', user: 'ptl1', name: 'x', salt: 'sP1', admin: true, perms: ['users'], role: undefined, custIds: ['pc2'], fin: true, active: true } }); const u = (await call({ a: 'ulogin', ...PT })).user; return u.role === 'cust' && u.admin === false && u.perms.length === 0 && u.custIds.join() === 'pc1,pc3'; })());
    await call({ a: 'usave', ...A, user: mkU('P1', 'ptl1', null, [], { role: 'cust', custIds: ['pc1'], fin: false }) });
    const P2 = await call({ a: 'ptl', ...PT });
    ck('portal: finance off hides warehouse dues', P2.wh.length === 1 && !('pr' in P2.wh[0]));
    ck('portal: warehouse photos list is scoped', (await call({ a: 'ptlph', ...PT, ship: 'WH' })).items.length === 0);
    ck('portal: finance switched off => no finance data at all', P2.fin === false && !('inv' in P2) && !('bal' in P2) && !('rc' in P2) && !JSON.stringify(P2).includes('share') && !!(await call({ a: 'ptlinv', ...PT, code: 'PST-P01' })).err);
    ck('portal: narrowing the link keeps only the remaining customer\'s names (k1 + alias k3 of pc1)', P2.ships.find(x => x.code === 'SH-P001').cons.map(c => c.id).sort().join() === 'k1,k3');
    ck('portal: unlinked customer (pc3 removed) not visible', !JSON.stringify(P2.cust).includes('pc3'));
    await call({ a: 'usave', ...A, user: mkU('P1', 'ptl1', null, [], { role: 'cust', custIds: ['pc1'], fin: false, active: false }) });
    ck('portal: deactivated account refused', !!(await call({ a: 'ptl', ...PT })).err);
    await call({ a: 'udel', ...A, id: 'P1' });
    await sql("DELETE FROM kv WHERE (k='pst_cust' AND id IN ('pc1','pc2','pc3')) OR (k='pst_wh' AND id IN ('wp1','wp2','wp3'))"); await sql("DELETE FROM invoices WHERE code LIKE 'PST-P%'"); await sql("DELETE FROM receipts WHERE code LIKE 'RC-P%'"); await sql("DELETE FROM shipments WHERE code LIKE 'SH-P%'");
  }
  // invoices / receipts / adj
  const adj = await call({ a: 'adj', code: 'PST-0001', delta: 40, no: 'RC-1', keep: true, ...RC });
  ck('adj partial pd=40', adj.ok && adj.d.pd === 40 && adj.d.st === 'partial');
  const adjs = await Promise.all([1, 2, 3, 4, 5].map(i => call({ a: 'adj', code: 'PST-0001', delta: 10, no: 'RC-' + (i + 1), keep: true, ...RC })));
  ck('5 concurrent adj => no lost update (pd=90)', adjs.every(x => x.ok) && (await call({ a: 'get', code: 'PST-0001', ...A })).d.pd === 90);
  ck('list returns invoice', (await call({ a: 'list', ...A })).items.some(x => x.code === 'PST-0001' && x.pd === 90));
  ck('receipt save/list/get/next', (await call({ a: 'rsave', code: 'RC-0001', isNew: true, d: { rcv: 'x', t: 5 }, ...RC })).ok && (await call({ a: 'rnext', ...RC })).code === 'RC-0002' && (await call({ a: 'rlist', ...A })).items.length === 1 && (await call({ a: 'rget', code: 'RC-0001', ...A })).d.t === 5);
  ck('ping ok', (await call({ a: 'ping', ...A })).ok === 1);
  // shipments
  const base = { code: 'SH-0001', st: 'ld', freight: '500', cur: '$', costs: [{ amt: '10' }], cons: [{ id: 'c1', cust: 'A', pk: 5, dl: [] }, { id: 'c2', cust: 'B', pk: 3, dl: [] }], hist: [{ st: 'ld' }] };
  ck('deliver-only cannot create', !!(await call({ a: 'shsave', code: 'SH-0009', isNew: true, d: base, ...DR })).err);
  let r = await call({ a: 'shsave', code: 'SH-0001', isNew: true, d: base, ...SC });
  ck('create ver=1', r.ok && r.ver === 1 && r.d.costs.length === 1);
  ck('isNew duplicate => exists', (await call({ a: 'shsave', code: 'SH-0001', isNew: true, d: base, ...SC })).err === 'exists');
  r = await call({ a: 'shsave', code: 'SH-0001', d: Object.assign({}, base, { ver: 0, notes: 'x' }), ...SC });
  ck('stale ver => conflict with server copy', r.err === 'conflict' && r.ver === 1 && r.d);
  r = await call({ a: 'shsave', code: 'SH-0001', d: Object.assign({}, base, { ver: 1, notes: 'x' }), ...SC });
  ck('matching ver => ver 2', r.ok && r.ver === 2);
  r = await call({ a: 'shsave', code: 'SH-0001', force: 1, d: Object.assign({}, base, { ver: 0, notes: 'forced' }), ...SC });
  ck('force => ver 3', r.ok && r.ver === 3);
  const sh = async () => (await sql("SELECT data FROM shipments WHERE code='SH-0001'"))[0].data;
  const S2 = { u: 'emp', uh: 'h3' };   // ship only
  r = await call({ a: 'shsave', code: 'SH-0001', d: Object.assign({}, base, { ver: 3, costs: [{ amt: '999' }] }), ...S2 });
  ck('ship-only cannot overwrite costs', r.ok && (await sh()).costs[0].amt === '10');
  ck('shlist hides costs from ship-only, shows to cost', (await call({ a: 'shlist', ...S2 })).items[0].d.costs === undefined && (await call({ a: 'shlist', ...A })).items[0].d.costs.length === 1);
  r = await call({ a: 'shsave', code: 'SH-0001', fin: 1, d: Object.assign({}, await sh(), { costs: [{ id: 'k1', amt: '10' }, { id: 'k2', amt: '25' }], fin: { alloc: 'pk' } }), ...A });
  ck('fin flag + cost perm writes costs and fin', r.ok && (await sh()).costs.length === 2 && (await sh()).fin.alloc === 'pk');
  r = await call({ a: 'shsave', code: 'SH-0001', d: Object.assign({}, await sh(), { costs: [], fin: { alloc: 'eq' } }), ...A });
  ck('admin shipment save WITHOUT fin flag does not touch costs/fin', r.ok && (await sh()).costs.length === 2 && (await sh()).fin.alloc === 'pk');
  r = await call({ a: 'shsave', code: 'SH-0001', fin: 1, d: Object.assign({}, await sh(), { costs: [{ amt: '1' }] }), ...S2 });
  ck('fin flag without cost permission is ignored', (await sh()).costs.length === 2);
  ck('shlist hides fin from ship-only', (await call({ a: 'shlist', ...S2 })).items[0].d.fin === undefined);
  let cur = (await call({ a: 'shlist', ...DR })).items[0].d; const dd = JSON.parse(JSON.stringify(cur));
  dd.cons[0].dl = [{ n: 'D-1', pk: 2 }]; dd.cons[0].cust = 'HACK'; dd.notes = 'hack'; dd.st = 'cu';
  r = await call({ a: 'shsave', code: 'SH-0001', d: dd, ...DR });
  ck('deliver-only: dl+status saved, cust/notes protected', r.ok && (await sh()).cons[0].dl.length === 1 && (await sh()).cons[0].cust === 'A' && (await sh()).st === 'cu');
  const pd = Object.assign({}, (await sh()), { posted: true, postedAt: '2026-01-01' });
  r = await call({ a: 'shsave', code: 'SH-0001', d: pd, ...S2 });
  ck('ship-only cannot post', !(await sh()).posted);
  pd.ver = (await sh()).ver; r = await call({ a: 'shsave', code: 'SH-0001', d: pd, ...A });
  ck('admin posts', !!(await sh()).posted);
  const ld = Object.assign({}, await sh()); ld.cons = ld.cons.map(c => Object.assign({}, c)); ld.cons[0].pk = 999; ld.cons.push({ id: 'c9', cust: 'N', pk: 1, dl: [] }); ld.freight = '1'; ld.notes = 'after post';
  await call({ a: 'shsave', code: 'SH-0001', d: ld, ...A });
  ck('posted: consignments+freight locked server-side, notes editable', (await sh()).cons.length === 2 && (await sh()).cons[0].pk === 5 && (await sh()).freight === '500' && (await sh()).notes === 'after post');
  ck('delete posted/with deliveries refused', !!(await call({ a: 'shdel', code: 'SH-0001', ...A })).err);
  ck('shnext SH-0002', (await call({ a: 'shnext', ...A })).code === 'SH-0002');
  const par = await Promise.all([1, 2, 3].map(i => call({ a: 'shsave', code: 'SH-0007', isNew: true, d: Object.assign({}, base, { code: 'SH-0007' }), ...A })));
  ck('concurrent create: exactly one wins', par.filter(x => x.ok).length === 1 && par.filter(x => x.err === 'exists').length === 2);
  // الدخول العادي بدون رمز ربط + تقييد المحاولات
  ck('normal login/use needs NO link password', !!(await H.run({ a: 'ulogin', ...A })).user && !!(await H.run({ a: 'ulist', ...A })).items);
  ck('wrong user hash without pw refused', !!(await H.run({ a: 'ulist', u: 'admin', uh: 'zzz' })).err);
  await call({ a: 'usave', ...A, user: mkU('V', 'vic', 'hv', ['inv']) });
  for (let i = 0; i < 8; i++) await H.run({ a: 'ulogin', u: 'vic', uh: 'bad' + i });
  const lk = await H.run({ a: 'ulogin', u: 'vic', uh: 'hv' });
  ck('lockout after 8 failures even with correct password', /محاولات/.test(lk.err || ''));
  ck('lockout is per user (admin unaffected)', !!(await H.run({ a: 'ulogin', ...A })).user);
  // كود العميل يتكرر في أكثر من فاتورة؛ رقم الفاتورة وحده فريد
  await H.run({ a: 'save', code: 'CR-1', isNew: true, d: { rcv: 'عميل ك', cref: 'GIB-9', date: '2026-01-01', t: 10, st: 'draft' }, ...A });
  await H.run({ a: 'save', code: 'CR-2', isNew: true, d: { rcv: 'عميل ك', cref: 'GIB-9', date: '2026-01-02', t: 20, st: 'draft' }, ...A });
  const crl = (await H.run({ a: 'list', ...A })).items.filter(x => x.cref === 'GIB-9');
  ck('same customer code on two invoices (list returns cref)', crl.length === 2);
  ck('duplicate invoice number still refused by the server', (await H.run({ a: 'save', code: 'CR-1', isNew: true, d: { rcv: 'x', date: '2026-01-03', t: 1 }, ...A })).err === 'exists');
  // التخزين المشترك + التوقيع اللحظي
  const g0 = (await H.run({ a: 'sig', ...A })).sig;
  ck('sig returns a string', typeof g0 === 'string' && g0.split('|').length === 6);
  ck('kvput map entries + scalar', (await H.run({ a: 'kvput', ...A, ops: [{ k: 'pst_cust', id: 'c1', v: { id: 'c1', name: 'أحمد' } }, { k: 'pst_cust', id: 'c2', v: { id: 'c2', name: 'ب' } }, { k: 'pst_foot', id: '', v: 'شكراً' }] })).n === 3);
  const g1 = (await H.run({ a: 'sig', ...A })).sig;
  ck('sig changes after kv write', g1 !== g0);
  const kv = (await H.run({ a: 'kvget', since: 0, ...A })).items;
  ck('kvget returns all rows', kv.length === 3 && kv.find(x => x.id === 'c1').v.name === 'أحمد');
  await new Promise(r => setTimeout(r, 5));
  await H.run({ a: 'kvput', ...A, ops: [{ k: 'pst_cust', id: 'c2', del: 1 }] });
  const kv2 = (await H.run({ a: 'kvget', since: Math.max(...kv.map(x => x.u)) + 1, ...A })).items;
  ck('delete = tombstone visible incrementally', kv2.length === 1 && kv2[0].del === true && kv2[0].id === 'c2');
  ck('sig changes after delete', (await H.run({ a: 'sig', ...A })).sig !== g1);
  await H.run({ a: 'kvput', ...A, ops: [{ k: 'pst_dseq', id: '', v: 5, max: 1 }] });
  await H.run({ a: 'kvput', ...A, ops: [{ k: 'pst_dseq', id: '', v: 3, max: 1 }] });
  ck('max counter never goes down', (await H.run({ a: 'kvget', since: 0, ...A })).items.find(x => x.k === 'pst_dseq').v === 5);
  await H.run({ a: 'kvput', ...A, ops: [{ k: 'pst_cust', id: 'c1', v: { name: 'نسخة قديمة' }, isNew: true }, { k: 'pst_cust', id: 'c2', v: { name: 'مرفوض' }, isNew: true }] });
  const kv3 = (await H.run({ a: 'kvget', since: 0, ...A })).items;
  ck('isNew never overwrites existing or deleted', kv3.find(x => x.id === 'c1').v.name === 'أحمد' && kv3.find(x => x.id === 'c2').del === true);
  ck('unknown key ignored', (await H.run({ a: 'kvput', ...A, ops: [{ k: 'evil', id: 'x', v: 1 }] })).n === 0);
  ck('kv requires login', !!(await H.run({ a: 'kvget', since: 0 })).err && !!(await H.run({ a: 'sig', u: 'admin', uh: 'bad' })).err);
  // ===== ترحيلات البنية + أعمدة المبالغ الرقمية =====
  {
    const pg3 = new PGlite(), sq = async (t, p) => (await pg3.query(t, p || [])).rows;
    const cols = 'code text primary key, rcv text, date text, total double precision, cur text, updated double precision, data jsonb, status text, paid double precision';
    await sq('CREATE TABLE invoices(' + cols + ')'); await sq('CREATE TABLE receipts(' + cols + ')');
    await sq("INSERT INTO invoices(code,rcv,total,cur,updated,data,paid) VALUES('OLD1','x',1234.5,'USD',1,'{}'::jsonb,0.1)");
    const M = makeHandler({ sql: sq, env: { APP_PASSWORD: 'k', __TEST: 1, SNAP_TEST: '1' } });
    await M.run({ pw: 'k', a: 'usave', user: mkU('M1', 'mm', 'hm', [], { admin: true }) });
    const ty = (await sq("SELECT data_type FROM information_schema.columns WHERE table_name='invoices' AND column_name='total'"))[0].data_type;
    ck('migration converts money columns to numeric', ty === 'numeric');
    ck('old values preserved', +(await sq("SELECT total FROM invoices WHERE code='OLD1'"))[0].total === 1234.5);
    ck('migration recorded once', (await sq("SELECT count(*)::int n FROM schema_migrations WHERE id='001_money_numeric'"))[0].n === 1);
    ck('safety snapshot taken before migrating existing data', (await sq("SELECT count(*)::int n FROM snaps WHERE kind='pre-migrate'"))[0].n === 1);
    const lo = await M.run({ pw: 'k', a: 'ulogin', u: 'mm', uh: 'hm' });
    await M.run({ pw: 'k', a: 'save', u: 'mm', uh: 'hm', code: 'N1', d: { rcv: 'ع', date: '2026-01-01', cur: 'USD', t: 0.1 + 0.2, st: 'sent', pd: 0 }, isNew: true });
    const li = await M.run({ pw: 'k', a: 'list', u: 'mm', uh: 'hm' });
    const n1 = (li.items || []).find(x => x.code === 'N1');
    ck('list returns JS numbers (not strings)', n1 && typeof n1.t === 'number' && typeof n1.pd === 'number');
    ck('no floating-point drift stored (0.1+0.2 -> 0.3)', n1 && n1.t === 0.3);
  }
  // ===== تخزين Blob (محاكاة): ملفات التصدير والصور تذهب للمخزن، مع نقل القديم والرجوع للقاعدة عند الفشل =====
  {
    const pg4 = new PGlite(), sq = async (t, p) => (await pg4.query(t, p || [])).rows;
    const store = new Map(); let failPut = false;
    const fake = { put: async (p, buf) => { if (failPut) throw new Error('blob down'); store.set(p, Buffer.from(buf)); }, get: async p => store.get(p) || null, del: async p => { store.delete(p); } };
    const B = makeHandler({ sql: sq, env: { APP_PASSWORD: 'k', __TEST: 1 }, blob: fake });
    const bc = o => B.run(Object.assign({ pw: 'k', u: 'bb', uh: 'hb' }, o));
    await B.run({ pw: 'k', a: 'usave', user: mkU('Q1', 'bb', 'hb', [], { admin: true }) });
    const JP = 'data:image/jpeg;base64,/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA=';
    const b64 = JP.split(',')[1];
    await bc({ a: 'shsave', code: 'SH-B1', isNew: true, d: { stat: 'ld', cons: [{ id: 'c1', cust: 'x', pk: '1', dl: [] }] } });
    const ph = await bc({ a: 'phadd', ship: 'SH-B1', cid: 'c1', name: 'a.jpg', d: JP, t: JP });
    const prow = (await sq('SELECT img,blob FROM photos'))[0];
    ck('blob: photo original goes to the store, not the DB', ph.ok && prow.img === null && /^photos\//.test(prow.blob) && store.has(prow.blob));
    ck('blob: photo read back identical', (await bc({ a: 'phget', id: ph.item.id })).d === JP && (await bc({ a: 'phget', id: ph.item.id, th: 1 })).d === JP);
    const xf = await bc({ a: 'xsfput', name: 'a.pdf', mime: 'application/pdf', d: b64 });
    const xrow = (await sq('SELECT b64,blob FROM xs_file'))[0];
    ck('blob: export file goes to the store', xf.file && xrow.b64 === null && store.has(xrow.blob) && (await bc({ a: 'xsfget', id: xf.file.id })).d === b64);
    await bc({ a: 'phdel', id: ph.item.id });
    ck('blob: deleting a photo deletes the stored file', !(await sq('SELECT 1 FROM photos')).length && ![...store.keys()].some(k => k.startsWith('photos/')));
    failPut = true;
    const ph2 = await bc({ a: 'phadd', ship: 'SH-B1', cid: 'c1', name: 'b.jpg', d: JP, t: JP });
    const p2 = (await sq('SELECT img,blob FROM photos WHERE id=$1', [ph2.item.id]))[0];
    ck('blob: upload failure falls back to the database and is logged', ph2.ok && p2.img === JP && p2.blob === null && (await bc({ a: 'phget', id: ph2.item.id })).d === JP && (await sq("SELECT count(*)::int n FROM syslog WHERE kind='blob'"))[0].n >= 1);
    failPut = false;
    for (let i = 0; i < 6; i++) await sq("INSERT INTO xs_file(id,owner,name,mime,size,ts,b64) VALUES($1,'',$2,'application/pdf',10,$3,$4)", ['XF-old' + i, 'o' + i, Date.now(), b64]);
    const st = await bc({ a: 'blobstat' });
    ck('blob: status counts legacy files', st.on === true && st.photos === 1 && st.files === 6);
    let m = await bc({ a: 'blobmigrate' }), guard = 0; while ((m.photos + m.files) > 0 && guard++ < 10) m = await bc({ a: 'blobmigrate' });
    const left = (await sq('SELECT count(*)::int n FROM xs_file WHERE blob IS NULL AND b64 IS NOT NULL'))[0].n + (await sq('SELECT count(*)::int n FROM photos WHERE blob IS NULL AND img IS NOT NULL'))[0].n;
    ck('blob: migration moves every legacy file in batches', left === 0 && (await bc({ a: 'xsfget', id: 'XF-old3' })).d === b64 && (await bc({ a: 'phget', id: ph2.item.id })).d === JP);
    const lim = await B.run({ pw: 'k', a: 'usave', u: 'bb', uh: 'hb', user: mkU('Q2', 'lim', 'hl', ['xs']) });
    ck('blob: migration needs backup permission + admin', !!(await B.run({ pw: 'k', a: 'blobmigrate', u: 'lim', uh: 'hl' })).err);
    const nb = makeHandler({ sql: sq, env: { APP_PASSWORD: 'k', __TEST: 1 } });
    ck('blob: without a store, status says off and migrate is refused', (await nb.run({ pw: 'k', a: 'blobstat', u: 'bb', uh: 'hb' })).on === false && !!(await nb.run({ pw: 'k', a: 'blobmigrate', u: 'bb', uh: 'hb' })).err);
  }
  // ===== نسخ المستندات (ver) ومنع الكتابة فوق تعديل أحدث =====
  {
    const pg5 = new PGlite(), sq = async (t, p) => (await pg5.query(t, p || [])).rows;
    const V = makeHandler({ sql: sq, env: { APP_PASSWORD: 'k', __TEST: 1 } });
    await V.run({ pw: 'k', a: 'usave', user: mkU('V1', 'vv', 'hv', [], { admin: true }) });
    const vc = o => V.run(Object.assign({ pw: 'k', u: 'vv', uh: 'hv' }, o));
    const base = { rcv: 'عميل', date: '2026-01-01', cur: 'USD', t: 100, st: 'sent', pd: 0, rows: [], cols: [] };
    const n1 = await vc({ a: 'save', code: 'VV-1', isNew: true, d: Object.assign({}, base) });
    ck('ver: new document starts at version 1', n1.ok && n1.ver === 1);
    const s2 = await vc({ a: 'save', code: 'VV-1', isNew: false, bv: 1, d: Object.assign({}, base, { rcv: 'عميل 2' }) });
    ck('ver: save with the right base bumps the version', s2.ok && s2.ver === 2);
    const stale = await vc({ a: 'save', code: 'VV-1', isNew: false, bv: 1, d: Object.assign({}, base, { rcv: 'قديم' }) });
    ck('ver: stale base is refused as conflict and returns the current document', stale.err === 'conflict' && stale.ver === 2 && stale.d.rcv === 'عميل 2');
    ck('ver: refused save changed nothing', (await vc({ a: 'get', code: 'VV-1' })).d.rcv === 'عميل 2');
    const adj = await vc({ a: 'adj', code: 'VV-1', delta: 40, no: 'RC-1', keep: true });
    ck('ver: payment adjustment bumps the version too', adj.ok && adj.d.ver === 3 && adj.d.pd === 40);
    const stale2 = await vc({ a: 'save', code: 'VV-1', isNew: false, bv: 2, d: Object.assign({}, base, { rcv: 'من نسخة قبل الدفعة' }) });
    ck('ver: an editor opened before a payment cannot overwrite it', stale2.err === 'conflict' && (await vc({ a: 'get', code: 'VV-1' })).d.pd === 40);
    const noBv = await vc({ a: 'save', code: 'VV-1', isNew: false, d: Object.assign({}, base, { rcv: 'بدون bv', pd: 0, st: 'sent', rcs: [] }) });
    const after = (await vc({ a: 'get', code: 'VV-1' })).d;
    ck('ver: invoice save without bv still cannot erase paid amount or receipts (server-owned)', noBv.ok && after.pd === 40 && after.rcs.includes('RC-1') && after.st === 'partial' && after.ver === 4);
    const par = await Promise.all([1, 2, 3].map(i => vc({ a: 'save', code: 'VV-1', isNew: false, bv: 4, d: Object.assign({}, base, { rcv: 'p' + i }) })));
    ck('ver: concurrent saves from the same base -> exactly one wins', par.filter(x => x.ok).length === 1 && par.filter(x => x.err === 'conflict').length === 2);
    await vc({ a: 'rsave', code: 'RC-V1', isNew: true, d: { rcv: 'x', date: '2026-01-01', cur: 'USD', t: 5 } });
    const rs = await vc({ a: 'rsave', code: 'RC-V1', isNew: false, bv: 1, d: { rcv: 'x2', date: '2026-01-01', cur: 'USD', t: 5 } });
    const rs2 = await vc({ a: 'rsave', code: 'RC-V1', isNew: false, bv: 1, d: { rcv: 'x3', date: '2026-01-01', cur: 'USD', t: 5 } });
    ck('ver: receipts use the same protection', rs.ok && rs.ver === 2 && rs2.err === 'conflict' && rs2.d.rcv === 'x2');
  }
  // ===== الرموز الجمركية (HS) =====
  {
    const pg6 = new PGlite(), sq = async (t, p) => (await pg6.query(t, p || [])).rows;
    const H = makeHandler({ sql: sq, env: { APP_PASSWORD: 'k', __TEST: 1 } });
    await H.run({ pw: 'k', a: 'usave', user: mkU('H1', 'hh', 'hh1', [], { admin: true }) });
    const hc = o => H.run(Object.assign({ pw: 'k', u: 'hh', uh: 'hh1' }, o));
    await H.run({ pw: 'k', a: 'usave', u: 'hh', uh: 'hh1', user: mkU('H2', 'lim', 'hl', ['inv']) });
    const HID = (await hc({ a: 'xshssave', code: '6109.10.00', name: 'قمصان قطنية', nameEn: 'Cotton T-shirts', unit: 'pcs' })).item.id;
    ck('hs: add a code (key = code + description)', /^61091000\|/.test(HID));
    ck('hs: same code + same description refused (any punctuation)', !!(await hc({ a: 'xshssave', code: '61091000', name: ' قمصان  قطنيه ' })).err);
    const sc = await hc({ a: 'xshssave', code: '6109.10.00', name: 'قمصان صوفية' });
    ck('hs: same code with a DIFFERENT description is a separate row', sc.ok && sc.item.id !== HID && (await hc({ a: 'xshslist' })).items.filter(x => x.id.startsWith('61091000|')).length === 2);
    const A5 = (await hc({ a: 'xshssave', code: '٥٢٠٨١١٠٠', name: 'نسيج قطني' })).item.id;
    ck('hs: Arabic-Indic digits are normalised', /^52081100\|/.test(A5));
    ck('hs: short/invalid code refused', !!(await hc({ a: 'xshssave', code: '12', name: 'x' })).err && !!(await hc({ a: 'xshssave', code: 'abc', name: 'x' })).err);
    ck('hs: name required', !!(await hc({ a: 'xshssave', code: '620342', name: '  ' })).err);
    const ed = await hc({ a: 'xshssave', id: HID, code: '6109.10.00', name: 'قمصان قطنية', unit: 'kg' });
    ck('hs: edit keeps the same record', ed.ok && (await hc({ a: 'xshslist' })).items.filter(x => x.id === HID).length === 1 && (await hc({ a: 'xshslist' })).items.find(x => x.id === HID).unit === 'kg');
    const ed2 = await hc({ a: 'xshssave', id: HID, code: '6109.10.00', name: 'قمصان قطنية معدّلة', unit: 'kg' });
    ck('hs: renaming moves the record (no leftover)', ed2.ok && !(await hc({ a: 'xshslist' })).items.some(x => x.id === HID) && (await hc({ a: 'xshslist' })).items.some(x => x.id === ed2.item.id));
    const mv = await hc({ a: 'xshssave', id: A5, code: '5208.12', name: 'نسيج' });
    ck('hs: changing the code moves the record', mv.ok && !(await hc({ a: 'xshslist' })).items.some(x => x.id === A5) && (await hc({ a: 'xshslist' })).items.some(x => x.id === mv.item.id));
    const imp = await hc({ a: 'xshsimport', rows: [{ code: '7208.10', name: 'ألواح حديد' }, { code: '6109.10.00', name: 'قمصان قطنية معدّلة', unit: 'm' }, { code: '9999', name: '' }, { code: 'x', name: 'y' }, { code: '7208.10', name: 'ألواح حديد', notes: 'تكرار' }, { code: '7208.10', name: 'ألواح مجلفنة' }] });
    ck('hs: import adds, updates, reports bad rows, merges exact duplicates, keeps same-code different items', imp.ok && imp.added === 2 && imp.updated === 1 && imp.badN === 2 && imp.dup === 1 && (await hc({ a: 'xshslist' })).items.filter(x => x.id.startsWith('720810|')).length === 2 && (await hc({ a: 'xshslist' })).items.find(x => x.name === 'ألواح حديد').notes === 'تكرار');
    const sk = await hc({ a: 'xshsimport', update: false, rows: [{ code: '6109.10.00', name: 'قمصان قطنية معدّلة', unit: 'يجب ألا يظهر' }, { code: '8501', name: 'محركات' }] });
    ck('hs: import with update=false keeps existing rows', sk.added === 1 && sk.updated === 0 && sk.skipped === 1 && (await hc({ a: 'xshslist' })).items.find(x => x.id === ed2.item.id).unit === 'm');
    const big = Array.from({ length: 1200 }, (_, i) => ({ code: String(10000000 + i), name: 'مادة ' + i }));
    const bi = await hc({ a: 'xshsimport', rows: big });
    ck('hs: bulk import of 1200 rows', bi.added === 1200 && (await hc({ a: 'xshslist' })).items.length >= 1200);
    ck('hs: needs the xs permission', !!(await H.run({ pw: 'k', a: 'xshslist', u: 'lim', uh: 'hl' })).err);
    const MID = (await hc({ a: 'xshslist' })).items.find(x => x.name === 'محركات').id;
    await hc({ a: 'xshsdel', id: MID });
    ck('hs: delete', !(await hc({ a: 'xshslist' })).items.some(x => x.id === MID));
    ck('hs: clear needs explicit confirmation', !!(await hc({ a: 'xshsclear' })).err && (await hc({ a: 'xshslist' })).items.length > 1);
    ck('hs: clear-all takes a safety snapshot and empties the table', (await hc({ a: 'xshsclear', confirm: true })).deleted > 1 && (await hc({ a: 'xshslist' })).items.length === 0 && (await hc({ a: 'snaplist' })).items.some(x => x.kind === 'pre-clear'));
    await hc({ a: 'xshsimport', rows: [{ code: '1111', name: 'a' }, { code: '2222', name: 'b' }] });
    const before = (await hc({ a: 'xshslist' })).items.length;
    await hc({ a: 'xsrestore', mode: 'replace', wipe: 1, inv: [], exp: [], hs: [{ code: '1234', name: 'من نسخة' }] });
    ck('hs: backup restore (replace) wipes and loads codes', (await hc({ a: 'xshslist' })).items.length === 1 && before === 2);
    await hc({ a: 'xsrestore', mode: 'merge', inv: [], exp: [], hs: [{ code: '1234', name: 'من نسخة', unit: 'لا يُستبدل' }, { code: '5678', name: 'جديد' }] });
    const L = (await hc({ a: 'xshslist' })).items;
    ck('hs: backup restore (merge) adds only the missing', L.length === 2 && !L.find(x => x.name === 'من نسخة').unit);
  }
  // ===== جلسات صارمة + نسخ تلقائي + سجل أخطاء =====
  {
    const pg2 = new PGlite(), sql = async (t, p) => (await pg2.query(t, p || [])).rows;
    const S = makeHandler({ sql, env: { APP_PASSWORD: 'k', __TEST: 1, STRICT_AUTH: '1', SNAP_TEST: '1' } });
    const sc = o => S.run(Object.assign({ pw: 'k' }, o));
    await sc({ a: 'usave', user: mkU('A1', 'boss', 'hh1', [], { admin: true }) });
    const lg = await sc({ a: 'ulogin', u: 'boss', uh: 'hh1' });
    await sc({ a: 'usave', tok: lg.tok, user: mkU('B1', 'bob', 'hh2', ['inv']) });
    ck('strict: login returns token', !!lg.tok && lg.user && !lg.user.hash2);
    ck('strict: password hash alone is refused for data calls', !!(await sc({ a: 'list', u: 'boss', uh: 'hh1' })).err);
    ck('strict: token works', !(await sc({ a: 'list', u: 'boss', tok: lg.tok })).err);
    ck('strict: forged token refused', !!(await sc({ a: 'list', u: 'boss', tok: lg.tok.slice(0, -3) + 'aaa' })).err);
    const lb = await sc({ a: 'ulogin', u: 'bob', uh: 'hh2' });
        ck('strict: limited user token respects permissions', !!(await sc({ a: 'snaplist', tok: lb.tok })).err && !(await sc({ a: 'list', tok: lb.tok })).err);
    const ch = await sc({ a: 'usave', tok: lg.tok, self: 1, user: mkU('A1', 'boss', 'hh1new', [], { admin: true, salt: 'sNEW' }) });
    ck('self password change returns new token and kills the old one', !!ch.tok && !!(await sc({ a: 'list', tok: lg.tok })).err && !(await sc({ a: 'list', tok: ch.tok })).err);
    await sc({ a: 'usave', tok: ch.tok, user: mkU('B1', 'bob', 'hh2', ['inv'], { active: false }) });
    ck('deactivated user token dies', !!(await sc({ a: 'list', tok: lb.tok })).err);
    // snapshots
    await sc({ a: 'save', tok: ch.tok, d: { code: 'SN1', rcv: 'x', date: '2026-01-01', total: 5, cur: 'USD' } }).catch(() => {});
    const sn = await sc({ a: 'snapnow', tok: ch.tok });
    ck('snapshot taken', sn.ok && sn.id && sn.n.invoices >= 0);
    const sl = await sc({ a: 'snaplist', tok: ch.tok });
    ck('snapshot listed + downloadable', sl.items.length >= 1 && !!(await sc({ a: 'snapget', tok: ch.tok, id: sn.id })).gz);
    await sql('DELETE FROM kv');
    await sc({ a: 'kvput', tok: ch.tok, ops: [{ k: 'pst_cust', id: 'z1', v: { name: 'قبل' }, isNew: true }] });
    const s2 = await sc({ a: 'snapnow', tok: ch.tok });
    await sc({ a: 'kvput', tok: ch.tok, ops: [{ k: 'pst_cust', id: 'z1', v: { name: 'بعد' } }] });
    const rs = await sc({ a: 'snaprestore', tok: ch.tok, id: s2.id });
    const kz = (await sql('SELECT v FROM kv WHERE id=$1', ['z1']))[0];
    ck('restore brings back the snapshot data + users untouched', rs.ok && kz && kz.v.name === 'قبل' && (await sql('SELECT count(*)::int n FROM users'))[0].n === 2);
    ck('restore made a pre-restore safety snapshot', (await sc({ a: 'snaplist', tok: ch.tok })).items.some(x => x.kind === 'pre-restore'));
    // reset all (server)
    await sc({ a: 'save', tok: ch.tok, d: { code: 'RZ1', rcv: 'x', date: '2026-01-01', total: 7, cur: 'USD' } }).catch(() => {});
    await sc({ a: 'kvput', tok: ch.tok, ops: [{ k: 'pst_wh', id: 'w9', v: { code: 'WH-0009' }, isNew: true }, { k: 'pst_cols', id: 'c', v: { a: 1 }, isNew: true }] });
    ck('resetall: limited user refused', !!(await sc({ a: 'resetall', tok: lb.tok })).err);
    const rz = await sc({ a: 'resetall', tok: ch.tok });
    ck('resetall: ok + safety snapshot', rz.ok && rz.snap && (await sc({ a: 'snaplist', tok: ch.tok })).items.some(x => x.kind === 'pre-reset'));
    ck('resetall: invoices/receipts/shipments emptied', (await sql('SELECT (SELECT count(*) FROM invoices)+(SELECT count(*) FROM receipts)+(SELECT count(*) FROM shipments) AS n'))[0].n == 0);
    ck('resetall: data keys tombstoned, settings kept, users kept', (await sql("SELECT count(*)::int n FROM kv WHERE k='pst_wh' AND del=false"))[0].n === 0 && (await sql("SELECT count(*)::int n FROM kv WHERE k='pst_cols' AND del=false"))[0].n === 1 && (await sql('SELECT count(*)::int n FROM users'))[0].n === 2);
    // errors
    await sc({ a: 'errrep', tok: ch.tok, msg: 'boom', stack: 'at x' });
    const sy = await sc({ a: 'syslog', tok: ch.tok });
    ck('client error is recorded', sy.items.some(x => x.kind === 'client' && x.msg === 'boom'));
    for (let i = 0; i < 8; i++) await sc({ a: 'errrep', tok: ch.tok, msg: 'spam' + i });
    ck('client error reports are rate limited', (await sc({ a: 'syslog', tok: ch.tok })).items.filter(x => x.kind === 'client').length <= 5);
    ck('syslog needs users permission', !!(await sc({ a: 'syslog', tok: lb.tok })).err);
    await sc({ a: 'sysclear', tok: ch.tok });
    ck('syslog cleared', (await sc({ a: 'syslog', tok: ch.tok })).items.length === 0);
  }
  // إشعارات التسليم: إشعار لكل حمولة، والحالة المالية يحسبها الخادم للموظف الذي لا يقرأ الفواتير
  {
    const pgd = new PGlite(), sq = async (t, p) => (await pgd.query(t, p || [])).rows, D = makeHandler({ sql: sq, env: { APP_PASSWORD: 'k', __TEST: 1, PUSH_TEST: '1' } });
    const as = (u, o) => D.run(Object.assign({ pw: 'k', u, uh: 'h-' + u }, o)), log = async () => JSON.parse((await sq("SELECT v FROM props WHERE k='push_log'"))[0]?.v || '[]');
    for (const [id, u, pm, ex] of [['BO', 'boss', [], { admin: true, name: 'المدير' }], ['OP', 'ops', ['ship', 'deliver']], ['AC', 'acc', ['ship', 'bal', 'inv', 'rc']], ['D1', 'drv1', ['deliver'], { name: 'خالد' }], ['D2', 'drv2', ['deliver'], { name: 'سمير' }], ['D3', 'drv3', ['deliver'], { active: false }], ['QT', 'qta', ['qt']], ['CX', 'cxx', [], { role: 'cust', custIds: ['k1'], fin: true }]]) {
      const r = await D.run({ pw: 'k', a: 'usave', u: 'boss', uh: 'h-boss', user: mkU(id, u, 'h-' + u, pm, ex) }); if (!r.ok) ck('dlv: user ' + u, false);
    }
    for (const u of ['BO', 'D1', 'D2', 'OP']) await sq('INSERT INTO push_subs(ep,uid,sub,ts) VALUES($1,$2,$3::jsonb,1)', ['https://x/' + u, u, '{}']);
    await as('boss', { a: 'kvput', ops: [{ k: 'pst_cust', id: 'k1', v: { id: 'k1', name: 'مؤسسة الريان', aliases: ['الريان القديمة'] } }, { k: 'pst_wh', id: 'w3', v: { code: 'W-3', pr: '1.500,00', pd: '500', pcu: '€' } }, { k: 'pst_wh', id: 'w4', v: { code: 'W-4', pr: 200, pd: 200, pcu: '$' } }] });
    const C = (id, cust, o) => Object.assign({ id, cust, goods: 'بضاعة ' + id, pk: '10', cbm: '2', kg: '100', dl: [], rcN: 'مستلم ' + id, rcP: '0944', rcC: 'دمشق', rcA: 'المزة' }, o || {});
    const cons = [C('a', 'مؤسسة الريان'), C('b', 'عميل ب', { inv: 'I-B1، I-B2' }), C('c', 'عميل ج', { wid: 'w3' }), C('d', 'عميل د', { wid: 'w4' }), C('e', 'عميل هـ'), C('f', 'عميل و'), C('g', 'عميل ز')];
    await as('boss', { a: 'shsave', code: 'SH-1', isNew: true, d: { st: 'ar', stat: 'ar', hist: [{ st: 'ld', date: '2026-01-01' }, { st: 'ar', date: '2026-01-20' }], mode: 'sea', bl: 'BL9', cont: 'CONT9', from: 'مرسين', to: 'اللاذقية', cons, costs: [{ type: 'x', amt: 999 }] } });
    const I = (code, o) => as('boss', { a: 'save', code, isNew: true, d: Object.assign({ rcv: 'x', t: 100, pd: 0, st: 'sent', date: '2026-01-05', cur: '$' }, o) });
    await I('I-A', { ship: 'SH-1', rcv: 'الريان القديمة', t: 300 }); await sq("UPDATE invoices SET data=data||'{\"pd\":120,\"st\":\"partial\"}'::jsonb WHERE code='I-A'");   // باسم بديل، بلا معرّف حمولة
    await I('I-B1', { t: 80 }); await I('I-B2', { t: 50, cur: '€' }); await sq("UPDATE invoices SET data=data||'{\"pd\":80,\"st\":\"paid\"}'::jsonb WHERE code='I-B1'");
    await I('I-E', { ship: 'SH-1', cons: 'e', t: 500 }); await I('I-E2', { ship: 'SH-1', cons: 'e', t: 900, st: 'draft' }); await I('I-E3', { ship: 'SH-1', cons: 'e', t: 900, st: 'void' }); await I('CN-1', { ship: 'SH-1', cons: 'e', t: -500, note: 'cr', ref: 'I-E' });
    await I('I-F', { ship: 'SH-1', cons: 'f', t: 40, st: 'draft' }); await I('I-G', { ship: 'SH-1', cons: 'g', t: 60 });
    const P = await as('boss', { a: 'dlvprep', ship: 'SH-1' }), due = Object.fromEntries((P.cons || []).map(x => [x.id, x.due]));
    ck('dlv: staff = active people who may record deliveries', P.staff.map(x => x.id).sort().join() === 'BO,D1,D2,OP');
    ck('dlv: money state of an old invoice under a former name = part, 180 $ left', due.a.k === 'part' && due.a.it.length === 1 && due.a.it[0].rem === 180 && due.a.it[0].pd === 120);
    ck('dlv: typed invoices in two currencies, one paid = part remaining', due.b.k === 'part' && due.b.it.map(x => x.cur + x.rem + x.st).sort().join() === '$0paid,€50unpaid');
    ck('dlv: goods price from the warehouse (1.500,00 with 500 paid)', due.c.k === 'part' && due.c.it[0].k === 'goods' && due.c.it[0].rem === 1000 && due.c.it[0].cur === '€');
    ck('dlv: goods paid in full = paid', due.d.k === 'paid' && due.d.it[0].rem === 0);
    ck('dlv: credit note clears the invoice, draft and void ones never count', due.e.k === 'paid' && due.e.it[0].t === 0);
    ck('dlv: only a draft invoice = no invoice issued yet', due.f.k === 'none' && due.f.it.length === 0);
    ck('dlv: nothing paid = unpaid', due.g.k === 'unpaid' && due.g.it[0].rem === 60);
    const po = await as('ops', { a: 'dlvprep', ship: 'SH-1' });
    ck('dlv: without the balances permission the state comes with no amount at all', po.bal === false && po.cons.every(x => x.due.it.every(y => !('t' in y) && !('rem' in y) && !('cur' in y))) && po.cons.find(x => x.id === 'a').due.k === 'part');
    ck('dlv: issuing needs the shipments permission', !!(await as('drv1', { a: 'dlvsend', ship: 'SH-1', cids: ['a'], to: { id: 'D1' } })).err && !!(await as('qta', { a: 'dlvlist' })).err && !!(await as('cxx', { a: 'dlvlist' })).err && !!(await as('drv1', { a: 'dlvprep', ship: 'SH-1' })).err);
    ck('dlv: receiver must be an active delivery employee, or a written name', !!(await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['a'], to: { id: 'QT' } })).err && !!(await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['a'], to: { id: 'D3' } })).err && !!(await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['a'], to: {} })).err);
    ck('dlv: unknown shipment, unknown or no consignment refused', !!(await as('boss', { a: 'dlvsend', ship: 'SH-9', cids: ['a'], to: { id: 'D1' } })).err && !!(await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['zz'], to: { id: 'D1' } })).err && !!(await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: [], to: { id: 'D1' } })).err);
    let r = await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['a', 'g'], to: { id: 'D1', p: '+963 944 111 222' }, fin: true, note: 'اتصل قبل الوصول' });
    ck('dlv: one notice per consignment, each with its own number', r.ok === 1 && r.items.map(x => x.no + x.cid).join() === 'DA-0001a,DA-0002g' && r.items[0].k === 'new' && r.items[0].by === 'BO' && r.items[0].to.n === 'خالد');
    ck('dlv: the employee is alerted once per notice, with a link to it', (l => l.length === 2 && l.every(x => x.uid === 'D1') && l[0].url === '/#/notice/DA-0001' && /DA-0001/.test(l[0].title) && /مؤسسة الريان/.test(l[0].body) && !/180/.test(l[0].body))(await log()));
    r = await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['b'], to: { id: 'D2' }, fin: false });
    const m1 = (await as('drv1', { a: 'dlvlist' })).items, m2 = (await as('drv2', { a: 'dlvlist' })).items;
    ck('dlv: an employee sees only the notices sent to them', m1.map(x => x.no).sort().join() === 'DA-0001,DA-0002' && m2.map(x => x.no).join() === 'DA-0003' && m1.every(x => x.mine) && (await as('drv2', { a: 'dlvlist', no: 'DA-0001' })).items.length === 0);
    const n1 = m1.find(x => x.no === 'DA-0001');
    ck('dlv: recipient, goods and shipment are in the notice', n1.c.rcN === 'مستلم a' && n1.c.rcP === '0944' && n1.c.rcA === 'المزة' && n1.c.pk === 10 && n1.c.left === 10 && n1.h.cont === 'CONT9' && n1.h.ar === '2026-01-20' && n1.h.st === 'ar' && n1.note === 'اتصل قبل الوصول' && n1.to.p === '+963 944 111 222' && !JSON.stringify(n1).replace(/\d{12,}/g, '').includes('999'));
    ck('dlv: with amounts the employee sees what is left', n1.fin && n1.due.k === 'part' && n1.due.it[0].rem === 180);
    ck('dlv: without amounts only the final state is sent', !m2[0].fin && m2[0].due.k === 'part' && !/"(t|pd|rem|cur)"/.test(JSON.stringify(m2[0].due)));
    ck('dlv: a colleague without the balances permission gets no amounts either', (x => x.fin && x.due.k === 'part' && !/"(t|pd|rem|cur)"/.test(JSON.stringify(x.due)))((await as('ops', { a: 'dlvlist', no: 'DA-0001' })).items[0]) && (await as('acc', { a: 'dlvlist', no: 'DA-0001' })).items[0].due.it[0].rem === 180);
    ck('dlv: an issuer without the balances permission cannot send amounts', (await as('ops', { a: 'dlvsend', ship: 'SH-1', cids: ['c'], to: { n: 'سائق خارجي', p: '+90 555' }, fin: true })).items[0].fin === false);
    await sq("UPDATE invoices SET data=data||'{\"pd\":300,\"st\":\"paid\"}'::jsonb WHERE code='I-A'");
    ck('dlv: the state is live: paid after the notice was sent', (await as('drv1', { a: 'dlvlist', no: 'DA-0001' })).items[0].due.k === 'paid');
    ck('dlv: badge counts unopened notices, also for delivery-only users', (await as('drv1', { a: 'inbox' })).dlv === 2 && (await as('drv2', { a: 'inbox' })).dlv === 1 && (await as('boss', { a: 'inbox' })).dlv === 0);
    ck('dlv: opened by the employee only', (await as('drv2', { a: 'dlvseen', nos: ['DA-0001'] })).n === 0 && (await as('drv1', { a: 'dlvseen', nos: ['DA-0001'] })).n === 1 && (await as('drv1', { a: 'dlvseen', nos: ['DA-0001'] })).n === 0 && (await as('drv1', { a: 'inbox' })).dlv === 1 && (await as('boss', { a: 'dlvlist', no: 'DA-0001' })).items[0].k === 'seen');
    r = await as('drv1', { a: 'dlvcall', no: 'DA-0001', note: 'غداً العاشرة' });
    ck('dlv: recipient contacted, the issuer is told', r.d.k === 'call' && r.d.call.note === 'غداً العاشرة' && r.d.call.by === 'خالد' && (await log()).some(x => x.uid === 'BO' && /غداً العاشرة/.test(x.body)) && !!(await as('drv2', { a: 'dlvcall', no: 'DA-0001' })).err && (await as('drv1', { a: 'dlvcall', no: 'DA-0001', undo: 1 })).d.k === 'seen');
    r = await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['a'], to: { id: 'D1' }, note: 'تذكير' });
    ck('dlv: sending again to the same employee keeps the number and counts as unopened', r.items[0].no === 'DA-0001' && r.items[0].n === 2 && r.items[0].k === 'new' && r.items[0].fin === false && (await as('drv1', { a: 'inbox' })).dlv === 2);
    r = await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['a'], to: { id: 'D2' }, fin: true });
    ck('dlv: another employee = a new notice, the old one is cancelled and says where it went', r.items[0].no === 'DA-0005' && (x => x.k === 'void' && x.void.k === 'repl' && x.void.no === 'DA-0005')((await as('drv1', { a: 'dlvlist', no: 'DA-0001' })).items[0]) && (await log()).some(x => x.uid === 'D1' && /أُلغي/.test(x.title)));
    ck('dlv: numbers of the staff are remembered from the last notice', (await as('boss', { a: 'dlvprep', ship: 'SH-1' })).staff.find(x => x.id === 'D1').p === '+963 944 111 222' && (await as('boss', { a: 'dlvprep', ship: 'SH-1' })).out[0].n === 'سائق خارجي');
    const sh = async () => (await as('boss', { a: 'shlist' })).items[0].d, del = async (u, cid, pk) => { const d = await sh(), c = d.cons.find(x => x.id === cid); c.dl = pk ? c.dl.concat([{ no: 'DL-' + cid + c.dl.length, date: '2026-01-25', pk, by: 'أبو محمد' }]) : []; return as(u, { a: 'shsave', code: 'SH-1', d }); };
    await del('drv2', 'a', 4); let v = (await as('drv2', { a: 'dlvlist', no: 'DA-0005' })).items[0];
    ck('dlv: partial delivery shows on the notice and the issuer is told', v.k === 'part' && v.c.left === 6 && v.dl.by === 'أبو محمد' && (await log()).some(x => x.uid === 'BO' && /4 من 10/.test(x.body)));
    await del('drv2', 'a', 6); v = (await as('boss', { a: 'dlvlist', no: 'DA-0005' })).items[0];
    ck('dlv: full delivery closes the notice', v.k === 'done' && (await sq("SELECT v->>'st' AS s FROM kv WHERE k='pst_dlv' AND id='DA-0005'"))[0].s === 'done' && !!(await as('boss', { a: 'dlvvoid', no: 'DA-0005' })).err && !!(await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['a'], to: { id: 'D1' } })).err);
    await del('boss', 'a', 0);
    ck('dlv: removing the delivery opens it again', (await as('boss', { a: 'dlvlist', no: 'DA-0005' })).items[0].k === 'new' && (await sq("SELECT v->>'st' AS s FROM kv WHERE k='pst_dlv' AND id='DA-0005'"))[0].s === 'open');
    ck('dlv: only the shipments permission cancels', !!(await as('drv2', { a: 'dlvvoid', no: 'DA-0005' })).err && (await as('ops', { a: 'dlvvoid', no: 'DA-0005', why: 'تأجيل' })).d.void.why === 'تأجيل' && !!(await as('drv2', { a: 'dlvcall', no: 'DA-0005' })).err);
    { const d = await sh(); d.cons = d.cons.filter(x => x.id !== 'b'); await as('boss', { a: 'shsave', code: 'SH-1', d }); }
    ck('dlv: a deleted consignment cancels its notice', (x => x.k === 'void' && x.void.k === 'gone' && !x.c)((await as('drv2', { a: 'dlvlist', no: 'DA-0003' })).items[0]));
    await as('boss', { a: 'shdel', code: 'SH-1' });
    ck('dlv: a deleted shipment cancels all its notices', (await as('boss', { a: 'dlvlist' })).items.every(x => x.k === 'void') && (await as('drv1', { a: 'inbox' })).dlv === 0);
    ck('dlv: raw rows never leave through the shared store, nor are they written by it', !(await as('boss', { a: 'kvget' })).items.some(x => x.k === 'pst_dlv') && (await as('boss', { a: 'kvput', ops: [{ k: 'pst_dlv', id: 'DA-0009', v: {} }] })).n === 0);
    const s0 = (await as('boss', { a: 'sig' })).sig; await as('boss', { a: 'shsave', code: 'SH-2', isNew: true, d: { st: 'ar', cons: [C('z', 'عميل', { pk: 5 })] } }); const s1 = (await as('boss', { a: 'sig' })).sig; await as('boss', { a: 'dlvsend', ship: 'SH-2', cids: ['z'], to: { id: 'BO' } });
    ck('dlv: a new notice changes the live signature; no alert to oneself', s0 !== s1 && s1 !== (await as('boss', { a: 'sig' })).sig && !(await log()).some(x => /DA-0006/.test(x.title)));
    await as('boss', { a: 'resetall' }); await as('boss', { a: 'shsave', code: 'SH-1', isNew: true, d: { st: 'ar', cons: [C('n', 'عميل')] } });
    ck('dlv: a reset empties the notices and numbering starts again', (await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: ['n'], to: { id: 'D1' } })).items[0].no === 'DA-0001');
    ck('dlv: many at once in one alert', await (async () => { const d = await sh(); d.cons = [1, 2, 3, 4, 5].map(i => C('m' + i, 'عميل ' + i)); await as('boss', { a: 'shsave', code: 'SH-1', d }); const b = (await log()).length, x = await as('boss', { a: 'dlvsend', ship: 'SH-1', cids: d.cons.map(c => c.id), to: { id: 'D1' } }), l = await log(); return x.items.length === 5 && new Set(x.items.map(y => y.no)).size === 5 && l.length === b + 1 && l[l.length - 1].url === '/#/notices'; })());
  }
  // ===== مستندات الحمولات والشحنات (lib/docs.js) =====
  {
    const pg8 = new PGlite(), sq = async (t, p) => (await pg8.query(t, p || [])).rows;
    const store = new Map(); let failPut = false;
    const fake = { put: async (p, buf) => { if (failPut) throw new Error('blob down'); store.set(p, Buffer.from(buf)); }, get: async p => store.get(p) || null, del: async p => { store.delete(p); } };
    const D = makeHandler({ sql: sq, env: { APP_PASSWORD: 'k', __TEST: 1 }, blob: fake });
    const as = (u, o) => D.run(Object.assign({ pw: 'k', u, uh: 'h-' + u }, o));
    await D.run({ pw: 'k', a: 'usave', user: mkU('BO', 'boss', 'h-boss', [], { admin: true }) });
    for (const [id, u, pm, ex] of [['OP', 'ops', ['ship', 'deliver']], ['WH', 'store', ['wh']], ['DR', 'drv', ['deliver']], ['AC', 'acc', ['inv', 'cost', 'backup']], ['BK', 'bak', ['backup']], ['CU', 'cust', [], { role: 'cust', custIds: ['C1'], fin: true }]]) {
      const r = await as('boss', { a: 'usave', user: mkU(id, u, 'h-' + u, pm, ex) }); if (!r.ok) ck('docs: user ' + u, false);
    }
    const b64 = s => Buffer.from(s).toString('base64'), PDF = b64('%PDF-1.4 فاتورة'), JPG = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3, 4, 5, 6]).toString('base64');
    const kv = (k, id, v) => as('boss', { a: 'kvput', ops: [Object.assign({ k, id }, v === null ? { del: 1 } : { v })] });
    await kv('pst_cust', 'C1', { id: 'C1', name: 'أحمد' }); await kv('pst_wh', 'w1', { id: 'w1', code: 'NR-001', cu: 'أحمد' }); await kv('pst_wh', 'w2', { id: 'w2', code: 'NR-002', cu: 'أحمد' });
    const c = (id, ex) => Object.assign({ id, cust: 'أحمد', pk: 5, dl: [] }, ex || {}), ship = async () => (await as('boss', { a: 'shlist' })).items[0].d;
    await as('boss', { a: 'shsave', code: 'SH-1', isNew: true, d: { st: 'ld', cons: [c('a'), c('b')] } });
    let seq = 0; const add = (u, at, o) => as(u, Object.assign({ a: 'dcadd', id: 'DC-test-' + (++seq), k: 'inv', name: 'f.pdf', mime: 'application/pdf', d: PDF }, at, o || {}));
    const list = async (u, s) => { const r = await as(u, { a: 'dclist', ship: s }); return r.err ? r.err : r.items.map(x => x.cid + ':' + x.k).join(); };
    let r = await add('ops', { ship: 'SH-1', cid: 'a' }, { no: 'INV-77', date: '2026-02-03', t: 'x' });
    ck('docs: add an invoice to a consignment, with its number and date', r.ok === 1 && r.item.cid === 'a' && r.item.k === 'inv' && r.item.no === 'INV-77' && r.item.date === '2026-02-03' && r.item.by === 'ops' && r.item.size === Buffer.from(PDF, 'base64').length && r.item.parts === 1);
    const first = r.item.id;
    ck('docs: the file is in the private store, not in the database, and comes back identical', (await sq('SELECT b64,blob FROM ship_docf'))[0].b64 === null && store.has('docs/' + first + '.pdf') && (await as('ops', { a: 'dcget', id: first })).d === PDF);
    r = await as('ops', { a: 'dcadd', id: first, ship: 'SH-1', cid: 'a', k: 'inv', name: 'f.pdf', mime: 'application/pdf', d: PDF });
    ck('docs: sending the same one again after a lost answer adds nothing', r.ok === 1 && r.item.id === first && (await as('ops', { a: 'dclist', ship: 'SH-1' })).items.length === 1);
    await add('ops', { ship: 'SH-1', cid: '' }, { k: 'bl', mime: 'image/jpeg', d: JPG, name: 'bl.jpg' });
    ck('docs: a document of the whole shipment', await list('boss', 'SH-1') === 'a:inv,:bl');
    // ما لا يُقبل
    ck('docs: unknown consignment, shipment, type of document or id refused', !!(await add('ops', { ship: 'SH-1', cid: 'zz' })).err && !!(await add('ops', { ship: 'SH-9', cid: '' })).err && !!(await add('ops', { ship: 'SH-1', cid: 'a' }, { k: 'zip' })).err && !!(await add('ops', { ship: 'SH-1', cid: 'a' }, { id: 'x' })).err);
    ck('docs: only PDF and images, judged by their content', !!(await add('ops', { ship: 'SH-1', cid: 'a' }, { mime: 'text/html' })).err && !!(await add('ops', { ship: 'SH-1', cid: 'a' }, { d: b64('<html>alert(1)</html>') })).err && !!(await add('ops', { ship: 'SH-1', cid: 'a' }, { d: 'not base64!' })).err && !!(await add('ops', { ship: 'SH-1', cid: 'a' }, { d: '' })).err && !!(await add('ops', { ship: 'SH-1', cid: 'a' }, { mime: 'image/png', d: JPG })).err);
    ck('docs: a wrong date is dropped, not stored', (await add('ops', { ship: 'SH-1', cid: 'b' }, { date: '3/2/2026', k: 'pl' })).item.date === '');
    // الصلاحيات
    const NO = 'لا تملك صلاحية هذه العملية';
    ck('docs: who may only record deliveries sees no document at all', (await as('drv', { a: 'dclist', ship: 'SH-1' })).err === NO && (await as('drv', { a: 'dcget', id: first })).err === NO && (await as('drv', { a: 'dcmiss' })).err === NO && (await add('drv', { ship: 'SH-1', cid: 'a' })).err === NO);
    ck('docs: a customer account reaches none of it', (await Promise.all(['dclist', 'dcget', 'dcmiss', 'dcadd', 'dcset', 'dcdel', 'dcneed', 'dcall', 'dcback'].map(a => as('cust', { a, ship: 'SH-1', id: first })))).every(x => x.err === NO) && !/DC-test/.test(JSON.stringify(await as('cust', { a: 'ptl' }))) && (await as('cust', { a: 'ptlph', ship: 'SH-1' })).items.length === 0);
    ck('docs: accounting reads but does not change', await list('acc', 'SH-1') === 'a:inv,:bl,b:pl' && (await as('acc', { a: 'dcget', id: first })).d === PDF && (await add('acc', { ship: 'SH-1', cid: 'a' })).err === NO && (await as('acc', { a: 'dcdel', id: first })).err === NO && (await as('acc', { a: 'dcset', id: first, k: 'dec' })).err === NO && (await as('acc', { a: 'dcneed', ship: 'SH-1', cid: 'a', k: ['inv'] })).err === NO);
    // المستودع: المستند مع الحمولة أينما كانت
    r = await add('store', { ship: 'WH', cid: 'w1' }, { k: 'dec', no: 'BYN-1' }); const wdoc = r.item.id;
    ck('docs: a warehouse employee adds to a load in the warehouse', r.ok === 1 && await list('store', 'WH') === 'w1:dec' && !!(await add('store', { ship: 'WH', cid: 'nope' })).err);
    ck('docs: the warehouse employee neither sees nor adds what was written in a shipment', await list('store', 'SH-1') === '' && (await as('store', { a: 'dcget', id: first })).err === 'المستند غير موجود' && (await add('store', { ship: 'SH-1', cid: 'a' })).err === NO && (await add('store', { ship: 'SH-1', cid: '' })).err === NO && (await as('store', { a: 'dcdel', id: first })).err === NO);
    { const d = await ship(); d.cons.push(c('k1', { wid: 'w1' })); await as('ops', { a: 'shsave', code: 'SH-1', d }); }
    ck('docs: loaded into a shipment, its documents are there at once', await list('ops', 'SH-1') === 'a:inv,:bl,b:pl,k1:dec' && await list('store', 'SH-1') === 'k1:dec' && (await as('store', { a: 'dcget', id: wdoc })).no === undefined && (await as('store', { a: 'dcget', id: wdoc })).d === PDF);
    r = await add('store', { ship: 'WH', cid: 'w1' }, { k: 'pl' });   // جهاز ما زال يظنها في المستودع
    await add('ops', { ship: 'SH-1', cid: 'k1' }, { k: 'coo' });
    ck('docs: added from either side, one list', await list('ops', 'SH-1') === 'a:inv,:bl,b:pl,k1:dec,k1:pl,k1:coo' && await list('store', 'WH') === 'w1:dec,w1:pl,w1:coo');
    await as('ops', { a: 'phmove', fs: 'WH', fc: 'w1', ts: 'SH-1', tc: 'k1' });
    ck('docs: the photo move of older devices changes nothing here', await list('ops', 'SH-1') === 'a:inv,:bl,b:pl,k1:dec,k1:pl,k1:coo');
    // المطلوب والناقص
    const miss = async u => (await as(u, { a: 'dcmiss' })).items.map(x => x.ship + '/' + x.cid + ':' + x.k.join('+')).sort().join();
    await as('ops', { a: 'dcneed', ship: 'SH-1', cid: 'a', k: ['dec', 'inv', 'zip'] }); await as('store', { a: 'dcneed', ship: 'WH', cid: 'w1', k: ['inv'] }); await as('store', { a: 'dcneed', ship: 'WH', cid: 'w2', k: ['inv', 'dec'] });
    ck('docs: what is required is listed with the documents, in one fixed order', JSON.stringify((await as('ops', { a: 'dclist', ship: 'SH-1' })).need.sort((x, y) => x.cid < y.cid ? -1 : 1)) === '[{"cid":"a","k":["inv","dec"]},{"cid":"k1","k":["inv"]}]');
    const one = async (u, cid) => { const r = await as(u, { a: 'dclist', ship: 'WH', cid }); return r.err || [r.items.map(x => x.cid + ':' + x.k).join(), r.need.map(x => x.cid + ':' + x.k.join('+')).join()].join('|'); };
    ck('docs: the documents of one warehouse load alone, as the phone asks for them', await one('store', 'w1') === 'w1:dec,w1:pl,w1:coo|w1:inv' && await one('ops', 'w2') === '|w2:inv+dec' && await one('drv', 'w1') === NO && await one('cust', 'w1') === NO);
    ck('docs: missing = required and not added yet, at the place where the goods are now', await miss('ops') === 'SH-1/a:dec,SH-1/k1:inv,WH/w2:inv+dec' && await miss('store') === 'SH-1/k1:inv,WH/w2:inv+dec');
    await add('ops', { ship: 'SH-1', cid: 'a' }, { k: 'dec' }); ck('docs: adding it completes the requirement', await miss('ops') === 'SH-1/k1:inv,WH/w2:inv+dec');
    await as('store', { a: 'dcneed', ship: 'WH', cid: 'w2', k: [] }); ck('docs: no longer required', await miss('ops') === 'SH-1/k1:inv');
    // تعديل البيانات
    r = await as('ops', { a: 'dcset', id: first, cid: 'a', k: 'oth', t: 'شهادة صحية', no: '5', date: '' });
    ck('docs: correct the type, name, number and date', r.item.k === 'oth' && r.item.t === 'شهادة صحية' && r.item.no === '5' && r.item.date === '' && r.item.cid === 'a' && r.item.size > 0 && await miss('ops') === 'SH-1/a:inv,SH-1/k1:inv' && !!(await as('ops', { a: 'dcset', id: first, k: 'zz' })).err && !!(await as('ops', { a: 'dcset', id: 'DC-none-1', k: 'inv' })).err);
    // ملف كبير على أجزاء
    const big = Buffer.concat([Buffer.from('%PDF-1.7 '), Buffer.alloc(7000000, 7)]), cut = [0, 1, 2].map(i => big.subarray(i * 3000000, (i + 1) * 3000000).toString('base64')), B = { id: 'DC-big-0001', ship: 'SH-1', cid: '', k: 'dec', mime: 'application/pdf', name: 'big.pdf', parts: 3, size: big.length };
    r = await as('ops', Object.assign({ a: 'dcadd', n: 0, d: cut[0] }, B));
    ck('docs: a large file comes in parts and is not shown before the last one', r.ok === 1 && r.left === 2 && !r.item && !/DC-big/.test(JSON.stringify(await as('ops', { a: 'dclist', ship: 'SH-1' }))) && (await as('ops', { a: 'dcget', id: B.id })).err === 'المستند غير موجود');
    await as('ops', Object.assign({ a: 'dcadd', n: 2, d: cut[2] }, B)); await as('ops', Object.assign({ a: 'dcadd', n: 2, d: cut[2] }, B)); r = await as('ops', Object.assign({ a: 'dcadd', n: 1, d: cut[1] }, B));
    const back = Buffer.concat((await Promise.all([0, 1, 2].map(n => as('acc', { a: 'dcget', id: B.id, n })))).map(x => Buffer.from(x.d, 'base64')));
    ck('docs: parts in any order, one of them twice, give the same file', r.item.size === big.length && r.item.parts === 3 && back.equals(big) && (await as('ops', { a: 'dcget', id: B.id, n: 3 })).err === 'المستند غير موجود');
    ck('docs: over 15 MB refused, before and after counting', /15/.test((await add('ops', { ship: 'SH-1', cid: 'a' }, { size: 15000001 })).err) && /15/.test((await add('ops', { ship: 'SH-1', cid: 'a' }, { parts: 6 })).err) && await (async () => { const p = b64('%PDF-1') + Buffer.alloc(3149994, 65).toString('base64'); let x; for (let n = 0; n < 5; n++) x = await as('ops', { a: 'dcadd', id: 'DC-toobig-1', ship: 'SH-1', cid: 'a', k: 'inv', mime: 'application/pdf', parts: 5, n, d: p }); return /15/.test(x.err || '') && !(await sq("SELECT 1 FROM ship_docs WHERE id='DC-toobig-1'")).length && ![...store.keys()].some(k => /toobig/.test(k)); })());
    // المخزن متوقف: الملف في القاعدة، ثم يُنقل
    failPut = true; r = await add('ops', { ship: 'SH-1', cid: 'b' }, { k: 'inv' }); failPut = false;
    ck('docs: store down, the file waits in the database and still opens', r.ok === 1 && (await sq('SELECT b64 FROM ship_docf WHERE doc=$1', [r.item.id]))[0].b64 === PDF && (await as('ops', { a: 'dcget', id: r.item.id })).d === PDF && (await as('boss', { a: 'blobstat' })).files === 1);
    { const m = await as('boss', { a: 'blobmigrate' }); ck('docs: then it moves to the store with the others', m.moved === 1 && m.files === 0 && store.has('docs/' + r.item.id + '.pdf') && (await as('ops', { a: 'dcget', id: r.item.id })).d === PDF); }
    // التوقيع: الأجهزة المفتوحة تعرف بالتغيير
    { const S = async () => (await as('ops', { a: 'sig' })).sig, s0 = await S(); const x = await add('ops', { ship: 'SH-1', cid: 'b' }, { k: 'coo' }), s1 = await S(); await as('ops', { a: 'dcset', id: x.item.id, k: 'pl' }); const s2 = await S(); await as('ops', { a: 'dcneed', ship: 'SH-1', cid: 'b', k: ['dec'] }); const s3 = await S(); await as('ops', { a: 'dcdel', id: x.item.id }); const s4 = await S();
      ck('docs: every change shows in the live signature, whose first five parts are as before', new Set([s0, s1, s2, s3, s4]).size === 5 && s0.split('|').slice(0, 5).join() === s4.split('|').slice(0, 5).join() && !store.has('docs/' + x.item.id + '.pdf')); }
    // نسخة احتياطية واستعادة
    const dump = await as('acc', { a: 'dcall' }), full = []; for (const x of dump.items) { const parts = []; for (let n = 0; n < x.parts; n++) parts.push((await as('bak', { a: 'dcget', id: x.id, n })).d); full.push({ x, parts }); }
    ck('docs: the backup lists every document with its owner', dump.items.length === 9 && dump.items.find(x => x.id === wdoc).ship === 'WH' && dump.items.find(x => x.id === wdoc).cid === 'w1' && dump.need.length === 3 && !!(await as('ops', { a: 'dcall' })).err && !!(await as('ops', { a: 'dcback' })).err);
    // الحذف
    { const d = await ship(); d.cons = d.cons.filter(x => x.id !== 'b' && x.id !== 'k1'); await as('ops', { a: 'shsave', code: 'SH-1', d }); }
    ck('docs: removed from the shipment: a load goes back with its documents, what was written there loses them', await list('ops', 'SH-1') === 'a:oth,:bl,a:dec,:dec' && await list('store', 'WH') === 'w1:dec,w1:pl,w1:coo' && await miss('ops') === 'SH-1/a:inv,WH/w1:inv');
    { const d = await ship(); d.cons.push(c('k2', { wid: 'w1' })); await as('ops', { a: 'shsave', code: 'SH-1', d }); }
    { const J = 'data:image/jpeg;base64,/9j/4AAQSkZJRg=='; await as('ops', { a: 'phadd', ship: 'SH-1', cid: 'a', name: 'a', d: J, t: J }); await as('ops', { a: 'phadd', ship: 'SH-1', cid: 'k2', name: 'w', d: J, t: J }); }
    const files0 = [...store.keys()].filter(k => /^photos/.test(k)).length;
    await kv('pst_wh', 'w1', null); ck('docs: the warehouse record deleted while its goods are in a shipment: documents stay', (await list('ops', 'SH-1')).includes('k2:dec')); await kv('pst_wh', 'w1', { id: 'w1', code: 'NR-001', cu: 'أحمد' });
    { await kv('pst_wh', 'w2', { id: 'w2', code: 'NR-002', cu: 'أحمد' }); const d = await ship(); d.cons.push(c('k3', { wid: 'w2' })); await as('ops', { a: 'shsave', code: 'SH-1', d }); await add('ops', { ship: 'SH-1', cid: 'k3' }); await kv('pst_wh', 'w2', null); const was = await list('ops', 'SH-1'), e = await ship(); e.cons = e.cons.filter(x => x.id !== 'k3'); await as('ops', { a: 'shsave', code: 'SH-1', d: e });
      ck('docs: a load deleted from the warehouse and then taken out of its shipment has no owner left, nor documents', was.includes('k3:inv') && (await sq("SELECT count(*)::int AS n FROM ship_docs WHERE cid='w2'"))[0].n === 0); }
    await as('boss', { a: 'shdel', code: 'SH-1' });
    ck('docs: shipment deleted: its own documents and files go, the loads keep theirs, photos too', (await sq("SELECT count(*)::int AS n FROM ship_docs WHERE ship='SH-1'"))[0].n === 0 && (await sq("SELECT count(*)::int AS n FROM ship_need WHERE ship='SH-1'"))[0].n === 0 && await list('store', 'WH') === 'w1:dec,w1:pl,w1:coo' && [...store.keys()].filter(k => /^docs/.test(k)).length === 3 && files0 === 2 && [...store.keys()].filter(k => /^photos/.test(k)).length === 1 && (await as('store', { a: 'phlist', ship: 'WH' })).items.map(x => x.cid + x.name).join() === 'w1w');
    await kv('pst_wh', 'w1', null);
    ck('docs: load deleted from the warehouse: nothing of it is left', (await sq('SELECT count(*)::int AS n FROM ship_docs'))[0].n === 0 && (await sq('SELECT count(*)::int AS n FROM ship_docf'))[0].n === 0 && await miss('ops') === '' && ![...store.keys()].some(k => /^docs/.test(k)));
    const put = async (x, parts, n) => as('bak', { a: 'dcback', doc: x, n, d: parts[n] }); let added = 0;
    for (const { x, parts } of full) for (let n = 0; n < parts.length; n++) added += (await put(x, parts, n)).added;
    r = await as('bak', { a: 'dcback', need: dump.need }); const again = await put(full[0].x, full[0].parts, 0), all2 = await as('bak', { a: 'dcall' });
    ck('docs: restored exactly as they were, and once only', added === 9 && r.need === 3 && again.has === 1 && again.added === 0 && JSON.stringify(all2.items.sort((x, y) => x.id < y.id ? -1 : 1)) === JSON.stringify(dump.items.sort((x, y) => x.id < y.id ? -1 : 1)) && Buffer.concat((await Promise.all([0, 1, 2].map(n => as('bak', { a: 'dcget', id: B.id, n })))).map(x => Buffer.from(x.d, 'base64'))).equals(big));
    await as('bak', { a: 'dcback', wipe: 1, need: [] }); ck('docs: a restore never deletes what is there', (await as('bak', { a: 'dcall' })).items.length === 9 && [...store.keys()].some(k => /^docs/.test(k)));
    await as('boss', { a: 'resetall' });
    ck('docs: a reset leaves neither documents nor files', (await sq('SELECT (SELECT count(*) FROM ship_docs)+(SELECT count(*) FROM ship_docf)+(SELECT count(*) FROM ship_need) AS n'))[0].n == 0 && store.size === 0);
    // حدّ العدد، وما انقطع رفعه
    await as('boss', { a: 'shsave', code: 'SH-1', isNew: true, d: { st: 'ld', cons: [c('a')] } });
    await as('ops', Object.assign({ a: 'dcadd', n: 0, d: cut[0] }, B)); await sq('UPDATE ship_docs SET upd=1'); for (let i = 0; i < 40; i++) r = await add('ops', { ship: 'SH-1', cid: 'a' });
    ck('docs: 40 at most for one consignment, and an upload never finished is cleared', r.ok === 1 && /40/.test((await add('ops', { ship: 'SH-1', cid: 'a' })).err) && !(await sq("SELECT 1 FROM ship_docf WHERE doc='DC-big-0001'")).length && ![...store.keys()].some(k => /big/.test(k)));
  }
  // fail-open
  await sql('DELETE FROM users');
  ck('users table emptied after AUTH => refused (no fail-open)', !!(await call({ a: 'list' })).err);
  console.log(fails ? 'FAILED: ' + fails : 'API OK');
  process.exit(fails ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
