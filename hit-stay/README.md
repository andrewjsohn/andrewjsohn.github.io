# Hit, Stay (Android)

An Android game, pass-and-play or one phone per player, based on **Hit, Stay (힛, 스테이)**, the Day 6 main match of Netflix's
*The Devil's Plan: Dead Again* (Season 3, Episode 13). It plays like blackjack with a moving target and secret cards.

**Each round**
1. Everyone puts in the **base bet** (1 chip; +1 after every 10th round). An eight-sided die marked **5–12** sets the **limit**.
2. Each player gets **3 cards** from a 35-card deck (one 7, two 6s, three 5s, four 4s, five 3s, six 2s, seven 1s, seven −1s) and secretly picks **one to turn face-up**.
3. **First betting round** from the first player: call, raise or fold. There is no checking. Nobody may put more into a round than the poorest player still in it has, so there are no side pots.
4. **Hit or stay**, one card at a time around the table. Hit cards are face-up, and stay is final. You may keep hitting after going over, since a −1 can bring you back.
5. **Second betting round** (skipped if someone is all in).
6. **Showdown:** closest to the limit without going over takes the pot. On an equal total, more cards wins; if still tied, the pot is split. If everyone goes over, everyone still in shares the pot. If everyone else folds, the last player takes the pot without showing.
7. Run out of chips and you're out. The last player with chips wins, and the first player moves one seat clockwise each round.

## Pass and play
- Choosing your face-up card happens behind a **"pass the phone"** curtain, one player at a time. Then all the chosen cards flip together.
- The table (betting, hit/stay) is public. The acting player **presses and holds** the peek panel to see their hidden cards, which disappear on release.
- When the turn passes, the panel becomes a **"Pass the phone to X — I'm X"** gate. The next player's peek and buttons
  only appear after they confirm, so nobody can peek at the next player's cards. A repeated tap lands on an empty area.
- Double taps can't act twice. Leaving the app returns private screens to their curtain, and screenshots and the recents
  thumbnail are blocked on private screens. The screen stays awake, and a game in progress survives Android killing the
  app in the background.

## Several phones (local network)
Each player can use their own phone instead. It's free and needs no server, internet or account: the phones only have to be
on the same Wi-Fi, or connected to one phone's hotspot.

- One phone taps **Host a table**. It runs the game (a small TCP server on port 47447) and its owner plays seat 1.
  Others tap **Join a table** and pick it from the list (found via Android network service discovery), or type the
  **join code** shown on the host, which is just its local IP address.
- The host is the only source of truth. Each phone gets a snapshot **redacted for that player**: their own cards, face-up
  cards, and hands shown at a showdown. Other players' hidden cards, the deck order, the shuffle seed and other players'
  choices (until everyone has chosen) never leave the host. `RedactionTest` checks this, and `NetworkPlayTest` plays full
  games between four "phones" over real sockets, checking every message for leaks.
- Moves are stamped with the round and the host's move count, so a double tap or a move from an outdated screen is ignored.
- A phone that drops out (Wi-Fi blip, app closed) reconnects automatically and gets its seat back. While it's gone the host
  can fold or stay for it so the game keeps moving. Nobody can join a game that has already started.
- The host's phone must keep the app open, since it runs the table. Playing over the internet would need a hosted relay
  (a paid or account-based service), which this deliberately avoids.

## How the rules were checked
`BroadcastReplayTest` replays all 24 rounds played on the show: seats, starting chips, limits, first players, and every
bet, raise, call, fold, hit and stay. It checks that the engine asks the same player to act at every step and produces the
same pot and chip counts after every round, the same base-bet schedule, and the same elimination order. The data was
reconstructed from the episode's captions and namu.wiki's round tables (via a fan project's research). `HitStayEngineTest`
covers edge cases (ties, everyone over, cap changes, deck exhaustion, simultaneous eliminations) and fuzzes 300 random full
games for termination and chip conservation.

House rules (not from the show): the base bet is lowered to the poorest player's chips if someone can't afford it, starting
chips and the base-bet schedule are adjustable, and turns are pass-and-play or played on each player's own phone. The show's players also received 10 bonus chips
plus converted Pieces.

## Build

```bash
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest    # engine, replay, UI and screenshot tests
```

Same toolchain and design system as `../memory-poker`. Fonts: Cinzel and Inter (SIL OFL, see `licenses/`).
Fan-made; not affiliated with Netflix.
