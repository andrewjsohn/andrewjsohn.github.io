# Hit, Stay for the web: architecture

The web version of Hit, Stay is a static, phone-first web app served free by GitHub Pages from
this repository (the `andrewjsohn.github.io` user site) at **https://andrewjsohn.com/hit-stay/**.
There is no build step: the browser loads ES modules directly.

## Layout

```
/                         GitHub Pages root (branch main)
  index.html              small landing page for andrewjsohn.com
  404.html  CNAME  .nojekyll
  hit-stay/               the web app
    index.html            app shell (import map, fonts, manifest, service worker registration)
    manifest.webmanifest  sw.js  icons/  fonts/
    css/app.css  css/fonts.css
    js/
      engine.js           rules engine (port of HitStayEngine.kt; plain JSON state)
      flow.js             pass-and-play flow + persistence (port of HitStayViewModel)
      app.js              entry point: mounts the UI
      ui/                 screens and components (Preact + htm, no build)
      net/                online play (host-authoritative, WebRTC data channels via PeerJS)
      vendor/             preact, hooks, htm, peerjs, qrcode (vendored; licenses in vendor/LICENSES.md)
  android/hit-stay/       Android app (Gradle project)
  android/memory-poker/   Android app (Gradle project)
  tools/web-test/         Node and Playwright tests for the web app (not loaded by the site)
  tools/turn-worker/      Cloudflare Worker that issues short-lived TURN credentials (deployed separately)
  docs/                   this file and the deploy log
```

## Engine contract (`hit-stay/js/engine.js`)

State objects mirror the Kotlin data classes field for field, so snapshots match the Android
protocol shapes. Maps keyed by player id (`seats`, `chips`, `payouts`) are plain objects.

- `Player {id, name}`; `Settings {startChips, baseBet, raiseBaseEvery, haptics}`
- `Hand {dealt: number[3], revealIndex: number|null, hits: number[]}`
- `Seat {id, startChips, hand, folded, stayed, paid, street}`
- `RoundEvent {t: 'reveal'|'bet'|'raise'|'call'|'fold'|'hit'|'stay', playerId, card?, to?}`
- `RoundResult {reason: 'FOLDS'|'SHOWDOWN'|'ALL_OVER', pot, winners, payouts, shown, eliminated}`
- `Round {number, baseBet, limit, first, order, seats, deck, phase, toAct, pending: id[], events, result}`
  with `phase` one of `'REVEAL' | 'BET1' | 'HITS' | 'BET2' | 'DONE'`
- `GameState {settings, players, chips, seed, nextFirst, roundsPlayed, round, eliminated: id[][], history}`

Moves (pure, return a new state, throw `IllegalMoveError`): `start(settings, players, seed?, first?)`,
`beginRound(state, {limit?, deck?, first?})`, `chooseReveal(state, id, index)`, `fold`, `call`,
`raiseTo(state, id, to)`, `hit`, `stay`.

Queries: `seat(r,id)`, `inPlay`, `pot`, `cap`, `high`, `toCall`, `maxRaiseTo`, `minRaiseTo`,
`awaitingReveal`, `player(g,id)`, `alive`, `isOver`, `standings`, `handCards`, `handTotal`,
`handSize`, `visibleCards`, `hiddenCards`, `chipsLeft`, `isAllIn`, `baseBetFor`. Constants:
`FULL_DECK`, `DEALT`, `MIN_PLAYERS`, `MAX_PLAYERS`, `START_CHIP_OPTIONS`, `RAISE_EVERY_OPTIONS`,
`Phase`, `EndReason`. Randomness: `rng(seed)` (mulberry32), `newSeed()`, `shuffled(list, rand)`.

## Online play (`hit-stay/js/net/`)

Browsers can't run a server, so phones connect peer-to-peer with WebRTC data channels. The free
public PeerJS broker (0.peerjs.com) only introduces the phones; game messages flow directly
between them, or through a Cloudflare Realtime TURN relay when a network blocks direct
connections. Messages are JSON text, split into frames of up to 5000 characters (PeerJS refuses
larger single messages).

- The host's browser is authoritative (port of the Android `HostController`) and sends each
  phone a snapshot redacted for its player (port of `Redaction.kt`): other players' hidden cards,
  the deck, the seed, and others' choices (until everyone has chosen) never leave the host.
- A table has a room code like `K7QX2M`. Its PeerJS id is `hs1-<code>`. Joining: tap a link
  `https://andrewjsohn.com/hit-stay/#join=<code>`, scan the QR code, or type the code.
- Messages are JSON objects, discriminated by `t`:
  - client to host: `{t:'hello', clientId, name, protocol}`, `{t:'act', action, round, seq}`,
    `{t:'ping'}`, `{t:'bye'}`
  - host to client: `{t:'welcome', seat}`, `{t:'snapshot', snapshot}`, `{t:'rejected', reason}`,
    `{t:'closed', reason, title}`, `{t:'pong'}`
  - actions: `{t:'reveal', index}`, `{t:'fold'}`, `{t:'call'}`, `{t:'raise', to}`, `{t:'hit'}`,
    `{t:'stay'}`
- `Snapshot {you, stage, table: {hostName, players: [{id, name, connected, isHost}], settings,
  randomFirst}, game, chosen: id[], seq}`, with `stage` one of
  `'LOBBY' | 'INTRO' | 'ROLLED' | 'CHOOSING' | 'TABLE' | 'RESULT' | 'OVER'`.
