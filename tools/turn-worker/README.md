# hitstay-turn: TURN credentials for Hit, Stay

When two phones can't reach each other directly (carrier NAT, roaming LTE, strict Wi-Fi), the game
needs a TURN relay. This Cloudflare Worker hands the browser short-lived Cloudflare Realtime TURN
credentials. Your long-lived TURN key stays in the Worker's secrets.

The Worker runs on its own `*.workers.dev` address. **Nothing changes for andrewjsohn.com:** the site
stays on GitHub Pages, and its DNS records and nameservers stay where they are.

Files: `worker.js` (the Worker), `wrangler.toml` (settings for the command-line deploy),
`worker.test.mjs` (unit tests: `node --test` in this folder).

## Setup

Cloudflare renames dashboard menus from time to time. If a label below doesn't match exactly, look
for the nearest equivalent.

### 1. Cloudflare account

Sign in at <https://dash.cloudflare.com>, or sign up for a free account. You don't need to add a
domain or move andrewjsohn.com; skip any "add a site" prompt.

### 2. Create the TURN key

1. In the left sidebar open **Realtime**, then **TURN Server**.
2. Click **Create**, give the key a name such as `hit-stay`, and confirm.
3. Copy the two values it shows into a password manager:
   - **Turn Token ID**: the key's ID.
   - **API Token**: the secret. **It is shown only once.** If you lose it, create a new key.

### 3. Deploy the Worker (choose A or B)

**A. From the dashboard (no tools needed)**

1. Open **Workers & Pages** and click **Create** (or **Create application**).
2. Choose **Worker**, then **Start with Hello World!** if offered.
3. Name it `hitstay-turn` and click **Deploy**.
4. If this is your first Worker, Cloudflare asks you to choose a `workers.dev` subdomain. Pick
   anything; it becomes part of the URL.
5. Click **Edit code**. Delete everything in the main file (`worker.js` or `index.js`), paste the
   whole contents of `tools/turn-worker/worker.js` from this repository, and click **Deploy**.

**B. From the command line (Node.js 20 or newer)**

```sh
cd tools/turn-worker
npx wrangler login     # opens a browser to authorise wrangler
npx wrangler deploy    # uses wrangler.toml; also sets ALLOWED_ORIGINS and TTL_SECONDS
```

### 4. Add the secrets and settings

The Worker answers with an error until both secrets are set.

**Dashboard:** open the `hitstay-turn` Worker, then **Settings → Variables and Secrets → Add**.

| Name | Type | Value |
| --- | --- | --- |
| `TURN_KEY_ID` | **Secret** | the Turn Token ID from step 2 |
| `TURN_KEY_API_TOKEN` | **Secret** | the API Token from step 2 |
| `ALLOWED_ORIGINS` | Text | `https://andrewjsohn.com` (dashboard path only) |
| `TTL_SECONDS` | Text | `43200` (dashboard path only; 12 hours) |

Then click **Deploy** (or **Save and deploy**).

**Command line:** run these from `tools/turn-worker` and paste each value when asked.

```sh
npx wrangler secret put TURN_KEY_ID
npx wrangler secret put TURN_KEY_API_TOKEN
```

`ALLOWED_ORIGINS` and `TTL_SECONDS` come from `wrangler.toml`. If you deploy with wrangler, edit
them there rather than in the dashboard, because each `wrangler deploy` overwrites them.

`ALLOWED_ORIGINS` is a comma-separated list of exact page origins: scheme and host, plus port when
there is one, with no path and no trailing slash. `https://www.andrewjsohn.com` and
`http://andrewjsohn.com` are separate origins and are blocked unless you list them. To try a local
copy, add `http://localhost:8123` and remove it afterwards. `*` is not supported.

### 5. Find the URL and test it

The Worker's URL is shown on its overview page:
`https://hitstay-turn.<your-subdomain>.workers.dev`. If no URL is shown, open
**Settings → Domains & Routes** and enable `workers.dev`.

```sh
curl -i -H "Origin: https://andrewjsohn.com" https://hitstay-turn.<your-subdomain>.workers.dev/ice
```

A working setup returns `HTTP 200` and JSON like this:

