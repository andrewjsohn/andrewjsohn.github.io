// ICE servers for WebRTC: public STUN, plus short-lived TURN relay credentials from the credential
// endpoint (see ice-config.js). Both the host and the guests use the same provider.

/** STUN finds each phone's public address; it's free and needs no credentials. */
export const STUN_SERVERS = [{ urls: ['stun:stun.cloudflare.com:3478', 'stun:stun.l.google.com:19302'] }];

/** Credentials are refreshed this long before they expire. */
const REFRESH_MARGIN_MS = 15 * 60_000;
const FETCH_TIMEOUT_MS = 6000;
/** After a failed fetch, wait this long before asking again. */
const RETRY_AFTER_MS = 60_000;

const PORT_53 = /^(stuns?|turns?):[^?]*:53(\?|$)/i;
const SCHEME = /^(stun|stuns|turn|turns):/i;

/**
 * Cleans up a credential response: keeps STUN/TURN URLs, drops port 53 (blocked by Chrome and
 * Firefox, so it only slows gathering down), drops entries left without URLs.
 */
export function normalizeIceServers(input) {
  const list = Array.isArray(input) ? input : input ? [input] : [];
  const out = [];
  for (const s of list) {
    if (!s || typeof s !== 'object') continue;
    const urls = (Array.isArray(s.urls) ? s.urls : [s.urls ?? s.url])
      .filter((u) => typeof u === 'string' && SCHEME.test(u) && !PORT_53.test(u));
    if (!urls.length) continue;
    const entry = { urls };
    if (typeof s.username === 'string') entry.username = s.username;
    if (typeof s.credential === 'string') entry.credential = s.credential;
    out.push(entry);
  }
  return out;
}

/** Which relay paths a set of ICE servers offers (for diagnostics and tests). */
export function describeIce(servers) {
  const urls = servers.flatMap((s) => s.urls);
  const turn = urls.filter((u) => /^turns?:/i.test(u));
  return {
    stun: urls.some((u) => /^stuns?:/i.test(u)),
    relay: turn.length > 0,
    relayUdp: turn.some((u) => /^turn:/i.test(u) && !/transport=tcp/i.test(u)),
    relayTcp: turn.some((u) => /^turn:/i.test(u) && /transport=tcp/i.test(u)),
    relayTls443: turn.some((u) => /^turns:[^?]*:443(\?|$)/i.test(u)),
  };
}

/**
 * Fetches and caches relay credentials. `get()` always resolves: with the relay when the endpoint
 * answers, otherwise with STUN only and `error` set, so online play still works wherever the
 * phones can reach each other directly.
 */
export function createIceProvider({ endpoint, fetchFn = globalThis.fetch?.bind(globalThis), now = Date.now } = {}) {
  let cached = null; // { iceServers, expiresAt, relay, error }
  let inflight = null;
  let failedAt = 0;

  async function load() {
    if (!endpoint || !fetchFn) return { iceServers: STUN_SERVERS, expiresAt: Infinity, relay: false, error: endpoint ? 'unsupported' : 'not-configured' };
    const ctrl = typeof AbortController === 'function' ? new AbortController() : null;
    const timer = setTimeout(() => ctrl?.abort(), FETCH_TIMEOUT_MS);
    try {
      const res = await fetchFn(endpoint, { method: 'GET', cache: 'no-store', credentials: 'omit', signal: ctrl?.signal });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const body = await res.json();
      const turn = normalizeIceServers(body?.iceServers).filter((s) => s.urls.some((u) => /^turns?:/i.test(u)));
      if (!turn.length) throw new Error('no relay servers in the response');
      // The relative ttl, not the server's expiresAt: a phone's clock can be hours off.
      const ttlMs = Number(body?.ttl) > 0 ? Number(body.ttl) * 1000 : Number.isFinite(body?.expiresAt) ? body.expiresAt - Date.now() : 3600_000;
      return { iceServers: [...STUN_SERVERS, ...turn], expiresAt: now() + Math.max(60_000, ttlMs), relay: true, error: null };
    } catch (e) {
      failedAt = now();
      return { iceServers: STUN_SERVERS, expiresAt: now() + RETRY_AFTER_MS, relay: false, error: e?.name === 'AbortError' ? 'timeout' : String(e?.message ?? e) };
    } finally {
      clearTimeout(timer);
    }
  }

  return {
    endpoint,
    /** Fresh-enough ICE servers (cached until shortly before they expire). */
    async get() {
      if (cached && now() < cached.expiresAt - (cached.relay ? REFRESH_MARGIN_MS : 0)) return cached;
      // A request failed a moment ago: don't ask again yet. Relay credentials that are due for
      // renewal but still valid keep being used meanwhile.
      if (cached && now() - failedAt < RETRY_AFTER_MS && (!cached.relay || now() < cached.expiresAt)) return cached;
      inflight ??= load()
        .then((v) => {
          // The renewal failed: keep using credentials that still work, and say it failed.
          if (!v.relay && cached?.relay && now() < cached.expiresAt) return { ...cached, error: v.error };
          cached = v;
          return v;
        })
        .finally(() => {
          inflight = null;
        });
      return inflight;
    },
    /** The last result, without fetching. */
    current: () => cached,
  };
}

/** The credential endpoint to use: `?ice=<url>` on localhost (tests), otherwise the configured one. */
export function iceEndpointFor(configured) {
  try {
    if (['localhost', '127.0.0.1'].includes(location.hostname)) {
      const v = new URLSearchParams(location.search).get('ice');
      if (v) return v;
    }
  } catch {
    // No location (tests).
  }
  return configured;
}
