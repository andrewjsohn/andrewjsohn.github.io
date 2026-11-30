import { test, describe, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import worker from './worker.js';

const SITE = 'https://andrewjsohn.com';
const KEY_ID = 'key-id-1234';
const TOKEN = 'super-secret-api-token-DO-NOT-LEAK';
const ENV = { TURN_KEY_ID: KEY_ID, TURN_KEY_API_TOKEN: TOKEN, ALLOWED_ORIGINS: SITE, TTL_SECONDS: '43200' };

// Shape from Cloudflare's "generate ICE servers" docs (HTTP 201).
const DOCUMENTED = {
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
      username: 'short-lived-user',
      credential: 'short-lived-pass',
    },
  ],
};

function req(path = '/ice', { method = 'GET', origin = SITE, ip, headers = {} } = {}) {
  const h = { ...headers };
  if (origin) h.Origin = origin;
  if (ip) h['CF-Connecting-IP'] = ip;
  return new Request(`https://hitstay-turn.example.workers.dev${path}`, { method, headers: h });
}

function jsonResponse(body, status = 201) {
  return new Response(typeof body === 'string' ? body : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

let calls;
let logs;
function mockUpstream(t, impl) {
  calls = [];
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    calls.push({ url: String(url), init });
    return impl(url, init);
  });
}

beforeEach((t) => {
  calls = [];
  logs = [];
  t.mock.method(console, 'error', (...args) => logs.push(args.map(String).join(' ')));
});

function assertNoCors(res) {
  assert.equal(res.headers.get('Access-Control-Allow-Origin'), null);
  assert.equal(res.headers.get('Access-Control-Allow-Methods'), null);
}

function assertNoLeak(text) {
  assert.ok(!text.includes(TOKEN), 'API token leaked into response');
  assert.ok(!logs.join('\n').includes(TOKEN), 'API token leaked into logs');
}

describe('routing', () => {
  for (const path of ['/', '/ice/extra', '/credentials', '/ICE']) {
    test(`404 for ${path}`, async (t) => {
      mockUpstream(t, () => jsonResponse(DOCUMENTED));
      const res = await worker.fetch(req(path), ENV);
      assert.equal(res.status, 404);
      assert.equal(calls.length, 0);
    });
  }

  test('405 for other methods on /ice, with CORS for an allowed origin', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const res = await worker.fetch(req('/ice', { method: 'PUT' }), ENV);
    assert.equal(res.status, 405);
    assert.equal(res.headers.get('Access-Control-Allow-Origin'), SITE);
    assert.equal(calls.length, 0);
  });
});

describe('origins', () => {
  for (const origin of ['https://evil.example', 'http://andrewjsohn.com', 'https://www.andrewjsohn.com', 'null']) {
    test(`403 without CORS headers for ${origin}`, async (t) => {
      mockUpstream(t, () => jsonResponse(DOCUMENTED));
      const res = await worker.fetch(req('/ice', { origin }), ENV);
      assert.equal(res.status, 403);
      assertNoCors(res);
      assert.equal(calls.length, 0);
    });
  }

  test('403 when Origin header is missing (e.g. plain curl)', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const res = await worker.fetch(req('/ice', { origin: null }), ENV);
    assert.equal(res.status, 403);
    assertNoCors(res);
    assert.equal(calls.length, 0);
  });

  test('defaults to https://andrewjsohn.com when ALLOWED_ORIGINS is unset', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const env = { TURN_KEY_ID: KEY_ID, TURN_KEY_API_TOKEN: TOKEN };
    assert.equal((await worker.fetch(req('/ice'), env)).status, 200);
    assert.equal((await worker.fetch(req('/ice', { origin: 'http://localhost:8123' }), env)).status, 403);
  });

  test('accepts every origin in a comma-separated list, ignoring spaces and trailing slashes', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const env = { ...ENV, ALLOWED_ORIGINS: ' https://andrewjsohn.com/ , http://localhost:8123,,' };
    for (const origin of [SITE, 'http://localhost:8123']) {
      const res = await worker.fetch(req('/ice', { origin }), env);
      assert.equal(res.status, 200, origin);
      assert.equal(res.headers.get('Access-Control-Allow-Origin'), origin);
    }
    assert.equal((await worker.fetch(req('/ice', { origin: 'http://localhost:9999' }), env)).status, 403);
  });
});

