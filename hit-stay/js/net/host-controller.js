// The host's table: seats, settings and the authoritative game (port of HostController.kt).
// Pure and synchronous: no I/O and no timers, so it is easy to test and to save (toJSON/fromJSON).
// The host's own player is always seat HOST_SEAT.

import * as E from '../engine.js';
import { HOST_CLIENT_ID, HOST_SEAT, Stage, cleanName } from './protocol.js';
import { redactedFor } from './redaction.js';

const SAVE_VERSION = 1;

function cryptoRandom() {
  const c = globalThis.crypto;
  if (c?.getRandomValues) return c.getRandomValues(new Uint32Array(1))[0] / 4294967296;
  return Math.random();
}

/** Settings from the UI or a save, with anything missing or out of range replaced by the default. */
export function sanitizeSettings(s) {
  const d = E.defaultSettings();
  const int = (v, min, max, fallback) => (Number.isSafeInteger(v) && v >= min && v <= max ? v : fallback);
  if (s == null || typeof s !== 'object') return d;
  return {
    startChips: int(s.startChips, 1, 100_000, d.startChips),
    baseBet: int(s.baseBet, 1, 100_000, d.baseBet),
    raiseBaseEvery: int(s.raiseBaseEvery, 1, 100_000, d.raiseBaseEvery),
    haptics: typeof s.haptics === 'boolean' ? s.haptics : d.haptics,
  };
}

export class HostController {
  #random;
  #seats;
  #settings = E.defaultSettings();
  #randomFirst = true;
  #game = null;
  #dealtRound = 0;
  #resultSeen = 0;

  /** `random` returns floats in [0, 1) (seat shuffles, first player, seeds, cards shown for absent players). */
  constructor(hostName, { random = cryptoRandom } = {}) {
    this.#random = random;
    this.#seats = [{ id: HOST_SEAT, name: cleanName(hostName) || 'Host', clientId: HOST_CLIENT_ID, connected: true, isHost: true }];
  }

