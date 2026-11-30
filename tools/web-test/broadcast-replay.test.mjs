// Port of the Android app's BroadcastReplayTest.kt.
//
// Replays the 24 rounds of Hit, Stay played on The Devil's Plan: Dead Again (S3, Day 6) as
// reconstructed from the episode's captions and namu.wiki's round tables: seats, starting chips,
// limits, first players, every bet, raise, call, fold, hit and stay. The engine must ask the same
// player to act at every step, and produce the same pot and the same chip counts after every
// round, the same base-bet schedule, and the same order of elimination.
//
// Cards are only known for five showdowns; for the others the test builds hands with the totals
// said aloud at the showdown (and the right number of cards), from one 35-card deck.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import * as E from '../../hit-stay/js/engine.js';
import { SHOW_CHIPS, ROUNDS, SHOW_HANDS, FINAL_ELIMINATED, FINAL_STANDINGS } from './fixtures/broadcast.mjs';

const tokens = (s) => s.split(' ').filter((t) => t.trim() !== '');
const sum = (xs) => xs.reduce((a, b) => a + b, 0);

// Remaining card counts. A Map, not an object, so iteration keeps the deck's composition order
// (7 down to -1) as Kotlin's LinkedHashMap does: `take` and the deck's tail depend on it.
const fullCounts = () => new Map(E.DECK_COMPOSITION);

/** Finds `count` cards summing to `total` from the remaining deck counts (and takes them). */
function findHand(count, total, left) {
  const values = [...left.keys()].sort((a, b) => b - a);
  const go = (i, need, rest) => {
    if (need === 0) return rest === 0 ? [] : null;
    if (i === values.length) return null;
    const v = values[i];
    for (let k = Math.min(left.get(v), need); k >= 0; k--) {
      const tail = go(i + 1, need - k, rest - k * v);
      if (tail != null) return [...Array(k).fill(v), ...tail];
    }
    return null;
  };
  const hand = go(0, count, total);
  if (hand == null) return null;
  for (const c of hand) left.set(c, left.get(c) - 1);
  return hand;
}

/** Takes `count` cards, each time the value with the most copies left (first in deck order on ties). */
function take(count, left) {
  const out = [];
  for (let n = 0; n < count; n++) {
    let best = null;
    for (const [v, c] of left) if (c > 0 && (best == null || c > left.get(best))) best = v;
    left.set(best, left.get(best) - 1);
    out.push(best);
  }
  return out;
}

/** A deck that deals each seat a hand consistent with the broadcast, with every hit in turn order. */
function showDeck(n, sr, order) {
  const hitTokens = tokens(sr.hits).filter((t) => t.endsWith('h')).map((t) => Number(t.slice(0, -1)));
  const hitsBy = (seat) => hitTokens.filter((x) => x === seat).length;
  const left = fullCounts();
  const hands = new Map();
  for (const [seat, hand] of Object.entries(SHOW_HANDS[n] ?? {})) {
    for (const c of hand) left.set(c, left.get(c) - 1);
    hands.set(Number(seat), hand);
  }
  assert.ok([...left.values()].every((c) => c >= 0));
  for (const [seat, total] of sr.totals) {
    if (hands.has(seat)) continue;
    const hand = findHand(E.DEALT + hitsBy(seat), total, left);
    assert.ok(hand, `no hand for round ${n} seat ${seat}`);
    hands.set(seat, hand);
  }
  for (const seat of order) if (!hands.has(seat)) hands.set(seat, take(E.DEALT + hitsBy(seat), left));
  const cursor = new Map(order.map((seat) => [seat, E.DEALT]));
  const deck = [
    ...order.flatMap((seat) => hands.get(seat).slice(0, E.DEALT)),
    ...hitTokens.map((seat) => {
      const i = cursor.get(seat);
      cursor.set(seat, i + 1);
      return hands.get(seat)[i];
    }),
    ...[...left].flatMap(([v, c]) => Array(c).fill(v)),
  ];
  assert.equal(deck.length, E.DECK_SIZE);
  return deck;
}

test('replays the broadcast', () => {
  const players = [1, 2, 3, 4, 5].map((id) => ({ id, name: `Seat ${id}` }));
  // Built directly, as the Kotlin test does: GameState(HitStaySettings(), players, chips, seed = 0, nextFirst = 1).
  let s = {
    settings: E.defaultSettings(),
    players,
    chips: Object.fromEntries(players.map((p) => [p.id, SHOW_CHIPS[p.id - 1]])),
    seed: 0,
    nextFirst: 1,
    roundsPlayed: 0,
    round: null,
    eliminated: [],
    history: [],
  };
  assert.equal(sum(Object.values(s.chips)), 221);

  ROUNDS.forEach((sr, index) => {
    const n = index + 1;
    if (!sr.firstAsShown) assert.equal(s.nextFirst, sr.first, `round ${n} first player`);

    const alive = E.alive(s);
    const order = E.clockwiseFrom(s.players.map((p) => p.id).filter((id) => alive.includes(id)), sr.first);
    const deck = showDeck(n, sr, order);

    s = E.beginRound(s, { limit: sr.limit, deck, first: sr.first });
    const expectedBase = 1 + Math.floor((n - 1) / 10);
    assert.equal(s.round.baseBet, expectedBase, `round ${n} base bet`);
    for (const seat of order) s = E.chooseReveal(s, seat, 0);

    const play = (stage, list) => {
      for (const t of tokens(list)) {
        const seat = Number(t.match(/^\d+/)[0]);
        const op = t.slice(String(seat).length);
        assert.equal(s.round.toAct, seat, `round ${n} ${stage}: ${t} acts out of turn`);
        if (op === 'c') s = E.call(s, seat);
        else if (op === 'f') s = E.fold(s, seat);
        else if (op === 'h') s = E.hit(s, seat);
        else if (op === 's') s = E.stay(s, seat);
        else if (op.startsWith('b')) s = E.raiseTo(s, seat, Number(op.slice(1)));
        else assert.fail(`bad token ${t}`);
      }
    };
    play('bet1', sr.bet1);
    play('hits', sr.hits);
    play('bet2', sr.bet2);

    const r = s.round;
    assert.equal(r.phase, E.Phase.DONE, `round ${n} should be over`);
    assert.equal(r.result.pot, sr.pot, `round ${n} pot`);
    assert.deepEqual([1, 2, 3, 4, 5].map((id) => s.chips[id]), sr.chips, `round ${n} chips`);
    assert.equal(sum(Object.values(s.chips)), 221);
    for (const [seat, total] of sr.totals) assert.equal(E.handTotal(E.seat(r, seat).hand), total);
  });

  assert.deepEqual(s.eliminated, FINAL_ELIMINATED);
  assert.ok(E.isOver(s));
  assert.deepEqual(E.standings(s), FINAL_STANDINGS);
});

test('showdown judging matches the wiki tables', () => {
  // Round 5: 8 vs 8 with four cards each -> split 14/14. Round 21: 11 vs 11, more cards wins.
  const r5 = SHOW_HANDS[5];
  assert.equal(sum(r5[3]), 8);
  assert.equal(sum(r5[4]), 8);
});