describe('preflight', () => {
  test('OPTIONS from an allowed origin returns 204 with CORS headers and no upstream call', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const res = await worker.fetch(
      req('/ice', { method: 'OPTIONS', headers: { 'Access-Control-Request-Method': 'POST', 'Access-Control-Request-Headers': 'content-type' } }),
      ENV,
    );
    assert.equal(res.status, 204);
    assert.equal(res.headers.get('Access-Control-Allow-Origin'), SITE);
    assert.match(res.headers.get('Access-Control-Allow-Methods'), /GET/);
    assert.match(res.headers.get('Access-Control-Allow-Methods'), /POST/);
    assert.match(res.headers.get('Access-Control-Allow-Headers'), /Content-Type/i);
    assert.equal(res.headers.get('Vary'), 'Origin');
    assert.equal(res.headers.get('Cache-Control'), 'no-store');
    assert.equal(calls.length, 0);
  });

  test('OPTIONS from a blocked origin returns 403 without CORS headers', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const res = await worker.fetch(req('/ice', { method: 'OPTIONS', origin: 'https://evil.example' }), ENV);
    assert.equal(res.status, 403);
    assertNoCors(res);
  });
});

describe('credentials', () => {
  test('GET /ice calls Cloudflare with the key and returns normalized servers without port 53', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED, 201));
    const before = Date.now();
    const res = await worker.fetch(req('/ice'), ENV);
    assert.equal(res.status, 200);
    assert.equal(res.headers.get('Access-Control-Allow-Origin'), SITE);
    assert.equal(res.headers.get('Vary'), 'Origin');
    assert.equal(res.headers.get('Cache-Control'), 'no-store');
    assert.match(res.headers.get('Content-Type'), /application\/json/);

    assert.equal(calls.length, 1);
    const { url, init } = calls[0];
    assert.equal(url, `https://rtc.live.cloudflare.com/v1/turn/keys/${KEY_ID}/credentials/generate-ice-servers`);
    assert.equal(init.method, 'POST');
    assert.equal(init.headers.Authorization, `Bearer ${TOKEN}`);
    assert.equal(init.headers['Content-Type'], 'application/json');
    assert.deepEqual(JSON.parse(init.body), { ttl: 43200 });

    const text = await res.text();
    assertNoLeak(text);
    const body = JSON.parse(text);
    assert.equal(body.ttl, 43200);
    assert.ok(body.expiresAt >= before + 43200 * 1000 && body.expiresAt <= Date.now() + 43200 * 1000);
    assert.deepEqual(body.iceServers, [
      { urls: ['stun:stun.cloudflare.com:3478'] },
      {
        urls: [
          'turn:turn.cloudflare.com:3478?transport=udp',
          'turn:turn.cloudflare.com:3478?transport=tcp',
          'turns:turn.cloudflare.com:5349?transport=tcp',
          'turn:turn.cloudflare.com:80?transport=tcp',
          'turns:turn.cloudflare.com:443?transport=tcp',
        ],
        username: 'short-lived-user',
        credential: 'short-lived-pass',
      },
    ]);
    const all = body.iceServers.flatMap((s) => s.urls);
    assert.ok(!all.some((u) => /:53(\?|$)/.test(u)), 'port 53 must be removed');
    assert.ok(all.includes('turn:turn.cloudflare.com:3478?transport=udp'), 'UDP relay kept');
    assert.ok(all.includes('turn:turn.cloudflare.com:3478?transport=tcp'), 'TCP relay kept');
    assert.ok(all.includes('turns:turn.cloudflare.com:443?transport=tcp'), 'TLS/443 relay kept');
  });

  test('POST /ice works the same way', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED, 201));
    const res = await worker.fetch(req('/ice', { method: 'POST' }), ENV);
    assert.equal(res.status, 200);
    assert.equal((await res.json()).iceServers.length, 2);
  });

  test('also accepts a 200 response with a single iceServers object and string urls', async (t) => {
    mockUpstream(t, () => jsonResponse({
      iceServers: { urls: 'turns:turn.cloudflare.com:443?transport=tcp', username: 'u', credential: 'c' },
    }, 200));
    const body = await (await worker.fetch(req('/ice'), ENV)).json();
    assert.deepEqual(body.iceServers, [{ urls: ['turns:turn.cloudflare.com:443?transport=tcp'], username: 'u', credential: 'c' }]);
  });

  test('array of entries with string urls is normalized to url arrays; port-53-only entries are dropped', async (t) => {
    mockUpstream(t, () => jsonResponse({
      iceServers: [
        { urls: 'stun:stun.cloudflare.com:3478' },
        { urls: 'turn:turn.cloudflare.com:53?transport=udp', username: 'u', credential: 'c' },
        { urls: 'turn:turn.cloudflare.com:3478?transport=udp', username: 'u', credential: 'c' },
        { urls: ' turns:turn.cloudflare.com:443?transport=tcp ', username: 'u', credential: 'c' },
      ],
    }));
    const body = await (await worker.fetch(req('/ice'), ENV)).json();
    assert.deepEqual(body.iceServers, [
      { urls: ['stun:stun.cloudflare.com:3478'] },
      { urls: ['turn:turn.cloudflare.com:3478?transport=udp'], username: 'u', credential: 'c' },
      { urls: ['turns:turn.cloudflare.com:443?transport=tcp'], username: 'u', credential: 'c' },
    ]);
  });

  test('drops empty urls, unknown schemes and TURN urls without credentials (they make RTCPeerConnection throw)', async (t) => {
    mockUpstream(t, () => jsonResponse({
      iceServers: [
        { urls: [] },
        { urls: ['', '   ', 42, null] },
        null,
        'turn:bogus',
        { urls: ['https://turn.cloudflare.com/', 'turn:no-creds.example:3478'] },
        { urls: ['stun:[2606:4700::1]:3478', 'turn:[2606:4700::1]:53?transport=udp', 'turns:turn.cloudflare.com:443?transport=tcp'], username: 'u', credential: 'c' },
      ],
    }));
    const body = await (await worker.fetch(req('/ice'), ENV)).json();
    assert.deepEqual(body.iceServers, [
      { urls: ['stun:[2606:4700::1]:3478', 'turns:turn.cloudflare.com:443?transport=tcp'], username: 'u', credential: 'c' },
    ]);
  });

  test('key id is URL-encoded into the API path', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    await worker.fetch(req('/ice'), { ...ENV, TURN_KEY_ID: 'a/b?c' });
    assert.equal(calls[0].url, 'https://rtc.live.cloudflare.com/v1/turn/keys/a%2Fb%3Fc/credentials/generate-ice-servers');
  });
});

