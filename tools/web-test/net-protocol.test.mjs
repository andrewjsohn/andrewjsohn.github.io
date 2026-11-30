// Room codes, join links, message validation and framing for online play.
import test from 'node:test';
import assert from 'node:assert/strict';

import {
  Action,
  ClientMsg,
  MAX_CLIENT_MESSAGE,
  PROTOCOL_VERSION,
  ROOM_ALPHABET,
  ServerMsg,
  Stage,
  cleanName,
  decodeClient,
  decodeServer,
  encode,
  isRoomCode,
  joinLink,
  newRoomCode,
  parseJoinInput,
  peerIdFor,
  validAction,
} from '../../hit-stay/js/net/protocol.js';
import { HostController } from '../../hit-stay/js/net/host-controller.js';
import { FRAME_CHARS, Reassembler, toFrames } from '../../hit-stay/js/net/transport.js';

test('room codes are 6 unambiguous characters from crypto randomness', () => {
  assert.equal(PROTOCOL_VERSION, 1);
  for (const ch of '01OIL') assert.ok(!ROOM_ALPHABET.includes(ch), ch);
  const seen = new Set();
  for (let i = 0; i < 2000; i++) {
    const code = newRoomCode();
    assert.ok(isRoomCode(code), code);
    seen.add(code);
  }
  assert.ok(seen.size > 1990);
  // Every symbol turns up (no modulo bias toward the start of the alphabet).
  const counts = new Map();
  for (let i = 0; i < 3000; i++) for (const ch of newRoomCode()) counts.set(ch, (counts.get(ch) ?? 0) + 1);
  assert.equal(counts.size, ROOM_ALPHABET.length);
  // Bytes above the last full multiple of the alphabet are skipped.
  let calls = 0;
  const bytes = (n) => {
    calls++;
    return Uint8Array.from({ length: n }, (_, i) => (calls === 1 ? 255 : i));
  };
  assert.equal(newRoomCode(bytes), 'ABCDEF');
});

test('peer ids and join links', () => {
  assert.equal(peerIdFor('K7QX2M'), 'hs1-K7QX2M');
  assert.throws(() => peerIdFor('k7qx2m'));
  assert.throws(() => peerIdFor('K7QX2'));
  assert.equal(joinLink('K7QX2M', 'https://example.com/hit-stay/'), 'https://example.com/hit-stay/#join=K7QX2M');
  assert.equal(joinLink('K7QX2M', 'https://example.com/hit-stay/#lobby'), 'https://example.com/hit-stay/#join=K7QX2M');
});

test('join input: bare codes and links', () => {
  assert.equal(parseJoinInput('K7QX2M'), 'K7QX2M');
  assert.equal(parseJoinInput('  k7qx2m '), 'K7QX2M');
  assert.equal(parseJoinInput('k7q-x2m'), 'K7QX2M');
  assert.equal(parseJoinInput('K7Q X2M'), 'K7QX2M');
  assert.equal(parseJoinInput('https://example.com/hit-stay/#join=K7QX2M'), 'K7QX2M');
  assert.equal(parseJoinInput('example.com/hit-stay/#join=k7qx2m'), 'K7QX2M');
  assert.equal(parseJoinInput('https://example.com/hit-stay/?join=K7QX2M&x=1'), 'K7QX2M');
  assert.equal(parseJoinInput('Join my table: https://example.com/hit-stay/#join=K7QX2M'), 'K7QX2M');
  assert.equal(parseJoinInput(''), null);
  assert.equal(parseJoinInput('K7QX2'), null);
  assert.equal(parseJoinInput('K7QX2MM'), null);
  assert.equal(parseJoinInput('K7QX0M'), null); // 0 is not in the alphabet
  assert.equal(parseJoinInput('https://example.com/hit-stay/'), null);
  assert.equal(parseJoinInput('https://example.com/hit-stay/#join=%E0%A4%A'), null);
  assert.equal(parseJoinInput(null), null);
  assert.equal(parseJoinInput('x'.repeat(5000)), null);
});

test('names are printable, trimmed and at most 16 characters', () => {
  assert.equal(cleanName('  Ana  '), 'Ana');
  assert.equal(cleanName('Abcdefghijklmnopqrstuvwxyz'), 'Abcdefghijklmnop');
  assert.equal(cleanName('Abcdefghijklmno xyz'), 'Abcdefghijklmno');
  assert.equal(cleanName('A\u0000n‮a'), 'Ana');
  assert.equal(cleanName('😀'.repeat(20)), '😀'.repeat(16));
  assert.equal(cleanName(42), '');
});

