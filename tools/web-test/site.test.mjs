// Checks the vendored libraries, fonts, icons, PWA files and site-root files of the Pages site.
// Site and PWA checks in Chromium: vendored libraries, fonts, icons, manifest, service worker,
// landing and 404 pages. Run: node --test site.test.mjs (needs Playwright's Chromium).
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { chromium } = require('playwright');

const ROOT = path.resolve(path.dirname(new URL(import.meta.url).pathname), '../..');
const APP = path.join(ROOT, 'hit-stay');
const TYPES = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.mjs': 'text/javascript', '.css': 'text/css',
  '.webmanifest': 'application/manifest+json', '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2',
  '.txt': 'text/plain', '.json': 'application/json', '.md': 'text/markdown',
};

// Static server for the repo root, with per-path overrides ({status, body, type}).
const overrides = new Map();
function startServer(handler) {
  const server = http.createServer(handler);
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve({ server, url: `http://127.0.0.1:${server.address().port}` })));
}
const staticHandler = (req, res) => {
  const p = decodeURIComponent(new URL(req.url, 'http://x').pathname);
  const o = overrides.get(p);
  if (o) { res.writeHead(o.status ?? 200, { 'content-type': o.type ?? 'text/html', 'cache-control': 'no-store' }).end(o.body ?? ''); return; }
  let file = path.join(ROOT, path.normalize(p));
  if (p.endsWith('/')) file = path.join(file, 'index.html');
  if (!file.startsWith(ROOT) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
    res.writeHead(404, { 'content-type': 'text/html' }).end(fs.readFileSync(path.join(ROOT, '404.html')));
    return;
  }
  res.writeHead(200, { 'content-type': TYPES[path.extname(file)] ?? 'application/octet-stream', 'cache-control': 'no-store' });
  res.end(fs.readFileSync(file));
};

let site, other, browser;
before(async () => {
  site = await startServer(staticHandler);
  // A second origin, to check the service worker leaves cross-origin requests alone.
  other = await startServer((req, res) => res.writeHead(200, { 'access-control-allow-origin': '*', 'content-type': 'text/plain' }).end('x'));
  browser = await chromium.launch();
});
after(async () => { await browser?.close(); site?.server.close(); other?.server.close(); });

const read = (p) => fs.readFileSync(path.join(ROOT, p), 'utf8');
function pngInfo(file) {
  const b = fs.readFileSync(file);
  assert.equal(b.toString('latin1', 1, 4), 'PNG');
  return { width: b.readUInt32BE(16), height: b.readUInt32BE(20), colorType: b[25] };
}

// ---------- vendored libraries ----------

const SWV = /const VERSION = '([^']+)'/.exec(read('hit-stay/sw.js'))[1];

test('vendor files exist with version headers; hooks keep the bare preact import', () => {
  for (const f of ['preact.mjs', 'preact-hooks.mjs', 'htm.mjs', 'peerjs.min.js', 'qrcode.mjs', 'LICENSES.md']) {
    assert.ok(fs.existsSync(path.join(APP, 'js/vendor', f)), f);
  }
  assert.match(read('hit-stay/js/vendor/preact-hooks.mjs'), /from\s*"preact"/);
  for (const f of ['preact.mjs', 'preact-hooks.mjs', 'htm.mjs', 'peerjs.min.js', 'qrcode.mjs']) {
    assert.doesNotMatch(read(`hit-stay/js/vendor/${f}`), /sourceMappingURL/, f);
  }
  const lic = read('hit-stay/js/vendor/LICENSES.md');
  for (const s of ['preact', '11.2.0', 'htm', '3.1.1', 'peerjs', '1.5.5', 'qrcode-generator', '2.0.4', 'Apache-2.0', 'MIT', 'BSD-3-Clause']) assert.ok(lic.includes(s), s);
});

