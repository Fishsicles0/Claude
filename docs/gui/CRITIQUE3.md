# Evade GUI "Obsidian": review 3 (independent re-score of 3.0.0)

Stance: strict, against the owner's bar (DESIGN.md, last section): a 10 means no flaw of any kind, however small.
I judged what is visible in screenshots of the shipped 3.0.0 build (`d40a62c` + docs-only `0d40de3`), rendered
on software GL (llvmpipe) under xvfb, not the code or the intent. "dp" means design px; screenshot names are the
gametest/launcher output names (sets: `titleshots`, `menushot`, `wp4shots`, `wp4tests`, `glasstest`, `launcher`).

## 0. What changed since CRITIQUE2.md

Fixed, and fixed well:
- Title: the panorama sprite no longer sits behind the wordmark; Your Look survives at 1366 (stacked right column); the profile card void is gone.
- Menu: Tools labels no longer truncate in Modern; Compact view dropped the per-row gear.
- Settings: one Hold | Toggle control (Mode); the empty key chip reads "Set key"; the conflict chip now says why ("Also bound to Save Hotbar Activator and 2 more").
- Colour picker: "Text Colour" (UK spelling); the Chroma label has a gap.
- Wardrobe: Outfits is one "Save this look as an outfit" row; "Owned" chips are gone.
- Emote wheel: Full mode now draws clean annular sectors (no more puffy blobs); the hover label no longer sits on the wedge.
- Mod browser: the download count uses a download arrow; "Installed" shows a count; Install buttons share one icon gap.
- Panels: 854×480 Setup and Schematics fit (PanelFit); waypoint rows use a pencil + ⋯ instead of four text actions; Shader Packs Apply is disabled when there is nothing to apply and "Off" uses a neutral ban icon.
- HUD editor: the readout chip sits beside the selection instead of covering it; Add widget dims the dock.
- In-game: Evade-styled toasts (with "+1 more") replace pixel-font ones.
- Glass: secondary text over white now clears 5.6:1.
- Launcher: server tiles are icons on dark; version labels agree (Client 3.0.0 / Launcher 2.8.0); top utilities are labelled; carousel dots sit on PLAY's centre line; news titles wrap; the crash state has one red primary.

Not fixed, or only half fixed: listed per area below, marked **(R2)** when CRITIQUE2 already called it out.

Net: about **7.8 → 8.2**. Menus at 1080p/4K are close to 9. The HUD, the HUD editor at small sizes, and red
discipline across the product still pull the average down.

---

## 1. Scores

| Area | R1 | R2 | **R3** |
|---|---|---|---|
| Title + splash | 7.0 | 8.5 | **9.0** |
| Menu (mods list) | 7.0 | 8.5 | **8.5** |
| Settings page | 7.0 | 8.0 | **8.5** |
| Wardrobe | 6.5 | 7.5 | **8.0** |
| Emote wheel | 5.0 | 8.0 | **8.5** |
| Mod browser | 6.0 | 8.0 | **8.5** |
| Colour picker | 6.5 | 7.5 | **8.0** |
| Panels and dialogs | 6.5 | 7.5 | **8.5** |
| HUD editor | 5.5 | 6.5 | **7.0** |
| In-game HUD | – | 6.5 | **7.0** |
| Launcher | 7.0 | 8.5 | **9.0** |
| Evade Glass | – | 7.5 | **8.0** |
| **Overall** | ~6.6 | ~7.8 | **~8.2** |

---

## 2. Fix list per area (every item is a flaw under the zero-flaw bar)

