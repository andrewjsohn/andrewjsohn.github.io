// The online transport: WebRTC data channels between the phones. The free public PeerJS
// signalling server (0.peerjs.com) only introduces them; game messages then flow directly between
// the phones. Implements the interface described in transport.js.
//
// PeerJS's own 'json' serialization refuses messages over ~16 KB, and the final standings carry a
// whole game's history, so links use 'raw' serialization and split long JSON texts into frames
// (see toFrames in transport.js).

import { ErrorCode, Reassembler, TransportError, listeners, toFrames } from './transport.js';

export const PEERJS_URL = new URL('../vendor/peerjs.min.js', import.meta.url).href;

/** Google's public STUN servers let phones behind home routers find a direct path to each other. */
/**
 * Public STUN servers find each phone's address; PeerJS's free relay (TURN) carries the game when
 * two phones can't reach each other directly (strict carrier or corporate networks). The relay
 * only ever sees encrypted WebRTC traffic.
 */
export const ICE_SERVERS = [
  { urls: ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'] },
  { urls: ['turn:eu-0.turn.peerjs.com:3478', 'turn:us-0.turn.peerjs.com:3478'], username: 'peerjs', credential: 'peerjsp' },
];

/** Errors about the connection to the signalling server rather than to one other device. */
const SIGNALLING_ERRORS = new Set(['network', 'server-error', 'socket-error', 'socket-closed', 'ssl-unavailable', 'invalid-key']);
/** Incoming connections still negotiating: beyond this many the oldest is dropped. */
const MAX_PENDING = 8;
const PENDING_OPEN_MS = 20_000;

const networkError = () => new TransportError(ErrorCode.NETWORK, "Couldn't reach the connection service. Check your internet connection.");
const unsupported = () => new TransportError(ErrorCode.UNSUPPORTED, "This browser can't play online. Try an up-to-date Chrome, Safari or Firefox.");
const closedError = () => new TransportError(ErrorCode.CLOSED, 'The connection was closed.');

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
 */
export function createPeerTransport({
  loadPeer = loadPeerJS,
  iceServers = ICE_SERVERS,
  peerOptions = {},
  openTimeoutMs = 15_000,
  reconnectBaseMs = 1000,
  reconnectMaxMs = 10_000,
} = {}) {
  const options = { ...peerOptions, debug: peerOptions.debug ?? 0, config: { iceServers, ...peerOptions.config } };
  const closers = new Set();
  let clientPeer = null;
  let clientReady = null;
  let destroyed = false;

  async function peerClass() {
    if (destroyed) throw closedError();
    const Peer = await loadPeer();
    if (destroyed) throw closedError();
    return Peer;
  }

  async function listen(id, { maxMessageChars = Infinity } = {}) {
    const Peer = await peerClass();
    return new Promise((resolve, reject) => {
      const peer = new Peer(id, options);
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
      const reconnectSoon = (now = false) => {
        clearTimeout(retryTimer);
        const delay = now ? 0 : Math.min(reconnectBaseMs * 2 ** retries, reconnectMaxMs);
        retries++;
        retryTimer = setTimeout(() => {
          if (closed || peer.destroyed || !peer.disconnected) return;
          try {
            peer.reconnect();
          } catch {
            lose();
          }
        }, delay);
      };
      const stopWake = onWake(() => {
        if (!closed && opened && peer.disconnected) {
          retries = 0;
          reconnectSoon(true);
        }
      });
      closers.add(close);

      peer.on('open', () => {
        if (closed) return;
        if (!opened) {
          opened = true;
          clearTimeout(openTimer);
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

  async function connect(id, { timeoutMs = 15_000, maxMessageChars = Infinity } = {}) {
    const peer = await readyClientPeer(timeoutMs);
    return new Promise((resolve, reject) => {
      let dc;
      try {
        dc = peer.connect(id, { reliable: true, serialization: 'raw' });
      } catch {
        dc = null;
      }
      if (!dc) {
        reject(networkError());
        return;
      }
      const link = makeLink(dc, maxMessageChars);
      let settled = false;
      const done = (err) => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        peer.off('error', onPeerError);
        if (err) {
          link.close();
          reject(err);
        } else resolve(link);
      };
      const timer = setTimeout(() => done(new TransportError(ErrorCode.TIMEOUT, "Couldn't reach the table in time.")), timeoutMs);
      const onPeerError = (err) => {
        if (err?.type === 'peer-unavailable' && String(err.message ?? '').includes(id)) done(new TransportError(ErrorCode.NOT_FOUND, 'No table with that code is open.'));
        else if (SIGNALLING_ERRORS.has(err?.type)) done(networkError());
      };
      peer.on('error', onPeerError);
      dc.once('open', () => done(null));
      // Before opening, a failed negotiation emits an error but no 'close'.
      dc.on('error', () => done(networkError()));
    });
  }

  /** The phone's own Peer (a random id), created once and reused across reconnects. */
  function readyClientPeer(timeoutMs) {
    if (destroyed) return Promise.reject(closedError());
    if (clientPeer?.open && !clientPeer.destroyed) return Promise.resolve(clientPeer);
    clientReady ??= (async () => {
      try {
        const Peer = await peerClass();
        if (clientPeer == null || clientPeer.destroyed) {
          clientPeer = new Peer(options);
          clientPeer.on('error', () => {}); // reported through the waits below
        } else if (clientPeer.disconnected) {
          clientPeer.reconnect();
        }
        await waitOpen(clientPeer, Math.min(timeoutMs, openTimeoutMs));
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
  };
  return link;
}

/** Calls `fn` when the browser comes back online or the page becomes visible again. */
function onWake(fn) {
  if (typeof window === 'undefined' || typeof document === 'undefined' || !window.addEventListener) return () => {};
  const visible = () => {
    if (document.visibilityState === 'visible') fn();
  };
  window.addEventListener('online', fn);
  document.addEventListener('visibilitychange', visible);
  return () => {
    window.removeEventListener('online', fn);
    document.removeEventListener('visibilitychange', visible);
  };
}