- Moves are stamped with the round number and the host's move count (`seq`). Card choices skip
  the `seq` check because everyone chooses at once.
- When a hello is accepted the host answers `{t:'welcome', seat}` and then the lobby snapshot, so
  a guest can tell "the host never answered" from "the host answered but the lobby didn't arrive".
- A dropped phone reconnects with its persisted `clientId` and gets its seat back. The host can
  act for an absent player (random card, fold, or stay), stamped like any move. A rematch goes
  back to the lobby without players who left.

Module interface used by the UI:

```js
// net/host.js
const host = new HostSession({ hostName, transport, storage });
await host.open();                // resolves {code}; rejects with a readable Error
host.subscribe(snap => ...);      // the host's own (seat 1) snapshot after every change; returns unsubscribe
host.onStatus(s => ...);          // {state: 'open' | 'reconnecting' | 'error' | 'closed', message?}
host.updateSettings(settings, randomFirst); host.shuffleSeats(); host.startGame();
host.roll(); host.deal(); host.nextRound(); host.playAgain();
host.act(action, round, seq);     // the host's own moves
host.actForAbsent(seatId, round, seq);
host.close(reason?);

// net/client.js
const client = new ClientSession({ code, clientId, name, transport });
client.start();
client.subscribe(snap => ...);
client.onLink(link => ...);       // {state: 'connecting' | 'online' | 'reconnecting' | 'refused' | 'ended', attempt?, title?, reason?, stage?, code?}
client.onProgress(p => ...);      // {attempt, stages: {lookup, negotiate, channel, hello, snapshot}, failed?, path?, waiting}
client.act(action, round, seq);
client.leave();
```

Transports (`net/transport-peer.js`, `net/transport-memory.js` for tests) share one small
interface, so the sessions can be tested in Node without WebRTC.

### Relay (TURN) credentials

- `net/ice-config.js` holds `ICE_ENDPOINT`, the credential Worker's URL. Empty means STUN only.
- `net/ice.js` fetches `{iceServers, ttl}` from it, drops port-53 URLs (browsers block them), and
  caches the result until 15 minutes before it expires. If a renewal fails, credentials that are
  still valid stay in use; with none, it returns STUN only (phones that can connect directly
  still can). Either way it asks again after a minute. The host and guests share one provider.
  The host renews the credentials on its open PeerJS connection every 10 minutes (sooner for
  short-lived ones, and a minute after a failed request), so phones joining a long-running table
  get valid ones.
- `tools/turn-worker/worker.js` (Cloudflare Worker) keeps the TURN key's API token in Worker
  secrets and calls Cloudflare's `generate-ice-servers` API. It answers only allowed origins
  (`ALLOWED_ORIGINS`) and never returns the token. Setup: `tools/turn-worker/README.md`.
- `?relay=1` on the page URL sets `iceTransportPolicy: 'relay'`, forcing every connection through
  the relay (for tests and troubleshooting). The share link and QR code keep it.

### Join stages and diagnostics

A guest's join goes through five stages, each shown on the joining screen as it happens:

| Stage | Done when | Failure code |
| --- | --- | --- |
| `lookup` (Finding the table) | the broker routes the offer to the host | `not-found` (table not online), `no-answer` |
| `negotiate` (Connecting the two phones) | ICE finds a working path | `no-path` (no direct path and no usable relay) |
| `channel` (Opening the game channel) | the data channel opens; the selected path (relay or direct, and UDP/TCP/TLS) is read from `getStats` | `channel` |
| `hello` (Asking to join) | the host answers `welcome` | `no-welcome`, or `rejected` |
| `snapshot` (Receiving the lobby) | the first snapshot arrives | `no-snapshot` |

- Each attempt has one deadline (15 s), reaching the matchmaking service included.
- If the table isn't online yet (`not-found`, `no-answer`), the guest keeps trying for a minute and
  says "Waiting for the table…" instead of failing at once. Those attempts don't count against
  the retries for other failures (2 for `no-path`, 3 otherwise).
- A phone that was seated and later loses the table for good sees "Connection lost", not the
  join-failure screen.
- A failed join names the stage and offers **Copy details for the host** and **Try again**.
- The host re-registers with the broker when Chrome returns to the foreground after 5 seconds or
  more, or comes back online (Android freezes background tabs and the broker drops them). If the
  broker attaches the new socket to an old registration without confirming it, the host leaves
  and registers afresh once that socket has been open 8 seconds unconfirmed (a socket still
  connecting on a slow network gets 15 seconds). The lobby shows a "Ready for players to join" badge only
  while the registration is confirmed.
- **Check this phone's connection** (`net/diagnostics.js`) gathers ICE candidates against the
  real credentials: STUN (server-reflexive candidate), then relay-only over UDP, TCP and TLS on
  443, showing browser errors such as "701: TURN host lookup received error".
- For tests, the page exposes `data-net-path`, `data-net-path-protocol` and `data-net-failed` on
  `<html>`.

## Pass-and-play (`hit-stay/js/flow.js`)

A port of the Android pass-and-play flow: curtains before private choices, a hand-off gate at
the table, hold-to-peek, a short input lock after every screen change, and state saved to
`localStorage` so a reload or a killed tab resumes at a curtain.