### Title + splash: 9.0 (owner: title)
1. Continue Playing shows the skeleton rows **and** the empty-state line "Servers you join show up here." at the same time (`wp2-title-1920x1080-gui2`, `-classic`, `-light`). Fix: skeleton only while loading, then either rows or the empty state, never both.
2. About 18% dead band under the columns at 1080p and 4K (cards end at y≈690/900, footer at 875) **(R2)**. Fix: centre the three columns vertically in the space between the top margin and the footer, or grow What's New/Continue Playing to fill.
3. Your Look: about 60 dp of void between "Click to try things on" and the Wardrobe button, and the figure's plinth sits on the card's bottom edge at 1366 and 1080 GUI 3 (`wp2-title-1366x768-gui2`, `title-1920x1080-gui3`). Fix: anchor the button 12 dp under the text block; inset the plinth by the card padding.
4. Date placement disagrees inside What's New: v2.9.2 shows its date in the header line, v3.0.0 shows it at the bottom right next to "Read the changelog". Fix: one pattern for every release.
5. Bottom-left globe / accessibility (and the hanger at 854) are unlabelled icon tiles. Fix: tooltips plus visible labels at ≥1280 width.
6. At 1366 and 1080 GUI 3 the left stack ends about 18 dp above the right column's bottom. Fix: bottom-align both columns.
7. Classic: "Multiplayer" and the three tiles are still grey-on-grey (about 1.6:1) and Multiplayer's chevron is invisible **(R2)**; the second release lost its last bullet. Fix: vanilla's dark-text-on-light-button pairing; let the card scroll instead of dropping bullets.
8. Light variant: the footer version line is about 2:1. Fix: n700 minimum.
9. Splash: the gap after the "·" in "Reloading resources · 36%" is wider than before it; the red "TIP" label is a second accent next to the red bar. Fix: symmetric separator; TIP in n700 caps.

### Menu (mods list): 8.5 (owner: hub)
1. Description column still starts at a fixed x, leaving a ~170 px gutter after short names like "NoFog" **(R2)** (`menushot-list`). Fix: column starts at the longest visible name + s6, capped.
2. Selected sidebar item still stacks red border + gradient + slant bar **(R2)**. Fix: keep the slant bar and gradient, drop the border.
3. Name style is inconsistent: "NoFog", "NoRender", "BetterTooltips", "ShinyPots", "EnchantGlint" vs "Camera Distance", "Clear Water". Also "Hit Color" vs "your colour" elsewhere. Fix: spaced title case for every module ("No Fog", "Better Tooltips"…) and the planned "… Colour" config migration.
4. Duplicate icons in Compact: Inventory Blur = Scoreboard (list), Damage Tint = Hit Color (heart), Particles = EnchantGlint (sparkle), 1.7 Animations = Item View (sword) **(R2)** (`menushot-compact`). Fix: unique glyph per module.
5. GUI scale 1 at 1080p renders the window at 1 dpx/dp: text is about 5 px and descriptions are illegible (`kit-menu-gui1`). This contradicts decision 8 (largest whole dpx per dp). Fix: never draw Evade screens below 2 dpx/dp when the window allows it.
6. 1366×768 GUI 4: the window uses rail mode at about 47% of the screen width, so descriptions vanish and the "118" badge and tooltip text are about 7 px (`menushot-1366x768-gui4`). Fix: step GUI 4 down to 3 dpx/dp for Evade screens at this size, so the full layout fits.
7. Classic: Tools grid order differs from Modern (Schematics moves to column 2); "Screensh…" truncates again; off toggles show a "Γ"-looking glyph; CAPS headers are spaced so wide ("V I S U A L S") they read as separate letters (`evade-theme-classic`). Fix: the same order as Modern, a shorter label or a wider column, a proper "O" glyph, and tracking +1 px.
8. Cards view: every card shows a gear, including ones with no settings page beyond the toggle. Fix: a gear only when the module has settings.

### Settings page: 8.5 (owner: hub)
1. Wording collision: a row called "Toggle key" (switches the module) sits above a "Mode: Hold | Toggle" control (how the zoom key behaves) (`menushot-settings`). Fix: rename the row "On/off key".
2. Modifier chips (Ctrl / Shift / Alt) still have no on/off state, and the "+" shows before any key is set **(R2)**. Fix: a sunken/raised pair with a check glyph; hide "+ modifiers" until a key exists.
3. Punctuation: "Press it to switch Zoom on and off" has no full stop; every other description has one. Fix: house rule (full stops on sentence descriptions) and a lint in the copy test.
4. Red count on one view: header toggle, red icon tile, and 3+ red row toggles **(R2, red discipline)**. Fix: muted red700 track for row toggles (the kit Toggle variant from the open items); keep full red on the header only.
5. 1366 GUI 4: the conflict text is about 7 px amber on dark, and descriptions are hidden (`menushot-1366x768-gui4-settings`). Fix: see Menu 6.
6. "Save Hotbar Activator" is vanilla's internal name. Fix: map it to the in-game label ("Save Toolbar").

