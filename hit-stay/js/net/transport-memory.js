// An in-memory transport with the same interface as transport-peer.js (see transport.js), for
// tests and for trying online play in a single page. Delivery is asynchronous and ordered, with a
// configurable latency, and the test controls simulate a phone losing its connection, a host tab
// being killed, a silent network path, and so on.

import { ErrorCode, TransportError, listeners } from './transport.js';

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

export class MemoryNetwork {
  constructor({ latency = 1 } = {}) {
    this.latency = latency;
    /** Test control: WebRTC finds no network path (connect fails at the 'negotiate' stage). */
    this.noPath = false;
    /** Test control: links report being routed through a relay. */
    this.relay = false;
    /** id -> MemoryListener */
    this.registry = new Map();
  }

  /** A new transport (one per simulated device or browser tab). */
  transport() {
    return new MemoryTransport(this);
  }

  /** Whether a live listener holds `id`. */
  isListening(id) {
    const l = this.registry.get(id);
    return l != null && !l.dead;
  }
}

/** One page's in-memory network for the debug mode. */
export const debugNetwork = new MemoryNetwork({ latency: 20 });
export const createMemoryTransport = (network = debugNetwork) => network.transport();

class MemoryTransport {
  #net;
  #listeners = new Set();
  #links = new Set();
  #destroyed = false;
  #offline = false;

  constructor(net) {
    this.#net = net;
  }

  get network() {
    return this.#net;
  }

