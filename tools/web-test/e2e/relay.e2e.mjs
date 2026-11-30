// Relay-only end-to-end test: every phone is forced to connect through a TURN relay (?relay=1), so
// it can only pass if the relay path works. Uses a local coturn with time-limited (HMAC)
// credentials, handed out by a mock of the credential Worker in Cloudflare's response shape.
//
// Table A: relay over UDP/TCP/TLS. Guests join by code and by the host's QR code; the host then
//   goes to the background (hidden, its JavaScript stopped as Android Chrome does, until the
//   matchmaking server drops its registration) while another guest tries to join by link. That
//   guest is told it's waiting for the table; the seated guests stay connected. After the host
//   comes back it re-checks its table and shows "ready" again, that guest and one more (by code)
//   get in, and one round is played to its result.
// Table B: relay over TLS on port 443 only (the path that survives strict networks).
// Table C: the relay's hostnames don't resolve (as with the old PeerJS relay): joining must stop
//   at "Connecting the two phones", not hang or blame the wrong step.
// Then the in-app connection check runs against the local relay.
//
// Needs coturn (turnserver), and root for TLS on port 443 (TURN_TLS_PORT=5349 to run without; the
// connection check's "TLS on 443" line is then expected to be skipped).
// Usage: node e2e/relay.e2e.mjs [outDir]
import { spawn, execFileSync } from 'node:child_process';
import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { PeerServer } from 'peer';
import jsQR from 'jsqr';
import { PNG } from 'pngjs';
import { chromium, devices } from './pw.mjs';
import { serve } from './serve.mjs';