```json
{"iceServers":[{"urls":["stun:stun.cloudflare.com:3478"]},
 {"urls":["turn:turn.cloudflare.com:3478?transport=udp","turn:turn.cloudflare.com:3478?transport=tcp",
          "turns:turn.cloudflare.com:5349?transport=tcp","turn:turn.cloudflare.com:80?transport=tcp",
          "turns:turn.cloudflare.com:443?transport=tcp"],
  "username":"…","credential":"…"}],
 "ttl":43200,"expiresAt":1764500000000}
```

Check that it includes both `turn:turn.cloudflare.com:3478?transport=udp` (UDP) and
`turns:turn.cloudflare.com:443?transport=tcp` (TLS over TCP port 443). The Worker removes the
port 53 entries that Cloudflare also returns, because Chrome and Firefox block port 53.

Without the `Origin` header the same request must return `HTTP 403`:

```sh
curl -i https://hitstay-turn.<your-subdomain>.workers.dev/ice
```

| Response | Meaning |
| --- | --- |
| `502` `TURN relay is not configured` | One or both secrets are missing or misspelled (step 4). |
| `502` `…returned HTTP 401` or `HTTP 403` | The Turn Token ID or API Token is wrong, or the key was deleted. |
| `403` even with the Origin header | The origin is not listed exactly in `ALLOWED_ORIGINS`. |
| `404` | The URL path is not `/ice`. |

### 6. Connect the game

Send Claude the Worker URL. The only app change is one line in
`hit-stay/js/net/ice-config.js`:

```js
export const ICE_ENDPOINT = 'https://hitstay-turn.<your-subdomain>.workers.dev/ice';
```

If you make the change yourself, also increase `VERSION` in `hit-stay/sw.js` by one so installed
copies refresh their cache, then commit and push. While `ICE_ENDPOINT` is empty or the Worker fails,
the game still tries direct connections, but phones that need a relay won't connect.

### 7. Optional: limits and cost

- **Cost.** Cloudflare's published price is the first 1,000 GB per month free, shared with the
  Realtime SFU, then $0.05 per GB. TURN carries traffic only when the phones can't connect
  directly, and a card game sends very little data. To be told about any charges, add a
  usage-based billing alert under **Notifications** in the account dashboard.
- **Abuse limit.** Anyone on an allowed origin can request credentials. To cap requests at 30 per
  minute per IP address, uncomment the `[[ratelimits]]` block in `wrangler.toml` and run
  `npx wrangler deploy`. This uses the command-line path (3B). The Worker works without it.
- **Logs.** `npx wrangler tail`, or **Logs** on the Worker's dashboard page. Errors show the
  upstream HTTP status but never the token.

## What the browser receives, and why the token stays private

The game requests `/ice`. The Worker calls
`POST https://rtc.live.cloudflare.com/v1/turn/keys/<TURN_KEY_ID>/credentials/generate-ice-servers`
with the API token and `{"ttl": TTL_SECONDS}`. It passes back only the resulting ICE server list:
a generated `username` and `credential` that stop working after `TTL_SECONDS`, which defaults to
12 hours and is clamped to 30 minutes through 48 hours. (The game renews a waiting host's
credentials every 10 minutes, so shorter lifetimes would leave it holding expired ones.) The API
token is read only inside Cloudflare. It is never in the page, the repository, or any response, so
a player who reads the credentials from their browser can use the relay only until those
credentials expire.

## Rotate or revoke

- **Revoke now:** delete the key under **Realtime → TURN Server**. No new credentials can be
  issued, and the Worker returns 502 until you set a new key. Credentials already issued may keep
  working until they expire (see "Not verified").
- **Rotate:** create a new key, update both secrets (step 4), and then delete the old key.
- **Leaked API token:** rotate, making sure you delete the old key. Its token belongs to that key
  and can't mint credentials once the key is gone.

## Not verified

These points come from secondary sources or are untested. Cloudflare's own documentation was not
reachable when this Worker was written.

- **Maximum lifetime:** 48 hours, the reason for the 172800-second clamp.
- **Expiry behaviour:** an active relayed call may be dropped when its credentials expire. With the
  12-hour default this matters only for a game left open longer than that.
- **Real API response:** the Worker was tested against the documented response format, not the
  real Cloudflare API, because there was no key to test with. Step 5 is the real check.
- **Revocation timing:** whether credentials already issued stop working immediately when their key
  is deleted.
- **Dashboard labels:** menu names may have changed since this guide was written.