### Wardrobe: 8.0 (owner: hub)
1. "Take off" is the view's red primary. Taking an item off is not the primary job of the wardrobe. Fix: Secondary "Take off"; the primary (if any) is "Wear" / "Buy".
2. Header actions still mix a text button ("Link the shop") with a Secondary ("Shop") **(R2)**. Fix: both Secondary, or move "Link the shop" into the Shop menu.
3. Card figures are about 25% of the card area with a wide empty right side; the second row is cut by the info bar with no fade. Fix: crop the camera to the item (cape: back, upper body), and add a 24 dp bottom fade.
4. The Special marker (◆) shifts the name's x, so names don't share a left edge. Fix: put the marker after the name, or reserve its slot on every card.
5. The stage floor ring's dotted bottom edge touches the stage frame. Fix: inset the ring 12 dp.
6. Not verifiable this round: "the stage follows the selection" (R2 item 1) and pet card framing; the hats/pets tab shots come from MenuV3Test, which did not run (section 3).

### Emote wheel: 8.5 (owner: hub)
1. The selection arc still covers only part of the outer edge and starts inset from the wedge corner **(R2)** (`glass-emotes-full-1920-gui2`, wedge 2). Fix: the arc spans the wedge's full outer angle minus the gap.
2. Thumbnails are still near-identical standing poses **(R2)**. Fix: capture each emote at its most distinctive frame (peak pose), not frame 0.
3. "Click or let go" is always shown **(R2)**. Fix: show it for the first 3 opens, then hide.
4. Number chips 4, 5 and 6 read darker and bluer than 1, 2, 3, 7 and 8 because they sit over the darker ground. Fix: the chips need their own opaque n300 fill.

### Mod browser: 8.5 (owner: hub)
1. The Featured card still has a red wash and a red "FEATURED" slash eyebrow, a second accent next to the tab underline **(R2)** (`evade-mod-browser-shader`). Fix: neutral card; eyebrow in n700.
2. Right-aligned metadata puts the download and clock icons in a ragged column (x varies by the text width). Fix: fixed icon column, text left-aligned after it (tabular digits).
3. The Featured icon tile has a second inner frame (tile inside tile). Fix: one frame.
4. Not verifiable: row hover (R2 item 1); `menu3-modbrowser-hover` comes from MenuV3Test.

### Colour picker: 8.0 (owner: hub)
1. Still not anchored to its trigger row, and the parent is not dimmed **(R2)**: it covers the middle of the settings page and cuts descriptions mid-word ("You can also s", "Lower lets m") (`color-picker-list`). Fix: anchor under the trigger swatch (flip above when there is no room), and dim the parent to e0 scrim at 40%.
2. A faint ghost of the "Set key" chip shows through the picker's header area. Fix: popover fill opacity 1.0 (e4 is 0.96, too low over text).
3. No old/new split preview **(R2)**. Fix: half the swatch shows the original colour, half the live one; click the old half to revert.
4. The swatch row still has three reds (red, red-400, dark red) **(R2)**. Fix: one red, then add a brown or a teal.

### Panels and dialogs: 8.5 (owner: panels)
1. 854×480: everything fits, but SMALL text is about 6 device px: card descriptions in Setup, "Built 0%" and metadata in Schematics (`wp4-setup-tune-854`, `wp4-schematics-854`). Fix: the compact tier needs bigger text roles (listed as an open item; still open).
2. Setup Tune: the changed-settings list is still clipped by the footer at 854 **(R2)**. Fix: let the list scroll inside its own box, or collapse it to "7 settings changed · Show".
3. Confirm dialog ("Delete this profile?") has no icon and no ×; its body text renders with a heavier, slightly doubled look and tight leading; Cancel/Delete are bare text with no button chrome **(R2)** (`glass-dialog-full-1920-gui2`). Fix: use the one dialog dialect (icon tile, ×, Secondary Cancel, Danger Delete), and BODY role with 12 dp line height.
4. Title casing mixes "Cloud Backup", "Shader Packs" and "Crosshair Editor" with sentence-case "Add widget". Fix: sentence case everywhere ("Cloud backup", "Shader packs").
5. Windows don't shrink to their content: Waypoints has about 80 dp of empty body under three rows, and Replays has a large empty frame. Fix: height = content, with a minimum.
6. Replays: the empty state uses a camera icon while the header uses a film icon. "Share links" uses a list icon. Fix: film for both; link icon for Share links.
7. Shader Packs: the "Off" row is red-tinted with a red slash **and** carries both a ✓ and an "In use" chip; the Iris warning is said twice (subtitle and banner); the empty-state copy "Get more finds shader packs on Modrinth" reads like a typo and orphans "folder." (`wp4-shader-packs`). Fix: neutral selected row + one "In use" marker; one warning; "Use Get more to find shader packs on Modrinth, or drop .zip packs in the folder."
8. Cloud Backup: the focused passphrase still has a red-tinted ring **(R2)**; the warning "Checking your Minecraft account (Offline account: icons need a Microsoft login). Try again in a moment" contradicts itself and has no full stop; "Delete backup" is not danger-styled (`wp4-cloud-backup`). Fix: a white/neutral focus ring for inputs; one clear sentence for the offline case; Danger ghost for Delete.
9. Crosshair Editor: not on PanelFit yet (open item); the canvas top (y≈283) doesn't align with the Preview tiles (y≈265); "Mirror: Off" is the old Label: value cycler; the selected preset is red-tinted. Fix: PanelFit; align tops; a Segmented Off | X | Y | Both; neutral selected tile with a red edge only.

