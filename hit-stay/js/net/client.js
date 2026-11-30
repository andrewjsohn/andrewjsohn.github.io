// A player's connection to a host's table (port of ClientConnection.kt). Keeps the same clientId
// across reconnects, so a phone that drops out (a locked screen, a network change) gets its seat
// back, and exposes the latest snapshot from the host.

import { ClientMsg, MAX_SERVER_MESSAGE, decodeServer, encode, isRoomCode, peerIdFor, validAction } from './protocol.js';
import { ErrorCode, TransportError, listeners } from './transport.js';

export const CLIENT_TIMING = Object.freeze({
  pingEveryMs: 5000,
  /** The host answers every ping, so this much silence means the connection is gone. */
  idleTimeoutMs: 20_000,
  connectTimeoutMs: 15_000,
  /** Attempts before giving up on a table this phone has never reached. */
  firstAttempts: 3,
  /** Waits between attempts grow by this much, up to backoffMaxMs. */
  backoffStepMs: 500,
  backoffMaxMs: 3000,
  /** A table lost mid-game is retried this long. */
  giveUpAfterMs: 6 * 60_000,
  /**
   * Rejoining after a reload: a table the matchmaking service doesn't know is given up after this
   * long (longer than a reloaded host takes to re-register its code, about a minute).
   */
  rejoinNotFoundMs: 90_000,
  /** Lets the goodbye go out before the connection closes. */
  leaveGraceMs: 300,
});

export class ClientSession {
  #code;
  #clientId;
  #name;
  #transport;
  #timing;
  #link = { state: 'connecting' };
  #snapshot = null;
  #subs = listeners();
  #linkSubs = listeners();
  #started = false;
  #stopped = false;
  #left = false;
  #conn = null;
  #endConn = null;
  #wake = null;
  #rejoin = false;

  /**
   * `rejoin`: this phone was already seated at the table (a reload): keep retrying as if the
   * connection had dropped, rather than giving up after a few attempts as for a new code.
   */
  constructor({ code, clientId, name, transport, timing = {}, rejoin = false }) {
    if (!isRoomCode(code)) throw new Error(`Not a room code: ${code}`);
    if (typeof clientId !== 'string' || clientId.length === 0) throw new Error('ClientSession needs a clientId');
    if (!transport) throw new Error('ClientSession needs a transport');
    this.#code = code;
    this.#clientId = clientId;
    this.#name = typeof name === 'string' ? name : '';
    this.#transport = transport;
    this.#timing = { ...CLIENT_TIMING, ...timing };
    this.#rejoin = !!rejoin;
  }

  get code() {
    return this.#code;
  }

  /** The latest snapshot from the host, or null before the first one. */
  get snapshot() {
    return this.#snapshot;
  }

  /** {state: 'connecting' | 'online' | 'reconnecting' | 'refused' | 'ended', attempt?, title?, reason?} */
  get link() {
    return this.#link;
  }

