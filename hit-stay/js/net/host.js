// Runs the table in the host's browser (port of HostServer.kt): accepts phones through the
// transport, applies their moves to the HostController one at a time, and sends each phone its
// own redacted snapshot after every change. The table is saved to storage after every change, so
// a reloaded host tab can reopen the same room code and the phones find their seats again.

import { HostController } from './host-controller.js';
import {
  HOST_SEAT,
  MAX_CLIENT_MESSAGE,
  PROTOCOL_VERSION,
  ServerMsg,
  Stage,
  decodeClient,
  encode,
  isRoomCode,
  newRoomCode,
  peerIdFor,
  validAction,
} from './protocol.js';
import { ErrorCode, listeners } from './transport.js';

export const HOST_STORAGE_KEY = 'hitstay.net.host';
const SAVE_VERSION = 1;
/** Connections that haven't introduced themselves yet: beyond this many the oldest is dropped. */
const MAX_UNSEATED = 8;
const NEW_CODE_TRIES = 6;

export const HOST_TIMING = Object.freeze({
  /** A device must introduce itself promptly (a deadline, not an idle timeout). */
  helloTimeoutMs: 5000,
  /** Phones ping every 5 s; a connection silent this long is gone. */
  idleTimeoutMs: 20_000,
  sweepEveryMs: 2500,
  /** Lets a goodbye go out before the connection closes. */
  closeGraceMs: 1500,
  /** After a reload, lobby seats whose phones haven't come back by then are freed. */
  resumeGraceMs: 30_000,
  /** Waits between attempts to register the same code again (the old registration can linger). */
  relistenDelaysMs: [500, 1000, 2000, 3000, 5000, 5000, 5000, 10_000, 10_000, 10_000, 10_000],
  /** A saved table older than this is not resumed. */
  maxSaveAgeMs: 24 * 60 * 60 * 1000,
});

/** A message written for players (the UI shows it as is). */
function openError(e) {
  const err = openErrorFor(e);
  err.readable = true;
  return err;
}

function openErrorFor(e) {
  switch (e?.code) {
    case ErrorCode.UNSUPPORTED:
      return new Error("This browser can't play online. Try an up-to-date Chrome, Safari or Firefox.");
    case ErrorCode.ID_TAKEN:
      return new Error("Couldn't get a free table code. Try again.");
    case ErrorCode.CLOSED:
      return new Error('The table was closed.');
    default:
      return new Error("Couldn't open the table online. Check your internet connection and try again.");
  }
}

export class HostSession {
  /** The authoritative table (read-only for callers: use the methods below to change it). */
  controller;

  #transport;
  #storage;
  #storageKey;
  #timing;
  #code;
  #resumed = false;
  #listener = null;
  #listenerOffs = [];
  #records = new Set();
  #unseated = [];
  #bySeat = new Map();
  #snapshot;
  #status = null;
  #subs = listeners();
  #statusSubs = listeners();
  #opening = null;
  #closing = null;
  #closed = false;
  #disposed = false;
  #sweep = null;
  #timers = new Map();

  constructor({ hostName = 'Host', transport, storage = null, random, timing = {}, storageKey = HOST_STORAGE_KEY, controller = null, code = null } = {}) {
    if (!transport) throw new Error('HostSession needs a transport');
    if (code != null && !isRoomCode(code)) throw new Error(`Not a room code: ${code}`);
    this.controller = controller ?? new HostController(hostName, { random });
    this.#transport = transport;
    this.#storage = storage;
    this.#storageKey = storageKey;
    this.#timing = { ...HOST_TIMING, ...timing };
    this.#code = code;
    this.#snapshot = this.controller.snapshotFor(HOST_SEAT);
  }

  /** The room code (null until open() has registered one). */
  get code() {
    return this.#code;
  }

  /** The host's own (seat 1) snapshot. */
  get snapshot() {
    return this.#snapshot;
  }

  get status() {
    return this.#status;
  }

