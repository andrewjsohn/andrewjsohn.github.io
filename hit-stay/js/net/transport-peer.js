// The online transport: WebRTC data channels between the phones. The free public PeerJS
// signalling server (0.peerjs.com) only introduces them; game messages then flow directly between
// the phones, or through a TURN relay when their networks can't reach each other (see ice.js).
// Implements the interface described in transport.js.
//
// PeerJS's own 'json' serialization refuses messages over ~16 KB, and the final standings carry a
// whole game's history, so links use 'raw' serialization and split long JSON texts into frames
// (see toFrames in transport.js).

import { ErrorCode, Reassembler, TransportError, listeners, toFrames } from './transport.js';
import { STUN_SERVERS } from './ice.js';

export const PEERJS_URL = new URL('../vendor/peerjs.min.js', import.meta.url).href;

/** Without a credential provider: STUN only (direct connections). */
const STUN_ONLY = { get: async () => ({ iceServers: STUN_SERVERS, relay: false, error: 'not-configured' }) };
/** A host that was in the background at least this long re-registers when it comes back. */
const RESUME_CHECK_MS = 5000;
/** The host's relay credentials are checked for renewal at least this often. */
const ICE_REFRESH_EVERY_MS = 10 * 60_000;
/** After a failed credential request, the host asks again this soon. */
const ICE_RETRY_MS = 60_000;
/** Credentials close to expiry are still checked no more often than this. */
const ICE_MIN_CHECK_MS = 30_000;
/**
 * After re-registering, the matchmaking service confirms with 'open'. If it still held the table's
 * old registration it may attach the new socket to it without confirming: then, once the socket
 * has been open this long without a confirmation, leave and register afresh, so the host knows
 * its table is reachable. (A socket still connecting on a slow network is given openTimeoutMs.)
 */
const REREGISTER_CONFIRM_MS = 8000;
/** After leaving the service on purpose, wait this long before registering again (so it has
 * processed the leave and answers the new registration). */
const REJOIN_AFTER_LEAVE_MS = 400;

/** Errors about the connection to the signalling server rather than to one other device. */
const SIGNALLING_ERRORS = new Set(['network', 'server-error', 'socket-error', 'socket-closed', 'ssl-unavailable', 'invalid-key']);
/** Incoming connections still negotiating: beyond this many the oldest is dropped. */
const MAX_PENDING = 8;
const PENDING_OPEN_MS = 20_000;

const networkError = () => new TransportError(ErrorCode.NETWORK, "Couldn't reach the connection service. Check your internet connection.");
const unsupported = () => new TransportError(ErrorCode.UNSUPPORTED, "This browser can't play online. Try an up-to-date Chrome, Safari or Firefox.");
const closedError = () => new TransportError(ErrorCode.CLOSED, 'The connection was closed.');
const noPath = () => new TransportError(ErrorCode.NO_PATH, "The phones couldn't find a network path to each other.");

let loading = null;

/** Loads the vendored PeerJS UMD build once and resolves its Peer constructor. */
export function loadPeerJS(url = PEERJS_URL) {
  const found = () => globalThis.Peer ?? globalThis.peerjs?.Peer;
  if (typeof document === 'undefined' || typeof globalThis.RTCPeerConnection === 'undefined') return Promise.reject(unsupported());
  if (found()) return Promise.resolve(found());
  loading ??= new Promise((resolve, reject) => {
    const script = document.createElement('script');
    const fail = () => {
      loading = null;
      script.remove();
      reject(new TransportError(ErrorCode.NETWORK, "Couldn't load online play. Check your internet connection and try again."));
    };
    script.src = url;
    script.async = true;
    script.onload = () => {
      const P = found();
      if (P) resolve(P);
      else fail();
    };
    script.onerror = fail;
    document.head.append(script);
  });
  return loading;
}

/**
 * `loadPeer` resolves the Peer constructor (injectable for tests); `peerOptions` can point at
 * another PeerJS server ({host, port, path, secure, key}), e.g. a local one for end-to-end tests.
 * `iceProvider` (see ice.js) supplies STUN and short-lived TURN credentials; `forceRelay` makes
 * every connection go through the relay (diagnostics and tests).
 */
