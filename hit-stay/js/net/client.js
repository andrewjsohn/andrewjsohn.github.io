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
  /** Joining: a table that isn't online (yet) is waited for this long before giving up. */
  waitForTableMs: 60_000,
  /** Joining: attempts when the phones found no network path (retrying rarely helps). */
  pathAttempts: 2,
  /** The host answers a hello at once; this much silence means it never arrived. */
  helloTimeoutMs: 10_000,
  /** After the host's welcome, the first lobby snapshot should follow at once. */
  snapshotTimeoutMs: 10_000,
});

/** The steps of joining a table, in order. */
export const JOIN_STAGES = ['lookup', 'negotiate', 'channel', 'hello', 'snapshot'];

const freshProgress = (attempt = 1) => ({
  attempt,
  stages: Object.fromEntries(JOIN_STAGES.map((s) => [s, 'pending'])),
  failed: null, // {stage, code, message}
  path: null, // {kind: 'direct' | 'relay', ...}
  waiting: false, // the table isn't online yet: waiting for it
});

/** What to tell the player when joining stopped at `stage`. */
function failureReason(code, failure, tableCode) {
  switch (failure?.code) {
    case ErrorCode.NOT_FOUND:
      return `No table with the code ${tableCode} is online. Check the code, and that the host has the game open on their screen.`;
    case ErrorCode.NO_ANSWER:
      return "The table didn't answer. The host's phone may be asleep or still reconnecting: ask them to open the game, then try again.";
    case ErrorCode.NETWORK:
    case ErrorCode.TIMEOUT:
      return failure.stage === 'lookup'
        ? "Couldn't reach the matchmaking service. Check this phone's internet connection."
        : "The connection to the table dropped. Check this phone's internet connection.";
    case ErrorCode.NO_PATH:
      return "This phone and the host's couldn't find a network path to each other: one of the networks blocks direct connections, and the relay couldn't be used. Try again, or switch one phone to another network (Wi-Fi or mobile data).";
    case ErrorCode.CHANNEL:
      return "The phones connected, but the game's channel didn't open. Try again.";
    case 'no-welcome':
      return "The host's table didn't answer the join request. Try again.";
    case 'no-snapshot':
      return 'The host accepted the join, but the lobby never arrived. Try again.';
    default:
      return failure?.message || "Couldn't reach the table.";
  }
}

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
  #progress = freshProgress();
  #progressSubs = listeners();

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

  /** How far the current join attempt got: {attempt, stages: {lookup..snapshot: state}, failed, path, waiting}. */
  get progress() {
    return this.#progress;
  }

  /** Calls `cb` with the join progress now and on every change; returns unsubscribe. */
  onProgress(cb) {
    const off = this.#progressSubs.add(cb);
    cb(this.#progress);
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
    let waitingSince = null;
    let attempt = 0;
    let pathFailures = 0;
    /** Failures other than "the table isn't online": waiting for a table doesn't use these up. */
    let otherFailures = 0;
    let lostAt = null;
    let lastError = null;
    while (!this.#stopped) {
      // Each attempt reports its own path: one from an earlier, dropped connection would mislead.
      this.#setProgress({ ...freshProgress(attempt + 1), waiting: this.#progress.waiting });
      let conn = null;
      let failure = null;
      try {
        conn = await this.#connectOnce();
      } catch (e) {
        lastError = e;
        failure = { stage: e?.stage ?? 'lookup', code: e?.code ?? ErrorCode.NETWORK, message: e?.message ?? '' };
      }
      if (this.#stopped) {
        conn?.close();
        break;
      }
      if (conn) {
        failure = await this.#serve(conn, () => {
          everConnected = true;
          reached = true;
          notFoundSince = null;
          waitingSince = null;
          pathFailures = 0;
          otherFailures = 0;
          attempt = 0;
          lostAt = null;
        });
        if (this.#stopped) break;
      } else if (lastError?.code === ErrorCode.UNSUPPORTED || lastError?.code === ErrorCode.CLOSED) {
        this.#fail(failure);
        this.#stop({ state: 'ended', title: "Can't play online", reason: lastError.message || "This browser can't play online.", stage: failure.stage });
        break;
      }
      if (failure) this.#fail(failure);
      attempt++;
      if (!everConnected) {
        // A table that isn't online yet (the host's phone asleep, or re-registering after it woke
        // up): wait for it, showing that we're waiting, rather than giving up at once.
        const tableAway = failure && (failure.code === ErrorCode.NOT_FOUND || failure.code === ErrorCode.NO_ANSWER);
        let give = false;
        if (tableAway) {
          waitingSince ??= Date.now();
          give = Date.now() - waitingSince > t.waitForTableMs;
          if (!give) this.#setProgress({ ...this.#progress, waiting: true });
        } else {
          // The table answered (or this phone couldn't reach the service): a later absence gets a
          // fresh wait.
          waitingSince = null;
          otherFailures++;
          if (failure?.code === ErrorCode.NO_PATH) pathFailures++;
          give = pathFailures >= t.pathAttempts || otherFailures >= t.firstAttempts;
        }
        if (give) {
          this.#stop({ state: 'ended', title: "Couldn't join", reason: failureReason(failure?.code, failure, this.#code), stage: failure?.stage ?? 'lookup', code: failure?.code ?? null });
          break;
        }
      } else {
        // Rejoining after a reload, and the table is gone (closed while this phone was away).
        if (!reached && !conn && lastError?.code === ErrorCode.NOT_FOUND) {
          notFoundSince ??= Date.now();
          if (Date.now() - notFoundSince > t.rejoinNotFoundMs) {
            this.#stop({ state: 'ended', title: "Couldn't connect", reason: `No table with the code ${this.#code} is open any more.`, stage: 'lookup', code: ErrorCode.NOT_FOUND });
            break;
          }
        } else if (!conn) {
          notFoundSince = null;
        }
        lostAt ??= Date.now();
        if (Date.now() - lostAt > t.giveUpAfterMs) {
          this.#stop({ state: 'ended', title: 'Connection lost', reason: "Lost the connection to the table. If it's still running, you can join again.", stage: failure?.stage ?? null, code: failure?.code ?? null });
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
        const stage = JOIN_STAGES.find((st) => this.#progress.stages[st] === 'active') ?? 'lookup';
        reject(new TransportError(stage === 'lookup' ? ErrorCode.NO_ANSWER : stage === 'negotiate' ? ErrorCode.NO_PATH : ErrorCode.CHANNEL, "Couldn't reach the table in time.", stage));
      }, timeoutMs + 2000);
      // An attempt this deadline gave up on can still report stages later: ignore them, or they
      // would land in the next attempt's progress.
      const onStage = (stage, state, info) => {
        if (!settled) this.#stage(stage, state, info);
      };
      this.#transport.connect(peerIdFor(this.#code), { timeoutMs, maxMessageChars: MAX_SERVER_MESSAGE, onStage }).then(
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

  /**
   * Says hello and handles the host's messages until the connection ends. Resolves with the join
   * stage that failed ({stage, code, message}), or null if the phone was seated.
   */
  #serve(conn, onWelcome) {
    const t = this.#timing;
    return new Promise((resolve) => {
      let lastHeard = Date.now();
      let done = false;
      let seated = false;
      let welcomed = false;
      let failure = null;
      const offs = [];
      const finish = () => {
        if (done) return;
        done = true;
        clearInterval(pinger);
        clearInterval(watchdog);
        clearTimeout(stageTimer);
        for (const off of offs) off();
        if (this.#conn === conn) {
          this.#conn = null;
          this.#endConn = null;
        }
        conn.close();
        resolve(seated ? null : failure ?? { stage: this.#activeStage() ?? 'hello', code: ErrorCode.NETWORK, message: 'The connection closed.' });
      };
      // Each join step after the channel opens has its own deadline, so a stall says where it stopped.
      let stageTimer = null;
      const expect = (stage, code, ms) => {
        clearTimeout(stageTimer);
        stageTimer = setTimeout(() => {
          failure = { stage, code, message: '' };
          finish();
        }, ms);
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
            case 'welcome':
              if (seated || welcomed) break;
              welcomed = true;
              this.#stage('hello', 'ok');
              this.#stage('snapshot', 'active');
              expect('snapshot', 'no-snapshot', t.snapshotTimeoutMs);
              break;
            case 'snapshot':
              if (!seated) {
                seated = true;
                clearTimeout(stageTimer);
                this.#stage('hello', 'ok');
                this.#stage('snapshot', 'ok');
                this.#setProgress({ ...this.#progress, waiting: false, failed: null });
              }
              onWelcome();
              this.#snapshot = msg.snapshot;
              this.#setLink({ state: 'online' });
              this.#subs.emit(msg.snapshot);
              break;
            case 'rejected':
              failure = { stage: 'hello', code: 'rejected', message: msg.reason };
              this.#fail(failure);
              this.#stop({ state: 'refused', reason: msg.reason, stage: 'hello' });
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
      if (conn.path) this.#setProgress({ ...this.#progress, path: conn.path });
      this.#stage('hello', 'active');
      expect('hello', 'no-welcome', t.helloTimeoutMs);
      conn.send(encode(ClientMsg.hello(this.#clientId, this.#name)));
    });
  }

  // ---------------------------------------------------------------- join progress

  #activeStage() {
    return JOIN_STAGES.find((s) => this.#progress.stages[s] === 'active') ?? null;
  }

  #stage(stage, state, info) {
    if (!JOIN_STAGES.includes(stage)) return;
    const stages = { ...this.#progress.stages, [stage]: state };
    const next = { ...this.#progress, stages };
    if (info?.path) next.path = info.path;
    if (state === 'ok' && stage === 'lookup') next.waiting = false;
    this.#setProgress(next);
  }

  #fail(failure) {
    const stages = { ...this.#progress.stages, [failure.stage]: 'failed' };
    this.#setProgress({ ...this.#progress, stages, failed: failure });
  }

  #setProgress(p) {
    this.#progress = p;
    if (!this.#left) this.#progressSubs.emit(p);
  }

  #stop(link) {
    this.#stopped = true;
    this.#setLink(link);
    this.#wake?.();
  }

  #setLink(link) {
    const cur = this.#link;
    if (cur.state === link.state && cur.attempt === link.attempt && cur.title === link.title && cur.reason === link.reason && cur.stage === link.stage) return;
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
