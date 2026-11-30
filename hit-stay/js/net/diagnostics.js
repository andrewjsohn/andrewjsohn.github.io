// The connection check: can this phone reach STUN and each relay transport? Mirrors a WebRTC test
// page, using the game's own credentials, so a failing player can see what their network blocks.
import { createIceProvider, iceEndpointFor, STUN_SERVERS } from './ice.js';
import { ICE_ENDPOINT } from './ice-config.js';

const GATHER_TIMEOUT_MS = 8000;

/**
 * Gathers ICE candidates with `iceServers` until one of type `want` appears.
 * Resolves {ok, ms?, detail}; detail carries the browser's ICE error (e.g. "701: …") on failure.
 */
export function gather(iceServers, { relayOnly = false, want = 'relay', timeoutMs = GATHER_TIMEOUT_MS } = {}) {
  return new Promise((resolve) => {
    let pc;
    try {
      pc = new RTCPeerConnection({ iceServers, iceTransportPolicy: relayOnly ? 'relay' : 'all' });
    } catch (e) {
      resolve({ ok: false, detail: `Couldn't start WebRTC: ${e?.message ?? e}` });
      return;
    }
    const start = performance.now();
    let lastError = null;
    let settled = false;
    const finish = (r) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      try { pc.close(); } catch { /* closed */ }
      resolve(r);
    };
    const timer = setTimeout(() => finish({ ok: false, detail: lastError ?? `Nothing within ${Math.round(timeoutMs / 1000)} s` }), timeoutMs);
    pc.addEventListener('icecandidateerror', (e) => {
      lastError = `${e.errorCode}: ${e.errorText || 'error'}${e.url ? ` (${e.url})` : ''}`;
    });
    pc.addEventListener('icecandidate', (e) => {
      if (e.candidate?.type === want) finish({ ok: true, ms: Math.round(performance.now() - start), detail: `Found in ${(Math.round(performance.now() - start) / 1000).toFixed(2)} s` });
      else if (!e.candidate) finish({ ok: false, detail: lastError ?? 'Not found' });
    });
    pc.createDataChannel('check');
    pc.createOffer().then((o) => pc.setLocalDescription(o)).catch((e) => finish({ ok: false, detail: String(e?.message ?? e) }));
  });
}

/** Only the TURN URLs of one transport, with their credentials. */
function relaySubset(servers, test) {
  return servers
    .map((s) => ({ ...s, urls: s.urls.filter((u) => /^turns?:/i.test(u) && test(u)) }))
    .filter((s) => s.urls.length && s.username);
}

/** Runs every check, reporting each result through `onResult(key, {ok, detail, skipped?})`. */
export async function runConnectionCheck(onResult, { provider = createIceProvider({ endpoint: iceEndpointFor(ICE_ENDPOINT) }) } = {}) {
  const ice = await provider.get();
  onResult('config', ice.relay
    ? { ok: true, detail: 'Short-lived relay credentials received.' }
    : { ok: false, detail: ice.error === 'not-configured' ? 'No relay is set up for this site yet.' : `Couldn't get relay credentials (${ice.error}).` });

  onResult('stun', await gather(STUN_SERVERS, { want: 'srflx' }));

  const checks = [
    ['relayUdp', (u) => /^turn:/i.test(u) && !/transport=tcp/i.test(u)],
    ['relayTcp', (u) => /^turn:/i.test(u) && /transport=tcp/i.test(u)],
    ['relayTls', (u) => /^turns:/i.test(u) && /:443(\?|$)/.test(u)],
  ];
  for (const [key, test] of checks) {
    const subset = ice.relay ? relaySubset(ice.iceServers, test) : [];
    if (!subset.length) {
      onResult(key, { ok: false, skipped: true, detail: ice.relay ? 'Not offered by the relay.' : 'Skipped: no relay credentials.' });
      continue;
    }
    onResult(key, await gather(subset, { relayOnly: true, want: 'relay' }));
  }
}