export function createPeerTransport({
  loadPeer = loadPeerJS,
  iceProvider = STUN_ONLY,
  forceRelay = false,
  peerOptions = {},
  openTimeoutMs = 15_000,
  reconnectBaseMs = 1000,
  reconnectMaxMs = 10_000,
  iceRefreshMs = ICE_REFRESH_EVERY_MS,
  reregisterConfirmMs = REREGISTER_CONFIRM_MS,
} = {}) {
  /** Fresh options for each Peer, and the ICE result they hold (renewed in place, see refreshIce). */
  async function optionsFor() {
    const ice = await iceProvider.get();
    return {
      ice,
      options: {
        ...peerOptions,
        debug: peerOptions.debug ?? 0,
        config: { ...peerOptions.config, iceServers: ice.iceServers, iceTransportPolicy: forceRelay ? 'relay' : 'all' },
      },
    };
  }
  /**
   * PeerJS reads options.config for every new connection: renew expiring credentials there.
   * Resolves with the provider's result, or null if it failed.
   */
  async function refreshIce(peer) {
    try {
      const ice = await iceProvider.get();
      if (peer && !peer.destroyed && peer.options) peer.options.config = { ...peer.options.config, iceServers: ice.iceServers };
      return ice;
    } catch {
      return null; // keep the current servers
    }
  }
  const closers = new Set();
  let clientPeer = null;
  let clientReady = null;
  /** The latest deadline of the connect() calls waiting on clientReady. */
  let clientDeadline = 0;
  let destroyed = false;

  async function peerClass() {
    if (destroyed) throw closedError();
    const Peer = await loadPeer();
    if (destroyed) throw closedError();
    return Peer;
  }

  async function listen(id, { maxMessageChars = Infinity } = {}) {
    const Peer = await peerClass();
    const { options, ice: firstIce } = await optionsFor();
    if (destroyed) throw closedError();
    return new Promise((resolve, reject) => {
      const peer = new Peer(id, options);
      let iceTimer = null;
      const scheduleIce = (ice) => {
        clearTimeout(iceTimer);
        if (closed) return;
        iceTimer = setTimeout(async () => scheduleIce(await refreshIce(peer)), nextIceCheck(ice, iceRefreshMs));
      };
      const conns = listeners();
      const statuses = listeners();
      const waiting = [];
      const negotiating = [];
      let opened = false;
      let closed = false;
      let retryTimer = null;
      let retries = 0;
      const openTimer = setTimeout(() => fail(new TransportError(ErrorCode.TIMEOUT, "Couldn't reach the connection service.")), openTimeoutMs);

      const shutdown = () => {
        clearTimeout(openTimer);
        clearTimeout(retryTimer);
        clearTimeout(iceTimer);
        stopWake();
        closers.delete(close);
        for (const link of negotiating.splice(0)) link.close();
        try {
          peer.destroy();
        } catch {
          // Already gone.
        }
      };
      const close = () => {
        if (closed) return;
        closed = true;
        shutdown();
        if (!opened) reject(closedError());
      };
      const fail = (err) => {
        if (opened || closed) return;
        closed = true;
        shutdown();
        reject(err);
      };
      const lose = () => {
        if (closed) return;
        closed = true;
        shutdown();
        statuses.emit({ state: 'lost', message: 'The table lost its connection to the internet.' });
      };
      // The signalling socket drops when a phone sleeps or changes networks; open links keep
      // working meanwhile. A taken id here means our old registration hasn't expired yet.
      const reconnectSoon = (now = false, delayMs = null) => {
        clearTimeout(retryTimer);
        const delay = delayMs ?? (now ? 0 : Math.min(reconnectBaseMs * 2 ** retries, reconnectMaxMs));
        retries++;
        retryTimer = setTimeout(() => {
          if (closed || peer.destroyed || !peer.disconnected) return;
          try {
            peer.reconnect();
          } catch {
            lose();
            return;
          }
          // No 'open' yet, though the socket is up: the service attached us to a registration it
          // still held. Leaving over this live socket closes that registration, so the next attempt
          // registers afresh. A socket still connecting (a slow network) gets longer.
          const startedAt = Date.now();
          const confirm = () => {
            if (closed || peer.destroyed || peer.open || peer.disconnected) return;
            const live = peer.socket?._wsOpen?.() === true;
            if (!live && Date.now() - startedAt < openTimeoutMs) {
              retryTimer = setTimeout(confirm, Math.min(1000, openTimeoutMs));
              return;
            }
            try {
              peer.disconnect(); // emits 'disconnected', which schedules the next attempt
            } catch {
              lose();
            }
          };
          retryTimer = setTimeout(confirm, reregisterConfirmMs);
        }, delay);
      };
      // Coming back to the foreground (or online): make sure the matchmaking service still has
      // this table. A phone in the background can be dropped without its socket noticing, and
      // then new players get "no table with that code" until it registers again.
      const stopWake = onWake(({ reason, awayMs }) => {
        if (closed || !opened) return;
        refreshIce(peer).then((ice) => scheduleIce(ice));
        if (!peer.disconnected && reason !== 'online' && awayMs < RESUME_CHECK_MS) return;
        const left = !peer.disconnected;
        if (left) {
          try {
            peer.disconnect(); // keeps the open connections; only leaves the matchmaking service
          } catch {
            // Already disconnected.
          }
        }
        retries = 0; // after the 'disconnected' handler above, which counts an attempt
        statuses.emit({ state: 'reconnecting', message: 'Checking that players can still find your table…' });
        reconnectSoon(true, left ? REJOIN_AFTER_LEAVE_MS : 0);
      });
      closers.add(close);

      peer.on('open', () => {
        if (closed) return;
        if (!opened) {
          opened = true;
          clearTimeout(openTimer);
          scheduleIce(firstIce);
          resolve(listener);
          return;
        }
        retries = 0;
        statuses.emit({ state: 'open' });
      });
      peer.on('connection', (dc) => {
        if (closed || dc.serialization !== 'raw') {
          dc.close();
          return;
        }
        const link = makeLink(dc, maxMessageChars);
        watchPath(dc, link);
        const forget = () => {
          const i = negotiating.indexOf(link);
          if (i >= 0) negotiating.splice(i, 1);
        };
        negotiating.push(link);
        while (negotiating.length > MAX_PENDING) negotiating.shift().close();
        const timer = setTimeout(() => link.close(), PENDING_OPEN_MS);
        link.onClose(() => {
          clearTimeout(timer);
          forget();
        });
        const ready = () => {
          clearTimeout(timer);
          if (link.isClosed() || !negotiating.includes(link)) return;
          forget();
          if (conns.size === 0) waiting.push(link);
          else conns.emit(link);
        };
        if (dc.open) ready();
        else dc.once('open', ready);
      });
      peer.on('disconnected', () => {
        if (closed || !opened) return;
        statuses.emit({ state: 'reconnecting' });
        reconnectSoon();
      });
      peer.on('close', () => {
        if (!opened) fail(networkError());
        else lose();
      });
      peer.on('error', (err) => {
        if (opened) return; // signalling trouble also emits 'disconnected'; the rest concerns single connections
        const type = err?.type;
        if (type === 'unavailable-id') fail(new TransportError(ErrorCode.ID_TAKEN, 'That table code is already in use.'));
        else if (type === 'browser-incompatible') fail(unsupported());
        else if (type === 'invalid-id' || SIGNALLING_ERRORS.has(type)) fail(networkError());
      });

      const listener = {
        id,
        onConnection(cb) {
          const off = conns.add(cb);
          for (const link of waiting.splice(0)) queueMicrotask(() => (link.isClosed() ? undefined : conns.emit(link)));
          return off;
        },
        onStatus: (cb) => statuses.add(cb),
        close,
      };
    });
  }

  async function connect(id, { timeoutMs = 15_000, maxMessageChars = Infinity, onStage = () => {} } = {}) {
    // One deadline for the whole attempt, reaching the service included, so the caller's own
    // guard (a little longer) never has to give up on an attempt that is still running.
    const deadline = Date.now() + timeoutMs;
    onStage('lookup', 'active');
    let peer;
    try {
      peer = await readyClientPeer(deadline);
      await refreshIce(peer);
      if (destroyed) throw closedError();
    } catch (e) {
      throw atStage(e, 'lookup');
    }
    return new Promise((resolve, reject) => {
      let dc;
      try {
        dc = peer.connect(id, { reliable: true, serialization: 'raw' });
      } catch {
        dc = null;
      }
      if (!dc) {
        reject(atStage(networkError(), 'lookup'));
        return;
      }
      const link = makeLink(dc, maxMessageChars);
      const pc = dc.peerConnection;
      let stage = 'lookup';
      let settled = false;
      const reach = (next) => {
        const order = ['lookup', 'negotiate', 'channel'];
        while (order.indexOf(stage) < order.indexOf(next)) {
          onStage(stage, 'ok');
          stage = order[order.indexOf(stage) + 1];
          onStage(stage, 'active');
        }
      };
      const done = (err) => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        peer.off('error', onPeerError);
        pc?.removeEventListener?.('signalingstatechange', onSignal);
        pc?.removeEventListener?.('iceconnectionstatechange', onIce);
        if (err) {
          link.close();
          reject(atStage(err, stage));
        } else resolve(link);
      };
      const timer = setTimeout(() => done(timeoutFor(stage)), Math.max(0, deadline - Date.now()));
      const onPeerError = (err) => {
        if (err?.type === 'peer-unavailable' && String(err.message ?? '').includes(id)) done(new TransportError(ErrorCode.NOT_FOUND, 'No table with that code is online.'));
        else if (SIGNALLING_ERRORS.has(err?.type)) done(networkError());
      };
      // The host answered our offer: the table exists and is awake. Now WebRTC looks for a path.
      const onSignal = () => {
        if (pc.signalingState === 'stable' && pc.remoteDescription) reach('negotiate');
      };
      const onIce = () => {
        const st = pc.iceConnectionState;
        if (st === 'checking') reach('negotiate');
        else if (st === 'connected' || st === 'completed') reach('channel');
        else if (st === 'failed') done(noPath());
      };
      pc?.addEventListener?.('signalingstatechange', onSignal);
      pc?.addEventListener?.('iceconnectionstatechange', onIce);
      peer.on('error', onPeerError);
      dc.once('open', async () => {
        reach('channel');
        link.path = await selectedPath(pc);
        if (settled) return;
        onStage('channel', 'ok', { path: link.path });
        done(null);
      });
      // Before opening, a failed negotiation emits an error but no 'close'. PeerJS reports ICE
      // failure this way ('negotiation-failed') before our own ICE listener hears of it.
      dc.on('error', (err) => {
        if (err?.type === 'negotiation-failed' || pc?.iceConnectionState === 'failed') done(noPath());
        else done(stage === 'channel' ? new TransportError(ErrorCode.CHANNEL, "The game channel didn't open.") : networkError());
      });
    });
  }

  /**
   * The phone's own Peer (a random id), reused while it stays registered. One that lost the
   * service is replaced rather than reconnected: its id is worth nothing, and the service may not
   * confirm a reconnect to an id it still holds.
   */
  function readyClientPeer(deadline) {
    if (destroyed) return Promise.reject(closedError());
    if (clientPeer?.open && !clientPeer.destroyed) return Promise.resolve(clientPeer);
    // Calls that share one attempt get the most generous of their deadlines.
    clientDeadline = Math.max(clientDeadline, deadline);
    clientReady ??= (async () => {
      try {
        const Peer = await peerClass();
        if (clientPeer) {
          try {
            clientPeer.destroy();
          } catch {
            // Already gone.
          }
          clientPeer = null;
        }
        const { options } = await optionsFor();
        if (destroyed) throw closedError();
        clientPeer = new Peer(options);
        clientPeer.on('error', () => {}); // reported through the waits below
        await waitOpen(clientPeer, Math.max(1, Math.min(clientDeadline - Date.now(), openTimeoutMs)));
        return clientPeer;
      } catch (e) {
        // Start afresh next time.
        try {
          clientPeer?.destroy();
        } catch {
          // Already gone.
        }
        clientPeer = null;
        throw e instanceof TransportError ? e : networkError();
      } finally {
        clientReady = null;
        clientDeadline = 0;
      }
    })();
    return clientReady;
  }

  function destroy() {
    if (destroyed) return;
    destroyed = true;
    for (const close of [...closers]) close();
    try {
      clientPeer?.destroy();
    } catch {
      // Already gone.
    }
    clientPeer = null;
  }

  return { listen, connect, destroy };
}

