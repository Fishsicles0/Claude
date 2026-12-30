# Voice chat through a Cloudflare relay only

State (Dec 30, 2026): voice is off. The relay-only version is built and tested on this branch, and stays closed until all three are true:
`VOICE_OPEN` is "1" in worker/wrangler.jsonc, and the Worker secrets `TURN_KEY_ID` and `TURN_KEY_TOKEN` exist.
With any of them missing, or if the relay is down, the site refuses voice. There is no direct fallback.

## What John does (about 5 minutes)
1. Open https://dash.cloudflare.com and pick the account that has evadenetwork.com.
2. In the left menu open **Realtime**, then **TURN Server**, and create a key. Name it `evade-voice`.
3. Cloudflare shows a key ID and a secret. The secret is shown only once, so keep that tab open.
4. In a second tab open **Workers & Pages**, then **evade-network-site**, then **Settings**, then **Variables and Secrets**.
5. Add a secret named `TURN_KEY_ID` and paste the key ID. Add a second secret named `TURN_KEY_TOKEN` and paste the secret. Save (deploy).
6. Say "the relay key is in". Never paste the key or the secret in chat.

Cost: the first 1,000 GB a month are free, then Cloudflare charges per GB (https://developers.cloudflare.com/realtime/turn/faq/).

## What Claude does after that
1. Set `VOICE_OPEN` to "1", follow "Voice chat" in src/parked/README.md to bring the page and links back, deploy.
2. Test with two real browsers on the live site: the only connection type must be "relay".
3. Then `voice.enabled: true` on the Minecraft server and a restart.

## What changed
- Page: `iceTransportPolicy: 'relay'`, so the browser only ever uses the relay.
- Worker: hands out relay servers only, drops every non-relay address from the handshake, and blanks the sender's own address.
- Noise gate moved to its own file (assets/voice-gate.js). The site's security rules blocked it, so the mic could not start.
- Test: worker/test/voice-relay.test.mjs (needs miniflare 4 and node-turn, and a build with VOICE_ON = True in /tmp/vt/w).
