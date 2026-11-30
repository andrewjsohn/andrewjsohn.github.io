# Web version: progress and deploy log

Goal: a phone-optimized web version of Hit, Stay at **https://andrewjsohn.com/hit-stay/**, free to
host and run. See [web-architecture.md](web-architecture.md) for how it's built.

## Status (2026-11-30)

| Step | State |
| --- | --- |
| Rules engine ported to JavaScript (`hit-stay/js/engine.js`); matches the Android engine move for move | done |
| Pass-and-play UI: all screens, curtains, hand-off gate, hold-to-peek, input lock, resume after reload | done |
| Online play between phones: WebRTC via the free PeerJS broker, host-authoritative, redacted snapshots | done |
| Relay for phones that can't connect directly: Cloudflare Realtime TURN (UDP, TCP, TLS on 443), short-lived credentials from a Worker | **code done; waiting on the relay steps below** |
| Join diagnostics: each join stage shown, the stage that failed named, host "ready" badge after resume, connection check | done |
| PWA: installable, offline pass-and-play, screen kept awake, phone back button handled | done |
| Site root for andrewjsohn.com: landing page, 404 page, `CNAME`, `.nojekyll`, `robots.txt` | done |
| Tests: 88 unit and site tests, 44 Worker tests; end-to-end pass-and-play, three-phone online, and relay-only (local TURN server) games pass in phone-sized Chromium | done |
| Review: 4 reviewers plus adversarial verifiers (39 findings fixed), then two rounds checking the fixes (14 + 4 more fixed) | done |
| Android projects moved from `hit-stay/` and `memory-poker/` to `android/` | done |
| Published on andrewjsohn.com (PR #1 merged) | done |

The relay fix is on branch `ccr-73c68865-ka8obd`, in its own pull request.

## Hosting choice

- **GitHub Pages** serves this repository (`andrewjsohn.github.io`) for free, with free HTTPS
  for the custom domain.
- **Online play** uses WebRTC data channels between the phones. The free public PeerJS broker
  (`0.peerjs.com`) only introduces them, and public STUN servers (Cloudflare, Google) help them
  find each other.
- **Relay.** When two phones can't reach each other directly (roaming LTE, carrier NAT, strict
  Wi-Fi), a TURN relay carries the encrypted traffic. The first release used PeerJS's free relay
  (`*.turn.peerjs.com`), but those hostnames no longer resolve, so those joins failed. The game
  now uses Cloudflare Realtime TURN (UDP 3478, TCP 3478/80, TLS 5349/443). A small Cloudflare
  Worker (`tools/turn-worker/`) holds the long-lived key and gives each browser credentials that
  expire after 12 hours. It runs on its own `workers.dev` address; andrewjsohn.com's DNS records
  don't change. Free for the first 1,000 GB a month, then $0.05/GB; a card game uses very little.
- **Limitation:** the PeerJS broker is a free community service with no uptime guarantee. If it's
  down, online play can't start; pass-and-play is unaffected and works offline.

## Relay steps (only you can do these)

These need a free Cloudflare account. Full instructions, with the expected responses and fixes:
[tools/turn-worker/README.md](../tools/turn-worker/README.md).

1. Sign in or sign up at <https://dash.cloudflare.com>. Don't add a domain.
2. **Realtime → TURN Server → Create**. Save the **Turn Token ID** and the **API Token** (shown once).
3. Create a Worker named `hitstay-turn` and paste in `tools/turn-worker/worker.js` (or
   `npx wrangler deploy` from that folder).
4. In the Worker's **Settings → Variables and Secrets**, add the secrets `TURN_KEY_ID` and
   `TURN_KEY_API_TOKEN`, plus the text variables `ALLOWED_ORIGINS` = `https://andrewjsohn.com` and
   `TTL_SECONDS` = `43200`. Deploy.
5. Test: `curl -i -H "Origin: https://andrewjsohn.com" https://hitstay-turn.<subdomain>.workers.dev/ice`
   returns 200 with `turn:…:3478?transport=udp` and `turns:…:443?transport=tcp` entries.
6. Send Claude the URL, or set it yourself as `ICE_ENDPOINT` in `hit-stay/js/net/ice-config.js`
   and bump `VERSION` in `hit-stay/sw.js`.

