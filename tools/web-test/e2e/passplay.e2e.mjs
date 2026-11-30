// Plays pass-and-play games in phone-sized Chromium, screenshotting each kind of screen.
// Usage: node e2e/passplay.e2e.mjs [outDir]
import { chromium, devices } from './pw.mjs';
import fs from 'node:fs';
import { serve } from './serve.mjs';

const out = process.argv[2] ?? new URL('../shots/', import.meta.url).pathname;
fs.mkdirSync(out, { recursive: true });
const { server, url } = await serve();
const browser = await chromium.launch();
const errors = [];
let shots = 0;

async function run(deviceName, players, label) {
  const ctx = await browser.newContext({ ...devices[deviceName] });
  const page = await ctx.newPage();
  page.on('pageerror', (e) => errors.push(`${label}: ${e.message}`));
  page.on('console', (m) => { if (m.type() === 'error') errors.push(`${label} console: ${m.text()}`); });
  await page.goto(`${url}/hit-stay/`);
  await page.getByTestId('home').waitFor();
  const seen = new Set();
  const snap = async (name) => {
    if (seen.has(name)) return;
    seen.add(name);
    await page.waitForTimeout(700);
    await page.screenshot({ path: `${out}/${label}-${String(++shots).padStart(2, '0')}-${name}.png` });
  };
  await snap('home');
  await page.getByTestId('play').click();
  await page.getByTestId('setup').waitFor();
  await page.getByTestId(`count_${players}`).click();
  // Short games: fewer chips and a quickly rising base bet.
  await page.getByTestId('chips_20').click();
  await page.getByTestId('every_5').click();
  await snap('setup');
  await page.getByTestId('start_game').click();

  const tap = async (id) => { await page.waitForTimeout(480); await page.getByTestId(id).click(); };
  let rounds = 0;
  for (let i = 0; i < 4000; i++) {
    const screen = await page.locator('section.screen').last().getAttribute('data-testid');
    if (screen === 'over') { await snap('over'); break; }
    if (screen === 'intro') { await snap('intro'); await tap('roll'); }
    else if (screen === 'rolled') { await page.getByTestId('deal').waitFor({ state: 'visible' }); await page.waitForSelector('[data-testid=deal]:not([disabled])'); await snap('rolled'); await tap('deal'); }
    else if (screen === 'pass') { await snap('pass'); await tap('ready'); }
    else if (screen === 'choose') { await tap(`card_${i % 3}`); await snap('choose'); await tap('show_card'); }
    else if (screen === 'result') { rounds++; await snap('result'); await tap('continue'); }
    else if (screen === 'table') {
      if (await page.getByTestId('start_betting').count()) { await page.waitForTimeout(1200); await snap('revealing'); await tap('start_betting'); continue; }
      if (await page.getByTestId('take_turn').count()) { await snap('handoff'); await tap('take_turn'); continue; }
      if (await page.getByTestId('action_panel').count() === 0) { await page.waitForTimeout(100); continue; }
      // Peek once, holding the panel.
      if (!seen.has('peek')) {
        const box = await page.getByTestId('peek').boundingBox();
        await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
        await page.mouse.down();
        await snap('peek');
        await page.mouse.up();
      }
      if (await page.getByTestId('hit').count()) {
        await snap('hits');
        await tap(i % 3 === 0 ? 'hit' : 'stay');
      } else {
        await snap('betting');
        if (i % 9 === 0) await tap('fold');
        else if (i % 4 === 0 && await page.getByTestId('raise').count()) {
          const max = page.getByRole('button', { name: 'Max' });
          if (await max.isEnabled()) await max.click();
          await tap('raise');
        } else if (await page.getByTestId('call').count()) await tap('call');
        else if (await page.getByTestId('raise').count()) await tap('raise');
        else await tap('fold');
      }
    } else {
      await page.waitForTimeout(100);
    }
  }
  const final = await page.locator('section.screen').last().getAttribute('data-testid');
  await ctx.close();
  return { label, rounds, final };
}

try {
  const results = [];
  results.push(await run('Pixel 7', 3, 'pixel7-3p'));
  results.push(await run('iPhone SE', 6, 'iphoneSE-6p'));
  console.log(JSON.stringify({ results, errors, shots }, null, 2));
  if (errors.length || results.some((r) => r.final !== 'over')) process.exitCode = 1;
} finally {
  await browser.close();
  server.close();
}