const out = process.argv[2] ?? new URL('../shots/relay/', import.meta.url).pathname;
fs.mkdirSync(out, { recursive: true });
const checks = [];
const check = (ok, what) => {
  checks.push({ ok: !!ok, what });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${what}`);
  if (!ok) throw new Error(`check failed: ${what}`);
};

// ---------------------------------------------------------------- local relay (coturn)

const SECRET = crypto.randomBytes(16).toString('hex');
const TLS_PORT = Number(process.env.TURN_TLS_PORT ?? 443);
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'hs-turn-'));
execFileSync('openssl', ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-keyout', `${tmp}/key.pem`, '-out', `${tmp}/cert.pem`, '-days', '1', '-subj', '/CN=localhost'], { stdio: 'ignore' });
const turn = spawn('turnserver', [
  '-n', '--listening-ip=127.0.0.1', '--relay-ip=127.0.0.1', '--listening-port=3478', `--tls-listening-port=${TLS_PORT}`,
  `--cert=${tmp}/cert.pem`, `--pkey=${tmp}/key.pem`, '--use-auth-secret', `--static-auth-secret=${SECRET}`,
  '--realm=hitstay.test', '--allow-loopback-peers', '--no-cli', '--log-file=stdout', '--simple-log', '--min-port=49300', '--max-port=49400',
], { stdio: ['ignore', 'pipe', 'pipe'] });
let turnLog = '';
turn.stdout.on('data', (d) => { turnLog += d; });
turn.stderr.on('data', (d) => { turnLog += d; });

/** Short-lived TURN credentials (coturn's REST scheme, like Cloudflare's). */
function credentials(ttl = 3600) {
  const username = `${Math.floor(Date.now() / 1000) + ttl}:hitstay`;
  return { username, credential: crypto.createHmac('sha1', SECRET).update(username).digest('base64') };
}

const RESPONSES = {
  // Every transport, plus a port-53 URL the app must drop (browsers block it).
  '/ice': () => [
    { urls: ['stun:127.0.0.1:3478', 'stun:127.0.0.1:53'] },
    { urls: ['turn:127.0.0.1:3478?transport=udp', 'turn:127.0.0.1:3478?transport=tcp', `turns:127.0.0.1:${TLS_PORT}?transport=tcp`, 'turn:127.0.0.1:53?transport=udp'], ...credentials() },
  ],
  '/ice-tls': () => [{ urls: [`turns:127.0.0.1:${TLS_PORT}?transport=tcp`], ...credentials() }],
  // Relay hostnames that don't resolve, like eu-0/us-0.turn.peerjs.com today.
  '/ice-broken': () => [{ urls: ['turn:turn.invalid:3478?transport=udp', 'turns:turn.invalid:443?transport=tcp'], ...credentials() }],
};
const iceRequests = [];
const iceServer = http.createServer((req, res) => {
  const p = new URL(req.url, 'http://x').pathname;
  iceRequests.push(p);
  const make = RESPONSES[p];
  res.setHeader('Access-Control-Allow-Origin', req.headers.origin ?? '*');
  res.setHeader('Cache-Control', 'no-store');
  if (!make) return res.writeHead(404).end();
  res.writeHead(200, { 'content-type': 'application/json' }).end(JSON.stringify({ iceServers: make(), ttl: 3600, expiresAt: Date.now() + 3600_000 }));
});
await new Promise((r) => iceServer.listen(0, '127.0.0.1', r));
const ICE = `http://127.0.0.1:${iceServer.address().port}`;

const PEER_PORT = 9600 + Math.floor(Math.random() * 300);
// A short keep-alive timeout: a host whose JavaScript is stopped (backgrounded) is dropped quickly,
// as the public server eventually does.
const ALIVE_TIMEOUT_MS = 8000;
// Offers to a table that isn't registered are answered "unavailable" after this long.
const EXPIRE_TIMEOUT_MS = 2000;
const peerServer = PeerServer({ port: PEER_PORT, host: '127.0.0.1', path: '/', alive_timeout: ALIVE_TIMEOUT_MS, expire_timeout: EXPIRE_TIMEOUT_MS });
const dropped = [];
peerServer.on('disconnect', (client) => dropped.push(client.getId()));
const { server, url } = await serve();
await new Promise((r) => setTimeout(r, 800));
// Chrome checks TURN-over-TLS certificates; the local relay's is self-signed.
const browser = await chromium.launch({ args: ['--ignore-certificate-errors'] });
const errors = [];
const pageFor = (ice) => `${url}/hit-stay/?peer=127.0.0.1:${PEER_PORT}&ice=${encodeURIComponent(ICE + ice)}&relay=1`;

async function phone(label, device) {
  const ctx = await browser.newContext({ ...devices[device] });
  // Lets the test hide and show the page (headless pages are always visible).
  await ctx.addInitScript(() => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => window.__hsVisibility ?? 'visible' });
    Object.defineProperty(document, 'hidden', { configurable: true, get: () => (window.__hsVisibility ?? 'visible') === 'hidden' });
  });
  const page = await ctx.newPage();
  page.on('pageerror', (e) => errors.push(`${label}: ${e.message}`));
  page.on('console', (m) => { if (m.type() === 'error' && !/Failed to load resource|ERR_NAME_NOT_RESOLVED|turn\.invalid/.test(m.text())) errors.push(`${label} console: ${m.text()}`); });
  return { label, ctx, page };
}
const shot = (p, name) => p.page.screenshot({ path: `${out}/${name}.png` });
const data = (p, key) => p.page.evaluate((k) => document.documentElement.dataset[k] ?? '', key);
const screenOf = (page) => page.locator('section.screen').last().getAttribute('data-testid').catch(() => null);
const waitScreen = (p, id, timeout = 30000) => p.page.getByTestId(id).waitFor({ timeout });
const tap = async (p, id) => { await p.page.waitForTimeout(480); await p.page.getByTestId(id).click({ timeout: 8000 }); };

async function hostTable(label, ice, name) {
  const h = await phone(label, 'Pixel 7');
  await h.page.goto(pageFor(ice));
  await h.page.getByTestId('play_online').click();
  await h.page.getByTestId('net_name').fill(name);
  await h.page.getByTestId('host').click();
  await waitScreen(h, 'lobby');
  await h.page.waitForFunction(() => /^[A-Z0-9]{6}$/.test(document.querySelector('[data-testid=code]')?.textContent.trim() ?? ''), null, { timeout: 20000 });
  h.code = (await h.page.getByTestId('code').textContent()).trim();
  return h;
}

async function joinByCode(label, device, ice, code, name) {
  const g = await phone(label, device);
  await g.page.goto(pageFor(ice));
  await g.page.getByTestId('play_online').click();
  await g.page.getByTestId('net_name').fill(name);
  await g.page.getByTestId('join').click();
  await g.page.getByTestId('join_code').fill(code);
  await g.page.getByTestId('join_with_code').click();
  return g;
}

