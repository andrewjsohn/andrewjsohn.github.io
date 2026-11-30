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
between them, or through PeerJS's free TURN relay when a network blocks direct connections. No
accounts, no server of our own, no cost. Messages are JSON text, split into frames of up to
5000 characters (PeerJS refuses larger single messages).

- The host's browser is authoritative (port of the Android `HostController`) and sends each
  phone a snapshot redacted for its player (port of `Redaction.kt`): other players' hidden cards,
  the deck, the seed, and others' choices (until everyone has chosen) never leave the host.
- A table has a room code like `K7QX2M`. Its PeerJS id is `hs1-<code>`. Joining: tap a link
  `https://andrewjsohn.com/hit-stay/#join=<code>`, scan the QR code, or type the code.
- Messages are JSON objects, discriminated by `t`:
  - client to host: `{t:'hello', clientId, name, protocol}`, `{t:'act', action, round, seq}`,
    `{t:'ping'}`, `{t:'bye'}`
  - host to client: `{t:'snapshot', snapshot}`, `{t:'rejected', reason}`,
    `{t:'closed', reason, title}`, `{t:'pong'}`
  - actions: `{t:'reveal', index}`, `{t:'fold'}`, `{t:'call'}`, `{t:'raise', to}`, `{t:'hit'}`,
    `{t:'stay'}`
- `Snapshot {you, stage, table: {hostName, players: [{id, name, connected, isHost}], settings,
  randomFirst}, game, chosen: id[], seq}`, with `stage` one of
  `'LOBBY' | 'INTRO' | 'ROLLED' | 'CHOOSING' | 'TABLE' | 'RESULT' | 'OVER'`.
- Moves are stamped with the round number and the host's move count (`seq`). Card choices skip
  the `seq` check because everyone chooses at once.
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
client.onLink(link => ...);       // {state: 'connecting' | 'online' | 'reconnecting' | 'refused' | 'ended', attempt?, title?, reason?}
client.act(action, round, seq);
client.leave();
```

Transports (`net/transport-peer.js`, `net/transport-memory.js` for tests) share one small
interface, so the sessions can be tested in Node without WebRTC.

## Pass-and-play (`hit-stay/js/flow.js`)

A port of the Android pass-and-play flow: curtains before private choices, a hand-off gate at
the table, hold-to-peek, a short input lock after every screen change, and state saved to
`localStorage` so a reload or a killed tab resumes at a curtain.