function waitOpen(peer, ms) {
  if (peer.open) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const finish = (err) => {
      clearTimeout(timer);
      peer.off('open', onOpen);
      peer.off('error', onError);
      peer.off('close', onFail);
      peer.off('disconnected', onFail);
      if (err) reject(err);
      else resolve();
    };
    const onOpen = () => finish(null);
    const onFail = () => finish(networkError());
    const onError = (err) => {
      if (err?.type === 'browser-incompatible') finish(unsupported());
      else if (SIGNALLING_ERRORS.has(err?.type) || err?.type === 'unavailable-id') finish(networkError());
    };
    const timer = setTimeout(() => finish(new TransportError(ErrorCode.TIMEOUT, "Couldn't reach the connection service.")), ms);
    peer.on('open', onOpen);
    peer.on('error', onError);
    peer.on('close', onFail);
    peer.on('disconnected', onFail);
  });
}

/**
 * How long until a host should next check its relay credentials (`ice` is the provider's last
 * result): soon after a failed request, at half the remaining lifetime of short-lived credentials,
 * and otherwise every `maxMs`.
 */
export function nextIceCheck(ice, maxMs = ICE_REFRESH_EVERY_MS, now = Date.now()) {
  // A failed request (also one that kept still-valid credentials) is retried soon.
  if (!ice || (ice.error && ice.error !== 'not-configured')) return Math.min(maxMs, ICE_RETRY_MS);
  if (!ice.relay || !Number.isFinite(ice.expiresAt)) return maxMs;
  return Math.min(maxMs, Math.max(ICE_MIN_CHECK_MS, (ice.expiresAt - now) / 2));
}

