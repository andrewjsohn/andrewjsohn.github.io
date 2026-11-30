/**
 * hitstay-turn: hands browsers short-lived Cloudflare Realtime TURN credentials for Hit, Stay.
 *
 * The long-lived TURN key (TURN_KEY_ID + TURN_KEY_API_TOKEN) stays in this Worker's secrets.
 * Browsers call GET /ice and receive only a username/credential pair that expires after TTL_SECONDS.
 */

const API_BASE = 'https://rtc.live.cloudflare.com/v1/turn/keys/';
const DEFAULT_ORIGINS = 'https://andrewjsohn.com';
const DEFAULT_TTL = 43200;
// The game renews a host's credentials every 10 minutes and 15 minutes before they expire, so
// shorter lifetimes would leave a waiting table with expired ones.
const MIN_TTL = 1800;
const MAX_TTL = 172800;
const UPSTREAM_TIMEOUT_MS = 8000;
const ICE_SCHEMES = new Set(['stun', 'turn', 'turns']);

export default {
  async fetch(request, env = {}) {
    const url = new URL(request.url);
    if (url.pathname !== '/ice' && url.pathname !== '/ice/') return json({ error: 'Not found' }, 404);

    const origin = request.headers.get('Origin');
    if (!origin || !allowedOrigins(env).has(origin)) {
      return json({ error: 'Origin not allowed' }, 403, { Vary: 'Origin' });
    }
    const cors = corsHeaders(origin);

    if (request.method === 'OPTIONS') {
      return new Response(null, {
        status: 204,
        headers: {
          ...cors,
          'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
          'Access-Control-Allow-Headers': 'Content-Type',
          'Access-Control-Max-Age': '86400',
          'Cache-Control': 'no-store',
        },
      });
    }
    if (request.method !== 'GET' && request.method !== 'POST') {
      return json({ error: 'Method not allowed' }, 405, { ...cors, Allow: 'GET, POST, OPTIONS' });
    }

    if (env.RATE_LIMITER && !(await underRateLimit(env.RATE_LIMITER, request))) {
      return json({ error: 'Too many requests; try again in a minute' }, 429, { ...cors, 'Retry-After': '60' });
    }

    if (!env.TURN_KEY_ID || !env.TURN_KEY_API_TOKEN) {
      console.error('hitstay-turn: TURN_KEY_ID or TURN_KEY_API_TOKEN secret is not set');
      return json({ error: 'TURN relay is not configured' }, 502, cors);
    }

    const ttl = clampTtl(env.TTL_SECONDS);
    let upstream;
    try {
      upstream = await fetch(`${API_BASE}${encodeURIComponent(env.TURN_KEY_ID)}/credentials/generate-ice-servers`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${env.TURN_KEY_API_TOKEN}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ ttl }),
        signal: timeoutSignal(UPSTREAM_TIMEOUT_MS),
      });
    } catch (err) {
      console.error('hitstay-turn: Cloudflare TURN API unreachable:', err?.name || 'Error');
      return json({ error: 'TURN credential service unreachable' }, 502, cors);
    }
    if (!upstream.ok) {
      // Status only: the upstream body could echo request details, so it is neither logged nor returned.
      console.error(`hitstay-turn: Cloudflare TURN API returned HTTP ${upstream.status}`);
      return json({ error: `TURN credential service returned HTTP ${upstream.status}` }, 502, cors);
    }

    let data;
    try {
      data = await upstream.json();
    } catch {
      console.error('hitstay-turn: Cloudflare TURN API returned malformed JSON');
      return json({ error: 'TURN credential service returned malformed data' }, 502, cors);
    }
    const iceServers = normalizeIceServers(data);
    if (!iceServers.some(isRelay)) {
      console.error('hitstay-turn: Cloudflare TURN API response had no usable TURN servers');
      return json({ error: 'TURN credential service returned no relay servers' }, 502, cors);
    }

    return json({ iceServers, ttl, expiresAt: Date.now() + ttl * 1000 }, 200, cors);
  },
};

function allowedOrigins(env) {
  const list = typeof env.ALLOWED_ORIGINS === 'string' ? env.ALLOWED_ORIGINS : DEFAULT_ORIGINS;
  return new Set(list.split(',').map((o) => o.trim().replace(/\/+$/, '')).filter(Boolean));
}

function clampTtl(value) {
  const n = Number(value);
  if (value === undefined || value === null || value === '' || !Number.isFinite(n)) return DEFAULT_TTL;
  return Math.min(MAX_TTL, Math.max(MIN_TTL, Math.round(n)));
}

/**
 * Accepts {iceServers: [...]} or {iceServers: {...}}, urls as array or string. Drops port 53 (Chrome and
 * Firefox block it), unknown schemes, and turn:/turns: URLs without credentials, because a single bad
 * entry makes RTCPeerConnection throw and would take the whole connection down with it.
 */
function normalizeIceServers(data) {
  let list = data?.iceServers;
  if (list && !Array.isArray(list)) list = [list];
  if (!Array.isArray(list)) return [];

  const out = [];
  for (const server of list) {
    if (!server || typeof server !== 'object') continue;
    const raw = server.urls ?? server.url;
    const hasCredentials = typeof server.username === 'string' && server.username !== ''
      && typeof server.credential === 'string' && server.credential !== '';
    const urls = (Array.isArray(raw) ? raw : [raw])
      .filter((u) => typeof u === 'string')
      .map((u) => u.trim())
      .filter((u) => {
        const parsed = parseIceUrl(u);
        if (!parsed || parsed.port === 53) return false;
        return parsed.scheme === 'stun' || hasCredentials;
      });
    if (urls.length === 0) continue;
    const entry = { urls };
    if (hasCredentials && urls.some((u) => !u.toLowerCase().startsWith('stun:'))) {
      entry.username = server.username;
      entry.credential = server.credential;
    }
    out.push(entry);
  }
  return out;
}

function parseIceUrl(u) {
  // scheme:host[:port][?transport=...]; host may be a bracketed IPv6 literal.
  const m = /^([a-z]+):(\[[^\]]+\]|[^:?\/\s]+)(?::(\d{1,5}))?(?:\?[^\s]*)?$/i.exec(u);
  if (!m || !ICE_SCHEMES.has(m[1].toLowerCase())) return null;
  return { scheme: m[1].toLowerCase(), port: m[3] ? Number(m[3]) : null };
}

function isRelay(server) {
  return Boolean(server.credential) && server.urls.some((u) => /^turns?:/i.test(u));
}

async function underRateLimit(limiter, request) {
  const key = request.headers.get('CF-Connecting-IP') || 'unknown';
  try {
    const { success } = await limiter.limit({ key });
    return success !== false;
  } catch (err) {
    // Fail open: the limiter only guards against abuse, and a hiccup there should not stop players joining.
    console.error('hitstay-turn: rate limiter error:', err?.name || 'Error');
    return true;
  }
}

function corsHeaders(origin) {
  return { 'Access-Control-Allow-Origin': origin, Vary: 'Origin' };
}

function timeoutSignal(ms) {
  return typeof AbortSignal !== 'undefined' && typeof AbortSignal.timeout === 'function' ? AbortSignal.timeout(ms) : undefined;
}

function json(body, status, headers = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', ...headers },
  });
}
