// Port of NetworkPlayTest.kt: a host and phones play over the in-memory transport. Checks that
// games finish, chips are conserved, no phone ever receives anything it may not see, and that
// phones that drop out (or a host tab that reloads) find their seats again.
import test from 'node:test';
import assert from 'node:assert/strict';

import * as E from '../../hit-stay/js/engine.js';
import { HostSession } from '../../hit-stay/js/net/host.js';
import { ClientSession } from '../../hit-stay/js/net/client.js';
import { showsJoinFailure } from '../../hit-stay/js/online.js';
import { MemoryNetwork } from '../../hit-stay/js/net/transport-memory.js';
import { UNKNOWN_CARD } from '../../hit-stay/js/net/redaction.js';
import { Action, ClientMsg, HOST_SEAT, MAX_CLIENT_MESSAGE, Stage, encode, peerIdFor } from '../../hit-stay/js/net/protocol.js';

const FAST_HOST = { helloTimeoutMs: 1000, idleTimeoutMs: 3000, sweepEveryMs: 50, closeGraceMs: 30, resumeGraceMs: 400, relistenDelaysMs: [20, 40, 80, 160, 320, 640] };
const FAST_CLIENT = { pingEveryMs: 200, idleTimeoutMs: 3000, connectTimeoutMs: 500, backoffStepMs: 10, backoffMaxMs: 50, giveUpAfterMs: 1500, leaveGraceMs: 20 };

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function until(check, what, timeoutMs = 8000) {
  const start = Date.now();
  while (!check()) {
    if (Date.now() - start > timeoutMs) throw new Error(`timed out waiting for: ${what}`);
    await sleep(2);
  }
}

function memoryStorage() {
  const m = new Map();
  return {
    getItem: (k) => (m.has(k) ? m.get(k) : null),
    setItem: (k, v) => void m.set(k, String(v)),
    removeItem: (k) => void m.delete(k),
    get size() {
      return m.size;
    },
  };
}

/** Fails if `view` (sent to view.you) carries anything that player may not know. */
function assertNoLeak(view) {
  const g = view.game;
  if (g == null) return;
  assert.equal(g.seed, 0);
  if (view.stage !== Stage.OVER) assert.equal(g.history.length, 0);
  for (const r of [g.round, ...g.history]) {
    if (r == null) continue;
    assert.ok(r.deck.every((c) => c === UNKNOWN_CARD), 'deck leaked');
    const shown = r.phase === E.Phase.DONE ? (r.result?.shown ?? []) : [];
    for (const s of Object.values(r.seats)) {
      if (s.id === view.you || shown.includes(s.id)) continue;
      s.hand.dealt.forEach((v, i) => {
        if (i !== s.hand.revealIndex) assert.equal(v, UNKNOWN_CARD, `seat ${s.id} hidden card leaked to ${view.you}`);
      });
      if (r.phase === E.Phase.REVEAL) assert.equal(s.hand.revealIndex, null, `seat ${s.id} choice leaked to ${view.you}`);
    }
    if (r.phase === E.Phase.REVEAL) assert.ok(r.events.every((e) => e.t !== 'reveal' || e.playerId === view.you), 'choice event leaked');
  }
}

/**
 * Records every snapshot the host made for every seat, so each one a phone receives can be checked
 * against what the host meant to send it (nothing altered, nothing from another seat's view).
 */
function recordViews(host) {
  const views = new Map();
  host.subscribe(() => {
    for (const id of host.controller.seatIds) {
      if (!views.has(id)) views.set(id, new Set());
      views.get(id).add(JSON.stringify(host.controller.snapshotFor(id)));
    }
  });
  return (view) => assert.ok(views.get(view.you)?.has(JSON.stringify(view)), `seat ${view.you} got a snapshot the host never made for it`);
}

let phoneCount = 0;

class Phone {
  constructor(net, code, name, { clientId, timing = FAST_CLIENT, check } = {}) {
    this.net = net;
    this.code = code;
    this.name = name;
    this.clientId = clientId ?? `phone-${name}-${++phoneCount}-${Math.random().toString(36).slice(2)}`;
    this.timing = timing;
    this.check = check;
    this.received = 0;
    this.links = [];
    this.transport = net.transport();
    this.session = new ClientSession({ code, clientId: this.clientId, name, transport: this.transport, timing });
    this.session.subscribe((s) => {
      this.received++;
      assertNoLeak(s);
      this.check?.(s);
    });
    this.session.onLink((l) => this.links.push(l));
    this.session.start();
  }

  get snap() {
    return this.session.snapshot;
  }

  get link() {
    return this.session.link;
  }
}

async function openHost(t, net, { seed = 1, storage = memoryStorage(), timing = FAST_HOST, transport = net.transport() } = {}) {
  const host = new HostSession({ hostName: 'Host', transport, storage, random: E.rng(seed), timing });
  const { code } = await host.open();
  t.after(() => host.close());
  return { host, code, storage, transport };
}

function cleanup(t, phones) {
  t.after(() => phones.forEach((p) => p.session.leave()));
}

const seatConnected = (host, id) => host.snapshot.table.players.find((p) => p.id === id)?.connected === true;