/** Tags a connect failure with the stage it happened at (unless it already has one). */
function atStage(err, stage) {
  const e = err instanceof TransportError ? err : networkError();
  if (!e.stage) e.stage = stage;
  return e;
}

/** What a connect attempt that ran out of time was waiting for. */
function timeoutFor(stage) {
  if (stage === 'lookup') return new TransportError(ErrorCode.NO_ANSWER, "The table didn't answer. The host's phone may be asleep or still reconnecting.");
  if (stage === 'negotiate') return new TransportError(ErrorCode.NO_PATH, "The phones couldn't find a network path to each other in time.");
  return new TransportError(ErrorCode.CHANNEL, "The game channel didn't open in time.");
}

/** How a connection is routed: through the relay or directly (from WebRTC's statistics). */
export async function selectedPath(pc) {
  if (!pc?.getStats) return null;
  try {
    const stats = await pc.getStats();
    let pair = null;
    stats.forEach((s) => {
      if (s.type === 'transport' && s.selectedCandidatePairId) pair = stats.get(s.selectedCandidatePairId) ?? pair;
    });
    if (!pair) {
      stats.forEach((s) => {
        if (s.type === 'candidate-pair' && (s.selected || (s.nominated && s.state === 'succeeded'))) pair = s;
      });
    }
    if (!pair) return null;
    const local = stats.get(pair.localCandidateId);
    const remote = stats.get(pair.remoteCandidateId);
    const relay = local?.candidateType === 'relay' || remote?.candidateType === 'relay';
    return {
      kind: relay ? 'relay' : 'direct',
      local: local?.candidateType ?? null,
      remote: remote?.candidateType ?? null,
      protocol: local?.relayProtocol ?? local?.protocol ?? null,
    };
  } catch {
    return null;
  }
}

