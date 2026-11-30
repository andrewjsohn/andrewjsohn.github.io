import { test } from 'node:test';
import assert from 'node:assert/strict';
import * as E from '../../hit-stay/js/engine.js';
import { LocalGame, flowOf, loadSetup, saveSetup, INPUT_LOCK_MS } from '../../hit-stay/js/flow.js';

function memoryStorage() {
  const m = new Map();
  return { getItem: (k) => (m.has(k) ? m.get(k) : null), setItem: (k, v) => m.set(k, String(v)), removeItem: (k) => m.delete(k), _m: m };
}

/** A game with a controllable clock; `tick()` moves past the input lock. */
function setup(n = 3, storage = memoryStorage()) {
  let t = 1000;
  const clock = () => t;
  const lg = new LocalGame(storage, { clock });
  lg.start({ names: Array.from({ length: n }, (_, i) => `P${i + 1}`), settings: { ...E.defaultSettings(), startChips: 20, raiseBaseEvery: 5 }, randomFirst: false });
  return { lg, storage, tick: () => { t += INPUT_LOCK_MS + 1; }, clock, advance: (ms) => { t += ms; } };
}

/** Drives one step of pass-and-play the way players would, from whatever screen shows. */
function step(lg, tick, rand) {
  tick();
  const g = lg.game;
  const f = lg.flow;
  switch (f.k) {
    case 'intro': lg.rollDie(g); break;
    case 'rolled': lg.deal(g); break;
    case 'pass': lg.readyToChoose(g, f.id); break;
    case 'choose': lg.choose(g, f.id, Math.floor(rand() * 3)); break;
    case 'revealing': lg.startBetting(g); break;
    case 'handoff': lg.takeTurn(g, f.id); break;
    case 'table': {
      const r = g.round;
      const id = r.toAct;
      if (r.phase === 'HITS') { if (E.handTotal(E.seat(r, id).hand) < r.limit - 2 && rand() < 0.7) lg.hit(g, id); else lg.stay(g, id); break; }
      const min = E.minRaiseTo(r, id);
      if (rand() < 0.1) lg.fold(g, id);
      else if (E.toCall(r, id) > 0) lg.call(g, id);
      else if (min != null) lg.raiseTo(g, id, min);
      else lg.fold(g, id);
      break;
    }
    case 'result': lg.continueAfterResult(g); break;
    default: return false;
  }
  return true;
}

test('a whole pass-and-play game reaches the final standings', () => {
  for (let seed = 1; seed <= 20; seed++) {
    const { lg, tick } = setup(2 + (seed % 5));
    const rand = E.rng(seed);
    let steps = 0;
    while (lg.flow.k !== 'over') {
      assert.ok(step(lg, tick, rand));
      assert.ok(++steps < 50_000, 'game did not end');
    }
    assert.ok(E.isOver(lg.game));
  }
});

test('taps within the input lock, or from a stale screen, are ignored', () => {
  const { lg, tick } = setup();
  tick();
  const g0 = lg.game;
  lg.rollDie(g0);
  assert.equal(lg.flow.k, 'rolled');
  // A second tap on the same spot right away (the Deal button sits where Roll was).
  lg.deal(lg.game);
  assert.equal(lg.flow.k, 'rolled', 'deal within the lock must be ignored');
  tick();
  lg.rollDie(g0); // stale screen
  assert.equal(lg.flow.k, 'rolled');
  lg.deal(lg.game);
  assert.equal(lg.flow.k, 'pass');
});

test('the hand-off gate: the next player must confirm before their controls appear', () => {
  const { lg, tick } = setup(3);
  const rand = E.rng(3);
  while (lg.flow.k !== 'handoff') step(lg, tick, rand);
  const first = lg.flow.id;
  tick();
  lg.takeTurn(lg.game, first);
  assert.equal(lg.flow.k, 'table');
  tick();
  const r = lg.game.round;
  if (E.toCall(r, first) > 0) lg.call(lg.game, first); else lg.raiseTo(lg.game, first, E.minRaiseTo(r, first));
  assert.equal(lg.flow.k, 'handoff', 'turn passed: gate again');
  assert.notEqual(lg.flow.id, first);
});

test('hiding the page returns private screens to their curtain', () => {
  const { lg, tick } = setup(3);
  const rand = E.rng(4);
  while (lg.flow.k !== 'choose') step(lg, tick, rand);
  lg.onHidden();
  assert.equal(lg.flow.k, 'pass');
  while (lg.flow.k !== 'table') step(lg, tick, rand);
  lg.onHidden();
  assert.equal(lg.flow.k, 'handoff');
});

test('a reload resumes the same game at a curtain', () => {
  const { lg, storage, tick } = setup(4);
  const rand = E.rng(5);
  while (lg.flow.k !== 'choose') step(lg, tick, rand);
  const again = new LocalGame(storage, { clock: () => 0 });
  assert.deepEqual(again.game, lg.game);
  assert.equal(again.flow.k, 'pass');
  lg.clear();
  assert.equal(new LocalGame(storage).hasGame, false);
});

test('flowOf matches the Android flow for each phase', () => {
  const g = E.beginRound(E.start(E.defaultSettings(), [{ id: 1, name: 'a' }, { id: 2, name: 'b' }], 9, 1));
  const m = { dealtRound: 0, choosing: null, bettingRound: 0, resultSeen: 0, takenBy: null, takenRound: 0 };
  assert.deepEqual(flowOf(g, m), { k: 'rolled' });
  assert.deepEqual(flowOf(g, { ...m, dealtRound: 1 }), { k: 'pass', id: 1 });
  assert.deepEqual(flowOf(g, { ...m, dealtRound: 1, choosing: 1 }), { k: 'choose', id: 1 });
});

test('setup is remembered and sanitised', () => {
  const s = memoryStorage();
  assert.equal(loadSetup(s).playerCount, 3);
  saveSetup({ playerCount: 9, names: ['A', '', 'C'], settings: { startChips: 999, raiseBaseEvery: 5, baseBet: 1, haptics: false }, randomFirst: false }, s);
  const l = loadSetup(s);
  assert.equal(l.playerCount, 6);
  assert.equal(l.names[0], 'A');
  assert.equal(l.names[1], 'Player 2');
  assert.equal(l.settings.startChips, 30);
  assert.equal(l.settings.raiseBaseEvery, 5);
  assert.equal(l.randomFirst, false);
});