/** A legal move for `seat` using only what its own device can see. */
function choose(view, seat, rnd) {
  const r = view.game?.round;
  if (r == null) return null;
  const nextInt = (a, b) => (b === undefined ? Math.floor(rnd() * a) : a + Math.floor(rnd() * (b - a)));
  switch (r.phase) {
    case E.Phase.REVEAL:
      return Action.reveal(nextInt(3));
    case E.Phase.HITS:
      return E.handTotal(E.seat(r, seat).hand) < r.limit - 2 && nextInt(3) !== 0 ? Action.hit() : Action.stay();
    case E.Phase.BET1:
    case E.Phase.BET2: {
      const min = E.minRaiseTo(r, seat);
      if (nextInt(7) === 0) return Action.fold();
      if (min != null && nextInt(3) === 0) return Action.raise(nextInt(min, E.maxRaiseTo(r, seat) + 1));
      if (E.toCall(r, seat) > 0) return Action.call();
      if (min != null) return Action.raise(min);
      return Action.fold();
    }
    default:
      return null;
  }
}

/** Waits until `phone` shows what the host shows (same stage, round and move count). */
async function synced(phone, host) {
  const hv = host.snapshot;
  await until(() => {
    const v = phone.snap;
    return v != null && v.seq === hv.seq && v.stage === hv.stage && v.game?.round?.number === hv.game?.round?.number;
  }, `seat ${phone.snap?.you} in sync`);
  return phone.snap;
}

/** Plays one move for whoever the table waits on: phones from their own view, absent players by the host. */
async function step(host, bySeat, rnd) {
  const hv = host.snapshot;
  switch (hv.stage) {
    case Stage.INTRO:
      return host.roll();
    case Stage.ROLLED:
      return host.deal();
    case Stage.RESULT:
      return host.nextRound();
    case Stage.CHOOSING:
    case Stage.TABLE: {
      const seat = host.controller.waitingOn[0];
      const phone = bySeat.get(seat);
      const r = hv.game.round;
      if (seat !== HOST_SEAT && !host.controller.isConnected(seat)) {
        assert.ok(host.actForAbsent(seat, r.number, hv.seq));
        return true;
      }
      const view = phone ? await synced(phone, host) : hv;
      const action = choose(view, seat, rnd);
      if (phone) assert.ok(phone.session.act(action, r.number, view.seq));
      else assert.ok(host.act(action, r.number, view.seq));
      await until(() => host.snapshot.seq > view.seq || host.snapshot.stage !== hv.stage, 'move applied');
      return true;
    }
    default:
      throw new Error(`unexpected ${hv.stage}`);
  }
}

test('four players play two complete games', async (t) => {
  const net = new MemoryNetwork({ latency: 1 });
  const { host } = await openHost(t, net, { seed: 1 });
  const matchesHost = recordViews(host);
  const offlineSeen = new Set();
  host.subscribe((s) => s.table.players.forEach((p) => p.connected || offlineSeen.add(p.id)));
  host.subscribe(assertNoLeak);
  const phones = ['Ana', 'Bo', 'Cy'].map((name) => new Phone(net, host.code, name, { check: matchesHost }));
  cleanup(t, phones);
  await until(() => host.snapshot.table.players.length === 4 && phones.every((p) => p.snap != null), 'everyone joined');
  // Seats are assigned in arrival order: map them from each phone's own view.
  const bySeat = new Map(phones.map((p) => [p.snap.you, p]));
  assert.deepEqual([...bySeat.keys()].sort(), [2, 3, 4]);
  assert.ok(phones.every((p) => p.link.state === 'online'));
  host.updateSettings({ ...E.defaultSettings(), startChips: 8 }, true);
  assert.ok(host.startGame());

  const rnd = E.rng(5);
  let games = 0;
  let dropped = false;
  let moves = 0;
  while (games < 2) {
    const hv = host.snapshot;
    switch (hv.stage) {
      case Stage.INTRO:
        host.roll();
        break;
      case Stage.ROLLED:
        host.deal();
        break;
      case Stage.RESULT:
        host.nextRound();
        break;
      case Stage.OVER: {
        const truth = host.controller.game;
        assert.equal(Object.values(truth.chips).reduce((a, b) => a + b, 0), 8 * 4);
        await Promise.all(phones.map((p) => synced(p, host)));
        for (const p of phones) assert.equal(p.snap.game.history.length, truth.history.length);
        games++;
        if (games < 2) {
          // A rematch goes back to the lobby with everyone still connected.
          assert.ok(host.playAgain());
          assert.equal(host.snapshot.stage, Stage.LOBBY);
          assert.equal(host.snapshot.table.players.length, 4);
          assert.ok(host.startGame());
        }
        break;
      }
      case Stage.CHOOSING:
      case Stage.TABLE: {
        // Whoever is awaited acts from the view on their own device.
        for (const seat of host.controller.waitingOn) {
          const phone = bySeat.get(seat);
          // One phone loses its connection mid-game once, and comes back by itself.
          if (!dropped && phone && hv.stage === Stage.TABLE) {
            dropped = true;
            phone.transport.cutLinks();
            await until(() => offlineSeen.has(seat), 'seat marked gone');
            await until(() => seatConnected(host, seat) && phone.link.state === 'online', 'seat back');
            assert.ok(phone.links.some((l) => l.state === 'reconnecting'));
          }
          const view = phone ? await synced(phone, host) : host.snapshot;
          const action = choose(view, seat, rnd);
          if (action == null) continue;
          const r = view.game.round;
          if (phone) assert.ok(phone.session.act(action, r.number, view.seq));
          else assert.ok(host.act(action, r.number, view.seq));
          await until(() => host.snapshot.seq > view.seq || host.snapshot.stage !== hv.stage, `move applied: seat ${seat} ${JSON.stringify(action)}`);
          moves++;
          break;
        }
        break;
      }
      default:
        assert.fail(`unexpected ${hv.stage}`);
    }
  }
  assert.ok(dropped);
  assert.ok(moves > 20);
  t.diagnostic(`${moves} moves; snapshots checked per phone: ${phones.map((p) => p.received).join(', ')}`);
  // Every phone checked every snapshot it received.
  for (const p of phones) assert.ok(p.received > moves / 2, `${p.name} received ${p.received}`);
  await host.close();
  await until(() => phones.every((p) => p.link.state === 'ended'), 'phones notified');
  for (const p of phones) assert.deepEqual(p.link, { state: 'ended', title: 'Table closed', reason: 'The host closed the table.' });
});