/** Records how an incoming connection is routed, once it opens (host side, for diagnostics). */
function watchPath(dc, link) {
  const read = async () => {
    link.path = await selectedPath(dc.peerConnection);
  };
  if (dc.open) read();
  else dc.once('open', read);
}

/** Wraps a PeerJS DataConnection as a Link (see transport.js). Data handlers attach at once so nothing is missed. */
function makeLink(dc, maxChars) {
  const messages = listeners();
  const closes = listeners();
  const backlog = [];
  const reassembler = new Reassembler(maxChars);
  let closed = false;
  const end = () => {
    if (closed) return;
    closed = true;
    closes.emit();
    closes.clear();
    messages.clear();
  };
  dc.on('data', (data) => {
    if (closed || typeof data !== 'string') return; // only text frames are ours
    let text;
    try {
      text = reassembler.push(data);
    } catch {
      link.close();
      return;
    }
    if (text == null) return;
    if (messages.size === 0) backlog.push(text);
    else messages.emit(text);
  });
  dc.on('close', end);
  const link = {
    send(text) {
      if (closed || !dc.open || typeof text !== 'string') return false;
      try {
        for (const frame of toFrames(text)) dc.send(frame);
        return true;
      } catch {
        return false;
      }
    },
    close() {
      if (closed) return;
      try {
        dc.close();
      } catch {
        // Already gone.
      }
      end();
    },
    onMessage(cb) {
      const off = messages.add(cb);
      if (backlog.length) {
        queueMicrotask(() => {
          for (const text of backlog.splice(0)) messages.emit(text);
        });
      }
      return off;
    },
    onClose(cb) {
      if (closed) {
        queueMicrotask(cb);
        return () => {};
      }
      return closes.add(cb);
    },
    isClosed: () => closed,
    path: null,
  };
  return link;
}

