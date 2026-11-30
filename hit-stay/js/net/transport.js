// What the host and client sessions need from a transport, shared by transport-peer.js (WebRTC
// via PeerJS) and transport-memory.js (tests and debugging). Links carry JSON text; the sessions
// encode and validate messages themselves.
//
//   transport.listen(id, {maxMessageChars}) -> Promise<Listener>   (host)
//   transport.connect(id, {timeoutMs, maxMessageChars, onStage}) -> Promise<Link>   (phone)
//   transport.destroy()
//
//   Listener: {id, onConnection(cb(link)), onStatus(cb({state, message?})), close()}
//     state: 'open' (registered: new players can join) | 'reconnecting' (re-registering; open
//            links keep working) | 'lost' (the id is gone for good: listen again)
//   Link: {send(text) -> boolean, close(), onMessage(cb(text)), onClose(cb()), path}
//     path: how the link connected once known: {kind: 'direct' | 'relay', local, remote, protocol}
//   onStage(stage, state, info?): connect's progress, stage 'lookup' (finding the table through
//     the matchmaking service) -> 'negotiate' (WebRTC finding a network path) -> 'channel' (the
//     data channel opening); state 'active' | 'ok'. A failed connect rejects with an error whose
//     `stage` says which one failed.
//     Messages arrive in order. onClose fires once, whichever side closed. A message longer than
//     maxMessageChars closes the link.
//   onConnection / onStatus / onMessage / onClose return an unsubscribe function.
//
// Failures reject with a TransportError whose `code` is one of ErrorCode.

export const ErrorCode = Object.freeze({
  /** listen: another table already uses this id. */
  ID_TAKEN: 'id-taken',
  /** connect: no table is registered under this id. */
  NOT_FOUND: 'not-found',
  /** The signalling server or the other device could not be reached. */
  NETWORK: 'network',
  TIMEOUT: 'timeout',
  /** This browser can't do WebRTC. */
  UNSUPPORTED: 'unsupported',
  /** The transport was destroyed. */
  CLOSED: 'closed',
  /** connect: the table is registered but didn't answer (its phone may be asleep). */
  NO_ANSWER: 'no-answer',
  /** connect: WebRTC found no network path between the two phones. */
  NO_PATH: 'no-path',
  /** connect: the phones connected but the game's data channel didn't open. */
  CHANNEL: 'channel',
});

export class TransportError extends Error {
  /** `stage`: for connect failures, which step failed ('lookup' | 'negotiate' | 'channel'). */
  constructor(code, message, stage = null) {
    super(message);
    this.name = 'TransportError';
    this.code = code;
    this.stage = stage;
  }
}

/** A tiny listener set: `add` returns the unsubscribe function. */
export function listeners() {
  const set = new Set();
  return {
    get size() {
      return set.size;
    },
    add(cb) {
      set.add(cb);
      return () => set.delete(cb);
    },
    emit(...args) {
      for (const cb of [...set]) {
        try {
          cb(...args);
        } catch (e) {
          console.error(e);
        }
      }
    },
    clear() {
      set.clear();
    },
  };
}

// ---------------------------------------------------------------- framing

// Data channel messages above 16 KiB are not delivered reliably between browsers, and the final
// standings carry the whole game's history. Long texts go out as several frames: '+' frames are
// continued by the next frame, a '.' frame ends the message. 5000 UTF-16 units are at most 15000
// bytes of UTF-8.
export const FRAME_CHARS = 5000;

export function toFrames(text, max = FRAME_CHARS) {
  if (text.length <= max) return ['.' + text];
  const frames = [];
  let i = 0;
  while (text.length - i > max) {
    let end = i + max;
    // Never split a surrogate pair: half of one would be sent as U+FFFD.
    const c = text.charCodeAt(end - 1);
    if (c >= 0xd800 && c <= 0xdbff) end--;
    frames.push('+' + text.slice(i, end));
    i = end;
  }
  frames.push('.' + text.slice(i));
  return frames;
}

/** Joins frames back into messages; throws on a message longer than `maxChars` or a bad frame. */
export class Reassembler {
  #parts = [];
  #size = 0;

  constructor(maxChars) {
    this.maxChars = maxChars;
  }

  /** Returns the complete message, or null while more frames are expected. */
  push(frame) {
    if (typeof frame !== 'string' || frame.length === 0) throw new Error('Bad frame');
    const kind = frame[0];
    if (kind !== '+' && kind !== '.') throw new Error('Bad frame');
    this.#size += frame.length - 1;
    if (this.#size > this.maxChars) throw new Error('Message too long');
    this.#parts.push(frame.slice(1));
    if (kind === '+') return null;
    const text = this.#parts.join('');
    this.#parts = [];
    this.#size = 0;
    return text;
  }
}
