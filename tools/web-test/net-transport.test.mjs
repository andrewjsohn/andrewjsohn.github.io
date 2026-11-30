// The PeerJS transport against a fake PeerJS that mimics its events (ids, signalling drops,
// 'peer-unavailable', a 16 KiB data channel limit), plus the memory transport's own guarantees.
import test from 'node:test';
import assert from 'node:assert/strict';

import { createPeerTransport, loadPeerJS } from '../../hit-stay/js/net/transport-peer.js';
import { STUN_SERVERS } from '../../hit-stay/js/net/ice.js';
import { MemoryNetwork } from '../../hit-stay/js/net/transport-memory.js';
import { ErrorCode } from '../../hit-stay/js/net/transport.js';
import { HostSession } from '../../hit-stay/js/net/host.js';
import { ClientSession } from '../../hit-stay/js/net/client.js';
import { Stage } from '../../hit-stay/js/net/protocol.js';

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function until(check, what, timeoutMs = 4000) {
  const start = Date.now();
  while (!check()) {
    if (Date.now() - start > timeoutMs) throw new Error(`timed out waiting for: ${what}`);
    await sleep(2);
  }
}

class Emitter {
  #handlers = new Map();
  on(ev, fn) {
    if (!this.#handlers.has(ev)) this.#handlers.set(ev, []);
    this.#handlers.get(ev).push({ fn, once: false });
    return this;
  }
  once(ev, fn) {
    this.on(ev, fn);
    this.#handlers.get(ev).at(-1).once = true;
    return this;
  }
  off(ev, fn) {
    this.#handlers.set(ev, (this.#handlers.get(ev) ?? []).filter((h) => h.fn !== fn));
    return this;
  }
  emit(ev, ...args) {
    const hs = this.#handlers.get(ev) ?? [];
    this.#handlers.set(ev, hs.filter((h) => !h.once));
    for (const h of hs) h.fn(...args);
  }
}

const CHANNEL_LIMIT = 16 * 1024;

/** A stand-in for the PeerJS signalling server plus the network between browsers. */
class FakeBroker {
  constructor() {
    this.ids = new Map();
    this.created = [];
    this.nextId = 0;
    const broker = this;
    this.Peer = class FakePeer extends Emitter {
      constructor(id, options) {
        super();
        if (typeof id === 'object') {
          options = id;
          id = undefined;
        }
        this.options = options;
        this.wanted = id ?? `random-${++broker.nextId}`;
        this.id = null;
        this.open = false;
        this.disconnected = false;
        this.destroyed = false;
        this.lastServerId = null;
        this.connections = [];
        this.reconnects = 0;
        broker.created.push(this);
        setTimeout(() => broker.register(this), 1);
      }
      connect(id, opts) {
        if (this.disconnected) return undefined;
        const dc = new FakeConnection(this, id, opts.serialization);
        this.connections.push(dc);
        setTimeout(() => broker.offer(this, dc), 1);
        return dc;
      }
      reconnect() {
        if (this.destroyed) throw new Error('destroyed');
        if (!this.disconnected) return;
        this.disconnected = false;
        this.reconnects++;
        setTimeout(() => broker.register(this), 1);
      }
      disconnect() {
        if (this.disconnected) return;
        this.disconnected = true;
        this.open = false;
        if (broker.ids.get(this.wanted) === this) broker.ids.delete(this.wanted);
        this.emit('disconnected', this.wanted);
      }
      destroy() {
        if (this.destroyed) return;
        this.disconnect();
        for (const c of [...this.connections]) c.close();
        this.destroyed = true;
        this.emit('close');
      }
      abort(type, message) {
        this.emit('error', Object.assign(new Error(message), { type }));
        if (!this.lastServerId) this.destroy();
        else this.disconnect();
      }
    };
  }

