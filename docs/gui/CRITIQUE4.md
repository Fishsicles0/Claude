# Evade GUI "Obsidian": review 4 (independent re-score of 3.0.1)

Stance: strict, against the owner's bar (DESIGN.md, last section): a 10 means no flaw of any kind, however small.
I judged only what is visible in screenshots of the new build (Evade 3.0.1 / Launcher 2.8.1 / Clips 1.2.2),
rendered on software GL (llvmpipe) under xvfb. I did not judge the code or the intent. "dp" means design px. Screenshot
names are the gametest/launcher output names, without their numeric prefix (sets: `titleshots`, `menushot`, `menuv3only`,
`wp4shots`, `wp4tests`, `glasstest`, `launcher`). Items that review 3 already raised and that are still visible are marked **(R3)**.

## 0. What changed since CRITIQUE3.md

Fixed, and fixed well:
- Title: Continue Playing now shows rows or the empty state, never both with skeletons. Splash: "TIP" is neutral grey and the "·" in "Reloading resources · 36%" has even gaps.
- Menu: module names are spaced title case ("No Fog", "Better Tooltips", "Shiny Pots", "Enchant Glint"), and "Hit Colour" uses UK spelling. GUI scale 1 at 1080p now draws at 2 dpx/dp (`kit-menu-gui1` is legible).
- Settings: "On/off key" replaces "Toggle key". Every description ends with a full stop. The modifier chips and the early "+" are gone.
- Wardrobe: "Wear" is the primary, "Link the shop" and "Shop" are both Secondary buttons, cards crop to the item (cape: back view, hat: head and shoulders), and the Special ◆ sits after the name. The hats and pets tabs were shot this round.
- Emote wheel: the selection arc spans the whole outer edge, thumbnails show distinct peak poses, and all eight number chips share one fill (sampled `#20232B` on every chip).
- Mod browser: the Featured card is neutral, the download and clock icons sit in one fixed column, and row hover was verified (`menu3-modbrowser-hover`).
- Colour picker: the parent is now dimmed (label brightness drops from 242 to 124) and nothing ghosts through the popover. A brown swatch was added.
- Panels: Crosshair Editor uses a neutral selected preset with a red edge only, and "Mirror" is a plain tool button. Cloud Backup's passphrase has a neutral focus ring and the offline warning is one clear sentence. Shader Packs has one warning and clear empty-state copy. Setup Tune's changed-settings list scrolls inside its box at 854. The confirm dialog now has an icon tile and a ×.
- HUD editor: 854×480 no longer overlaps (potions moved to the centre, the ArrayList is under the watermark, names are not truncated), and `HudUpgradesTest.smallWindow` passes. Poison has an icon and the potion text is right-aligned. In Add widget the caret sits before the placeholder, the focus ring is neutral, and BedWars Helper is filed under Combat.
- In-game HUD: the panel fill is much darker (sampled `#191E27`, was `#2E3648`), the left column chips share one width, and the toasts now line up with the ArrayList's right edge (to within 1 px).
- Launcher: the crash card is neutral with a red left edge and has no dead gap; "LAST PLAYED 2H AGO" is fixed; the Settings version card has one check column; the Clips page buttons are filled dark Secondaries.

Not fixed, or only half fixed: listed per area below.

Net: about **8.2 → 8.7**. The hub screens (emote wheel, wardrobe, mod browser, settings) are now at 9 or above. The HUD,
the HUD editor and Evade Glass are still at 8. Red discipline and wording consistency are now the most common flaws
across the product.

---

## 1. Scores

| Area | R1 | R2 | R3 | **R4** |
|---|---|---|---|---|
| Title + splash | 7.0 | 8.5 | 9.0 | **9.0** |
| Menu (mods list) | 7.0 | 8.5 | 8.5 | **8.5** |
| Settings page | 7.0 | 8.0 | 8.5 | **9.0** |
| Wardrobe | 6.5 | 7.5 | 8.0 | **9.0** |
| Emote wheel | 5.0 | 8.0 | 8.5 | **9.5** |
| Mod browser | 6.0 | 8.0 | 8.5 | **9.0** |
| Colour picker | 6.5 | 7.5 | 8.0 | **8.5** |
| Panels and dialogs | 6.5 | 7.5 | 8.5 | **8.5** |
| HUD editor | 5.5 | 6.5 | 7.0 | **8.0** |
| In-game HUD | – | 6.5 | 7.0 | **8.0** |
| Launcher | 7.0 | 8.5 | 9.0 | **9.0** |
| Evade Glass | – | 7.5 | 8.0 | **8.0** |
| **Overall** | ~6.6 | ~7.8 | ~8.2 | **~8.7** |

