# Web version: progress and deploy log

Goal: a phone-optimized web version of Hit, Stay at **https://andrewjsohn.com/hit-stay/**, free to
host and run. See [web-architecture.md](web-architecture.md) for how it's built.

## Status (2026-11-30)

| Step | State |
| --- | --- |
| Rules engine ported to JavaScript (`hit-stay/js/engine.js`); matches the Android engine move for move | done |
| Pass-and-play UI: all screens, curtains, hand-off gate, hold-to-peek, input lock, resume after reload | done |
| Online play between phones on any network: WebRTC via the free PeerJS broker and relay, host-authoritative, redacted snapshots | done |
| PWA: installable, offline pass-and-play, screen kept awake, phone back button handled | done |
| Site root for andrewjsohn.com: landing page, 404 page, `CNAME`, `.nojekyll`, `robots.txt` | done |
| Tests: 64 unit tests and 13 site/PWA tests pass; end-to-end pass-and-play and three-phone online games pass in phone-sized Chromium | done |
| Review: 4 reviewers plus adversarial verifiers (39 findings fixed), then two rounds checking the fixes (14 + 4 more fixed) | done |
| Android projects moved from `hit-stay/` and `memory-poker/` to `android/` | done |
| Published on andrewjsohn.com | **waiting on the manual steps below** |

The work is on branch `ccr-73c68865-ka8obd`, in PR #1. Nothing is published until it is merged into
`main` and GitHub Pages is pointed at the domain.

## Hosting choice

- **GitHub Pages** serves this repository (`andrewjsohn.github.io`) for free, with free HTTPS
  for the custom domain.
- **Online play** uses WebRTC data channels between the phones. The free public PeerJS broker
  (`0.peerjs.com`) only introduces them, and Google's public STUN servers help them find each
  other. When two phones can't reach each other directly (some carrier or corporate networks),
  PeerJS's free relay (`*.turn.peerjs.com`) carries the encrypted traffic. No server, account
  or cost on our side.
- **Limitation:** the PeerJS broker and relay are free community services with no uptime
  guarantee. If they're down, online play can't start; pass-and-play is unaffected and works
  offline. Moving to a paid relay later only means changing `ICE_SERVERS` in
  `hit-stay/js/net/transport-peer.js`.

## Manual steps (only you can do these)

These need your GitHub account and your domain registrar.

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

- 2026-11-30: web version built (engine, UI, online play, PWA, tests); Android projects moved to
  `android/`. Reviewed and fixed in three rounds; all tests pass. Waiting on the manual steps.

## How to check it after publishing

1. On a phone, open https://andrewjsohn.com/hit-stay/ and play a short pass-and-play game.
2. On two phones (one on mobile data is a good test), tap **Play on everyone's phones**. Host on
   one; join on the other by scanning the QR code. Play a round.
3. Optional: *Add to Home Screen* and open it with flight mode on; pass-and-play should still work.

If a deploy ever seems stale on a phone, pull to refresh once; the app always fetches the current
release when it's online.
