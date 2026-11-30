// Wire protocol for online play (port of the Android app's Protocol.kt).
//
// One phone hosts the table (and plays seat 1); the others connect to it. Every message is a
// JSON object discriminated by `t`. The host is the only authority: phones send intentions, the
// host applies them and sends each phone a snapshot redacted for that player.
//
// Everything that arrives from another device goes through decodeClient / decodeServer, which
// return null for anything malformed so a misbehaving phone can never crash the other side.

import { DEALT, MAX_PLAYERS, Phase } from '../engine.js';

export const PROTOCOL_VERSION = 1;
export const HOST_SEAT = 1;
export const HOST_CLIENT_ID = 'host';
export const MAX_NAME_LENGTH = 16;

/** Where the table is in its life cycle; the host drives every transition except the players' own moves. */
export const Stage = Object.freeze({
  /** Players are joining. */
  LOBBY: 'LOBBY',
  /** Between rounds: the host rolls the limit die. */
  INTRO: 'INTRO',
  /** The die is rolled: the host deals. */
  ROLLED: 'ROLLED',
  /** Everyone picks the card to show, each on their own phone. */
  CHOOSING: 'CHOOSING',
  /** Betting and hit/stay. */
  TABLE: 'TABLE',
  /** A round's outcome: the host starts the next round. */
  RESULT: 'RESULT',
  /** Final standings. */
  OVER: 'OVER',
});

/** Largest message a phone may send the host (a hello or a move is far smaller). */
export const MAX_CLIENT_MESSAGE = 4 * 1024;
/** Largest message the host may send: a finished game's full history fits comfortably. */
export const MAX_SERVER_MESSAGE = 4 * 1024 * 1024;

const MAX_CLIENT_ID = 64;
const MAX_RAW_NAME = 64;
const MAX_REASON = 500;
const MAX_TITLE = 100;
const MAX_COUNT = 1_000_000;

const STAGES = new Set(Object.values(Stage));
const PHASES = new Set(Object.values(Phase));
const SIMPLE_ACTIONS = new Set(['fold', 'call', 'hit', 'stay']);

// ---------------------------------------------------------------- room codes and links

/** No 0/O, 1/I/L: a code read aloud or copied from another screen can't be mistyped that way. */
export const ROOM_ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';
export const ROOM_CODE_LENGTH = 6;
const PEER_ID_PREFIX = 'hs1-';

function cryptoBytes(n) {
  const c = globalThis.crypto;
  if (!c?.getRandomValues) throw new Error('Secure random numbers are not available');
  return c.getRandomValues(new Uint8Array(n));
}

/** A fresh room code such as "K7QX2M", from crypto randomness without modulo bias. */
export function newRoomCode(randomBytes = cryptoBytes) {
  const n = ROOM_ALPHABET.length;
  const limit = 256 - (256 % n);
  let code = '';
  while (code.length < ROOM_CODE_LENGTH) {
    for (const b of randomBytes(ROOM_CODE_LENGTH * 2)) {
      if (b < limit && code.length < ROOM_CODE_LENGTH) code += ROOM_ALPHABET[b % n];
    }
  }
  return code;
}

export const isRoomCode = (code) =>
  typeof code === 'string' && code.length === ROOM_CODE_LENGTH && [...code].every((ch) => ROOM_ALPHABET.includes(ch));

/** The signalling id a table registers under. */
export function peerIdFor(code) {
  if (!isRoomCode(code)) throw new Error(`Not a room code: ${code}`);
  return PEER_ID_PREFIX + code;
}

/** A link that opens the app and joins the table: `${base}#join=K7QX2M` (any hash on `base` is replaced). */
export function joinLink(code, base) {
  return `${String(base).split('#')[0]}#join=${code}`;
}

/**
 * The room code in what a player typed, pasted or scanned: a bare code (any case, spaces and
 * dashes ignored) or a join link. Returns null if there is no valid code.
 */
