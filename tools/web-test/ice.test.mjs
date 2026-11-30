// Relay credentials (ice.js) and release guards for the relay fix.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

import { STUN_SERVERS, createIceProvider, describeIce, normalizeIceServers } from '../../hit-stay/js/net/ice.js';
import { ICE_ENDPOINT } from '../../hit-stay/js/net/ice-config.js';
import { nextIceCheck } from '../../hit-stay/js/net/transport-peer.js';

const ROOT = path.resolve(path.dirname(new URL(import.meta.url).pathname), '../..');

// Cloudflare's documented response shape (generate-ice-servers), port-53 entries included.
const CLOUDFLARE = {
  iceServers: [
    { urls: ['stun:stun.cloudflare.com:3478', 'stun:stun.cloudflare.com:53'] },
    {
      urls: [
        'turn:turn.cloudflare.com:3478?transport=udp',
        'turn:turn.cloudflare.com:3478?transport=tcp',
        'turns:turn.cloudflare.com:5349?transport=tcp',
        'turn:turn.cloudflare.com:53?transport=udp',
        'turn:turn.cloudflare.com:80?transport=tcp',
        'turns:turn.cloudflare.com:443?transport=tcp',
      ],
      username: 'u',
      credential: 'c',
    },
  ],
  ttl: 43200,
};

test('port 53 is dropped; UDP, TCP and TLS-on-443 relays are kept', () => {
  const s = normalizeIceServers(CLOUDFLARE.iceServers);
  const urls = s.flatMap((x) => x.urls);
  assert.ok(!urls.some((u) => /:53(\?|$)/.test(u)));
  assert.deepEqual(describeIce(s), { stun: true, relay: true, relayUdp: true, relayTcp: true, relayTls443: true });
  assert.equal(s[1].username, 'u');
  // Odd shapes: a single object, a string url, junk.
  assert.deepEqual(normalizeIceServers({ urls: 'turn:x:3478', username: 'a', credential: 'b' }), [{ urls: ['turn:x:3478'], username: 'a', credential: 'b' }]);
  assert.deepEqual(normalizeIceServers([null, 5, { urls: ['http://x'] }, { urls: [] }]), []);
});

function fakeFetch(responses) {
  const calls = [];
  const fn = async (url, init) => {
    calls.push({ url, init });
    const next = responses.shift();
    if (next instanceof Error) throw next;
    return { ok: next.status === 200, status: next.status, json: async () => next.body };
  };
  fn.calls = calls;
  return fn;
}

test('the provider returns STUN plus relay credentials, cached until shortly before they expire', async () => {
  let t = 1_000_000;
  const fetchFn = fakeFetch([{ status: 200, body: CLOUDFLARE }, { status: 200, body: { ...CLOUDFLARE, ttl: 60 } }]);
  const p = createIceProvider({ endpoint: 'https://w.example/ice', fetchFn, now: () => t });
  const a = await p.get();
  assert.equal(a.relay, true);
  assert.deepEqual(a.iceServers.slice(0, STUN_SERVERS.length), STUN_SERVERS);
  assert.ok(a.iceServers.some((s) => s.urls.some((u) => u.startsWith('turns:') && u.includes(':443'))));
  assert.equal(fetchFn.calls[0].init.credentials, 'omit');
  t += 11 * 3600_000; // 11 h of a 12 h ttl: still fresh
  await p.get();
  assert.equal(fetchFn.calls.length, 1);
  t += 50 * 60_000; // inside the 15-minute renewal margin
  await p.get();
  assert.equal(fetchFn.calls.length, 2);
});

test('without an endpoint, or when it fails, phones still get STUN (direct connections)', async () => {
  const none = await createIceProvider({ endpoint: '' }).get();
  assert.deepEqual(none, { iceServers: STUN_SERVERS, expiresAt: Infinity, relay: false, error: 'not-configured' });
  let t = 0;
  const fetchFn = fakeFetch([new Error('offline'), { status: 502, body: {} }, { status: 200, body: { iceServers: [{ urls: ['stun:only:3478'] }] } }, { status: 200, body: CLOUDFLARE }]);
  const p = createIceProvider({ endpoint: 'https://w.example/ice', fetchFn, now: () => t });
  const r1 = await p.get();
  assert.equal(r1.relay, false);
  assert.deepEqual(r1.iceServers, STUN_SERVERS);
  assert.match(r1.error, /offline/);
  await p.get(); // within a minute: no new request
  assert.equal(fetchFn.calls.length, 1);
  t += 61_000;
  assert.match((await p.get()).error, /502/);
  t += 61_000;
  assert.match((await p.get()).error, /no relay/); // a response without TURN servers doesn't count
  t += 61_000;
  assert.equal((await p.get()).relay, true);
});

test('a failed renewal keeps relay credentials that are still valid, and waits before asking again', async () => {
  let t = 0;
  const fetchFn = fakeFetch([{ status: 200, body: { ...CLOUDFLARE, ttl: 3600 } }, new Error('offline'), { status: 200, body: CLOUDFLARE }]);
  const p = createIceProvider({ endpoint: 'https://w.example/ice', fetchFn, now: () => t });
  assert.equal((await p.get()).relay, true);
  t += 50 * 60_000; // inside the renewal margin, 10 minutes before they expire
  const kept = await p.get();
  assert.equal(fetchFn.calls.length, 2);
  assert.equal(kept.relay, true, 'the renewal failed, but the current credentials still work');
  assert.match(kept.error, /offline/, 'the failure is reported, so the host asks again soon');
  assert.equal(nextIceCheck(kept, 10 * 60_000, t), 60_000);
  assert.ok(kept.iceServers.some((s) => s.username === 'u'));
  t += 30_000; // within a minute of the failure: no new request
  assert.equal((await p.get()).relay, true);
  assert.equal(fetchFn.calls.length, 2);
  t += 31_000;
  const renewed = await p.get();
  assert.equal(renewed.relay, true);
  assert.equal(renewed.error, null);
  assert.equal(fetchFn.calls.length, 3);
  // Once they have expired, a failure means STUN only.
  const q = createIceProvider({ endpoint: 'https://w.example/ice', fetchFn: fakeFetch([{ status: 200, body: { ...CLOUDFLARE, ttl: 3600 } }, new Error('offline')]), now: () => t });
  await q.get();
  t += 2 * 3600_000;
  assert.equal((await q.get()).relay, false);
});

test('release guards: no dead PeerJS relay, and existing installs pick up the fix', () => {
  const files = [];
  const walk = (dir) => {
    for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
      const p = path.join(dir, e.name);
      if (e.isDirectory()) walk(p);
      else if (/\.(m?js|html|json|webmanifest)$/.test(e.name) && !p.includes(`${path.sep}vendor${path.sep}`)) files.push(p);
    }
  };
  walk(path.join(ROOT, 'hit-stay'));
  for (const f of files) assert.ok(!/turn\.peerjs\.com|peerjsp/.test(fs.readFileSync(f, 'utf8')), `${path.relative(ROOT, f)} still names the PeerJS relay`);
  // The cache version moved past the last release (4), so installed copies drop their old caches.
  const v = /const VERSION = '(\d+)'/.exec(fs.readFileSync(path.join(ROOT, 'hit-stay/sw.js'), 'utf8'))?.[1];
  assert.ok(Number(v) >= 5, `sw.js VERSION is ${v}`);
  // The endpoint is either unset (no relay yet) or an https URL.
  assert.ok(ICE_ENDPOINT === '' || /^https:\/\/[^/]+\/ice$/.test(ICE_ENDPOINT), `ICE_ENDPOINT ${ICE_ENDPOINT}`);
});