---

## 2. Fix list per area (every item is a flaw under the zero-flaw bar)

### Title + splash: 9.0 (owner: title)
1. About 20% dead band under the columns at 1080p (cards end at y≈828, footer at 1050) **(R3)** (`wp2-title-1920x1080-gui2`). Fix: centre the three columns vertically between the top margin and the footer.
2. Continue Playing (empty) has about 130 px of void between "Servers you join show up here." and "Add a server" (`wp2-title-1920x1080-gui2`). At 1366 the empty-state line is missing entirely, which leaves a blank box under the header rule (`wp2-title-1366x768-gui2`). Fix: shrink the card to its content when empty, and show the empty-state line at every size.
3. The date placement in What's New still disagrees: v2.9.2 shows its date in the header line, while v3.0.0 shows it at the bottom right next to "Read the changelog" **(R3)**. Fix: one pattern for every release (date in the header line).
4. The bottom-left globe and accessibility tiles, and the hanger at 854, are still unlabelled icon tiles **(R3)** (`wp2-title-854x480-gui2`). At 480×854 the hanger appears twice (pill row and footer tile) and the footer text is about 5 px (`wp2-title-480x854-gui1`). Fix: tooltips, plus visible labels at widths of 1280 or more; drop the duplicate hanger; give the footer a minimum TINY size.
5. Classic: Multiplayer's chevron is still invisible (grey on `#6F6F6F`) and v2.9.2 still drops its last bullet ("Pets look around and blink…") **(R3)**. The caps headers are tracked so wide ("W H A T ' S  N E W") that they read as separate letters (`wp2-title-classic`). Fix: a white chevron at 60%; let the card scroll instead of dropping bullets; tracking of +1 px.
6. Your Look: the plinth ring sits about 10 px from the card's bottom edge, while the Wardrobe button keeps 26 px (`wp2-title-1920x1080-gui2`). Fix: inset the plinth by the card padding.
7. ~~Version wording~~ (not a flaw in the build: these screenshots were taken just before the version bump to 3.0.1 / 2.8.1, so they show the previous numbers. The shipped build reads its version from one place.)

### Menu (mods list): 8.5 (owner: hub)
1. The description column still starts at a fixed x (778), leaving a ~170 px gutter after "No Fog" **(R3)** (`menushot-list`). Fix: start the column at the longest visible name plus s6, capped.
2. The selected sidebar item still stacks a red border, a gradient and a slant bar **(R3)** (`menushot-list`, `glass-morph-sidebar-settled-1920-gui2`). Fix: drop the border.
3. Duplicate icons are still in Compact: Inventory Blur = Scoreboard (lines), Damage Tint = Hit Colour (heart), Particles = Enchant Glint (sparkle), 1.7 Animations = Item View (sword) **(R3)**. There are new pairs too: Fullbright = Light Overlay (sun) (`menushot-compact`) and Notifier = Streamer Mode (broadcast) (`glass-morph-sidebar-settled-1920-gui2`). Fix: a unique glyph per module.
4. "BetterChat" is the one unspaced name left in Misc (`glass-morph-sidebar-settled-1920-gui2`). Fix: "Better Chat".
5. 1366×768 GUI 4 and 1280×720 GUI 3 still use rail mode with about 7 px text. The tooltip text is smaller still and unevenly spaced ("previe w s") **(R3)** (`menushot-1366x768-gui4`, `menushot-1280x720-gui3`). Fix: step down to 3 (or 2) dpx/dp on Evade screens at these sizes so the full layout fits.
6. The hover pin star touches the name with no gap ("Better Tooltips☆") (`menushot-1366x768-gui4`, `menushot-1280x720-gui3`). Fix: an s2 gap, or the same gap the star gets at 1080.
7. Cards view shows a gear on every card, while List view shows it only on some rows (No Fog has a gear in Cards and none in List) **(R3)** (`menushot-cards`, `menushot-list`). Fix: one rule. Show the gear when the module has settings, in every view.
8. Classic: the Tools grid order still differs from Modern, "Screensh…" still truncates, off toggles still show a "Γ" glyph, and the caps headers are still tracked wide **(R3)** (`menu3-classic`). Fix: as in R3.