test('stale or duplicate moves are ignored', async (t) => {
  const net = new MemoryNetwork();
  const { host } = await openHost(t, net, { seed: 2 });
  const phone = new Phone(net, host.code, 'Ana');
  cleanup(t, [phone]);
  await until(() => host.snapshot.table.players.length === 2, 'joined');
  host.startGame();
  host.roll();
  host.deal();
  const r = host.snapshot.game.round;
  // The host chooses; then the same stamped move twice from the phone: only one applies.
  assert.ok(host.act(Action.reveal(0), r.number, host.snapshot.seq));
  // The phone's own view is shorter (the host's choice is hidden) but stamps the host's count.
  await until(() => phone.snap?.seq === 1, 'phone synced');
  const view = phone.snap;
  assert.equal(view.game.round.events.length, 0);
  assert.deepEqual(view.chosen, [HOST_SEAT]);
  phone.session.act(Action.reveal(1), view.game.round.number, view.seq);
  phone.session.act(Action.reveal(2), view.game.round.number, view.seq);
  await until(() => host.snapshot.stage === Stage.TABLE, 'phone choice applied');
  await sleep(100);
  const final = host.controller.game.round;
  assert.equal(E.seat(final, 2).hand.revealIndex, 1);
  assert.equal(final.events.length, 2);
  // A double tap at the table: the second, stale move does nothing.
  const seq = host.snapshot.seq;
  const actor = final.toAct;
  const move = E.toCall(final, actor) > 0 ? Action.call() : Action.raise(E.minRaiseTo(final, actor));
  if (actor === HOST_SEAT) {
    assert.ok(host.act(move, final.number, seq));
    assert.equal(host.act(move, final.number, seq), false);
  } else {
    await synced(phone, host);
    phone.session.act(move, final.number, seq);
    phone.session.act(move, final.number, seq);
    await until(() => host.snapshot.seq > seq, 'move applied');
    await sleep(100);
  }
  assert.equal(host.controller.game.round.events.length, 3);
});

test('simultaneous choices all count, but stale bets do not', async (t) => {
  const net = new MemoryNetwork();
  const { host } = await openHost(t, net, { seed: 4 });
  const ana = new Phone(net, host.code, 'Ana');
  const ben = new Phone(net, host.code, 'Ben');
  cleanup(t, [ana, ben]);
  await until(() => host.snapshot.table.players.length === 3, 'joined');
  host.startGame();
  host.roll();
  host.deal();
  await until(() => [ana, ben].every((p) => p.snap?.stage === Stage.CHOOSING), 'phones dealt');
  // Both phones choose from the same screen (seq 0) while the host chooses too.
  const a = ana.snap;
  const b = ben.snap;
  assert.ok(host.act(Action.reveal(0), a.game.round.number, 0));
  ana.session.act(Action.reveal(1), a.game.round.number, a.seq);
  ben.session.act(Action.reveal(2), b.game.round.number, b.seq);
  await until(() => host.snapshot.stage === Stage.TABLE, 'everyone chose');
  const r = host.controller.game.round;
  assert.deepEqual([1, 2, 3].map((id) => E.seat(r, id).hand.revealIndex), [0, 1, 2]);
  // A betting move stamped with an old count is ignored.
  const actor = r.toAct;
  if (actor === HOST_SEAT) assert.equal(host.act(Action.fold(), r.number, r.events.length - 1), false);
  else {
    const phone = actor === ana.snap.you ? ana : ben;
    await synced(phone, host);
    const resyncs = phone.received;
    assert.ok(phone.session.act(Action.fold(), r.number, r.events.length - 1));
    // The host answers a stale move by bringing that phone up to date.
    await until(() => phone.received > resyncs, 'resync');
  }
  await sleep(50);
  assert.equal(host.controller.game.round.events.length, r.events.length);
});

test('late joiners are refused but returning players get their seat', async (t) => {
  const net = new MemoryNetwork();
  const { host } = await openHost(t, net, { seed: 3 });
  const ana = new Phone(net, host.code, 'Ana');
  cleanup(t, [ana]);
  await until(() => host.snapshot.table.players.length === 2, 'joined');
  host.startGame();
  const late = new Phone(net, host.code, 'Late');
  cleanup(t, [late]);
  await until(() => late.link.state === 'refused', 'refused');
  assert.deepEqual(late.link, { state: 'refused', reason: 'This game has already started.', stage: 'hello' });
  assert.equal(late.session.progress.failed.stage, 'hello');
  ana.session.leave();
  await until(() => !seatConnected(host, 2), 'gone');
  assert.equal(host.snapshot.table.players.length, 2); // the seat is kept during a game
  const again = new Phone(net, host.code, 'Ana', { clientId: ana.clientId });
  cleanup(t, [again]);
  await until(() => seatConnected(host, 2) && again.snap?.you === 2, 'back');
  assert.equal(again.snap.stage, Stage.INTRO);
});

