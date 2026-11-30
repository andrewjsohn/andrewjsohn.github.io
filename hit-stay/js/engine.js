// Hit, Stay rules engine: a faithful port of the Android app's HitStayEngine.kt.
//
// Every state is a plain JSON-compatible object with the same field names as the Kotlin data
// classes, and every function returns a new state (nothing is mutated). Maps keyed by player id
// (seats, chips, payouts) are objects; their keys are the ids as strings.

/** One 7, two 6s, three 5s, four 4s, five 3s, six 2s, seven 1s and seven -1s: 35 cards (sum 77). */
export const DECK_COMPOSITION = [[7, 1], [6, 2], [5, 3], [4, 4], [3, 5], [2, 6], [1, 7], [-1, 7]];
export const FULL_DECK = DECK_COMPOSITION.flatMap(([v, n]) => Array(n).fill(v));
export const DECK_SIZE = 35;

/** The limit die: an eight-sided die marked 5 to 12. */
export const LIMIT_MIN = 5;
export const LIMIT_MAX = 12;
export const DEALT = 3;
export const MIN_PLAYERS = 2;
export const MAX_PLAYERS = 6;

export const START_CHIP_OPTIONS = [20, 30, 40, 50];
export const RAISE_EVERY_OPTIONS = [5, 10, 15];

export const Phase = Object.freeze({ REVEAL: 'REVEAL', BET1: 'BET1', HITS: 'HITS', BET2: 'BET2', DONE: 'DONE' });
export const EndReason = Object.freeze({ FOLDS: 'FOLDS', SHOWDOWN: 'SHOWDOWN', ALL_OVER: 'ALL_OVER' });

export class IllegalMoveError extends Error {
  constructor(message) {
    super(message);
    this.name = 'IllegalMoveError';
  }
}

const illegal = (msg) => { throw new IllegalMoveError(msg); };
const require = (cond, msg) => { if (!cond) throw new Error(msg); };

// ---------------------------------------------------------------- settings

export function defaultSettings() {
  return { startChips: 30, baseBet: 1, raiseBaseEvery: 10, haptics: true };
}

export const baseBetFor = (settings, round) => settings.baseBet + Math.floor((round - 1) / settings.raiseBaseEvery);

// ---------------------------------------------------------------- hands and seats

export const handCards = (h) => [...h.dealt, ...h.hits];
export const handTotal = (h) => handCards(h).reduce((a, b) => a + b, 0);
export const handSize = (h) => h.dealt.length + h.hits.length;
/** Cards everyone can see: the revealed one plus every hit. */
export const visibleCards = (h) => [...(h.revealIndex == null ? [] : [h.dealt[h.revealIndex]]), ...h.hits];
/** The cards only this player knows. */
export const hiddenCards = (h) => h.dealt.filter((_, i) => i !== h.revealIndex);

export const chipsLeft = (s) => s.startChips - s.paid;
export const isAllIn = (s) => chipsLeft(s) === 0;

// ---------------------------------------------------------------- round queries

export function seat(r, id) {
  const s = r.seats[id];
  if (!s) throw new Error(`No seat ${id}`);
  return s;
}
export const inPlay = (r) => r.order.filter((id) => !seat(r, id).folded);
export const pot = (r) => Object.values(r.seats).reduce((a, s) => a + s.paid, 0);
/** Most anyone may have put in this round: the chips of the poorest player still in it (no side pots). */
export const cap = (r) => Math.min(...inPlay(r).map((id) => seat(r, id).startChips));
/** The highest bet in the current round of betting. */
export const high = (r) => inPlay(r).reduce((m, id) => Math.max(m, seat(r, id).street), 0);
export const toCall = (r, id) => high(r) - seat(r, id).street;
/** Largest bet this player may raise to in the current round of betting. */
export const maxRaiseTo = (r, id) => cap(r) - (seat(r, id).paid - seat(r, id).street);
/** Smallest legal bet/raise target, or null if this player cannot bet or raise. */
export function minRaiseTo(r, id) {
  const m = high(r) + 1;
  return m <= maxRaiseTo(r, id) ? m : null;
}
/** Players who haven't yet chosen their face-up card. */
export const awaitingReveal = (r) => r.order.filter((id) => seat(r, id).hand.revealIndex == null);

// ---------------------------------------------------------------- game queries

