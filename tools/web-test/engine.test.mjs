// Port of the Android app's HitStayEngineTest.kt: same scenarios, same assertions.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import * as E from '../../hit-stay/js/engine.js';

const players = (n) => Array.from({ length: n }, (_, i) => ({ id: i + 1, name: `P${i + 1}` }));
const settingsWith = (over = {}) => ({ ...E.defaultSettings(), ...over });

function game(n, { chips = null, settings = E.defaultSettings() } = {}) {
  const p = players(n);
  const g = E.start(settings, p, 1, 1);
  return chips == null ? g : { ...g, chips: Object.fromEntries(p.map((x) => [x.id, chips[x.id - 1]])) };
}

/** A deck that deals `hands` (three each, in order from the first player) then `rest`. */
function deck(hands, rest = []) {
  const used = [...hands.flat(), ...rest];
  const left = [...E.FULL_DECK];
  for (const c of used) {
    const i = left.indexOf(c);
    assert.ok(i >= 0, `Card ${c} not available`);
    left.splice(i, 1);
  }
  return [...used, ...left];
}

function revealAll(g) {
  let s = g;
  for (const id of s.round.order) s = E.chooseReveal(s, id, 0);
  return s;
}

const sum = (xs) => xs.reduce((a, b) => a + b, 0);
const chipTotal = (s) => sum(Object.values(s.chips));
const illegalMove = (fn) => assert.throws(fn, E.IllegalMoveError);

test('deck is the show deck', () => {
  assert.equal(E.FULL_DECK.length, E.DECK_SIZE);
  assert.equal(sum(E.FULL_DECK), 77);
  assert.equal(E.FULL_DECK.filter((c) => c === -1).length, 7);
  assert.ok(!E.FULL_DECK.includes(0));
});

test('closest without going over wins', () => {
  let s = E.beginRound(game(3), { limit: 9, deck: deck([[3, 3, 2], [4, 4, 2], [5, 5, 1]]) });
  s = revealAll(s);
  s = E.raiseTo(s, 1, 1);
  s = E.call(s, 2);
  s = E.call(s, 3);
  assert.equal(s.round.phase, E.Phase.HITS);
  for (const id of [1, 2, 3]) s = E.stay(s, id);
  assert.equal(s.round.phase, E.Phase.BET2);
  s = E.raiseTo(s, 1, 1);
  s = E.call(s, 2);
  s = E.call(s, 3);
  // Totals 8, 10 (over), 11 (over): player 1 wins.
  const r = s.round;
  assert.equal(r.phase, E.Phase.DONE);
  assert.deepEqual(r.result.winners, [1]);
  assert.equal(r.result.reason, E.EndReason.SHOWDOWN);
  assert.equal(chipTotal(s), 90);
});

test('more cards breaks a tie on total', () => {
  let s = E.beginRound(game(2), { limit: 8, deck: deck([[3, 3, 1], [5, 2, -1]], [1]) });
  s = revealAll(s);
  s = E.raiseTo(s, 1, 1);
  s = E.call(s, 2);
  s = E.stay(s, 1); // 7 with three cards
  s = E.hit(s, 2); // 5 + 2 - 1 + 1 = 7 with four cards
  s = E.stay(s, 2);
  s = E.raiseTo(s, 1, 1);
  s = E.call(s, 2);
  assert.deepEqual(s.round.result.winners, [2]);

  // Same total and same number of cards: split.
  let t = E.beginRound(game(2), { limit: 9, deck: deck([[4, 3, 1], [5, 2, 1]]) });
  t = revealAll(t);
  t = E.raiseTo(t, 1, 2);
  t = E.call(t, 2);
  t = E.stay(t, 1);
  t = E.stay(t, 2);
  t = E.raiseTo(t, 1, 1);
  t = E.call(t, 2);
  const res = t.round.result;
  assert.deepEqual(res.winners, [1, 2]);
  assert.deepEqual(res.payouts, { 1: 4, 2: 4 });
  assert.deepEqual(t.chips, { 1: 30, 2: 30 });
});