async function joinByLink(label, device, link, name, { go = true } = {}) {
  const g = await phone(label, device);
  await g.page.goto(link);
  await waitScreen(g, 'join_screen');
  await g.page.getByTestId('net_name').fill(name);
  if (go) await g.page.getByTestId('join_with_code').click();
  return g;
}

/** Records every change of the host's "ready" badge, with the time it happened. */
const watchReady = (h) => h.page.evaluate(() => {
  window.__readyLog = [];
  let last = null;
  const note = () => {
    const v = document.querySelector('[data-testid=host_ready]')?.getAttribute('data-ready') ?? null;
    if (v !== last) window.__readyLog.push([v, Date.now()]);
    last = v;
  };
  note();
  new MutationObserver(note).observe(document.documentElement, { subtree: true, childList: true, attributes: true });
});

/** Records whether a seated guest ever lost the table (the "Reconnecting to the table" banner). */
const watchDrops = (g) => g.page.evaluate(() => {
  window.__sawReconnect = false;
  const note = () => {
    if (/Reconnecting to the table/i.test(document.querySelector('.banner')?.textContent ?? '')) window.__sawReconnect = true;
  };
  new MutationObserver(note).observe(document.documentElement, { subtree: true, childList: true, characterData: true });
});

/** Records the smallest player count the host's lobby shows. */
const watchPlayers = (h) => h.page.evaluate(() => {
  window.__minPlayers = Infinity;
  const note = () => {
    const m = /players · (\d+)/i.exec(document.body.innerText);
    if (m) window.__minPlayers = Math.min(window.__minPlayers, Number(m[1]));
  };
  note();
  new MutationObserver(note).observe(document.documentElement, { subtree: true, childList: true, characterData: true });
});

/** Reads the link encoded in the host's QR code, from a screenshot. */
async function scanQr(h) {
  const box = await h.page.locator('.qr').boundingBox();
  const buf = await h.page.screenshot({ clip: box });
  const png = PNG.sync.read(buf);
  const code = jsQR(new Uint8ClampedArray(png.data), png.width, png.height);
  return code?.data ?? null;
}

async function expectRelayed(g, table, protocol = null) {
  await waitScreen(g, 'lobby');
  const kind = await data(g, 'netPath');
  check(kind === 'relay', `${g.label} joined ${table} through the relay (selected path: ${kind || 'none'})`);
  if (protocol) {
    const proto = await data(g, 'netPathProtocol');
    check(proto === protocol, `${g.label}'s relay path uses ${protocol} (got ${proto || 'none'})`);
  }
}

const playersOnHost = (h) => h.page.locator('[data-testid=lobby] .panel').filter({ hasText: '(you)' }).first().locator('.row').count();

