// Three phones play online through a local PeerJS server (real WebRTC data channels between
// browser contexts), including a phone that drops out and comes back.
// Usage: node e2e/online.e2e.mjs [outDir]
import fs from 'node:fs';
import { PeerServer } from 'peer';
import { chromium, devices } from './pw.mjs';
import { serve } from './serve.mjs';

const out = process.argv[2] ?? new URL('../shots/', import.meta.url).pathname;
fs.mkdirSync(out, { recursive: true });
const PEER_PORT = 9000 + Math.floor(Math.random() * 500);
const peerServer = PeerServer({ port: PEER_PORT, host: '127.0.0.1', path: '/' });
const { server, url } = await serve();
const browser = await chromium.launch();
const errors = [];
const shot = async (page, name) => { await page.waitForTimeout(600); await page.screenshot({ path: `${out}/online-${name}.png` }); };

async function phone(label, device) {
  const ctx = await browser.newContext({ ...devices[device] });
  const page = await ctx.newPage();
  page.on('pageerror', (e) => errors.push(`${label}: ${e.message}`));
  page.on('console', (m) => { if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) errors.push(`${label} console: ${m.text()}`); });
  return { label, ctx, page };
}

const screenOf = (page) => page.locator('section.screen').last().getAttribute('data-testid').catch(() => null);
const isVisible = async (page, id) => (await page.getByTestId(id).count()) > 0;
/** Taps a control; if the screen moved on meanwhile (a race with the host), records what it shows instead. */
const missed = [];
const tap = async (page, id, label = '?') => {
  await page.waitForTimeout(480);
  try {
    await page.getByTestId(id).click({ timeout: 5000 });
  } catch (e) {
    if (e.name !== 'TimeoutError') throw e;
    const state = await page.evaluate(() => ({
      screen: [...document.querySelectorAll('section.screen')].map((s) => s.dataset.testid),
      testids: [...document.querySelectorAll('[data-testid]')].map((x) => x.dataset.testid).filter((t) => !/^seat_|^result_/.test(t)),
      header: document.querySelector('.table-header')?.innerText.replace(/\s+/g, ' ').slice(0, 80),
    })).catch(() => null);
    missed.push({ label, id, state });
    console.log('missed tap', label, id, JSON.stringify(state));
  }
};