test('import map + preact + hooks + htm render and update a component in Chromium', async () => {
  overrides.set('/hit-stay/__vendor-test.html', { body: `<!doctype html>
    <script type="importmap">{"imports": {"preact": "./js/vendor/preact.mjs", "preact/hooks": "./js/vendor/preact-hooks.mjs", "htm": "./js/vendor/htm.mjs"}}</script>
    <div id="app"></div>
    <script type="module">
      import { h, render } from 'preact';
      import { useState, useEffect, useMemo } from 'preact/hooks';
      import htm from 'htm';
      const html = htm.bind(h);
      function Counter() {
        const [n, setN] = useState(0);
        const doubled = useMemo(() => n * 2, [n]);
        useEffect(() => { document.title = 'count ' + n; }, [n]);
        return html\`<button id="b" style=\${{ padding: '4px', minWidth: 0 }} onClick=\${() => setN(n + 1)}>\${n}/\${doubled}</button>\`;
      }
      render(html\`<\${Counter} />\`, document.getElementById('app'));
      window.rendered = true;
    </script>` });
  const page = await browser.newPage();
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  await page.goto(`${site.url}/hit-stay/__vendor-test.html`);
  await page.waitForFunction(() => window.rendered);
  assert.equal(await page.textContent('#b'), '0/0');
  await page.click('#b'); await page.click('#b');
  await page.waitForFunction(() => document.title === 'count 2');
  assert.equal(await page.textContent('#b'), '2/4');
  assert.equal(await page.$eval('#b', (b) => b.style.padding), '4px');
  assert.deepEqual(errors, []);
  await page.close();
});

test('peerjs.min.js via a script tag defines window.Peer (and window.peerjs.Peer)', async () => {
  overrides.set('/hit-stay/__peer-test.html', { body: '<!doctype html><script src="./js/vendor/peerjs.min.js"></script>' });
  const page = await browser.newPage();
  await page.goto(`${site.url}/hit-stay/__peer-test.html`);
  const r = await page.evaluate(() => ({
    peer: typeof window.Peer,
    same: window.peerjs?.Peer === window.Peer,
    methods: ['connect', 'destroy', 'reconnect', 'on'].every((m) => typeof window.Peer.prototype[m] === 'function'),
    util: typeof window.peerjs?.util?.supports,
  }));
  assert.deepEqual(r, { peer: 'function', same: true, methods: true, util: 'object' });
  await page.close();
});

test('qrcode.mjs default export makes an SVG tag and an img tag', async () => {
  overrides.set('/hit-stay/__qr-test.html', { body: `<!doctype html><div id="q"></div><script type="module">
    import qrcode from './js/vendor/qrcode.mjs';
    const qr = qrcode(0, 'M');
    qr.addData('https://andrewjsohn.com/hit-stay/#join=K7QX2M');
    qr.make();
    document.getElementById('q').innerHTML = qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true });
    window.out = { svg: qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true }), img: qr.createImgTag(4, 0), modules: qr.getModuleCount() };
  </script>` });
  const page = await browser.newPage();
  await page.goto(`${site.url}/hit-stay/__qr-test.html`);
  const out = await page.waitForFunction(() => window.out).then((h) => h.jsonValue());
  assert.match(out.svg, /^<svg[^>]*viewBox="0 0 \d+ \d+"/);
  assert.match(out.img, /^<img src="data:image\/gif;base64,/);
  assert.ok(out.modules >= 25, `module count ${out.modules}`);
  const box = await page.locator('#q svg').boundingBox();
  assert.ok(box.width > 0 && box.height > 0);
  await page.close();
});

// ---------- fonts ----------

const FACES = [['Cinzel', 600], ['Cinzel', 700], ['Cinzel', 900], ['Inter', 400], ['Inter', 500], ['Inter', 600], ['Inter', 700], ['Inter', 800]];

test('fonts.css declares every face with font-display: swap, and the files exist', () => {
  const css = read('hit-stay/css/fonts.css');
  const faces = [...css.matchAll(/@font-face\s*{([^}]*)}/g)].map((m) => m[1]);
  assert.equal(faces.length, FACES.length);
  for (const [family, weight] of FACES) {
    const f = faces.find((b) => b.includes(`'${family}'`) && new RegExp(`font-weight:\\s*${weight};`).test(b));
    assert.ok(f, `${family} ${weight}`);
    assert.match(f, /font-display:\s*swap/);
    const url = f.match(/url\('([^']+)'\)/)[1];
    const file = path.join(APP, 'css', url);
    assert.ok(fs.existsSync(file), url);
    assert.equal(fs.readFileSync(file).toString('latin1', 0, 4), 'wOF2', url);
  }
  for (const l of ['Cinzel-OFL.txt', 'Inter-OFL.txt']) assert.match(read(`hit-stay/licenses/${l}`), /SIL OPEN FONT LICENSE Version 1\.1/);
});