test('everyone over splits with leftover from the first player', () => {
  // Limit 5, everyone over; pot 3 x 1 base + bets.
  const d = deck([[4, 3, 2], [5, 4, 1], [6, 2, 1]]);
  let s = E.beginRound(game(3), { limit: 5, deck: d, first: 2 });
  s = revealAll(s);
  assert.deepEqual(s.round.order, [2, 3, 1]);
  s = E.raiseTo(s, 2, 1);
  s = E.call(s, 3);
  s = E.call(s, 1);
  for (const id of [2, 3, 1]) s = E.stay(s, id);
  s = E.raiseTo(s, 2, 1);
  s = E.fold(s, 3);
  s = E.call(s, 1);
  const r = s.round.result;
  // Pot: base 3 + 3 + 2 = 8; players 2 and 1 remain, both over: 4 each.
  assert.equal(r.reason, E.EndReason.ALL_OVER);
  assert.equal(r.pot, 8);
  assert.deepEqual(r.payouts, { 2: 4, 1: 4 });

  // Odd pot: leftover chip goes to the remaining player nearest the first player.
  let t = E.beginRound(game(3), { limit: 5, deck: d, first: 2 });
  t = revealAll(t);
  t = E.raiseTo(t, 2, 1);
  t = E.fold(t, 3);
  t = E.call(t, 1);
  for (const id of [2, 1]) t = E.stay(t, id);
  t = E.raiseTo(t, 2, 1);
  t = E.call(t, 1);
  // Pot 3 + 2 + 2 = 7 -> 4 to player 2 (first), 3 to player 1.
  assert.deepEqual(t.round.result.payouts, { 2: 4, 1: 3 });
});

test('cap is the poorest player still in and rises when they fold', () => {
  let s = E.beginRound(game(3, { chips: [50, 10, 40] }), { limit: 12 });
  s = revealAll(s);
  const r = s.round;
  assert.equal(E.cap(r), 10);
  assert.equal(E.maxRaiseTo(r, 1), 9); // 10 minus the base bet already in
  s = E.raiseTo(s, 1, 5);
  s = E.fold(s, 2);
  assert.equal(E.cap(s.round), 40);
  s = E.raiseTo(s, 3, 39);
  assert.equal(E.seat(s.round, 3).paid, 40);
  assert.equal(E.minRaiseTo(s.round, 1), null); // capped: only call or fold
  s = E.call(s, 1);
  // Player 3 is all in: hits follow, and there is no second round of betting.
  assert.equal(s.round.phase, E.Phase.HITS);
  s = E.stay(s, 1);
  s = E.stay(s, 3);
  assert.equal(s.round.phase, E.Phase.DONE);
});

test('no checking and turn order is enforced', () => {
  let s = E.beginRound(game(3), { limit: 9 });
  s = revealAll(s);
  const before = s;
  illegalMove(() => E.call(before, 1)); // nothing to call
  illegalMove(() => E.raiseTo(before, 2, 3)); // not player 2's turn
  illegalMove(() => E.raiseTo(before, 1, 0));
  illegalMove(() => E.raiseTo(before, 1, 30)); // over the cap (30 - base 1 = 29)
  s = E.raiseTo(s, 1, 29);
  const after = s;
  illegalMove(() => E.raiseTo(after, 2, 30));
});

test('a lone player keeps hitting and may hit when over', () => {
  let s = E.beginRound(game(2), { limit: 5, deck: deck([[4, 3, 1], [2, 2, 1]], [-1, -1]) });
  s = revealAll(s);
  s = E.raiseTo(s, 1, 1);
  s = E.call(s, 2);
  s = E.stay(s, 1); // 8: over
  assert.equal(s.round.toAct, 2);
  s = E.hit(s, 2); // 4
  assert.equal(s.round.toAct, 2); // asked again
  s = E.hit(s, 2); // 3
  s = E.stay(s, 2);
  assert.equal(s.round.phase, E.Phase.BET2);
});

test('folding to one ends the round unshown', () => {
  let s = E.beginRound(game(3), { limit: 9 });
  s = revealAll(s);
  s = E.raiseTo(s, 1, 4);
  s = E.fold(s, 2);
  s = E.fold(s, 3);
  const res = s.round.result;
  assert.equal(res.reason, E.EndReason.FOLDS);
  assert.deepEqual(res.winners, [1]);
  assert.equal(res.shown.length, 0);
  assert.equal(res.pot, 7);
  assert.deepEqual(s.chips, { 1: 32, 2: 29, 3: 29 });
  assert.equal(s.nextFirst, 2);
});

test('base bet is capped by the poorest and players go out together', () => {
  const settings = settingsWith({ baseBet: 3 });
  let s = E.beginRound(game(3, { chips: [2, 2, 40], settings }), {
    limit: 5,
    deck: deck([[6, 6, 5], [5, 5, 4], [1, 1, 1]]),
  });
  assert.equal(s.round.baseBet, 2); // lowered to the poorest player's chips
  s = revealAll(s);
  // Players 1 and 2 are all in from the base bet: no betting, straight to hits.
  assert.equal(s.round.phase, E.Phase.HITS);
  for (const id of [1, 2, 3]) s = E.stay(s, id);
  assert.equal(s.round.phase, E.Phase.DONE);
  assert.deepEqual(s.round.result.winners, [3]);
  assert.deepEqual(s.eliminated, [[1, 2]]);
  assert.ok(E.isOver(s));
  assert.deepEqual(E.standings(s), [[3], [1, 2]]);
});