### HUD editor: 7.0 (owner: kit/panels)
1. 854×480: the potions widget overprints the ArrayList and Keystrokes ("LMB RMB" shows through) and truncates module names to "Sche…", "Scr…" **(R2)** (`wp4-hud-editor-854`). The gametest fails on this: `HudUpgradesTest.smallWindow: Watermark and Keystrokes overlap`. Fix: the HudFlow sideways fallback for the right column.
2. The compass "150°" label collides with the "Sprinting (Toggled)" chip (no gap) at 1080. Fix: stack them with a 2 dp gap or put the degrees inside the compass bar.
3. The EVADE watermark is half covered by the ArrayList panel (top-right). Fix: the ArrayList starts under the watermark's bounds (shared column rule).
4. The waypoint marker on the compass ("◀ 365m" in red) is about 5 px tall and clipped at the compass's left end (`wp4-hud-editor-selected`). Fix: TINY role minimum (7 dp) and clamp inside the bar.
5. Potions: Speed II and Strength II have icons, Poison has none; text is left-aligned inside a right-anchored panel. Fix: an icon for every effect; right-align text when the widget is anchored right.
6. Item counter: a row of six empty grey squares above the counts reads as broken slots. Fix: hide empty slots in the editor preview, or show them dashed with a "No items" label.
7. Layout differs between sizes: CPS above FPS at 854, FPS above CPS at 1080. Fix: keep order; change only position.
8. Add widget: the search caret draws over the "S" of the placeholder; the input's focus ring is red-tinted; the "30 to add" count is about 2:1; BedWars Helper is filed under Social; the gametest's example add-on widgets ("Example Bar", "Example Ticks") appear in the list (`wp4-hud-editor-add`). Fix: caret after the placeholder starts; neutral focus ring; n700 count; BedWars under Info or Combat; hide add-ons whose id is a test id.

### In-game HUD: 7.0 (owner: kit)
1. Panels are still slate blue: sampled `#2E3648` over the sky, not obsidian n100 `#0E1015` **(R2)** (`kit-hud-obsidian`). Fix: compute HUD panel fill in n100 at the style opacity with no sky bleed (opacity ≥ 0.80 or a luminance clamp).
2. Smooth text still has a hard offset shadow (visible as a dark ghost down-right on the ArrayList) **(R2)**. Fix: spec's 1 dpx at 35%.
3. The EVADE watermark is half covered by the ArrayList panel (as in the editor).
4. The left column chips are three different widths ("8 FPS", "0 | 0 CPS", coordinates) with ragged right edges, and the counters are not tabular **(R2)**. Fix: a shared column width; tabular digits (open item).
5. Toasts stop about 4 px short of the ArrayList's right edge (`kit-toasts-ingame`). Fix: share the HUD's right margin.
6. Compass labels (SE, SW) are about 2:1 on the panel. Fix: n800.