test('all eight faces load in Chromium', async () => {
  overrides.set('/hit-stay/__font-test.html', { body: `<!doctype html><link rel="stylesheet" href="./css/fonts.css">
    ${FACES.map(([f, w]) => `<p style="font-family:'${f}';font-weight:${w}">Hit, Stay − 7 × 3 … · • → ★ ✓ Ünïcödé</p>`).join('')}` });
  const page = await browser.newPage();
  await page.goto(`${site.url}/hit-stay/__font-test.html`);
  await page.evaluate(() => document.fonts.ready);
  const loaded = await page.evaluate(() => [...document.fonts].filter((f) => f.status === 'loaded').map((f) => `${f.family.replace(/"/g, '')} ${f.weight}`).sort());
  assert.deepEqual(loaded, FACES.map(([f, w]) => `${f} ${w}`).sort());
  await page.close();
});

// ---------- icons and manifest ----------

test('icon PNGs have the right sizes; apple-touch and maskable icons are opaque', () => {
  const expect = { 'icon-192.png': 192, 'icon-512.png': 512, 'maskable-512.png': 512, 'apple-touch-icon.png': 180, 'favicon-32.png': 32 };
  for (const [f, size] of Object.entries(expect)) {
    const info = pngInfo(path.join(APP, 'icons', f));
    assert.equal(info.width, size, f); assert.equal(info.height, size, f);
  }
  assert.equal(pngInfo(path.join(APP, 'icons/apple-touch-icon.png')).colorType, 2, 'apple-touch-icon is RGB without alpha');
  assert.equal(pngInfo(path.join(APP, 'icons/maskable-512.png')).colorType, 2, 'maskable icon is RGB without alpha');
  for (const f of ['icon.svg', 'maskable.svg']) assert.match(read(`hit-stay/icons/${f}`), /viewBox="0 0 108 108"/);
  assert.match(read('hit-stay/icons/favicon.svg'), /^<svg xmlns="http:\/\/www\.w3\.org\/2000\/svg"/);
});

test('manifest has the required fields and its icons exist', () => {
  const m = JSON.parse(read('hit-stay/manifest.webmanifest'));
  assert.equal(m.name, 'Hit, Stay'); assert.equal(m.short_name, 'Hit, Stay');
  assert.ok(m.description.length > 10);
  assert.equal(m.start_url, './'); assert.equal(m.scope, './');
  assert.equal(m.display, 'standalone'); assert.equal(m.orientation, 'portrait');
  assert.equal(m.background_color, '#07070B'); assert.equal(m.theme_color, '#07070B');
  assert.deepEqual(m.categories, ['games']);
  assert.ok(m.icons.some((i) => i.purpose === 'any' && i.sizes === '512x512'));
  assert.ok(m.icons.some((i) => i.purpose === 'maskable'));
  for (const i of m.icons) {
    const info = pngInfo(path.join(APP, i.src));
    assert.equal(`${info.width}x${info.height}`, i.sizes, i.src);
  }
});

// ---------- service worker ----------