export function parseJoinInput(text) {
  if (typeof text !== 'string' || text.length > 2048) return null;
  const t = text.trim();
  const m = /(?:^|[#?&])join=([^&#\s]*)/i.exec(t);
  let raw = m ? m[1] : t;
  try {
    raw = decodeURIComponent(raw);
  } catch {
    return null;
  }
  const code = raw.toUpperCase().replace(/[\s-]+/g, '');
  return isRoomCode(code) ? code : null;
}

// ---------------------------------------------------------------- names

// Control and bidi-override characters could garble or disguise a name on other screens.
const UNPRINTABLE = /[\u0000-\u001f\u007f-\u009f‎‏‪-‮⁦-⁩]/g;

/** A display name as the table shows it: printable, trimmed, at most 16 characters (may be ''). */
export function cleanName(name) {
  if (typeof name !== 'string') return '';
  const printable = name.replace(UNPRINTABLE, '').trim();
  return [...printable].slice(0, MAX_NAME_LENGTH).join('').trim();
}

// ---------------------------------------------------------------- messages

export const Action = Object.freeze({
  reveal: (index) => ({ t: 'reveal', index }),
  fold: () => ({ t: 'fold' }),
  call: () => ({ t: 'call' }),
  raise: (to) => ({ t: 'raise', to }),
  hit: () => ({ t: 'hit' }),
  stay: () => ({ t: 'stay' }),
});

export const ClientMsg = Object.freeze({
  hello: (clientId, name, protocol = PROTOCOL_VERSION) => ({ t: 'hello', clientId, name, protocol }),
  /**
   * A move, stamped with the round and the host's move count that the player's screen showed.
   * The host ignores it if the game has moved on, so a stale screen or a double tap never acts twice.
   */
  act: (action, round, seq) => ({ t: 'act', action, round, seq }),
  ping: () => ({ t: 'ping' }),
  bye: () => ({ t: 'bye' }),
});

export const ServerMsg = Object.freeze({
  /** The host accepted the phone's hello and seated it; its first snapshot follows. */
  welcome: (seat) => ({ t: 'welcome', seat }),
  snapshot: (snapshot) => ({ t: 'snapshot', snapshot }),
  rejected: (reason) => ({ t: 'rejected', reason }),
  closed: (reason, title = 'Table closed') => ({ t: 'closed', reason, title }),
  pong: () => ({ t: 'pong' }),
});

export const encode = (msg) => JSON.stringify(msg);

const isObj = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);
const isCount = (v) => Number.isSafeInteger(v) && v >= 0 && v <= MAX_COUNT;
const isInt = (v) => Number.isSafeInteger(v);
const isStr = (v, max) => typeof v === 'string' && v.length <= max;

function parse(input, max) {
  let v = input;
  if (typeof input === 'string') {
    if (input.length > max) return null;
    try {
      v = JSON.parse(input);
    } catch {
      return null;
    }
  }
  return isObj(v) ? v : null;
}

/** A well-formed action (a fresh object), or null. Whether it is legal is up to the engine. */
export function validAction(a) {
  if (!isObj(a)) return null;
  if (SIMPLE_ACTIONS.has(a.t)) return { t: a.t };
  if (a.t === 'reveal') return Number.isInteger(a.index) && a.index >= 0 && a.index < DEALT ? { t: 'reveal', index: a.index } : null;
  if (a.t === 'raise') return isCount(a.to) ? { t: 'raise', to: a.to } : null;
  return null;
}

/** A message from a phone (JSON text or an already parsed object), or null if malformed. */
export function decodeClient(input) {
  const m = parse(input, MAX_CLIENT_MESSAGE);
  if (!m) return null;
  switch (m.t) {
    case 'hello': {
      if (!isStr(m.clientId, MAX_CLIENT_ID) || m.clientId.length === 0) return null;
      if (!isStr(m.name, MAX_RAW_NAME)) return null;
      const protocol = m.protocol ?? PROTOCOL_VERSION;
      if (!isInt(protocol)) return null;
      return { t: 'hello', clientId: m.clientId, name: cleanName(m.name), protocol };
    }
    case 'act': {
      const action = validAction(m.action);
      if (!action || !isCount(m.round) || !isCount(m.seq)) return null;
      return { t: 'act', action, round: m.round, seq: m.seq };
    }
    case 'ping':
    case 'bye':
      return { t: m.t };
    default:
      return null;
  }
}

/** A message from the host, or null if malformed. */
export function decodeServer(input) {
  const m = parse(input, MAX_SERVER_MESSAGE);
  if (!m) return null;
  switch (m.t) {
    case 'snapshot': {
      const snapshot = validSnapshot(m.snapshot);
      return snapshot ? { t: 'snapshot', snapshot } : null;
    }
    case 'rejected':
      return isStr(m.reason, MAX_REASON) ? { t: 'rejected', reason: m.reason } : null;
    case 'closed': {
      const title = m.title ?? 'Table closed';
      return isStr(m.reason, MAX_REASON) && isStr(title, MAX_TITLE) ? { t: 'closed', reason: m.reason, title } : null;
    }
    case 'pong':
      return { t: 'pong' };
    case 'welcome':
      return isInt(m.seat) ? { t: 'welcome', seat: m.seat } : null;
    default:
      return null;
  }
}

// The host is trusted with the rules, but its snapshot must at least have the shape the screens
// read, so a broken or hostile host can't crash a phone.
function validSnapshot(s) {
  if (!isObj(s) || !isInt(s.you) || !STAGES.has(s.stage) || !validTable(s.table)) return null;
  if (s.game != null && !validGame(s.game)) return null;
  if (s.chosen != null && !(Array.isArray(s.chosen) && s.chosen.every(isInt))) return null;
  if (s.seq != null && !isCount(s.seq)) return null;
  if (s.game === undefined) s.game = null;
  if (s.chosen == null) s.chosen = [];
  if (s.seq == null) s.seq = 0;
  return s;
}

function validTable(t) {
  return (
    isObj(t) &&
    typeof t.hostName === 'string' &&
    isObj(t.settings) &&
    typeof t.randomFirst === 'boolean' &&
    Array.isArray(t.players) &&
    t.players.length <= MAX_PLAYERS &&
    t.players.every((p) => isObj(p) && isInt(p.id) && typeof p.name === 'string' && typeof p.connected === 'boolean' && typeof p.isHost === 'boolean')
  );
}

function validGame(g) {
  return (
    isObj(g) &&
    isObj(g.settings) &&
    Array.isArray(g.players) &&
    isObj(g.chips) &&
    Array.isArray(g.eliminated) &&
    Array.isArray(g.history) &&
    (g.round == null || validRound(g.round)) &&
    g.history.every(validRound)
  );
}

function validRound(r) {
  return (
    isObj(r) &&
    isInt(r.number) &&
    PHASES.has(r.phase) &&
    Array.isArray(r.order) &&
    Array.isArray(r.deck) &&
    Array.isArray(r.events) &&
    isObj(r.seats) &&
    Object.values(r.seats).every((s) => isObj(s) && isObj(s.hand) && Array.isArray(s.hand.dealt) && Array.isArray(s.hand.hits))
  );
}
