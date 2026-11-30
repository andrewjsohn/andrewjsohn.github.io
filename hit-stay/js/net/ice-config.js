// Where the app gets short-lived TURN relay credentials: the Cloudflare Worker in
// tools/turn-worker (see its README for setup). It keeps the long-lived Cloudflare TURN key
// server-side and hands browsers credentials that expire.
//
// Set this to the Worker's URL once it's deployed, e.g.
//   'https://hitstay-turn.<your-subdomain>.workers.dev/ice'
// While it's empty (or unreachable) phones still connect directly wherever their networks allow,
// without a relay.
export const ICE_ENDPOINT = '';