async function swContext() {
  const ctx = await browser.newContext({ serviceWorkers: 'allow' });
  const page = await ctx.newPage();
  return { ctx, page };
}
const register = (page) => page.evaluate(async () => {
  const reg = await navigator.serviceWorker.register('./sw.js');
  await navigator.serviceWorker.ready;
  if (!navigator.serviceWorker.controller) await new Promise((r) => navigator.serviceWorker.addEventListener('controllerchange', r, { once: true }));
  return reg.scope;
});
const cacheState = (page) => page.evaluate(async () => {
  const names = await caches.keys();
  const urls = [];
  for (const n of names) for (const r of await (await caches.open(n)).keys()) urls.push(r.url);
  return { names, urls };
});

test('service worker precaches (tolerating a missing file), works offline, ignores cross-origin', async () => {
  overrides.set('/hit-stay/js/haptics.js', { status: 404, body: 'nope' }); // a precache entry that is not there yet
  const { ctx, page } = await swContext();
  try {
    await page.goto(`${site.url}/hit-stay/`);
    assert.equal(await register(page), `${site.url}/hit-stay/`);
    const swSrc = read('hit-stay/sw.js');
    const precache = [...swSrc.match(/const PRECACHE = \[([\s\S]*?)\];/)[1].matchAll(/'([^']+)'/g)].map((m) => m[1]);
    const { names, urls } = await cacheState(page);
    assert.deepEqual(names, [`hit-stay-v${SWV}`]);
    for (const p of precache) {
      const abs = new URL(p, `${site.url}/hit-stay/`).href;
      const exists = p === './' || (fs.existsSync(path.join(APP, p)) && p !== './js/haptics.js');
      assert.equal(urls.includes(abs), exists, `${p} cached=${urls.includes(abs)} exists=${exists}`);
    }
    assert.ok(!urls.some((u) => u.endsWith('/peerjs.min.js')), 'peerjs is not precached');

    // Cross-origin and out-of-scope requests pass through and are never stored.
    overrides.delete('/hit-stay/js/haptics.js');
    await page.evaluate(async (o) => { await (await fetch(o + '/broker')).text(); await (await fetch('/robots.txt')).text(); }, other.url);
    // Runtime caching of an in-scope request (stale-while-revalidate).
    await page.evaluate(async () => { await (await fetch('./licenses/Inter-OFL.txt')).text(); });
    await page.waitForTimeout(300);
    let state = await cacheState(page);
    assert.ok(!state.urls.some((u) => u.startsWith(other.url)), 'nothing from another origin');
    assert.ok(!state.urls.some((u) => u.endsWith('/robots.txt')), 'nothing outside the scope');
    assert.ok(state.urls.includes(`${site.url}/hit-stay/licenses/Inter-OFL.txt`), 'runtime cache');

    // Offline: navigations fall back to the cached shell, subresources come from the cache.
    await ctx.setOffline(true);
    for (const p of ['/hit-stay/', '/hit-stay/?utm=x', '/hit-stay/#join=K7QX2M', '/hit-stay/index.html']) {
      const res = await page.goto(`${site.url}${p}`);
      assert.ok(res.ok(), p);
      assert.equal(await page.title(), 'Hit, Stay', p);
    }
    assert.equal(await page.evaluate(async () => (await fetch('./css/fonts.css')).status), 200);
    assert.equal(await page.evaluate(async () => (await fetch('./licenses/Inter-OFL.txt')).status), 200);
    await ctx.setOffline(false);
  } finally {
    overrides.delete('/hit-stay/js/haptics.js');
    await ctx.close();
  }
});

test('the app shell boots offline from the service worker cache', async () => {
  const { ctx, page } = await swContext();
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  try {
    await page.goto(`${site.url}/hit-stay/`);
    await register(page);
    await ctx.setOffline(true);
    await page.reload();
    await page.waitForFunction(() => document.getElementById('app')?.children.length > 0, null, { timeout: 5000 });
    assert.ok(await page.evaluate(() => document.fonts.check("700 20px 'Cinzel'")));
    assert.deepEqual(errors, []);
  } finally { await ctx.close(); }
});

