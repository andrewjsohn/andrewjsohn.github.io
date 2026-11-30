// Pass-and-play: which screen shows, guarded actions, and persistence (port of HitStayViewModel).
import * as E from './engine.js';

export const INPUT_LOCK_MS = 450;
const KEY = 'hitstay.local.v1';

/**
 * The visible step, derived from the game plus a few "seen" markers:
 * intro → rolled → pass/choose (each player) → revealing → handoff/table → result → … → over.
 */
export function flowOf(g, m) {
  const r = g.round;
  if (r == null || (r.phase === 'DONE' && m.resultSeen >= r.number)) return E.isOver(g) ? { k: 'over' } : { k: 'intro' };
  if (r.phase === 'DONE') return { k: 'result' };
  if (r.phase === 'REVEAL') {
    if (m.dealtRound < r.number) return { k: 'rolled' };
    const id = E.awaitingReveal(r)[0];
    return m.choosing === id ? { k: 'choose', id } : { k: 'pass', id };
  }
  if (m.bettingRound < r.number) return { k: 'revealing' };
  // Whenever the turn moves to someone else, gate it until they have the phone.
  if (r.toAct != null && r.toAct !== m.takenBy) return { k: 'handoff', id: r.toAct };
  return { k: 'table' };
}

export const sameFlow = (a, b) => a.k === b.k && a.id === b.id;

const freshMarks = () => ({ dealtRound: 0, choosing: null, bettingRound: 0, resultSeen: 0, takenBy: null, takenRound: 0 });

/**
 * One pass-and-play game on this phone. Every action names the game state the tapped screen
 * showed; a tap from a stale screen, or within the input lock after a screen change, is ignored.
 */
export class LocalGame {
  constructor(storage = safeStorage(), { clock = now } = {}) {
    this.storage = storage;
    this.clock = clock;
    this.listeners = new Set();
    this.game = null;
    this.marks = freshMarks();
    this.flow = null;
    this.inputOpenAt = 0;
    this.restore();
  }