  register(peer) {
    if (peer.destroyed || peer.disconnected) return;
    const holder = this.ids.get(peer.wanted);
    if (holder && holder !== peer) return peer.abort('unavailable-id', `ID "${peer.wanted}" is taken`);
    if (this.down) return peer.abort('network', 'Lost connection to server.');
    this.ids.set(peer.wanted, peer);
    peer.id = peer.wanted;
    peer.lastServerId = peer.wanted;
    peer.open = true;
    peer.emit('open', peer.id);
  }

  offer(from, dc) {
    const target = this.ids.get(dc.peer);
    if (!target || !target.open) {
      from.emit('error', Object.assign(new Error(`Could not connect to peer ${dc.peer}`), { type: 'peer-unavailable' }));
      return;
    }
    // A registered table whose phone is frozen in the background never answers.
    if (this.silent) return;
    const remote = new FakeConnection(target, from.id, dc.serialization);
    target.connections.push(remote);
    dc.other = remote;
    remote.other = dc;
    target.emit('connection', remote);
    dc.peerConnection.relay = remote.peerConnection.relay = !!this.relay;
    dc.peerConnection.answered();
    dc.peerConnection.ice('checking');
    if (this.noPath) {
      setTimeout(() => dc.peerConnection.ice('failed'), 1);
      return;
    }
    setTimeout(() => {
      if (remote.closedForGood) return; // the answering side refused it
      dc.peerConnection.ice('connected');
      remote.setOpen();
      dc.setOpen();
    }, 1);
  }