  start() {
    if (this.#started) return;
    this.#started = true;
    this.#run();
  }

  /** Calls `cb` with every snapshot (and the latest one now, if any); returns unsubscribe. */
  subscribe(cb) {
    const off = this.#subs.add(cb);
    if (this.#snapshot) cb(this.#snapshot);
    return off;
  }

  /** Calls `cb` with the link state now and on every change; returns unsubscribe. */
  onLink(cb) {
    const off = this.#linkSubs.add(cb);
    cb(this.#link);
    return off;
  }

  /** Sends a move stamped with the round and the host's move count that the screen showed. */
  act(action, round, seq) {
    const a = validAction(action);
    if (a == null || this.#stopped || this.#conn == null) return false;
    if (!Number.isSafeInteger(round) || !Number.isSafeInteger(seq)) return false;
    return this.#conn.send(encode(ClientMsg.act(a, round, seq)));
  }

  /** Leaves the table for good (the seat is kept in a game, freed in the lobby). */
  leave() {
    if (this.#left) return;
    this.#left = true;
    this.#stopped = true;
    this.#wake?.();
    const conn = this.#conn;
    const end = this.#endConn;
    if (conn) {
      conn.send(encode(ClientMsg.bye()));
      setTimeout(() => end?.(), this.#timing.leaveGraceMs);
    }
  }

  // ---------------------------------------------------------------- the connection loop

  async #run() {
    const t = this.#timing;
    let everConnected = this.#rejoin;
    let reached = false;
    let notFoundSince = null;
    let attempt = 0;
    let lostAt = null;
    let lastError = null;
    while (!this.#stopped) {
      let conn = null;
      try {
        conn = await this.#connectOnce();
      } catch (e) {
        lastError = e;
      }
      if (this.#stopped) {
        conn?.close();
        break;
      }
      if (conn) {
        await this.#serve(conn, () => {
          everConnected = true;
          reached = true;
          notFoundSince = null;
          attempt = 0;
          lostAt = null;
        });
        if (this.#stopped) break;
      } else if (lastError?.code === ErrorCode.UNSUPPORTED || lastError?.code === ErrorCode.CLOSED) {
        this.#stop({ state: 'ended', title: "Can't play online", reason: lastError.message || "This browser can't play online." });
        break;
      }
      attempt++;
      if (!everConnected) {
        if (attempt >= t.firstAttempts) {
          const reason =
            lastError?.code === ErrorCode.NOT_FOUND
              ? `No table with the code ${this.#code} is open. Check the code, and that the host's screen is still open.`
              : "Couldn't reach the table. Check the code and your internet connection, and that the host's screen is still open.";
          this.#stop({ state: 'ended', title: "Couldn't connect", reason });
          break;
        }
      } else {
        // Rejoining after a reload, and the table is gone (closed while this phone was away).
        if (!reached && !conn && lastError?.code === ErrorCode.NOT_FOUND) {
          notFoundSince ??= Date.now();
          if (Date.now() - notFoundSince > t.rejoinNotFoundMs) {
            this.#stop({ state: 'ended', title: "Couldn't connect", reason: `No table with the code ${this.#code} is open any more.` });
            break;
          }
        } else if (!conn) {
          notFoundSince = null;
        }
        lostAt ??= Date.now();
        if (Date.now() - lostAt > t.giveUpAfterMs) {
          this.#stop({ state: 'ended', title: 'Connection lost', reason: "Lost the connection to the table. If it's still running, you can join again." });
          break;
        }
        this.#setLink({ state: 'reconnecting', attempt });
      }
      await this.#sleep(Math.min(t.backoffStepMs * attempt, t.backoffMaxMs));
    }
  }

  /** One connection attempt, with a deadline of our own in case the transport never answers. */
  #connectOnce() {
    const timeoutMs = this.#timing.connectTimeoutMs;
    return new Promise((resolve, reject) => {
      let settled = false;
      const timer = setTimeout(() => {
        settled = true;
        reject(new TransportError(ErrorCode.TIMEOUT, "Couldn't reach the table in time."));
      }, timeoutMs + 2000);
      this.#transport.connect(peerIdFor(this.#code), { timeoutMs, maxMessageChars: MAX_SERVER_MESSAGE }).then(
        (conn) => {
          if (settled) {
            conn.close();
            return;
          }
          settled = true;
          clearTimeout(timer);
          resolve(conn);
        },
        (e) => {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          reject(e);
        },
      );
    });
  }

  /** Says hello and handles the host's messages until the connection ends. */
  #serve(conn, onWelcome) {
    const t = this.#timing;
    return new Promise((resolve) => {
      let lastHeard = Date.now();
      let done = false;
      const offs = [];
      const finish = () => {
        if (done) return;
        done = true;
        clearInterval(pinger);
        clearInterval(watchdog);
        for (const off of offs) off();
        if (this.#conn === conn) {
          this.#conn = null;
          this.#endConn = null;
        }
        conn.close();
        resolve();
      };
      this.#conn = conn;
      this.#endConn = finish;
      offs.push(
        conn.onMessage((text) => {
          if (done || this.#left) return;
          lastHeard = Date.now();
          const msg = decodeServer(text);
          if (msg == null) return;
          switch (msg.t) {
            case 'snapshot':
              onWelcome();
              this.#snapshot = msg.snapshot;
              this.#setLink({ state: 'online' });
              this.#subs.emit(msg.snapshot);
              break;
            case 'rejected':
              this.#stop({ state: 'refused', reason: msg.reason });
              finish();
              break;
            case 'closed':
              this.#stop({ state: 'ended', title: msg.title, reason: msg.reason });
              finish();
              break;
          }
        }),
        conn.onClose(finish),
      );
      const pinger = setInterval(() => conn.send(encode(ClientMsg.ping())), t.pingEveryMs);
      const watchdog = setInterval(() => {
        if (Date.now() - lastHeard > t.idleTimeoutMs) finish();
      }, Math.min(1000, Math.max(10, t.idleTimeoutMs / 4)));
      conn.send(encode(ClientMsg.hello(this.#clientId, this.#name)));
    });
  }

  #stop(link) {
    this.#stopped = true;
    this.#setLink(link);
    this.#wake?.();
  }

  #setLink(link) {
    const cur = this.#link;
    if (cur.state === link.state && cur.attempt === link.attempt && cur.title === link.title && cur.reason === link.reason) return;
    this.#link = link;
    if (!this.#left) this.#linkSubs.emit(link);
  }

  /** A pause that leave() cuts short. */
  #sleep(ms) {
    return new Promise((resolve) => {
      const done = () => {
        clearTimeout(timer);
        if (this.#wake === done) this.#wake = null;
        resolve();
      };
      const timer = setTimeout(done, ms);
      this.#wake = done;
    });
  }
}
