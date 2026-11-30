// Port of HostControllerTest.kt plus the lobby rules and saving of the host's table.
import test from 'node:test';
import assert from 'node:assert/strict';

import * as E from '../../hit-stay/js/engine.js';
import { HostController } from '../../hit-stay/js/net/host-controller.js';
import { HOST_SEAT, Stage } from '../../hit-stay/js/net/protocol.js';

const seated = (r) => {
  assert.equal(r.ok, true, r.reason);
  return r.seatId;
};

/** Plays the current game to the end: connected players call and stay, the host covers absent ones. */
function playToEnd(c) {
  let steps = 0;
  while (c.stage !== Stage.OVER) {
    assert.ok(steps++ < 100_000, 'game did not end');
    switch (c.stage) {
      case Stage.INTRO:
        c.roll();
        break;
      case Stage.ROLLED:
        c.deal();
        break;
      case Stage.RESULT:
        c.nextRound();
        break;
      case Stage.CHOOSING:
      case Stage.TABLE: {
        const seat = c.waitingOn[0];
        const r = c.game.round;
        if (!c.isConnected(seat)) {
          assert.ok(c.actForAbsent(seat, r.number, r.events.length));
        } else {
          let move;
          if (r.phase === E.Phase.REVEAL) move = { t: 'reveal', index: 0 };
          else if (r.phase === E.Phase.HITS) move = { t: 'stay' };
          else if (E.toCall(r, seat) > 0) move = { t: 'call' };
          else {
            const min = E.minRaiseTo(r, seat);
            move = min != null ? { t: 'raise', to: min } : { t: 'fold' };
          }
          assert.ok(c.act(seat, move, r.number, r.events.length));
        }
        break;
      }
      default:
        assert.fail(`stuck at ${c.stage}`);
    }
  }
}

test('a rematch returns to the lobby without players who left', () => {
  const c = new HostController('Host', { random: E.rng(9) });
  const ana = seated(c.join('ana-id', 'Ana'));
  const ben = seated(c.join('ben-id', 'Ben'));
  c.updateSettings({ ...E.defaultSettings(), startChips: 20, raiseBaseEvery: 5 }, false);
  assert.ok(c.startGame());
  c.disconnected(ana);
  c.disconnected(ben);
  playToEnd(c);
  // Ana comes back before the rematch; Ben doesn't.
  assert.deepEqual(c.join('ana-id', 'Ana'), { ok: true, seatId: ana, returning: true });
  assert.ok(c.playAgain());
  assert.equal(c.stage, Stage.LOBBY);
  assert.deepEqual(c.seatIds, [HOST_SEAT, ana]);
  assert.equal(c.game, null);
  // New phones may join the rematch.
  assert.ok(c.join('cy-id', 'Cy').ok);
  assert.ok(c.startGame());
  assert.equal(c.game.players.length, 3);
});

test('acting for an absent player needs the current screen', () => {
  const c = new HostController('Host', { random: E.rng(10) });
  const ana = seated(c.join('ana-id', 'Ana'));
  c.updateSettings(E.defaultSettings(), false);
  assert.ok(c.startGame());
  c.roll();
  c.deal();
  // Not absent yet: the host can't act for a connected player.
  assert.equal(c.actForAbsent(ana, c.game.round.number, 0), false);
  c.disconnected(ana);
  const r = c.game.round;
  // Choosing: other players' picks may land first, so the move count doesn't matter.
  assert.ok(c.act(HOST_SEAT, { t: 'reveal', index: 0 }, r.number, 0));
  assert.equal(c.actForAbsent(ana, r.number + 1, 0), false); // but the round does
  assert.ok(c.actForAbsent(ana, r.number, 0));
  assert.equal(c.stage, Stage.TABLE);
  // Play until it is Ana's turn.
  for (let guard = 0; c.game.round.toAct !== ana; guard++) {
    assert.ok(guard < 100);
    const round = c.game.round;
    const seat = round.toAct;
    const move = E.toCall(round, seat) > 0 ? { t: 'call' } : { t: 'raise', to: E.minRaiseTo(round, seat) };
    assert.ok(c.act(seat, move, round.number, round.events.length));
  }
  const t = c.game.round;
  assert.equal(t.number, r.number);
  // Not waiting on the host: it can't be "acted for".
  assert.equal(c.actForAbsent(HOST_SEAT, t.number, t.events.length), false);
  // A stale count is ignored; then a double tap: the second, stale "Fold for Ana" is ignored.
  assert.equal(c.actForAbsent(ana, t.number, t.events.length - 1), false);
  assert.ok(c.actForAbsent(ana, t.number, t.events.length));
  assert.equal(c.actForAbsent(ana, t.number, t.events.length), false);
  assert.ok(E.seat(c.game.round, ana).folded);
});