  /** The signalling socket drops (the data channels stay up). */
  dropSignalling(peer) {
    peer.emit('error', Object.assign(new Error('Lost connection to server.'), { type: 'network' }));
    peer.disconnect();
  }
}

/** Just enough of RTCPeerConnection for the transport's stage tracking and path detection. */
class FakePC {
  #handlers = new Map();
  constructor(config) {
    this.config = config;
    this.signalingState = 'have-local-offer';
    this.remoteDescription = null;
    this.iceConnectionState = 'new';
    this.relay = false;
  }
  addEventListener(ev, fn) {
    if (!this.#handlers.has(ev)) this.#handlers.set(ev, new Set());
    this.#handlers.get(ev).add(fn);
  }
  removeEventListener(ev, fn) {
    this.#handlers.get(ev)?.delete(fn);
  }
  fire(ev) {
    for (const fn of [...(this.#handlers.get(ev) ?? [])]) fn();
  }
  answered() {
    this.signalingState = 'stable';
    this.remoteDescription = { type: 'answer' };
    this.fire('signalingstatechange');
  }
  ice(state) {
    this.iceConnectionState = state;
    this.fire('iceconnectionstatechange');
  }
  async getStats() {
    const kind = this.relay || this.config?.iceTransportPolicy === 'relay' ? 'relay' : 'srflx';
    return new Map([
      ['T', { type: 'transport', selectedCandidatePairId: 'P' }],
      ['P', { type: 'candidate-pair', localCandidateId: 'L', remoteCandidateId: 'R', state: 'succeeded' }],
      ['L', { type: 'local-candidate', candidateType: kind, protocol: 'udp', relayProtocol: kind === 'relay' ? 'tls' : undefined }],
      ['R', { type: 'remote-candidate', candidateType: 'srflx' }],
    ]);
  }
}

class FakeConnection extends Emitter {
  constructor(provider, peer, serialization) {
    super();
    this.provider = provider;
    this.peer = peer;
    this.serialization = serialization;
    this.open = false;
    this.other = null;
    this.sentFrames = 0;
    // PeerJS builds each connection's RTCPeerConnection from the provider's options.config.
    this.peerConnection = new FakePC(provider.options?.config);
  }
  setOpen() {
    if (this.closedForGood) return;
    this.open = true;
    this.emit('open');
  }
  send(data) {
    if (!this.open) return this.emit('error', Object.assign(new Error('not open'), { type: 'not-open-yet' }));
    if (typeof data === 'string' && new TextEncoder().encode(data).length > CHANNEL_LIMIT) throw new Error('message too big for the channel');
    this.sentFrames++;
    const other = this.other;
    setTimeout(() => other?.open && other.emit('data', data), 1);
  }
  close() {
    this.closedForGood = true;
    this.provider.connections = this.provider.connections.filter((c) => c !== this);
    if (!this.open) return;
    this.open = false;
    this.emit('close');
    const other = this.other;
    setTimeout(() => other?.close(), 1);
  }
}

function fakeTransport(broker, extra = {}) {
  return createPeerTransport({ loadPeer: async () => broker.Peer, openTimeoutMs: 1000, reconnectBaseMs: 40, reconnectMaxMs: 200, ...extra });
}

test('links carry long messages whole and in order over size-limited channels', async (t) => {
  const broker = new FakeBroker();
  const hostSide = fakeTransport(broker);
  const phoneSide = fakeTransport(broker);
  t.after(() => {
    hostSide.destroy();
    phoneSide.destroy();
  });
  const listener = await hostSide.listen('hs1-ABCDEF');
  assert.equal(listener.id, 'hs1-ABCDEF');
  const hostPeer = broker.created[0];
  // Without a credential provider: STUN only, and no relay.
  assert.deepEqual(hostPeer.options.config.iceServers, STUN_SERVERS);
  assert.equal(hostPeer.options.config.iceTransportPolicy, 'all');
  assert.ok(!JSON.stringify(hostPeer.options).includes('peerjs.com'), 'no PeerJS relay hosts');
  assert.equal(hostPeer.options.debug, 0);
  const incoming = [];
  listener.onConnection((link) => incoming.push(link));
  const link = await phoneSide.connect('hs1-ABCDEF', { timeoutMs: 1000 });
  await until(() => incoming.length === 1, 'host sees the link');
  const atHost = [];
  incoming[0].onMessage((text) => atHost.push(text));
  const atPhone = [];
  link.onMessage((text) => atPhone.push(text));
  const big = JSON.stringify({ t: 'snapshot', pad: 'é😀x'.repeat(30_000) });
  assert.ok(link.send('{"t":"hello"}'));
  assert.ok(incoming[0].send(big));
  assert.ok(incoming[0].send('{"t":"pong"}'));
  await until(() => atHost.length === 1 && atPhone.length === 2, 'delivered');
  assert.deepEqual(atHost, ['{"t":"hello"}']);
  assert.equal(atPhone[0], big);
  assert.equal(atPhone[1], '{"t":"pong"}');
  // The phone's data channel was asked for raw (text) serialization.
  assert.equal(broker.created[1].connections[0].serialization, 'raw');
  // Closing one end closes the other.
  let hostClosed = false;
  incoming[0].onClose(() => (hostClosed = true));
  link.close();
  await until(() => hostClosed, 'host end closed');
  assert.equal(link.send('{}'), false);
});

test('a taken table code and a missing table are reported as such', async (t) => {
  const broker = new FakeBroker();
  const a = fakeTransport(broker);
  const b = fakeTransport(broker);
  t.after(() => {
    a.destroy();
    b.destroy();
  });
  await a.listen('hs1-TAKENX');
  await assert.rejects(b.listen('hs1-TAKENX'), (e) => e.code === ErrorCode.ID_TAKEN);
  await assert.rejects(b.connect('hs1-NOBODY', { timeoutMs: 1000 }), (e) => e.code === ErrorCode.NOT_FOUND);
  // The phone's own peer is reused across attempts.
  await assert.rejects(b.connect('hs1-NOBODY', { timeoutMs: 1000 }), (e) => e.code === ErrorCode.NOT_FOUND);
  assert.equal(broker.created.filter((p) => p.wanted.startsWith('random-')).length, 1);
  // The signalling server can't be reached.
  broker.down = true;
  const c = fakeTransport(broker);
  t.after(() => c.destroy());
  await assert.rejects(c.listen('hs1-DOWNXX'), (e) => e.code === ErrorCode.NETWORK);
  await assert.rejects(c.connect('hs1-TAKENX', { timeoutMs: 1000 }), (e) => e.code === ErrorCode.NETWORK);
  broker.down = false;
  // And it recovers: a fresh phone peer is made on the next attempt.
  const link = await c.connect('hs1-TAKENX', { timeoutMs: 1000 });
  link.close();
});

test('a dropped signalling socket reconnects while links keep working', async (t) => {
  const broker = new FakeBroker();
  const hostSide = fakeTransport(broker);
  const phoneSide = fakeTransport(broker);
  t.after(() => {
    hostSide.destroy();
    phoneSide.destroy();
  });
  const listener = await hostSide.listen('hs1-RECONN');
  const statuses = [];
  listener.onStatus((s) => statuses.push(s.state));
  const incoming = [];
  listener.onConnection((link) => incoming.push(link));
  const link = await phoneSide.connect('hs1-RECONN');
  await until(() => incoming.length === 1, 'linked');
  const hostPeer = broker.created[0];
  // Our old registration lingers once, so the first reconnect finds the id taken.
  broker.dropSignalling(hostPeer);
  const ghost = new broker.Peer('ghost', {});
  await until(() => ghost.open, 'ghost registered');
  broker.ids.set('hs1-RECONN', ghost);
  setTimeout(() => broker.ids.delete('hs1-RECONN'), 150);
  assert.deepEqual(statuses, ['reconnecting']);
  const got = [];
  incoming[0].onMessage((text) => got.push(text));
  link.send('{"t":"ping"}');
  await until(() => got.length === 1, 'link still works');
  await until(() => statuses.at(-1) === 'open', 'reconnected', 5000);
  assert.ok(hostPeer.reconnects >= 2);
  assert.equal(broker.ids.get('hs1-RECONN'), hostPeer);
  ghost.destroy();
  // A peer destroyed under us means the id is lost: the session must listen again.
  hostPeer.destroy();
  await until(() => statuses.at(-1) === 'lost', 'lost');
});

test('oversized messages and foreign connections are refused', async (t) => {
  const broker = new FakeBroker();
  const hostSide = fakeTransport(broker);
  const phoneSide = fakeTransport(broker);
  t.after(() => {
    hostSide.destroy();
    phoneSide.destroy();
  });
  const listener = await hostSide.listen('hs1-LIMITS', { maxMessageChars: 4096 });
  const incoming = [];
  listener.onConnection((link) => incoming.push(link));
  const link = await phoneSide.connect('hs1-LIMITS');
  await until(() => incoming.length === 1, 'linked');
  let closed = false;
  incoming[0].onClose(() => (closed = true));
  link.send('x'.repeat(10_000));
  await until(() => closed, 'oversized message closed the link');
  // A connection made with another serialization (not this app) is closed straight away.
  const stranger = new broker.Peer({});
  await until(() => stranger.open, 'stranger registered');
  const dc = stranger.connect('hs1-LIMITS', { serialization: 'binary' });
  await sleep(20);
  assert.equal(incoming.length, 1);
  assert.equal(dc.open, false);
  stranger.destroy();
});

test('PeerJS needs a browser', async () => {
  await assert.rejects(loadPeerJS(), (e) => e.code === ErrorCode.UNSUPPORTED);
  const tr = createPeerTransport({ loadPeer: loadPeerJS });
  await assert.rejects(tr.listen('hs1-ABCDEF'), (e) => e.code === ErrorCode.UNSUPPORTED);
  tr.destroy();
  await assert.rejects(tr.connect('hs1-ABCDEF'), (e) => e.code === ErrorCode.CLOSED);
});

test('a host and a phone play over the PeerJS transport', async (t) => {
  const broker = new FakeBroker();
  const hostSide = fakeTransport(broker);
  const phoneSide = fakeTransport(broker);
  const host = new HostSession({ hostName: 'Host', transport: hostSide, timing: { closeGraceMs: 20 } });
  // The first code we try is taken by someone else's table: the host picks another.
  const squatter = fakeTransport(broker);
  const realCodes = [];
  const origListen = hostSide.listen;
  hostSide.listen = async (id, opts) => {
    realCodes.push(id);
    if (realCodes.length === 1) await squatter.listen(id);
    return origListen(id, opts);
  };
  const { code } = await host.open();
  assert.equal(realCodes.length, 2);
  assert.equal(`hs1-${code}`, realCodes[1]);
  const phone = new ClientSession({ code, clientId: 'phone-1', name: 'Ana', transport: phoneSide, timing: { pingEveryMs: 50 } });
  t.after(async () => {
    phone.leave();
    await host.close();
    hostSide.destroy();
    phoneSide.destroy();
    squatter.destroy();
  });
  phone.start();
  await until(() => phone.link.state === 'online' && host.snapshot.table.players.length === 2, 'joined');
  host.updateSettings({ startChips: 20, baseBet: 1, raiseBaseEvery: 10, haptics: true }, false);
  host.startGame();
  host.roll();
  host.deal();
  await until(() => phone.snapshot.stage === Stage.CHOOSING, 'dealt');
  phone.act({ t: 'reveal', index: 2 }, 1, phone.snapshot.seq);
  host.act({ t: 'reveal', index: 0 }, 1, host.snapshot.seq);
  await until(() => phone.snapshot.stage === Stage.TABLE, 'both chose');
  assert.equal(phone.snapshot.game.round.seats[2].hand.revealIndex, 2);
  assert.equal(phone.snapshot.game.round.deck.every((c) => c === 0), true);
});

test('memory links: ordered, asynchronous, closing is heard after what was sent', async (t) => {
  const net = new MemoryNetwork({ latency: 2 });
  const a = net.transport();
  const b = net.transport();
  t.after(() => {
    a.destroy();
    b.destroy();
  });
  const l = await a.listen('hs1-MEMORY');
  await assert.rejects(b.listen('hs1-MEMORY'), (e) => e.code === ErrorCode.ID_TAKEN);
  await assert.rejects(b.connect('hs1-ABSENT'), (e) => e.code === ErrorCode.NOT_FOUND);
  const got = [];
  let delivered = false;
  l.onConnection((link) => {
    link.onMessage((text) => got.push(text));
    link.onClose(() => (delivered = got.length === 3));
  });
  const link = await b.connect('hs1-MEMORY');
  // Sent before the host has even seen the link: nothing is lost, and the close comes last.
  link.send('1');
  link.send('2');
  link.send('3');
  link.close();
  assert.equal(link.send('4'), false);
  await until(() => delivered, 'messages, then the close');
  assert.deepEqual(got, ['1', '2', '3']);
  // Messages that arrived before anyone listened are still there to read.
  const late = [];
  const pending = [];
  const l2 = await a.listen('hs1-MEMOR2');
  const link3 = await b.connect('hs1-MEMOR2');
  link3.send('a');
  link3.send('b');
  l2.onConnection((x) => pending.push(x));
  await until(() => pending.length === 1, 'seen');
  await sleep(20);
  pending[0].onMessage((text) => late.push(text));
  await until(() => late.length === 2, 'backlog read');
  assert.deepEqual(late, ['a', 'b']);
  link3.close();
  l2.close();
  // Going offline drops links and blocks new ones.
  const link2 = await b.connect('hs1-MEMORY');
  let dropped = false;
  link2.onClose(() => (dropped = true));
  b.setOffline(true);
  await until(() => dropped, 'dropped');
  await assert.rejects(b.connect('hs1-MEMORY'), (e) => e.code === ErrorCode.NETWORK);
  b.setOffline(false);
  (await b.connect('hs1-MEMORY')).close();
  l.close();
  assert.equal(net.isListening('hs1-MEMORY'), false);
});

// ---------------------------------------------------------------- relay credentials and join stages

/** A credential provider like ice.js's, handing out numbered credentials. */
function fakeIce() {
  let n = 0;
  return {
    calls: 0,
    async get() {
      this.calls++;
      n++;
      return {
        relay: true,
        iceServers: [...STUN_SERVERS, { urls: ['turn:turn.example:3478?transport=udp', 'turns:turn.example:443?transport=tcp'], username: `user-${n}`, credential: `pass-${n}` }],
      };
    },
  };
}

const userOf = (config) => config.iceServers.find((s) => s.username)?.username;

test('host and guest use the relay credentials; the host renews them in place', async (t) => {
  const broker = new FakeBroker();
  const ice = fakeIce();
  const hostSide = fakeTransport(broker, { iceProvider: ice, iceRefreshMs: 30 });
  const phoneSide = fakeTransport(broker, { iceProvider: ice });
  t.after(() => {
    hostSide.destroy();
    phoneSide.destroy();
  });
  await hostSide.listen('hs1-RELAYS');
  const hostPeer = broker.created[0];
  assert.equal(userOf(hostPeer.options.config), 'user-1');
  // New incoming connections read options.config, so renewing it there keeps the host joinable.
  await until(() => userOf(hostPeer.options.config) !== 'user-1', 'host credentials renewed', 2000);
  await phoneSide.connect('hs1-RELAYS', { timeoutMs: 1000 });
  const phonePeer = broker.created.find((p) => p.wanted.startsWith('random-'));
  assert.match(userOf(phonePeer.options.config), /^user-\d+$/);
  assert.ok(phonePeer.options.config.iceServers.some((s) => s.urls.some((u) => u.startsWith('turns:') && u.includes(':443'))));
});

test('forceRelay makes every connection relay-only, and the link reports the relay path', async (t) => {
  const broker = new FakeBroker();
  const ice = fakeIce();
  const hostSide = fakeTransport(broker, { iceProvider: ice, forceRelay: true });
  const phoneSide = fakeTransport(broker, { iceProvider: ice, forceRelay: true });
  t.after(() => {
    hostSide.destroy();
    phoneSide.destroy();
  });
  await hostSide.listen('hs1-FORCED');
  assert.equal(broker.created[0].options.config.iceTransportPolicy, 'relay');
  const stages = [];
  const link = await phoneSide.connect('hs1-FORCED', { timeoutMs: 1000, onStage: (s, st, info) => stages.push([s, st, info?.path?.kind]) });
  assert.equal(link.path.kind, 'relay');
  assert.deepEqual(stages, [
    ['lookup', 'active', undefined],
    ['lookup', 'ok', undefined],
    ['negotiate', 'active', undefined],
    ['negotiate', 'ok', undefined],
    ['channel', 'active', undefined],
    ['channel', 'ok', 'relay'],
  ]);
});

test('connect failures say which stage failed', async (t) => {
  const broker = new FakeBroker();
  const hostSide = fakeTransport(broker);
  const phoneSide = fakeTransport(broker);
  t.after(() => {
    hostSide.destroy();
    phoneSide.destroy();
  });
  await hostSide.listen('hs1-STAGES');
  // No such table: the room lookup fails.
  await assert.rejects(phoneSide.connect('hs1-NOBODY', { timeoutMs: 500 }), (e) => e.code === ErrorCode.NOT_FOUND && e.stage === 'lookup');
  // The table is registered but its phone doesn't answer: still the lookup stage.
  broker.silent = true;
  await assert.rejects(phoneSide.connect('hs1-STAGES', { timeoutMs: 200 }), (e) => e.code === ErrorCode.NO_ANSWER && e.stage === 'lookup');
  broker.silent = false;
  // The host answers but WebRTC finds no path: the negotiation stage.
  broker.noPath = true;
  await assert.rejects(phoneSide.connect('hs1-STAGES', { timeoutMs: 500 }), (e) => e.code === ErrorCode.NO_PATH && e.stage === 'negotiate');
  broker.noPath = false;
  // The matchmaking service can't be reached: lookup, before any connection is made.
  broker.down = true;
  const other = fakeTransport(broker);
  t.after(() => other.destroy());
  await assert.rejects(other.connect('hs1-STAGES', { timeoutMs: 300 }), (e) => e.stage === 'lookup');
});
