# Evade Client handbook

Everything in one file: the handoff guide, GUI status, design spec, both design reviews and the cosmetics build rules.

## Contents
1. Handoff guide
2. GUI 3.0 status and open items
3. GUI design spec (Obsidian)
4. Design review 1
5. Design review 2
6. Cosmetics build rules

---

<!-- Part 1: HANDOFF.md -->

## Evade Client: handoff

Evade Client is a free, server-safe QoL client (Fabric) for Minecraft Java 1.21.11. Work happens on the branch
`claude/evade-client-minecraft-yt571w`. **Pushing that branch deploys evadeclient.com** (the `site/` folder) and
the Cloudflare worker (`worker/index.js`, `wrangler.jsonc`).

### Parts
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

### Build and test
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

### Release flow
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
6. Commit, then `git fetch` and merge if needed, then push.
7. Poll `https://evadeclient.com/version.json` until the new version shows.
8. Verify the sha256 of every file listed in `version.json`, using curl. Python's default user agent gets a 403.
9. **Purge the Cloudflare cache for every host**, not only Clips. Stale edges once made launchers show
   "Up to date" on an old version.
   ```
   POST https://api.cloudflare.com/client/v4/zones/da99b6360249f8b994a5c064d74c7436/purge_cache
   {"hosts":["evadeclient.com","www.evadeclient.com","clips.evadeclient.com"]}
   ```
   The session's network proxy supplies the token.

### Owner rules (binding)
- **Fairness:** no cheats or unfair advantages.
- **Banned features:** Nametags customisation, Anti-AFK, Breadcrumbs, TargetHUD, PvP Info, auto-join,
  Microsoft/Azure sign-in, Discover/featured servers, Bedrock.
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

### Agent workflow that worked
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

---

<!-- Part 2: docs/gui/README.md -->

## Evade GUI 3.0 ("Obsidian"): status and working docs

**Shipped:** Evade 3.1.0 / Launcher 2.9.0 / Clips 1.2.4 (30 Nov 2026), after builder round 7. Round 8 is committed locally only; review 7 scored it (about 9.1).

### Current look (December 2026 redesign)

This replaces the older notes below wherever they differ. The working rules for new screens are in
`src/main/java/net/evadeclient/gui/kit/README.md`.

- Surfaces: `#09090B` base, `#121215` cards, `#19191D` controls, `#FAFAFA` text and `#A1A1AA` secondary text. Evade red `#E11D2E` is the only accent, and it is used for
  switches that are on, sliders, the main button and focus. Selection is neutral.
- Themes: Obsidian Dark (default), Graphite, Slate, Midnight, Crimson, Ember, Forest, Mono, OLED, Clean Light, Frost, Blush
  and Classic. A theme is a 16-stop neutral ramp in `Tokens.neutrals` and an accent in `Theme.ownAccent`; Accent Color
  "Theme" (the default) uses that accent. The title screen, the pause menu and the HUD
  plates stay dark in every theme.
- Inter for text, JetBrains Mono for numbers. Springs and curves of 140 to 240 ms; Reduce Motion turns them off.
- The mod menu has a sidebar, search (Ctrl+F) and one page per mod. Clicking a card switches the mod; the gear or a right
  click opens its settings.
- The pause menu keeps the game's own screen and swaps each button for the Evade one (`gui/PauseMenu`), so buttons added
  by other mods still show up. "Evade Pause Menu" turns it off.
- HUD code can't use `UiShape`; it uses `Theme.round`, `Theme.disc` and `HudDraw`.
- `-Devade.suites=testHud,CosmeticsTest` runs only those parts of the in-game tests, and
  `-Devade.designonly=true -Devade.designpart=menu,hud,editor,wardrobe,screens` takes the design screenshots.

### Files
| File | What it is |
|---|---|
| `DESIGN.md` | The design spec: tokens, kit, per-screen designs and performance budgets. It ends with the owner's scoring bar. |
| `CRITIQUE.md` | Review 1 (overall about 6.6/10), including the "Glass and signature effects" research. |
| `CRITIQUE2.md` | Review 2 (overall about 7.8/10), with a fix list for every area. |
| `CRITIQUE3.md` | Review 3 of the 3.0.0 build (overall about 8.2/10), with a fix list for every area and a suggested order for round 4. |
| `CRITIQUE4.md` | Review 4 of the 3.0.1 build (overall about 8.7/10), with a fix list for every area and a suggested order for round 5. |
| `CRITIQUE5.md` | Review 5 of the 3.0.2 build (overall about 8.8/10), with two regressions to fix first and a suggested order for round 6. |
| `CRITIQUE6.md` | Review 6 of the 3.0.3 build (overall about 9.0/10), with one regression (Cards view text) and a suggested order for round 7. |
| `CRITIQUE7.md` | Review 7 of 3.1.0 plus round 8 (local, not shipped; overall about 9.1/10), with the centred title by the owner's request and a suggested order for round 9. |
| `COSMETICS-BUILD-RULES.md` | Rules for anyone building cosmetics. |
| `shots/` | Key screenshots: before/after for the title and menu, plus the 3.0 menu, settings, wardrobe, mod browser, glass emote wheel, launcher, and the cape fix. |

### Owner's bar
A 10/10 means a fresh reviewer finds no flaw of any kind, however small: no 1 px misalignment, no uneven spacing,
no faint banding and no inconsistent wording. The owner wants every area at 10, and a client release after each
round so progress can be seen in game.

### Scores so far
| Area | Review 1 | Review 2 | Review 3 (3.0.0) | Review 4 (3.0.1) | Review 5 (3.0.2) | Review 6 (3.0.3) | Review 7 (3.1.0 + round 8, local) |
|---|---|---|---|---|---|---|---|
| Title + loading screen | 7.0 | 8.5 | 9.0 | 9.0 | 9.0 | 9.0 | **9.0** |
| Mods list | 7.0 | 8.5 | 8.5 | 8.5 | 9.0 | 8.5 | **9.0** |
| Launcher | 7.0 | 8.5 | 9.0 | 9.0 | 9.0 | 9.0 | **9.0** |
| Settings | 7.0 | 8.0 | 8.5 | 9.0 | 9.0 | 9.0 | **9.0** |
| Emote wheel | 5.0 | 8.0 | 8.5 | 9.5 | 9.5 | 9.5 | **9.5** |
| Mod browser | 6.0 | 8.0 | 8.5 | 9.0 | 9.0 | 9.0 | **9.5** |
| Wardrobe | 6.5 | 7.5 | 8.0 | 9.0 | 9.0 | 9.0 | **9.0** |
| Colour picker | 6.5 | 7.5 | 8.0 | 8.5 | 8.5 | 9.0 | **9.0** |
| Panels and dialogs | 6.5 | 7.5 | 8.5 | 8.5 | 8.5 | 9.0 | **9.5** |
| Evade Glass | – | 7.5 | 8.0 | 8.0 | 8.0 | 8.5 | **8.5** |
| HUD editor | 5.5 | 6.5 | 7.0 | 8.0 | 8.5 | 9.0 | **9.0** |
| In-game HUD | – | 6.5 | 7.0 | 8.0 | 9.0 | 9.0 | **9.0** |
| **Overall** | ~6.6 | ~7.8 | ~8.2 | ~8.7 | ~8.8 | ~9.0 | **~9.1** |

