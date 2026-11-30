# Memory Poker (Android)

A pass-and-play Android game based on **Memory Poker (기억 포커)**, the card-memory game from Netflix's
*The Devil's Plan: Dead Again* (Season 3, Episode 2, the last mini-game of the Day 1 main match "Either Or").

1. Sixteen random cards from one 52-card deck are shown face-up in a 4 × 4 grid for **20 seconds** (adjustable).
2. The cards turn face-down and are labelled **A–P**.
3. Three **shared cards** are revealed.
4. Each player secretly picks **two letters** (60 s by default). Those two cards plus the three shared cards make a 5-card poker hand. Players may pick the same letters, because each has their own board.
5. The best hand wins. Suits never break ties; A-2-3-4-5 is the lowest straight; identical hands are a tie (replayed with new cards, as on the show).

After every reveal, **Show best hand** shows the strongest hand the board allowed (searching all 120 pairs), and **Full board** shows all 16 cards with everyone's picks.

## Modes

| Mode | Players | How it works |
| --- | --- | --- |
| Solo practice | 1 | Play rounds alone; see where your pick ranks among all 120 possible pairs. |
| Showdown | 2–8 | Everyone plays every round on the same board; the best hand takes the round. Tied tops can replay among the tied players. |
| Ladder (show format) | 3–8 | Ranked 1-on-1 duels. Players in the elimination zone (bottom 1 or 2) challenge the player directly above: a win swaps places and the run continues, a loss ends it. Anyone pushed into the zone gets a run, in the order they arrived. When nobody in the zone has a run left, they are eliminated. |

Pass-and-play styles:
- **Private turns** (default): each player memorizes and picks alone, then passes the phone, so everyone gets identical timing.
- **All together**: everyone studies the board at once. Then each player, in private, sees the shared cards and picks.

Screenshots are blocked while the board is face-up, timers keep running with the screen off (no pausing to think),
the screen stays awake during a game, and a game in progress survives Android killing the app in the background.

## Rule sources

The research behind the rules (Wikipedia, namu.wiki tables of the nine broadcast sets, episode transcripts, and fan
write-ups) is checked by unit tests:

- `BroadcastSetsTest` replays all nine sets from the episode and checks every player's hand, every winner, and the
  best possible hand for each set.
- `LadderTest.reproducesBroadcastLadder` replays the episode's duel sequence and gets the same two eliminations.
- `HandEvaluatorTest` checks all 2,598,960 five-card hands against the textbook category counts.
- `DoubleTapTest` drives the real UI and checks that a double tap can never skip a privacy curtain, someone's
  memorize time, the results, or (Together mode) the private reveal of the shared cards.
- `SessionLogTest` checks that a game in progress survives process death (it is rebuilt from a compact action log).

House rules that are not from the show: the Showdown and Solo modes, pass-and-play turns, random picks when time runs
out, the "Royal Flush" name, and adjustable timers and zone size.

## Build

Requirements: JDK 17+, Android SDK with platform 36 and build-tools 35+.

```bash
./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest      # unit + screenshot tests
./gradlew :app:testDebugUnitTest -Proborazzi.test.record=true   # also writes screenshots to app/build/shots/
```

The release build is minified with R8 and signed with the local debug key, so the APK installs directly by sideloading.
APKs built on different machines have different signatures, so uninstall the old version before installing one built elsewhere.

Stack: Kotlin 2.2, Jetpack Compose (Material 3), DataStore, Robolectric + Roborazzi for JVM screenshot tests.
Fonts: Cinzel and Inter (SIL Open Font License, see `licenses/`).

Fan-made; not affiliated with Netflix.