test('a full table refuses a seventh phone; leaving the lobby frees the seat', async (t) => {
  const net = new MemoryNetwork();
  const { host } = await openHost(t, net, { seed: 30 });
  const phones = ['A', 'B', 'C', 'D', 'E'].map((n) => new Phone(net, host.code, n));
  cleanup(t, phones);
  await until(() => host.snapshot.table.players.length === 6, 'table full');
  const extra = new Phone(net, host.code, 'F');
  cleanup(t, [extra]);
  await until(() => extra.link.state === 'refused', 'refused');
  assert.match(extra.link.reason, /full/);
  phones[0].session.leave();
  await until(() => host.snapshot.table.players.length === 5, 'seat freed');
  assert.ok(host.snapshot.table.players.every((p) => p.connected));
});

test('a second phone with the same id takes the seat and the first stops', async (t) => {
  const net = new MemoryNetwork();
  const { host } = await openHost(t, net, { seed: 5 });
  const first = new Phone(net, host.code, 'Ana');
  cleanup(t, [first]);
  await until(() => first.snap?.you === 2, 'first seated');
  const second = new Phone(net, host.code, 'Ana', { clientId: first.clientId });
  cleanup(t, [second]);
  await until(() => second.snap?.you === 2, 'second seated');
  await until(() => first.link.state === 'ended', 'first told');
  assert.equal(first.link.title, 'Joined elsewhere');
  await sleep(300); // the first phone must not reconnect and steal the seat back
  assert.equal(second.link.state, 'online');
  assert.equal(first.link.state, 'ended');
  assert.ok(!first.links.some((l) => l.state === 'reconnecting'));
  assert.equal(host.snapshot.table.players.length, 2);
  assert.ok(seatConnected(host, 2));
});

test('a rematch returns to the lobby without players who left', async (t) => {
  const net = new MemoryNetwork();
  const { host } = await openHost(t, net, { seed: 6 });
  const ana = new Phone(net, host.code, 'Ana');
  const ben = new Phone(net, host.code, 'Ben');
  cleanup(t, [ana, ben]);
  await until(() => host.snapshot.table.players.length === 3 && ana.snap && ben.snap, 'joined');
  const bySeat = new Map([ana, ben].map((p) => [p.snap.you, p]));
  host.updateSettings({ ...E.defaultSettings(), startChips: 4 }, false);
  assert.ok(host.startGame());
  // Ben leaves mid-game: his seat stays (the host plays it out for him) until the rematch.
  ben.session.leave();
  const benSeat = [...bySeat].find(([, p]) => p === ben)[0];
  bySeat.delete(benSeat);
  await until(() => !seatConnected(host, benSeat), 'ben gone');
  const rnd = E.rng(60);
  for (let guard = 0; host.snapshot.stage !== Stage.OVER; guard++) {
    assert.ok(guard < 5000, 'game did not end');
    await step(host, bySeat, rnd);
  }
  assert.ok(host.playAgain());
  assert.equal(host.snapshot.stage, Stage.LOBBY);
  assert.deepEqual(host.snapshot.table.players.map((p) => p.name), ['Host', 'Ana']);
  await until(() => ana.snap.stage === Stage.LOBBY && ana.snap.table.players.length === 2, 'ana in the new lobby');
  // A new phone can join the rematch.
  const cy = new Phone(net, host.code, 'Cy');
  cleanup(t, [cy]);
  await until(() => host.snapshot.table.players.length === 3, 'cy joined');
  assert.ok(host.startGame());
  assert.equal(host.controller.game.players.length, 3);
});

test('acting for an absent player is stamped like any move', async (t) => {
  const net = new MemoryNetwork();
  const { host } = await openHost(t, net, { seed: 7 });
  const ana = new Phone(net, host.code, 'Ana');
  cleanup(t, [ana]);
  await until(() => ana.snap?.you === 2, 'joined');
  host.updateSettings(E.defaultSettings(), false);
  host.startGame();
  host.roll();
  host.deal();
  const r = host.snapshot.game.round;
  assert.equal(host.actForAbsent(2, r.number, 0), false); // Ana is still here
  ana.transport.destroy(); // her phone is gone
  await until(() => !seatConnected(host, 2), 'ana gone');
  // Choosing is exempt from the move count (others keep choosing meanwhile).
  assert.ok(host.act(Action.reveal(0), r.number, 0));
  assert.ok(host.actForAbsent(2, r.number, 0));
  assert.equal(host.snapshot.stage, Stage.TABLE);
  for (let guard = 0; host.controller.game.round.toAct !== 2; guard++) {
    assert.ok(guard < 50);
    const cur = host.controller.game.round;
    host.act(E.toCall(cur, 1) > 0 ? Action.call() : Action.raise(E.minRaiseTo(cur, 1)), cur.number, host.snapshot.seq);
  }
  const seq = host.snapshot.seq;
  assert.equal(host.actForAbsent(2, r.number, seq - 1), false);
  assert.ok(host.actForAbsent(2, r.number, seq));
  assert.equal(host.actForAbsent(2, r.number, seq), false); // a double tap
  assert.ok(E.seat(host.controller.game.round, 2).folded);
});