  get settings() {
    return { ...this.#settings };
  }

  get randomFirst() {
    return this.#randomFirst;
  }

  /** The authoritative, unredacted game (never send this to a phone). */
  get game() {
    return this.#game;
  }

  get stage() {
    const g = this.#game;
    if (g == null) return Stage.LOBBY;
    const r = g.round;
    if (r == null || (r.phase === E.Phase.DONE && this.#resultSeen >= r.number)) return E.isOver(g) ? Stage.OVER : Stage.INTRO;
    switch (r.phase) {
      case E.Phase.DONE:
        return Stage.RESULT;
      case E.Phase.REVEAL:
        return this.#dealtRound < r.number ? Stage.ROLLED : Stage.CHOOSING;
      default:
        return Stage.TABLE;
    }
  }

  get seatIds() {
    return this.#seats.map((s) => s.id);
  }

  isConnected(id) {
    return this.#seats.find((s) => s.id === id)?.connected === true;
  }

  // ---------------------------------------------------------------- lobby

  /** Seats a phone: `{ok: true, seatId, returning}` or `{ok: false, reason}`. */
  join(clientId, name) {
    if (typeof clientId !== 'string' || clientId === HOST_CLIENT_ID || clientId.trim() === '') return refused('Invalid device id.');
    const clean = cleanName(name) || 'Player';
    const seat = this.#seats.find((s) => s.clientId === clientId);
    if (seat) {
      seat.connected = true;
      if (this.stage === Stage.LOBBY) seat.name = this.#uniqueName(clean, seat.id);
      return { ok: true, seatId: seat.id, returning: true };
    }
    if (this.stage !== Stage.LOBBY) return refused('This game has already started.');
    if (this.#seats.length >= E.MAX_PLAYERS) return refused(`The table is full (${E.MAX_PLAYERS} players).`);
    const id = Math.max(...this.#seats.map((s) => s.id)) + 1;
    this.#seats.push({ id, name: this.#uniqueName(clean, null), clientId, connected: true, isHost: false });
    return { ok: true, seatId: id, returning: false };
  }

  /** The connection dropped. In the lobby the seat is freed; in a game it is kept for a reconnect. */
  disconnected(seatId) {
    if (seatId === HOST_SEAT) return;
    if (this.stage === Stage.LOBBY) this.#seats = this.#seats.filter((s) => s.id !== seatId);
    else {
      const seat = this.#seats.find((s) => s.id === seatId);
      if (seat) seat.connected = false;
    }
  }

  /** After the host page reloads nobody is connected yet; seats are kept until their phones return. */
  markAllOffline() {
    for (const s of this.#seats) if (!s.isHost) s.connected = false;
  }

  /** In the lobby, frees the seats of phones that are not connected. Returns whether any were freed. */
  dropOffline() {
    if (this.stage !== Stage.LOBBY) return false;
    const before = this.#seats.length;
    this.#seats = this.#seats.filter((s) => s.isHost || s.connected);
    return this.#seats.length !== before;
  }

  updateSettings(settings, randomFirst) {
    if (this.stage !== Stage.LOBBY) return;
    this.#settings = sanitizeSettings(settings);
    this.#randomFirst = randomFirst !== false;
  }

  shuffleSeats() {
    if (this.stage !== Stage.LOBBY) return;
    this.#seats = E.shuffled(this.#seats, this.#random);
  }

  startGame() {
    if (this.stage !== Stage.LOBBY || this.#seats.length < E.MIN_PLAYERS) return false;
    this.#newGame();
    return true;
  }

  /**
   * After a game: back to the lobby with everyone still connected, so players who left are not
   * dealt in again and new phones can join before the host starts the rematch.
   */
  playAgain() {
    if (this.stage !== Stage.OVER) return false;
    this.#seats = this.#seats.filter((s) => s.isHost || s.connected);
    this.#game = null;
    this.#dealtRound = 0;
    this.#resultSeen = 0;
    return true;
  }

  #newGame() {
    const players = this.#seats.map((s) => ({ id: s.id, name: s.name }));
    const first = this.#randomFirst ? players[this.#nextInt(players.length)].id : players[0].id;
    this.#game = E.start(this.#settings, players, this.#nextInt(2 ** 32), first);
    this.#dealtRound = 0;
    this.#resultSeen = 0;
  }

  // ---------------------------------------------------------------- host-driven pacing

  roll() {
    if (this.stage !== Stage.INTRO) return false;
    this.#game = E.beginRound(this.#game);
    return true;
  }

  deal() {
    if (this.stage !== Stage.ROLLED) return false;
    this.#dealtRound = this.#game.round.number;
    return true;
  }

  nextRound() {
    if (this.stage !== Stage.RESULT) return false;
    this.#resultSeen = this.#game.round.number;
    return true;
  }

  // ---------------------------------------------------------------- players' moves

  /** Applies `action` for `seatId` if the game is still where that player's screen was. */
  act(seatId, action, round, seq) {
    const g = this.#game;
    const r = g?.round;
    if (r == null || r.number !== round) return false;
    // Everyone chooses at once, so another player's choice may land first; a second choice by the
    // same player is refused by the engine. Other moves must match the screen they came from.
    if (action?.t !== 'reveal' && r.events.length !== seq) return false;
    let next;
    try {
      switch (action?.t) {
        case 'reveal':
          if (this.stage !== Stage.CHOOSING) return false;
          next = E.chooseReveal(g, seatId, action.index);
          break;
        case 'fold':
          next = E.fold(g, seatId);
          break;
        case 'call':
          next = E.call(g, seatId);
          break;
        case 'raise':
          next = E.raiseTo(g, seatId, action.to);
          break;
        case 'hit':
          next = E.hit(g, seatId);
          break;
        case 'stay':
          next = E.stay(g, seatId);
          break;
        default:
          return false;
      }
    } catch (e) {
      if (e instanceof E.IllegalMoveError) return false;
      throw e;
    }
    this.#game = next;
    return true;
  }

  /** Who the table is waiting on right now (players still choosing, or whoever's turn it is). */
  get waitingOn() {
    const r = this.#game?.round;
    if (r == null) return [];
    switch (this.stage) {
      case Stage.CHOOSING:
        return E.awaitingReveal(r);
      case Stage.TABLE:
        return r.toAct == null ? [] : [r.toAct];
      default:
        return [];
    }
  }

  /**
   * The host keeps the game moving when someone has dropped out: a random card is shown for them,
   * they fold in a betting round, and they stay in hit/stay.
   */
  actForAbsent(seatId, round, seq) {
    if (this.isConnected(seatId) || !this.waitingOn.includes(seatId)) return false;
    const r = this.#game.round;
    // Like a player's own move, this must come from the screen the host is looking at (choices are
    // exempt: other players keep choosing meanwhile).
    if (r.number !== round || (this.stage !== Stage.CHOOSING && r.events.length !== seq)) return false;
    let action;
    switch (r.phase) {
      case E.Phase.REVEAL:
        action = { t: 'reveal', index: this.#nextInt(E.DEALT) };
        break;
      case E.Phase.BET1:
      case E.Phase.BET2:
        action = { t: 'fold' };
        break;
      case E.Phase.HITS:
        action = { t: 'stay' };
        break;
      default:
        return false;
    }
    return this.act(seatId, action, r.number, r.events.length);
  }

  // ---------------------------------------------------------------- views

  /** Everything one device needs to draw the table, already redacted for `viewer`. */
  snapshotFor(viewer) {
    const st = this.stage;
    const truth = this.#game;
    let game = null;
    if (truth) {
      // The full history only matters on the final standings; skip redacting it otherwise.
      game = redactedFor(st === Stage.OVER ? truth : { ...truth, history: [] }, viewer);
    }
    const r = truth?.round;
    const chosen = st === Stage.CHOOSING ? r.order.filter((id) => r.seats[id].hand.revealIndex != null) : [];
    return { you: viewer, stage: st, table: this.#tableInfo(), game, chosen, seq: r ? r.events.length : 0 };
  }

  #tableInfo() {
    return {
      hostName: this.#seats.find((s) => s.isHost).name,
      players: this.#seats.map((s) => ({ id: s.id, name: s.name, connected: s.connected, isHost: s.isHost })),
      settings: { ...this.#settings },
      randomFirst: this.#randomFirst,
    };
  }

  #uniqueName(name, except) {
    const taken = new Set(this.#seats.filter((s) => s.id !== except).map((s) => s.name.toLowerCase()));
    if (!taken.has(name.toLowerCase())) return name;
    let n = 2;
    while (taken.has(`${name} ${n}`.toLowerCase())) n++;
    return `${name} ${n}`;
  }

  #nextInt(n) {
    return Math.min(n - 1, Math.floor(this.#random() * n));
  }

  // ---------------------------------------------------------------- saving

  toJSON() {
    return {
      v: SAVE_VERSION,
      seats: this.#seats.map((s) => ({ ...s })),
      settings: { ...this.#settings },
      randomFirst: this.#randomFirst,
      game: this.#game,
      dealtRound: this.#dealtRound,
      resultSeen: this.#resultSeen,
    };
  }

  /** Restores a table saved with toJSON(); throws if `data` is not a valid save. */
  static fromJSON(data, { random } = {}) {
    if (data == null || typeof data !== 'object' || data.v !== SAVE_VERSION) throw new Error('Not a saved table');
    const seats = data.seats;
    const okSeat = (s) =>
      s != null && Number.isSafeInteger(s.id) && typeof s.name === 'string' && typeof s.clientId === 'string' && typeof s.connected === 'boolean' && typeof s.isHost === 'boolean';
    if (!Array.isArray(seats) || seats.length < 1 || seats.length > E.MAX_PLAYERS || !seats.every(okSeat)) throw new Error('Bad seats');
    const host = seats.filter((s) => s.isHost);
    if (host.length !== 1 || host[0].id !== HOST_SEAT || host[0].clientId !== HOST_CLIENT_ID) throw new Error('Bad host seat');
    if (new Set(seats.map((s) => s.id)).size !== seats.length || new Set(seats.map((s) => s.clientId)).size !== seats.length) throw new Error('Duplicate seats');
    const g = data.game;
    if (g != null && (typeof g !== 'object' || !Array.isArray(g.players) || typeof g.chips !== 'object' || !Array.isArray(g.history))) throw new Error('Bad game');
    if (!Number.isSafeInteger(data.dealtRound) || !Number.isSafeInteger(data.resultSeen)) throw new Error('Bad pacing');
    const c = new HostController(host[0].name, { random });
    c.#seats = seats.map((s) => ({ id: s.id, name: s.name, clientId: s.clientId, connected: s.connected, isHost: s.isHost }));
    c.#settings = sanitizeSettings(data.settings);
    c.#randomFirst = data.randomFirst !== false;
    c.#game = g ?? null;
    c.#dealtRound = data.dealtRound;
    c.#resultSeen = data.resultSeen;
    return c;
  }
}

const refused = (reason) => ({ ok: false, reason });
