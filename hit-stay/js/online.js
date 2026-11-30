// Online play as the UI sees it: one store wrapping either a HostSession (this phone runs the
// table and plays seat 1) or a ClientSession (this phone joined someone else's table).
import { safeStorage } from './flow.js';

export const INPUT_LOCK_MS = 450;
const PENDING_MAX_MS = 4000;
const NAME_KEY = 'hitstay.net.name';
const ID_KEY = 'hitstay.net.clientId';
const LAST_JOIN_KEY = 'hitstay.net.lastJoin';
/** Where HostSession saves its table (HOST_STORAGE_KEY in net/host.js, which loads lazily). */
const HOST_SAVE_KEY = 'hitstay.net.host';
/** A table you joined is rejoined automatically after a reload within this time. */
const REJOIN_WINDOW_MS = 3 * 60 * 60 * 1000;

const now = () => (globalThis.performance?.now ? performance.now() : Date.now());

function randomId() {
  const c = globalThis.crypto;
  if (c?.randomUUID) return c.randomUUID();
  const b = c?.getRandomValues ? c.getRandomValues(new Uint8Array(16)) : Uint8Array.from({ length: 16 }, () => Math.random() * 256);
  return [...b].map((x) => x.toString(16).padStart(2, '0')).join('');
}

/** Loads the network modules only when online play is used (PeerJS is ~100 KB). */
async function loadNet() {
  const [host, client, transport, ice, config] = await Promise.all([
    import('./net/host.js'),
    import('./net/client.js'),
    import('./net/transport-peer.js'),
    import('./net/ice.js'),
    import('./net/ice-config.js'),
  ]);
  const peerOptions = devPeerOptions();
  // One credential provider for the host and the guests alike.
  const iceProvider = ice.createIceProvider({ endpoint: ice.iceEndpointFor(config.ICE_ENDPOINT) });
  const forceRelay = relayOnly();
  return {
    HostSession: host.HostSession,
    ClientSession: client.ClientSession,
    iceProvider,
    forceRelay,
    createTransport: () => transport.createPeerTransport({ iceProvider, forceRelay, ...(peerOptions ? { peerOptions } : {}) }),
  };
}

/** `?relay=1`: every connection goes through the TURN relay (a diagnostic, and the relay test). */
export function relayOnly() {
  try {
    return new URLSearchParams(location.search).get('relay') === '1';
  } catch {
    return false;
  }
}


/**
 * Local testing only: on localhost, `?peer=127.0.0.1:9000` uses a local PeerJS server instead of
 * the public one. Ignored on the real site.
 */
function devPeerOptions() {
  try {
    if (!['localhost', '127.0.0.1'].includes(location.hostname)) return null;
    const v = new URLSearchParams(location.search).get('peer');
    if (!v) return null;
    const [host, port] = v.split(':');
    return { host, port: Number(port) || 9000, path: '/', secure: false };
  } catch {
    return null;
  }
}

/**
 * Whether the online screen should say "Couldn't join" and show the join stage that failed: a
 * join that ended without ever reaching the lobby. A player who was seated and later lost the
 * table still has their last snapshot, and gets the plain "Connection lost" message instead.
 */
export function showsJoinFailure({ ended, snapshot, progress, link }) {
  return !!(ended && !snapshot && progress && (link?.stage || progress.failed) && !progress.stages?.snapshot?.startsWith('ok'));
}

export class OnlineTable {
  constructor(storage = safeStorage(), { load = loadNet } = {}) {
    this.storage = storage;
    this.load = load;
    this.listeners = new Set();
    this.host = null;
    this.client = null;
    this.unsubs = [];
    this.inputOpenAt = 0;
    this.lastScreen = null;
    /** Bumped whenever this phone starts or leaves a table, so late results of older attempts are dropped. */
    this.gen = 0;
    /** Bumped when a startup restore starts or is cancelled. */
    this.restoreToken = 0;
    this.clientTransport = null;
    this.state = {
      role: 'none', // 'none' | 'host' | 'client'
      opening: false,
      /** Reopening this phone's table after a reload (the table shows meanwhile). */
      resuming: false,
      /** Deciding after a reload whether to reopen a table or rejoin one: 'host' | 'guest' | null. */
      restoring: null,
      /** A guest's move is on its way to the host. */
      pending: false,
      snapshot: null,
      link: null, // client: {state, attempt?, title?, reason?, stage?}; host: {state:'open'|'reconnecting'|'error'|'closed', message?}
      /** A guest's join steps: {attempt, stages: {lookup..snapshot: 'pending'|'active'|'ok'|'failed'}, failed, path, waiting}. */
      progress: null,
      /** Whether a TURN relay is available: {relay, error}; null until online play loads. */
      ice: null,
      code: null,
      error: null,
      name: this.read(NAME_KEY) ?? '',
    };
    this.clientId = this.read(ID_KEY);
    if (!this.clientId) {
      this.clientId = randomId();
      this.write(ID_KEY, this.clientId);
    }
  }