test('client messages round-trip and malformed ones are rejected', () => {
  const act = ClientMsg.act(Action.raise(7), 3, 12);
  assert.deepEqual(decodeClient(encode(act)), act);
  assert.deepEqual(decodeClient(encode(ClientMsg.hello('id-1', '  Ana  '))), { t: 'hello', clientId: 'id-1', name: 'Ana', protocol: 1 });
  assert.deepEqual(decodeClient('{"t":"hello","clientId":"x","name":"Bo"}'), { t: 'hello', clientId: 'x', name: 'Bo', protocol: 1 });
  assert.deepEqual(decodeClient(encode(ClientMsg.ping())), { t: 'ping' });
  assert.deepEqual(decodeClient(encode(ClientMsg.bye())), { t: 'bye' });
  assert.deepEqual(decodeClient({ t: 'act', action: { t: 'fold', extra: 1 }, round: 1, seq: 0 }), { t: 'act', action: { t: 'fold' }, round: 1, seq: 0 });
  const bad = [
    'not json',
    '',
    'null',
    '[]',
    '42',
    '"hello"',
    '{}',
    '{"t":"nope"}',
    '{"t":"hello","clientId":5,"name":"x"}',
    '{"t":"hello","clientId":"","name":"x"}',
    `{"t":"hello","clientId":"${'x'.repeat(65)}","name":"x"}`,
    `{"t":"hello","clientId":"x","name":"${'n'.repeat(65)}"}`,
    '{"t":"hello","clientId":"x","name":null}',
    '{"t":"hello","clientId":"x","name":"x","protocol":"1"}',
    '{"t":"act","action":{"t":"raise","to":"5"},"round":1,"seq":0}',
    '{"t":"act","action":{"t":"raise","to":-1},"round":1,"seq":0}',
    '{"t":"act","action":{"t":"reveal","index":3},"round":1,"seq":0}',
    '{"t":"act","action":{"t":"reveal","index":0.5},"round":1,"seq":0}',
    '{"t":"act","action":{"t":"dance"},"round":1,"seq":0}',
    '{"t":"act","action":"fold","round":1,"seq":0}',
    '{"t":"act","action":{"t":"fold"},"round":"1","seq":0}',
    '{"t":"act","action":{"t":"fold"},"round":1,"seq":1e300}',
    '{"t":"act","action":{"t":"fold"},"round":1}',
    `{"t":"ping","pad":"${'x'.repeat(MAX_CLIENT_MESSAGE)}"}`,
    null,
    undefined,
    7,
  ];
  for (const b of bad) assert.equal(decodeClient(b), null, String(b).slice(0, 80));
});

test('server messages round-trip and malformed ones are rejected', () => {
  const snap = new HostController('Host').snapshotFor(1);
  assert.deepEqual(decodeServer(encode(ServerMsg.snapshot(snap))), ServerMsg.snapshot(snap));
  assert.deepEqual(decodeServer(encode(ServerMsg.rejected('Full'))), { t: 'rejected', reason: 'Full' });
  assert.deepEqual(decodeServer(encode(ServerMsg.closed('Bye'))), { t: 'closed', reason: 'Bye', title: 'Table closed' });
  assert.deepEqual(decodeServer('{"t":"closed","reason":"x","title":"Joined elsewhere"}'), { t: 'closed', reason: 'x', title: 'Joined elsewhere' });
  assert.deepEqual(decodeServer(encode(ServerMsg.pong())), { t: 'pong' });
  // Defaults the Android host always sends are filled in when missing.
  const bare = { ...snap };
  for (const k of ['game', 'chosen', 'seq']) delete bare[k];
  assert.deepEqual(decodeServer({ t: 'snapshot', snapshot: bare }).snapshot, snap);
  const bad = [
    '{"t":"snapshot"}',
    '{"t":"snapshot","snapshot":{}}',
    encode(ServerMsg.snapshot({ ...snap, stage: 'DANCING' })),
    encode(ServerMsg.snapshot({ ...snap, you: '1' })),
    encode(ServerMsg.snapshot({ ...snap, table: { ...snap.table, players: 'all' } })),
    encode(ServerMsg.snapshot({ ...snap, game: { round: 'x' } })),
    encode(ServerMsg.snapshot({ ...snap, chosen: ['a'] })),
    '{"t":"rejected"}',
    `{"t":"rejected","reason":"${'r'.repeat(501)}"}`,
    '{"t":"closed","reason":"x","title":5}',
    '{"t":"wat"}',
    'garbage',
  ];
  for (const b of bad) assert.equal(decodeServer(b), null, b.slice(0, 80));
  assert.equal(Stage.CHOOSING, 'CHOOSING');
});

test('actions are validated into fresh objects', () => {
  assert.deepEqual(validAction(Action.reveal(2)), { t: 'reveal', index: 2 });
  assert.deepEqual(validAction(Action.stay()), { t: 'stay' });
  assert.equal(validAction({ t: 'reveal', index: -1 }), null);
  assert.equal(validAction(null), null);
  const a = { t: 'raise', to: 4 };
  assert.notEqual(validAction(a), a);
});

test('long messages travel as frames and come back whole', () => {
  assert.deepEqual(toFrames('{"t":"ping"}'), ['.{"t":"ping"}']);
  const long = JSON.stringify({ t: 'snapshot', pad: 'é😀x'.repeat(9000) });
  const frames = toFrames(long);
  assert.ok(frames.length > 1);
  for (const f of frames) {
    assert.ok(f.length <= FRAME_CHARS + 1);
    assert.ok(new TextEncoder().encode(f).length < 16 * 1024);
    // No frame ends in half a surrogate pair.
    const last = f.charCodeAt(f.length - 1);
    assert.ok(!(last >= 0xd800 && last <= 0xdbff));
  }
  const re = new Reassembler(Infinity);
  const out = frames.map((f) => re.push(f));
  assert.deepEqual(out.slice(0, -1), Array(frames.length - 1).fill(null));
  assert.equal(out.at(-1), long);
  // The next message starts afresh.
  assert.equal(re.push('.next'), 'next');
  // Too long, or not a frame at all.
  const small = new Reassembler(10);
  assert.equal(small.push('+' + 'x'.repeat(8)), null);
  assert.throws(() => small.push('.' + 'x'.repeat(8)), /too long/);
  assert.throws(() => new Reassembler(10).push('{"t":"ping"}'));
  assert.throws(() => new Reassembler(10).push(''));
});
