# Evade Client: handoff

Evade Client is a free, server-safe QoL client (Fabric) for Minecraft Java 1.21.11. Work happens on the branch
`claude/evade-client-minecraft-yt571w`. **Pushing that branch starts a release**: the Release workflow
(`.github/workflows/release.yml`) builds, tests and checks it, signs `site/version.json`, and moves the `live` branch to
it. Cloudflare Workers Builds deploys `live` to evadeclient.com (the `site/` folder) and the worker (`worker/index.js`,
`wrangler.jsonc`). Until the owner sets the Cloudflare production branch to `live`, a push still deploys directly.

## Parts
| Path | What it is |
|---|---|
| `src/main` | The client mod: modules, HUD, GUI (`gui/`, `gui/kit/`, `gui/menu/`, `gui/title/`), cosmetics and replays. |
| `src/gametest` | The in-game test suite (Fabric client gametests). |
| `installer/` | Evade Launcher (Java Swing). |
| `clips/` | Evade Clips. |
| `clips-share/` | clips.evadeclient.com, deployed by hand with wrangler. |
| `site-src/` | The website source. `scripts/build-pages.py` and `scripts/build-site.sh` turn it into `site/`. |
| `worker/` | The API worker. |
| `docs/gui/` | GUI 3.0 design spec, review reports, status and screenshots. Read `docs/gui/README.md` first. |

## Build and test
- **Compile:** `./gradlew compileJava compileGametestJava`
- **Full in-game test** (about 25 min; 1240 PASS at 3.0.0):
  `flock /tmp/evade-gradle.lock xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest --no-daemon -q`
  - Results are in `build/run/clientGameTest/logs/latest.log`. Count `PASS:` and grep `FAILED:`.
  - Always run under the lock; parallel game runs break each other's timing checks.
  - Quick modes go in `JAVA_TOOL_OPTIONS=-Devade.<mode>=true`. The list is in `EvadeClientGameTest.runTest`:
    `menuv3only`, `titleonly`, `glasstest`, `capetest`, `hudcostonly`, `wp4tests`, `replaytest`, `perfonly`.
- **Other tests:**
  - `./gradlew :installer:test :clips:test`
  - `node worker/test/social.test.mjs`
  - `node worker/test/cosmetics.test.mjs`
  - `python3 scripts/cosmetics-qa.py` (must be 130 pass)
- **Cosmetics:** `scripts/build-cosmetics.py` regenerates every item, in about 25 min. Pets must pass the
  clearance, parts and Minecraft-style checks.

## Release flow
1. Bump the client version in three places: `gradle.properties` `mod_version`, `EvadeClient.VERSION`, and the
   top entry in `gui/title/WhatsNew.RELEASES`.
2. Bump the other versions:
   - Launcher: `installer/build.gradle` `version`, plus `StartupChecks.WHATS_NEW`.
   - Clips: `clips/build.gradle`.
   - For an x.y.0 release, set `site-src/new.json` `version` to it.
3. Add a changelog article at the top of `site-src/pages/changelog.html`. It gets the "Latest" pill; give the
   previous article a `data-pill`.
4. Run the full gametest and the other tests. All must pass.
5. Build the site with `flock /tmp/evade-gradle.lock bash scripts/build-site.sh`, then check every page on phone
   and desktop.
6. Run `python3 scripts/check-release.py` (every listed file matches its SHA-256, versions match the source).
   Commit, then `git fetch` and merge if needed, then push.
   - Watch the Release workflow on that commit. If it fails, nothing went live; fix and push again.
   - Never put `version.json.sig` in a commit by hand, and never edit `site/version.json` after signing.
7. Poll `https://evadeclient.com/version.json` until the new version shows.
8. Verify the sha256 of every file listed in `version.json`, using curl. Python's default user agent gets a 403.
   Once launchers carry a key, also check `https://evadeclient.com/version.json.sig` is there.
9. **Purge the Cloudflare cache for every host**, not only Clips. Stale edges once made launchers show
   "Up to date" on an old version.
   ```
   POST https://api.cloudflare.com/client/v4/zones/da99b6360249f8b994a5c064d74c7436/purge_cache
   {"hosts":["evadeclient.com","www.evadeclient.com","clips.evadeclient.com"]}
   ```
   The session's network proxy supplies the token.