### Launcher: 9.0 (owner: launcher)
1. Home news: the second card's image doesn't fill its width (about 100 px of black on the left) (`04-home`). Fix: cover-crop every news image to the card.
2. News dates say 23 Nov 2026 for 3.0.0 posts, while the client and What's New say 29 Nov. Fix: one source of truth for release dates (if this is sample data, use real data in the renderer).
3. Crash card still has about 60 px of empty space between the body and the action row, plus a red wash, red border and red eyebrow on top of the red primary (`33-home-crash`). Fix: 16 dp gap; neutral card with a red left edge; the eyebrow in n700.
4. "PVP" in the crash eyebrow vs "PvP" elsewhere (CAPS transform). Fix: keep the instance name's own casing outside the caps run.
5. Settings: the version card has a ragged check column (✓ at x 1455–1470), truncates "Sign-in stays with the…", leaves about 180 px empty, and the Evade Client icon has no tile while the F rows do; the Java hint is said twice ("Optional: leave empty" and the footer line); the folder path starts with ASCII "...rs/Player" (`15-settings`). Fix: fixed check column; wrap the subtitle; shrink the card; tile for every row; one Java hint; elide the middle of the path with "…".
6. Clips pages: still a different dialect: outlined buttons (Session recap, Import, Folder), heavy white chips, "Clips › Library tab › Library" heading three times, an empty scrollbar track, "1 KB of 50 GB" with 0 clips, ASCII "..." in the search placeholder, and a status pill that says "Replay starts with Minecraft" where other pages say "Clips is off" **(R2 open item)** (`17-clips-library`). Fix: rebuild on the launcher kit (filled dark Secondary buttons, the same chip and title rules), and one status vocabulary.
7. "LAST PLAYED 2 H AGO": a spaced unit inside a caps run reads as a stray letter. Fix: "2h ago".

### Evade Glass: 8.0 (owner: glass)
1. Over pure white, Lite is still flat grey plastic with a wide grey halo; the panels show darker vertical bands at their inner left/right edges (`glass-probe-white-lite`) **(R2)**. Fix: tint toward n100 with less alpha and a tighter, lower-alpha ambient shadow over light backdrops; drop the edge vignette in Lite.
2. Dark notches still appear where the backdrop's black lines cross the rim, and smudges of the backdrop show at the bottom of WINDOW in Full (`glass-probe-pattern-full`) **(R2)**. Fix: clamp the refraction offset near the rim, and sample the blurred (not sharp) backdrop for the lip.
3. SHEET lets the stripes through far more than the other materials, and its secondary text crosses the stripes. Fix: the same frost floor for every material that holds text.
4. The glasstest log says "LITE: over pure white, the glass under text stays at most L 0.045 (cap 0.044)" and still reports PASS. Fix: compare with the same rounding the log prints, or fix the value. A test that passes over its own cap is a flaw in the guard.
5. Untested on a real GPU and with an Iris pack (open item, still open).

---

## 3. Coverage and test results from this run

- Screenshot runs (cloud, software GL): `titleshots` 5/5 pass; `glasstest` 15/15 pass; `wp4tests` 471 pass / **1 fail** (`HudUpgradesTest.smallWindow`: Watermark and Keystrokes overlap at 854×480, matching HUD editor item 1); `wp4shots` and `menushot` produced all their screenshots, then the harness reported "did not finish on the title screen" (a harness exit quirk; the shots are complete).
- `menuv3only` stopped early at "Performance mods load alongside Evade (None …)". This sandbox had no performance mods installed, so MenuV3Test never ran. The wardrobe hats/pets tabs, mod browser hover and the other `menu3-*` shots were not re-captured. Those R2 items are marked "not verifiable" above, and the next round should re-shoot them on a machine with the performance mods.
- Launcher: the Mods page shots were skipped (they need `-Devade.shots.live=true`).

## 4. Suggested order for round 4

1. HUD and HUD editor (the two lowest areas): the HudFlow 854 fallback (it turns the failing test green), obsidian panel fill, soft shadow, the watermark/ArrayList stacking, tabular digits.
2. Red discipline pass across the product: muted row toggles, neutral Featured/crash/Shader Packs selected states, a neutral input focus ring, a Secondary "Take off".
3. Small-window text: the compact tier's larger roles, and never below 2 dpx/dp (menu GUI 1 and 1366 GUI 4).
4. Wording pass: module name style, "… Colour" migration, sentence-case titles, full stops, the Toggle key rename, Shader Packs and Cloud Backup copy.
5. Then the per-area polish items above, and a re-shoot of the MenuV3Test set.