test('a reloaded host tab reopens the same table and the phones come back', async (t) => {
  const net = new MemoryNetwork();
  const storage = memoryStorage();
  const t1 = net.transport();
  const host = new HostSession({ hostName: 'Host', transport: t1, storage, random: E.rng(8), timing: FAST_HOST });
  const { code } = await host.open();
  assert.equal(HostSession.saved({ storage }).code, code);
  const ana = new Phone(net, code, 'Ana');
  const ben = new Phone(net, code, 'Ben');
  cleanup(t, [ana, ben]);
  await until(() => host.snapshot.table.players.length === 3 && ana.snap && ben.snap, 'joined');
  host.updateSettings({ ...E.defaultSettings(), startChips: 20 }, false);
  host.startGame();
  host.roll();
  host.deal();
  assert.ok(host.act(Action.reveal(0), 1, 0));
  await until(() => ana.snap.stage === Stage.CHOOSING, 'ana dealt');
  ana.session.act(Action.reveal(1), 1, ana.snap.seq);
  await until(() => host.snapshot.seq === 2, 'ana chose');
  const before = host.controller.game;
  const anaSeat = ana.snap.you;
  const benSeat = ben.snap.you;

  // The tab is killed: no goodbye, and its registration lingers a moment on the signalling server.
  t1.destroy({ holdIdMs: 120 });
  host.dispose();
  await until(() => ana.link.state === 'reconnecting' && ben.link.state === 'reconnecting', 'phones notice');

  assert.equal(await HostSession.resume({ storage: memoryStorage(), transport: net.transport() }), null);
  const resumed = HostSession.load({ storage, transport: net.transport(), random: E.rng(9), timing: FAST_HOST });
  t.after(() => resumed.close());
  assert.ok(resumed);
  assert.equal(resumed.code, code);
  assert.equal(resumed.snapshot.stage, Stage.CHOOSING);
  assert.deepEqual(resumed.controller.game, before);
  assert.deepEqual(resumed.snapshot.table.players.map((p) => p.connected), [true, false, false]);
  const statuses = [];
  resumed.onStatus((s) => statuses.push(s.state));
  assert.deepEqual(await resumed.open(), { code });
  assert.ok(statuses.includes('reconnecting'), 'the old registration was still there');
  assert.equal(statuses.at(-1), 'open');

  await until(() => seatConnected(resumed, anaSeat) && seatConnected(resumed, benSeat), 'seats back');
  await until(() => [ana, ben].every((p) => p.link.state === 'online' && p.snap.seq === resumed.snapshot.seq), 'phones in sync');
  assert.equal(ana.snap.you, anaSeat);
  assert.equal(E.seat(ana.snap.game.round, anaSeat).hand.revealIndex, 1);
  // The game carries on where it was.
  ben.session.act(Action.reveal(2), 1, ben.snap.seq);
  await until(() => resumed.snapshot.stage === Stage.TABLE, 'everyone chose');
  assert.deepEqual([1, 2, 3].map((id) => E.seat(resumed.controller.game.round, id).hand.revealIndex), [0, 1, 2]);
  const saved = HostSession.saved({ storage });
  assert.equal(saved.stage, Stage.TABLE);
  await resumed.close();
  assert.equal(HostSession.saved({ storage }), null);
  assert.equal(storage.size, 0);
  await until(() => ana.link.state === 'ended' && ben.link.state === 'ended', 'phones told');
});

test('after a reload, lobby seats whose phones never return are freed', async (t) => {
  const net = new MemoryNetwork();
  const storage = memoryStorage();
  const t1 = net.transport();
  const host = new HostSession({ hostName: 'Host', transport: t1, storage, random: E.rng(10), timing: FAST_HOST });
  const { code } = await host.open();
  const ana = new Phone(net, code, 'Ana');
  const ben = new Phone(net, code, 'Ben');
  cleanup(t, [ana, ben]);
  await until(() => host.snapshot.table.players.length === 3, 'joined');
  t1.destroy();
  host.dispose();
  ben.transport.destroy(); // Ben's phone went away too
  const resumed = await HostSession.resume({ storage, transport: net.transport(), timing: FAST_HOST });
  t.after(() => resumed.close());
  assert.equal(resumed.code, code);
  assert.equal(resumed.snapshot.stage, Stage.LOBBY);
  assert.equal(resumed.snapshot.table.players.length, 3);
  await until(() => ana.link.state === 'online' && seatConnected(resumed, 2), 'ana back');
  await until(() => resumed.snapshot.table.players.length === 2, 'ben freed', 3000);
  assert.deepEqual(resumed.snapshot.table.players.map((p) => p.name), ['Host', 'Ana']);
});

test('a table whose code was lost registers again and keeps its players', async (t) => {
  const net = new MemoryNetwork();
  const { host, code, transport } = await openHost(t, net, { seed: 11 });
  const ana = new Phone(net, code, 'Ana');
  cleanup(t, [ana]);
  await until(() => ana.link.state === 'online', 'joined');
  const statuses = [];
  host.onStatus((s) => statuses.push(s.state));
  transport.loseListeners();
  await until(() => statuses.includes('reconnecting') && host.status.state === 'open', 'registered again');
  assert.ok(net.isListening(peerIdFor(code)));
  assert.equal(ana.link.state, 'online');
  const ben = new Phone(net, code, 'Ben');
  cleanup(t, [ben]);
  await until(() => host.snapshot.table.players.length === 3, 'ben joined');
});