test('joining: ids, unique names, full tables and late arrivals', () => {
  const c = new HostController('  Host  ', { random: E.rng(11) });
  assert.equal(c.join('host', 'Sneaky').ok, false);
  assert.equal(c.join('', 'Blank').ok, false);
  assert.equal(c.join('   ', 'Blank').ok, false);
  assert.equal(c.join(undefined, 'Blank').ok, false);
  assert.equal(seated(c.join('a', 'Ana')), 2);
  assert.equal(seated(c.join('b', 'ana')), 3);
  assert.equal(seated(c.join('c', 'Ana')), 4);
  assert.equal(seated(c.join('d', '   ')), 5);
  assert.equal(seated(c.join('e', 'host')), 6);
  const names = c.snapshotFor(HOST_SEAT).table.players.map((p) => p.name);
  assert.deepEqual(names, ['Host', 'Ana', 'ana 2', 'Ana 3', 'Player', 'host 2']);
  const full = c.join('f', 'Fay');
  assert.equal(full.ok, false);
  assert.match(full.reason, /full \(6 players\)/);
  // A returning phone keeps its seat and may change its name in the lobby.
  assert.deepEqual(c.join('b', 'Bea'), { ok: true, seatId: 3, returning: true });
  assert.equal(c.snapshotFor(3).table.players[2].name, 'Bea');
  // Leaving the lobby frees the seat; the next newcomer gets the next free number.
  c.disconnected(6);
  c.disconnected(HOST_SEAT); // the host never leaves its own table
  assert.deepEqual(c.seatIds, [1, 2, 3, 4, 5]);
  assert.equal(seated(c.join('g', 'Gus')), 6);
  assert.ok(c.startGame());
  // Once the game has started, newcomers are refused but players who drop out keep their seat.
  assert.deepEqual(c.join('h', 'Late'), { ok: false, reason: 'This game has already started.' });
  c.disconnected(2);
  assert.equal(c.isConnected(2), false);
  assert.deepEqual(c.seatIds, [1, 2, 3, 4, 5, 6]);
  assert.deepEqual(c.join('a', 'Renamed'), { ok: true, seatId: 2, returning: true });
  assert.equal(c.isConnected(2), true);
  assert.equal(c.snapshotFor(2).table.players[1].name, 'Ana'); // names are fixed once dealt in
});