  subscribe(fn) {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  set(patch) {
    this.state = { ...this.state, ...patch };
    // For end-to-end tests: whether a move is waiting for the host's answer, exposed at once
    // (not after the next render).
    if ('pending' in patch && typeof document !== 'undefined') document.documentElement.dataset.pending = this.state.pending ? '1' : '0';
    for (const fn of this.listeners) fn(this.state);
  }

  read(k) {
    try { return this.storage.getItem(k); } catch { return null; }
  }

  write(k, v) {
    try { if (v == null) this.storage.removeItem(k); else this.storage.setItem(k, v); } catch { /* ignore */ }
  }

  setName(n) {
    const name = n.slice(0, 16);
    this.set({ name });
    this.write(NAME_KEY, name.trim());
  }

  // ---------------------------------------------------------------- hosting

  async openTable() {
    // Never replace a saved table while it's being restored after a reload.
    if (this.state.role !== 'none' || this.state.opening || this.state.restoring) return;
    const gen = ++this.gen;
    const hostName = this.state.name.trim() || 'Host';
    this.lastScreen = null;
    this.set({ opening: true, resuming: false, error: null, role: 'host', link: { state: 'opening' }, snapshot: null, code: null, pending: false });
    let session = null;
    try {
      const net = await this.load();
      if (gen !== this.gen) return; // left while loading
      session = new net.HostSession({ hostName, transport: net.createTransport(), storage: this.storage });
      net.iceProvider.get().then((v) => { if (gen === this.gen) this.set({ ice: { relay: v.relay, error: v.error } }); });
      this.attachHost(session);
      const { code } = await session.open();
      if (gen !== this.gen || this.host !== session) return; // left while opening
      this.set({ code, opening: false });
    } catch (e) {
      if (gen !== this.gen) {
        try { session?.dispose?.(); } catch { /* already gone */ }
        return;
      }
      this.teardown();
      this.lastScreen = null;
      this.set({ role: 'none', opening: false, link: null, snapshot: null, code: null, error: readable(e, "Couldn't open a table. Check your internet connection and try again.") });
    }
  }

  /**
   * After a reload: reopen this phone's table under the same code, if it was hosting one. The
   * table shows straight away; re-registering the code can take up to a minute if the old
   * registration hasn't expired yet.
   */
  async resumeHosting() {
    if (this.state.role !== 'none') return false;
    const gen = ++this.gen;
    let net;
    try { net = await this.load(); } catch { return false; }
    let session = null;
    try {
      session = net.HostSession.load({ storage: this.storage, transport: net.createTransport() });
    } catch {
      session = null;
    }
    if (session && (this.state.role !== 'none' || gen !== this.gen)) {
      try { session.dispose?.(); } catch { /* already gone */ }
      return false;
    }
    if (!session) return false;
    // The table shows from here on (with a "Reopening…" banner) instead of the restore screen.
    this.set({ role: 'host', opening: true, resuming: true, restoring: null, error: null, link: { state: 'opening' }, code: session.code ?? null });
    this.attachHost(session);
    try {
      await session.open();
      if (gen === this.gen && this.host === session) this.set({ opening: false, resuming: false });
    } catch (e) {
      if (gen !== this.gen || this.host !== session) return true;
      this.teardown();
      this.lastScreen = null;
      this.set({ role: 'none', opening: false, resuming: false, link: null, snapshot: null, code: null, error: readable(e, "Couldn't reopen your table. Check your internet connection and try again.") });
    }
    return true;
  }

  attachHost(session) {
    this.host = session;
    this.unsubs.push(session.subscribe((snap) => this.publish(snap)));
    this.unsubs.push(session.onStatus((s) => {
      this.set({ link: s });
      if (session.code && session.code !== this.state.code) this.set({ code: session.code });
    }));
  }

  updateSettings(settings, randomFirst) { this.hostCall((h) => h.updateSettings(settings, randomFirst)); }
  shuffleSeats() { this.hostCall((h) => h.shuffleSeats()); }
  startGame() { this.hostCall((h) => h.startGame()); }
  roll() { this.hostCall((h) => h.roll()); }
  deal() { this.hostCall((h) => h.deal()); }
  nextRound() { this.hostCall((h) => h.nextRound()); }
  playAgain() { this.hostCall((h) => h.playAgain()); }

  /** Keeps the game moving when the player it waits on has dropped out, as seen on `from`. */
  actForAbsent(from, seatId) {
    const r = from.game?.round;
    if (!r) return;
    this.hostCall((h) => h.actForAbsent(seatId, r.number, from.seq));
  }

  hostCall(fn) {
    if (!this.host || this.locked()) return;
    fn(this.host);
  }

  // ---------------------------------------------------------------- joining

  /**
   * After a reload: reopen this phone's table, or rejoin the table it was seated at. Decided at
   * once, so the Host/Join choices never show while a saved table is coming back.
   */
  async restore() {
    if (this.state.role !== 'none' || this.state.restoring) return false;
    const code = this.recentJoin();
    const canRejoin = !!code && this.state.name.trim().length > 0;
    if (!this.hasSavedHost() && !canRejoin) return false;
    const token = ++this.restoreToken;
    this.set({ restoring: this.hasSavedHost() ? 'host' : 'guest' });
    try {
      if (await this.resumeHosting()) return true;
      if (token !== this.restoreToken) return false; // cancelled meanwhile
      if (canRejoin && this.state.role === 'none') {
        this.set({ restoring: 'guest' });
        await this.join(code, { rejoin: true, restoring: true });
        return true;
      }
      return false;
    } finally {
      if (token === this.restoreToken) this.set({ restoring: null });
    }
  }

  /**
   * Cancel on "Reopening your table…" / "Rejoining the table…": stop, and forget the saved table
   * or seat so it doesn't come back on the next load.
   */
  cancelRestore() {
    if (!this.state.restoring) return;
    this.restoreToken++;
    this.write(LAST_JOIN_KEY, null);
    this.write(HOST_SAVE_KEY, null);
    this.leave();
  }

  /** `rejoin`: this phone was seated at that table before a reload, so keep trying for longer. */
  async join(code, { rejoin = false, restoring = false } = {}) {
    if (this.state.role !== 'none' || (this.state.restoring && !restoring)) return;
    const gen = ++this.gen;
    const name = this.state.name.trim() || 'Player';
    this.lastScreen = null;
    this.pendingFrom = null;
    this.set({ role: 'client', error: null, link: { state: 'connecting' }, code, snapshot: null, pending: false, opening: false, resuming: false, progress: null });
    mark('netPath', '');
    mark('netFailed', '');
    try {
      const net = await this.load();
      if (gen !== this.gen || this.state.role !== 'client') return;
      const transport = net.createTransport();
      const session = new net.ClientSession({ code, clientId: this.clientId, name, transport, rejoin });
      this.client = session;
      this.clientTransport = transport;
      this.unsubs.push(session.subscribe((snap) => this.publish(snap)));
      this.unsubs.push(session.onProgress((progress) => {
        if (gen !== this.gen) return;
        this.set({ progress });
        mark('netPath', progress.path?.kind ?? '');
        mark('netPathProtocol', progress.path?.protocol ?? '');
        mark('netFailed', progress.failed?.stage ?? '');
      }));
      net.iceProvider.get().then((v) => { if (gen === this.gen) this.set({ ice: { relay: v.relay, error: v.error } }); });
      this.unsubs.push(session.onLink((link) => {
        if (gen !== this.gen) return;
        this.set({ link });
        if (link.state === 'online') {
          this.write(LAST_JOIN_KEY, JSON.stringify({ code, at: Date.now() }));
          // Seated at someone else's table: a table this phone hosted earlier is over.
          this.write(HOST_SAVE_KEY, null);
        }
        if (link.state === 'refused' || link.state === 'ended') {
          this.write(LAST_JOIN_KEY, null);
          this.releaseTransport(transport);
        }
      }));
      session.start();
    } catch (e) {
      if (gen !== this.gen) return;
      this.teardown();
      this.set({ role: 'none', link: null, error: readable(e, "Couldn't load online play. Check your internet connection.") });
    }
  }

  /** "Try again" after a failed join: the same code, from the start. */
  retryJoin() {
    const code = this.state.code;
    if (this.state.role !== 'client' || !code) return;
    this.leave();
    this.join(code);
  }

  /** Closes a guest's connection to the matchmaking service once its goodbye has gone out. */
  releaseTransport(transport) {
    if (!transport) return;
    if (this.clientTransport === transport) this.clientTransport = null;
    setTimeout(() => { try { transport.destroy(); } catch { /* already gone */ } }, 800);
  }

  /** Whether this phone was hosting a table when the page was last closed (see net/host.js). */
  hasSavedHost() {
    return !!this.read(HOST_SAVE_KEY);
  }

  /** A table this phone joined shortly before a reload, if any. */
  recentJoin() {
    try {
      const j = JSON.parse(this.read(LAST_JOIN_KEY) || 'null');
      if (j?.code && Date.now() - j.at < REJOIN_WINDOW_MS) return j.code;
    } catch { /* ignore */ }
    return null;
  }

  // ---------------------------------------------------------------- moves (both roles)

  /** Plays `action` from the screen that showed `from`; the host ignores it if the game moved on. */
  act(from, action) {
    const r = from.game?.round;
    if (!r || this.locked() || this.state.pending) return;
    if (this.host) {
      this.host.act(action, r.number, from.seq);
      return;
    }
    // A guest's move takes a round trip: show it as sent (and ignore more taps) until the host
    // answers with a new snapshot, or for a few seconds if the answer never comes.
    if (this.client?.act(action, r.number, from.seq)) {
      this.pendingFrom = { stage: from.stage, round: r.number, seq: from.seq };
      clearTimeout(this.pendingTimer);
      this.pendingTimer = setTimeout(() => { this.pendingFrom = null; this.set({ pending: false }); }, PENDING_MAX_MS);
      this.set({ pending: true });
    }
  }

  /** "Leave/Close table" on the final standings, which sits where the previous button was. */
  leaveFinished() {
    if (!this.locked()) this.leave();
  }

  /** Leaves the table (the host closes it for everyone). */
  leave() {
    this.gen++;
    if (this.host) this.host.close();
    if (this.client) {
      this.client.leave();
      this.write(LAST_JOIN_KEY, null);
      this.releaseTransport(this.clientTransport);
    }
    this.teardown();
    this.lastScreen = null;
    this.pendingFrom = null;
    clearTimeout(this.pendingTimer);
    this.set({ role: 'none', opening: false, resuming: false, restoring: null, pending: false, snapshot: null, link: null, code: null, error: null, progress: null });
  }

  clearError() {
    this.set({ error: null });
  }

  teardown() {
    for (const u of this.unsubs) { try { u(); } catch { /* ignore */ } }
    this.unsubs = [];
    this.host = null;
    this.client = null;
  }

  locked() {
    return now() < this.inputOpenAt;
  }

  /**
   * Buttons sit where the previous screen's buttons were: ignore taps briefly after each stage
   * change and, at the table, after every move (your turn can arrive under your finger).
   */
  publish(s) {
    const step = s.stage === 'TABLE' ? s.seq : s.stage === 'CHOOSING' && s.chosen?.includes(s.you) ? -2 : -1;
    const key = `${s.stage}:${s.game?.round?.number ?? ''}:${step}`;
    if (key !== this.lastScreen) {
      this.lastScreen = key;
      this.inputOpenAt = now() + INPUT_LOCK_MS;
    }
    // A guest's move is answered once the game has moved on from where it was made. While
    // everyone chooses, other players' choices arrive too: only this phone's own choice counts.
    const p = this.pendingFrom;
    const answered = !p || s.stage !== p.stage || s.game?.round?.number !== p.round
      || (s.stage === 'CHOOSING' ? !!s.chosen?.includes(s.you) : s.seq !== p.seq);
    if (answered) {
      clearTimeout(this.pendingTimer);
      this.pendingFrom = null;
    }
    this.set(answered ? { snapshot: s, pending: false } : { snapshot: s });
  }
}

/** Exposes connection facts on <html data-…> for end-to-end tests and remote debugging. */
function mark(key, value) {
  if (typeof document !== 'undefined') document.documentElement.dataset[key] = value;
}

/** Shows only messages written for players; a browser's own errors get the friendly fallback. */
function readable(e, fallback) {
  const m = e?.message;
  const ours = e?.readable === true || e?.name === 'TransportError';
  return ours && typeof m === 'string' && m.length > 0 && m.length < 200 ? m : fallback;
}