Until step 6 is done, the published game connects only phones that can reach each other directly.

## Publishing steps (done)

These were needed once to publish the site; they are kept for reference.

1. **Merge the pull request into `main`.** Open PR #1, click *Ready for review*, then *Merge*.
   Pages publishes from `main`. (Or tell Claude to merge it.)
2. **Turn on GitHub Pages with the custom domain.** In the repository, go to Settings → Pages:
   - *Build and deployment* → Source: **Deploy from a branch**, Branch: **main**, folder
     **/ (root)**, then Save.
   - *Custom domain*: enter `andrewjsohn.com`, then Save. GitHub runs a DNS check; it fails
     until step 3 is done.
3. **Point the domain at GitHub Pages.** At the registrar or DNS host for `andrewjsohn.com`,
   remove any existing parking, forwarding, or other A/AAAA/ALIAS records for `@`, then add:

   | Type | Host | Value |
   | --- | --- | --- |
   | A | `@` | `185.199.108.153` |
   | A | `@` | `185.199.109.153` |
   | A | `@` | `185.199.110.153` |
   | A | `@` | `185.199.111.153` |
   | AAAA | `@` | `2606:50c0:8000::153` |
   | AAAA | `@` | `2606:50c0:8001::153` |
   | AAAA | `@` | `2606:50c0:8002::153` |
   | AAAA | `@` | `2606:50c0:8003::153` |
   | CNAME | `www` | `andrewjsohn.github.io` |

4. **Turn on HTTPS.** Once the DNS check in Settings → Pages passes (usually minutes, at most
   about a day), tick **Enforce HTTPS**. The certificate can take up to an hour after the check.
5. **Recommended: verify the domain** so nobody else can claim it for their Pages site. Go to
   your GitHub profile → Settings → Pages → *Add a domain*, enter `andrewjsohn.com`, and add the
   TXT record it shows (`_github-pages-challenge-andrewjsohn`) at your DNS host.

After that, open **https://andrewjsohn.com/hit-stay/** on a phone. To install it, use *Add to
Home Screen* in Safari, or *Install app* in Chrome's menu.

## Changelog

- 2026-11-30: online joins failed when phones needed a relay: PeerJS's TURN hostnames no longer
  resolve. Replaced with Cloudflare Realtime TURN through a credential Worker. Joins now show each
  stage (finding the table, connecting, opening the channel, asking to join, receiving the lobby)
  and which one failed; guests wait up to a minute for a table that's offline; the host re-registers
  when Chrome comes back to the foreground and shows "Ready for players to join". Added a
  connection check and a relay-only end-to-end test. Service worker cache version 5.
- 2026-11-30: web version built (engine, UI, online play, PWA, tests); Android projects moved to
  `android/`. Reviewed and fixed in three rounds; all tests pass. Waiting on the manual steps.

## How to check it after publishing

1. On a phone, open https://andrewjsohn.com/hit-stay/ and play a short pass-and-play game.
2. On each phone, tap **Play on everyone's phones → Check this phone's connection**. After the
   relay steps, every line should show a tick: relay settings, direct (STUN), relay over UDP, TCP,
   and TLS on port 443. A cross names the part that's blocked.
3. Relay acceptance (the setup that failed before): host on roaming LTE, guest on a different
   network (another carrier, or home Wi-Fi).
   - Join by typing the code; join by scanning the QR code or opening the share link.
   - On the host, switch to another app for 30 seconds and come back. The lobby shows "Ready for
     players to join" again within a few seconds; a guest joining while the host was away sees
     "Waiting for the table…" and gets in once the host is back.
   - Play one round to the result.
   - If a join fails, the guest's screen names the stage. **Copy details for the host** copies the
     stage, the error, and the connection path.
4. To force the relay (even when a direct connection would work), add `?relay=1` to the address on
   both phones, e.g. `https://andrewjsohn.com/hit-stay/?relay=1`. A guest's lobby then says
   "Connected through the relay."
5. Optional: *Add to Home Screen* and open it with flight mode on; pass-and-play should still work.

If a deploy ever seems stale on a phone, pull to refresh once; the app always fetches the current
release when it's online.