export function player(g, id) {
  const p = g.players.find((x) => x.id === id);
  if (!p) throw new Error(`No player ${id}`);
  return p;
}
export const alive = (g) => g.players.map((p) => p.id).filter((id) => (g.chips[id] ?? 0) > 0);
export const isOver = (g) => alive(g).length <= 1 && (g.round == null || g.round.phase === Phase.DONE);

/** Final standings as tied groups, best first: the last player standing, then later eliminations first. */
export function standings(g) {
  const out = new Set(g.eliminated.flat());
  const left = g.players.map((p) => p.id).filter((id) => !out.has(id));
  return [...(left.length ? [left] : []), ...[...g.eliminated].reverse()];
}

// ---------------------------------------------------------------- randomness

/** A small, fast, seedable generator (mulberry32) returning floats in [0, 1). */
export function rng(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** A fresh random 32-bit seed (crypto-quality when available). */
export function newSeed() {
  const c = globalThis.crypto;
  if (c?.getRandomValues) return c.getRandomValues(new Uint32Array(1))[0];
  return Math.floor(Math.random() * 2 ** 32);
}

const roundRng = (seed, number) => rng((Math.imul(seed >>> 0, 31) + Math.imul(number, 1_000_003)) >>> 0);
const nextInt = (rand, n) => Math.floor(rand() * n);

export function shuffled(list, rand) {
  const a = [...list];
  for (let i = a.length - 1; i > 0; i--) {
    const j = nextInt(rand, i + 1);
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

// ---------------------------------------------------------------- moves

export function start(settings, players, seed = newSeed(), first = null) {
  require(players.length >= MIN_PLAYERS && players.length <= MAX_PLAYERS, `Hit, Stay needs ${MIN_PLAYERS}-${MAX_PLAYERS} players`);
  require(new Set(players.map((p) => p.id)).size === players.length, 'Duplicate player ids');
  const f = first ?? players[nextInt(rng(seed), players.length)].id;
  require(players.some((p) => p.id === f), 'First player is not at the table');
  return {
    settings: { ...settings },
    players: players.map((p) => ({ id: p.id, name: p.name })),
    chips: Object.fromEntries(players.map((p) => [p.id, settings.startChips])),
    seed: seed >>> 0,
    nextFirst: f,
    roundsPlayed: 0,
    round: null,
    eliminated: [],
    history: [],
  };
}

/**
 * Starts the next round: base bets go in, the limit die is rolled, the deck is shuffled and three
 * cards are dealt to each player clockwise from the first player. `limit`, `deck` and `first`
 * override the random choices (used to replay the broadcast).
 */
export function beginRound(state, { limit = null, deck = null, first = null } = {}) {
  require(state.round == null || state.round.phase === Phase.DONE, 'Round in progress');
  require(!isOver(state), 'Game over');
  const number = state.roundsPlayed + 1;
  const rand = roundRng(state.seed, number);
  const living = alive(state);
  const f = first ?? state.nextFirst;
  require(living.includes(f), 'First player is out');
  const order = clockwiseFrom(state.players.map((p) => p.id).filter((id) => living.includes(id)), f);
  const lim = limit ?? LIMIT_MIN + nextInt(rand, LIMIT_MAX - LIMIT_MIN + 1);
  require(lim >= LIMIT_MIN && lim <= LIMIT_MAX, 'Limit out of range');
  const cards = deck ?? shuffled(FULL_DECK, rand);
  require(cards.length >= DEALT * order.length, 'Deck too small');
  // Nobody can be asked for more than the poorest player has (the base bet counts toward the cap).
  const base = Math.min(baseBetFor(state.settings, number), Math.min(...living.map((id) => state.chips[id])));
  let remaining = cards;
  const seats = {};
  for (const id of order) {
    seats[id] = {
      id,
      startChips: state.chips[id],
      hand: { dealt: remaining.slice(0, DEALT), revealIndex: null, hits: [] },
      folded: false,
      stayed: false,
      paid: base,
      street: 0,
    };
    remaining = remaining.slice(DEALT);
  }
  const round = {
    number,
    baseBet: base,
    limit: lim,
    first: f,
    order,
    seats,
    deck: remaining,
    phase: Phase.REVEAL,
    toAct: null,
    pending: [],
    events: [],
    result: null,
  };
  return { ...state, round };
}

const withSeat = (r, s) => ({ ...r.seats, [s.id]: s });

export function chooseReveal(state, id, index) {
  const r = requireRound(state, Phase.REVEAL);
  const s = r.seats[id] ?? illegal(`${id} is not in this round`);
  if (s.hand.revealIndex != null) illegal(`${id} already chose`);
  if (!Number.isInteger(index) || index < 0 || index >= DEALT) illegal('Bad card index');
  let next = {
    ...r,
    seats: withSeat(r, { ...s, hand: { ...s.hand, revealIndex: index } }),
    events: [...r.events, { t: 'reveal', playerId: id, card: s.hand.dealt[index] }],
  };
  if (awaitingReveal(next).length === 0) next = startBetting(next, Phase.BET1);
  return settleIfDone({ ...state, round: next });
}

export const fold = (state, id) => bettingAction(state, id, (r, s) => [
  { ...r, seats: withSeat(r, { ...s, folded: true }), events: [...r.events, { t: 'fold', playerId: id }] },
  false,
]);

export const call = (state, id) => bettingAction(state, id, (r, s) => {
  const owe = toCall(r, id);
  if (owe <= 0) illegal('Nothing to call; bet or fold');
  const h = high(r);
  return [
    { ...r, seats: withSeat(r, { ...s, street: h, paid: s.paid + owe }), events: [...r.events, { t: 'call', playerId: id, to: h }] },
    false,
  ];
});

/** Opens the betting (when nothing has been bet) or raises, to a total of `to` in this round of betting. */
export const raiseTo = (state, id, to) => bettingAction(state, id, (r, s) => {
  const min = minRaiseTo(r, id) ?? illegal(`Cannot raise: the cap (${cap(r)}) is reached`);
  if (!Number.isInteger(to) || to < min || to > maxRaiseTo(r, id)) illegal(`Raise must be between ${min} and ${maxRaiseTo(r, id)}`);
  const opening = high(r) === 0;
  return [
    {
      ...r,
      seats: withSeat(r, { ...s, street: to, paid: s.paid + (to - s.street) }),
      events: [...r.events, { t: opening ? 'bet' : 'raise', playerId: id, to }],
    },
    true,
  ];
});

export function hit(state, id) {
  const r = requireRound(state, Phase.HITS);
  if (r.toAct !== id) illegal(`Not ${id}'s turn`);
  const s = seat(r, id);
  const card = r.deck[0];
  const next = {
    ...r,
    seats: withSeat(r, { ...s, hand: { ...s.hand, hits: [...s.hand.hits, card] } }),
    deck: r.deck.slice(1),
    events: [...r.events, { t: 'hit', playerId: id, card }],
  };
  return settleIfDone({ ...state, round: advanceHits(next, id) });
}

export function stay(state, id) {
  const r = requireRound(state, Phase.HITS);
  if (r.toAct !== id) illegal(`Not ${id}'s turn`);
  const next = {
    ...r,
    seats: withSeat(r, { ...seat(r, id), stayed: true }),
    events: [...r.events, { t: 'stay', playerId: id }],
  };
  return settleIfDone({ ...state, round: advanceHits(next, id) });
}

// ---------------------------------------------------------------- internals

function bettingAction(state, id, act) {
  const r = state.round ?? illegal('No round');
  if (r.phase !== Phase.BET1 && r.phase !== Phase.BET2) illegal('Not a betting round');
  if (r.toAct !== id) illegal(`Not ${id}'s turn`);
  const [acted, raised] = act(r, seat(r, id));
  const stillIn = inPlay(acted);
  const pending = raised
    ? stillIn.filter((p) => p !== id && !isAllIn(seat(acted, p)))
    : acted.pending.filter((p) => p !== id);
  let next = { ...acted, pending: pending.filter((p) => stillIn.includes(p)) };
  if (stillIn.length === 1) next = settle(next);
  else if (next.pending.length === 0) next = next.phase === Phase.BET1 ? startHits(next) : settle(next);
  else {
    const n = next;
    next = { ...n, toAct: nextAfter(n.order, id, (p) => n.pending.includes(p)) };
  }
  return settleIfDone({ ...state, round: next });
}

function startBetting(r, phase) {
  const playing = inPlay(r);
  const seats = Object.fromEntries(Object.entries(r.seats).map(([k, s]) => [k, { ...s, street: 0 }]));
  const reset = { ...r, phase, seats };
  // Once anyone still in is all-in there is nothing left to bet.
  if (playing.some((id) => isAllIn(seat(reset, id)))) {
    return phase === Phase.BET1 ? startHits(reset) : settle(reset);
  }
  return { ...reset, pending: [...playing], toAct: playing[0] };
}

function startHits(r) {
  const next = { ...r, phase: Phase.HITS, pending: [], toAct: null };
  const first = inPlay(next).find((id) => !seat(next, id).stayed);
  return first == null || next.deck.length === 0 ? startBetting(next, Phase.BET2) : { ...next, toAct: first };
}

function advanceHits(r, after) {
  const open = inPlay(r).filter((id) => !seat(r, id).stayed);
  if (open.length === 0 || r.deck.length === 0) return startBetting(r, Phase.BET2);
  return { ...r, toAct: nextAfter(r.order, after, (id) => open.includes(id)) };
}

/** Ends the round: works out the winners and payouts (chips are applied by settleIfDone). */
function settle(r) {
  const playing = inPlay(r);
  const total = pot(r);
  let reason;
  let winners;
  if (playing.length === 1) {
    reason = EndReason.FOLDS;
    winners = playing;
  } else {
    const under = playing.filter((id) => handTotal(seat(r, id).hand) <= r.limit);
    if (under.length === 0) {
      reason = EndReason.ALL_OVER;
      winners = playing;
    } else {
      const best = Math.max(...under.map((id) => handTotal(seat(r, id).hand)));
      const atBest = under.filter((id) => handTotal(seat(r, id).hand) === best);
      const most = Math.max(...atBest.map((id) => handSize(seat(r, id).hand)));
      reason = EndReason.SHOWDOWN;
      winners = atBest.filter((id) => handSize(seat(r, id).hand) === most);
    }
  }
  // Split evenly; leftover chips go one at a time starting from the first player's side.
  const share = Math.floor(total / winners.length);
  let leftover = total % winners.length;
  const payouts = {};
  for (const id of r.order.filter((p) => winners.includes(p))) {
    payouts[id] = share + (leftover > 0 ? 1 : 0);
    if (leftover > 0) leftover--;
  }
  const shown = reason === EndReason.FOLDS ? [] : playing;
  return {
    ...r,
    phase: Phase.DONE,
    toAct: null,
    pending: [],
    result: { reason, pot: total, winners, payouts, shown, eliminated: [] },
  };
}

/** Once a round is DONE, applies its result to the game's chips (exactly once). */
function settleIfDone(g) {
  const r = g.round;
  const res = r?.result;
  if (!r || !res || r.phase !== Phase.DONE || g.roundsPlayed === r.number) return g;
  const chips = { ...g.chips };
  for (const s of Object.values(r.seats)) chips[s.id] = s.startChips - s.paid + (res.payouts[s.id] ?? 0);
  const out = r.order.filter((id) => chips[id] === 0);
  const finalRound = { ...r, result: { ...res, eliminated: out } };
  const ids = g.players.map((p) => p.id);
  const aliveAfter = ids.filter((id) => chips[id] > 0);
  const nextFirst = aliveAfter.length === 0 ? r.first : nextAfter(ids, r.first, (id) => aliveAfter.includes(id));
  return {
    ...g,
    chips,
    round: finalRound,
    roundsPlayed: r.number,
    eliminated: out.length === 0 ? g.eliminated : [...g.eliminated, out],
    nextFirst,
    history: [...g.history, finalRound],
  };
}

function requireRound(state, phase) {
  const r = state.round ?? illegal('No round');
  if (r.phase !== phase) illegal(`Expected ${phase}, round is in ${r.phase}`);
  return r;
}

export function clockwiseFrom(ids, first) {
  const i = ids.indexOf(first);
  return [...ids.slice(i), ...ids.slice(0, i)];
}

/** The next id after `after` going clockwise through `ids` that matches `ok` (may wrap to `after` itself). */
export function nextAfter(ids, after, ok) {
  const start = ids.indexOf(after);
  for (let k = 1; k <= ids.length; k++) {
    const id = ids[(((start + k) % ids.length) + ids.length) % ids.length];
    if (ok(id)) return id;
  }
  throw new Error('No eligible player');
}
