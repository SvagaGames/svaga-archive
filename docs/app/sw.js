// Svaga Archive web: the app files work offline; game data always comes from the server.
const SHELL = 'svaga-archive-shell-v43';
const IMAGES = 'svaga-images-v1';
const FILES = ['./', 'index.html', 'tg.html', 'max.html', 'app.css', 'manifest.webmanifest', 'icon-192.png', 'icon-180.png', 'icon-512.png', 'icon-maskable.png',
  'js/app.js', 'js/account-security.js', 'js/moderation.js', 'js/discovery.js', 'js/list-editor.js', 'js/profile-extras.js', 'js/wave2.js', 'js/wave3.js', 'js/wave4.js', 'js/core.js', 'js/ui.js', 'js/api.js', 'js/offline.js', 'js/strings.js', 'js/preact.js', 'js/tg.js', 'js/max.js', 'js/series.js'];

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(SHELL).then((c) => c.addAll(FILES)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys().then((keys) => Promise.all(keys.filter((k) =>
    k !== SHELL && (k === 'svaga-shell-v30' || k.startsWith('svaga-archive-shell-'))).map((k) => caches.delete(k))))
    .then(() => self.clients.claim()));
});

// Scope the shell to known static files; same-origin does not mean same application.
const STATIC = new Set(FILES.map(path => new URL(path, self.registration.scope).href));
self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET') return;
  // covers and screenshots: from the cache first
  if (url.hostname === 'images.igdb.com') {
    e.respondWith((async () => {
      // Cache Storage can be unavailable in a WebView or over quota.
      const cache = await caches.open(IMAGES).catch(() => null);
      const hit = cache && await cache.match(e.request).catch(() => undefined);
      if (hit) return hit;
      const r = await fetch(e.request);
      if (cache && (r.ok || r.type === 'opaque')) {
        await cache.put(e.request, r.clone()).catch(() => {});
      }
      return r;
    })());
    return;
  }
  // our own files: the network first (fresh after an update), the cache when offline
  const canonical = new URL(url.href);
  canonical.search = '';
  canonical.hash = '';
  if (url.origin === self.location.origin && STATIC.has(canonical.href)) {
    e.respondWith((async () => {
      const cache = await caches.open(SHELL).catch(() => null);
      const navigation = e.request.mode === 'navigate';
      const cached = async () => {
        if (!cache) return undefined;
        // Preserve tg.html / max.html when their launch URLs carry query params.
        const hit = await cache.match(canonical.href).catch(() => undefined);
        if (hit) return hit;
        // Never return HTML for a missing script, stylesheet or image.
        return navigation && canonical.href === self.registration.scope ? cache.match('index.html').catch(() => undefined) : undefined;
      };
      try {
        const r = await fetch(e.request);
        if (r.ok) {
          // Cache writes must not break a successful network response.
          // Do not persist launch parameters or a response customized by them.
          if (cache && !url.search) await cache.put(canonical.href, r.clone()).catch(() => {});
          return r;
        }
        if (r.status >= 500) return (await cached()) || r;
        return r;
      } catch {
        return (await cached()) || Response.error();
      }
    })());
  }
});