  async listen(id, { maxMessageChars = Infinity } = {}) {
    await sleep(this.#net.latency);
    this.#check();
    if (this.#net.registry.has(id)) throw new TransportError(ErrorCode.ID_TAKEN, 'That table code is already in use.');
    const l = new MemoryListener(this, id, maxMessageChars);
    this.#net.registry.set(id, l);
    this.#listeners.add(l);
    return l.api;
  }

  async connect(id, { maxMessageChars = Infinity, onStage = () => {} } = {}) {
    onStage('lookup', 'active');
    await sleep(this.#net.latency);
    try {
      this.#check();
    } catch (e) {
      e.stage = 'lookup';
      throw e;
    }
    const l = this.#net.registry.get(id);
    if (l == null || l.dead) throw new TransportError(ErrorCode.NOT_FOUND, 'No table with that code is online.', 'lookup');
    onStage('lookup', 'ok');
    onStage('negotiate', 'active');
    if (this.#net.noPath) throw new TransportError(ErrorCode.NO_PATH, "The phones couldn't find a network path to each other.", 'negotiate');
    onStage('negotiate', 'ok');
    onStage('channel', 'active');
    const mine = new MemoryLink(this.#net, maxMessageChars, (x) => this.#links.delete(x));
    const theirs = new MemoryLink(this.#net, l.maxMessageChars, (x) => l.owner._forget(x));
    mine.other = theirs;
    theirs.other = mine;
    this.#links.add(mine);
    l.owner._adopt(theirs);
    // The host learns about the link at about the same time the phone's end opens.
    setTimeout(() => l.accept(theirs), this.#net.latency);
    const path = { kind: this.#net.relay ? 'relay' : 'direct', local: this.#net.relay ? 'relay' : 'host', remote: 'host', protocol: 'udp' };
    mine.api.path = path;
    theirs.api.path = path;
    onStage('channel', 'ok', { path });
    return mine.api;
  }

  /** The tab is gone: links die without a goodbye and listeners vanish (their ids stay taken for `holdIdMs`). */
  destroy({ holdIdMs = 0 } = {}) {
    if (this.#destroyed) return;
    this.#destroyed = true;
    this.cutLinks();
    for (const l of this.#listeners) l.die(holdIdMs);
    this.#listeners.clear();
  }

  // ---- test controls

  /** Every open link of this device drops at once (as when a phone loses its network). */
  cutLinks() {
    for (const link of [...this.#links]) link.cut();
  }

  /** Every open link silently stops carrying messages in both directions, without closing. */
  freezeLinks() {
    for (const link of this.#links) link.frozen = true;
  }

  /** Offline: links drop, listeners report 'reconnecting', and nothing new can be opened until back online. */
  setOffline(offline) {
    if (this.#offline === offline) return;
    this.#offline = offline;
    if (offline) this.cutLinks();
    for (const l of this.#listeners) l.statuses.emit(offline ? { state: 'reconnecting' } : { state: 'open' });
  }

  /** The listeners lose their ids for good (as when the signalling server gives them away). */
  loseListeners() {
    for (const l of [...this.#listeners]) {
      this.#listeners.delete(l);
      l.die(0);
      l.statuses.emit({ state: 'lost', message: 'The table code was lost.' });
    }
  }

  _adopt(link) {
    this.#links.add(link);
  }

  _forget(link) {
    this.#links.delete(link);
  }

  _dropListener(l) {
    this.#listeners.delete(l);
  }

  #check() {
    if (this.#destroyed) throw new TransportError(ErrorCode.CLOSED, 'The connection was closed.');
    if (this.#offline) throw new TransportError(ErrorCode.NETWORK, "Couldn't reach the network.");
  }
}

class MemoryListener {
  #pending = [];
  #conns = listeners();

  constructor(owner, id, maxMessageChars) {
    this.owner = owner;
    this.id = id;
    this.maxMessageChars = maxMessageChars;
    this.closed = false;
    this.dead = false;
    this.statuses = listeners();
    this.api = {
      id,
      onConnection: (cb) => {
        const off = this.#conns.add(cb);
        const waiting = this.#pending.splice(0);
        for (const link of waiting) queueMicrotask(() => this.accept(link));
        return off;
      },
      onStatus: (cb) => this.statuses.add(cb),
      close: () => this.close(),
    };
  }

  accept(link) {
    if (this.closed || this.dead) {
      link.close();
      return;
    }
    if (link.closed) return;
    if (this.#conns.size === 0) this.#pending.push(link);
    else this.#conns.emit(link.api);
  }

  close() {
    if (this.closed) return;
    this.closed = true;
    this.owner._dropListener(this);
    this.#unregister();
  }

  die(holdIdMs) {
    this.dead = true;
    this.closed = true;
    if (holdIdMs > 0) setTimeout(() => this.#unregister(), holdIdMs);
    else this.#unregister();
  }

  #unregister() {
    const reg = this.owner.network.registry;
    if (reg.get(this.id) === this) reg.delete(this.id);
  }
}

class MemoryLink {
  #net;
  #onEnd;
  #messages = listeners();
  #closes = listeners();
  #backlog = [];
  #closeFired = false;

  constructor(net, maxMessageChars, onEnd) {
    this.#net = net;
    this.#onEnd = onEnd;
    this.maxMessageChars = maxMessageChars;
    this.other = null;
    this.closed = false;
    this.frozen = false;
    this.api = {
      send: (text) => this.send(text),
      close: () => this.close(),
      onMessage: (cb) => {
        const off = this.#messages.add(cb);
        if (this.#backlog.length) {
          queueMicrotask(() => {
            const waiting = this.#backlog.splice(0);
            for (const text of waiting) this.#messages.emit(text);
          });
        }
        return off;
      },
      onClose: (cb) => {
        if (this.#closeFired) {
          queueMicrotask(cb);
          return () => {};
        }
        return this.#closes.add(cb);
      },
    };
  }

  send(text) {
    if (this.closed || typeof text !== 'string') return false;
    const other = this.other;
    if (this.frozen || other.frozen) return true;
    setTimeout(() => other.#receive(text), this.#net.latency);
    return true;
  }

  #receive(text) {
    if (this.closed || this.frozen) return;
    if (text.length > this.maxMessageChars) {
      this.close();
      return;
    }
    if (this.#messages.size === 0) this.#backlog.push(text);
    else this.#messages.emit(text);
  }

  /** Closes this end; the other end hears of it after anything already sent to it. */
  close() {
    if (this.closed) return;
    this.#end();
    const other = this.other;
    setTimeout(() => other.#remoteClosed(), this.#net.latency);
  }

  /** Both ends drop now; messages still in flight are lost. */
  cut() {
    if (!this.closed) this.#end();
    if (!this.other.closed) this.other.#end();
  }

  #remoteClosed() {
    if (!this.closed) this.#end();
  }

  #end() {
    this.closed = true;
    this.#onEnd(this);
    setTimeout(() => {
      this.#closeFired = true;
      this.#closes.emit();
      this.#closes.clear();
    }, 0);
  }
}
