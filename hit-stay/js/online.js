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
  const [host, client, transport] = await Promise.all([
    import('./net/host.js'),
    import('./net/client.js'),
    import('./net/transport-peer.js'),
  ]);
  const peerOptions = devPeerOptions();
  return {
    HostSession: host.HostSession,
    ClientSession: client.ClientSession,
    createTransport: () => transport.createPeerTransport(peerOptions ? { peerOptions } : {}),
  };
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
    this.state = {
      role: 'none', // 'none' | 'host' | 'client'
      opening: false,
      /** A guest's move is on its way to the host. */
      pending: false,
      snapshot: null,
      link: null, // client: {state, attempt?, title?, reason?}; host: {state:'open'|'reconnecting'|'error'|'closed', message?}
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
    if (this.state.role !== 'none' || this.state.opening) return;
    const hostName = this.state.name.trim() || 'Host';
    this.set({ opening: true, error: null, role: 'host', link: { state: 'opening' } });
    try {
      const net = await this.load();
      const session = new net.HostSession({ hostName, transport: net.createTransport(), storage: this.storage });
      this.attachHost(session);
      const { code } = await session.open();
      if (this.host !== session) return; // left while opening
      this.set({ code, opening: false });
    } catch (e) {
      this.teardown();
      this.set({ role: 'none', opening: false, link: null, error: readable(e, "Couldn't open a table. Check your internet connection and try again.") });
    }
  }

  /**
   * After a reload: reopen this phone's table under the same code, if it was hosting one. The
   * table shows straight away; re-registering the code can take up to a minute if the old
   * registration hasn't expired yet.
   */
  async resumeHosting() {
    if (this.state.role !== 'none') return false;
    let net;
    try { net = await this.load(); } catch { return false; }
    let session = null;
    try {
      session = net.HostSession.load({ storage: this.storage, transport: net.createTransport() });
    } catch {
      session = null;
    }
    if (!session || this.state.role !== 'none') return false;
    this.set({ role: 'host', opening: true, error: null, link: { state: 'opening' }, code: session.code ?? null });
    this.attachHost(session);
    try {
      await session.open();
      if (this.host === session) this.set({ opening: false });
    } catch (e) {
      if (this.host !== session) return true;
      this.teardown();
      this.set({ role: 'none', opening: false, link: null, snapshot: null, error: readable(e, "Couldn't reopen your table. Check your internet connection and try again.") });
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

  async join(code) {
    if (this.state.role !== 'none') return;
    const name = this.state.name.trim() || 'Player';
    this.set({ role: 'client', error: null, link: { state: 'connecting' }, code });
    try {
      const net = await this.load();
      if (this.state.role !== 'client') return;
      const session = new net.ClientSession({ code, clientId: this.clientId, name, transport: net.createTransport() });
      this.client = session;
      this.unsubs.push(session.subscribe((snap) => this.publish(snap)));
      this.unsubs.push(session.onLink((link) => {
        this.set({ link });
        if (link.state === 'online') this.write(LAST_JOIN_KEY, JSON.stringify({ code, at: Date.now() }));
        if (link.state === 'refused' || link.state === 'ended') this.write(LAST_JOIN_KEY, null);
      }));
      session.start();
    } catch (e) {
      this.teardown();
      this.set({ role: 'none', link: null, error: readable(e, "Couldn't load online play. Check your internet connection.") });
    }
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
      clearTimeout(this.pendingTimer);
      this.pendingTimer = setTimeout(() => this.set({ pending: false }), PENDING_MAX_MS);
      this.set({ pending: true });
    }
  }

  /** "Leave/Close table" on the final standings, which sits where the previous button was. */
  leaveFinished() {
    if (!this.locked()) this.leave();
  }

  /** Leaves the table (the host closes it for everyone). */
  leave() {
    if (this.host) this.host.close();
    if (this.client) this.client.leave();
    this.write(LAST_JOIN_KEY, null);
    this.teardown();
    this.lastScreen = null;
    clearTimeout(this.pendingTimer);
    this.set({ role: 'none', opening: false, pending: false, snapshot: null, link: null, code: null, error: null });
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
    clearTimeout(this.pendingTimer);
    this.set({ snapshot: s, pending: false });
  }
}

function readable(e, fallback) {
  const m = e?.message;
  return typeof m === 'string' && m.length > 0 && m.length < 200 ? m : fallback;
}
