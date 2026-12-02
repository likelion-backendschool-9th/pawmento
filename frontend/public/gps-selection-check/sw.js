const prefix = 'pawmento-gps-check-';
const cacheName = prefix + 'b6644a3695c025ed';
const base = new URL('./', self.location.href).pathname;
const paths = ['index.html', 'style.css', 'client.mjs', 'gps-tags.mjs', 'manifest.webmanifest', 'icon-192.png', 'icon-512.png', ...['jpg','png','webp'].flatMap(extension => ['present','absent'].map(status => `fixtures/gps-${status}.${extension}`))].map(path => base + path);
paths.push(new URL('../fonts/PretendardVariable.woff2', self.location.href).pathname);
self.addEventListener('install', event => { event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(paths)).then(() => self.skipWaiting())); });
self.addEventListener('activate', event => { event.waitUntil(caches.keys().then(keys => Promise.all(keys.filter(key => key.startsWith(prefix) && key !== cacheName).map(key => caches.delete(key)))).then(() => self.clients.claim())); });
self.addEventListener('fetch', event => {
  const url = new URL(event.request.url);
  const path = url.pathname === base ? base + 'index.html' : url.pathname;
  if (event.request.method !== 'GET' || url.origin !== self.location.origin || !paths.includes(path)) return;
  event.respondWith(caches.open(cacheName).then(async cache => (await cache.match(path)) ?? fetch(event.request)));
});