  /** Registers the table; resolves {code}, or rejects with a readable Error. */
  open() {
    this.#opening ??= this.#open();
    return this.#opening;
  }

  /** Calls `cb` with the host's snapshot now and after every change; returns unsubscribe. */
  subscribe(cb) {
    const off = this.#subs.add(cb);
    cb(this.#snapshot);
    return off;
  }

  /** Calls `cb` with {state: 'open' | 'reconnecting' | 'error' | 'closed', message?}; returns unsubscribe. */
  onStatus(cb) {
    const off = this.#statusSubs.add(cb);
    if (this.#status) cb(this.#status);
    return off;
  }

  // ---------------------------------------------------------------- the host's commands

  updateSettings(settings, randomFirst) {
    return this.#command((c) => {
      if (c.stage !== Stage.LOBBY) return false;
      c.updateSettings(settings, randomFirst);
      return true;
    });
  }

  shuffleSeats() {
    return this.#command((c) => {
      if (c.stage !== Stage.LOBBY) return false;
      c.shuffleSeats();
      return true;
    });
  }

  startGame() {
    // Seats kept for phones that haven't come back since a reload are not dealt in.
    return this.#command((c) => {
      c.dropOffline();
      return c.startGame();
    });
  }

  roll() {
    return this.#command((c) => c.roll());
  }

  deal() {
    return this.#command((c) => c.deal());
  }

  nextRound() {
    return this.#command((c) => c.nextRound());
  }

  playAgain() {
    return this.#command((c) => c.playAgain());
  }

  /** The host's own move, stamped with the round and move count its screen showed. */
  act(action, round, seq) {
    const a = validAction(action);
    return a != null && this.#command((c) => c.act(HOST_SEAT, a, round, seq));
  }

  /** Keeps the game moving for a player who dropped out (random card, fold, or stay). */
  actForAbsent(seatId, round, seq) {
    return this.#command((c) => c.actForAbsent(seatId, round, seq));
  }

  /** Closes the table for everyone and forgets the saved table. Resolves once the goodbyes have gone out. */
  close(reason = 'The host closed the table.') {
    if (this.#closing) return this.#closing;
    this.#closed = true;
    this.#stopTimers();
    try {
      this.#storage?.removeItem(this.#storageKey);
    } catch {
      // Storage blocked: nothing was saved either.
    }
    const goodbye = encode(ServerMsg.closed(reason));
    for (const rec of this.#records) {
      if (!rec.done) {
        rec.done = true;
        rec.link.send(goodbye);
      }
    }
    this.#setStatus({ state: 'closed' });
    this.#closing = new Promise((resolve) => {
      setTimeout(() => {
        for (const rec of [...this.#records]) this.#drop(rec);
        this.#detachListener();
        this.#subs.clear();
        this.#statusSubs.clear();
        resolve();
      }, this.#timing.closeGraceMs);
    });
    return this.#closing;
  }

  /**
   * Stops this object without telling the phones or touching the saved table, as when the page
   * goes away: a later HostSession.resume() picks the table up again.
   */
  dispose() {
    if (this.#disposed || this.#closed) return;
    this.#disposed = true;
    this.#stopTimers();
    for (const rec of [...this.#records]) this.#drop(rec);
    this.#detachListener();
    this.#subs.clear();
    this.#statusSubs.clear();
  }

  // ---------------------------------------------------------------- saved tables

  /** What is saved, for a "resume table?" prompt: {code, hostName, stage, players, savedAt}, or null. */
  static saved({ storage, storageKey = HOST_STORAGE_KEY, maxAgeMs = HOST_TIMING.maxSaveAgeMs } = {}) {
    const save = readSave(storage, storageKey, maxAgeMs);
    if (!save) return null;
    const snap = save.controller.snapshotFor(HOST_SEAT);
    return { code: save.code, hostName: snap.table.hostName, stage: snap.stage, players: snap.table.players.length, savedAt: save.savedAt };
  }

  /** A session for the saved table (not opened yet), or null if nothing usable is saved. */
  static load({ storage, transport, random, timing = {}, storageKey = HOST_STORAGE_KEY } = {}) {
    const maxAgeMs = timing.maxSaveAgeMs ?? HOST_TIMING.maxSaveAgeMs;
    const save = readSave(storage, storageKey, maxAgeMs, random);
    if (!save) return null;
    // Nobody is connected to a freshly loaded page; seats wait for their phones to come back.
    save.controller.markAllOffline();
    const session = new HostSession({ transport, storage, timing, storageKey, controller: save.controller, code: save.code });
    session.#resumed = true;
    return session;
  }

  /** Reopens the saved table under the same room code; null if nothing is saved. */
  static async resume(options = {}) {
    const session = HostSession.load(options);
    if (!session) return null;
    await session.open();
    return session;
  }

  static discard({ storage, storageKey = HOST_STORAGE_KEY } = {}) {
    try {
      storage?.removeItem(storageKey);
    } catch {
      // Nothing to forget.
    }
  }

  // ---------------------------------------------------------------- opening

  async #open() {
    if (this.#closed || this.#disposed) throw openError({ code: ErrorCode.CLOSED });
    if (this.#code == null) await this.#listenNew();
    else await this.#listenAgain(false);
    this.#sweep = setInterval(() => this.#sweepIdle(), this.#timing.sweepEveryMs);
    if (this.#resumed) {
      this.#later(this.#timing.resumeGraceMs, () => {
        if (this.controller.dropOffline()) this.#changed();
      });
    }
    this.#changed();
    return { code: this.#code };
  }

  async #listenNew() {
    for (let attempt = 1; ; attempt++) {
      const code = newRoomCode();
      let l;
      try {
        l = await this.#transport.listen(peerIdFor(code), { maxMessageChars: MAX_CLIENT_MESSAGE });
      } catch (e) {
        if (this.#closed || this.#disposed) throw openError({ code: ErrorCode.CLOSED });
        // Someone else's table has this code: pick another.
        if (e?.code === ErrorCode.ID_TAKEN && attempt < NEW_CODE_TRIES) continue;
        const err = openError(e);
        this.#setStatus({ state: 'error', message: err.message });
        throw err;
      }
      if (this.#closed || this.#disposed) {
        l.close();
        throw openError({ code: ErrorCode.CLOSED });
      }
      this.#code = code;
      this.#attach(l);
      return;
    }
  }

  /**
   * Registers the same code again: after a reload, or when the signalling server lost the table's
   * id. The previous registration can linger for up to a minute, so a taken id is retried with
   * backoff. In the background (`forever`) it never gives up while the table is open.
   */
  async #listenAgain(forever) {
    const delays = this.#timing.relistenDelaysMs;
    for (let i = 0; ; i++) {
      if (this.#closed || this.#disposed) throw openError({ code: ErrorCode.CLOSED });
      let l;
      try {
        l = await this.#transport.listen(peerIdFor(this.#code), { maxMessageChars: MAX_CLIENT_MESSAGE });
      } catch (e) {
        if (this.#closed || this.#disposed) throw openError({ code: ErrorCode.CLOSED });
        const fatal = e?.code === ErrorCode.UNSUPPORTED || e?.code === ErrorCode.CLOSED;
        if (fatal || (!forever && i >= delays.length)) {
          const err = e?.code === ErrorCode.ID_TAKEN
            ? Object.assign(new Error("Couldn't reopen the table: its code is still in use. Try again in a minute."), { readable: true })
            : openError(e);
          this.#setStatus({ state: 'error', message: err.message });
          throw err;
        }
        this.#setStatus({ state: 'reconnecting' });
        await this.#sleep(delays[Math.min(i, delays.length - 1)]);
        continue;
      }
      if (this.#closed || this.#disposed) {
        l.close();
        throw openError({ code: ErrorCode.CLOSED });
      }
      this.#attach(l);
      return;
    }
  }

  #attach(l) {
    this.#listener = l;
    this.#listenerOffs = [l.onConnection((link) => this.#accept(link)), l.onStatus((s) => this.#listenerStatus(l, s))];
    this.#setStatus({ state: 'open' });
  }

  #detachListener() {
    for (const off of this.#listenerOffs) off();
    this.#listenerOffs = [];
    this.#listener?.close();
    this.#listener = null;
  }

  #listenerStatus(l, s) {
    if (l !== this.#listener || this.#closed || this.#disposed) return;
    if (s.state === 'open') this.#setStatus({ state: 'open' });
    else if (s.state === 'reconnecting') this.#setStatus({ state: 'reconnecting', message: s.message });
    else if (s.state === 'lost') {
      // Register the same code again so phones whose connections dropped with it can come back.
      this.#detachListener();
      this.#setStatus({ state: 'reconnecting', message: s.message });
      this.#listenAgain(true).catch(() => {});
    }
  }

  #setStatus(s) {
    const cur = this.#status;
    if (cur && cur.state === s.state && cur.message === s.message) return;
    this.#status = s.message == null ? { state: s.state } : { state: s.state, message: s.message };
    this.#statusSubs.emit(this.#status);
  }

  // ---------------------------------------------------------------- connections

  #accept(link) {
    if (this.#closed || this.#disposed) {
      link.close();
      return;
    }
    const rec = { link, seat: null, lastHeard: Date.now(), done: false, gone: false, offs: [], helloTimer: null };
    this.#records.add(rec);
    this.#unseated.push(rec);
    // Too many strangers at once: drop the oldest, so a phone that's joining or coming back can always get in.
    while (this.#unseated.length > MAX_UNSEATED) this.#drop(this.#unseated[0]);
    rec.helloTimer = setTimeout(() => {
      if (rec.seat == null) this.#drop(rec);
    }, this.#timing.helloTimeoutMs);
    rec.offs.push(
      link.onMessage((text) => this.#receive(rec, text)),
      link.onClose(() => this.#gone(rec)),
    );
  }

  #receive(rec, text) {
    if (rec.done || this.#closed || this.#disposed) return;
    rec.lastHeard = Date.now();
    if (typeof text === 'string' && text.length > MAX_CLIENT_MESSAGE) {
      this.#drop(rec);
      return;
    }
    const msg = decodeClient(text);
    if (msg == null) return; // malformed: ignore
    switch (msg.t) {
      case 'hello':
        this.#hello(rec, msg);
        break;
      case 'act':
        if (rec.seat == null) return;
        if (this.controller.act(rec.seat, msg.action, msg.round, msg.seq)) this.#changed();
        // A stale or illegal move: bring that phone's screen up to date.
        else this.#sendSnapshot(rec);
        break;
      case 'ping':
        if (rec.seat != null) this.#send(rec, ServerMsg.pong());
        break;
      case 'bye':
        this.#drop(rec);
        break;
    }
  }

  #hello(rec, msg) {
    if (rec.seat != null) return;
    if (msg.protocol !== PROTOCOL_VERSION) {
      this.#closeAfter(rec, ServerMsg.rejected('This table runs a different version of Hit, Stay. Reload the page on both phones.'));
      return;
    }
    const r = this.controller.join(msg.clientId, msg.name);
    if (!r.ok) {
      this.#closeAfter(rec, ServerMsg.rejected(r.reason));
      return;
    }
    clearTimeout(rec.helloTimer);
    rec.seat = r.seatId;
    this.#unseated = this.#unseated.filter((x) => x !== rec);
    // Seating and taking over the seat's connection happen together, so the older connection's
    // disconnect can never undo the newer join.
    const old = this.#bySeat.get(r.seatId);
    this.#bySeat.set(r.seatId, rec);
    if (old && old !== rec) this.#closeAfter(old, ServerMsg.closed('This seat was joined from another phone.', 'Joined elsewhere'));
    // Tells the phone its hello was accepted; its first lobby snapshot comes with the change below.
    this.#send(rec, ServerMsg.welcome(r.seatId));
    this.#changed();
  }

  #sweepIdle() {
    const cutoff = Date.now() - this.#timing.idleTimeoutMs;
    for (const rec of [...this.#records]) if (rec.lastHeard < cutoff) this.#drop(rec);
  }

  /** Sends `msg` as the connection's last word, then closes it after a grace period. */
  #closeAfter(rec, msg) {
    if (rec.done) return;
    rec.done = true;
    rec.link.send(encode(msg));
    this.#later(this.#timing.closeGraceMs, () => this.#drop(rec));
  }

  #drop(rec) {
    rec.link.close();
    this.#gone(rec);
  }

  #gone(rec) {
    if (rec.gone) return;
    rec.gone = true;
    rec.done = true;
    clearTimeout(rec.helloTimer);
    for (const off of rec.offs) off();
    this.#records.delete(rec);
    this.#unseated = this.#unseated.filter((x) => x !== rec);
    // Only a seat's current connection may mark it gone (a reconnect may have replaced it).
    if (rec.seat != null && this.#bySeat.get(rec.seat) === rec) {
      this.#bySeat.delete(rec.seat);
      if (!this.#closed && !this.#disposed) {
        this.controller.disconnected(rec.seat);
        this.#changed();
      }
    }
  }

  #send(rec, msg) {
    if (!rec.done) rec.link.send(encode(msg));
  }

  #sendSnapshot(rec) {
    this.#send(rec, ServerMsg.snapshot(this.controller.snapshotFor(rec.seat)));
  }

  // ---------------------------------------------------------------- changes

  #command(fn) {
    if (this.#closed || this.#disposed) return false;
    const changed = fn(this.controller) === true;
    if (changed) this.#changed();
    return changed;
  }

  #changed() {
    this.#persist();
    this.#snapshot = this.controller.snapshotFor(HOST_SEAT);
    this.#subs.emit(this.#snapshot);
    for (const rec of this.#bySeat.values()) this.#sendSnapshot(rec);
  }

  #persist() {
    if (!this.#storage || this.#code == null || this.#closed || this.#disposed) return;
    try {
      this.#storage.setItem(
        this.#storageKey,
        JSON.stringify({ v: SAVE_VERSION, code: this.#code, savedAt: Date.now(), controller: this.controller.toJSON() }),
      );
    } catch {
      // Storage full or blocked: the table still works, it just can't survive a reload.
    }
  }

  // ---------------------------------------------------------------- timers

  #later(ms, fn) {
    const t = setTimeout(() => {
      this.#timers.delete(t);
      fn();
    }, ms);
    this.#timers.set(t, null);
  }

  /** A pause that close() and dispose() cut short. */
  #sleep(ms) {
    return new Promise((resolve) => {
      const t = setTimeout(() => {
        this.#timers.delete(t);
        resolve();
      }, ms);
      this.#timers.set(t, resolve);
    });
  }

  #stopTimers() {
    clearInterval(this.#sweep);
    this.#sweep = null;
    for (const [t, wake] of this.#timers) {
      clearTimeout(t);
      wake?.();
    }
    this.#timers.clear();
  }
}

function readSave(storage, key, maxAgeMs, random) {
  let raw;
  try {
    raw = storage?.getItem(key);
  } catch {
    return null;
  }
  if (!raw) return null;
  try {
    const data = JSON.parse(raw);
    if (data?.v !== SAVE_VERSION || !isRoomCode(data.code) || !Number.isFinite(data.savedAt)) throw new Error('Bad save');
    if (Date.now() - data.savedAt > maxAgeMs) throw new Error('Too old');
    return { code: data.code, savedAt: data.savedAt, controller: HostController.fromJSON(data.controller, { random }) };
  } catch {
    HostSession.discard({ storage, storageKey: key });
    return null;
  }
}