describe('ttl', () => {
  const cases = [
    [undefined, 43200],
    ['', 43200],
    ['not-a-number', 43200],
    ['3600', 3600],
    ['3600.6', 3601],
    ['1800', 1800],
    ['300', 1800],
    ['10', 1800],
    ['-5', 1800],
    ['999999', 172800],
    ['172800', 172800],
  ];
  for (const [input, expected] of cases) {
    test(`TTL_SECONDS=${JSON.stringify(input)} -> ${expected}`, async (t) => {
      mockUpstream(t, () => jsonResponse(DOCUMENTED));
      const env = { ...ENV };
      if (input === undefined) delete env.TTL_SECONDS;
      else env.TTL_SECONDS = input;
      const before = Date.now();
      const body = await (await worker.fetch(req('/ice'), env)).json();
      assert.deepEqual(JSON.parse(calls[0].init.body), { ttl: expected });
      assert.equal(body.ttl, expected);
      assert.ok(body.expiresAt >= before + expected * 1000);
      assert.ok(body.expiresAt <= Date.now() + expected * 1000);
    });
  }
});

describe('upstream failures return 502 with CORS and no secrets', () => {
  async function expect502(t, env, impl, upstreamCalls) {
    mockUpstream(t, impl);
    const res = await worker.fetch(req('/ice'), env);
    assert.equal(res.status, 502);
    assert.equal(res.headers.get('Access-Control-Allow-Origin'), SITE);
    assert.equal(res.headers.get('Cache-Control'), 'no-store');
    const text = await res.text();
    assertNoLeak(text);
    const body = JSON.parse(text);
    assert.equal(typeof body.error, 'string');
    assert.ok(body.error.length > 0 && body.error.length < 120);
    assert.equal(body.iceServers, undefined);
    assert.equal(calls.length, upstreamCalls);
    return body;
  }

  test('non-2xx (401) does not echo the upstream body', async (t) => {
    const upstreamBody = `{"error":"invalid token ${TOKEN}","detail":"UPSTREAM-SECRET-DETAIL"}`;
    const body = await expect502(t, ENV, () => jsonResponse(upstreamBody, 401), 1);
    assert.match(body.error, /401/);
    assert.ok(!JSON.stringify(body).includes('UPSTREAM-SECRET-DETAIL'));
  });

  test('500 from Cloudflare', async (t) => {
    await expect502(t, ENV, () => new Response('oops', { status: 500 }), 1);
  });

  test('network error (message containing the token is not echoed)', async (t) => {
    await expect502(t, ENV, () => { throw new TypeError(`fetch failed for Bearer ${TOKEN}`); }, 1);
  });

  test('malformed JSON', async (t) => {
    await expect502(t, ENV, () => new Response('<html>not json</html>', { status: 201 }), 1);
  });

  test('JSON without iceServers', async (t) => {
    await expect502(t, ENV, () => jsonResponse({ result: 'ok' }), 1);
  });

  test('only STUN servers (no relay) is treated as a failure', async (t) => {
    await expect502(t, ENV, () => jsonResponse({ iceServers: [{ urls: ['stun:stun.cloudflare.com:3478'] }] }), 1);
  });

  test('only port-53 relays is treated as a failure', async (t) => {
    await expect502(t, ENV, () => jsonResponse({
      iceServers: [{ urls: ['turn:turn.cloudflare.com:53?transport=udp'], username: 'u', credential: 'c' }],
    }), 1);
  });

  test('missing TURN_KEY_ID', async (t) => {
    const env = { ...ENV };
    delete env.TURN_KEY_ID;
    await expect502(t, env, () => jsonResponse(DOCUMENTED), 0);
  });

  test('missing TURN_KEY_API_TOKEN', async (t) => {
    const env = { ...ENV };
    delete env.TURN_KEY_API_TOKEN;
    await expect502(t, env, () => jsonResponse(DOCUMENTED), 0);
  });

  test('empty env', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const res = await worker.fetch(req('/ice'), {});
    assert.equal(res.status, 502);
    assert.equal(calls.length, 0);
  });
});