test('malformed and oversized messages are ignored or cut off', async (t) => {
  const net = new MemoryNetwork();
  const { host, code } = await openHost(t, net, { seed: 12 });
  const ana = new Phone(net, code, 'Ana');
  cleanup(t, [ana]);
  await until(() => ana.link.state === 'online', 'ana joined');
  const raw = await net.transport().connect(peerIdFor(code));
  const got = [];
  let rawClosed = false;
  raw.onMessage((text) => got.push(JSON.parse(text)));
  raw.onClose(() => (rawClosed = true));
  const garbage = [
    'not json',
    '[]',
    'null',
    '{"t":"nope"}',
    '{"t":"act","action":{"t":"fold"},"round":1,"seq":0}', // not seated yet
    '{"t":"ping"}', // not seated yet: no answer
    '{"t":"hello","clientId":5,"name":"x"}',
    '{"t":"hello","clientId":"host","name":"Sneaky"}', // refused below: it must not be seated
  ];
  for (const g of garbage.slice(0, -1)) raw.send(g);
  await sleep(50);
  assert.deepEqual(got, []);
  assert.equal(rawClosed, false);
  raw.send(encode(ClientMsg.hello('raw-id', '  Mallory  ')));
  await until(() => got.some((m) => m.t === 'snapshot'), 'raw seated');
  const mine = got.find((m) => m.t === 'snapshot').snapshot;
  assert.equal(mine.you, 3);
  assert.equal(mine.table.players[2].name, 'Mallory');
  host.startGame();
  host.roll();
  host.deal();
  await until(() => got.at(-1)?.snapshot?.stage === Stage.CHOOSING, 'raw dealt');
  await sleep(20);
  const before = JSON.stringify(host.controller.game);
  const count = got.length;
  for (const bad of [
    '{"t":"act","action":{"t":"raise","to":"5"},"round":1,"seq":0}',
    '{"t":"act","action":{"t":"reveal","index":7},"round":1,"seq":0}',
    '{"t":"act","action":{"t":"reveal"},"round":1,"seq":0}',
    '{"t":"act","round":1,"seq":0}',
    '{"t":"hello","clientId":"other","name":"Again"}', // already seated: ignored
    '{"t":"act","action":{"t":"fold"},"round":1,"seq":0}', // well formed but illegal now
  ]) {
    raw.send(bad);
  }
  await sleep(50);
  assert.equal(JSON.stringify(host.controller.game), before);
  assert.deepEqual(host.controller.seatIds, [1, 2, 3]);
  // The illegal move got a resync; nothing else got an answer.
  assert.equal(got.length, count + 1);
  // A message beyond the limit closes that connection only.
  raw.send(`{"t":"ping","pad":"${'x'.repeat(MAX_CLIENT_MESSAGE)}"}`);
  await until(() => rawClosed, 'oversized message cut off');
  await until(() => !seatConnected(host, 3), 'raw seat offline');
  assert.equal(ana.link.state, 'online');
  // A device claiming the host's id is refused.
  const sneaky = await net.transport().connect(peerIdFor(code));
  const answers = [];
  sneaky.onMessage((text) => answers.push(JSON.parse(text)));
  sneaky.send(garbage.at(-1));
  await until(() => answers.length > 0, 'refusal');
  assert.deepEqual(answers, [{ t: 'rejected', reason: 'Invalid device id.' }]);
});

test('devices must say hello promptly and speak the same protocol', async (t) => {
  const net = new MemoryNetwork();
  const { host, code } = await openHost(t, net, { seed: 13, timing: { ...FAST_HOST, helloTimeoutMs: 150 } });
  // Keeps the connection busy with pings, which must not reset the deadline.
  const silent = await net.transport().connect(peerIdFor(code));
  let silentClosed = false;
  silent.onClose(() => (silentClosed = true));
  const pinger = setInterval(() => silent.send(encode(ClientMsg.ping())), 20);
  t.after(() => clearInterval(pinger));
  await until(() => silentClosed, 'silent device dropped', 2000);
  clearInterval(pinger);
  const future = await net.transport().connect(peerIdFor(code));
  const answers = [];
  future.onMessage((text) => answers.push(JSON.parse(text)));
  future.send(encode(ClientMsg.hello('future-id', 'Zed', 2)));
  await until(() => answers.length > 0, 'refused');
  assert.equal(answers[0].t, 'rejected');
  assert.match(answers[0].reason, /different version/);
  assert.equal(host.snapshot.table.players.length, 1);
  // Strangers that never say hello can't crowd out a phone that is joining.
  const strangers = await Promise.all(Array.from({ length: 9 }, () => net.transport().connect(peerIdFor(code))));
  let firstClosed = false;
  strangers[0].onClose(() => (firstClosed = true));
  await until(() => firstClosed, 'oldest stranger dropped', 1000);
  const ana = new Phone(net, code, 'Ana');
  cleanup(t, [ana]);
  await until(() => ana.link.state === 'online', 'ana joined anyway');
});