test('a new service worker version waits, then takes over on a skipWaiting message', async () => {
  const { ctx, page } = await swContext();
  try {
    await page.goto(`${site.url}/hit-stay/`);
    await register(page);
    overrides.set('/hit-stay/sw.js', { type: 'text/javascript', body: read('hit-stay/sw.js').replace(`const VERSION = '${SWV}';`, `const VERSION = '${SWV}b';`) });
    const before = await page.evaluate(async () => {
      const reg = await navigator.serviceWorker.getRegistration();
      await reg.update();
      const sw = reg.installing || reg.waiting;
      if (sw && sw.state !== 'installed') await new Promise((r) => sw.addEventListener('statechange', () => sw.state === 'installed' && r()));
      return { waiting: !!reg.waiting, keys: await caches.keys() };
    });
    assert.equal(before.waiting, true);
    assert.deepEqual(before.keys.sort(), [`hit-stay-v${SWV}`, `hit-stay-v${SWV}b`].sort());
    const after = await page.evaluate(async () => {
      const reg = await navigator.serviceWorker.getRegistration();
      const changed = new Promise((r) => navigator.serviceWorker.addEventListener('controllerchange', r, { once: true }));
      reg.waiting.postMessage({ type: 'skipWaiting' });
      await changed;
      // The old cache is deleted in the activate handler, which runs just after controllerchange.
      for (let i = 0; i < 50 && (await caches.keys()).length > 1; i++) await new Promise((r) => setTimeout(r, 100));
      return caches.keys();
    });
    assert.deepEqual(after, [`hit-stay-v${SWV}b`]);
  } finally {
    overrides.delete('/hit-stay/sw.js');
    await ctx.close();
  }
});

// ---------- site root ----------

test('CNAME, .nojekyll and robots.txt', () => {
  assert.equal(read('CNAME'), 'andrewjsohn.com');
  assert.equal(read('.nojekyll'), '');
  assert.match(read('robots.txt'), /^User-agent: \*\nAllow: \/\n$/);
});

test('landing page and 404: meta tags, links, and every local asset resolves', async () => {
  const index = read('index.html');
  assert.match(index, /<title>Games · andrewjsohn\.com<\/title>/);
  for (const re of [/name="viewport"[^>]*width=device-width/, /name="theme-color" content="#07070B"/, /name="description"/, /property="og:title"/, /property="og:description"/, /rel="icon"/, /href="\/hit-stay\/"/, /href="\/hit-stay\/css\/fonts\.css"/]) {
    assert.match(index, re);
  }
  assert.match(index, /A card game of nerve from The Devil’s Plan\. Play on one phone or on everyone’s phones\./);
  const notFound = read('404.html');
  assert.match(notFound, /href="\/"/);
  for (const html of [index, notFound]) {
    for (const [, ref] of html.matchAll(/(?:href|src)="(\/[^"]*)"/g)) {
      const file = path.join(ROOT, ref.endsWith('/') ? ref + 'index.html' : ref);
      assert.ok(fs.existsSync(file), ref);
    }
  }
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  const bad = [];
  page.on('response', (r) => { if (r.status() >= 400) bad.push(`${r.status()} ${r.url()}`); });
  page.on('pageerror', (e) => bad.push(e.message));
  await page.goto(`${site.url}/`, { waitUntil: 'networkidle' });
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
  // The title link's ::after covers the card, so a tap anywhere on it (here: the Play pill) follows the link.
  const box = await page.locator('.play').boundingBox();
  await Promise.all([page.waitForURL('**/hit-stay/'), page.mouse.click(box.x + box.width / 2, box.y + box.height / 2)]);
  const res = await page.goto(`${site.url}/no/such/page`);
  assert.equal(res.status(), 404);
  assert.match(await page.title(), /not found/i);
  await Promise.all([page.waitForURL(`${site.url}/`), page.getByText('Back to games').click()]);
  assert.deepEqual(bad.filter((b) => !b.includes('/no/such/page')), []);
  await page.close();
});