try {
  const base = `${url}/hit-stay/?peer=127.0.0.1:${PEER_PORT}`;
  const host = await phone('host', 'Pixel 7');
  await host.page.goto(base);
  await host.page.getByTestId('play_online').click();
  await host.page.getByTestId('net_name').fill('Mina');
  await shot(host.page, '01-net-home');
  await host.page.getByTestId('host').click();
  await host.page.getByTestId('lobby').waitFor({ timeout: 20000 });
  await host.page.waitForFunction(() => /^[A-Z0-9]{6}$/.test(document.querySelector('[data-testid=code]')?.textContent.trim() ?? ''), null, { timeout: 20000 });
  const code = (await host.page.getByTestId('code').textContent()).trim();
  console.log('table code', code);

  const guests = [await phone('jae', 'iPhone 13'), await phone('olivia', 'Galaxy S9+')];
  for (const [i, g] of guests.entries()) {
    await g.page.goto(`${base}#join=${code}`);
    await g.page.getByTestId('join_screen').waitFor();
    await g.page.getByTestId('net_name').fill(['Jae', 'Olivia'][i]);
    if (i === 0) await shot(g.page, '02-join');
    await g.page.getByTestId('join_with_code').click();
    await g.page.getByTestId('lobby').waitFor({ timeout: 20000 });
  }
  await host.page.waitForFunction(() => /players · 3/i.test(document.body.innerText), null, { timeout: 15000 });
  await shot(host.page, '03-lobby-host');
  await shot(guests[0].page, '04-lobby-guest');
  // Short games: fewer chips and a quickly rising base bet.
  await host.page.getByTestId('net_chips_20').click();
  await host.page.getByTestId('net_every_5').click();
  await tap(host.page, 'start_game', 'host');

  const phones = [host, ...guests];
  globalThis.__phones = phones;
  const shotOnce = new Set();
  const maybeShot = async (p, name) => { const k = `${p.label}-${name}`; if (shotOnce.has(name)) return; shotOnce.add(name); await shot(p.page, `${String(shotOnce.size + 4).padStart(2, '0')}-${k}`); };
  let dropped = false;
  let over = false;
  let steps = 0;
  while (!over && steps++ < 3000) {
    let acted = false;
    for (const p of phones) {
      // Don't read a screen while this phone's last move is still on its way to the host.
      await p.page.waitForFunction(() => document.documentElement.dataset.pending !== '1', null, { timeout: 5000 }).catch(() => {});
      const s = await screenOf(p.page);
      if (s === 'over') { over = true; await maybeShot(p, 'over'); break; }
      if (p === host && s === 'intro' && await isVisible(p.page, 'roll')) { await maybeShot(p, 'intro'); await tap(p.page, 'roll'); acted = true; }
      else if (p !== host && s === 'intro') await maybeShot(p, 'intro-guest');
      else if (p === host && s === 'rolled' && await isVisible(p.page, 'deal')) {
        await p.page.waitForSelector('[data-testid=deal]:not([disabled])', { timeout: 5000 });
        await tap(p.page, 'deal'); acted = true;
      } else if (s === 'choose') {
        await tap(p.page, `card_${steps % 3}`, p.label); await maybeShot(p, 'choose'); await tap(p.page, 'show_card', p.label); acted = true;
      } else if (s === 'choosing_wait') await maybeShot(p, 'choosing-wait');
      else if (s === 'table') {
        if (await isVisible(p.page, 'waiting_panel')) { await maybeShot(p, 'table-waiting'); continue; }
        if (!(await isVisible(p.page, 'action_panel'))) continue;
        // One guest drops out mid-game (closes the tab) and comes back on the same phone.
        if (!dropped && p === guests[1]) {
          dropped = true;
          await p.page.close();
          await host.page.waitForFunction(() => /offline/i.test(document.body.innerText), null, { timeout: 40000 });
          await maybeShot(host, 'guest-offline');
          p.page = await p.ctx.newPage();
          p.page.on('pageerror', (e) => errors.push(`${p.label}: ${e.message}`));
          await p.page.goto(base);
          await p.page.waitForFunction(() => !!document.querySelector('[data-testid=table],[data-testid=result],[data-testid=choosing_wait],[data-testid=choose]'), null, { timeout: 40000 });
          console.log('olivia rejoined');
          acted = true;
          continue;
        }
        if (await isVisible(p.page, 'hit')) { await maybeShot(p, 'hits'); await tap(p.page, steps % 3 === 0 ? 'hit' : 'stay', p.label); }
        else {
          await maybeShot(p, 'betting');
          if (await isVisible(p.page, 'call')) await tap(p.page, 'call', p.label);
          else if (await isVisible(p.page, 'raise')) await tap(p.page, 'raise', p.label);
          else await tap(p.page, 'fold', p.label);
        }
        acted = true;
      } else if (p === host && s === 'result' && await isVisible(p.page, 'continue')) { await maybeShot(p, 'result'); await tap(p.page, 'continue'); acted = true; }
      else if (p !== host && s === 'result') await maybeShot(p, 'result-guest');
    }
    if (!acted) await host.page.waitForTimeout(150);
  }
  console.log(JSON.stringify({ code, over, dropped, steps, missedTaps: missed.length, errors }, null, 2));
  if (!over || errors.length || missed.length > 3) process.exitCode = 1;
} catch (e) {
  console.error('FAILED', e);
  for (const p of globalThis.__phones ?? []) {
    try { await p.page.screenshot({ path: `${out}/online-FAIL-${p.label}.png` }); } catch { /* page gone */ }
  }
  console.log(JSON.stringify({ errors }, null, 2));
  process.exitCode = 1;
} finally {
  await browser.close();
  server.close();
  peerServer.close?.();
  setTimeout(() => process.exit(), 500);
}