### Next step
Round 9 (local, not pushed): the list in `CRITIQUE7.md` (section 4), starting with exact centring of the title group
the owner asked for, then Evade Glass Full. The title stays the centred 2.9 layout (owner's decision).

## Known open items going into review 3
- Panels at 854×480: SMALL text is tiny at 1 device px per design px, so the compact tier needs larger text
  roles. Crosshair Editor isn't on PanelFit yet.
- The responsive matrix in GuiKitTest only logs (172 findings): the hub menu at 854×480 GUI 1
  (listbar/list#bottom overlap) and the kit gallery (seg/segf, kc4/lr2). Fix these, then make it a hard check
  again.
- HudFlow: the shared columns and push-apart only run in windows narrower than 1920 px (an HUD cost budget
  trade-off). At 854×480 the right-hand column can't fit, so Watermark overlaps Keystrokes (it needs a
  sideways fallback). The HUD left column still needs the 2 dp gap and tabular digits.
- Toggles: the red on-track should be muted (red700) on rows, which needs a kit Toggle variant.
- Glass: Lite over pure white still reads as grey. Smudges of big text show through the frost in Full. The
  title uses glass only at Full effects (on software GL, Light keeps the frame gate). Untested on a real GPU and
  with an Iris pack.
- Title: there is still about 20% empty space under the cards at 1080p.
- Wardrobe: hat and mask cameras, and the stage crop, aren't retuned. Hovering a card swaps the stage model,
  which may feel busy.
- "… Color" setting names need a config migration before they can become "… Colour".
- Launcher: the crash card has some empty space. The Clips pages inside the launcher keep their old styling.
- The HUD cost budget (4000 µs with all 46 widgets on, software GL) is tight: 3.6 to 4.2 ms between runs.

---

<!-- Part 3: docs/gui/DESIGN.md -->

## Evade GUI 3.0: "Obsidian" design spec

Status: research and spec only. No code has been changed.
Scope: every Evade-owned screen, the toasts and the HUD chrome (Fabric 1.21.11).
Inputs: 1043 gametest screenshots in `build/run/clientGameTest/screenshots/` (about 40 distinct screens reviewed in detail), the GUI code (`gui/**`, `util/Theme`, `util/UiFont`, `gui/Motion`, `util/Icons`, `util/Notifications`, `hud/HudDraw`, `gui/title/**`, `cosmetics/WardrobeScreen`, `cosmetics/EmoteWheelScreen`) and outside research (sources at the end).

Rules that are not negotiable:
- Be original. Do not copy the layouts, art, names or signature motifs of any other Minecraft client (Lunar, Badlion, Feather, LabyMod, Essential and so on).
- The HUD must stay cheap. Menus may cost more, but only within the budgets in section 9.
- Every effect needs an off switch that falls back cleanly (Reduce Motion, Light Effects, Classic theme, a shader that fails to compile).

---

### 0. TL;DR: the 10 decisions

1. **One shape primitive, rendered as a signed distance field (SDF).** A new GUI pipeline, `evade:pipeline/ui_shape`, draws rounded rectangles, pills, rings, borders, gradients and soft shadows analytically: one quad per shape, a fragment shader and no corner textures. Corners stay perfectly crisp at GUI scale 1–6 and at 4K/8K, radii go past the current 8 px cap, and shadows become true Gaussians. The texture-based shape engine stays as the fallback (Classic theme, shader compile failure, the HUD when "Lite HUD" is on).
2. **Every gradient is dithered.** Gradients, glows and vignettes go through the same shader with ±0.5/255 interleaved-gradient-noise dither. This removes the 8-bit banding visible today in the splash glow, the title vignette and the menu scrim. This is what gives the "10-bit/HDR" feel inside an 8-bit sRGB swapchain.
3. **Light model: one key light, top-left at 100°.** Every raised surface gets: a 1 device-pixel specular top rim (white at 6–14% alpha), a faint inner bottom shade, a tight contact shadow and a wide ambient shadow. Elevation is shown by these cues, not by brighter fills.
4. **Red is light, not paint.** Evade red becomes an emissive accent: edge lights, glows (additive), focus rings, the single primary call to action (CTA) per view and small indicators. Large red fills are removed everywhere except the one primary CTA. Red *text* moves to `red-400 #FF5566` (5.7:1 on cards). Today's `#E11D2E` text is 3.8:1 and fails WCAG AA.
5. **Cool "Obsidian" neutrals.** A 15-step neutral ramp tinted slightly toward blue (hue about 228°, low chroma) replaces today's flat greys. It reads deeper and more "display-like" next to the warm red.
6. **One component kit** (`gui/kit/*`) used by every screen: Button, IconButton, Toggle, Slider, Segmented, Dropdown, KeyChip, Search, Tabs, Sidebar, Card, ListRow, Tooltip, Toast, Modal, Scrollbar, ColorPicker, Progress, Badge, EmptyState. Today each screen re-implements these (EvadeMenu alone is 3843 lines), and vanilla grey-stone `ButtonWidget`s and pixel-font tooltips leak into Evade screens.
7. **Smooth font everywhere, with new roles.** Tooltips, toasts, the HUD editor, dialogs and text fields switch to Inter. Add a Display role (Inter Display Bold), tabular numerals and a minimum effective size so text never collapses at GUI scale 1. Today's 6 px Inter at oversample 1 loses its spaces ("QuitGame", "Readthechangelog" in the 1080p gui1 shot).
8. **Resolution-independent layout ("design units").** Use EvadeMenu's fit-to-screen idea for *every* Evade screen, including the title screen. The layout is designed in about 960×540 design px and drawn at the largest whole number of device px per design px. At 1080p with GUI scale 1 the title is no longer a postage stamp in the middle of a black field.
9. **Depth without heaviness.** Layered parallax (3 planes) and a subtle cursor-follow *light* (the specular highlight moves with the cursor). Cards get a ≤1.2° pseudo-tilt using an affine shear and scale. True perspective is used only where 3D already exists (wardrobe and emote preview models).
10. **Motion tokens and springs.** A small fixed vocabulary: 4 durations, 3 curves and 3 springs. Use a curve for system transitions and a spring for anything the cursor drives. Stagger lists, and reduce every animation to a ≤120 ms opacity crossfade under Reduce Motion.

---

### 1. Audit: what is wrong today

#### 1.1 Cross-cutting weaknesses

| # | Weakness | Evidence |
|---|---|---|
| X1 | **Mixed type systems.** Inter is used in the menu, the Minecraft pixel font in toasts, tooltips, the HUD editor, the vanilla text fields, the vanilla buttons and the HUD. A single screen shows both. | Title tooltip "Play your worlds…" (0007, 0009, 0016); toasts in every shot (0060, 0065, 0092); Players dialog search field and buttons (0096); Shader Packs / Benchmark footers (0049, 0114); HUD editor help, toolbar and Add Widget list (0070, 0071). |
| X2 | **Vanilla widgets leak into Evade screens.** Grey stone buttons with pixel text sit under smooth dark panels. | 0049 Apply/Open Folder/Get More/Done; 0096 Page/Done; 0114 Copy code/Run again/Done. |
| X3 | **Tooltips cover what they describe.** The vanilla tooltip renders *over* the Multiplayer button, at every resolution. | 0007, 0009, 0015, 0016. |
| X4 | **Red overused as a fill and as text.** Red appears as selected nav fill, segmented "All", Add, Join, Load ×6, Next, Copy, CTA, toast text, ArrayList text, chip outlines and the row left bar. Hierarchy collapses ("everything is important"). `#E11D2E` text on `#15171D` is 3.77:1 (fails AA). | 0041 (six red "Load" buttons), 0095, 0271, 0262, toasts. |
| X5 | **Flat, uniform elevation.** Window, card, row and input are all within about 6 L* of each other, with the same 1 px grey border. Nothing floats, there is no light direction and no specular. It reads as a "dark admin panel", not a game. | 0271, 0273, 0041, 0040. |
| X6 | **Corner radii too small and capped.** Radii are 2/3/5 px. Textures stop at r8 and are sampled at 4 texels per GUI px, so at GUI scale 5–6 (4K) corners are magnified by 1.25–1.5× and go soft. | `Theme.R*`, `shape/disc_r1..8`. |
| X7 | **Banding.** The radial accent glows (splash, title logo), the full-screen vignette and the scrim `fillGradient` are 8-bit with no dither. Visible stepping in 0003 and 0001 around the glow and in the dark corners. | `TitleArt.glow`, `TitleArt.vignette`, `EvadeMenu.renderBackground`. |
| X8 | **Low density control and wasted space.** List rows are 50 px tall with a single line of grey text, and descriptions run to 1100 px line lengths. Empty windows have big dead areas (Setup step 2: about 70% blank; Material List; Shader Packs; Players). | 0271, 0066, 0040, 0049, 0096. |
| X9 | **No iconography in content.** Icons exist only in the sidebar. Modules, settings groups, wizard styles, schematics, friends and toasts have no glyph, so there is no visual anchor for scanning. Cards show the same "eye · VISUALS" tag 15 times. | 0277, 0065, 0041. |
| X10 | **Inconsistent window chrome.** Each panel has a different header: `‹ Back` pill plus title (panels), title only (dialogs), round back icon (Mod Browser), no header (gallery). Close X appears on some only. Footers differ. | 0041 vs 0262 vs 0049 vs 0092. |
| X11 | **Motion is present but generic.** Window fade/scale, page slide and hover springs exist (good foundation), but there is no list stagger, no press feedback on rows, no shared-element continuity (card → settings page), toasts slide in linearly, and nothing has spatial "weight". | Motion.java, EvadeMenu.windowState. |
| X12 | **Toasts are dated.** Pixel font, red body text, a hard 2 px left bar, stacking of five identical cards with no grouping or dedupe ("Server rules ×3"), and they overlap the gallery's Close button. | 0092, 0060, 0095. |
| X13 | **Text-collapse bug at GUI scale 1.** Inter at 6–7 pt with oversample 1 rounds the space advance to about 0–1 px: "QuitGame", "Readthechangelog", "Continueplaying". | 0007, 0012, 0015. |
| X14 | **Focus visibility.** The keyboard focus ring exists on the title buttons only. Menu rows, settings and panels show no focus at all, so controller and keyboard users get lost. | 0006 vs everything else. |
| X15 | **Two red accents fight.** The selected-row red left bar *and* the red outline *and* the red toggle all appear on one row (BetterTooltips row, 0271). | 0271, 0277. |

#### 1.2 Per-screen findings

**Title screen** (0000, 0007–0019, 0016)
- Hierarchy is good: logo, then a primary pair, then a 2×2 secondary grid. Problems:
  - Both Singleplayer and Multiplayer are full red. Two equal primaries means there is no primary.
  - The glossy top-half highlight on red buttons looks like 2012 "aqua", not 8K.
- At 1920×1080 GUI 1 the whole UI occupies about 13% of the screen with micro text (X13). At GUI 3 the side cards fill the space but are top-heavy, with misaligned baselines (left cards start at y≈312, right at 252).
- The "Your Look" card's model floats with a red smear under it (a ground glow that reads as a smudge). "Nothing equipped yet" wraps badly at GUI 3.
- The panorama is dark and murky. The heavy veil plus vignette plus blur leaves mostly black; embers are almost invisible. The world never "glows".
- The bottom bar icon buttons (globe/access/hanger) have no labels or tooltips. Copyright text uses the same weight as the version text.
- The toast in the top-right corner is in pixel font (X12).

**Splash / loading** (0001–0005)
- The strongest screen. Glow banding (X7) and the grid are slightly too visible.
- The progress line is a 1 px hairline with a "comet" head, which is good, but there is no percentage or step text. The handoff to the title is a crossfade with the title buttons drawn under a red dim (0001 shows both at once, muddy).

**Evade Menu: mods list / cards / compact** (0271, 1031, 0277, 0278–0281)
- Window: a 780×470 box with a square-ish r5 corner and a 1 px border. Sidebar plus content is a solid layout. Issues:
  - The selected nav item is drawn as a red outline box (heavy).
  - Section headers GAMEPLAY / INTERFACE / GENERAL use 3-space tracking, so they look spaced-out rather than tracked.
  - Counts float in grey pills.
- List rows: 50 px each, about 7 rows per viewport for 118 modules, the description spans the full width, and the gear plus toggle are pushed far right (a Fitts problem on wide screens). Enabled rows double-encode red (X15).
- Cards: the category tag repeats the page name on every card ("VISUALS" on a page that *is* Visuals). The toggle sits bottom-left with the gear bottom-right, so a 260 px gap between two related controls. Descriptions ellipsize after about 45 chars.
- Search field: the hint "Ctrl+F · searches every mod and setting" is good, but the field is 1100 px long for a 10–20 char query.
- Footer hint "Click: toggle · Right-click / gear…" looks like debug text.
- Themes: Classic (0280) is literally green-tinted grey with square everything. It reads as a broken skin, not "classic". OLED and Midnight differ only in fill hex.

**Evade Menu: settings page** (0273, 0072)
- 45 px rows, every setting the same weight, no grouping. "Toggle Key / Key Mode / Zoom Key / Mode" are all key-related but sit far from each other.
- Value text sits left of the slider, but its column jumps (4.00 vs 50 vs 15).
- Slider: 2 px track, 8 px knob, no tick marks, no value bubble on drag.
- Cycler `‹ Hold ›` uses tiny red chevrons with no dropdown affordance.
- The key-mode segmented "Toggle | Hold" plus modifier chips "Ctrl Shift Alt" look identical to each other, so states are unclear.
- The page title "Zoom" plus master toggle sits at the far right edge, 1100 px from the title.
- Color picker popover (0072): solid and functional, but the SV square has no inner shadow, hue/alpha strips are 10 px with tiny caret handles, the "Recent" empty state is plain text, and the swatch row duplicates the inline swatches behind it.

**HUD editor** (0274, 0070, 0071)
- Pixel font everywhere. A two-line help ribbon (≈1700 px wide) overlaps chat, and a two-row toolbar of vanilla-ish buttons sits in the middle-bottom over the hotbar area.
- Selection is a red 1 px rectangle with no handles, no size readout and no snapping guides except the crosshair lines.
- The Add Widget list is a vanilla-style black box with pixel text, no search, no categories and no previews.
- The HUD itself (0270): the ArrayList draws red pixel text on per-line black slabs, a dated look. Panels have an accent top edge that is barely visible. Smooth font is off by default for the HUD.

**Wardrobe** (0259)
- Good bones: a big 3D preview, category chips, a grid of item cards and outfits.
- Category chips wrap to 2 lines (Item Skin orphaned).
- Cards are 206×180 with tiny 64 px models and a large empty frame. Rarity is a 2 px top line in grey/gold only.
- Status lines "Special · Free · click to w…" are truncated and green (a 4th colour semantic).
- The preview pane has no floor, light or backdrop: just a dark box with "Drag to turn". The outfits row is plain number boxes. Pagination is `‹ 1/5 ›` in the bottom-right corner. The Colour swatch floats.

**Emote wheel** (0258)
- A pale grey translucent disc over a blurred world. The emote thumbnails are tiny (≈80 px) inside grey circles with no hover segment, no labels, no key numbers and no selection wedge. "Pick an emote" sits behind the player model.
- Low contrast (grey on a blurred sky), no depth, and no sense of radial direction.

**Mod browser** (0262, 0052–0054)
- Two segmented controls (type, and Browse/Installed) plus sort segmented plus category chips row: four rows of chrome before content.
- The chip row is clipped at "Food" with no scroll affordance.
- Rows: the 64 px icon is good, but there is no install button visible (the row presumably opens a detail view) and the download count is right-aligned far from the name. The red scrollbar is heavier than content.
- The orange warning footer is a permanent nag in body size.

**Setup wizard** (0065–0067)
- No progress visualisation ("Step 1 of 3" text only). Style cards are text-only with no icons or illustration and no selected state visible.
- Back plus Skip plus Next all compete in the header. Step 2 is one button floating in an empty void.

**Friends / party** (0095)
- 4 outline buttons per row (Join, Message, Block, Remove): destructive actions at equal weight.
- No skin heads. The presence dot is the only colour. "PARTY" badge in red.
- Five tabs (Friends/Requests/Party/Chat/Settings) inside a segmented control that is too long. The add field is 970 px wide with a red Add button.
- The account footer in the sidebar becomes a red box when there are notifications (alarm-like).

**Schematics browser / material list** (0041, 0040)
- Seven red "Load" buttons in a column (X4). The loaded schematic expands into a row of seven equal outline buttons ("Place here, Rotate, Mirror, Layers: All, Verifier: On, Materials, Unload"), with no grouping of transform vs view vs file.
- Material list: a decent table, but numbers are not tabular-aligned (proportional digits), there is no progress bar per row and no total progress. The "YOU HAVE" column uses red/amber/green numbers without icons (colour-only meaning, an accessibility issue).
- A vanilla recipe toast overlaps the window corner.

**Notifications / toasts** (everywhere): see X12. Also: the Evade toast and the vanilla toast use different shapes in the same corner (0041).

**Smaller panels** (Keybinds 0060, Shader Packs 0049, Benchmark 0114, Players 0096, Gallery 0092)
- Keybinds: 37 identical "None" chips, the conflict count appears only in the subtitle, and there are no category icons.
- Shader Packs, Players and Benchmark: vanilla footers, and big empty bodies with no empty-state art.
- Benchmark: the big numbers are good, but they should be the hero (display font, tabular). The red "23" is the only accent and suggests "bad".
- Gallery: chrome floats over the image with no scrim, and toasts pile up over the top-right Close.

#### 1.3 Technical constraints discovered (1.21.11)

- GUI drawing is *deferred*: `DrawContext` records `GuiRenderState` elements and `GuiRenderer` batches them by pipeline and texture at the end of the frame. Custom geometry is possible through `ctx.state.addSimpleElement(SimpleGuiElementRenderState)` with any `RenderPipeline`. This is already done in `MapDraw`, `MinimapHud` and `Crosshair`. Custom shaders are already shipped (`Upscaler`, `SoftParticle`), including the "compile failed, fall back" pattern.
- `DrawContext.applyBlur()` is **once per frame** (it throws `IllegalStateException: Can only blur once per frame`). It blurs everything submitted before it. So: one full-screen frosted backdrop per frame, and **no per-panel or regional blur** without our own post pass. The spec designs "glass" around that limit (section 4.4).
- Special GUI elements (`SpecialGuiElementRenderer`, already used by `WardrobePreview` and `TeaserFigure`) render 3D into an offscreen texture, so true perspective is possible for models only.
- The swapchain is 8-bit sRGB with no HDR output, so "HDR" has to be perceptual: dither, luminance range, additive emissive glows and no clipping.
- TTF fonts: `ttf` providers with `size`, `oversample` and `shift` only. There are no OpenType features (no `tnum`) and no hinting control. The current scheme (one JSON per role per GUI scale) is correct and stays.
- The `Theme.fade` group-opacity convention is good and stays: every kit component must honour it.

---

### 2. Design principles

1. **Light defines depth.** Surfaces are lit from one direction. A raised surface catches a rim highlight and casts a soft shadow; a sunken one (inputs, tracks) has an inner shade. Never use a border just to separate.
2. **One hero per view.** Exactly one primary action, one title and one focal visual. Everything else is quieter.
3. **Red is energy.** Use it for state (on, selected, focused, live), for the single CTA and for glow. Never for body text and never for more than about 8% of the pixels on a screen.
4. **Crisp at any scale.** Everything is vector or SDF or a mip-chained texture, laid out in design units and snapped to device pixels. Test at GUI scale 1, 2, 3, 4 and 6, at 854×480 and at 3840×2160.
5. **Calm, then responsive.** At rest, nothing moves except the ambient background. Under the cursor, everything answers within 1 frame (hover) and settles within 150–250 ms.
6. **Dense where it is a tool, airy where it is a showcase.** Settings and keybinds are compact; the title, wardrobe and wizard breathe.
7. **Accessible by default.** Text ≥ 4.5:1, UI controls ≥ 3:1, colour never the only signal, every action reachable by keyboard with a visible focus ring, and Reduce Motion respected everywhere.
8. **Original.** Evade's motifs are the forward-slanted "E" stroke (a 12° italic slant), the speed lines and the ember. Use the slant as a recurring shape: tab indicators, progress heads, section dividers and the CTA chevron. Do not use the hexagons, rounded-square avatars or sidebar-plus-module-grid visual signatures of other clients.

---

### 3. Tokens

Tokens live in a new `util/Tokens.java` (constants plus per-theme tables). `Theme` keeps its public fields as aliases so the existing code keeps compiling while screens migrate.

#### 3.1 Colour: neutrals "Obsidian" (Modern theme)

Slightly cool (hue ≈ 228°, chroma 2–6%). Hex values are sRGB.

| Token | Hex | Use |
|---|---|---|
| `n0` | `#040507` | true background, scrim base |
| `n25` | `#07080B` | window back (OLED: `#000000`) |
| `n50` | `#0B0C10` | sidebar |
| `n100` | `#0E1015` | window body (e1) |
| `n150` | `#121419` | sunken input, track |
| `n200` | `#15171D` | card (e2) |
| `n250` | `#1B1E25` | card hover, raised (e3) |
| `n300` | `#20232B` | popover (e4) |
| `n350` | `#262A33` | modal, tooltip (e5) |
| `n400` | `#2E323B` | border strong / divider on e3+ |
| `n500` | `#444955` | disabled text, idle track fill |
| `n600` | `#636976` | placeholder (3.3:1, not for content) |
| `n700` | `#8C919C` | tertiary text (5.7:1 on e2) |
| `n800` | `#B4B8C1` | secondary text (9.0:1 on e2) |
| `n900` | `#DADDE3` | strong secondary |
| `n950` | `#F4F5F7` | primary text (16.4:1 on e2) |
| `white` | `#FFFFFF` | only for the specular rim and on-accent text |

Midnight theme: the same structure with hue 222° and chroma ×2 (`n100 #0D1220`, `n200 #141B2C`…). OLED: n0–n100 are `#000000`; cards start at `#0A0A0C`. Classic (vanilla homage): use the *real* vanilla palette (`#C6C6C6` light chrome, `#373737` dark slots, `#8B8B8B` mid, a 2 px bevel with white top-left and `#555555` bottom-right, and the pixel font). It becomes a faithful bevel skin, not "grey modern with square corners".

#### 3.2 Colour: Evade red ramp (accent "Red")

| Token | Hex | Use |
|---|---|---|
| `red50` | `#FFF1F2` | |
| `red100` | `#FFE0E3` | text on deep red |
| `red200` | `#FFC2C8` | |
| `red300` | `#FF8F9A` | hover text on dark, glow core tint |
| `red400` | `#FF5566` | **accent text and icons on dark** (5.75:1 on e2) |
| `red500` | `#F42A3D` | hover fill of the primary, bright edge light |
| `red600` | `#E11D2E` | **brand core**: CTA fill, toggle on, logo |
| `red700` | `#B8142A` | CTA pressed, selected tint base |
| `red800` | `#8C0F22` | gradient bottom of the CTA |
| `red900` | `#5C0A17` | tinted surfaces (mix 8–14% over e2) |
| `red950` | `#33050D` | glow outer falloff |

White on `red600` is 4.75:1 (AA). The other 7 accents (Blue, Purple, Pink, Orange, Gold, Green, Cyan) are generated by the same ramp function: keep hue, map L* to these 11 stops (fixed L*: 97, 93, 85, 72, 62, 55, 49, 41, 33, 22, 13) and clamp chroma to the sRGB gamut. `ON_ACCENT` is computed from `relLum(accent600)` as today.

Derived accent tokens:
- `accentSurface = mix(e2, red900, 0.35)`: the selected-row fill.
- `accentEdge = red500 @ 0.85`.
- `accentGlow = red600` (drawn additive, see 4.5).
- `focusRing = red400 @ 1.0`, outer `red600 @ 0.35`.

#### 3.3 Colour: status and semantic

| Token | Hex | Pairs with |
|---|---|---|
| `ok` | `#34D399` | icon ✓ |
| `warn` | `#FBBF24` | icon ⚠ |
| `danger` | `#F43F5E` | icon ⨯ (kept distinct from the brand red by its pink shift) |
| `info` | `#60A5FA` | icon i |
| `rarity.common` | `#8C919C` | |
| `rarity.rare` | `#4F9DFF` | |
| `rarity.epic` | `#A970FF` | |
| `rarity.legendary` | `#F5B83D` | |
| `rarity.special` | red ramp | |

Status is always icon plus colour (fixes the Material List red/amber/green digits).

#### 3.4 Elevation layers

Each level is a fill plus a rim plus shadows. Shadows are given as `y-offset / blur σ / alpha`, in design px.

| Level | Fill | Rim (top 1 dpx) | Border (all) | Contact shadow | Ambient shadow | Use |
|---|---|---|---|---|---|---|---|
| e0 scrim | gradient `n0@0.55 → n0@0.78` plus 6% accent tint at the bottom, dithered | none | none | none | none | behind windows |
| e1 window | `n100 @ 0.90` (glass) | white @ 0.10 | `white @ 0.06` | 2 / 3 / 0.45 | 24 / 32 / 0.55 | menu window, panel window |
| e2 card | `n200` | white @ 0.06 | `white @ 0.05` | 1 / 1.5 / 0.35 | 6 / 10 / 0.30 | cards, rows (rows: no ambient) |
| e3 raised | `n250` | white @ 0.09 | `white @ 0.08` | 2 / 2 / 0.40 | 10 / 16 / 0.35 | hovered card, dropdown trigger |
| e4 popover | `n300 @ 0.96` | white @ 0.12 | `white @ 0.09` | 3 / 4 / 0.45 | 18 / 28 / 0.50 | dropdown, color picker, context menu |
| e5 modal | `n350 @ 0.97` | white @ 0.14 | `white @ 0.10` | 4 / 6 / 0.50 | 32 / 48 / 0.60 | modal, tooltip (tooltip: no ambient) |
| sunken | `n150` | none | `white @ 0.04` | inner-top shade `n0 @ 0.5`, 2 px | none | inputs, slider tracks, toggle tracks |

Borders are drawn as an SDF ring of 1 *device* px (not GUI px), so they stay hairline-thin at 4K.

#### 3.5 Glass and blur levels

There is one real blur per frame (vanilla `applyBlur`, radius set from Menu Blur), so "glass" means *blurred world, then translucent tinted panel, then grain, then rim*.

| Level | Backdrop | Panel alpha | Grain | Use |
|---|---|---|---|---|---|---|---|
| `glass.none` | world as-is | 1.0 | none | Blur off, Light Effects, Classic |
| `glass.soft` | blur radius 4 | 0.86 | 1.5% | in-game menus over the world |
| `glass.deep` | blur radius 8 | 0.78 | 2% | title side cards over the panorama |
| `glass.hud` | no blur (HUD!) | style opacity | none | HUD panels |

Grain is a 64×64 tiling blue-noise texture (`textures/gui/noise_64.png`, LINEAR off, repeat) drawn at 2% *inside* the shape shader (one texture sample), offset per panel so tiles don't align. It breaks up flat translucent fills and kills residual banding.

#### 3.6 Gradients

All gradients go through the shape shader and are dithered.
- `grad.cta`: top `red500`, bottom `red700`. Plus an inner top sheen: a linear white @ 0.18 → 0 over the top 45%, ending in a soft edge (not the current hard half-split).
- `grad.ctaHover`: top `#FF3D50`, bottom `red600`.
- `grad.window`: `n100 → n50` top to bottom (very subtle, 3 L*).
- `grad.accentSurface`: left `mix(e2, red900, .45)` to right `e2` (selected nav and selected row: light enters from the left edge).
- `grad.scrim`: radial from the window centre, `n0 @ 0.50` centre to `n0 @ 0.82` edge, plus a linear 6% accent tint at the bottom.
- `grad.emissive`: radial `red600 @ a` core, `red950 @ 0` edge, *additive*.

#### 3.7 Glow

Glows are additive (BlendFunction `ADDITIVE`, src·α + dst) radial SDF falloffs, with a Gaussian profile, not linear.
- `glow.focus`: σ 3, red600 @ 0.55 around the focus ring.
- `glow.cta`: σ 10, offset y 4, red600 @ 0.35 (CTA hover, × hover spring).
- `glow.on`: σ 4, red600 @ 0.30 under an "on" toggle knob.
- `glow.logo`: σ 0.35 × logo width, red600 @ 0.28 (breathing ± 0.04, 7 s).
- `glow.ember`: the splash/title ember sprites, already additive.

Cap: at most 6 glows on screen in menus and 0 in the HUD.

#### 3.8 Radii (design px)

| Token | Value | Use |
|---|---|---|
| `r.xs` | 3 | chips, badges, key chips |
| `r.sm` | 5 | buttons, inputs, list rows, toggles (pill = h/2) |
| `r.md` | 8 | cards, popovers |
| `r.lg` | 12 | windows, modals, title side cards |
| `r.xl` | 18 | wardrobe stage, emote wheel inner plate |
| `r.pill` | h/2 | segmented, tags, toggles |

Nested rule: inner radius = outer radius − inset (a card at 8 inside a window padding of 6 means content corners of 2–3). Classic theme: all radii 0.

#### 3.9 Spacing scale (design px)

`s0 0 · s1 2 · s2 4 · s3 6 · s4 8 · s5 12 · s6 16 · s7 20 · s8 24 · s9 32 · s10 40 · s11 56 · s12 72`

- Window padding: s6 (16). Sidebar padding: s5 (12).
- Card padding: s5 (12). Row padding: s4 horizontal, s3 vertical.
- Gap between controls in a row: s3. Between stacked rows: s1 (2) for lists, s3 (6) for cards.
- Section gap: s8 (24) with the section header taking 20.
- Hit targets ≥ 20 design px tall (≈ 40 device px at 2×). Primary buttons are 28 tall, and title CTAs 36.

#### 3.10 Typography (smooth font = Inter 4.x, OFL)

Fonts are added to `assets/evade/font/`: keep `inter-medium.ttf` and `inter-semibold.ttf`, add `inter-display-bold.ttf` (Inter Display Bold, optical size for large text). Optionally add `inter-regular.ttf` for long body text. All are OFL; bundle the licence file.

| Role | Face | Size (design px) | Line height | Tracking | Use |
|---|---|---|---|---|---|---|---|
| `DISPLAY` | Display Bold | 28 | 32 | −0.5 | title hero, benchmark numbers, wizard step titles |
| `HEADLINE` *(new)* | Display Bold | 18 | 22 | −0.2 | window titles, modal titles |
| `TITLE` | SemiBold | 13 | 16 | 0 | page titles (keep) |
| `STRONG` | SemiBold | 9.5 | 12 | 0 | row names, button labels |
| `BODY` | Medium | 9 | 12 | 0 | regular text |
| `LABEL` | Medium | 8 | 11 | +0.1 | secondary lines |
| `SMALL` | Medium | 7.5 | 10 | +0.15 | descriptions, hints |
| `TINY` | SemiBold | 7 (min) | 9 | +0.3 | key chips, badges (never below 7; see X13) |
| `CAPS` | SemiBold | 7 | 9 | +0.9 (not 3 px) | section headers, upper case |
| `CAPS_SM` | SemiBold | 6.5 | 8 | +1.0 | logo tagline only |
| `MONO_NUM` *(new)* | SemiBold, digits laid out tabular | as host role | | | counters, coordinates, tables |

Rules:
- **Minimum device size.** When `size × devicePx < 9`, bump to the next role up or force oversample ≥ 2 and render at that size scaled down by `1/oversample` through the matrix. Also add an explicit `"space"` advance in the font JSON (Inter's 0.28 em, never below 2 device px) using a `space` provider, or measure and draw words with a manual space advance in `UiFont` (fixes X13).
- **Tabular digits.** `UiFont.drawTabular` places each digit in a cell the width of the widest digit ("0") with the glyph centred. Use it for every changing number (FPS, counters, coordinates, timers, the table columns in Material List and Benchmark) so values stop jittering.
- **Optical vertical centring.** Every role stores `capHeight` and `baselineShift`, and kit components centre on cap height, not on line box. Inter's cap height is 0.727 em.
- **Text shadows** are off for all smooth text in menus. In the HUD a 1 dpx shadow at 35% (not vanilla's 100% offset shadow) is the "Soft Shadow" option.
- **Measure:** body lines max 72 characters; descriptions max 2 lines then ellipsis, with full text in the tooltip.

#### 3.11 Icon grid

- A 24-unit grid, a 20-unit live area, a 1.75-unit stroke (2 at ≤12 px), round caps and joins, and corner radius 2 on the grid. This is consistent with the existing nav icons.
- Sizes used: 12, 14, 16, 20, 24 (design px). Shipped as a mip chain at **24 / 48 / 96 / 192** px (add 192: a 24 px icon at GUI 6 needs 144 device px, and today it is magnified from 96).
- Better: ship one **MSDF atlas** (`textures/gui/icons_msdf.png`, 64 px cells, range 4) and draw icons through the shape shader in "msdf" mode, so they are perfectly crisp at any size from one texture. Generate it offline with msdfgen from the SVG sources (put the sources under `assets/evade/icons-src/*.svg`, excluded from the jar).
- New icons needed: one per module category plus about 40 module glyphs (fog, eye-off, tooltip, camera, blur, map pin, map, sun, droplet, sparkle, layers, clock, shield, sword, keyboard, mouse, crosshair, compass, gauge, palette, film, users, user-plus, message, ban, trash, rotate, mirror, layers, box, list, copy, folder, refresh, download, check, x, warning, info, chevrons, drag-handle, lock, eye, grid, align ×6, undo, redo, plus, search, filter, sort, star, hanger, emote, sparkles, trophy and controller).
- Colour: icons inherit the text role colour, and are accent (`red400`) only when the control is "on" or selected.

---

### 4. Rendering techniques ("8K / HDR feel")

#### 4.1 The SDF shape pipeline (core of WP1)

Add `render/ui/UiShape.java`, `render/ui/UiShapePipeline.java` and the shaders `assets/evade/shaders/core/ui_shape.vsh` and `ui_shape.fsh`.

- **Submission:** `UiShape.rect(ctx, x1, y1, x2, y2, Spec spec)` → `ctx.state.addSimpleElement(new ShapeElement(...))`. This is the same mechanism as `MapDraw.Quad`, with the pose snapshot, scissor and bounds taken the same way. The quad is expanded by the shadow/glow reach.
- **Per-shape parameters**, packed in vertex attributes so shapes still batch (no per-draw uniforms):
  - `Position` (the quad corner, in GUI coordinates).
  - `UV0` = local position in *device px* relative to the rect centre.
  - `Color` = fill colour A (premultiplied in the shader).
  - `UV1` = (halfW, halfH) in device px. Integer, short, enough for 32767.
  - `UV2` = (radius device px × 4, flags: border width, shadow σ, mode bits).
  - `Normal` (3 bytes) for gradient angle and the dither seed.

  Two options for the format:
  - *Preferred:* register a custom `VertexFormat` (`EVADE_SHAPE`: POSITION, COLOR, UV0, UV1, UV2, plus a second COLOR for gradient B / border colour) using `VertexFormatElement.register(...)` (present since 1.21.5).
  - *Fallback:* reuse `VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL` and repurpose OVERLAY, LIGHT and NORMAL.

  The builder must check this against the decompiled 1.21.11 `GuiRenderer` (it builds one buffer per pipeline vertex format) in a 1-hour spike before anything else.
- **Fragment (per pixel):**
  ```
  d   = sdRoundBox(p, halfSize, radius)                    // per-corner radii via quadrant select
  aa  = 0.5 (fixed device px; we know scale, avoid fwidth corner artefacts)
  fillA   = clamp(0.5 - d, 0, 1)
  borderA = clamp(0.5 - abs(d + bw*0.5) + bw*0.5, 0,1)      // inside ring of bw device px
  shadowA = 0.5 * erfc((d - offsetY_term) / (sigma*1.4142))  // analytic Gaussian, erf approx (Abramowitz-Stegun 7.1.26)
  rim     = smoothstep(1.5,0.0, d + halfH*2 - ...)  // top 1 dpx specular band, masked by fillA and by normal.y<0
  col     = mix(colorA, colorB, gradientT(p, angle)) // linear or radial
  col    += (ign(gl_FragCoord.xy + seed) - 0.5) / 255.0  // dither, before 8-bit write
  ```
  Modes (2 bits): FILL (with optional border, rim and gradient), SHADOW (outside-only Gaussian with knockout, so it can sit under translucent panels: today's "knockout" semantics), GLOW (additive pipeline variant), MSDF_ICON (median of 3 channels).
- **Pipelines:** `ui_shape` (BlendFunction.TRANSLUCENT, premultiplied), `ui_shape_add` (ADDITIVE for glows), and later `ui_shape_msdf`. They are built like `Upscaler.evade(...)`. If compilation fails once, set `broken = true` and every call falls back to the current `Theme` texture engine (keep it unchanged as `LegacyShapes`).
- **Cost:** one quad (2 triangles) per shape versus 7–16 quads today, and the fragment cost is ≈ 40 ALU. A full EvadeMenu frame ≈ 400 shapes ≈ 0.06 ms GPU at 1080p.

#### 4.2 Dithered smooth gradients ("10-bit feel")

- Use interleaved gradient noise `fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))))`, amplitude ±0.5 LSB, applied *after* blending is impossible in fixed-function, so apply it to the shape's own colour before output. That is sufficient for opaque and near-opaque shapes. For low-alpha large gradients (scrim, vignette), amplitude is ±1.0 LSB / alpha (clamped to 3 LSB).
- Replace `ctx.fillGradient`, `TitleArt.glow`, `TitleArt.vignette` and `TitleArt.rampH` with `UiShape` gradient modes. The vignette becomes a radial SDF gradient: no 4K texture, and no banding.
- Avoid stacking more than 2 translucent gradients over each other (each re-quantises).

#### 4.3 Crisp text at any GUI scale

- Keep the per-scale font JSONs (they are correct). Extend them to `MAX_G = 8` for 8K at GUI scale 8, and generate them with a script (`tools/gen_fonts.py`, owned by WP1) instead of by hand.
- In *design-unit* screens where `menuPx` is not an integer (fit < 1), pick the font file for `ceil(menuPx)` and render it with matrix scale `menuPx / ceil(menuPx)` (slight minification looks sharper than magnification).
- Snap every text origin to device px (`Theme.snap`). Never translate text by sub-pixel springs. Animate the container and snap the text inside it.

#### 4.4 Glass done tastefully

- The order per frame: world/panorama → `applyBlur` (once) → scrim → panels. EvadeMenu and the panels already rely on vanilla's `renderBackground` blur, so keep that and add only the tint, grain and rim.
- Fake "local frost" for the title side cards without a second blur: draw the panorama at 0.6 alpha, then the blur, so the cards get blurred content behind them. The title already blurs the whole panorama. Make the *centre* stack sit on a non-glass vignette so it reads as "in front".
- The specular rim is a top 1 dpx line, white at 10% fading to 0 over the left and right 20% (a light-catch). On hover it brightens to 16% and shifts its brightest point toward the cursor's x (the cursor-follow light).
- Contrast safety: glass panels are ≥ 0.78 opaque over a blurred backdrop, and all text on glass is tested against the worst case (a white sky); the minimum text role on glass is `n800`.

#### 4.5 Emissive red ("HDR highlights")

- Bright accents read as *light* when they have (a) a near-white core, (b) a saturated mid and (c) an additive falloff into the dark. Apply this to: toggle-on knob halo, focus ring, CTA hover, progress-bar head, selected tab underline, logo and embers.
- Never clip: keep accent fills at red600 and reserve red300–red100 for the cores of tiny highlights (≤2 dpx). This is "specular" usage.
- The dark range carries the "HDR": base `n0 #040507`, not `#000`, keeps shadow detail (OLED theme excepted), and windows sit 4–6 L* above it, so that shadows are *visible*.

#### 4.6 Hi-res assets

- Logo: ship the wordmark and mark as MSDF too (perfect at any size), or at least add 320/640 px raster levels.
- Splash/title textures: author at 2× the current size, with LINEAR sampling plus a mip chain.
- Wardrobe and emote previews: render the special-element texture at device resolution (`devicePx × logical size`), not at GUI px (check `WardrobePreview`).

#### 4.7 Perspective and depth system

- **Planes (title screen):** P0 world/panorama (parallax 0.6% of the screen), P1 ambient embers/glows (1.0%), P2 side cards (1.4%), P3 centre stack and logo (2.0%, opposite sign for the logo, ±0.5% so it "floats"). Offsets come from the existing `TitleScene` spring (`offX/offY`).
- **Card tilt (hover, menus and wardrobe):** a max 1.2° pseudo-rotation built as `scale(1 + 0.012·h)` + `shear(x: 0.010·cy, y: 0.006·cx)`, where (cx, cy) is the cursor position within the card in −1..1 and `h` the hover spring. The specular highlight (a radial white @ 0.06, σ = 40% of the card) moves to the cursor. The shadow offset moves opposite (−2..2 px). Disable it in lists longer than 1 screen (cards grid only) and under Reduce Motion.
- **Light direction:** a constant vector L = (−0.17, −0.98) (≈100°). The rim highlight goes on the top edge; contact shadows offset +y. The inner shade of sunken controls goes on the top edge.
- **Press depth:** pressed controls translate +0.5 dpx, the shadow shrinks to the contact one, and the fill darkens 6% for 90 ms.
- **Modal depth:** while a modal is open, the window behind scales to 0.985 and dims 35%. This is a "push back" effect that reuses the WindowState scale.

---

### 5. Motion system

#### 5.1 Tokens

| Token | Value |
|---|---|
| `dur.instant` | 0 (keyboard focus moves) |
| `dur.fast` | 90 ms (press, hover colour if not spring) |
| `dur.quick` | 150 ms (tooltips, small popovers, toggles) |
| `dur.base` | 220 ms (page change, card expand, dropdown) |
| `dur.slow` | 320 ms (window open, modal) |
| `dur.hero` | 480–900 ms (title intro and splash only) |
| `ease.standard` | cubic-bezier(0.2, 0, 0, 1): entrances and changes ("fast out, slow in") |
| `ease.exit` | cubic-bezier(0.4, 0, 1, 1): exits (accelerate away), at 0.75× the entrance duration |
| `ease.linear` | progress bars and determinate loading only |
| `spring.snappy` | ω = 30, ζ = 1.0: hover, highlight, knob |
| `spring.smooth` | ω = 20, ζ = 0.95: scroll, indicator glides, sidebar highlight |
| `spring.playful` | ω = 22, ζ = 0.72: wardrobe and emote only (small overshoot) |

`Motion` gains `bezier(x1, y1, x2, y2, t)` (a solved cubic, cached LUT of 64 samples), plus `Durations`, `Easings` and `Springs` constants. The existing `Spring` integrator stays (it is good and frame-rate independent).

#### 5.2 Patterns

- **Window enter:** opacity 0→1 (dur.quick), scale 0.97→1, y +10→0 (dur.slow, ease.standard). Exit: opacity in dur.fast·1.3, scale →0.985, y →+6 (ease.exit). This is already implemented; keep it.
- **Page change:** a shared axis. Going deeper (mod → settings) the old page slides −16 and fades and the new page comes in from +24 (dur.base). The sidebar highlight glides on spring.smooth. **Shared element:** the clicked row's title text and icon fly to the page header position (lerp the rect over dur.base). This is cheap and gives continuity.
- **List stagger:** the first 10 visible rows enter with 16 ms stagger (max 160 ms total), opacity plus y +6→0. Stagger only on page open, never on scroll or filter. Filtering crossfades in dur.quick.
- **Hover:** fill and rim on spring.snappy. The CTA glow rises on spring.smooth. The cursor-follow highlight tracks with spring.smooth.
- **Press:** a 90 ms dip (see 4.7). On release, a ripple-free "flash": the rim brightens to 22% and decays over 220 ms.
- **Toggle:** knob slides on spring.snappy (it overshoots 0, ζ = 1). Track colour crossfades and the halo blooms 0→1 then settles at 0.6.
- **Slider:** the knob scales to 1.25 on grab, a value bubble appears above (dur.quick) and the track fill follows the knob exactly (no lag on direct manipulation).
- **Tooltips:** a 450 ms show delay (0 when moving between items while one is open), enter dur.quick with y −4→0, exit dur.fast.
- **Toasts:** enter from the right with x +24→0 and opacity (dur.base, ease.standard); exit by sliding up and collapsing height (dur.base). The remaining stack reflows on spring.smooth.
- **Ambient:** title embers, logo breathing (7 s) and the splash grid drift. These are the only idle motion; they pause when the window is unfocused.
- **Keyboard and controller focus moves are instant** (dur.instant); only the ring's glow eases in.

#### 5.3 Reduced motion

`ClientSettings.animations` becomes three-state: **Full / Reduced / Off** (migrate `true` → Full and `false` → Off). Also respect the existing title "reduce motion" flag. Reduced means:
- no parallax, tilt, stagger, breathing, ember drift or shared-element flight;
- every transition becomes an opacity crossfade ≤ 120 ms;
- springs become critically damped at ω = 40;
- progress and loading stay animated (functional).

Off: everything snaps.

---

### 6. Components (gui/kit)

All components are immediate-mode helpers in the style of today's `EvadePanelScreen.button(...)`: draw plus register a `Hit`. They keep per-id state (springs) in a small `KitState` map owned by the screen. Every component supports **idle / hover / pressed / focused / disabled / (selected|on)**. Measurements are in design px.

#### 6.1 Panels and cards
- **Window:** e1, r.lg, padding s6. Header 40 tall: back IconButton (24, ghost) · HEADLINE title · optional subtitle (SMALL, n700) on a second line · right-side actions · close IconButton (24, ghost). The divider below the header is a fade line (`white @ .06`, fading at both ends).
- **Card:** e2, r.md, padding s5. Hover → e3, plus the tilt (grid only), plus the rim brightens. Selected → `grad.accentSurface` plus a 2 dpx left **slanted** edge light (red500, 12° slant at the ends) instead of a full red outline.
- **Section:** a CAPS header in n700 with an optional count in n600, followed by a s3 gap and then content. Sections are separated by s8.

#### 6.2 Buttons
| Variant | Idle | Hover | Pressed | Focus | Disabled |
|---|---|---|---|---|---|---|---|
| Primary (one per view) | `grad.cta`, rim white@.18, text white STRONG | `grad.ctaHover` + `glow.cta` | red700 flat, +0.5 dpx | ring 2 dpx red400 + glow.focus, offset 2 | n400 fill, n600 text |
| Secondary | e3 fill, border white@.08, text n950 | n300, rim .14 | n250, +0.5 dpx | ring | 40% opacity |
| Ghost | transparent, text n800 | n250 @ .6 fill, text n950 | n200 | ring | n600 text |
| Danger | ghost with danger text | fill danger@.14, text danger | fill danger@.22 | ring in danger | |
| Icon | ghost square 24/28, icon n800 | as ghost, icon n950 | | ring | |

Sizes: sm 20 tall (LABEL), md 24 (STRONG), lg 28 (STRONG), xl 36 (title CTAs, STRONG 11). Horizontal padding is height × 0.55. The icon and label gap is s3. A trailing chevron is slanted 12°, the Evade motif.

#### 6.3 Toggle
36×18 (lg) / 28×14 (md). Off: sunken track n150 with an inner shade, a knob of n800 with a contact shadow. On: track `red600` with a 1 dpx red300 top rim, a white knob, and `glow.on`. Focus ring around the track. Disabled at 40%. *No red text label change*: the switch carries the state, and the row label stays n950.

#### 6.4 Slider
Track 4 tall, sunken, r.pill. The fill is red600 → red500 gradient. The knob is 12 (14 on hover, 16 while dragging) white with a contact shadow and a 2 dpx red ring while dragging. While dragging a value bubble (e4, TINY tabular) appears above. Optional ticks for enums and integer ranges ≤ 10 steps (1 dpx n500). The value field on the right is an editable chip (click to type) in MONO_NUM, at a fixed 40 width so the column aligns.

#### 6.5 Dropdown / select (replaces `‹ Hold ›` cyclers)
The trigger is a secondary button with the value plus a down chevron, min width 96. The menu is e4, r.md, with 4 padding; options are 22 tall with a check icon on the selected one, and the hover fill is n300. It opens downward with y −4→0 and opacity (dur.quick). Arrow keys and type-ahead work. Keep the scroll-wheel cycling on the trigger as a power-user path.

#### 6.6 Segmented control
A pill container (sunken n150, r.pill). The selected segment is a raised e3 thumb that **glides** (spring.smooth) between segments. The selected text is n950 and the others are n700. A segmented control is never red. This fixes X4 (All/Enabled, Relevance/Downloads/Updated, Browse/Installed).

#### 6.7 Tabs
Text tabs (STRONG, n700, selected n950) with an underline indicator: 2 dpx, red500, a slanted parallelogram 12° (motif), gliding with spring.smooth. Use them for Friends sub-pages, the Mod Browser type and Wardrobe categories (horizontally scrollable with edge fades and chevrons when they overflow; never wrap).

#### 6.8 Sidebar / nav
Item 28 tall, icon 16 plus BODY label plus an optional count badge.
- Hover: n250 @ .7 fill.
- Selected: a gliding highlight (spring.smooth), `grad.accentSurface` fill, a 2 dpx slanted red500 edge on the left, the icon in red400 and the label n950. No outline.
- Section headers are CAPS n600, 1 tracking.
- The account footer is a compact profile chip (head, name, presence dot). Notifications show as a red **dot badge** only, not a red box.

#### 6.9 Keybind chip
Min 44×18, r.xs, sunken n150, text TINY SemiBold n900, with key glyphs for modifiers (⌃ ⇧ ⌥). "None" is shown as a dashed n500 outline with an n600 "—", so empty slots recede. While listening: a pulsing red400 ring (1 Hz) and "Press a key…". On conflict: a warn outline plus a ⚠ icon, and a tooltip listing the conflicts.

#### 6.10 Search
Height 24, sunken, r.sm, a search icon in n600, placeholder n600, text n950. Focused: a 1 dpx red400 border plus glow.focus (σ 2, 0.35). A clear "×" appears when there is text. An `Ctrl F` key-chip hint sits right-aligned inside the field (not floating text). Max width 360 in toolbars (no 1100 px fields). Typing anywhere focuses it (keep).

#### 6.11 Tooltip (replaces vanilla tooltips on Evade screens)
e5, r.sm, padding 6×8, max width 220, BODY n950 with an optional SMALL n700 second paragraph and an optional key-chip line. No arrow. It is placed *above* the target by default (below if there is no room), never covering the target's own row/control (fixes X3). Delay 450 ms. For vanilla `Tooltip` objects on Evade screens, add a mixin that reroutes drawing to `kit.Tooltip`, or set them through kit only.

#### 6.12 Toast / notification
- Size 260×44 (max 320), e4 glass (no blur in-game: alpha 0.94), r.md.
- Layout: a leading 20 icon in a 28 status-tinted circle (status colour @ .16 bg, icon in the status colour); title STRONG n950; body SMALL n800 (never red); an optional action chip on the right ("Join", "Undo").
- A progress hairline at the bottom in the status colour @ .6, inside the radius.
- Stacking: max 3 visible plus a "+2 more" chip. Identical title/body within 3 s merge with a ×N counter (fixes "Server rules ×3").
- Position: top-right, 8 from the edges, **below** any screen-close button zone (offset y by 36 when a screen has a header close in that corner). Hover pauses the timer.
- In-game it stays below the boss-bar and HUD dodge logic (keep `Hud.ToastDodge`). The vanilla recipe/advancement toasts optionally get the same skin (mixin into `ToastManager` drawing; this already exists as `ToastManagerMixin`).

#### 6.13 Modal / dialog
e5, r.lg, max 440 wide, padding s7. Layout: HEADLINE, then body BODY n800, then actions right-aligned (Secondary then Primary, or Ghost then Danger for destructive). It sits on a scrim of n0 @ .6 plus the push-back of the parent (4.7). Esc closes and Enter confirms. Focus is trapped. Replaces `EvadeDialog`'s ad-hoc layout and every vanilla `ButtonWidget` footer.

#### 6.14 Scrollbar
Overlay style: 4 wide (6 on hover), r.pill, thumb `white @ .18` (→ .32 hover/drag), no track until hovered (then `white @ .04`). Hidden when the content fits. It fades out 800 ms after scrolling stops. Edge fades: the top and bottom 16 px of a scrolling region fade content into the background (a gradient mask drawn as a shape over the content; cheap). Never red (fixes the Mod Browser's red bar).

#### 6.15 List row
Height 32 (dense) / 40 (comfortable; a user option "Density"). Columns: a leading icon tile (24, r.xs, n250 bg, glyph n800 → red400 when on), then title STRONG, then on the same line a SMALL n700 description (ellipsized; the full text is in the tooltip), then trailing controls grouped tightly (gear IconButton then toggle, s3 apart). Hover: e3. The selected/on state is shown only by the toggle and the icon tint (no left bar, no outline: fixes X15). Rows in a group are separated by 2 px gaps, not borders.

#### 6.16 Color picker
An e4 popover, 232 wide.
- The SV area is 200×120 r.sm with a 1 dpx inner border `white@.08` and a 14 px ring handle (white 2 dpx plus a dark 1 dpx outline) with the current colour inside.
- Hue and alpha are horizontal 200×10 r.pill strips with the same ring handles.
- Hex input in MONO_NUM. A Chroma toggle. Eyedropper "from screen" optional.
- Swatches: 12 theme swatches plus 8 recents (r.xs 14 squares, the selected one with a ring).
- The empty-recents state is shown as 8 dashed placeholders, not text. Drag on SV/hue shows a live preview chip in the trigger.

#### 6.17 Progress
- Linear: 4 tall r.pill sunken track, `grad` red700→red500 fill, an emissive head (a 6 px additive glow at the leading edge). Indeterminate: a 30% wide segment sweeping with ease.standard over 1.2 s.
- Circular (benchmark, downloads): a 2 dpx ring SDF arc with a rounded cap.
- The label is tabular, with a percentage right-aligned.

#### 6.18 Badges and tags
Pill 14 tall, TINY SemiBold, bg status @ .14, text in the status colour (or n800 on n250 for neutral). Counts in the sidebar are neutral; only "new"/"requests" counts use red400 on red900 @ .5.

#### 6.19 Empty state
A centred 48 icon in n600 inside a 72 circle (n200), then TITLE n900, a SMALL n700 line, and an optional Secondary button. Use it in the Players dialog, Shader Packs (empty), Material List (done), Friends (no friends) and Gallery (none).

---

### 7. Per-screen redesigns

Sketches are in design px, not to scale. `[P]` is primary, `[S]` secondary, `[G]` ghost, `( )` toggle, `◆` icon.

#### 7.1 Title screen

```
┌──────────────────────────────────────────────────────────────────────────────────────┐
│  (panorama P0, blurred, warm red rim-light from below; embers P1)                     │
│                                                                                       │
│  ┌ profile chip ──────────┐                                        ┌ friends 2 ● ─┐   │  top bar (glass.soft, 28 h)
│  │◆head Player0 · Offline │                                        │ ◆ ◆ ◆ (icons)│   │
│  └────────────────────────┘                                        └──────────────┘   │
│                                                                                       │
│                         ╱E  E V A D E   (logo P3, glow.logo)                          │
│                              YOUR GAME, SHARPER                                       │
│                                                                                       │
│                ┌──────────────────────────────────────────┐                           │
│                │ ◆  Singleplayer                        › │  [P] xl 36 (ONE primary)  │
│                └──────────────────────────────────────────┘                           │
│                ┌──────────────────────────────────────────┐                           │
│                │ ◆  Multiplayer          ● 3 friends on › │  [S] xl 36, glass         │
│                └──────────────────────────────────────────┘                           │
│                ┌───────────────┐┌───────────────┐┌───────────────┐                    │
│                │◆ Evade Menu   ││◆ Clips        ││◆ Options      │  [S] lg 28 row of 3│
│                └───────────────┘└───────────────┘└───────────────┘                    │
│                                         Quit  (Ghost, danger hover)                   │
│                                                                                       │
│  ┌ WHAT'S NEW ── v2.9.1 ┐                                   ┌ YOUR LOOK ───────────┐  │
│  │ headline (STRONG)    │   (side cards P2, glass.deep,     │  3D model on a lit   │  │
│  │ 2 lines body          │    bottom-aligned to the CTA     │  floor disc + ring   │  │
│  │ Read changelog ↗      │    stack baseline)               │  [S] Wardrobe        │  │
│  └──────────────────────┘                                   ├ CONTINUE PLAYING ────┤  │
│                                                             │ ◆fav Server · 34 ●   │  │
│                                                             └──────────────────────┘  │
│  Minecraft 1.21.11 · Evade 2.9.1                          Copyright Mojang AB…      │  footer CAPS_SM n600
└──────────────────────────────────────────────────────────────────────────────────────┘
```

- Design units: 960×540, fit with integer device px (as in EvadeMenu). Side cards appear only when the width is ≥ 820 design px. Portrait/narrow (480×854) stacks into a single column with the cards collapsed into chips.
- Multiplayer demoted to Secondary. Quit becomes Ghost text under the grid (danger on hover only).
- The centre stack sits on an invisible radial "stage" (a darker vignette behind it) and is the only zone with glow. Side cards align to the CTA block (top of the logo to the bottom of Quit).
- The panorama gets *less* veil (0.42 → about 0.30) but a stronger bottom ramp, a **warm under-light** (`grad.emissive` from the bottom centre at 0.14) and a cool top. The world reads, and the UI still has contrast because the cards are glass.
- Tooltips appear above the buttons with the kit tooltip.
- Light Effects mode: no blur, no glows, flat veil, no parallax.

#### 7.2 Loading / splash

```
                     ╱E  E V A D E          (mark draws in with a slanted wipe, word letters stagger 24 ms)
               ──────────────●━━━━━━━━━━━━     progress 280 w, emissive head
               Loading resources · 62%          SMALL n700, tabular
```
- Keep the current choreography (the best screen). Changes: dithered glows (no banding), a grid at 60% of the current alpha, a step label plus percentage, and the comet head as additive glow.
- Handoff to the title: the logo position animates (a shared element) from the splash centre to the title logo slot over dur.hero 600 ms while the title fades in behind it. No double-exposed red scrim (fixes 0001).

#### 7.3 Evade Menu: mods list (default "List", dense)

```
┌───────────────┬──────────────────────────────────────────────────────────────────────────┐
│ ╱E EVADE      │ All mods  118           [◆ Search mods & settings   Ctrl F]  [A–Z ▾] ( × )│
│               │ ┌ All · Enabled ┐  (segmented, glides; no red)                           │
│ ▌◆ All mods   │──────────────────────────────────────────────────────────────────────── │
│  GAMEPLAY     │ VISUALS  32                                                              │
│  ◆ Controls 15│ ┌──────────────────────────────────────────────────────────────────────┐ │
│  ◆ Server   5 │ │[◆] NoFog         Clears distance fog. Water, lava…       ⚙   (●━) │ │ 32 h
│  ◆ Misc    21 │ ├──────────────────────────────────────────────────────────────────────┤ │
│  INTERFACE    │ │[◆] NoRender      Hides fire, pumpkin blur, wobble…       ⚙   (━○) │ │
│  ◆ HUD     45 │ │[◆] BetterTooltips ★ Container previews, durability…      ⚙   (●━) │ │
│  ◆ Visuals 32 │ │ …                                                                    │ │
│  GENERAL      │ └──────────────────────────────────────────────────────────────────────┘ │
│  ◆ HUD Layout │ HUD  45                                                                  │
│  ◆ Profiles   │ ┌ … ┐                                                                    │
│  ◆ Settings   │                                                         (overlay scrollbar)│
│  ◆ Keybinds   │                                                                          │
│  ◆ World Map  │                                                                          │
│ ─────────────│                                                                          │
│ ◆head Player0 •│  (no footer hint; hints move to row tooltips + "?" shortcut sheet)     │
└───────────────┴──────────────────────────────────────────────────────────────────────────┘
```
- The window grows to 880×520 design (fits 1080p at 2×) with r.lg and e1 glass, plus the shadow stack and a faint accent halo only at the bottom (light leaking from below, not a full red halo).
- "All mods" is grouped by category with sticky section headers. ★ Pinned is a section at the top.
- Rows are 32 tall (Density: Comfortable = 40). The trailing controls are within 56 px of each other. On ≥ 1100 design width, use a two-column list.
- Cards view: a 3-column grid of 76-tall cards. Layout: icon tile top-left, then name plus the toggle on the same line (top-right), then a 2-line description, then a footer row with the category tag *only on mixed pages*, the gear and the keybind chip if bound. Hover tilt is on.
- The shared-element transition from row to settings page is in 5.2.

#### 7.4 Evade Menu: settings page

```
│ ‹  [◆] Zoom                                             (●━)  enabled            │  header: icon tile + HEADLINE + master toggle near title (s5 gap), not far-right
│     Hold a key to zoom in.                                                       │
│ ── KEYS ─────────────────────────────────────────────────────────────────────── │
│  Zoom key                                       [ C ]   Hold ▾   + ⌃ ⇧ ⌥        │  key chip + mode dropdown + modifier toggles in ONE row
│  Toggle key                                     [ — ]                            │
│ ── ZOOM ─────────────────────────────────────────────────────────────────────── │
│  Zoom level                       ●━━━━━━━━━━━━━━━━━━━━━○────────  [ 4.00 ]     │  slider 220 w, value chip fixed 40 w
│  Max zoom                         ━━━━●───────────────────────────  [  50  ]     │
│  Scroll to zoom                                                    (●━)          │
│      Scroll step                  ━━━●────────────────────────────  [  15% ]     │  dependent setting indented + dimmed when parent off
│ ── FEEL ─────────────────────────────────────────────────────────────────────── │
│  Animation                                              Smooth ▾                 │
│  Sensitivity mode                                       Scaled ▾                 │
│                                                    [G] Reset to defaults         │
```
- Settings get `group` metadata (new optional field on `Setting`, owned by WP3). When absent, auto-group by name prefix or keep a single group.
- Rows are 28 tall, label BODY n950, an optional description SMALL n700 under it (only when it has one). Hover row → e3 @ .5.
- Dependent settings are indented 16 and disabled (40%) when the parent is off.
- Color settings: a swatch trigger (20×14, r.xs) plus the hex in MONO_NUM; the popover is the 6.16 picker. Inline swatch strips are removed.

#### 7.5 HUD editor

```
 (live game, dimmed 25%, 8 px grid dots appear while dragging, snapping guides = 1 dpx red400 lines with distance labels)

   ┌ FPS ─────┐◤ selected: 1 dpx red400 outline + 4 corner handles (6×6 white, shadow) + size/pos readout chip above:
   │ 144 FPS  │     "FPS · 92×18 · x 8 y 6 · 100%"
   └──────────┘

                         ┌───────────────────────────────────────────────────────────────┐
                         │ ↶  ↷ │ ⊞ Add widget │ ▦ Layouts ▾ │ ⇤ ⇥ ⇡ ⇣ ═ ║ │ 🔒  👁  ⧉ │ Done [P] │  floating dock, e4 glass, 36 h, bottom-centre,
                         └───────────────────────────────────────────────────────────────┘  auto-moves to top if a widget is under it
                                              ?  shortcuts  (Ghost; opens a modal sheet)
```
- The help ribbon is removed and replaced by a "?" shortcut sheet (a modal with a two-column key-chip list) plus a one-time coach mark.
- The dock uses icon buttons with tooltips. Alignment buttons appear only when ≥1 widget is selected (the dock grows with spring.smooth).
- Add Widget becomes a popover (e4, 300×360): a search field, categories as tabs (Info, Combat, Movement, World, Social, Custom), rows with a live mini preview (the widget rendered at 0.75 scale into the row) and a name/description. Drag-out from the list places it.
- Right-click a widget opens a context menu (kit Dropdown style): Settings, Duplicate, Lock, Hide, Reset, Delete.
- All smooth font. The HUD itself is untouched by the editor except the outlines.

#### 7.6 Wardrobe

```
┌ ‹  Wardrobe                         ◆ 1,250 coins     [S] Link shop   [P] Shop ┐
├──────────────────────────────┬───────────────────────────────────────────────────┤
│                               │ Cape  Wings  Hat  Mask  Back  Aura  Trail  Pet ›  │  tabs, scroll with edge fade
│      ╭───────────────╮        │ [◆ Search]   [All ▾] [Owned ▾] [Rarity ▾]        │
│      │  3D player     │        │ ┌────────┐┌────────┐┌────────┐┌────────┐        │
│      │  (special elt) │        │ │ ░model░ ││ ░model░ ││ ░model░ ││ ░model░ │       │  item cards 120×148:
│      │                │        │ │ (glow  ││        ││        ││        │        │  model fills 70% (rendered at 2.2× size),
│      ╰───────────────╯        │ │ floor) ││        ││        ││        │        │  rarity = colored floor glow + top gem
│   ═══ lit floor disc ═══       │ │Ember M.││Hearthf.││Tidal W.││Riptide ││        │  name STRONG, status chip (Owned/Free/Wear)
│   ↻ drag · scroll zoom         │ │ ● Wear ││ Free   ││ Owned  ││ Special││        │
│                               │ └────────┘└────────┘└────────┘└────────┘        │
│  OUTFITS                      │  … grid scrolls (no paging) …                     │
│  (1)(2)(3)(4)(5)(6)  + Save   │ ───────────────────────────────────────────────── │
│  outfit chips w/ tiny icons   │ Chevron Standard · Legendary   A clean banner …  [◆ Colour]  [P] Wear │
└──────────────────────────────┴───────────────────────────────────────────────────┘
```
- The stage is an `r.xl` plate with a vertical gradient (n150 → n50), a **lit floor**: an elliptical radial additive glow in the rarity colour @ .25 plus a 1 dpx ellipse ring, and a soft contact shadow under the feet. There is a key light from the top-left on the model, which the special-element renderer already controls. Idle: a slow ±12° auto-sway when not dragged (off with Reduce Motion).
- Cards render the model larger, with a hover tilt (up to 2° for this showcase surface, spring.playful), and the floor glow brightens on hover. Equipping causes a 220 ms "flash" of the card rim plus the stage model swapping with a quick 0.9→1 scale (spring.playful).
- A detail bar at the bottom shows the selected item with a full description (no truncation), colour and Wear [P].
- Remove paging; use a virtualised scroll grid.

#### 7.7 Emote wheel

```
                         ╭─────────── 8 wedges ───────────╮
                       ╱   [wave]        [bow]       ╲
                     ╱  1                        2     ╲          ring: inner r 70, outer r 170 (design px)
                    │ [salute] ╲    ╭──────────╮  ╱ [clap]│         wedges: n300 @ .82 glass, 1 dpx gaps (white@.06)
                    │     8      ╲  │  preview │╱    3   │         hovered wedge: grows +6 outward, accent surface,
                    │ [laugh]    ╱  │ "Bow"    │╲  [drum] │                       red400 edge on the outer rim,
                     ╲  7      ╱    │  hold ▸  │  ╲  4  ╱                         thumbnail scale 1.12 (spring.playful)
                       ╲ [dance]    ╰──────────╯ [flex] ╱          centre: the hovered emote's live 3D preview + name
                         ╰────── 6 ─────── 5 ─────────╯             numbers 1–8 = hotkeys (TINY n600)
```
- Drawn with the SDF annular-sector mode (one quad per wedge; add an `sdArc` in the shader). The selection direction comes from the mouse angle, with a dead zone r < 40. The thumbnails are rendered at 2× resolution.
- Background: the scrim n0 @ .45 plus the world blur (as today) plus a radial accent glow behind the selected wedge (additive, 0.18).
- Open: wedges scale 0.9→1 with a 12 ms stagger clockwise (dur.base). Close on release: the selected wedge flashes, then everything fades (dur.fast).
- Pages (if > 8 emotes): a scroll wheel rotates the ring by one page, with dots under it.

#### 7.8 Mod browser

```
┌ ‹  Browse   Mods · Resource packs · Shaders · Data packs (tabs)          Installed (12) ( × )┐
│ [◆ Search Modrinth…                     ]  Sort: Downloads ▾   Categories ▾ (multi-select) │  one toolbar row
│ chips (active filters only): [Optimization ×] [Utility ×]  Clear                          │
├────────────────────────────────────────────────────────────────────────────────────────────┤
│ [icon48] Sodium  by jellysquid3                    ◆ 257M  ◆ Updated 3d   [S] Install  │   rows 56 h
│          A high-performance rendering engine replacement…  (1 line, n800)                │
│          tag tag tag (TINY neutral)                                                       │
│ …                                                                                         │
├────────────────────────────────────────────────────────────────────────────────────────────┤
│ ⓘ Mods come from Modrinth and aren't checked by Evade. Check server rules.   (SMALL n700, dismissible) │
└────────────────────────────────────────────────────────────────────────────────────────────┘
```
- Browse vs Installed becomes a header tab plus a count badge, not a second segmented control. Categories are a dropdown with checkboxes, and only the active ones show as chips. The install button is on each row (Secondary; it becomes a progress button while downloading, then a ✓ Installed ghost).
- A detail view slides in from the right (shared icon element): a gallery strip, a description and versions.

#### 7.9 Setup wizard

```
┌──────────────────────────────────────────────────────────────────────────────┐
│  ●━━━━━━━━━━━○──────────────○      1 Style   2 Performance   3 Tips          │  stepper with slanted progress fill
│                                                                              │
│  How do you play?                                         (DISPLAY 28)        │
│  Pick one to switch on a set of mods. You can change anything later. (BODY n800)│
│                                                                              │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────┐ ┌──────────────┐ ┌──────┐ │
│  │  ⚔ (48 icon  │ │  ⛏           │ │  ◆ Hypixel   │ │  ▦ Building  │ │ ○ Min│ │  cards 160×150, icon in a
│  │   on glow)   │ │  Survival    │ │              │ │              │ │ imal │ │  72 circle with accent glow
│  │  PvP         │ │  coords, map,│ │  …           │ │  …           │ │      │ │  when selected; selected card
│  │  keystrokes, │ │  waypoints…  │ │              │ │              │ │      │ │  = accent surface + check badge
│  │  CPS, FPS…   │ │              │ │              │ │              │ │      │ │
│  └──────────────┘ └──────────────┘ └──────────────┘ └──────────────┘ └──────┘ │
│                                                                              │
│  [G] Skip setup                                       [S] Back   [P] Continue › │  footer, consistent
└──────────────────────────────────────────────────────────────────────────────┘
```
- Step 2 (performance) becomes three option cards (Max FPS / Balanced / Quality), each with a small gauge illustration, plus a hero "Tune for my PC" Secondary that runs the benchmark *inline* with a circular progress and then highlights the recommended card. The empty void disappears.
- Step 3 tips are a carousel of 3 cards with a mini illustration (icon composition) each.
- Transitions: a horizontal shared axis (dur.base). The stepper fill animates.

#### 7.10 Friends / party

```
│ Friends   2 online · party of 2                      Friends · Requests ② · Party · Chat  ⚙ │  tabs, settings→icon
│ [◆ Add a friend by name…                    ] [S] Add                                       │  max 420 wide
│ ONLINE — 2                                                                                  │
│ [head32]● Dex   PARTY        play.example.net · 12m                 [P-sm] Join   ⋯         │  one primary verb,
│ [head32]● Mira               In menus                               [S-sm] Invite ⋯         │  the rest in ⋯ menu
│ OFFLINE — 1                                                                                 │  (Message, Block, Remove=danger)
│ [head32]○ Kaito              Last seen 3h ago                                      ⋯         │  offline rows 70% opacity
```
- Skin heads (8×8 face plus hat layer upscaled with NEAREST into a 32 r.xs tile, with an 1 dpx presence ring).
- The PARTY badge is neutral (n800 on n250) with a party icon; the leader gets a crown.
- Chat tab: bubbles (mine right on accentSurface, theirs left on e3), timestamps, and a composer at the bottom.
- The sidebar footer gets a red dot badge only.

#### 7.11 Schematics browser and material list

```
│ ‹ Schematics   7 files · .litematic .schem .nbt          [G]⟳ Refresh  [G]📁 Open folder │
│ [◆ Search…]                                                                            │
│ LOADED                                                                                 │
│ ┌ house  Litematic · 4×3×3 · at 20,−60,20 · 0° ─────────────────────────── [G] Unload ┐ │  e3 card, accent edge
│ │ PLACE  [S] Place here   ROTATE ⟲ ⟳   MIRROR ⇋   │ VIEW Layers All ▾  Verifier (●━) │ │  grouped tool clusters
│ │                                                  │ [S] ◆ Materials  ▓▓▓▓▓░░ 62%   │ │  + build progress
│ └──────────────────────────────────────────────────────────────────────────────────────┘ │
│ FILES                                                                                  │
│ [◆] evade-test-saved     Structure · 1 KB                         (hover) [S] Load    │  Load appears on hover
│ [◆] evade-test-big       Litematic · 1 KB                                              │  /focus only; row click
```
- Material list: tabular MONO_NUM columns, a per-row mini progress bar under the "Left" column, status icons (✓ done, ⚠ partial, ⨯ none) next to "You have", a total progress header ("15 left · 62%"), and done rows collapsed into a "Done (3)" group. The Copy button becomes Secondary with a copy icon. The sort becomes a dropdown.

#### 7.12 Notifications / toasts
See 6.12:
```
┌──────────────────────────────────────────┐
│ (◉)  World invite                 [Join] │   ◉ = 28 circle, info-blue @ .16, icon
│      Dex invited you to "Island"         │
│▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁░░░░░░░░░░░░░░░░░░░░│   time hairline
└──────────────────────────────────────────┘
```

#### 7.13 Smaller panels (same frame, no extra design needed)
Keybinds (category sections with icons, conflicts-first sort, "None" receding chips), Shader Packs (cards with a pack thumbnail if `shaders.png` exists, footer = kit buttons), Benchmark (DISPLAY tabular numbers, neutral colour, with a verdict badge: "Smooth" ok / "Playable" warn / "Struggling" danger), Players (kit search, a player list with heads, an empty state), Gallery (a top and bottom scrim gradient 0→.7 under the chrome, the chrome fades out after 2 s idle, and kit buttons).

---

### 8. Accessibility

- Contrast tokens are validated in section 3: primary 16:1, secondary 9:1, tertiary 5.7:1 and accent text 5.75:1 on e2; placeholder n600 is used only for placeholders and disabled text.
- Focus ring on *every* kit component (2 dpx red400 plus a 2 dpx offset plus glow.focus). Tab/Shift-Tab order follows reading order. Arrow keys work in lists, grids, segmented controls and tabs. Esc goes back one level.
- Colour is never alone: status icons, toggle knob position, checkmarks on selected cards, and the dashed "None".
- "UI Scale" multiplier option (90–130%) applied to design units, independent of the vanilla GUI scale.
- Reduce Motion (5.3), Reduce Transparency (glass → solid e1/e2) and High Contrast (borders white@.22, text n950 only, no glow) toggles in Client Settings.
- Minimum text 7 design px (≈ 14 device px at 2×).

---

### 9. Performance budgets

Measured with the existing `cost(t0)` timing pattern (title) and gametest perf (CPU per frame, 1080p, mid GPU; llvmpipe numbers are just for regression ratios):

| Surface | CPU (record + build) | GPU | Draw elements | Notes |
|---|---|---|---|---|---|---|---|
| HUD (in game) | ≤ 0.15 ms total, ≤ 0.01 ms per widget | ≤ 0.10 ms | ≤ 120 shapes | no glows, no blur, no grain; SDF optional ("Lite HUD" keeps textures); HudCache stays |
| Toasts | ≤ 0.03 ms | ≤ 0.02 ms | ≤ 20 | |
| Evade Menu | ≤ 1.2 ms | ≤ 0.5 ms incl. blur | ≤ 600 | blur once; virtualise rows (draw only visible ± 1) |
| Title screen | ≤ 1.5 ms | ≤ 1.5 ms incl. panorama + blur | ≤ 500 | embers ≤ 60; Light Effects halves it |
| Wardrobe | ≤ 2.0 ms | ≤ 2.5 ms | special elements ≤ 1 stage + visible cards (cache card renders to texture; re-render only on hover/animate) |
| Emote wheel | ≤ 0.6 ms | ≤ 0.6 ms | 8 thumbnails cached |

Rules:
- No allocation per frame in kit components (reuse records and arrays as `Crosshair` does; avoid `String.format`).
- Text width caches per (string, role, scale).
- Springs stop stepping when settled.
- Shader fallbacks are exercised by a gametest flag.

---

### 10. Implementation plan

Order: **Phase 0** (WP1-A, about 1–2 days, blocking) lands the API surface with working fallback implementations. Then **WP1-B, WP2, WP3 and WP4 run in parallel**. Each package owns the listed files exclusively. Anything not listed is not touched except through the public kit/tokens API. Shared files that need a one-line hook (e.g. `ClientSettings` options, mixins.json) are owned by WP1 and requested from it.

#### Phase 0 / WP1-A: Foundation API (one builder, first)
- New: `util/Tokens.java` (all of section 3), `gui/kit/Kit.java` (state, hit registry, focus manager), `gui/kit/*` with the signatures for every component in section 6, implemented on top of the *current* `Theme` texture engine so they work immediately.
- `gui/Motion.java`: add bezier, the token constants and the 3-state reduced-motion query `Motion.level()`.
- `util/UiFont.java`: new roles (DISPLAY, HEADLINE, MONO_NUM via `drawTabular`), the minimum-size rule and the space fix.
- `util/Theme.java`: alias the old fields to Tokens (no behaviour change for unmigrated screens).
- `module/client/ClientSettings.java`: Animations Full/Reduced/Off, Density, UI Scale, Reduce Transparency, High Contrast.
- Deliverable: a gametest screen `KitGalleryScreen` (new, `gui/kit/KitGalleryScreen.java`) that renders every component in every state, with screenshots at GUI 1/2/3/4/6. This is the contract the other packages build against.

#### WP1-B: Rendering core and global chrome (after Phase 0, parallel)
Owns:
- `render/ui/UiShape.java`, `render/ui/UiShapePipeline.java`
- `assets/evade/shaders/core/ui_shape.{vsh,fsh}`
- `util/Theme.java` (internals: route `round/stroke/hairline/shadow/pill/disc/toggle` through UiShape, keep `LegacyShapes` fallback)
- `util/Icons.java` (192 px level plus the MSDF path), `assets/evade/textures/gui/nav/**`, `assets/evade/textures/gui/noise_64.png`, `assets/evade/icons-src/**`
- `assets/evade/font/**` plus `tools/gen_fonts.py`
- `util/Notifications.java` (toasts, 6.12), `mixin/ToastManagerMixin.java`, a new `mixin/TooltipRendererMixin.java` (kit tooltip on Evade screens), `evade.mixins.json`
- `hud/HudDraw.java` panel styles (HUD keeps a cheap path)
- `gui/kit/**` internals (after Phase 0 its API is frozen; WP1-B may only improve rendering)

Acceptance: pixel diffs show crisp corners at GUI 6, no banding in an 8-bit gradient test, HUD perf within budget, and the fallback is identical to today.

#### WP2: Title, splash, loading (parallel)
Owns: `gui/EvadeTitleScreen.java`, `gui/title/**` (TitleButton, TitleArt, TitleBackground, TitleScene, FriendsStrip, RecentServers, ServerRow, TeaserFigure, WardrobeTeaser, WhatsNew, Intro), `gui/EvadeSplash.java`, `gui/SplashScene.java`, `util/Logo.java`, `assets/evade/textures/title/**`, `assets/evade/textures/splash/**`, `assets/evade/textures/gui/logo_*`.
Scope: 7.1 and 7.2, design-unit layout, the parallax planes, dithered glows through UiShape (or kit gradient helpers), and the splash→title shared logo.

#### WP3: Evade hub (menu, browser, picker, wardrobe, emotes) (parallel)
Owns: `gui/EvadeMenu.java` (split into `gui/menu/MenuWindow.java`, `ModsPage.java`, `SettingsPage.java`, `ProfilesPage.java`, `FriendsPage.java` and `MenuSidebar.java`; all new files under `gui/menu/**` are WP3's), `gui/ColorPicker.java`, `gui/ModBrowserScreen.java`, `cosmetics/WardrobeScreen.java`, `cosmetics/WardrobePreview.java`, `cosmetics/EmoteWheelScreen.java`, `setting/Setting.java` (the optional `group`/`dependsOn` metadata only), and module icon mapping `gui/menu/ModuleIcons.java`.
Scope: 7.3, 7.4, 7.6, 7.7, 7.8, 7.10 and 6.16.

#### WP4: Panels, dialogs, editors, replay (parallel)
Owns: `gui/EvadePanelScreen.java`, `gui/EvadeDialog.java`, `gui/SetupWizardScreen.java`, `gui/FirstRun.java`, `gui/SchematicBrowserScreen.java`, `gui/MaterialListScreen.java`, `gui/KeybindsScreen.java`, `gui/WaypointManagerScreen.java`, `gui/ShaderPackScreen.java`, `gui/PackFeaturesScreen.java`, `gui/BenchmarkResultScreen.java`, `gui/SafeStartScreen.java`, `gui/ServerPromptScreen.java`, `gui/PlayerCardScreen.java`, `gui/OpenToFriendsScreen.java`, `gui/QuickPlayScreen.java`, `gui/ItemPickerScreen.java`, `gui/ItemListRow.java`, `gui/CloudBackupScreen.java`, `gui/HypixelKeyScreen.java`, `gui/LauncherJoinScreen.java`, `gui/TextHotkeysScreen.java`, `gui/ScreenshotGalleryScreen.java`, `gui/CrosshairEditorScreen.java`, `gui/WorldMapScreen.java` (chrome only), `gui/HudEditorScreen.java`, and `replay/Replay*Screen.java`.
Scope: 7.5, 7.9, 7.11, 7.13 and 6.13. Remove every vanilla `ButtonWidget`/`TextFieldWidget` from these screens in favour of kit components (keep narration via the kit's `Narratable` adapter).

#### Gametests
Each WP adds and updates its own screenshots in its own test class (WP2 → `EvadeClientGameTest` title section; WP3 → `CosmeticsTest` and a new `MenuV3Test`; WP4 → `TechQolTest` and `SocialV25Test` panels; WP1 → a new `KitTest`). Coordinate `EvadeClientGameTest.java` edits by section: WP2 owns the title/splash methods, and WP1 the rest.

#### Suggested order inside each WP
1. Migrate the frame to kit (Window, header, buttons), using screenshots for parity.
2. Apply tokens (colour, radius, type).
3. Layout changes (the sketches).
4. Depth and motion polish.
5. Reduced-motion, high-contrast and GUI-scale sweep (1, 2, 3, 4, 6; 854×480, 1920×1080, 3840×2160, 480×854).

---

### 11. Definition of done (visual QA checklist)

- [ ] No pixel-font text on any Evade screen, toast or tooltip (Classic theme and the HUD default excepted).
- [ ] No vanilla grey button on any Evade screen.
- [ ] Exactly one primary (red fill) per view. No red body text; accent text is red400.
- [ ] Corners and borders are crisp at GUI 6 / 4K, and borders are 1 device px.
- [ ] No visible banding in glows, vignettes or scrims (check on an 8-bit panel at 1080p and 4K).
- [ ] Focus ring visible on every interactive element; full keyboard path through menu → settings → back.
- [ ] Reduce Motion: no transforms, only ≤120 ms fades. Light Effects / Reduce Transparency: no blur or glow.
- [ ] Perf budgets (section 9) met in the gametest perf run, and the HUD unchanged ±0.02 ms.
- [ ] No resemblance to other clients' layouts or art (review side by side before release).

---

### Sources
- SDF rounded rect AA and analytic shadow: [Bevy UI shader](https://www.github.com/bevyengine/bevy/blob/99d9cc1e49f3624296ce50bdff44864c274d1d6b/crates/bevy_ui/src/render/ui.wgsl), [anvilkit ui.wgsl](https://docs.rs/crate/anvilkit-render/0.1.0/source/src/shaders/ui.wgsl), [KDE Kirigami shadowedrectangle.frag](https://lxr.kde.org/source/frameworks/kirigami/src/scenegraph/shaders6/shadowedrectangle.frag), [grafo erf box shadow](https://docs.rs/crate/grafo/0.16.1/source/examples/box_shadow.rs), [Unity SDF UI fwidth pitfall](https://discussions.unity.com/t/unity-sdf-ui-toolkit-sdf-based-vector-ui-package/1584234), [LowDragMC SDF rect](https://low-drag-mc.github.io/LowDragMC-Doc/ldlib2/ui/textures/sdf-rect)
- Dithering and banding: [GLSL noise and radial gradient (IGN)](https://blog.frost.kiwi/GLSL-noise-and-radial-gradient/), [Meta: shader snippets for 2D dithering](https://developers.meta.com/vr/blog/tech-note-shader-snippets-for-efficient-2d-dithering/?locale=en_US), [Unity banding thread](https://discussions.unity.com/t/gradient-banding-issue-on-mobile/810994), [egui dithering issue](https://de.github.com/emilk/egui/issues/4493), [Blender 6-bit panel dithering](https://projects.blender.org/blender/blender/issues/93627)
- Motion: [Microsoft timing and easing](https://learn.microsoft.com/en-us/windows/uwp/design/motion/timing-and-easing), [Microsoft spring animations](https://learn.microsoft.com/en-us/WINDOWS/APPS/develop/composition/spring-animations), [Easing, springs and timing](https://mantlr.com/blog/easing-springs-timing-ui-motion), [To spring or not to spring](https://lobehub.com/skills/raphaelsalaja-userinterface-wiki-to-spring-or-not-to-spring)
- Glass and accessibility: [NN/g glassmorphism](https://www.nngroup.com/articles/glassmorphism/), [Axess Lab: glassmorphism and accessibility](https://axesslab.com/?p=5111), [Accessible frosted glass](https://lifa-su.github.io/blog/ai-css-glassmorphism-accessible-design.html)
- 1.21.x blur once per frame: [Blur+ changelog](https://modrinth.com/mod/blur-plus/version/5.3.2+1.21.11-neoforge)

---
### OWNER'S SCORING BAR (binding for every review)
A 10/10 means the reviewer can find **no flaw of any kind**, meaningful or not: no nitpicks, no "minor"
issues, no 1 px misalignment, no slightly-off spacing, no faint banding, no inconsistent wording. Any flaw
at all, however small, means the area is below 10, and the review must list it with the exact fix.

---

<!-- Part 4: docs/gui/CRITIQUE.md -->

## Evade GUI 3.0 "Obsidian": second-pass critique

Reviewer stance: this is a strict review against the owner's bar ("the best Minecraft has and will ever see"). The first pass did a lot: there is a real token system, a kit, analytic shapes and a consistent dark material. But it is not yet best-in-class. What holds it back is not the big idea. It is several dozen execution misses: legibility at the extremes, red discipline, chrome consistency, empty space and icon semantics. Those are what separate "a polished dark admin UI" from "a showpiece".

Units:
- **dp** is a design px from DESIGN.md §0.8. At 1080p, 1 dp is about 2 device px.
- **dpx** is a device px.
- Screenshot paths are relative to `scratchpad/gui/`.
- Owner areas: **title** (gui/title + EvadeTitleScreen), **hub** (gui/menu, EvadeMenu, wardrobe, emote wheel, mod browser, colour picker), **panels** (EvadePanelScreen, EvadeDialog, other gui/*Screen), **kit** (gui/kit, render/ui, Tokens, Theme), **launcher** (installer/).

Known issues I do not repeat: the stray red slanted line on the selected Wardrobe card, the clipped first Wardrobe tab, and the native memory leak.

---

### 1. Verdict per area

| Area | Score | What holds it back |
|---|---|---|
| **Title + splash** | **7.0** | (1) Two dead zones: the bottom 28% of the screen is empty, and the side columns are unequal (left about 280 px tall, right about 390 px), so nothing anchors to the centre stack. (2) Tooltips still collide: "Play your worlds…" covers the Your Look card (`wp2/after-focused/0007, 0012, 0013`) and the tagline in portrait (`wp2/after-suite/0015`), and it lingers as a ghost through the handoff (`0019`). (3) The panorama is not art-directed: a random block sprite sits behind the logo letters at 4K and 854 (`0003`, `0005`), and the "Your Look" model is a 140 px figurine standing on a red pill. |
| **Evade Menu (mods list)** | **7.0** | (1) The list is "card soup": 118 rows, each a bordered card with its own icon tile and its own gear. The rhythm is heavy and repetitive, and the description column starts at a fixed x, leaving a 200–300 px gutter after short names. (2) Icon semantics are weak: eye ×6 and camera ×3 on one screen, and an unlabeled 8-icon "Tools" grid. (3) At 854×480 GUI 1 the text falls apart: "Fi ned", "Ncfog", "Misc" counts unreadable (`wp3/after/menu3-854x480.png`). |
| **Settings page** | **7.0** | (1) The off toggle is nearly invisible: the track is about 1.1:1 against the row and fails WCAG 1.4.11 3:1. (2) Inconsistencies on one page: "Toggle key" vs "Zoom Key" vs "Scroll To Zoom", and Toggle\|Hold vs Hold\|Toggle segment order. (3) Six red slider fills plus red toggles on the FPS page push the red budget past 15% of the content pixels (`menu3-colorpicker.png`). |
| **Wardrobe** | **6.5** | (1) Toasts land on the header actions (Link the shop / Shop / ×) (`cosmetic-wardrobe.png`). (2) Card framing crops the models: heads are cut at the top of row 1 and bodies at the bottom of row 2, and capes are shown on a black-suited mannequin instead of the player. (3) The preview does not follow selection: Ember Mantle is selected, but the stage shows the green chevron cape. |
| **Emote wheel** | **5.0** | (1) There is no backdrop. The wheel floats on a bright sky with the full HUD (the red pixel-font ArrayList, coords, keystrokes) competing at full strength. The spec asked for a scrim plus blur (§7.7). (2) The selection arc is a detached red stroke about 18 dp outside the guide ring and offset from the hovered slot. It reads as a glitch, not a wedge. (3) Hotkey numbers are about 6 px n600, slots have no names, and every thumbnail is the same default mannequin. |
| **Mod browser** (hub) | **6.0** | Spec §7.8 is mostly unimplemented: three rows of chrome, a chip row hard-clipped at "Food" with no fade or chevron, two segmented controls in the header, and no Install affordance on rows. |
| **Colour picker** (hub) | **6.5** | It is floating, not anchored: no scrim, the SV handle sits 50% outside the square, and the handles are grey instead of the live colour. |
| **Panels and dialogs** | **6.5** | (1) Windows are a fixed size, which creates voids (the bottom 40% of Schematics, 75% of Profiles, the Material List and Replays). (2) Two chrome dialects. "Window" uses a dark n100 fill, a header divider and a close ×. "Dialog" uses a lighter fill (about #272A32), no divider and no ×. Within each, the close × is inconsistent (Crosshair Editor and HUD shortcuts have none). (3) "Done" is a red primary everywhere (Crosshair, Players, Benchmark, HUD editor), so dismissing is styled as the most important act. |
| **HUD editor** | **5.5** | (1) Widgets have no outline at rest, so you cannot see what is editable. (2) Overlaps: the selection readout chip sits on top of the Coordinates widget, and the dock's labels bleed through the Add-widget popover (`wp4-hud-editor-add.png`). (3) Add widget is a flat alphabetical list where every row has the same monitor icon, with no categories or previews. Also, the **default HUD** (red pixel ArrayList on black slabs) is the most dated surface in the product, and it is what players stare at 99% of the time. |
| **Launcher** | **7.0** | (1) Red is everywhere at once: on Home, about 9 red elements compete (PLAY, version badge, Manage account fill, add-friend, NEW, 2× open-link tiles, nav selection, bell badge). (2) The account card is anchored by a dead grey placeholder figure, while the in-game title shows the real skin. (3) There is an unlabeled icon rail plus 4 unlabeled utility icons, and multicolour server letter tiles (red/blue/green) break the palette. |

The overall product is about **6.6/10** against the stated bar. It is about 8/10 against other Minecraft UIs in general. The gap to 9+ is the list below.

---

### 2. Ranked second-pass fixes

They are ordered by user-visible impact multiplied by the number of screens affected.

#### 1. Text legibility floor: thin glyphs drop out, and micro text appears at small fits
- **Where:** `wp1/kit-gallery-gui3.png` toasts ("Ho**l**d C" renders "Ho d C", "**I**sland" renders " sland", "Card body **t**ext" renders ":ext"). `wp3/after/menu3-854x480*.png` (unreadable, collapsed). `wp2/after-focused/0005` ("AF TERNOON", "2 9 2").
- **What's wrong:** Type scale and contrast. 1-dpx stems vanish when text is minified with nearest sampling, or when its origin lands on a half pixel. At 854×480 the fit gives 1 dpx per dp, so SMALL renders at about 7 px.
- **Change:**
  - (a) When `menuPx` is not an integer, pick the font for `floor(menuPx)` and *magnify* with LINEAR. Never minify a glyph atlas with NEAREST. Snap the text origin after the transform (`Theme.snap` on the final device coordinate, not the dp coordinate).
  - (b) Set a hard floor of 9 dpx cap-to-baseline for SMALL and LABEL, and 11 dpx for BODY. When `menuPx < 1.5`, switch to a **Compact layout**: hide row descriptions (show them in tooltips), raise every role by one step, and change the sidebar to an icon rail of 40 dp.
  - (c) Add a gametest that renders "Hold Il1| tlf" at GUI 1/2/3 and 854/1080/4K, and asserts that each stem column has at least 1 pixel above 60% coverage.
- **Owner:** kit (UiFont, Theme). The hub supplies the Compact layout.

#### 2. The red focus ring is indistinguishable from error and selection
- **Where:** `wp1/kit-gallery-gui3.png` (the focused "Server address" looks like a validation error; focused cards look like the danger state). `wp3/after/menu3-toasts.png` (the focused Zoom row). `wp2/after-focused/0009`.
- **What's wrong:** Colour use and accessibility. The same red means focus, selected, error and danger, so a keyboard user cannot tell "I'm here" from "this is wrong".
- **Change:** Use a two-tone ring. The inner ring is 2 dpx `n950 @ 0.92`, offset 2 dpx from the control. Outside it goes a 3 dpx soft `red500 @ 0.45` glow (σ 2). Reserve a solid `danger #F43F5E` 1.5 dpx border plus a ⚠ icon for errors only. This meets WCAG 2.4.13's "3:1 change between focused and unfocused pixels" on any surface, light or dark ([W3C](https://www.w3.org/WAI/WCAG22/Understanding/focus-appearance), [Soueidan](https://sarasoueidan.com/blog/focus-indicators/)).
- **Owner:** kit (Tokens `focusRing`, every kit component).

#### 3. Enforce the red budget: one red per view
- **Where:**
  - Dialogs with a red "Done": `wp4/after/wp4-crosshair-editor.png`, `wp4-player-cards.png`, `wp4-benchmark.png`, and the HUD editor dock.
  - Schematics loaded card (`wp4-schematics.png`), with six reds: left bar, tint gradient, icon tile, "Place here", "Unload" text and the "Loaded" badge.
  - Profiles (`menu3-profiles.png`): tinted row, slant bar, ACTIVE badge and red Create.
  - FPS settings: 6 red slider fills.
- **What's wrong:** Hierarchy collapses, which is DESIGN principle 3 violated again.
- **Change:**
  - "Done", "Got it" and "Close" become **Secondary**. Primary red is reserved for commit verbs (Send, Wear, Place here, Continue, Play).
  - Schematics loaded card: keep the 2 dpx slanted edge and the "Place here" primary. The tint goes from `red900@.35` to `accentSurface@.15`. The icon tile becomes neutral `n250`. "Unload" becomes Ghost with a danger colour on hover only. "Loaded" becomes a neutral badge.
  - Slider fill becomes `n800 → n900`; red (`red500`) appears only on the knob ring while hovered, dragged or focused.
  - Add a gametest that counts pixels whose hue is 350–10°, saturation > 0.5 and value > 0.4, and fails above 8% of window pixels.
- **Owner:** kit (Slider), panels, hub.

#### 4. Toasts cover chrome and bleed content through
- **Where:** `wp3/after/cosmetic-wardrobe.png` (over Link the shop / Shop / ×). `wp3/after/menu3-toasts.png` (over List/Cards/Compact and the Zoom toggle, with "Cards Compact" visible *through* the toast).
- **What's wrong:** Depth and lighting consistency, plus occluded controls.
- **Change:**
  - Raise the toast fill to `n300 @ 0.97` (it is about 0.85 today).
  - When a screen is open, compute a "safe lane": y starts at `headerBottom + 8 dp`, so x and y in the menu start below the 44 dp header row. If the screen exposes no header rect, fall back to bottom-right with 16 dp insets.
  - Cap width at 280 dp.
  - Add a mouse-proximity fade: when the cursor is within 24 dp, alpha goes to 0.25 and the timer pauses.
- **Owner:** kit (`util/Notifications`).

#### 5. Off-state toggles and tracks fail non-text contrast
- **Where:** every list and settings row (`evade-menu.png`, `evade-menu-settings.png`) and the launcher toggles (`after-2x/10-instances.png`).
- **What's wrong:** Contrast. The off track `n150` on a row of about `n200` is roughly 1.1:1, so the switch reads as a floating grey dot.
- **Change:**
  - Off track becomes `n400 #2E323B` plus a 1 dpx `white@.10` inner border, with knob `n900`. That is ≥ 3:1 for the track boundary against the row ([WCAG 1.4.11 toggle discussion](https://lists.w3.org/Archives/Public/w3c-wai-ig/2023OctDec/0101.html)).
  - Add a 6 dp "O" glyph at `n700` inside the off track and a "|" glyph in the on track, so state is not colour-only.
  - Make the launcher match.
- **Owner:** kit (Toggle), launcher.

#### 6. Emote wheel: give it a stage, align the selection, show names
- **Where:** `wp3/after/menu3-emote-wheel.png`
- **What's wrong:** Depth, at-a-glance clarity and alignment.
- **Change:**
  - **Backdrop:** a scrim of `n0@.45` plus the vanilla blur. Suppress HUD layers while the wheel is open (fade them to 0 over 120 ms).
  - **Selection:** replace the detached arc with an annular wedge drawn with the SDF annular-sector mode. Inner radius 70 dp, outer 178 dp, angular span 45° minus a 2° gap. Fill `accentSurface`, with a 2 dpx `red500` outer edge exactly on r = 178. The hovered slot grows +6 dp outward on `spring.playful`.
  - **Dead zone:** r < 40 dp.
  - **Labels:** the slot name appears in TINY n800 under each thumbnail on hover. Number chips are 14 dp circles, `n250` background with `n900` text, at radius 190 dp.
  - **Thumbnails:** render them with the *player's* skin (the wardrobe preview path) at 2× resolution.
  - **Centre:** remove the "Click or let go to play" sub-line after the 3rd use (it becomes a one-time hint).
- **Owner:** hub (EmoteWheelScreen).

#### 7. Ship a modern default HUD preset (Obsidian HUD)
- **Where:** every in-game shot (`menu3-emote-wheel.png`, `wp4-hud-editor.png`). The ArrayList is red pixel text on per-line black slabs, and the coords and FPS are pixel font on boxes with a red top hairline.
- **What's wrong:** Overall appeal and type consistency. This is the most-seen surface and the most 2015-looking one.
- **Change:**
  - New installs default to: smooth font (BODY 9 dp equivalent, at a 2× oversample atlas), text `n950`, a 1 dpx soft shadow at 35%, and panels `n100 @ 0.62` r 4 dp with no border.
  - ArrayList: names in `n900`, with a 2 dpx slanted `red500` tick to the right of each name instead of red text, and the panel as one continuous plate with a 2 dp gap between lines (not per-line slabs).
  - Keep "Classic HUD" one click away in the wizard's Style step.
  - Cost: text is cached by HudCache and the shapes are texture quads, so it stays within the ≤ 0.15 ms budget (no SDF needed; this is the "Lite HUD" path with new colours).
- **Owner:** kit (HudDraw panel styles), with a one-line default in ClientSettings.

#### 8. HUD editor: rest outlines, collision-aware chips, an opaque anchored popover
- **Where:** `wp4/after/wp4-hud-editor.png`, `-selected.png`, `-add.png`, `-help.png`
- **What's wrong:** Empty states, overlap and iconography.
- **Change:**
  - **At rest:** every widget gets a 1 dpx `white@.16` dashed rect (4 on, 3 off) with r 3 dp. The world is dimmed to `n0@.25`. Hide world overlays (schematic boxes and the world border show as cyan lines) while editing.
  - **Readout chip:** placed 6 dp *above* the selection. If that collides with the screen top or another widget, flip below; then left or right.
  - **Add widget:** popover fill `n300 @ 0.98`, anchored to the Add button: bottom edge = dock top − 8 dp, x centred on the button, 320×380 dp. Add category tabs (Info, Combat, Movement, World, Social, Custom), a per-widget glyph from ModuleIcons, and a 0.75× live preview on hover in a 96 dp right column.
  - **Shortcuts modal:** the chip column width is `max(chip) + 16 dp`, not a fixed 230 px. Add a close ×. Apply the scrim to the HUD layer as well.
- **Owner:** panels (HudEditorScreen).

#### 9. Material List responsive bug and number alignment
- **Where:** `wp4/after/wp4-materials-854.png` (the "ITEM" and "NEEDED" headers overprint into "INEEDED", and the item-name column is gone). `wp4-materials.png` (the LEFT column digits sit 4 px above the other columns).
- **What's wrong:** Alignment.
- **Change:** Column min-widths: ITEM 140 dp, the numeric columns 56 dp each. Below 600 dp of width, drop PLACED and show it as `placed/needed` in a secondary line. Centre the LEFT number and its 2 dp bar as one group on the row's optical centre. Use `drawTabular` for every numeric cell (the "11" in LEFT is visibly wider-tracked than the "11" in NEEDED).
- **Owner:** panels.

#### 10. Setup wizard: scale the hero and fill the stage
- **Where:** `wp4/after/wp4-setup-styles-854.png` (the cards are pushed below the fold; only icons are visible). `wp4-setup-styles.png` (a void of about 300 px under the cards; no selected state visible).
- **What's wrong:** Type scale, density and empty space.
- **Change:**
  - DISPLAY becomes `clamp(20 dp, 0.052 × windowH, 28 dp)`.
  - The window title "Welcome to Evade" drops to a CAPS eyebrow (7 dp, n700) above the DISPLAY question, so there is one headline, not two.
  - Cards stretch to `windowH − header − footer − 24 dp` (min 150, max 240). The icon becomes 32 dp inside a 72 dp circle, and the selected card gets `accentSurface`, a 2 dpx slanted edge and a check badge in the top-right (16 dp).
  - At width < 640 dp, use a 2×3 card grid with the description truncated to 2 lines.
  - "Continue" stays Primary but is labelled "Keep current mods" when nothing is picked (and is then Secondary).
- **Owner:** panels.

#### 11. Title tooltips must never cover a card or survive the handoff
- **Where:** `wp2/after-focused/0007, 0012, 0013, 0019`, `wp2/after-suite/0015`
- **What's wrong:** Overlap and motion.
- **Change:**
  - For title CTAs, drop the floating tooltip entirely. Show the hint as an inline 7.5 dp n700 sub-line that fades in *inside* the hovered CTA, under its label (the xl button is 36 dp tall, enough for a 2-line stack).
  - Elsewhere, place kit tooltips above the target with 6 dp clearance and collision-test them against all title cards.
  - Kill every tooltip on screen exit and handoff (`dur.fast`).
- **Owner:** title.

#### 12. Art-direct the panorama behind the logo
- **Where:** `wp2/after-focused/0003` (a block sprite behind "D"), `0005` (behind the E mark), `0007` (top-left).
- **What's wrong:** Visual hierarchy. Background detail competes with the logotype.
- **Change:** Add a "logo stage": a radial dithered `n0 @ 0.55 → 0` behind the logo, with a radius of 0.7 × logo width horizontally and 1.6 × logo height vertically. Pick the panorama yaw for each shipped panorama so the brightest high-frequency region sits in the lower thirds. Set the panorama veil to 0.30 as the spec says. The current shots are still very dark (mean L* about 12); the warm under-light from §7.1 is missing.
- **Owner:** title.

#### 13. Title side columns: equal, aligned and alive
- **Where:** `wp2/after-focused/0001`, `0003`
- **What's wrong:** Alignment and empty states.
- **Change:**
  - Both columns top-align to the logo cap line (y of the "E" top) and bottom-align to the Quit baseline. Distribute card heights to fill: left column profile 80 dp plus What's New flex; right column Your Look flex plus Continue Playing 110 dp.
  - "Your Look": the model fills 85% of the card height on a lit floor ellipse (`red600@.18` additive, 1 dpx ring), replacing the red pill base.
  - "Continue Playing" empty state: replace the two text lines with a 2-row ghost list (skeleton rows at `n250@.5`) plus an "Add a server" Secondary sm button.
  - Footer: the bottom-left icon buttons get kit tooltips and 24 dp hit targets.
- **Owner:** title.

#### 14. Mods list rhythm: one surface, tight columns, gear on demand
- **Where:** `wp3/after/evade-menu.png`, `menu3-3840x2160-gui4.png`
- **What's wrong:** Spacing rhythm and density.
- **Change:**
  - Rows sit on one grouped `e2` surface per section, separated by 2 dp gaps (spec 6.15), with no per-row border.
  - Row height 32 dp (Comfortable 40).
  - Name column = `min(max(nameWidth) + 24 dp, 180 dp)`; the description starts right after it.
  - The gear shows only on hover or focus, or when the module has settings and is on (as an `n600` glyph). The toggle stays.
  - The icon tile shrinks from 28 to 24 dp, with `n250` fill only when the module is on.
  - The net effect is about 25% less ink per row.
- **Owner:** hub.

#### 15. Icon semantics audit
- **Where:**
  - Menu: eye on NoFog, NoRender, Fullbright, Clear Water and Particles; camera on Zoom, Camera Distance and Motion Blur.
  - Replays: camera hero, and "Rename" uses the *move* arrows (`wp4-replay-browser.png`).
  - Wizard: Hypixel uses globe, which is also Server-facing; Building uses cube, which is also Schematics.
  - Players: the generic "users" glyph.
- **What's wrong:** Iconography consistency.
- **Change:** Give each module a unique glyph from the DESIGN §3.11 list:
  - NoFog → `fog-off`, NoRender → `eye-off`, Fullbright → `sun`, Clear Water → `droplet`, Particles → `sparkles`
  - Camera Distance → `camera-orbit`, Motion Blur → `blur`, Zoom → `zoom-in`
  - Replays → `film`, Rename → `pencil`, Building → `trowel`, Hypixel → `server`
  
  Add a lint test: no glyph used by more than 2 modules in the same category.
- **Owner:** hub (ModuleIcons), kit (Icons).

#### 16. Label the sidebar "Tools" grid
- **Where:** `evade-menu.png` (the 8 icon tiles).
- **What's wrong:** At-a-glance clarity. These are mystery icons.
- **Change:** Use a 2-column list of 24 dp rows with a 16 dp icon and a LABEL caption: HUD Layout, Keybinds, World Map, Schematics, Search, Servers, Screenshots, Wardrobe. Below 1100 dp of window width, collapse to icons with tooltips.
- **Owner:** hub.

#### 17. Keep the location visible on deep pages
- **Where:** `evade-menu-settings.png` ("All mods" loses its selected state inside Zoom).
- **Change:** Keep the parent nav item selected at 60% accent strength. Add a breadcrumb in the header: "All mods ›" in LABEL n700 above the Zoom HEADLINE. Back goes to the remembered scroll position.
- **Owner:** hub.

#### 18. Settings copy and control consistency
- **Where:** `menu3-settings-zoom.png`
- **Change:**
  - Use sentence case everywhere ("Zoom key", "Scroll to zoom", "Remember scroll level").
  - Use one canonical segment order, Hold \| Toggle.
  - Modifier chips (Ctrl/Shift/Alt) become checkbox-chips that show a check glyph when on and sit *after* the key chip: `[ C ] + ⌃ ⇧ ⌥`.
  - The key-conflict chip's warn outline gains a tooltip "Also bound to: …" (it exists in the kit gallery but is not wired here).
- **Owner:** hub (SettingsPage), plus a one-time copy pass over Setting names.

#### 19. Anchor the colour picker
- **Where:** `wp3/after/menu3-colorpicker.png`
- **Change:**
  - Anchor 8 dp from the swatch trigger, flipping to fit.
  - Dim the parent to 35% with a 0.985 push-back (§4.7).
  - Clamp the SV handle *inside* the square with a 7 dp inset. Handles are a 14 dp ring filled with the current colour.
  - The preview chip becomes old/new split halves.
  - Recent placeholders become 50% smaller dashed squares, or are hidden until the first pick.
- **Owner:** hub (ColorPicker).

#### 20. Mod browser chrome
- **Where:** `wp3/after/menu3-modbrowser.png`
- **Change:** Implement §7.8:
  - Browse/Installed becomes a header tab with a count.
  - Search, Sort ▾ and Categories ▾ sit on one row.
  - Only the *active* category chips show, each with an ×.
  - Each row gets a Secondary sm "Install" button at its right edge, which becomes a progress button and then "✓ Installed".
  - Replace the hard-clipped chip row with a 24 dp edge fade and a chevron.
  - Icons get r 6 dp masks; today the pixel-art icons have square corners while their tiles are rounded.
- **Owner:** hub.

#### 21. Wardrobe framing, try-on and toasts
- **Where:** `wp3/after/cosmetic-wardrobe.png`
- **Change:**
  - **Card camera:** frame the cosmetic's bounds plus 12% padding. For capes and back items, rotate the player 160° so cape *and* shoulders show. Use the player's skin, not the mannequin.
  - **Selection:** clicking a card previews it on the stage with a "Previewing · Esc to revert" chip; Wear commits.
  - **Rarity:** replace the 10 dp gold diamond in the top corner with a floor glow in the rarity colour plus a 12 dp gem next to the name.
  - **Stage:** the "Regular" chip moves off the floor ring, to top-left with 12 dp insets. Use the empty top-left of the stage for a slow ±12° auto-sway, which is already specced.
- **Owner:** hub.

#### 22. Shrink-to-content windows and real empty states
- **Where:** `wp4-schematics.png`, `wp4-materials.png`, `menu3-profiles.png`, `wp4-replay-browser.png`, `wp4-player-cards.png`
- **What's wrong:** Empty space reads as unfinished.
- **Change:**
  - Panel windows size to `clamp(280 dp, content + chrome, 0.86 × screenH)`, and grow with `spring.smooth` when content arrives.
  - Profiles: show a drop-zone card "Paste a profile code or create one" as the second row.
  - Replays: hide Delete, Rename, Queue render and Watch until a row is selected (they appear with a 150 ms fade). The empty state gains a Primary "How to record" or "Start recording" action.
  - Players: drop the duplicate footer line "Nobody else is in the tab list".
- **Owner:** panels, hub (Profiles).

#### 23. One chrome dialect for windows and dialogs
- **Where:** compare `wp4-keybinds.png` (window) with `wp4-player-cards.png` and `wp4-benchmark.png` (dialog), and `wp4-crosshair-editor.png` (no ×).
- **What's wrong:** Depth, lighting and consistency.
- **Change:** Every Evade surface uses: header height 56 dp, a 32 dp icon tile, HEADLINE 18 dp, an optional SMALL subtitle, right actions, and a 24 dp close × (always present). The divider is a fade line `white@.06`. Dialogs keep e5 elevation, but their fill becomes `n300` (not about #272A32) so the hue matches the window family. Footer height is 56 dp with right-aligned actions.
- **Owner:** panels (EvadePanelScreen, EvadeDialog), kit (Window and Modal).

#### 24. Size the single-input dialog to its content
- **Where:** `wp4/after/wp4-server-prompt.png` (840 px wide for one field; 80 px dead gap above the actions).
- **Change:** Max width 440 dp (spec 6.13). Helper line to actions gap 20 dp. The title icon tile should reflect the request type (a pencil for a text prompt), not a globe.
- **Owner:** panels.

#### 25. Keybinds: lead with what matters
- **Where:** `wp4/after/wp4-keybinds.png` (118 identical dashed chips; rows 1380 px wide).
- **Change:**
  - Default filter: "Bound + conflicts". The "All keys" tab shows a count.
  - Group rows by category with a 16 dp icon in each section header.
  - Two-column layout at ≥ 1100 dp. Row max width 520 dp, with the key chip 16 dp after the name column, not at the far edge.
  - Conflicting rows get a ⚠ chip and sort first inside each group.
- **Owner:** panels.

#### 26. Launcher red diet and a real account card
- **Where:** `launcher/after-2x/04-home.png`, `look/70-light-home.png`, `after-1x/22-small-1280x720.png`
- **Change:**
  - Manage account becomes a neutral Secondary; add-friend becomes an Icon button.
  - Open-link tiles become ghost icons in `n700`. The "EVADE CLIENT v2.0.1" pill becomes a neutral outline. NEW stays red.
  - **Avatar:** render the active account's skin as a 3D bust with the in-game rim light. If it is unavailable, use a neutral head silhouette at 40% instead of a grey full body.
  - **Server tiles:** use the server's favicon, or one neutral tile with a monogram in `n900`. No per-server red/blue/green fills.
  - **Icon rail:** 11 px labels under each icon at window width ≥ 1280. The top utility icons get tooltips and are grouped in one segmented chip.
- **Owner:** launcher.

#### 27. Launcher and game tokens should match
- **Where:** compare `launcher/after-2x/10-instances.png` with `wp3/after/evade-menu.png`.
- **What's wrong:** The radii already match (launcher cards are about 24 px, and the game's r.lg 12 dp is 24 dpx at 2×). The type and components do not. The launcher uses Bold 700 for row titles; the game uses SemiBold 600. The launcher's "Changed: applied the next time…" message is bare yellow text, where the game uses a toast or callout. The launcher's selected list item uses a solid tinted box; the game uses the gradient accent surface.
- **Change:** Share a `tokens.json` exported from `Tokens.java` and consumed by `installer/` at build time (colours, radii, type weights). Port the callout component (icon, tinted @.14 background, 1 dpx border) to the launcher for "Changed…".
- **Owner:** launcher, kit.

#### 28. Splash step label and calmer speed lines
- **Where:** `wp2/after-focused/0026_wp2-splash-2_45.png`
- **Change:**
  - Add the §7.2 step label: "Loading resources · 62%" in SMALL n700 with tabular digits, 14 dp under the bar.
  - The diagonal speed lines (about 1 px, red, long) read as screen scratches at 1080p. Shorten them to 18–40% of the screen, give them a 0→1→0 alpha profile along their length, and draw them at ≤ 3 per second.
  - The comet head should be an additive glow (σ 4 dp), not a white segment.
- **Owner:** title (SplashScene).

#### 29. Classic theme is still "Modern with square corners"
- **Where:** `wp2/after-focused/0012_wp2-title-classic.png`
- **Change:** Implement the spec's vanilla bevel: `#C6C6C6` chrome, a 2 dpx white top-left and `#555555` bottom-right bevel, `#373737` slots, the pixel font and 0 radii. Otherwise the theme switch looks like a bug.
- **Owner:** kit (Theme), title.

#### 30. Reduced-motion and Light Effects variants look identical to Full
- **Where:** `wp2/after-focused/0011` and `0013` vs `0001`.
- **Change:** The visual difference is correct (motion), but Light Effects should visibly drop the glow and blur: a flat `n0@.55` veil, no logo glow, no embers. Add a 1-frame diff assertion in the gametest so these toggles cannot silently no-op.
- **Owner:** title.

---

### 3. Cross-screen consistency problems

1. **Two chrome dialects.** Window vs dialog (fill hue, divider, close ×, header height), plus a third in the HUD editor's floating modals. See fix 23.
2. **Three selected-state languages.**
   - Sidebar: gradient plus a slanted bar.
   - Profiles and schematics rows: full red tint plus a slanted bar plus a badge.
   - Launcher list: tinted box plus a slanted bar.
   - Wardrobe card: lighter fill.
   - Wizard card: none.
   
   Pick one: `accentSurface` gradient (left 15% → 0) plus a 2 dpx slanted edge, and nothing else.
3. **Header actions vary.** Text-plus-icon ghost buttons (Schematics: Refresh, Open folder), Secondary buttons (Material List: Copy list), plain text (Replays: Share links) and a disabled-looking chip (Render queue · 0). Header actions should all be Ghost sm with an icon.
4. **Search fields vary.** 1100 px (menu), 710 px (schematics, material), full width (players, mod browser, add widget). The spec says max 360 dp in toolbars. The Ctrl F hint chip is present in some and absent in others (Players, Mod Browser).
5. **Empty states vary.** A 72 dp circle with an icon (Replays, Players), plain text (Continue Playing), dashed placeholders (Outfits, Recents) and nothing (Profiles, Schematics). Standardise on kit EmptyState plus one action.
6. **Number typography.** Benchmark uses DISPLAY with tabular digits. Material List uses BODY, proportional and mis-baselined. The HUD uses the pixel font. The FPS settings use 1.00 / 100 / 60 with inconsistent decimals. Rule: `MONO_NUM` everywhere, and units in the label, not the value.
7. **Icon semantics drift between products.** In the launcher, the cube means Mods; in game, the cube means Schematics *and* Building. Layers means Instances in the launcher and "Packs" in the instance panel.
8. **The version story.** The launcher says "Evade Client v2.0.1" while the game says "Evade 2.9.2". If these are separate version lines, label them "Launcher 2.0.1" and "Client 2.9.2" so they do not look contradictory.
9. **Motion vocabulary.** The menu window has enter scale and fade, but panels and dialogs appear to pop (no push-back of the parent is visible in any dialog shot), and toasts slide while the HUD-editor popover just appears. Apply §5.2 uniformly.

---

### 4. Five "wow" upgrades that stay cheap

1. **Gooey morphing selection (SDF smooth-union).** The sidebar highlight, segmented thumbs, tab underline and the HUD-editor dock "grow" use `smin(d1, d2, k)` between the old and new rect while gliding, so the indicator stretches like liquid and snaps into place ([Quilez, smooth minimum](https://iquilezles.org/articles/smin)). It costs one extra SDF evaluation in shapes that already exist, under 0.01 ms. Under Reduce Motion it becomes a crossfade.
2. **Cursor-follow key light across the whole window.** One uniform (cursor position in dp) feeds every e1–e3 shape. The top rim brightens toward the cursor x (0.06 → 0.16), and a radial `white@.04` σ = 220 dp sheen drifts across card fills. This is the single cheapest way to make flat dark surfaces feel *lit*: zero extra draws, about 4 ALU per pixel. It is off under Reduce Motion and in Light Effects.
3. **Live player everywhere.** One cached render of the player's skin, used for the title Your Look card, menu footer, wardrobe cards, emote thumbnails and launcher bust. Render once per skin change into an atlas at 2× device resolution and re-render only on equip. Cost is near zero per frame. It makes every screen personal, which beats any generic art ([Steam's "Big Art" direction](https://www.pcgamer.com/games/steams-latest-beta-brings-big-art-to-big-picture-mode-and-steam-deck-and-customizable-screensavers-too/) shows the same idea: let the user's content be the hero).
4. **Evade Glass on hero surfaces.** Edge lensing plus specular on the title cards, dialog shells, emote wheel and editor dock (section 5). It is a menu-only effect that degrades to the current tinted panels.
5. **Equip and enable "ignite".** Turning a module on, or wearing a cosmetic, triggers a 260 ms emissive sweep: a 12° slanted highlight band (the Evade motif) crosses the row or card from left to right, with 6–10 ember particles from the toggle knob. It is pure SDF plus a few sprites, under 0.02 ms, and becomes a 120 ms rim flash under Reduce Motion. It gives the product a signature "feel" moment that is not borrowed from anyone.

All five respect DESIGN §9: none touch the HUD, and the menu stays under 600 shapes.

---

### 5. Glass and signature effects

> In-product name: **Evade Glass**. Never "Liquid Glass" in UI, copy or code identifiers.

#### 5.1 How Apple's Liquid Glass works (2025) and why it reads as "liquid"

What the material is made of:
- **Lensing (refraction).** Apple names lensing as the primary way the material defines itself ([WWDC25 "Meet Liquid Glass"](https://developer.apple.com/videos/play/wwdc2025/219/?time=440)). Community breakdowns model it as a convex bevel. A height profile near the edge produces a displacement map that bends the blurred backdrop outward at the rim, while the centre stays nearly undistorted ([Prismal TECHNICAL.md](https://raw.githubusercontent.com/styropyr0/Prismal/master/TECHNICAL.md), [liquid-glass-sandbox "how it works"](https://ricardious.github.io/liquid-glass-sandbox/how-it-works)). Open GLSL implementations use a rounded-rect SDF plus a pill-shaped bevel height field, biconvex refraction, per-channel dispersion and Fresnel ([@ybouane/liquidglass shaders](https://cdn.jsdelivr.net/npm/@ybouane/liquidglass@1.0.3/src/shaders.ts)). Others use Snell's law against a hemisphere normal in about 120 lines of raw GLSL ([CodePen](https://codepen.io/devyatov/pen/vEgbxzW)), or SDF shapes with smooth-min merges ([Liquid Glass Studio](https://docsearch.algolia.com/mcp/docs/repo/iyinchao/liquid-glass-studio), [liquidGL](https://github.com/naughtyduk/liquidGL)).
- **Specular highlights.** A bright rim light catches the curved edge, typically from the top-left. It moves with interaction, and reportedly with device motion ([STRV](https://www.strv.com/blog/liquid-glass-and-the-future-of-design), [GCN](https://gcn.com/ios-26-ships-across-billion-iphones/21100/); the gyroscope link is unconfirmed by Apple docs).
- **Frosted blur plus saturation** of the backdrop, under an adaptive tint.
- **Adaptive tint and contrast.** The material "is constantly, subtly changing to ensure legibility" and maintains separation from the content layer. It deepens shadows and shifts light or dark depending on what is underneath ([WWDC25 session 356](https://developer.apple.com/videos/play/wwdc2025/356/?time=126), [MobileSyrup](https://mobilesyrup.com/2025/06/10/how-apple-is-making-sure-liquid-glass-as-legible-as-possible/)).
- **Morphing.** Controls merge and split like droplets (SDF smooth union), and shapes are **concentric**: an inner radius equals the outer radius minus the padding ([WWDC25 356](https://developer.apple.com/videos/play/wwdc2025/356/?time=255), [Yaacoub summary](https://yaacoub.github.io/articles/swift-tip/apple-s-new-design-language-wwdc25)).
- **Chromatic dispersion.** A faint R/B fringe in the refraction band, strongest during motion ([STRV](https://www.strv.com/blog/liquid-glass-and-the-future-of-design)).

**Why it reads "liquid" rather than "frosted":** frosted glass is a *uniform* blur. Liquid reads as **thickness**: distortion concentrated at the rim, a highlight that moves, and shapes that flow into each other. Remove the edge refraction and the motion, and you are back to 2020 glassmorphism.

**The criticism and the fixes that shipped.** Reviewers and users reported legibility problems, eye strain and lag ([Engadget](https://www.engadget.com/mobile/smartphones/how-to-adjust-the-liquid-glass-effect-in-ios-261-203634681.html), [Gear Patrol](https://www.gearpatrol.com/?p=940481), [pxlnv](https://pxlnv.com/blog/on-liquid-glass/)). Before release, Apple relied on Reduce Transparency and Increase Contrast in Accessibility. iOS 26.1 then added a **Clear / Tinted** choice in Display & Brightness. Tinted raises opacity and adds contrast ([MacRumors](https://www.macrumors.com/2025/10/20/ios-26-1-transparency-option-liquid-glass/), [TidBITS](https://tidbits.com/2025/10/21/ios-26-1-to-add-optional-opacity-to-liquid-glass/)). There were reported conflicts: Tinted could not be changed while Reduce Transparency or Increase Contrast was on ([BGR](https://bgr.com/2030125/how-to-make-liquid-glass-easier-read-ios-26-1-guide)). NN/g's broader point stands: translucency trades against legibility ([NN/g](https://www.nngroup.com/articles/glassmorphism/)).

**Lessons for Evade:**
- Default to **Tinted**.
- Make the accessibility settings *compose* rather than conflict: Reduce Transparency always wins and forces solid.
- Never put body text on the refraction band.

#### 5.2 Evade Glass: the recipe, where it goes, and legibility rules

**Shader mode `GLASS`** in `evade:pipeline/ui_shape` (ui_shape_glass variant, sampler 0 = backdrop):

```
d      = sdRoundBox(p, half, r)                      // existing
w      = min(10 dp, 0.30*min(half))                  // refraction band width
t      = clamp(-d / w, 0, 1)                          // 0 at rim → 1 inside band
bevel  = 1 - sqrt(1 - (1-t)^2)                        // circular profile; 0 in the flat centre
n      = normalize(gradSdRoundBox(p))                 // outward normal (analytic)
uvOff  = -n * bevel * K_REFRACT                       // K_REFRACT = 6 dp (Tinted 4 dp)
col    = texture(backdrop, uv + uvOff)                // backdrop already blurred
col.r  = texture(backdrop, uv + uvOff*(1+K_DISP)).r   // K_DISP = 0.06, band only (bevel>0.05)
col.b  = texture(backdrop, uv + uvOff*(1-K_DISP)).b
col    = saturate(col, 1.15)
col    = mix(col, tint, tintA)                        // tint = n100 (window) / n300 (popover)
spec   = pow(max(dot(n, L), 0), 8) * bevel * 0.22     // L = towards cursor light (5.3c), else (-0.17,-0.98)
col   += spec + rimTop(1 dpx, white@0.10)
col   += (ign(fragCoord) - 0.5)/255                   // dither (existing)
```

- Five texture taps inside the band, one in the flat centre (branch on `bevel > 0.05`), about 60 ALU. Shape counts do not change.
- Concentric radii: the child radius equals the parent radius minus the inset everywhere (the DESIGN §3.8 nested rule), so morphs look right.

**Modes** (Client Settings → Appearance → Evade Glass):

| Mode | `tintA` | Refraction | Dispersion | Notes |
|---|---|---|---|---|---|---|---|
| **Tinted** (default) | 0.78 (adaptive +0.10) | 4 dp | off | ships on |
| **Clear** | 0.50 (adaptive +0.18) | 6 dp | 0.06 | opt-in |
| **Off** | n/a: solid e1/e2 | none | none | forced by Reduce Transparency, High Contrast, Light Effects, Classic, a shader compile failure, or software GL (llvmpipe/Mesa softpipe detected via the renderer string) |

**Adaptive tint.** Sample the backdrop's lowest mip, or a 1/16 copy, at the panel centre. If the luminance Y > 0.45, add the extra `tintA` from the table and switch the text role from n800 to n900. This mirrors Apple's adaptive behaviour without CPU readback.

**Legibility rules (hard):**
1. Text never sits on the refraction band. The content inset is ≥ `w + 4 dp` (14 dp at most).
2. Measured on the *worst case* (a white sky with the backdrop blurred): primary text ≥ 7:1, secondary ≥ 4.5:1, controls ≥ 3:1. The gametest renders each glass surface over a pure `#FFFFFF` and a `#000000` backdrop and asserts these ratios.
3. Any glass under body copy longer than one line gets a text scrim: a 6 dp-padded `n0@.25` rounded plate behind the paragraph.
4. Reduce Transparency always wins over the Glass mode setting. There is no conflict state (this is the lesson from iOS 26.1).

**Where it goes:**

| Surface | Use | Spec |
|---|---|---|
| Title side cards and secondary CTAs | **Yes, full** | Tinted, refraction 4 dp, specular follows the cursor. Panorama behind gives the best payoff. |
| Title primary CTA | No glass | It stays emissive red (one hero) and gets a glass *rim*: a 1 dpx `white@.22` top. |
| Menu window (e1) | **Rim and edge only** | Large surface: refraction band 6 dp, `tintA 0.86`, no dispersion. Content area is effectively solid. |
| Sidebar highlight, segmented thumb, tab indicator | **Yes: "glass droplet"** | Thumb = glass with a 1.04× lens on the label underneath (magnify via `uvOff = (p - centre) * -0.04`), plus a smooth-union morph while gliding (5.3a). |
| Toggles | Knob only, while dragged | The knob becomes a glass bead (refraction 2 dp) over the track for the drag duration, then settles to a white knob. |
| Toasts | **Menus: yes. In-game: no** | In-game toasts stay `n300@.97` with a rim. No backdrop copy, to protect the HUD budget. |
| Dialogs | Yes, Tinted | Shell glass plus parent push-back (0.985, dim 35%). The body area is solid `n300@.96` beneath text. |
| Wardrobe stage | **Yes, floor** | The stage plate is clear glass over the blurred world, with a lit floor ellipse refracting the plate's edge. The cards stay solid (many cards would cost too much). |
| Emote wheel | **Yes: signature** | Each wedge is glass refracting the live world. The hovered wedge grows and its specular brightens. 8 shapes, under 0.1 ms. |
| HUD editor dock and popovers | Yes | The editor is a screen, not the HUD, so the backdrop copy is allowed. |
| HUD | **Never** | Budget. |

#### 5.3 Signature effects in the same spirit

| # | Effect | Technique | Cost on a mid GPU / on llvmpipe (software GL) | Fallback |
|---|---|---|---|---|---|---|---|
| a | **Gooey indicators** | During a glide, draw the indicator as `smin_poly(dOld, dNew, k = 8 dp)` with both rects in the vertex params ([Quilez smin](https://iquilezles.org/articles/smin)). Also for dock growth and toast stack merge (×N). | +1 SDF per indicator: ~0 / under 0.05 ms | Plain spring glide (Reduce Motion: crossfade) |
| b | **Cursor key light** | Uniform `lightPos`. The rim highlight peaks at the cursor x, a radial sheen `white@.04` σ 220 dp moves on card fills, and the glass specular in 5.2 uses it. | ~4 ALU/px / about 0.1 ms at 1080p | Fixed top-left light |
| c | **Emissive bloom on accents** | Keep it analytic: each emissive shape (CTA, toggle-on, focus, progress head, logo) also draws a Gaussian SDF halo in `ui_shape_add` (σ 4–10 dp, ≤ 6 on screen). No post pass. | ≤ 6 quads / ≤ 0.1 ms | Halo off (Light Effects) |
| d | **Aurora backdrop** for title/splash when the panorama is off, plus the launcher hero | A 4-colour mesh gradient: 4 moving control points blended with inverse-distance weights plus 2-octave value noise, drawn **at 1/4 resolution** into a cached texture and updated at 15 Hz, then dithered upscale. Colours `n50`, `red950`, `#1A1030`, `n0`. | 1/16 of the pixels / about 0.3 ms at 15 Hz | Static dithered radial |
| e | **Shimmer skeletons** | Mod browser, wardrobe and player-card loading. Rows draw as `n250@.6` SDF bars with a 12°-slanted highlight band (`white@.05`, 120 dp wide) sweeping in 1.4 s on `ease.standard`. | Shapes only / negligible | Static skeleton (Reduce Motion) |
| f | **Ember accents** | Additive point sprites (existing embers) bursting 6–10 particles on equip, enable or level-up, with life 400 ms and drag 0.9. ≤ 24 alive per screen. | Negligible / under 0.05 ms | 120 ms rim flash |
| g | **Pseudo-3D tilt and parallax** (already specced, §4.7) | Affine shear ≤ 1.2° on cards, plus shadow offset opposite the cursor. Add the 3-plane parallax on the title. | ~0 | Off under Reduce Motion |

Priority order is a, b, c, e, d, f. Gooey morph plus key light gives 80% of the "liquid" feeling for almost no cost.

#### 5.4 Technical note (1.21.11): getting a backdrop into `ui_shape`

How vanilla works, verified in the 1.21.11 yarn sources:
- `GuiRenderer.renderPreparedDraws` renders `"GUI before blur"` draws (layers below the blur layer) into the **main framebuffer**.
- It then clears depth and calls `gameRenderer.renderBlur()`, which runs the `blur` post effect **in place on the main framebuffer** (`PostEffectProcessor.render(client.getFramebuffer(), pool)`).
- Finally it renders `"GUI after blur"` draws.
- `GuiRenderState.applyBlur` throws "Can only blur once per frame".
- Batches split when the pipeline, `TextureSetup` or scissor change (`prepareSimpleElement`).

Cheapest backdrop path:
1. **Mixin into `GuiRenderer.renderPreparedDraws`** at `@At(value = "INVOKE", target = "GameRenderer.renderBlur()V", shift = AFTER)`. At that moment no render pass is open, and the main colour attachment holds *blurred world plus blurred pre-blur GUI*. That is exactly the glass backdrop, and the blur is free.
2. Copy it with `RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(mainColor, evadeBackdrop, 0, 0, 0, 0, 0, w, h)`. This is a GPU-side copy with no readback: about 0.05 ms at 1080p and about 0.2 ms at 4K. Requirements:
   - same size and format; recreate on resize by comparing `getWidth(0)` each frame;
   - the source must have the COPY_SRC usage bit, because `GlCommandEncoder` checks `usage() & 2`. Verify the main framebuffer's colour texture usage; if it lacks the bit, use option 3.
3. **Half-resolution variant (preferred at 4K and on low-end):** instead of the copy, run one tiny render pass with our own pipeline, a full-screen triangle sampling the main colour into a half-size `SimpleFramebuffer` (`evade:backdrop_half`) with a 4-tap box. This both downsamples and further blurs. 0.25× the bandwidth. Glass looks *better* slightly softer.
4. **When there is no vanilla blur this frame** (screen without blur, blur option 0, or the HUD-editor screen): inject at the head of `renderPreparedDraws` and copy/downsample the main framebuffer (the world) *before* any GUI draws, then run one 9-tap Kawase pass ourselves into the half-res target. This is our own pass, not `applyBlur`, so the once-per-frame rule is not touched.
5. **Binding:** glass shapes submit with one constant `TextureSetup` that wraps `evadeBackdrop`'s view (LINEAR, CLAMP). Since prepare happens before render, and the texture *object* stays the same while only its contents update before the "after blur" pass, the reference is valid. All glass shapes share one pipeline and one TextureSetup, so they batch together **per layer**.
6. **Ordering:** draw glass shapes in the same layer *before* their text. Text batches in the same layer render after simple elements, so content stays on top.

Risks:
- **Once-per-frame blur.** Never call `applyBlur` for glass. Detect `blurLayer == Integer.MAX_VALUE` and use path 4.
- **GuiRenderer batching.** Glass breaks a batch wherever it interleaves with plain `ui_shape` quads. Keep glass to ≤ 12 shapes per screen and group them in their own z-stratum. Glass *inside* a scissored list (e.g. a glass thumb in a scrolling list) splits batches per scissor, so avoid it.
- **Recursion.** The backdrop includes pre-blur GUI layers. A glass panel must never sit in a layer *below* the blur, or it would sample itself one frame late (a smeared ghost). Assert this in debug builds.
- **Iris.** By the time the GUI renders, Iris has resolved its composites into the main framebuffer, so the copy sees final colour. But some shader packs disable or replace the menu blur, and Iris may wrap framebuffer objects. Test with Iris on and a pack active, and on the "no blur" path. If `copyTextureToTexture` throws, mark glass `broken = true` (the same pattern as `Upscaler`) and fall back to tint-only.
- **Sodium.** It does not touch GUI rendering. Its only relevance is that it frees GPU headroom; no conflict expected.
- **Software GL / old drivers.** The renderer string matches `llvmpipe|softpipe|SwiftShader|GDI Generic`, which forces Glass Off. On macOS (GL 4.1), the vanilla `copyTextureToTexture` path is what vanilla itself uses for depth copies, so it is safe. Still keep the render-pass downsample (option 3) as the default, because it avoids format-match pitfalls.
- **Memory.** A half-res RGBA8 at 4K is about 8 MB, and about 2 MB at 1080p. Free it when no Evade screen has been open for 10 s.
- **Budget check** against DESIGN §9 for the Menu: copy or downsample 0.05–0.15 ms GPU, glass shapes ≤ 0.1 ms. That fits inside the 0.5 ms GPU budget including blur.

---

### Sources

- Apple WWDC25, "Meet Liquid Glass" (219) and "Get to know the new design system" (356): https://developer.apple.com/videos/play/wwdc2025/219/?time=440 · https://developer.apple.com/videos/play/wwdc2025/356/?time=255 · https://developer.apple.com/videos/play/wwdc2025/356/?time=126
- Secondary summaries: [Yaacoub](https://yaacoub.github.io/articles/swift-tip/apple-s-new-design-language-wwdc25) · [MobileSyrup](https://mobilesyrup.com/2025/06/10/how-apple-is-making-sure-liquid-glass-as-legible-as-possible/) · [STRV](https://www.strv.com/blog/liquid-glass-and-the-future-of-design) · [GCN](https://gcn.com/ios-26-ships-across-billion-iphones/21100/) · [pxlnv](https://pxlnv.com/blog/on-liquid-glass/)
- iOS 26.1 Clear/Tinted: [MacRumors](https://www.macrumors.com/2025/10/20/ios-26-1-transparency-option-liquid-glass/) · [TidBITS](https://tidbits.com/2025/10/21/ios-26-1-to-add-optional-opacity-to-liquid-glass/) · [Engadget](https://www.engadget.com/mobile/smartphones/how-to-adjust-the-liquid-glass-effect-in-ios-261-203634681.html) · [BGR](https://bgr.com/2030125/how-to-make-liquid-glass-easier-read-ios-26-1-guide) · [Gear Patrol](https://www.gearpatrol.com/?p=940481)
- Open reimplementations: [Prismal TECHNICAL.md](https://raw.githubusercontent.com/styropyr0/Prismal/master/TECHNICAL.md) · [liquid-glass-sandbox](https://ricardious.github.io/liquid-glass-sandbox/how-it-works) · [@ybouane/liquidglass shaders](https://cdn.jsdelivr.net/npm/@ybouane/liquidglass@1.0.3/src/shaders.ts) · [CodePen GLSL sphere](https://codepen.io/devyatov/pen/vEgbxzW) · [liquidGL](https://github.com/naughtyduk/liquidGL) · [Liquid Glass Studio](https://docsearch.algolia.com/mcp/docs/repo/iyinchao/liquid-glass-studio) · [Codrops WebGPU grid](https://tympanus.net/codrops/2026/09/08/building-an-infinite-liquid-glass-grid-with-three-js-webgpu-and-tsl/)
- Glassmorphism legibility: [NN/g](https://www.nngroup.com/articles/glassmorphism/)
- SDF smooth union: [Inigo Quilez, smooth minimum](https://iquilezles.org/articles/smin)
- SDF text and icons: [Valve, Improved Alpha-Tested Magnification (SIGGRAPH 2007)](https://cdn.akamai.steamstatic.com/apps/valve/2007/SIGGRAPH2007_AlphaTestedMagnification.pdf) · [Red Blob Games, SDF fonts and MSDF](https://www.redblobgames.com/articles/sdf-fonts/)
- Elevation (key plus ambient shadows): [Fluent 2 elevation](https://fluent2.microsoft.design/elevation)
- Accessibility: [WCAG 2.2 Focus Appearance](https://www.w3.org/WAI/WCAG22/Understanding/focus-appearance) · [Sara Soueidan, focus indicators](https://sarasoueidan.com/blog/focus-indicators/) · [Level Access](https://www.levelaccess.com/blog/focus-indicators-wcag-requirements-and-best-practices/) · [W3C WAI-IG on toggle contrast](https://lists.w3.org/Archives/Public/w3c-wai-ig/2023OctDec/0101.html) · [Xbox Accessibility Guideline 101 (text display)](https://devdocs.xbox.com/gaming/accessibility/xbox-accessibility-guidelines/101) · [Game Developer: legible fonts in games](https://gamedeveloper.com/design/legible-font-still-one-of-the-biggest-accessibility-issues-in-games)
- Type: [Inter](https://rsms.me/inter/) · [Blender Inter hinting issue](https://projects.blender.org/blender/blender/issues/112748)
- Launchers and game UI direction: [Steam Big Art beta (PC Gamer)](https://www.pcgamer.com/games/steams-latest-beta-brings-big-art-to-big-picture-mode-and-steam-deck-and-customizable-screensavers-too/) · [Steam UI overhaul (TechRadar)](https://www.techradar.com/gaming/pc-gaming/valve-has-introduced-significant-ui-updates-to-steam-and-gamers-are-thanking-lord-gaben-yet-again)
- Radial menus: [300mind, radial menus in game design](https://300mind.studio/blog/radial-menus-in-game-design/) · [Steamworks radial menus](https://partner.steamgames.com/doc/features/steam_controller/radial_menus) · [UCF radial vs linear menu study (PDF)](https://www.eecs.ucf.edu/~jjl/pubs/Chertoff_final.pdf)

Research note: several primary pages could not be fetched from this sandbox because the network blocked them: m3.material.io, learn.microsoft.com, ricardious.github.io and cdn.jsdelivr.net. The claims attributed to them come from search-result excerpts. Check the shader math against the @ybouane and Prismal sources before implementing. The Minecraft internals in 5.4 were checked against the decompiled 1.21.11 (yarn) `GuiRenderer`, `GuiRenderState`, `GameRenderer.renderBlur` and `GlCommandEncoder.copyTextureToTexture`.

---

<!-- Part 5: docs/gui/CRITIQUE2.md -->

## Evade GUI "Obsidian": third-pass critique (independent re-score)

Stance: strict. A 10 means I cannot name a meaningful flaw. I judged only what is visible in the pass-2 screenshots, not the code or the intent. Paths are relative to `scratchpad/gui/`. "dp" means design px (DESIGN §0.8; 1 dp ≈ 2 device px at 1080p/GUI 2). "dpx" means device px.

Owner areas: **title** (gui/title, EvadeTitleScreen), **hub** (gui/menu, EvadeMenu, wardrobe, emote wheel, mod browser, colour picker), **panels** (EvadePanelScreen, EvadeDialog, other gui/*Screen, replay), **kit** (gui/kit, Tokens, Theme, UiFont, Notifications, HudDraw/HUD presets), **glass** (render/ui, ui_shape shaders, Glass), **launcher** (installer/).

### 0. What changed since CRITIQUE.md

Fixed, and fixed well:
- Menu focus ring is now a white inner ring with a soft red glow (`hub/menu3-keyboard-back.png`).
- Off toggles carry an "O" glyph and on toggles an "I" glyph.
- Slider fills are neutral.
- Settings use sentence case, Hold | Toggle order and a breadcrumb.
- Title columns are equal and aligned. Continue Playing has a skeleton and an "Add a server" button. Title hints sit inline inside the CTA.
- The Classic theme is a real bevel skin.
- The splash has a step label.
- The emote wheel has a scrim and blur, the HUD is hidden behind it, and the slots show the player's own skin.
- The default HUD uses the smooth font.
- HUD editor: dashed rest outlines, Add-widget categories and a preview.
- One dialog dialect with × and icon tile, and "Done" is now Secondary.
- Windows shrink to their content.
- Keybinds default to "Bound" and show conflicts.
- Mod browser rows have Install buttons, and Sort and Categories are dropdowns.
- Colour picker handles are filled with the live colour.
- Wardrobe cards use the player's skin, capes are shown from the back, and the stage chip moved to the top-left.
- The launcher rail is labelled, and "Changed…" is a callout.

Not fixed, or only half fixed:
- Toasts still bleed through and cover the menu.
- The wardrobe preview still does not follow the selection.
- The colour picker is still unanchored and does not dim its parent.
- The panorama sprite still sits behind the logo.
- Launcher server tiles are still multicolour.
- Panels at 854×480 overflow.
- The HUD editor's readout chip and popover still overlap other UI.
- The kit's own focus ring on inputs is still solid red.

Net: the product moved from about 6.6 to about **7.8**. The remaining gap is mostly at the extremes: small windows, in-game surfaces, replay, and states the screenshots barely cover.

---

### 1. Scores

| Area | Score | What keeps it from 10 |
|---|---|---|
| **Title + splash** | **8.5** | (1) A panorama block sprite sits behind the wordmark at 4K (behind "DE", `title/shots/0003`) and on top of the tagline at 1366×768, where the "Y" of "YOUR" is occluded (`0007`). The logo stage is still not art-directed. (2) Responsive gaps. At 1366 the Your Look card disappears, so the columns are unequal (left 2 cards, right 1) and What's New truncates to "Baby Turtle and Poc…" (`0007`). At 1080 GUI 3 both side columns vanish, leaving two black voids about 600 px wide (`0002`). (3) Dead space. The bottom 20% of the screen is empty, What's New has about 140 px of void under its bullets, and the profile card has about 40 px of dead space under "Offline profile" (`0001`). (4) Your Look is still a small figurine about 220 px tall on a dark pill. (5) Classic: Multiplayer, the three tiles and Quit are grey on grey at about 1.6:1 (`0015`). (6) Splash: the logo sits in the top 40%, the step label is SMALL at about 11 px, and the bottom 55% is empty (`0029`). |
| **Menu (mods list)** | **8.5** | (1) Sidebar Tools labels truncate: "Schemati…" and "Screensh…" at GUI 2 and 3 (`hub/menu3-list-gui2.png`). (2) At 854×480 the CAPS glyphs break: "PINNED" renders as "PINNEC", "VISUALS" as "VISLALS", "VIEW" as "VIE\\" and "118" as "11ε" (`menu3-854x480.png`). (3) The description column still starts at a fixed x of about 804, so after "Zoom" there is a gutter of about 180 px. (4) The selected sidebar item stacks a red border, a gradient and a slant bar (three signals). (5) Compact view shows the gear on every row, and its icons repeat (Scoreboard and Tab Tweaks; Inventory Blur and Chunk Borders) (`menu3-compact.png`). (6) Classic: section headers and descriptions are about 1.8:1 on light grey (`menu3-classic.png`). (7) Cards view leaves two-thirds of the Pinned row empty. |
| **Settings page** | **8.0** | (1) Two Hold \| Toggle controls on one page: the "Toggle key" row segment and the "Mode" row. This reads as a bug (`menu3-settings-zoom.png`). (2) The empty key chip is a dashed "—" box with no "Set key" affordance, and the Ctrl/Shift/Alt chips look like plain text rather than toggles. (3) The conflict chip "⚠ C" gives no inline reason. (4) At 854 "OPTIONS" breaks into "OPTICI-S" (`menu3-854x480-settings.png`). (5) At 4K the tooltip repeats the row's own subtitle and overlaps the header divider (`menu3-3840x2160-gui4-settings.png`). (6) Five red toggles plus a red header toggle on one page. (7) Jargon copy: "Ease Out Back". (8) `menu3-settings-client.png` captures the mods list, not Client Settings, so the Client Settings page is unverified. |
| **Wardrobe** | **7.5** | (1) The stage still shows the worn item, not the selected one: Hearthfire is selected but the chevron cape is shown (`menu3-wardrobe-capes.png`), and Circuit Crown is selected but the witch hat is shown (`-hats.png`). (2) The equipped card still has a red slash floating about 14 px inside its top-left corner, detached from the edge (`-hats.png`, `-tall.png`). (3) Pet cards frame the player bust, so the pet is about 8% of the card, and in row 2 only heads show (`-tall.png`). (4) Stage framing is inconsistent: the glass run crops the head and legs (`glass/wardrobe-full-1920-gui2.png`). (5) Header actions mix a text button ("Link the shop") with a Secondary button ("Shop"). (6) "Owned" chips on every card are noise, and the Outfits row is six dashed boxes. |
| **Emote wheel** | **8.0** | (1) In Full mode the wedges are puffy, uneven blobs with irregular gaps, while the Off mode renders clean annular sectors (`menu3-emote-wheel.png` vs `glass/emotes-off-1920-gui2.png`). The material is degrading the geometry. (2) The selection arc covers only part of the outer edge and sits inside the rim at its top end (wedge 2, wedge 7). (3) The hover label "Drum Solo" sits on the wedge's bottom edge, crosses the gap, and repeats the centre title. (4) The thumbnails are near-identical standing poses, so emotes are hard to tell apart at a glance. (5) Number chips are about 10 px tall. (6) "Click or let go" is still always shown. |
| **Mod browser** | **8.0** | (1) The hover screenshot is pixel-identical to rest, so there is no visible row hover (`menu3-modbrowser-hover.png`). (2) In the Featured card's Install button, the "+" sits 60 px from its label, while the row buttons use about 25 px. (3) The "MOST POPULAR" header is 12 px under the Featured card and sits 16 px left of the card content edge. (4) The download count uses a cube icon. (5) The Featured card has about 70 px of void and a red wash, and its "FEATURED" eyebrow is red, which makes a second accent next to the tab underline. (6) "Installed" shows no count. |
| **Colour picker** | **7.5** | (1) Not anchored: the trigger row ("Text Color") is off-screen, the picker cuts descriptions mid-word ("Lower lets more of t"), and the parent is not dimmed (`menu3-colorpicker.png`). (2) The "Chroma" label butts against the hex field with 0 px gap. (3) There is no old/new split preview. (4) "Text Color" (US spelling) here, while the kit uses "Colour". (5) The swatch row opens with three reds. |
| **Panels and dialogs** | **7.5** | (1) At 854×480 panels render at 2 dpx/dp and overflow. Setup cards show only their top 60 px; Material List shows half of one row; the Schematics card is cut mid-controls (`panels/r3/*-854.png`). (2) Truncated headline "HUD mods in thi…" (`replay/evade-replay-hud-mods.png`). (3) Replay is a different product: pixel-font playback hints print over the chat line, "Clear path" overlaps "Next marker", and the editor is a grid of "Label: value" cycler buttons (`replay/*`). (4) Every focused text input has a solid red outline, so the Cloud Backup passphrase plus its warning line reads as an error. (5) Red misuse: Shader Packs shows a red ✕ icon for "Off" and a red Apply with nothing to apply; Material List shows five red ⊗ icons. (6) Setup Tune's changed-settings list is clipped by the footer; Setup Tips leaves a grid hole (3+2). (7) The confirm dialog has no icon and no ×, and a parent dropdown draws over it (`glass/dialog-full-1920-gui2.png`). (8) Waypoint rows show four text actions each, and Delete is not danger-styled. |
| **HUD editor** | **6.5** | (1) At 854×480 widgets collide: the ArrayList, potions, keystrokes and armour overprint into "HUD W oggle" (`r3/wp4-hud-editor-854.png`). (2) The readout chip covers the CPS widget completely and does not flip (`-selected.png`). The selection handles go off-screen at the top. (3) The Add-widget popover sits on top of the dock; dock labels bleed through, and "Done" peeks out (`-add.png`). (4) World-border and chunk lines still cross the world. (5) Duplicate icons in Add widget (clock for both Clock and Day Counter; three identical "Custom Text" rows). The preview pane is half empty. |
| **Default HUD (in-game)** | **6.5** | (1) Panels are `n100@.62`, which picks up the sky and reads as washed slate blue (#45536E) rather than obsidian (`kit/kit-hud-obsidian.png`). (2) Smooth text has a hard, almost full-strength offset shadow, against the spec's 1 dpx at 35%. (3) The ArrayList panel is flush to the right edge with 0 px margin; the red ticks are clipped by the screen edge and touch the text; the EVADE wordmark sits on the panel top. (4) The left chips are three different widths with ragged edges. (5) At 854 the ArrayList and keystrokes overprint (`replay/evade-replay-pov.png`). (6) Pixel-font vanilla and third-party toasts still appear in-game next to Evade toasts (`replay/evade-replay-start.png`). |
| **Launcher** | **8.5** | (1) Server tiles are still red, blue and green fills (`launcher/2x/04-home.png`). (2) The account bust is a flat 2D front sprite with a 1 px red stroke on its right edge only. That reads as misregistration, not rim light (`look-2x/70-light-home.png`). (3) Four unlabeled top-left utility icons. (4) Version labels disagree: Home says "EVADE CLIENT · 2.0.1", Game says "Client 2.3.0", Settings says "Launcher 2.4.0" or "2.7.2", and the game says 2.9.2. (5) The hero has about 140 px of void between "Up to date" and PLAY, and the carousel dots float 55 px below PLAY's centre line. (6) News titles truncate ("deep…"). (7) The Game overview's Crashes card is about 70% void. (8) The crash state shows two red primaries (PLAY and "Switch it off and play"). |
| **Evade Glass (material)** | **7.5** | (1) On large surfaces it is invisible: the menu at Full, Lite and Off is practically identical (`glass/menu-*-1920-gui2.png`). (2) Over white it becomes flat grey plastic with a smudgy grey halo shadow (`probe-white-full.png`). (3) Secondary text contrast sits right on the floor, 4.60 to 4.99:1 (`glasstest-latest.log`). (4) The rim shows dark notches wherever high-contrast lines cross it, and a smeared ghost of the "G" probe sits inside CARD (`probe-pattern-full.png`). This reads as dirt, not lensing. (5) The emote wedges are distorted (see above). (6) The morph is a stretched rect without a neck, and the slant bar stays behind (`morph-sidebar-mid-1920-gui2.png`). (7) The probe dock is solid. (8) The backdrop is captured twice per frame. (9) The parent is not dimmed under glass dialogs, and there is a z-order bug. |

**Overall: about 7.8/10** against the owner's bar. It is clearly the most polished Minecraft UI I have seen in menus at 1080p and 4K. It is not yet a 10 anywhere, and the in-game surfaces (HUD, HUD editor, replay) and the 854×480 extreme pull it down most.

---

### 2. What still separates each area from a 10 (ordered fixes)

Within each area, fixes are ordered by visible impact.

#### 2.1 Title + splash (title)
1. **Logo stage.** `title/shots/0003`, `0007`, `0016`. The panorama's block sprite sits behind or on the logo and tagline.
   - Add a radial dithered plate `n0@0.55 → 0` centred on the logo: horizontal radius 0.75 × logo width, vertical radius 1.8 × logo height.
   - Pin a per-panorama yaw so no tile edge brighter than L* 35 lands inside the logo plus tagline box plus 24 dp.
   - Add a gametest that samples luminance variance in that box and requires it below 0.004.
2. **Responsive ladder.** `0002`, `0007`.
   - At window widths ≥ 1100 dp: three columns. 820–1100 dp: one side column that stacks Profile, Your Look (compact 64 dp row) and Continue Playing, with What's New collapsed into a chip in the footer ("What's new v2.9.2" already exists in portrait). Below 820 dp: the portrait layout.
   - Never drop Your Look before What's New.
   - At GUI 3/1080, fill the side voids by switching to the 820 dp tier instead of hiding both columns.
3. **Kill the truncation in What's New** (`0007`). Clamp bullets to 2 lines, and allow the card to grow to its content instead of truncating the second bullet with "…".
4. **Vertical rhythm** (`0001`).
   - Centre the whole stage on the optical centre, at y = 0.46 × H. Today the bottom 21% is empty.
   - Profile card height should be content + 24 dp (it is about 40 px too tall).
   - What's New: put the date and changelog link 16 dp under the last bullet, and let the card height follow its content, with the column bottoms aligned by stretching Continue Playing instead.
5. **Your Look hero.** Give the model 88% of the card height (about 300 px at 1080), add a 3/4 turn with idle sway of ±10° at 0.2 Hz, and replace the dark pill with a lit floor ellipse (`red600@.18` additive, 1 dpx `white@.10` ring).
6. **Classic contrast** (`0015`). Classic button labels should use vanilla `#E0E0E0` on `#6F6F6F`, or `#404040` on `#C6C6C6`, either way at least 4.5:1. Quit and the tiles currently use about `#9A9A9A` on `#8B8B8B`.
7. **Splash composition** (`0027`–`0031`).
   - Move the logo to y = 0.42 H.
   - Bar width 420 dp, with the step label in LABEL (8 dp), not SMALL.
   - Put the tip 28 dp under the label.
   - Add the aurora backdrop (CRITIQUE §5.3d) at 1/4 resolution so the bottom half is not black. It is a static radial under Reduced motion.
8. **Footer.** The three bottom-left icons are 16 px glyphs with no visible container. Give them 28 dp hit plates `n200@.6`, and right-align the copyright to the card column edge (x = 1832 at 1080), not the screen edge.

#### 2.2 Menu: mods list (hub)
1. **CAPS glyph breakup at 854** (`hub/menu3-854x480.png`, `-settings.png`). In Compact mode, render CAPS at 8 dp (LABEL) with tracking +0.4 instead of 7 dp with +0.9. Snap each glyph origin to an integer device px after tracking; the broken "N" and "U" come from fractional advances. Add "PINNED VISUALS OPTIONS 118" to the legibility gametest at 854/GUI 1.
2. **Tools labels truncate** (`menu3-list-gui2.png`). Rename the labels to "Schematics" and "Screenshots", and make the grid `[icon 16][label]` with a column width of `max(label) + 28 dp`. Below 1100 dp, drop to one column (8 rows of 24 dp) instead of truncating.
3. **Name column** (`menu3-list-gui2.png`). Set the description x to `min(max(nameWidth over visible rows) + 24 dp, 180 dp)`, per section. Today it is a fixed x of about 804.
4. **One selected-state language.** Remove the 1 dpx red border on the selected sidebar item. Keep the `accentSurface` gradient plus the 2 dpx slant edge, glued to the left edge at x = item.x + 4 dp, with full item height minus 8 dp.
5. **Compact view** (`menu3-compact.png`). The gear appears only on hover or focus. Give unique glyphs to Scoreboard (`list-ordered`), Tab Tweaks (`table`), Inventory Blur (`blur`) and Chunk Borders (`grid-3x3`). Extend the icon-lint test to Compact.
6. **Cards view.** In the Pinned section, when there are fewer than 3 cards, render the pinned cards as list rows, or let them span (1 card = full width, horizontal layout).
7. **Classic legibility** (`menu3-classic.png`, `kit/kit-classic-menu.png`). Section headers and descriptions in Classic should be `#404040` on `#C6C6C6` (5.9:1). Today they are about `#9C9C9C`.

#### 2.3 Settings page (hub)
1. **Remove the duplicate Hold \| Toggle** (`menu3-settings-zoom.png`). The "Toggle key" row should hold only the key chip and modifiers. Its Hold \| Toggle segment duplicates "Mode". When the module has a Mode setting, hide the row segment.
2. **Key chip states.** An empty chip shows "Set key" in n700 inside a solid `n150` chip with a 1 dpx `n400` border; dashed is for drop targets only. Modifier chips become checkbox-chips with a 10 dp ✓ when on, an `n250` fill when on, and a ghost style when off.
3. **Conflict explanation.** Under a conflicting row, add an inline SMALL line in `warn`: "Also bound to: Save Hotbar Activator". The kit gallery already renders this as a tooltip.
4. **Compact CAPS** (see 2.2.1) also fixes "OPTICI-S".
5. **Tooltips.** Do not show a tooltip whose text equals the row subtitle. Place tooltips below the header line (y ≥ headerBottom + 8 dp).
6. **Red budget.** Toggle-on becomes `red700` track plus a white knob with a 1 dpx `red400` rim. Keep bright `red600` only for the header (module) toggle and the primary CTA. On this page that drops 5 saturated fills to 1.
7. **Copy.** "Ease Out Back" → "Bouncy"; "Linear" → "Steady"; "Instant" → "Instant".
8. **Test gap.** `menu3-settings-client.png` shows the mods list. Fix the capture so Client Settings is actually reviewed.

#### 2.4 Wardrobe (hub)
1. **Try-on.** Selecting a card previews it on the stage, with a chip "Previewing · Esc to revert" (TINY, `n300`, top-centre, 12 dp from the stage top). Wear commits; Take off reverts. Today the stage keeps the worn item (`menu3-wardrobe-capes.png`, `-hats.png`).
2. **Detached slash on the equipped card** (`-hats.png`, `-tall.png`). Draw the slant edge flush to the card's left edge (x = card.x, from y = card.y + 10 dp to card.y + card.h − 10 dp), using the sidebar's 2 dpx edge. Or drop it, and mark "Equipped" with a 12 dp ✓ badge at the top-right.
3. **Per-category camera.**
   - Pets: frame the pet bounds + 20%, with the player shoulder as context only.
   - Hats and masks: head + 30%.
   - Capes, wings and back items: rotate the player 160°, with full body.
   - Auras and trails: full body plus effect.
   - Apply the same rule to the stage so the glass run cannot crop the head (`glass/wardrobe-full-1920-gui2.png`).
4. **Header actions.** "Link the shop" becomes a Ghost sm with a `link` icon; "Shop" stays Secondary. Both are 32 dp tall and sit on one baseline.
5. **Noise.** Hide "Owned" in test mode, and in general show only "Locked", "New" or "Equipped". Outfits empty state: one `n200` row "Save this look as an outfit" plus a + button, instead of six dashed boxes.

#### 2.5 Emote wheel (hub, glass)
1. **Geometry first** (`menu3-emote-wheel.png`). Wedges must be exact annular sectors: inner radius 128 dp, outer 300 dp, span 45° − 3° gap, corner radius 10 dp, concentric with the hub. Apply lensing only inside the band, `w = min(8 dp, 0.2 × thickness)`; it must never change the silhouette. Match the Off geometry (`glass/emotes-off-1920-gui2.png`).
2. **Selection.** The 2 dpx `red500` stroke runs along the entire outer arc, from the start angle + 4° to the end angle − 4°, at exactly r = outer − 1 dpx. The hovered wedge grows +8 dp outward on `spring.playful`.
3. **Label.** Remove the per-wedge hover label; the centre already names the emote. If it is kept, place it inside the wedge at r = 0.5 × (inner + outer) + 40 dp, never on the edge.
4. **Thumbnails.** Render each emote at its most distinctive keyframe (the peak pose), not frame 0. Loop the hovered one live.
5. **Chips.** 18 dp circles, TINY at 8 dp, `n300` fill, at r = outer + 22 dp.
6. **Hint.** "Click or let go" shows only on the first 3 opens.

#### 2.6 Mod browser (hub)
1. **Hover state** (`menu3-modbrowser-hover.png`). The row goes to `n250` with a 1 dpx `white@.06` rim, and the Install button goes Secondary → hover. Add a capture with the cursor actually on a row.
2. **Button anatomy.** All Install buttons use `[+ 14 dp][8 dp gap][label]`, centred as a group, at the same 40 dp height. The Featured button can be lg (48 dp) but keeps the same anatomy.
3. **Section header rhythm.** 24 dp above "MOST POPULAR", 10 dp below, and x aligned to the row content (232 at 1080).
4. **Icons.** Downloads use `download`; the update age uses `clock` or plain text.
5. **Featured.** Drop the red wash and use the `accentSurface` gradient at 15% from the left only. "FEATURED" becomes CAPS `n700` with a 2 dpx slant tick. Fill the void with the mod's gallery strip (3 thumbnails, 96×54 dp) or reduce the height to content + 24 dp.
6. **Installed tab.** Show a count ("Installed · 9").

#### 2.7 Colour picker (hub, kit)
1. **Anchor** (`menu3-colorpicker.png`). Scroll the trigger into view, then place the popover 8 dp under the swatch, flipping above it if it would clip. Dim the parent to `n0@.35` with a 0.985 push-back (§4.7).
2. **Bottom row layout.** `[old|new 56×32 split chip][12 dp][# hex field 120 dp][16 dp]["Chroma" LABEL][8 dp][toggle]`, with a 12 dp minimum gap enforced by the kit Row helper.
3. **Old/new split** preview: 50/50 with a 1 dpx `white@.12` divider.
4. **Copy.** "Text colour" (UK spelling throughout, to match the kit gallery's "Colour picker", "Colour swatch").
5. **Swatches.** Order them by hue with one brand red first, then the neutrals. Add a "Recent" row only after the first pick.

#### 2.8 Panels and dialogs (panels, kit)
1. **854×480 overflow** (`panels/r3/wp4-setup-styles-854.png`, `-materials-854.png`, `-schematics-854.png`, `-keybinds-854.png`).
   - Panels must use the same fit as the menu: 1 dpx/dp plus the Compact layout below `menuPx < 1.5`, rather than 2 dpx/dp.
   - Setup wizard: a 2×3 card grid with 2-line descriptions.
   - Material List: drop PLACED, 28 dp rows.
   - Schematics: put the control row on its own line under the header.
2. **Truncated headline** (`replay/evade-replay-hud-mods.png`). Headlines never truncate: wrap to 2 lines, or shorten to "HUD in replays" with the explanation in the subtitle.
3. **Kit input focus.** Inputs focus with the same white inner ring plus red glow as the menu rows (2 dpx `n950@.92` + 3 dpx `red500@.45` glow). Reserve a solid 1.5 dpx `danger` border plus ⚠ for validation errors only (`wp4-cloud-backup.png`, `wp4-player-cards.png`, `wp4-server-prompt.png`, `wp4-item-picker.png`, `wp4-hypixel-key.png`).
4. **Replay overhaul** (`replay/*`).
   - The playback bar becomes a kit dock: 56 dp, glass, smooth font, with key hints as KeyChips and no pixel font.
   - Chat moves up by the dock height + 8 dp while the bar is shown.
   - Editor: replace "Label: value" buttons with kit rows (label + Dropdown, Slider or Toggle) in a 320 dp side sheet whose bottom is at least 8 dp above the playback dock, so "Clear path" can never overlap "Next marker".
   - The top hint chip wraps to 2 lines instead of "Delete r…".
5. **Red semantics.**
   - Shader Packs "Off" row: icon `circle-slash` in `n700`, not a red ✕. Apply is disabled until the selection differs from the active pack (`kit/kit-vanilla-buttons.png`).
   - Material List "YOU HAVE 0": `n700` text with a `warn` dot only when the material is needed. Red ⊗ only when blocked (`wp4-materials.png`).
6. **Wizard.**
   - Setup Tune: the changed-settings list scrolls inside a fixed 120 dp box with a fade, and the footer never covers it (`wp4-setup-tune.png`).
   - Setup Tips: 6 cards (add "Wardrobe" or "Clips") or a 3+2 layout centred on the row (`wp4-setup-tips.png`).
7. **Confirm dialog** (`glass/dialog-full-1920-gui2.png`). Use the same header as other dialogs (icon tile `trash`, HEADLINE, ×). Close every open popover or dropdown before a modal opens, and draw modals above every popover layer (z-order bug).
8. **Waypoints rows.** Show Edit as an icon and an overflow ⋯ (Hide, Share, Delete) on hover. Delete goes in the menu with a danger colour.
9. **Cloud Backup footer.** Left: "Delete backup" (Ghost danger). Right: "Restore" (Secondary), then "Back up" (Primary, disabled while invalid). Remove "Done"; × already closes. A disabled primary renders `n250` fill with `n600` text, never a brighter grey than the secondary.
10. **Icons.** Cloud Backup uses `cloud`, not a globe; Shader Packs uses `sparkles`, not an eye.

#### 2.9 HUD editor (panels, kit)
1. **Small-window collisions** (`r3/wp4-hud-editor-854.png`). Before layout, scale the HUD by `min(1, windowW / 960 dp)`. Resolve widget rects with a simple push-apart pass (anchor-aware, 4 dp gap), and run the same pass in-game. Add a gametest asserting that no two widget rects intersect at 854×480 with the default preset.
2. **Readout chip** (`-selected.png`). Place it 6 dp above the selection. If it would cross y < 8 dp or another widget, flip below; then right; then left. Also clamp the selection handles inside the screen (inset 2 dp).
3. **Popover anchoring** (`-add.png`). The popover's bottom is at dock top − 8 dp, centred on the Add button, at 560×420 dp. Use an opaque fill `n300@.98` (glass Tinted at most), and fade the dock to 40% while it is open.
4. **World clean-up.** Hide schematic boxes, world border and chunk lines while editing. Dim the world to `n0@.25`.
5. **Add-widget list.** Use unique icons (Day Counter → `sun-moon`), group Custom Text 1–3 into one "Custom text" row with a count, and make the preview pane `content + 24 dp` tall, or show the description under it.

#### 2.10 Default HUD (kit: HudDraw, HUD presets)
1. **Panel material** (`kit/kit-hud-obsidian.png`). Use `n100 @ 0.78` with a fixed obsidian base (no hue pickup). Composite as `mix(world, #0E1015, 0.78)` so it reads #1C2028-ish over sky, not #45536E. Add a 1 dpx `white@.06` top rim.
2. **Text shadow.** Use the spec's Soft Shadow (1 dpx, 35%) or none. A full offset shadow on Inter looks like a double image.
3. **Edges.** Use a 6 dp safe margin on every screen edge (ArrayList, keystrokes, FPS chip). The ArrayList tick sits 4 dp right of the text inside the panel, with 6 dp right padding, so it is never clipped. The wordmark sits 4 dp above the panel, right-aligned to the panel's inner edge.
4. **Left stack.** FPS, CPS and Coordinates share one width (`max(content)`), one radius (4 dp) and a 2 dp gap, and are left-aligned. Use `MONO_NUM` for every number.
5. **Small windows.** Apply the same push-apart pass as 2.9.1. Today the ArrayList and keystrokes overprint (`replay/evade-replay-pov.png`).
6. **Toasts in-game.** Route vanilla and system toasts through Evade's toast style when "Evade toasts" is on, so "FastQuit done!" (`replay/evade-replay-start.png`) does not appear in a different dialect.

#### 2.11 Launcher (launcher)
1. **Server tiles** (`2x/04-home.png`). Use the server favicon, or a neutral `n250` tile with an `n900` monogram. Status dots stay green or red.
2. **Account bust** (`look-2x/70-light-home.png`). Render a true 3/4 3D bust (head plus shoulders, 25° yaw) with soft top-left key light. Replace the 1 px red right-edge stroke with a symmetric 6 dp `red600@.18` additive glow behind it. In light mode, drop the white fade band under the torso.
3. **Utility icons.** Group them into one segmented chip with tooltips. At ≥ 1280 wide, add 11 px labels ("Website, Guides, Changelog, Discord" already exist in Settings; reuse them).
4. **Version labels.** Home pill "Client 2.9.2"; Settings "Launcher 2.7.2 · Client 2.9.2". One source of truth (`tokens.json`/`version.json`) for every surface, including the game.
5. **Hero.** Bottom-align PLAY to the hero bottom − 32 dp. Put the carousel dots on PLAY's centre line, right-aligned to the hero inner edge. Fill the space above PLAY with "Last played 2 h ago · Evade Practice" in LABEL.
6. **Truncation.** News titles wrap to 2 lines (max 2), and the cards grow 18 px.
7. **Game overview void** (`2x/36-game-overview-playing.png`). Shrink the Crashes card to its content and move "Desktop notifications" under it. Put a session timeline sparkline (FPS over the session, 48 dp) in the freed space.
8. **Crash state red budget** (`2x/33-home-crash.png`). While the crash card is visible, PLAY becomes Secondary and "Switch it off and play" is the one Primary.

#### 2.12 Evade Glass (glass, kit)
1. **Make it visible where it is used.**
   - Menu window: lower the rim band's `tintA` to 0.70 in the outer 10 dp only, with refraction 6 dp, so the window edge visibly lenses the world.
   - Content area: stays solid.
   - Today Full, Lite and Off menus are indistinguishable (`glass/menu-*.png`), which wastes the cost.
2. **Adaptive luminance.** Over bright backdrops (Y > 0.45), switch the tint to a lighter smoked glass: base `#2A2E37`, rim `white@.22`, plus a 0.5% white haze. Drop the grey halo shadow to `n0@.18` σ 12 dp, so it no longer looks like grey plastic with a smudge (`probe-white-full.png`). Raise the secondary-text floor to 5.5:1; 4.60:1 is too close to the line (`glasstest-latest.log`).
3. **Clean the rim.** Clamp the refraction offset so samples never cross more than 1.5 × band width, use the half-res pre-blurred backdrop for band taps (no sharp source), and fade dispersion to 0 when the local backdrop gradient is high. This removes the dark notches and the ghosted "G" (`probe-pattern-full.png`).
4. **Real morph.** Draw the indicator as `smin(dOld, dNew, k = 10 dp)` with both rects live during the glide, so it necks. Move the slant edge with the shape's left edge (`morph-sidebar-mid-1920-gui2.png`).
5. **Geometry is sacred.** Glass may never change a silhouette (see 2.5.1). Add a gametest that diffs the alpha mask of each glass shape against the Off render (IoU ≥ 0.995).
6. **One backdrop capture per frame.** The log says "captured 2x this frame". Cache the capture per frame index.
7. **Dialog behaviour.** Glass dialogs dim the parent `n0@.35` with a 0.985 push-back, and close parent popovers (z-order bug in `dialog-full-1920-gui2.png`).
8. **Probe parity.** The probe dock renders solid; either make docks glass or remove "DOCK" from the probe.

#### 2.13 Kit (kit) — cross-area items
1. **Toasts still cover chrome and bleed through** (`hub/menu3-toasts.png`, `kit/kit-toasts-menu.png`). The View segmented control and the Zoom row toggle are readable *through* the toasts, and the toasts straddle the window's right edge.
   - Fill `n300@0.97`, or glass Tinted with `tintA ≥ 0.90`.
   - Safe lane inside the window: x = window.right − 16 dp − toastW, y = headerBottom + 8 dp, width 280 dp.
   - On mouse proximity within 24 dp, fade to 0.25 and pause.
   - "World invite" gets inline "Join" and "Dismiss" actions.
2. **Kit gallery shows red focus outlines** on buttons, dropdowns, toggles, search fields and cards (`kit/kit-gallery-gui2.png`). These contradict the menu's ring. Update `focusRing` in Tokens to the two-tone ring, and every component follows.
3. **Gallery legibility at GUI 2/3.** Toast and list-row secondary text breaks ("Hcld C to zoom", "Shows your armour durability") (`kit-gallery-gui2.png`, crops). The gallery renders at about 1 dpx/dp. Apply the SMALL ≥ 9 dpx floor there too, because the gallery is the reference.
4. **Spelling.** UK English everywhere: "Armour Status" (the kit uses "Armor Status" next to "armour durability").

---

### 3. Five cross-cutting "break the scale" ideas (cheap on low-end PCs)

1. **Responsive tiers as a kit primitive.** One `Tier { COMPACT < 640 dp, REGULAR, WIDE ≥ 1280 dp }` computed once per resize, which every screen (title, hub, panels, HUD editor, HUD) reads. Each component declares what it drops per tier (descriptions, labels, columns). Add a gametest matrix (854, 1366, 1920, 3840 × GUI 1–4) that fails on any text truncation of a headline, any rect overlap between interactive elements, and any glyph column below 60% coverage. This kills the largest remaining class of defects (overflow, overlap, breakup) in one place, at zero runtime cost.
2. **Signature "Evade edge".** The 12° slant is the brand, but it currently appears as detached slashes. Make it one SDF primitive, `edgeSlant(rect, side)`, that is always glued to a shape edge, animates in on select (120 ms grow from the centre), and doubles as the focus and selection cue across the game, HUD ticks and launcher. One consistent, ownable motif is worth more than any effect.
3. **Live world as the backdrop everywhere.** Behind menus, render a 1/8-resolution, 6 Hz copy of the world (or the panorama) with a slow 0.5°/s camera drift and a warm under-light. Glass then always has something to refract, and the title, splash, wardrobe and emote wheel share one living stage. On low-end, freeze to one cached frame.
4. **Player-first personalisation.** One cached 2× skin atlas of the user (3/4 bust, full body, peak emote poses) is reused by the title Your Look card, menu footer, wardrobe cards, emote thumbnails, launcher bust and toasts (the friend's head in invites). It is rendered on skin change only, so it costs nothing per frame. Every screen becomes "theirs".
5. **"Ignite" micro-feedback plus haptic sound.** Enable, equip and play trigger a 220 ms emissive sweep along the slant edge plus 6–10 embers, paired with one soft UI sound, a single 40 ms sample. It becomes a 100 ms rim flash and no sound under Reduced motion or Calmer. The cost is shapes and one sprite batch, under 0.02 ms. It gives the product a recognisable feel that screenshots alone cannot copy.

---

<!-- Part 6: docs/gui/COSMETICS-BUILD-RULES.md -->

## Evade v2.3 build — shared rules for every builder

Repo: /home/user/Claude (branch claude/evade-client-minecraft-yt571w). Fabric 1.21.11, Yarn 1.21.11+build.6, Java 21.
Comparison research (read the rows relevant to your area): scratchpad/compare/*.md
(/tmp/claude-0/-home-user-Claude/54a77d6d-2e05-5e76-8bfa-32b97c86ec28/scratchpad/compare/).

### Hard rules
- STRICTLY server-safe. No cheats or unfair advantages: nothing through walls, no entity radar, no info vanilla hides,
  no automation of combat/movement/inventory, no reach/hitbox/velocity changes, no freecam, no chat rewriting, no
  multi-message macros, nothing past the 256-char chat limit. If in doubt, leave it out and say so in your report.
- Banned by the owner, never add: Nametags customisation, Anti-AFK, Breadcrumbs, TargetHUD, PvP Info, auto-join
  servers, cosmetics (later, not now), Microsoft/Azure sign-in in the launcher.
- Never copy code/art/names from other clients (Lunar, Feather, Badlion, Laby, Prism, MultiMC, ATLauncher, Modrinth
  App, Meteor, OptiFine). Build Evade's own version. Never name competitor clients in user-facing text or the site.
- Never bundle/rehost All-Rights-Reserved or custom-licence mods: download from Modrinth at install time only.
- Credit third-party mods with Modrinth links where the site lists them.
- Several builders work IN THE SAME WORKING TREE at once. Only edit the files in your area; put new logic in NEW
  classes and keep edits to shared files (EvadeMenu.java, LauncherView.java, EvadeClient.java module registration,
  evade.mixins.json, EvadeClientGameTest.java) minimal and surgical (Edit tool, small hunks). Re-read a shared file
  right before editing it. If the build breaks in someone else's file, wait a minute and retry; don't "fix" their work.
- Do NOT commit, push, or run scripts/build-site.sh. The lead does the release.
- Gradle: always take the lock: `flock /tmp/evade-gradle.lock ./gradlew <task> --no-daemon -q`
  (compile: `compileJava compileGametestJava`; launcher: `:installer:compileJava`; clips: `:clips:compileJava`).
- Tests: add in-game checks for your features in a NEW class under src/gametest/java/net/evadeclient/gametest/
  (pattern: SocialTest.java, a static run(ctx, sp) method), and add ONE call line to EvadeClientGameTest next to
  `SocialTest.run(ctx, sp);`. Calls into Evade code from the test thread must go through ctx.computeOnClient /
  ctx.runOnClient. The test must still end on the vanilla TitleScreen. You may run the full gametest (slow, ~15 min):
  `flock /tmp/evade-gradle.lock xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest --no-daemon -q`
  — at least compile it; run it once if time allows, and report PASS count / failures.
- Every new module/setting: good defaults, clear one-line descriptions in plain English (these feed
  site/assets/mods.json via the build), consistent with existing modules' style. New mods: mark "new" the way
  existing code does (check how mods.json "new" is derived) and add the class names to site-src/new.json only if
  your area says so — otherwise list them in your report and the lead will.
- Match the existing code quality: read neighbouring classes first and follow their patterns (settings, HUD widgets,
  GUI primitives in gui/, theme colours, smooth font).
- Final report: what you built (files), settings added, what you tested and results, anything skipped and why.
