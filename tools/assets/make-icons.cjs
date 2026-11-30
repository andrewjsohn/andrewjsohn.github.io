// Converts the Android adaptive icon (ic_launcher_background.xml + ic_launcher_foreground.xml)
// into SVGs and renders the PNG sizes with Chromium.
// Usage: node make-icons.cjs <hit-stay/icons dir>
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');

const OUT = path.resolve(process.argv[2]);

// Layers, transcribed from the vector drawables (108x108 dp viewport).
const DEFS = `<defs>
    <radialGradient id="bg" gradientUnits="userSpaceOnUse" cx="54" cy="38" r="80">
      <stop offset="0" stop-color="#3A0E1A"/>
      <stop offset=".55" stop-color="#17090F"/>
      <stop offset="1" stop-color="#07070B"/>
    </radialGradient>
    <linearGradient id="card" gradientUnits="userSpaceOnUse" x1="46" y1="28" x2="46" y2="76">
      <stop offset="0" stop-color="#FFFDF8"/>
      <stop offset="1" stop-color="#EFE7D6"/>
    </linearGradient>
  </defs>`;
const BACKGROUND = `<path fill="url(#bg)" d="M0,0h108v108h-108z"/>`;
const FOREGROUND = `<g transform="rotate(-11 48 58)">
      <path fill="url(#card)" d="M33,28h26a4,4 0 0 1 4,4v40a4,4 0 0 1-4,4h-26a4,4 0 0 1-4-4v-40a4,4 0 0 1 4-4z"/>
      <path fill="none" stroke="#16151C" stroke-opacity=".2" stroke-width=".8" d="M35.5,30.5h21a2,2 0 0 1 2,2v35a2,2 0 0 1-2,2h-21a2,2 0 0 1-2-2v-35a2,2 0 0 1 2-2z"/>
      <path fill="none" stroke="#16151C" stroke-width="5" stroke-linecap="round" stroke-linejoin="round" d="M38.5,40L53.5,40L44,63"/>
    </g>
    <path fill="#E23A50" d="M68,44L50,66L68,70Z"/>
    <path fill="#B81E33" d="M68,44L86,66L68,70Z"/>
    <path fill="#8E1428" d="M50,66L68,88L68,70Z"/>
    <path fill="#6A0B1C" d="M86,66L68,88L68,70Z"/>
    <path fill="none" stroke="#E7C677" stroke-width="1.6" d="M68,44L86,66L68,88L50,66Z"/>
    <path fill="none" stroke="#E7C677" stroke-opacity=".4" stroke-width=".7" d="M68,44L68,70M50,66L68,70L86,66M68,70L68,88"/>`;

// The foreground's bounding box is about 24.3..87.0 x 26.4..89.3 (centre 55.7, 57.8) and its
// smallest enclosing circle has radius 36.1 around (52.1, 56.9).
const svg = (viewBox, body) =>
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${viewBox}">\n  ${DEFS}\n  ${body}\n</svg>\n`;

// Master: the adaptive icon's full 108x108 canvas, background and foreground composed.
const master = svg('0 0 108 108', `${BACKGROUND}\n  <g>\n    ${FOREGROUND}\n  </g>`);

// Maskable: full-bleed background; the foreground is centred on its enclosing circle and scaled
// to a radius of 39.7 (37% of the canvas), inside the 40% safe zone.
const maskable = svg('0 0 108 108',
  `${BACKGROUND}\n  <g transform="translate(54 54) scale(1.1) translate(-52.1 -56.9)">\n    ${FOREGROUND}\n  </g>`);

// "any" purpose: a square crop centred on the foreground, as a rounded tile. The favicon crops
// tighter so the card and die stay legible at 16-32 px.
const crop = (size) => [55.7 - size / 2, 57.8 - size / 2, size, size].map((n) => +n.toFixed(2));
const tile = (size, radius) => {
  const [x, y, w, h] = crop(size);
  return svg(`${x} ${y} ${w} ${h}`,
    `<clipPath id="tile"><rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${radius}"/></clipPath>\n  <g clip-path="url(#tile)">\n    ${BACKGROUND}\n    ${FOREGROUND}\n  </g>`);
};
const anyIcon = tile(84, 19);
const favicon = tile(78, 15);
// Apple touch icon: the "any" framing as an opaque square (iOS rounds the corners itself).
const appleTouch = svg(crop(84).join(' '), `${BACKGROUND}\n  ${FOREGROUND}`);

fs.mkdirSync(OUT, { recursive: true });
fs.writeFileSync(path.join(OUT, 'icon.svg'), master);
fs.writeFileSync(path.join(OUT, 'maskable.svg'), maskable);
fs.writeFileSync(path.join(OUT, 'favicon.svg'), favicon);

const RENDERS = [
  ['icon-192.png', anyIcon, 192, true],
  ['icon-512.png', anyIcon, 512, true],
  ['maskable-512.png', maskable, 512, false],
  ['apple-touch-icon.png', appleTouch, 180, false],
  ['favicon-32.png', favicon, 32, true],
];

(async () => {
  const browser = await chromium.launch();
  for (const [name, source, size, transparent] of RENDERS) {
    const page = await browser.newPage({ viewport: { width: size, height: size }, deviceScaleFactor: 1 });
    const src = 'data:image/svg+xml;base64,' + Buffer.from(source).toString('base64');
    await page.setContent(`<!doctype html><style>html,body{margin:0;background:${transparent ? 'transparent' : '#07070B'}}img{display:block;width:${size}px;height:${size}px}</style><img src="${src}">`);
    await page.waitForFunction(() => document.querySelector('img').complete);
    await page.screenshot({ path: path.join(OUT, name), omitBackground: transparent });
    await page.close();
    console.log('wrote', name, size);
  }
  await browser.close();
})();