describe('rate limiter binding', () => {
  function limiter(success) {
    const seen = [];
    return {
      seen,
      async limit(opts) {
        seen.push(opts);
        if (success instanceof Error) throw success;
        return { success };
      },
    };
  }

  test('429 with CORS and Retry-After when the limit is exceeded, keyed by CF-Connecting-IP', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const rl = limiter(false);
    const res = await worker.fetch(req('/ice', { ip: '203.0.113.7' }), { ...ENV, RATE_LIMITER: rl });
    assert.equal(res.status, 429);
    assert.equal(res.headers.get('Access-Control-Allow-Origin'), SITE);
    assert.ok(Number(res.headers.get('Retry-After')) > 0);
    assert.deepEqual(rl.seen, [{ key: '203.0.113.7' }]);
    assert.equal(calls.length, 0);
  });

  test('passes through when under the limit', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const rl = limiter(true);
    const res = await worker.fetch(req('/ice', { ip: '198.51.100.2' }), { ...ENV, RATE_LIMITER: rl });
    assert.equal(res.status, 200);
    assert.deepEqual(rl.seen, [{ key: '198.51.100.2' }]);
  });

  test('fails open if the limiter itself errors', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const res = await worker.fetch(req('/ice', { ip: '198.51.100.3' }), { ...ENV, RATE_LIMITER: limiter(new Error('boom')) });
    assert.equal(res.status, 200);
  });

  test('preflight and blocked origins do not consume the limit', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    const rl = limiter(false);
    assert.equal((await worker.fetch(req('/ice', { method: 'OPTIONS', ip: '203.0.113.7' }), { ...ENV, RATE_LIMITER: rl })).status, 204);
    assert.equal((await worker.fetch(req('/ice', { origin: 'https://evil.example', ip: '203.0.113.7' }), { ...ENV, RATE_LIMITER: rl })).status, 403);
    assert.equal(rl.seen.length, 0);
  });

  test('works without a limiter binding', async (t) => {
    mockUpstream(t, () => jsonResponse(DOCUMENTED));
    assert.equal((await worker.fetch(req('/ice'), ENV)).status, 200);
  });
});