  subscribe(fn) {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  get hasGame() {
    return this.game != null;
  }

  /** Starts a new game from the setup screen's choices. */
  start({ names, settings, randomFirst }) {
    const players = names.map((n, i) => ({ id: i + 1, name: n.trim() || `Player ${i + 1}` }));
    this.begin(players, settings, randomFirst);
  }

  playAgain() {
    if (this.blocked() || !this.game) return;
    this.begin(this.game.players, this.game.settings, this.randomFirst ?? true);
  }

  begin(players, settings, randomFirst) {
    const seed = E.newSeed();
    const first = randomFirst ? players[E.rng(seed ^ 0x5eed)() * players.length | 0].id : players[0].id;
    this.randomFirst = randomFirst;
    this.game = E.start(settings, players, seed, first);
    this.marks = freshMarks();
    this.publish();
  }

  /** Leaves the game (nothing is kept). */
  clear() {
    this.game = null;
    this.marks = freshMarks();
    this.flow = null;
    this.lock();
    try { this.storage.removeItem(KEY); } catch { /* storage unavailable */ }
    this.emit();
  }

  leaveFinished() {
    if (!this.blocked()) this.clear();
  }

  // ---- flow steps ----
  rollDie(from) { this.guarded(from, { k: 'intro' }, () => this.apply((g) => E.beginRound(g))); }
  deal(from) { this.guarded(from, { k: 'rolled' }, () => { this.marks = { ...this.marks, dealtRound: from.round.number }; }); }
  readyToChoose(from, id) { this.guarded(from, { k: 'pass', id }, () => { this.marks = { ...this.marks, choosing: id }; }); }
  choose(from, id, index) {
    this.guarded(from, { k: 'choose', id }, () => {
      this.marks = { ...this.marks, choosing: null };
      this.apply((g) => E.chooseReveal(g, id, index));
    });
  }
  startBetting(from) { this.guarded(from, { k: 'revealing' }, () => { this.marks = { ...this.marks, bettingRound: from.round.number }; }); }
  /** The next player confirms they hold the phone. */
  takeTurn(from, id) { this.guarded(from, { k: 'handoff', id }, () => { this.marks = { ...this.marks, takenBy: id, takenRound: from.round.number }; }); }
  fold(from, id) { this.tableAction(from, id, (g) => E.fold(g, id)); }
  call(from, id) { this.tableAction(from, id, (g) => E.call(g, id)); }
  raiseTo(from, id, to) { this.tableAction(from, id, (g) => E.raiseTo(g, id, to)); }
  hit(from, id) { this.tableAction(from, id, (g) => E.hit(g, id)); }
  stay(from, id) { this.tableAction(from, id, (g) => E.stay(g, id)); }
  continueAfterResult(from) { this.guarded(from, { k: 'result' }, () => { this.marks = { ...this.marks, resultSeen: from.round.number }; }); }

  /**
   * The page was hidden (another app, the lock screen, a different tab): never come back to
   * someone's private screen. Private choices return to their curtain; the table to the hand-off gate.
   */
  onHidden() {
    if (!this.game) return;
    if (this.marks.choosing != null || this.marks.takenBy != null) {
      this.marks = { ...this.marks, choosing: null, takenBy: null };
      this.publish();
    }
  }

  // ---- internals ----

  tableAction(from, id, move) {
    this.guarded(from, { k: 'table' }, () => {
      if (from.round?.toAct !== id) return;
      this.apply(move);
    });
  }

  guarded(from, expected, block) {
    if (this.game !== from || !this.flow || !sameFlow(this.flow, expected) || this.blocked()) return;
    block();
    this.publish();
  }

  apply(move) {
    try {
      this.game = move(this.game);
    } catch (e) {
      if (!(e instanceof E.IllegalMoveError)) throw e;
    }
  }

  blocked() {
    return this.clock() < this.inputOpenAt;
  }

  lock() {
    this.inputOpenAt = Math.max(this.inputOpenAt, this.clock() + INPUT_LOCK_MS);
  }

  /** Recomputes the visible step, saves everything, and locks input briefly if the screen changed. */
  publish() {
    const g = this.game;
    if (!g) return;
    const r = g.round;
    if (this.marks.takenBy != null && (r == null || r.number !== this.marks.takenRound || r.toAct !== this.marks.takenBy)) {
      this.marks = { ...this.marks, takenBy: null };
    }
    const f = flowOf(g, this.marks);
    if (!this.flow || !sameFlow(f, this.flow) || f.k === 'table') this.lock();
    this.flow = f;
    try {
      this.storage.setItem(KEY, JSON.stringify({ v: 1, game: g, marks: this.marks, randomFirst: this.randomFirst }));
    } catch { /* storage full or unavailable: the game still works, it just won't survive a reload */ }
    this.emit();
  }

  restore() {
    try {
      const raw = this.storage.getItem(KEY);
      if (!raw) return;
      const saved = JSON.parse(raw);
      if (saved?.v !== 1 || !saved.game?.players) return;
      this.game = saved.game;
      this.randomFirst = saved.randomFirst ?? true;
      // Resume at a curtain rather than on someone's private screen.
      this.marks = { ...freshMarks(), ...saved.marks, choosing: null, takenBy: null };
      this.flow = flowOf(this.game, this.marks);
    } catch {
      this.game = null;
    }
  }

  emit() {
    for (const fn of this.listeners) fn(this);
  }
}

const now = () => (globalThis.performance?.now ? performance.now() : Date.now());

/** localStorage when it's usable, otherwise an in-memory stand-in (private modes, tests). */
export function safeStorage() {
  try {
    const s = globalThis.localStorage;
    const probe = '__hs_probe__';
    s.setItem(probe, '1');
    s.removeItem(probe);
    return s;
  } catch {
    const m = new Map();
    return {
      getItem: (k) => (m.has(k) ? m.get(k) : null),
      setItem: (k, v) => m.set(k, String(v)),
      removeItem: (k) => m.delete(k),
    };
  }
}

// ---- setup (names and options), remembered between visits ----

const SETUP_KEY = 'hitstay.setup.v1';
export const DEFAULT_NAMES = Array.from({ length: E.MAX_PLAYERS }, (_, i) => `Player ${i + 1}`);

export function loadSetup(storage = safeStorage()) {
  const d = { playerCount: 3, names: [...DEFAULT_NAMES], settings: E.defaultSettings(), randomFirst: true };
  try {
    const s = JSON.parse(storage.getItem(SETUP_KEY) || 'null');
    if (!s) return d;
    const settings = { ...d.settings, ...s.settings };
    if (!E.START_CHIP_OPTIONS.includes(settings.startChips)) settings.startChips = d.settings.startChips;
    if (!E.RAISE_EVERY_OPTIONS.includes(settings.raiseBaseEvery)) settings.raiseBaseEvery = d.settings.raiseBaseEvery;
    return {
      playerCount: Math.min(E.MAX_PLAYERS, Math.max(E.MIN_PLAYERS, s.playerCount | 0 || 3)),
      names: DEFAULT_NAMES.map((def, i) => (typeof s.names?.[i] === 'string' && s.names[i].trim() ? s.names[i].slice(0, 16) : def)),
      settings,
      randomFirst: s.randomFirst !== false,
    };
  } catch {
    return d;
  }
}

export function saveSetup(setup, storage = safeStorage()) {
  try { storage.setItem(SETUP_KEY, JSON.stringify(setup)); } catch { /* ignore */ }
}
