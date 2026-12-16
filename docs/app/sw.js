// Svaga Archive web: the app files work offline; game data always comes from the server.
const SHELL = 'svaga-shell-v24';
const IMAGES = 'svaga-images-v1';
const FILES = ['./', 'index.html', 'tg.html', 'max.html', 'app.css', 'manifest.webmanifest', 'icon-192.png', 'icon-180.png',
  'js/app.js', 'js/wave2.js', 'js/wave3.js', 'js/wave4.js', 'js/core.js', 'js/ui.js', 'js/api.js', 'js/offline.js', 'js/strings.js', 'js/preact.js', 'js/tg.js', 'js/max.js', 'js/series.js'];

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(SHELL).then((c) => c.addAll(FILES)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys().then((keys) => Promise.all(keys.filter((k) => ![SHELL, IMAGES].includes(k)).map((k) => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET') return;
  // covers and screenshots: from the cache first
  if (url.hostname === 'images.igdb.com') {
    e.respondWith(caches.open(IMAGES).then(async (c) => {
      const hit = await c.match(e.request);
      if (hit) return hit;
      const r = await fetch(e.request);
      if (r.ok || r.type === 'opaque') c.put(e.request, r.clone());
      return r;
    }));
    return;
  }
  // our own files: the network first (fresh after an update), the cache when offline
  if (url.origin === self.location.origin) {
    e.respondWith(fetch(e.request).then((r) => {
      if (r.ok) { const copy = r.clone(); caches.open(SHELL).then((c) => c.put(e.request, copy)); }
      return r;
    }).catch(() => caches.match(e.request).then((m) => m || caches.match('index.html'))));
  }
});
