// Service worker: offline play and installability for Hit, Stay.
// Bump VERSION whenever PRECACHE changes or a release must replace every cached file at once.
const VERSION = '2';
const PREFIX = 'hit-stay-';
const CACHE = `${PREFIX}v${VERSION}`;

// Everything pass-and-play needs offline. Online play needs the network anyway, so PeerJS and
// the net/ modules are left to the runtime cache. Missing entries are skipped, not fatal.
const PRECACHE = [
  './',
  './index.html',
  './manifest.webmanifest',
  './css/app.css',
  './css/fonts.css',
  './js/app.js',
  './js/engine.js',
  './js/flow.js',
  './js/online.js',
  './js/haptics.js',
  './js/ui/html.js',
  './js/ui/components.js',
  './js/ui/labels.js',
  './js/ui/menu.js',
  './js/ui/round.js',
  './js/ui/table.js',
  './js/ui/net-screens.js',
  './js/vendor/preact.mjs',
  './js/vendor/preact-hooks.mjs',
  './js/vendor/htm.mjs',
  './js/vendor/qrcode.mjs',
  './fonts/cinzel-600.woff2',
  './fonts/cinzel-700.woff2',
  './fonts/cinzel-900.woff2',
  './fonts/inter-400.woff2',
  './fonts/inter-500.woff2',
  './fonts/inter-600.woff2',
  './fonts/inter-700.woff2',
  './fonts/inter-800.woff2',
  './icons/favicon.svg',
  './icons/favicon-32.png',
  './icons/apple-touch-icon.png',
  './icons/icon-192.png',
  './icons/icon-512.png',
  './icons/maskable-512.png',
];

const SCOPE = new URL(self.registration.scope);
const INDEX = new URL('./index.html', SCOPE).href;

// Only plain, complete, same-origin responses are stored. A redirected response must never be
// replayed for a navigation (Safari refuses it), and opaque or partial ones can't be checked.
const cacheable = (res) => res && res.ok && res.status === 200 && res.type === 'basic' && !res.redirected;

self.addEventListener('install', (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE);
    await Promise.all(PRECACHE.map(async (path) => {
      try {
        const res = await fetch(new Request(new URL(path, SCOPE), { cache: 'reload' }));
        if (cacheable(res)) await cache.put(new URL(path, SCOPE).href, res);
      } catch { /* offline or not written yet: the runtime cache picks it up later */ }
    }));
  })());
});

self.addEventListener('activate', (event) => {
  event.waitUntil((async () => {
    const names = await caches.keys();
    await Promise.all(names.filter((n) => n.startsWith(PREFIX) && n !== CACHE).map((n) => caches.delete(n)));
    await self.clients.claim();
  })());
});

self.addEventListener('message', (event) => {
  const data = event.data;
  if (data === 'skipWaiting' || data?.type === 'skipWaiting') self.skipWaiting();
});

/** Code and styles: always the current release when online, so one boot never mixes two versions. */
const CODE = /\.(?:m?js|css|webmanifest|html)$/;
/** After this long without an answer, a cached copy is used (the network still updates the cache). */
const NETWORK_TIMEOUT_MS = 3000;

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET' || req.headers.has('range')) return;
  const url = new URL(req.url);
  // Cross-origin traffic (the PeerJS broker, STUN/TURN) and anything outside the app stay untouched.
  if (url.origin !== SCOPE.origin || !url.pathname.startsWith(SCOPE.pathname)) return;
  if (req.mode === 'navigate') event.respondWith(networkFirst(event, url, true));
  else if (CODE.test(url.pathname)) event.respondWith(networkFirst(event, url, false));
  else event.respondWith(staleWhileRevalidate(event));
});

async function networkFirst(event, url, navigation) {
  const req = event.request;
  const isShell = navigation && (url.pathname === SCOPE.pathname || url.href.split(/[?#]/)[0] === INDEX);
  const cache = await caches.open(CACHE);
  const fromCache = async () => (navigation
    ? (!isShell && await cache.match(req, { ignoreSearch: true })) || await cache.match(INDEX) || await cache.match(SCOPE.href)
    : cache.match(req));
  // Revalidate with the server (not the browser's HTTP cache), so a deploy is picked up at once.
  const network = fetch(navigation ? req : new Request(req, { cache: 'no-cache' })).then((res) => {
    if (cacheable(res) && (isShell || !navigation)) {
      const copy = res.clone();
      event.waitUntil(cache.put(isShell ? INDEX : req, copy).catch(() => {}));
    }
    return res;
  });
  try {
    const first = await Promise.race([network, new Promise((resolve) => setTimeout(resolve, NETWORK_TIMEOUT_MS, TIMEOUT))]);
    if (first !== TIMEOUT) return first;
    // A stalled connection: open from the cache, and let the network finish updating it.
    const hit = await fromCache();
    if (hit) {
      event.waitUntil(network.catch(() => {}));
      return hit;
    }
    return await network;
  } catch (err) {
    const hit = await fromCache();
    if (hit) return hit;
    throw err;
  }
}

const TIMEOUT = Symbol('timeout');

async function staleWhileRevalidate(event) {
  const req = event.request;
  const cache = await caches.open(CACHE);
  const cached = await cache.match(req);
  const network = fetch(req).then((res) => {
    if (cacheable(res)) {
      const copy = res.clone();
      event.waitUntil(cache.put(req, copy).catch(() => {}));
    }
    return res;
  });
  if (cached) {
    event.waitUntil(network.catch(() => {}));
    return cached;
  }
  return network;
}
