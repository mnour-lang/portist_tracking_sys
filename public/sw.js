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