### Settings page: 9.0 (owner: hub)
1. "Save Hotbar Activator" (vanilla's internal name) is still shown in the conflict chip **(R3)** (`menushot-settings`). Fix: map it to the in-game label.
2. Red count on one view: header toggle, red icon tile and three full-red row toggles **(R3)** (`menushot-settings`). Fix: a muted red700 track for row toggles; full red only on the header toggle.
3. Descriptions refer to other settings in Title Case while the labels are sentence case: "instead of Zoom Level", "(with Show Only Below)", "Custom uses Custom Accent", "whatever your GUI Scale" (`menushot-settings`, `menu3-colorpicker`, `menu3-settings-client`). Fix: quote labels exactly as shown ("Zoom level", "Show only below").
4. The breadcrumb is "All mods ›" with a trailing chevron that leads nowhere (`menushot-settings`). Fix: "All mods › Zoom", or drop the chevron.
5. The page header differs between module pages (breadcrumb "All mods ›") and the client Settings page (eyebrow "Evade") (`menu3-settings-client`). Fix: one header pattern.
6. At 1366 GUI 4 descriptions are still hidden and the conflict text is about 7 px amber **(R3)** (`menushot-1366x768-gui4-settings`). Fix: see Menu 5.

### Wardrobe: 9.0 (owner: hub)
1. The card for the item you are wearing gets a red wash and a hard red diagonal line across its top-left corner. It reads as a rendering glitch and is a second accent (`menu3-wardrobe-hats`, wizard hat; `menu3-wardrobe-tall`, last pet card). Fix: a neutral "Wearing" chip, or a 2 px red bottom edge.
2. The selected card sits 3 px higher than its neighbours and its name is 1 px lower ("Circuit Crown" vs "Comet Beanie") (`menu3-wardrobe-hats`). Fix: draw selection as a border or fill only, with no offset.
3. The stage floor ring's dotted bottom edge still meets the stage's inner floor edge and its last dashes are clipped **(R3)** (`menu3-wardrobe-hats`). Fix: inset the ring by 12 dp.
4. The bust crops end in a hard horizontal cut 20 px above the name (`menu3-wardrobe-hats`). Fix: fade the bottom 16 dp of the figure into the card.
5. The stage chip says "Previewing · Esc to revert" here but "Drag to turn" in `glass-wardrobe-full-1920-gui2`. Fix: one hint line ("Drag to turn · Esc to revert").

### Emote wheel: 9.5 (owner: hub)
1. "Click or let go" is always shown **(R3)** (`menu3-emote-wheel`, `glass-emotes-full-1920-gui2`). Fix: show it for the first 3 opens, then hide it.
2. The selected wedge's number chip pops out with the wedge (chip 2 sits about 416 px from the centre; the others sit at 400), which breaks the chip ring (`glass-emotes-full-1920-gui2`). Fix: keep the chips on a fixed radius.

### Mod browser: 9.0 (owner: hub)
1. The Featured icon tile still has a second inner frame **(R3)** (`menu3-modbrowser`). Fix: one frame.
2. The "FEATURED" eyebrow keeps a red slash mark next to the red tab underline (`menu3-modbrowser`). Fix: no slash; the eyebrow in n700 only.
3. The section header says "MOST POPULAR" while the sort dropdown says "Sort: Relevance" (`menu3-modbrowser`). Fix: a header that matches the sort ("Results"), or default the sort to Downloads.
4. On hover, the row fill equals the tag chip fill, so "Decoration" and "Optimization" lose their chips (`menu3-modbrowser-hover`, Iris Shaders). Fix: chips one step lighter than the hover fill.
5. The last visible row is cut by the footer note with no fade, and half an Install button shows (`menu3-modbrowser`). Fix: a 24 dp fade above the footer.

### Colour picker: 8.5 (owner: hub)
1. The trigger row is not visible in either shot, so the popover still reads as floating over the middle of the page, and it sits in a different place in each shot (x 720 vs 816) **(R3)** (`menu3-colorpicker`, `color-picker-list`). Fix: anchor it under the trigger swatch and keep the trigger row visible.
2. No old/new split preview **(R3)**. Fix: half the swatch shows the original colour, half the live one; click the old half to revert.
3. There are still two reds: red, then coral (`#FF5060`-ish) two places before white **(R3)** (`menu3-colorpicker`). Fix: replace coral with a teal or a dark green.
4. The title says "Text Colour" (Title Case) while every label in the app is sentence case. Fix: "Text colour".
5. The white preview swatch shows grey corner pixels (anti-aliasing against the wrong colour) (`menu3-colorpicker`). Fix: draw the swatch with the shape shader and a 1 dpx inner border.

### Panels and dialogs: 8.5 (owner: panels)
1. The confirm dialog's Cancel and Delete are still bare text with no button chrome; the body text is heavy, wide-tracked and tightly led (17 px leading); the quotes around "PvP" are straight ASCII; and a faint lighter box sits behind the body lines **(R3)** (`glass-dialog-full-1920-gui2`). Fix: Secondary Cancel and Danger Delete, BODY role with 1.5 line height, curly quotes, no text backing box.
2. Title casing still mixes "Cloud Backup", "Shader Packs", "Crosshair Editor", "Benchmark Scene", "Hypixel API Key" and "Open to Friends" with sentence-case "Add widget" and "What your packs need" **(R3)**. Fix: sentence case everywhere.
3. Keybinds: "Party Ping Ping Key" repeats a word. Names use "… Key" in Title Case ("Zoom Key") while the menu says "Zoom key". The conflict text says "Also Save Hotbar Activator +2" here and "Also bound to … and 2 more" in the menu. The footer still mentions modifiers, which the settings page no longer shows (`wp4-keybinds`). Fix: "Party ping key"; one label source for both screens; one conflict sentence; drop "and the modifiers".
4. Safe Start contradicts itself: the title says "Evade's modules are off", a green check line says "Every module is back on.", and the primary says "Turn all back on". There is also a ~60 px empty gap above the first line (`wp4-safe-start`). Fix: show the check line only after the action, and remove the gap.
5. Setup Tune: the gap before the "Tune for my PC" card is 40 px against 20 px between the other cards, and that card is 24 px wider. "Keep my own settings" ends 21 px inside the list's right edge. The Back chevron is large and bold while Continue's is small. "FPS Mode" has a capital M (`wp4-setup-tune`, `wp4-setup-tune-854`). Fix: equal gaps and widths; align right edges; one chevron size; "FPS mode".
6. 854×480: SMALL text is still about 6 device px in Setup cards and Schematics ("Built 0%", metadata) **(R3)** (`wp4-setup-tune-854`, `wp4-schematics-854`). Fix: larger text roles in the compact tier.
7. Waypoints still has about 95 px of empty body under three rows; Replays is still a large empty frame **(R3)** (`wp4-waypoints`, `wp4-replay-browser`). Fix: height = content, with a minimum.
8. Replays: the empty state still uses a camera icon under a film header icon, and "Share links" still uses a list icon **(R3)** (`wp4-replay-browser`). Fix: film for both; a link icon for Share links.
9. Shader Packs: the "Off" row is still red-tinted with a red slash **(R3)**, and the "In use" chip is green, a third accent on the view (`wp4-shader-packs`). Fix: a neutral selected row; "In use" in n700.
10. Cloud Backup: "Delete backup" is still not danger-styled **(R3)**. The counter "8 more" (top right of the field) does not say what it counts, and the "Not checked" status box says nothing useful next to the offline warning (`wp4-cloud-backup`). Fix: Danger ghost; "8 more characters"; hide the status box when the warning explains the state.
11. Crosshair Editor: the canvas top (y≈340) still doesn't line up with the Preview tiles (y≈318), and the canvas leaves voids above and below **(R3)** (`wp4-crosshair-editor`). Fix: top-align the canvas with the first tile row.
12. Quick Play: every mode card carries a red slash, and the selected game adds a red slash, a red dot and a red "BW" tile, which makes seven red marks in one view. The command lines are about 2:1 (`wp4-quick-play`). Fix: neutral mode cards; one red marker on the selection; commands in n600.
13. Profiles: the "New profile name..." and launcher "Search titles, games, tags..." placeholders use ASCII "..." (`menu3-profiles`). Fix: "…".

### HUD editor: 8.0 (owner: kit/panels)
1. At 854×480 the editor dock now sits on top of the compass (SE, S and the red "309m" waypoint marker show through it), and the compass overprints the hearts row (`wp4-hud-editor-854`). Fix: dock above the hotbar zone, and HudFlow keeps the compass out of the dock's rectangle.
2. At 1080 the "150°" label straddles the compass's bottom edge and touches the "Sprinting (Toggled)" chip **(R3)** (`wp4-hud-editor`). Fix: put the degrees inside the bar, with a 4 dp gap to the chip.
3. The EVADE watermark is still cut by the ArrayList panel's top edge at 1080 **(R3)** (`wp4-hud-editor`). Fix: start the ArrayList under the watermark's bounds (as already done at 854 and 1366).
4. Layout order still differs between sizes: CPS above FPS at 854, FPS above CPS at 1080 **(R3)** (`wp4-hud-editor-854`, `wp4-hud-editor`). Fix: keep the order; change only the position.
5. The item counter still shows six empty grey squares **(R3)** (`wp4-hud-editor`). Fix: hide empty slots in the preview, or show them dashed with "No items".
6. Add widget still lists the test add-ons "Example Bar" and "Example Ticks" **(R3)** (`wp4-hud-editor-add`). Fix: hide add-ons with test ids.
7. The selection readout chip has no right padding ("100%" touches the edge) (`wp4-hud-editor-selected`). Fix: the chip's padding on both sides.
8. "Pack Organizer" uses US spelling in the ArrayList (`wp4-hud-editor`, `kit-hud-obsidian`). Fix: "Pack Organiser".

### In-game HUD: 8.0 (owner: kit)
1. Smooth text still has a hard offset shadow (a dark ghost down-right on the ArrayList and on "180°") **(R3)** (`kit-hud-obsidian`). Fix: the spec's 1 dpx at 35%.
2. The EVADE watermark is still cut by the ArrayList panel at 1080 **(R3)** (`kit-hud-obsidian`). Fix: as HUD editor 3.
3. Compass crowding: "180°" touches the "S" above it and the Sprinting chip below it; the chip's top overlaps the compass's bottom edge. SE and SW are still about 2.6:1 **(R3)** (`kit-hud-obsidian`). Fix: degrees inside the bar with a 2 dp gap; SE/SW in n800; a 4 dp gap to the chip.
4. Uneven gaps in the left column: the FPS and CPS chips touch (0 px), while CPS to coordinates is 4 px (`kit-hud-obsidian`). Fix: one 4 dp gap.
5. Every ArrayList row ends in a red slash (17 red marks on screen) (`kit-hud-obsidian`). Fix: neutral markers, or none; keep red for the watermark only.
6. The compass and the Sprinting chip swap places between 1080 (compass on top) and 1366 GUI 4 (chip on top), and CPS/FPS swap too **(R3)** (`kit-hud-obsidian`, `hudshot-1366x768-gui4`, `kit-hud-854-pvp`). Fix: keep the order.
7. The panel fill is now close to obsidian (`#191E27`) but not n100 (`#0E1015`) **(R3, half fixed)**. Fix: n100 at the style opacity.
8. Toasts end 1 px right of the ArrayList (1911 vs 1910) (`kit-toasts-ingame`). Fix: share one right-margin constant.

### Launcher: 9.0 (owner: launcher)
1. Home news: the second card's image still leaves about 110 px of black on the left **(R3)** (`04-home`). Fix: cover-crop every news image to the card.
2. News dates still say 23 Nov 2026 for 3.0.0 posts, while What's New says 29 Nov **(R3)** (`04-home`). Fix: one source of truth for release dates.
3. Crash eyebrow: the caps tracking stops at "PvP", so "OF PvP" has a narrower gap than the other words (`33-home-crash`). Fix: track the whole line, or keep the instance name in a separate span with the same word gap.
4. Settings: the Evade Client row still has no tile while the F rows do; the folder path still starts with ASCII "...rs/Player"; the version card leaves about 180 px empty under three rows; the card says "Launcher 2.8.0 · Client 3.0.0" on a 2.8.1 / 3.0.1 build **(R3)** (`15-settings`). Fix: a tile for every row; elide the middle with "…"; shrink the card; read versions from the build.
5. Clips: the status pill says "Instant replay on with Minecraft" where launcher pages say "Clips is off" **(R3)**. "Library" appears as a tab, then as the page heading under "Clips". The scrollbar track shows with nothing to scroll. The search placeholder uses ASCII "..." (`17-clips-library`, `24-small-clips-library`). Fix: one status vocabulary; drop the repeated heading; hide the empty track; "…".
6. Instances: truncation uses ASCII "4 GB..." (`10-instances`). Fix: "…".

### Evade Glass: 8.0 (owner: glass)
1. Over pure white, Lite is still flat grey with a wide grey halo, and darker vertical bands still show at the panels' inner left and right edges **(R3)** (`glass-probe-lite`). Fix: tint toward n100 with less alpha and a tighter ambient shadow over light backdrops; no edge vignette in Lite.
2. Full: dark notches still appear where the backdrop's black lines cross the rim, and colour smudges show along the bottom of WINDOW **(R3)** (`glass-probe-pattern-full`). Fix: clamp the refraction offset near the rim; sample the blurred backdrop for the lip.
3. SHEET still lets the stripes through far more than the other materials, and its secondary text crosses them **(R3)** (`glass-probe-pattern-full`). Fix: the same frost floor for every material that holds text.
4. Lite over the pattern lets the large backdrop lettering read clearly through WINDOW and CARD (`glass-probe-pattern-lite`). Fix: a minimum frost or tint in Lite under any panel that holds text.
5. The LITE "L 0.045 (cap 0.044)" guard from R3 could not be checked from screenshots this round. Untested on a real GPU and with an Iris pack (open item, still open).

---

## 3. Coverage and test results from this run

- Full client gametest: **1,240 / 1,240 pass**.
- Screenshot runs (cloud, software GL): `menuv3only` 62 pass (the MenuV3Test set that was missing in R3: wardrobe hats/pets/capes, emote wheel, mod browser and hover, colour picker, profiles, classic, 854 and 4K menus); `titleshots` 5 pass; `wp4tests` 477 pass (including `HudUpgradesTest.smallWindow`, which failed in R3); `glasstest` 15 pass. `wp4shots` and `menushot` produced all their screenshots, then hit the known harness exit quirk ("did not finish on the title screen"); the shots are complete.
- Launcher, Clips and worker unit tests pass. Cosmetics QA 130 / 130.
- Sampled for this review: every distinct screen in all seven sets, the 854×480, 1280×720, 1366×768 and 480×854 variants, Classic, Midnight and OLED themes, Full/Lite/Off glass at 1080 and 4K, and pixel crops for alignment, colour and small text. Not covered: the launcher Mods page with live data (needs `-Devade.shots.live=true`), a real GPU, and an Iris shader pack.

## 4. Suggested order for round 5

1. HUD and HUD editor (the lowest areas with Glass): the watermark/ArrayList stacking at 1080, the compass degrees inside the bar with real gaps, the 854 dock/compass overlap, a soft text shadow, one size-independent order, even chip gaps, and hide test add-ons and empty item slots.
2. Red discipline pass: muted row toggles, the worn-card slash in Wardrobe, Quick Play mode slashes, ArrayList slashes, Shader Packs "Off" row, the Featured eyebrow slash, Setup's selected-card wash.
3. Wording pass: sentence-case titles and references ("Zoom level", "Text colour", "Cloud backup"), "Party ping key", "Better Chat", "Pack Organiser", one conflict sentence, Safe Start's contradiction, "Most popular" vs "Relevance", "…" instead of "...", and build-driven version labels.
4. Evade Glass: Lite over light backdrops, rim notches, and a frost floor for SHEET and Lite.
5. Small-window text (rail mode at 1366/1280, the compact tier at 854), then the per-area polish items above.