let ok = false;
try {
  // ------------------------------------------------------------ Table A
  const host = await hostTable('host', '/ice', 'Mina');
  await h_ready(host, true, 'Table A host shows "Ready for players to join"');
  await shot(host, 'a1-host-lobby-ready');

  const jae = await joinByCode('jae', 'iPhone 13', '/ice', host.code, 'Jae');
  await expectRelayed(jae, 'table A by code');
  await shot(jae, 'a2-guest-lobby-relay');

  const link = await scanQr(host);
  check(link && link.endsWith(`#join=${host.code}`) && link.includes('relay=1'), `the host's QR code holds the join link (${link})`);
  const olivia = await joinByLink('olivia', 'Galaxy S9+', link, 'Olivia');
  await expectRelayed(olivia, 'table A by QR code');

  await host.page.waitForFunction(() => /players · 3/i.test(document.body.innerText), null, { timeout: 15000 });
  check(true, 'host sees both guests (3 players)');
  check(iceRequests.includes('/ice'), 'credentials came from the credential endpoint');

  // Background the host: the page is hidden and its JavaScript stops (Android Chrome freezes
  // background tabs), so it stops answering and the matchmaking server drops its registration.
  // A guest tries to join meanwhile. The pause is kept well under the 20 s after which phones
  // treat a silent table as gone, so the seated guests must not notice anything.
  const theo = await joinByLink('theo', 'iPhone 13', link, 'Theo', { go: false });
  await watchReady(host);
  await watchPlayers(host);
  for (const g of [jae, olivia]) await watchDrops(g);
  const hostId = `hs1-${host.code}`;
  await host.page.evaluate(() => {
    window.__hsVisibility = 'hidden';
    document.dispatchEvent(new Event('visibilitychange'));
  });
  const cdp = await host.ctx.newCDPSession(host.page);
  await cdp.send('Debugger.enable');
  await cdp.send('Debugger.pause');
  const pausedAt = Date.now();
  for (let i = 0; i < 200 && !dropped.includes(hostId); i++) await new Promise((r) => setTimeout(r, 100));
  check(dropped.includes(hostId), `the matchmaking server dropped the backgrounded host (after ${Date.now() - pausedAt} ms)`);
  await theo.page.getByTestId('join_with_code').click();
  await waitScreen(theo, 'join_progress_screen');
  await shot(theo, 'a3-guest-joining-host-away');
  await theo.page.waitForSelector('[data-testid=stage_lookup][data-state=failed]', { timeout: 15000 });
  await theo.page.waitForFunction(() => /Waiting for the table/i.test(document.body.innerText), null, { timeout: 15000 });
  check((await screenOf(theo.page)) === 'join_progress_screen', 'while the host is away, the guest is told it is waiting for the table');
  await shot(theo, 'a4-guest-waiting-for-table');
  await cdp.send('Debugger.resume');
  await cdp.send('Debugger.disable');
  const awayMs = Date.now() - pausedAt;
  const shownAt = await host.page.evaluate(() => {
    window.__hsVisibility = 'visible';
    document.dispatchEvent(new Event('visibilitychange'));
    return Date.now();
  });
  // On resume the host re-registers, showing it isn't joinable until that's confirmed, then ready.
  await h_ready(host, true, 'the host is "Ready for players to join" again after resuming');
  const readyLog = await host.page.evaluate(() => window.__readyLog);
  const notReadyAt = readyLog.findIndex(([v, at]) => v === '0' && at >= shownAt - 2000);
  check(notReadyAt >= 0 && readyLog.slice(notReadyAt + 1).some(([v]) => v === '1'),
    `after resuming, the host re-checked its table: "not ready", then "ready" (${readyLog.map(([v]) => v).join(' → ')})`);
  await expectRelayed(theo, 'table A by link after the host resumed');
  const sam = await joinByCode('sam', 'Pixel 7', '/ice', host.code, 'Sam');
  await expectRelayed(sam, 'table A by code after the host resumed');
  await host.page.waitForFunction(() => /players · 5/i.test(document.body.innerText), null, { timeout: 20000 });
  check(true, 'host sees all four guests (5 players)');
  const minPlayers = await host.page.evaluate(() => window.__minPlayers);
  check(minPlayers >= 3, `the host never lost a seated guest while it was away (fewest players shown: ${minPlayers}; away ${awayMs} ms)`);
  for (const g of [jae, olivia]) {
    const sawReconnect = await g.page.evaluate(() => window.__sawReconnect);
    check(!sawReconnect && (await screenOf(g.page)) === 'lobby', `${g.label} stayed connected while the host was away`);
  }
  await shot(host, 'a5-host-lobby-after-resume');

  // One round, to its result, everyone through the relay.
  await tap(host, 'start_game');
  const phones = [host, jae, olivia, theo, sam];
  let done = false;
  for (let step = 0; step < 2000 && !done; step++) {
    let acted = false;
    for (const p of phones) {
      await p.page.waitForFunction(() => document.documentElement.dataset.pending !== '1', null, { timeout: 5000 }).catch(() => {});
      const s = await screenOf(p.page);
      const has = async (id) => (await p.page.getByTestId(id).count()) > 0;
      if (s === 'result') { if (p === host) { done = true; break; } continue; }
      if (p === host && s === 'intro' && await has('roll')) { await tap(p, 'roll'); acted = true; }
      else if (p === host && s === 'rolled' && await has('deal')) { await p.page.waitForSelector('[data-testid=deal]:not([disabled])'); await tap(p, 'deal'); acted = true; }
      else if (s === 'choose') { await tap(p, 'card_1'); await tap(p, 'show_card'); acted = true; }
      else if (s === 'table' && await has('action_panel')) {
        if (await has('hit')) await tap(p, 'stay');
        else if (await has('call')) await tap(p, 'call');
        else if (await has('raise')) await tap(p, 'raise');
        else await tap(p, 'fold');
        acted = true;
      }
    }
    if (!acted && !done) await host.page.waitForTimeout(150);
  }
  check(done, 'one round played through the relay to its result');
  for (const g of [jae, olivia, theo, sam]) {
    await g.page.getByTestId('result').waitFor({ timeout: 10000 });
  }
  check(true, 'every guest sees the round result');
  await shot(host, 'a6-host-round-result');

  // ------------------------------------------------------------ Table B: TLS on 443 only
  const hostB = await hostTable('hostB', '/ice-tls', 'Ana');
  const ben = await joinByLink('ben', 'iPhone 13', `${pageFor('/ice-tls')}#join=${hostB.code}`, 'Ben');
  await expectRelayed(ben, `table B (TLS on port ${TLS_PORT} only) by link`, 'tls');
  await hostB.page.waitForFunction(() => /players · 2/i.test(document.body.innerText), null, { timeout: 15000 });
  check(true, 'table B host sees the guest');

  // ------------------------------------------------------------ Table C: relay hostnames don't resolve
  const hostC = await hostTable('hostC', '/ice-broken', 'Cy');
  const dee = await joinByCode('dee', 'iPhone 13', '/ice-broken', hostC.code, 'Dee');
  await waitScreen(dee, 'join_failed', 90000);
  const failedAt = await dee.page.getByTestId('failed_stage').getAttribute('data-stage');
  check(failedAt === 'negotiate', `with a dead relay, joining stops at "Connecting the two phones" (stopped at: ${failedAt})`);
  const lookup = await dee.page.getByTestId('stage_lookup').getAttribute('data-state');
  check(lookup === 'ok', 'the room lookup itself succeeded');
  const said = await dee.page.getByTestId('join_failed').innerText();
  check(/network path/i.test(said), 'the guest is told the phones found no network path (not to check its internet)');
  await shot(dee, 'c1-join-failed-dead-relay');

  // ------------------------------------------------------------ the in-app connection check
  const diag = await phone('diag', 'Pixel 7');
  await diag.page.goto(pageFor('/ice'));
  await diag.page.getByTestId('play_online').click();
  await diag.page.getByTestId('check_connection').click();
  // "TLS on 443" is only offered when the local relay listens there.
  for (const k of ['config', 'relayUdp', 'relayTcp', ...(TLS_PORT === 443 ? ['relayTls'] : [])]) {
    await diag.page.waitForSelector(`[data-testid=check_${k}]:is([data-state=ok],[data-state=failed])`, { timeout: 30000 });
    const st = await diag.page.getByTestId(`check_${k}`).getAttribute('data-state');
    check(st === 'ok', `connection check: ${k} ok against the local relay (${st})`);
  }
  await diag.page.waitForSelector('[data-testid=check_stun]:is([data-state=ok],[data-state=failed])', { timeout: 30000 });
  if (TLS_PORT !== 443) {
    await diag.page.waitForFunction(() => !document.querySelector('[data-testid^=check_][data-state=active]'), null, { timeout: 30000 });
    check((await diag.page.getByTestId('check_relayTls').getAttribute('data-state')) === 'pending', 'connection check: TLS on 443 skipped (the local relay uses another port)');
  }
  await shot(diag, 'd1-connection-check');

  check(errors.length === 0, `no page errors (${errors.join(' | ')})`);
  ok = true;
} catch (e) {
  console.error('FAILED', e.message);
  for (const ctx of browser.contexts()) for (const p of ctx.pages()) await p.screenshot({ path: `${out}/FAIL-${Math.random().toString(36).slice(2, 6)}.png` }).catch(() => {});
  if (/turnserver|TURN/i.test(e.message)) console.error(turnLog.slice(-2000));
} finally {
  console.log(JSON.stringify({ passed: checks.filter((c) => c.ok).length, failed: checks.filter((c) => !c.ok).length, errors }, null, 2));
  await browser.close();
  server.close();
  iceServer.close();
  peerServer.close?.();
  turn.kill();
  fs.rmSync(tmp, { recursive: true, force: true });
  process.exitCode = ok ? 0 : 1;
  setTimeout(() => process.exit(), 500);
}

async function h_ready(h, ready, what) {
  await h.page.waitForSelector(`[data-testid=host_ready][data-ready="${ready ? 1 : 0}"]`, { timeout: 30000 });
  check(true, what);
}