## Release signing
- `site/version.json` lists every file the launcher installs, with its SHA-256. `version.json.sig` is an Ed25519
  signature over its exact bytes. Launchers check it once `ReleaseManifest.PUBLIC_KEYS` has keys.
- Two keys: the **release key** (private half only in the GitHub secret `EVADE_SIGNING_KEY`, used by the Release
  workflow) and the **recovery key** (private half kept offline by the owner, for replacing a lost or leaked release
  key).
- **Order matters.** Add public keys to `PUBLIC_KEYS` only after the Cloudflare production branch is `live` and the
  secret is set. A launcher with a key refuses an unsigned list; `check-release.py` refuses to publish one without a
  valid signature, so the workflow fails instead of bricking updates.
- The Evade Clips self-test fails in GitHub's CI on one caption-pixel check, so it isn't part of the release gate.

## Owner rules (binding)
- **Fairness:** no cheats or unfair advantages.
- **Banned features:** Nametags customisation, Anti-AFK, Breadcrumbs, PvP Info, auto-join, Discover/featured
  servers, Bedrock.
- **Target HUD** (owner's OK, 30 Dec 2026): off by default; name, armor and distance only; health only when the server
  shows it under names; hidden behind walls and when invisible. Never add health the client works out itself.
- **Microsoft sign-in** in the launcher is on since 31 Dec 2026 (Mojang approved the app, John tested it and said to turn
  it on). `"microsoftSignIn": true` in `site/version.json` is the switch; `scripts/build-site.sh` writes it too. Take it
  out of both to switch it off: Play then opens the Minecraft Launcher again. Never write that Evade is official or
  approved by Mojang.
- **Names and assets:**
  - Never name competitor clients anywhere user-facing.
  - No copying other clients' code, art or names.
  - No Mojang assets or mob likenesses (Creeper, Ender, etc.).
- **Credit and licences:** credit third-party mods; never bundle All-Rights-Reserved mods.
- **Shop and cosmetics:**
  - Only cosmetics are paid; Evade Shaders are free and capes are free.
  - No loot boxes or virtual currency; prices in USD.
  - No partner cosmetics, no duplicate cosmetics, and no bunny or "lgbtq-ish" items. Rainbow items may stay.
  - Add-ons only inside the launcher, never on the website.
- **Prices:**

  | Item | Price |
  |---|---|
  | Trails, kill effects, win effects | $2 |
  | Emotes | $2.50 |
  | Masks, item skins | $2.50 |
  | Hats | $1–4 |
  | Back items, auras | $4 |
  | Pets | $5–8 |
  | Wings | $6–11 |

  Rarities are Regular and Special (animated).
- **Seller and contact:** the seller is "Evade Client". Contact is privacy@evadeclient.com.
- **Glass naming:** the glass material is called "Evade Glass" in the product, never "Liquid Glass".
- **The GUI bar:** see `docs/gui/README.md`. 10/10 means zero flaws of any kind. Release after each round.

## Agent workflow that worked
- **Areas and ownership:** split the GUI into areas, each with clear file ownership:
  - kit / foundation: `gui/kit`, `util/Tokens`, `Theme`, `UiFont`, `Notifications`, `hud/`;
  - glass: `render/ui`, `ui_shape` shaders;
  - title;
  - hub (menu, wardrobe, emote wheel, mod browser, colour picker);
  - panels (`EvadePanelScreen`, `EvadeDialog`, other `gui/*Screen`, `replay/`);
  - launcher (`installer/`).
- **Builders:** one builder per area, working in parallel. They share the gametest lock, never commit, and
  report back with screenshots.
- **Reviews:** after each round, a fresh, independent critic scores every area from screenshots, against
  `DESIGN.md` and the zero-flaw bar. Its fix list feeds the next round.
- **Memory leak:** Fabric's `takeScreenshot` leaked images; it is fixed in `src/gametest/.../mixin/TestScreenshotCloseMixin`.
- **Sodium:** it replaces vanilla cuboid rendering, so per-face UV cubes use `CosmeticModel.FaceCuboid`.
  `CapeOrientationTest` guards this.
