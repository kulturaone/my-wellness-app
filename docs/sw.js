const CACHE_PREFIX = 'my-wellness-pages-';
const CACHE_NAME = CACHE_PREFIX + 'v0.0.4';
const PRECACHE_URLS = [
  './',
  './index.html',
  './manifest.webmanifest',
  './apple-touch-icon.png',
  './pwa-192x192.png',
  './pwa-512x512.png',
  './pwa-maskable-512x512.png',
  './neon-racer.html',
  './secret-gta.html',
  './secret-kombat.html',
  './secret-pool.html',
  './secret-deadnet.html',
  './secret-tetris.html',
  './secret-brawler.html',
  './secret-cctv.html',
  './secret-hockey.html',
  './secret-hoopsjam.html',
  './secret-rungun.html',
  './secret-shmup.html',
  './secret-lightgun.html',
  './secret-dungeon.html',
  './secret-boxing.html',
  './secret-runner.html'
];

self.addEventListener('message', (event) => {
  if (event.data && event.data.type === 'SKIP_WAITING') {
    self.skipWaiting();
  }
});

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) =>
      Promise.allSettled(
        PRECACHE_URLS.map((url) =>
          fetch(new Request(url, { cache: 'reload' }))
            .then((res) => (res && res.ok ? cache.put(url, res) : null))
            .catch(() => null)
        )
      )
    ).then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(
        keys
          .filter((k) => k !== CACHE_NAME && k.startsWith(CACHE_PREFIX))
          .map((k) => caches.delete(k))
      )
    ).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET') return;
  const reqUrl = new URL(event.request.url);
  // Cache-first for local AI background-removal model chunks (~40MB isnet_quint8) so they download once and work offline
  if (
    reqUrl.hostname === 'staticimgly.com' ||
    (reqUrl.hostname === 'cdn.jsdelivr.net' && reqUrl.pathname.indexOf('background-removal') !== -1)
  ) {
    event.respondWith(
      caches.open('imgly-bg-removal-model-v1').then((cache) =>
        cache.match(event.request).then((hit) => {
          if (hit) return hit;
          return fetch(event.request).then((res) => {
            if (res && (res.ok || res.type === 'opaque')) {
              cache.put(event.request, res.clone());
            }
            return res;
          });
        })
      )
    );
    return;
  }
  if (reqUrl.origin !== self.location.origin) return;

  // Network-first with HTTP cache bypass for HTML, games & manifest so every GitHub Pages push updates globally on first open
  const isFreshDoc =
    event.request.mode === 'navigate' ||
    reqUrl.pathname.endsWith('.html') ||
    reqUrl.pathname.endsWith('/') ||
    reqUrl.pathname.endsWith('manifest.webmanifest');

  if (isFreshDoc) {
    event.respondWith(
      fetch(event.request, { cache: 'reload' })
        .then((res) => {
          if (res && res.ok) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
          }
          return res;
        })
        .catch(() =>
          caches.match(event.request, { ignoreSearch: true }).then((hit) => hit || caches.match('./index.html'))
        )
    );
    return;
  }

  event.respondWith(
    caches.match(event.request).then((cached) => {
      const networkFetch = fetch(event.request, { cache: 'no-cache' })
        .then((res) => {
          if (res && res.ok) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
          }
          return res;
        })
        .catch(() => cached);
      return cached || networkFetch;
    })
  );
});