test('the host paces the game and settings only change in the lobby', () => {
  const c = new HostController('Host', { random: E.rng(12) });
  assert.equal(c.startGame(), false); // needs two players
  c.join('a', 'Ana');
  c.updateSettings({ startChips: 8, baseBet: 2, raiseBaseEvery: 3, haptics: false }, false);
  c.updateSettings({ startChips: 'lots' }, false); // invalid values fall back to the defaults
  assert.equal(c.settings.startChips, E.defaultSettings().startChips);
  c.updateSettings({ startChips: 8, baseBet: 2, raiseBaseEvery: 3, haptics: false }, false);
  assert.equal(c.roll(), false);
  assert.ok(c.startGame());
  assert.equal(c.game.players[0].id, HOST_SEAT); // not random first: seat order
  assert.equal(c.game.nextFirst, HOST_SEAT);
  c.updateSettings({ startChips: 50 }, true);
  assert.equal(c.settings.startChips, 8);
  assert.equal(c.stage, Stage.INTRO);
  assert.equal(c.deal(), false);
  assert.ok(c.roll());
  assert.equal(c.stage, Stage.ROLLED);
  // Nobody can choose before the deal.
  assert.equal(c.act(HOST_SEAT, { t: 'reveal', index: 0 }, 1, 0), false);
  assert.ok(c.deal());
  assert.equal(c.stage, Stage.CHOOSING);
  assert.deepEqual(c.waitingOn.sort(), [1, 2]);
  assert.equal(c.act(HOST_SEAT, { t: 'reveal', index: 0 }, 2, 0), false); // wrong round
  assert.ok(c.act(HOST_SEAT, { t: 'reveal', index: 0 }, 1, 0));
  assert.equal(c.act(HOST_SEAT, { t: 'reveal', index: 1 }, 1, 1), false); // a second choice
  assert.deepEqual(c.snapshotFor(2).chosen, [HOST_SEAT]);
  assert.equal(c.snapshotFor(2).seq, 1);
  assert.equal(c.snapshotFor(2).game.round.events.length, 0);
  assert.ok(c.act(2, { t: 'reveal', index: 2 }, 1, 0)); // stamped before the host's choice: still fine
  assert.equal(c.stage, Stage.TABLE);
  assert.equal(c.act(c.game.round.toAct, { t: 'dance' }, 1, 2), false);
  assert.equal(c.act(c.game.round.toAct, { t: 'fold' }, 1, 1), false); // stale count
  assert.ok(c.act(c.game.round.toAct, { t: 'fold' }, 1, 2));
  assert.equal(c.stage, Stage.RESULT);
  assert.ok(c.nextRound());
  assert.equal(c.stage, Stage.INTRO);
  assert.equal(c.playAgain(), false);
});

test('snapshots hide history until the end and never carry the seed', () => {
  const c = new HostController('Host', { random: E.rng(13) });
  c.join('a', 'Ana');
  c.join('b', 'Ben');
  c.disconnected(2);
  c.join('a', 'Ana');
  c.updateSettings({ ...E.defaultSettings(), startChips: 3 }, true);
  c.startGame();
  playToEnd(c);
  assert.ok(c.game.history.length > 0);
  assert.notEqual(c.game.seed, 0);
  const over = c.snapshotFor(2);
  assert.equal(over.stage, Stage.OVER);
  assert.equal(over.game.history.length, c.game.history.length);
  assert.equal(over.game.seed, 0);
  for (const r of over.game.history) assert.ok(r.deck.every((x) => x === 0));
  const sum = Object.values(c.game.chips).reduce((a, b) => a + b, 0);
  assert.equal(sum, 9);
});

test('a saved table comes back exactly', () => {
  const c = new HostController('Host', { random: E.rng(14) });
  c.join('a', 'Ana');
  c.join('b', 'Ben');
  c.updateSettings({ ...E.defaultSettings(), startChips: 20 }, false);
  c.startGame();
  c.roll();
  c.deal();
  c.act(HOST_SEAT, { t: 'reveal', index: 1 }, 1, 0);
  const json = JSON.parse(JSON.stringify(c));
  const back = HostController.fromJSON(json, { random: E.rng(15) });
  assert.equal(back.stage, Stage.CHOOSING);
  for (const id of [1, 2, 3]) assert.deepEqual(back.snapshotFor(id), c.snapshotFor(id));
  assert.deepEqual(back.game, c.game);
  // It keeps playing.
  assert.ok(back.act(2, { t: 'reveal', index: 0 }, 1, 1));
  back.markAllOffline();
  assert.deepEqual(back.snapshotFor(1).table.players.map((p) => p.connected), [true, false, false]);
  assert.equal(back.dropOffline(), false); // only in the lobby
  // In the lobby, seats waiting for their phones can be freed.
  const lobby = new HostController('Host');
  lobby.join('a', 'Ana');
  lobby.join('b', 'Ben');
  const l2 = HostController.fromJSON(JSON.parse(JSON.stringify(lobby)));
  l2.markAllOffline();
  l2.join('b', 'Ben');
  assert.ok(l2.dropOffline());
  assert.deepEqual(l2.seatIds, [1, 3]);
  // Not a save.
  for (const bad of [null, {}, { v: 2 }, { ...json, seats: [] }, { ...json, seats: json.seats.slice(1) }, { ...json, seats: [...json.seats, json.seats[1]] }, { ...json, game: 'x' }, { ...json, dealtRound: 'x' }]) {
    assert.throws(() => HostController.fromJSON(bad));
  }
});