/**
 * Calls `fn({reason, awayMs})` when the browser comes back online ('online') or the page becomes
 * visible again ('visible'; awayMs is how long it was hidden).
 */
function onWake(fn) {
  if (typeof window === 'undefined' || typeof document === 'undefined' || !window.addEventListener) return () => {};
  const win = window;
  const doc = document;
  let hiddenAt = doc.visibilityState === 'hidden' ? Date.now() : null;
  const online = () => fn({ reason: 'online', awayMs: 0 });
  const visibility = () => {
    if (doc.visibilityState === 'hidden') {
      hiddenAt ??= Date.now();
      return;
    }
    const awayMs = hiddenAt == null ? 0 : Date.now() - hiddenAt;
    hiddenAt = null;
    fn({ reason: 'visible', awayMs });
  };
  // Android Chrome freezes background pages: a page unfrozen by the browser (or restored from the
  // back/forward cache) counts as coming back, for as long as it was frozen.
  const freeze = () => {
    hiddenAt ??= Date.now();
  };
  const resume = () => {
    const awayMs = hiddenAt == null ? 0 : Date.now() - hiddenAt;
    if (doc.visibilityState === 'hidden') return;
    hiddenAt = null;
    fn({ reason: 'visible', awayMs });
  };
  win.addEventListener('online', online);
  doc.addEventListener('visibilitychange', visibility);
  doc.addEventListener('freeze', freeze);
  doc.addEventListener('resume', resume);
  win.addEventListener('pageshow', resume);
  return () => {
    win.removeEventListener('online', online);
    doc.removeEventListener('visibilitychange', visibility);
    doc.removeEventListener('freeze', freeze);
    doc.removeEventListener('resume', resume);
    win.removeEventListener('pageshow', resume);
  };
}