test('a silent connection is dropped on both sides and the phone comes back', async (t) => {
  const net = new MemoryNetwork();
  const { host, code } = await openHost(t, net, { seed: 14, timing: { ...FAST_HOST, idleTimeoutMs: 300 } });
  const timing = { ...FAST_CLIENT, pingEveryMs: 50, idleTimeoutMs: 300 };
  const ana = new Phone(net, code, 'Ana', { timing });
  cleanup(t, [ana]);
  await until(() => ana.link.state === 'online', 'joined');
  host.startGame();
  await sleep(500); // pings keep a healthy connection alive
  assert.ok(seatConnected(host, 2));
  const offline = [];
  host.subscribe((s) => offline.push(!s.table.players[1].connected));
  ana.transport.freezeLinks();
  await until(() => offline.includes(true), 'host noticed', 2000);
  await until(() => ana.links.some((l) => l.state === 'reconnecting'), 'phone noticed', 2000);
  await until(() => seatConnected(host, 2) && ana.link.state === 'online', 'back', 2000);
});

test("a phone gives up on a table it can't reach, or loses for good", async (t) => {
  const net = new MemoryNetwork();
  const nobody = new Phone(net, 'ABCDEF', 'Ana', { timing: { ...FAST_CLIENT, waitForTableMs: 300 } });
  cleanup(t, [nobody]);
  await until(() => nobody.link.state === 'ended', 'gave up');
  assert.equal(nobody.link.title, "Couldn't join");
  assert.equal(nobody.link.stage, 'lookup');
  assert.match(nobody.link.reason, /No table with the code ABCDEF is online\. Check the code/);
  assert.deepEqual(nobody.links.map((l) => l.state), ['connecting', 'ended']);

  const { host, code, transport } = await openHost(t, net, { seed: 15 });
  const ben = new Phone(net, code, 'Ben');
  cleanup(t, [ben]);
  await until(() => ben.link.state === 'online', 'joined');
  transport.destroy();
  host.dispose();
  await until(() => ben.link.state === 'reconnecting', 'reconnecting');
  assert.ok(ben.link.attempt >= 1);
  await until(() => ben.link.state === 'ended', 'gave up', 5000);
  assert.equal(ben.link.title, 'Connection lost');
  const attempts = ben.links.filter((l) => l.state === 'reconnecting').map((l) => l.attempt);
  assert.ok(attempts.length > 2);
  assert.deepEqual(attempts, [...attempts].sort((a, b) => a - b));
});

test('acting while not connected does nothing, and leaving says goodbye', async (t) => {
  const net = new MemoryNetwork();
  const { host, code } = await openHost(t, net, { seed: 16 });
  const ana = new Phone(net, code, 'Ana');
  cleanup(t, [ana]);
  assert.equal(ana.session.act(Action.fold(), 1, 0), false); // not connected yet
  assert.equal(ana.session.act({ t: 'dance' }, 1, 0), false);
  await until(() => ana.link.state === 'online', 'joined');
  assert.equal(ana.session.act(Action.fold(), 1, 0), true); // sent (the host ignores it: no game)
  const seen = [];
  const off = ana.session.subscribe((s) => seen.push(s));
  assert.equal(seen.length, 1); // the latest snapshot straight away
  off();
  ana.session.leave();
  await until(() => host.snapshot.table.players.length === 1, 'seat freed');
  assert.equal(ana.session.act(Action.fold(), 1, 0), false);
});

// ---------------------------------------------------------------- join stages

const WAIT_CLIENT = { ...FAST_CLIENT, waitForTableMs: 4000, helloTimeoutMs: 300, snapshotTimeoutMs: 300 };

test('joining walks through every stage and reports the path', async (t) => {
  const net = new MemoryNetwork();
  net.relay = true;
  const { code } = await openHost(t, net, { seed: 40 });
  const ana = new Phone(net, code, 'Ana', { timing: WAIT_CLIENT });
  const seen = [];
  ana.session.onProgress((p) => seen.push(JSON.stringify(p.stages)));
  cleanup(t, [ana]);
  await until(() => ana.link.state === 'online', 'joined');
  const p = ana.session.progress;
  assert.deepEqual(p.stages, { lookup: 'ok', negotiate: 'ok', channel: 'ok', hello: 'ok', snapshot: 'ok' });
  assert.equal(p.failed, null);
  assert.equal(p.path.kind, 'relay');
  // Each stage became active before it completed, in order.
  const firstActive = (stage) => seen.findIndex((x) => JSON.parse(x)[stage] === 'active');
  const order = ['lookup', 'negotiate', 'channel', 'hello', 'snapshot'].map(firstActive);
  assert.ok(order.every((i, k) => i >= 0 && (k === 0 || i > order[k - 1])), `stages in order: ${order}`);
});

test('a phone waits for a table that comes online later (a host waking up)', async (t) => {
  const net = new MemoryNetwork();
  const ana = new Phone(net, 'WAKEUP', 'Ana', { timing: WAIT_CLIENT });
  cleanup(t, [ana]);
  await until(() => ana.session.progress.waiting, 'waiting for the table');
  assert.equal(ana.link.state, 'connecting');
  assert.equal(ana.session.progress.stages.lookup, 'failed');
  // The host's table registers its code a moment later.
  const host = new HostSession({ hostName: 'Host', transport: net.transport(), code: 'WAKEUP', timing: FAST_HOST });
  t.after(() => host.close());
  await host.open();
  await until(() => ana.link.state === 'online', 'joined once the table was online');
  assert.equal(ana.session.progress.waiting, false);
  assert.equal(host.snapshot.table.players.length, 2);
});

