// Port of RedactionTest.kt: what each phone may see of the game.
import test from 'node:test';
import assert from 'node:assert/strict';

import * as E from '../../hit-stay/js/engine.js';
import { UNKNOWN_CARD, redactedFor } from '../../hit-stay/js/net/redaction.js';
import { HostController } from '../../hit-stay/js/net/host-controller.js';
import { HOST_SEAT, ServerMsg, decodeServer, encode } from '../../hit-stay/js/net/protocol.js';

const players = [1, 2, 3].map((id) => ({ id, name: `P${id}` }));

function deck(hands, rest = []) {
  const used = [...hands.flat(), ...rest];
  const left = [...E.FULL_DECK];
  for (const v of used) {
    const i = left.indexOf(v);
    assert.ok(i >= 0, `card ${v} not in deck`);
    left.splice(i, 1);
  }
  return [...used, ...left];
}

const dealt = () =>
  E.beginRound(E.start(E.defaultSettings(), players, 99, 1), {
    limit: 9,
    deck: deck([[7, 6, 5], [4, 4, 3], [2, 2, 1]], [-1, 3]),
  });

test('own cards only, and no deck or seed', () => {
  const g = redactedFor(dealt(), 2);
  const r = g.round;
  assert.equal(g.seed, 0);
  assert.ok(r.deck.every((c) => c === UNKNOWN_CARD));
  assert.equal(r.deck.length, E.FULL_DECK.length - 9);
  assert.deepEqual(E.seat(r, 2).hand.dealt, [4, 4, 3]);
  assert.deepEqual(E.seat(r, 1).hand.dealt, [0, 0, 0]);
  assert.deepEqual(E.seat(r, 3).hand.dealt, [0, 0, 0]);
});

test('choices stay secret until everyone has chosen', () => {
  let g = dealt();
  g = E.chooseReveal(g, 1, 0);
  const forP2 = redactedFor(g, 2).round;
  assert.equal(E.seat(forP2, 1).hand.revealIndex, null);
  assert.ok(forP2.events.every((e) => e.t !== 'reveal'));
  // Player 1 sees their own choice.
  assert.equal(E.seat(redactedFor(g, 1).round, 1).hand.revealIndex, 0);
  assert.equal(redactedFor(g, 1).round.events.length, 1);
  g = E.chooseReveal(g, 2, 1);
  g = E.chooseReveal(g, 3, 2);
  const after = redactedFor(g, 2).round;
  assert.equal(after.phase, E.Phase.BET1);
  assert.deepEqual(E.seat(after, 1).hand.dealt, [7, 0, 0]); // only the face-up card
  assert.deepEqual(E.seat(after, 3).hand.dealt, [0, 0, 1]);
  assert.equal(after.events.filter((e) => e.t === 'reveal').length, 3);
});

test('a showdown shows only those still in', () => {
  let g = dealt();
  for (const id of [1, 2, 3]) g = E.chooseReveal(g, id, 0);
  g = E.raiseTo(g, 1, 1);
  g = E.fold(g, 2);
  g = E.call(g, 3);
  g = E.stay(g, 1);
  g = E.hit(g, 3); // -1
  g = E.stay(g, 3);
  g = E.raiseTo(g, 1, 1);
  g = E.call(g, 3);
  assert.equal(g.round.phase, E.Phase.DONE);
  const forP3 = redactedFor(g, 3);
  // Player 1 was shown at the showdown; player 2 folded and stays hidden, in history too.
  assert.deepEqual(E.seat(forP3.round, 1).hand.dealt, [7, 6, 5]);
  assert.deepEqual(E.seat(forP3.round, 2).hand.dealt, [4, 0, 0]);
  assert.deepEqual(E.seat(forP3.history.at(-1), 2).hand.dealt, [4, 0, 0]);
  // Hits are public.
  assert.deepEqual(E.seat(redactedFor(g, 2).round, 3).hand.hits, [-1]);
});

test('redaction does not change the game it was given', () => {
  const g = E.chooseReveal(dealt(), 1, 2);
  const before = JSON.stringify(g);
  redactedFor(g, 2);
  redactedFor(g, 3);
  assert.equal(JSON.stringify(g), before);
});

test('snapshots survive the wire unchanged', () => {
  const snap = new HostController('Host').snapshotFor(HOST_SEAT);
  assert.deepEqual(decodeServer(encode(ServerMsg.snapshot(snap))), ServerMsg.snapshot(snap));
  const g = redactedFor(dealt(), 1);
  const back = decodeServer(encode(ServerMsg.snapshot({ ...snap, game: g })));
  assert.deepEqual(back.snapshot.game, g);
});