test('deck running out ends the hits', () => {
  let s = E.beginRound(game(2), { limit: 12, deck: deck([[-1, -1, -1], [-1, -1, -1]]) });
  s = revealAll(s);
  s = E.raiseTo(s, 1, 1);
  s = E.call(s, 2);
  s = E.stay(s, 1);
  let guard = 0;
  while (s.round.phase === E.Phase.HITS) {
    s = E.hit(s, 2);
    assert.ok(guard++ < 40);
  }
  assert.equal(E.seat(s.round, 2).hand.hits.length, 29); // 35 - 6 dealt
  assert.equal(s.round.deck.length, 0);
});

test('first player rotates and skips eliminated seats', () => {
  let s = game(4, { chips: [30, 1, 30, 30] });
  s = E.beginRound(s, { limit: 5, deck: deck([[1, 1, 1], [7, 6, 6], [1, 1, 2], [2, 2, 2]]) });
  s = revealAll(s); // player 2 is all in from the base bet: straight to hits
  for (const id of s.round.order) s = E.stay(s, id);
  assert.deepEqual(s.eliminated, [[2]]);
  assert.equal(s.nextFirst, 3); // seat 2 is out, so after 1 comes 3
});

/** One random legal move, chosen exactly as the Kotlin fuzz chooses it. */
function randomMove(s, nextInt) {
  const r = s.round;
  if (r == null || r.phase === E.Phase.DONE) return E.beginRound(s);
  if (r.phase === E.Phase.REVEAL) return E.chooseReveal(s, E.awaitingReveal(r)[0], nextInt(0, 3));
  const id = r.toAct;
  if (r.phase === E.Phase.HITS) {
    return E.handTotal(E.seat(r, id).hand) < r.limit - 2 && nextInt(0, 4) !== 0 ? E.hit(s, id) : E.stay(s, id);
  }
  const min = E.minRaiseTo(r, id);
  if (nextInt(0, 6) === 0) return E.fold(s, id);
  if (min != null && nextInt(0, 3) === 0) return E.raiseTo(s, id, nextInt(min, E.maxRaiseTo(r, id) + 1));
  if (E.toCall(r, id) > 0) return E.call(s, id);
  if (min != null) return E.raiseTo(s, id, min);
  return E.fold(s, id);
}

const seededInt = (seed) => {
  const rand = E.rng(seed);
  return (from, until) => from + Math.floor(rand() * (until - from));
};

function fuzzGame(seed) {
  const n = 2 + (seed % 5);
  const settings = settingsWith({ startChips: 10 + (seed % 30), raiseBaseEvery: 1 + (seed % 10) });
  return { n, state: E.start(settings, players(n), seed) };
}

// Kotlin's kotlin.random.Random(seed) drives the choices there; the JS engine's seeded rng does
// here, so the games differ but the invariants checked are the same.
test('random legal play always finishes and conserves chips', () => {
  for (let seed = 0; seed < 300; seed++) {
    const nextInt = seededInt(seed);
    let { n, state: s } = fuzzGame(seed);
    const total = chipTotal(s);
    let steps = 0;
    while (!E.isOver(s)) {
      assert.ok(steps++ < 20_000, `seed ${seed} did not finish`);
      const wasBetween = s.round == null || s.round.phase === E.Phase.DONE;
      s = randomMove(s, nextInt);
      if (wasBetween) continue; // Kotlin checks chips only after in-round moves
      assert.equal(chipTotal(s), total, `seed ${seed}`);
      assert.ok(Object.values(s.chips).every((c) => c >= 0));
    }
    assert.equal(E.standings(s)[0].length, 1);
    assert.equal(E.standings(s).flat().length, n);
  }
});

// Not in the Kotlin suite (its data classes are immutable by construction): the web app persists
// and sends this state as JSON, so moves must not mutate their input and must give the same result
// on a JSON round-tripped copy.
function deepFreeze(o) {
  if (o && typeof o === 'object' && !Object.isFrozen(o)) {
    Object.freeze(o);
    for (const v of Object.values(o)) deepFreeze(v);
  }
  return o;
}

test('moves are pure and state stays plain JSON', () => {
  for (let seed = 0; seed < 40; seed++) {
    let s = fuzzGame(seed).state;
    let steps = 0;
    while (!E.isOver(s) && steps++ < 20_000) {
      // Same seed for both paths, so both make the same choice.
      const viaJson = randomMove(JSON.parse(JSON.stringify(s)), seededInt(seed * 100_003 + steps));
      s = randomMove(deepFreeze(s), seededInt(seed * 100_003 + steps)); // a mutation would throw
      assert.deepEqual(viaJson, s, `seed ${seed} step ${steps}`);
      assert.deepEqual(JSON.parse(JSON.stringify(s)), s, `seed ${seed} step ${steps}: not plain JSON`);
    }
  }
});
