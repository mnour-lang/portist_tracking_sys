/* Service worker مبسّط: يبقي صفحة التطبيق متاحة عند انقطاع الاتصال لحظياً، ولا يخزّن أي طلب API.
   التنقل: الشبكة أولاً (دائماً أحدث نسخة) ثم النسخة المحفوظة عند الفشل. */
const V = 'portist-shell-v1';
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', e => e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== V).map(k => caches.delete(k)))).then(() => self.clients.claim())));
self.addEventListener('fetch', e => {
  const r = e.request;
  if (r.method !== 'GET' || r.mode !== 'navigate') return;
  e.respondWith(fetch(r).then(res => { if (res.ok) { const c = res.clone(); caches.open(V).then(x => x.put('/', c)).catch(() => {}); } return res; })
    .catch(() => caches.match('/').then(m => m || new Response('<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Portist</title><p dir="rtl" style="font:16px sans-serif;padding:24px">لا يوجد اتصال بالإنترنت. أعد المحاولة عند عودة الاتصال.</p>', { headers: { 'Content-Type': 'text/html; charset=utf-8' } }))));
});

/* الإشعارات الخارجية (Web Push): العنوان والنص والرابط تأتي من الخادم */
self.addEventListener('push', e => {
  let d = {}; try { d = e.data ? e.data.json() : {}; } catch (x) { d = { title: 'Portist', body: e.data ? e.data.text() : '' }; }
  e.waitUntil(self.registration.showNotification(d.title || 'Portist', { body: d.body || '', tag: d.tag || undefined, renotify: !!d.tag, icon: '/api/icon?s=192', badge: '/api/icon?s=192', dir: 'rtl', lang: 'ar', data: { url: d.url || '/', tag: d.tag || '' } }));
});
self.addEventListener('notificationclick', e => {
  e.notification.close(); const u = (e.notification.data && e.notification.data.url) || '/', tag = (e.notification.data && e.notification.data.tag) || '';
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(cs => {
    const c = cs.find(x => 'focus' in x);
    if (c) { c.postMessage({ push: u, tag }); return c.focus(); }
    return self.clients.openWindow(u);
  }));
});