test('no network path between the phones: joining stops at negotiation', async (t) => {
  const net = new MemoryNetwork();
  const { code } = await openHost(t, net, { seed: 41 });
  net.noPath = true;
  const ana = new Phone(net, code, 'Ana', { timing: WAIT_CLIENT });
  cleanup(t, [ana]);
  await until(() => ana.link.state === 'ended', 'gave up');
  assert.equal(ana.link.stage, 'negotiate');
  assert.match(ana.link.reason, /network path/);
  assert.equal(ana.session.progress.failed.stage, 'negotiate');
  assert.equal(ana.session.progress.stages.lookup, 'ok');
});

test('a table that never answers the hello, or never sends the lobby, says where it stopped', async (t) => {
  const net = new MemoryNetwork();
  // A "table" that accepts connections but never answers.
  const mute = await net.transport().listen(peerIdFor('MUTEAA'));
  t.after(() => mute.close());
  mute.onConnection(() => {});
  const ana = new Phone(net, 'MUTEAA', 'Ana', { timing: { ...WAIT_CLIENT, firstAttempts: 1 } });
  cleanup(t, [ana]);
  await until(() => ana.link.state === 'ended', 'gave up on hello');
  assert.equal(ana.link.stage, 'hello');
  assert.equal(ana.session.progress.stages.channel, 'ok');

  // A table that welcomes the phone but never sends a snapshot.
  const half = await net.transport().listen(peerIdFor('HAFTAA'));
  t.after(() => half.close());
  half.onConnection((link) => link.onMessage(() => link.send(JSON.stringify({ t: 'welcome', seat: 2 }))));
  const ben = new Phone(net, 'HAFTAA', 'Ben', { timing: { ...WAIT_CLIENT, firstAttempts: 1 } });
  cleanup(t, [ben]);
  await until(() => ben.link.state === 'ended', 'gave up on the lobby');
  assert.equal(ben.link.stage, 'snapshot');
  assert.equal(ben.session.progress.stages.hello, 'ok');
});

test('waiting for a table does not use up the retries for what happens once it is there', async (t) => {
  const net = new MemoryNetwork();
  const ana = new Phone(net, 'WAKEUQ', 'Ana', { timing: WAIT_CLIENT });
  cleanup(t, [ana]);
  const noPathAttempts = new Set();
  ana.session.onProgress((p) => {
    if (p.failed?.code === 'no-path') noPathAttempts.add(p.attempt);
  });
  // Several attempts find no table...
  await until(() => ana.session.progress.attempt >= 5, 'a few attempts while waiting');
  assert.equal(ana.link.state, 'connecting');
  // ...then it comes online, but the phones have no network path: still two tries, as for a
  // table that was there from the start.
  net.noPath = true;
  const host = new HostSession({ hostName: 'Host', transport: net.transport(), code: 'WAKEUQ', timing: FAST_HOST });
  t.after(() => host.close());
  await host.open();
  await until(() => ana.link.state === 'ended', 'gave up');
  assert.equal(ana.link.code, 'no-path');
  assert.equal(noPathAttempts.size, WAIT_CLIENT.pathAttempts ?? 2);
});

test('a seated phone that loses the table for good is told the connection was lost, not that joining failed', async (t) => {
  const net = new MemoryNetwork();
  const { host, code, transport } = await openHost(t, net, { seed: 42 });
  const ana = new Phone(net, code, 'Ana', { timing: WAIT_CLIENT });
  cleanup(t, [ana]);
  let progress = null;
  ana.session.onProgress((p) => (progress = p));
  await until(() => ana.link.state === 'online', 'seated');
  const view = (snapshot) => ({ ended: ana.link.state === 'ended' || ana.link.state === 'refused', snapshot, progress, link: ana.link });
  // The host's phone vanishes without a word (no "closed" message).
  transport.destroy();
  host.dispose();
  await until(() => ana.link.state === 'ended', 'gave up', 8000);
  assert.equal(ana.link.title, 'Connection lost');
  // Its reconnect attempts failed at the lookup, yet the screen keeps the last view...
  assert.equal(progress.stages.lookup, 'failed');
  assert.ok(ana.snap, 'the last snapshot is kept');
  assert.equal(showsJoinFailure(view(ana.snap)), false);
  // ...while the same ending without ever reaching the lobby is a failed join.
  assert.equal(showsJoinFailure(view(null)), true);
});

test("an attempt the phone gave up on can't change the next attempt's progress", async (t) => {
  // A transport whose first attempt reports its stages only after the phone's own deadline.
  let calls = 0;
  const transport = {
    connect(id, { timeoutMs, onStage }) {
      calls++;
      onStage('lookup', 'active');
      if (calls === 1) {
        setTimeout(() => {
          onStage('lookup', 'ok');
          onStage('negotiate', 'active');
          onStage('negotiate', 'ok');
          onStage('channel', 'active');
          onStage('channel', 'ok', { path: { kind: 'relay' } });
        }, timeoutMs + 2300);
      }
      return new Promise(() => {}); // never settles
    },
    listen() {
      return new Promise(() => {});
    },
    destroy() {},
  };
  const session = new ClientSession({ code: 'STXEAA', clientId: 'c1', name: 'Ana', transport, timing: { ...WAIT_CLIENT, connectTimeoutMs: 100 } });
  t.after(() => session.leave());
  session.start();
  await until(() => calls === 2, 'second attempt', 5000);
  await sleep(600); // past the first attempt's late reports
  const p = session.progress;
  assert.equal(p.attempt, 2);
  assert.equal(p.stages.lookup, 'active');
  assert.equal(p.stages.negotiate, 'pending');
  assert.equal(p.stages.channel, 'pending');
  assert.equal(p.path, null);
});
