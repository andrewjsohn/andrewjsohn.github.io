# Giveaway Auditor (Android)

Tracks who met every rule of an X giveaway post (like, repost, follow, comment), then draws the winner
from that list with public, verifiable randomness. It writes an audit bundle that anyone can check later.

## One-time setup (done in the app's **Settings** tab)

1. At **developer.x.com**, create a Project and App and add API credit. The X API is pay-per-use.
2. Open the App's **User authentication settings** and set:
   - OAuth 2.0: **on**
   - Type of App: **Native App**
   - Permissions: **Read**
   - Callback URI: `giveawayauditor://oauth` (the app has a *Copy callback URI* button)
   - Website URL: any site you own
3. Copy the **OAuth 2.0 Client ID** (not the API key) into Settings → *OAuth 2.0 Client ID*, then tap **Save**.
4. Tap **Sign in with X** and log in as the **giveaway account** (@Glowy_Jelly). X shows a post's likers only to its author.
   - Alternative: paste an app **Bearer Token** instead. Reposts, followers and comments work with it,
     but X may refuse the likers list.
5. Check the rules: post link, which actions are required, comment scope and cutoff, host excluded,
   1 winner plus 2 alternates. The defaults already match the Glowy_Jelly post.

## Running the giveaway

1. **Collect**: tap *Fetch* on each rule.
   - Comments: X's recent search only reaches back 7 days. Fetch them before the post turns 7 days old,
     or turn on *full-archive search* in Settings.
   - Likes and reposts: X leaves out deleted, suspended and protected accounts. Use *Check reposts per
     entrant* to look through the posts of candidates who are missing only a repost.
   - Later checks: tap **Update: new entries only**. It asks X only for entries newer than the ones you
     already have and adds them to your lists, so you pay only for the new ones. Replies collected
     before the 7-day limit are kept.
   - For anything X can't list, use *Import* (paste usernames) or tap a rule chip on an entrant in
     **Entrants** to confirm it by hand. These are marked as host-supplied in the audit bundle.
2. **Entrants**: review the list and exclude anyone who shouldn't count. Each exclusion is logged
   with its reason.
3. **Draw → Lock**: this freezes the list and picks a future drand round, about 3 minutes later.
   **Post the commitment on X right away**, then paste that post's link into the app.
4. **Draw**: once the round is published, the app downloads it from every relay and computes the winners.
5. **Save / Share the audit bundle** (a ZIP file).

## How fairness can be checked

- The winners come from drand's quicknet beacon, a public randomness source that nobody can predict
  or change. The pick steps are exactly those of drand's official `dchoose` tool, so
  `npx dchoose -f eligible_entries.txt -c 3 -r <randomness>` reproduces the result.
- The bundle includes:
  - every source list;
  - the locked rules;
  - a hash-chained log of every action;
  - `verify.py`, which uses only the Python standard library.

  `verify.py` rebuilds the eligible list from the sources, checks that the commitment post was made
  before the round, re-downloads the round from drand, recomputes the winners, and checks the log.
  It also fails if a lock was discarded, or the giveaway restarted, after the round was already public.
- The same checks run in a browser at <https://andrewjsohn.com/giveaway-verify/>. Drop the ZIP on the page.

## Build

```
./gradlew :app:assembleRelease   # app/build/outputs/apk/release/app-release.apk (debug-signed, sideloadable)
./gradlew :app:testDebugUnitTest # dchoose vectors, eligibility, export + verify.py, tamper cases, screenshots
```
