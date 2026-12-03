const prefix = 'pawmento-gps-check-';
const cacheName = prefix + '1b11c9aaaf495046';
const base = new URL('./', self.location.href).pathname;
const paths = ['index.html', 'style.css', 'client.mjs', 'gps-tags.mjs', 'manifest.webmanifest', 'icon-192.png', 'icon-512.png', ...['jpg','png','webp'].flatMap(extension => ['present','absent'].map(status => `fixtures/gps-${status}.${extension}`))].map(path => base + path);
paths.push(new URL('../fonts/PretendardVariable.woff2', self.location.href).pathname);
self.addEventListener('install', event => { event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(paths)).then(() => self.skipWaiting())); });
self.addEventListener('activate', event => { event.waitUntil(caches.keys().then(keys => Promise.all(keys.filter(key => key.startsWith(prefix) && key !== cacheName).map(key => caches.delete(key)))).then(() => self.clients.claim())); });
self.addEventListener('fetch', event => {
  const url = new URL(event.request.url);
  const path = url.pathname === base ? base + 'index.html' : url.pathname;
  if (event.request.method !== 'GET' || url.origin !== self.location.origin || !paths.includes(path)) return;
  event.respondWith((async () => {
    let response;
    try { response = await fetch(event.request, { cache:'no-store' }); }
    catch (error) {
      const cached = await caches.open(cacheName).then(cache => cache.match(path)).catch(() => undefined);
      if (cached) return cached;
      throw error;
    }
    // HTTP 오류는 그대로 전달한다. 캐시 저장 실패가 최신 서버 응답을 가리지 않게 한다.
    if (response.ok) await caches.open(cacheName).then(cache => cache.put(path, response.clone())).catch(() => {});
    return response;
  })());
});
