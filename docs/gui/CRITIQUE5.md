# Evade GUI "Obsidian": review 5 (independent re-score of 3.0.2)

Stance: strict, against the owner's bar (DESIGN.md, last section): a 10 means no flaw of any kind, however small.
I judged only what is visible in screenshots of the new build (Evade 3.0.2 / Launcher 2.8.2 / Clips 1.2.3, commit
`af9015b`), rendered on software GL (llvmpipe) under xvfb. I did not judge the code or the intent. "dp" means design px.
Screenshot names are the gametest/launcher output names, without their numeric prefix (sets: `titleshots`, `menushot`,
`menuv3only`, `wp4shots`, `wp4tests`, `glasstest` / `glass`, `launcher`). Items that review 4 raised and that are still
visible are marked **(R4)**; items that review 3 already raised and are still visible are marked **(R3)**. New findings
carry no marker.

## 0. What changed since CRITIQUE4.md

Fixed, and fixed well:
- In-game HUD: the compass degrees now sit inside the bar with clear gaps above and below, and the Sprinting chip no longer overlaps it. The EVADE watermark clears the ArrayList. The left column has one even gap (11 px between every chip at 1080). The ArrayList slashes are neutral grey, not red. The order is the same at 1080, 1366 and 854 (compass on top, FPS above CPS). The smooth-text shadow is now soft. Toasts end at the ArrayList's right edge (both 1907 px). "Pack Organiser" uses UK spelling.
- HUD editor: the 854×480 dock no longer covers the compass, the watermark is clear at 1080, and FPS/CPS keep the same order at every size.
- Menu: every module has its own glyph (Inventory Blur, Hit Colour, Particles, 1.7 Animations, Light Overlay and Notifier all changed), "Better Chat" is spaced, and row toggles are neutral (white track, dark knob) with red kept for the header toggle. 1366×768 GUI 4 and 1280×720 GUI 3 now show the full layout instead of rail mode, and the hover pin star has a gap after the name.
- Settings: references to other settings are sentence case ("instead of Zoom level", "(with Show only below)", "Custom uses Custom accent", "Cinematic camera").
- Wardrobe: the worn card has lost the red wash and diagonal; it now has a thin red left edge.
- Mod browser: the Featured icon has one frame, and the section header says "Results" to match "Sort: Relevance".
- Title: What's New puts the date in the header line for every release.
- Panels: the confirm dialog has a Secondary Cancel and a Danger Delete with chrome, and curly quotes around “PvP”. Tool titles are sentence case ("Cloud backup", "Shader packs", "Crosshair editor", "Benchmark scene"). Keybinds says "Party ping key" and uses the same "Also bound to … and N more" sentence as the menu. Safe Start no longer contradicts itself. Setup Tune has four equal columns and says "FPS mode". Replays uses a film glyph for both the header and the empty state, and a link glyph for Share links. Shader Packs: the Off row has a neutral icon and a neutral "In use" chip. Cloud backup's counter says "8 more characters". Quick Play mode cards no longer carry red slashes.
- Launcher: news dates and What's New agree (29 Nov 2026). The Evade Client row in Settings has a tile, and the version card reads "Launcher 2.8.2 · Client 3.0.2" from the build.
- Evade Glass: Lite has lost the dark edge vignette (edges now ramp 64→56 instead of dipping), and its shadow over white is tighter (sampled 204 at 5 px below WINDOW, was 178).

Regressions and new problems found this round (detailed below): the confirm dialog's body text now runs past the dialog's right edge; at 854×480 the HUD editor dock overlaps the Keystrokes space bar and the potions and keystrokes widgets are pushed in next to the crosshair; the waypoint distance marker is drawn in the pixel font with a doubled red ghost over the compass ticks; the title's friends variant stretches What's New line spacing and truncates "1 friend on…".

Net: about **8.7 → 8.8**. The HUD made the biggest jump (8.0 → 9.0). Evade Glass did not move: the pattern probes are pixel-for-pixel the same as in review 4 outside Lite-over-white. The colour picker also did not change. Most of what is left is small: alignment, wording, empty space, and red used for selection on a few screens.

---

## 1. Scores

| Area | R1 | R2 | R3 | R4 | **R5** |
|---|---|---|---|---|---|
| Title + splash | 7.0 | 8.5 | 9.0 | 9.0 | **9.0** |
| Menu (mods list) | 7.0 | 8.5 | 8.5 | 8.5 | **9.0** |
| Settings page | 7.0 | 8.0 | 8.5 | 9.0 | **9.0** |
| Wardrobe | 6.5 | 7.5 | 8.0 | 9.0 | **9.0** |
| Emote wheel | 5.0 | 8.0 | 8.5 | 9.5 | **9.5** |
| Mod browser | 6.0 | 8.0 | 8.5 | 9.0 | **9.0** |
| Colour picker | 6.5 | 7.5 | 8.0 | 8.5 | **8.5** |
| Panels and dialogs | 6.5 | 7.5 | 8.5 | 8.5 | **8.5** |
| HUD editor | 5.5 | 6.5 | 7.0 | 8.0 | **8.5** |
| In-game HUD | – | 6.5 | 7.0 | 8.0 | **9.0** |
| Launcher | 7.0 | 8.5 | 9.0 | 9.0 | **9.0** |
| Evade Glass | – | 7.5 | 8.0 | 8.0 | **8.0** |
| **Overall** | ~6.6 | ~7.8 | ~8.2 | ~8.7 | **~8.8** |

---

## 2. Fix list per area (every item is a flaw under the zero-flaw bar)

### Title + splash: 9.0 (owner: title)
Fixed from R4: item 3 (date placement). R4 item 5 is partly fixed: the dropped bullet no longer shows, but only because the changelog content changed.
1. There is still a ~20% dead band under the columns at 1080p (cards end at y≈828, footer at 1050) **(R3)** (`wp2-title-1920x1080-gui2`). Fix: centre the three columns vertically between the top margin and the footer.
2. Continue Playing (empty) still has ~130 px of void between "Servers you join show up here." and "Add a server" at 1080, and at 1366 the empty-state line is still missing, which leaves a blank box under the header rule **(R4)** (`wp2-title-1920x1080-gui2`, `wp2-title-1366x768-gui2`). Fix: size the card to its content and show the empty-state line at every size.
3. The friends variant stretches What's New: the headline gets ~40 px line spacing (24 px in the normal shot) and the bullets spread out to fill the card. Multiplayer's chip is cut to "1 friend on" (`wp2-title-friends`). Fix: top-align the card content with fixed leading, and let the chip read "1 friend online" or shrink to "1 online".
4. The globe, accessibility and (at 854) hanger footer tiles are still unlabelled. At 480×854 the hanger still appears twice (pill row and footer) and the footer text is about 5 px **(R3)** (`wp2-title-854x480-gui2`, `wp2-title-480x854-gui1`). Fix: tooltips, visible labels at widths of 1280 or more, drop the duplicate hanger, and give the footer a minimum TINY size.
5. Classic: Multiplayer's chevron is still invisible, and the caps headers are still tracked wide ("W H A T ' S  N E W", "C O N T I N U E  P L A Y I N G") **(R3)** (`wp2-title-classic`). Fix: a white chevron at 60%, and tracking of +1 px.
6. Your Look: the plinth ring still sits ~10 px from the card's bottom edge while the Wardrobe button keeps ~27 px **(R4)** (`wp2-title-1920x1080-gui2`). Fix: inset the plinth by the card padding.
7. "Options..." uses ASCII dots, while the rest of the product now uses "…" (`wp2-title-1920x1080-gui2`). Fix: override the label with "Options…".

### Menu (mods list): 9.0 (owner: hub)
Fixed from R4: items 3 (one pair is left, item 4 below), 4, 5 (rail mode) and 6.
1. The description column still starts at a fixed x (778), leaving a ~170 px gutter after "No Fog" **(R3)** (`menushot-list`). Fix: start the column at the longest visible name plus s6, capped.
2. The selected sidebar item still stacks a rim border, a red gradient wash and a red slash **(R3)** (`menushot-list`, `glass-morph-sidebar-settled-1920-gui2`). Fix: drop the border, and keep the slash and a lighter wash.
3. The gear rule still differs between views: Cards shows a gear on every card (No Fog, No Render, Camera Distance…), while List shows it only on enabled rows **(R3)** (`menushot-cards`, `menushot-list`). Fix: show the gear when the module has settings, in every view.
4. Clips and Replay share almost the same film glyph (`glass-morph-sidebar-settled-1920-gui2`). Fix: a clapper or scissors for Clips; keep the film reel for Replay.
5. At 1366×768 GUI 4 and 1280×720 GUI 3 the full layout now fits, but descriptions and chips are ~5–6 device px with uneven letter spacing ("sickne s s", "5/32 on", "Ctrl F") (`menushot-1366x768-gui4`, `menushot-1280x720-gui3`). Fix: snap smooth text to whole device pixels at fractional dpx/dp, or use one size up for SMALL at these scales.
6. Classic: the Tools grid order still differs from Modern, "Screensh…" still truncates, off toggles still show a "Γ" glyph, and the caps headers are still tracked wide **(R3)** (`menu3-classic`). Fix: as in R3.
7. In-menu toasts cover the View segmented control and the first row's description (`glass-toasts-full-1920-gui2`). Fix: inside a full-screen Evade screen, start the toast stack under the header row.

### Settings page: 9.0 (owner: hub)
Fixed from R4: items 2 (row toggles) and 3 (references).
1. The menu's conflict chip still says "Save Hotbar Activator", while Keybinds now says "Save hotbar" **(R3)** (`menushot-settings`, `wp4-keybinds`). Fix: one label source for both screens.
2. The breadcrumb is still "All mods ›" with a trailing chevron that leads nowhere **(R4)** (`menushot-settings`). Fix: "All mods › Zoom", or drop the chevron.
3. The page header still differs between module pages (breadcrumb) and the client Settings page (eyebrow "Evade") **(R4)** (`menu3-settings-client`). Fix: one header pattern.
4. At 1366 GUI 4, descriptions now show but are ~5 px, and the amber conflict text is ~6 px with broken spacing ("Also bound to Save Hotbar Activator") (`menushot-1366x768-gui4-settings`). Fix: see Menu 5.

### Wardrobe: 9.0 (owner: hub)
Fixed from R4: item 1 (worn card).
1. The selected card still sits ~3 px higher than its neighbours (top edge at 241/242 vs 244/245) and its name 1 px lower **(R4)** (`menu3-wardrobe-hats`, `menu3-wardrobe-tall`). Fix: draw selection as a border or fill only, with no offset.
2. The stage floor ring's dotted bottom edge still meets the stage's inner floor edge and its last dashes merge and clip **(R3)** (`menu3-wardrobe-hats`). Fix: inset the ring by 12 dp.
3. The bust crops still end in a hard horizontal cut ~20 px above the name (`menu3-wardrobe-hats`). Fix: fade the bottom 16 dp of the figure into the card **(R4)**.
4. The stage hint is still "Previewing · Esc to revert" in a centred chip in one state and a bare right-aligned "Drag to turn" in another **(R4)** (`menu3-wardrobe-hats`, `glass-wardrobe-full-1920-gui2`). Fix: one chip in one place ("Drag to turn · Esc to revert").
5. The worn marker is colour only (a red edge, no word), so it can't be told apart from a focus mark (`menu3-wardrobe-tall`). Fix: add a neutral "Wearing" chip in the card corner.
6. On the stage the pet's wing clips through the wizard hat's brim (`menu3-wardrobe-gui3`). Fix: push the shoulder-pet anchor out by the hat's brim radius when a hat is worn.

### Emote wheel: 9.5 (owner: hub)
1. "Click or let go" is always shown **(R3)** (`menu3-emote-wheel`, `glass-emotes-full-1920-gui2`). Fix: show it for the first 3 opens, then hide it.
2. The selected wedge's number chip still pops out with the wedge (chip 2 at 416 px from the centre, the others at 399–401) **(R4)** (`menu3-emote-wheel`). Fix: keep the chips on a fixed radius.

### Mod browser: 9.0 (owner: hub)
Fixed from R4: items 1 and 3. Item 5 is partly fixed.
1. The "FEATURED" eyebrow still has a red slash next to the red tab underline **(R4)** (`menu3-modbrowser`). Fix: no slash; the eyebrow in n700 only.
2. On hover the tag chips still lose their fill ("Decoration", "Optimization" on Iris Shaders; "Optimization" on Sodium) **(R4)** (`menu3-modbrowser-hover`). Fix: chips one step lighter than the hover fill.
3. The last row now fades its description, but the icon, name, download count and half an Install button still meet the footer rule with a hard cut **(R4, partly fixed)** (`menu3-modbrowser`). Fix: a 24 dp fade over the whole row above the footer.
4. The gap between the Featured card and "RESULTS" (~55 px) is about twice the gap between result rows (~14 px) (`menu3-modbrowser`). Fix: s6 above the section eyebrow, the same as the menu's category headers.

### Colour picker: 8.5 (owner: hub)
Nothing from R4 is fixed.
1. The trigger row is not visible, and the popover still sits in a different place in each shot (x 720/y 160 vs x 816/y 214) **(R3)** (`menu3-colorpicker`, `color-picker-list`). Fix: anchor it under the trigger swatch and keep the trigger row visible.
2. There is still no old/new split preview **(R3)**; only a faint vertical seam shows at the swatch centre. Fix: half the swatch shows the original colour and half the live one; click the old half to revert.
3. There are still two reds: red (`#E11D2E`), then coral (`#FF4D5E`) two places before white **(R3)** (`menu3-colorpicker`). Fix: replace coral with teal or a dark green.
4. The title is still "Text Colour" in Title Case **(R4)**. Fix: "Text colour".
5. The white preview swatch still shows grey corner pixels (a square underlay behind a rounded swatch) **(R4)** (`menu3-colorpicker`). Fix: draw the swatch and its underlay with the shape shader, with a 1 dpx inner border.

### Panels and dialogs: 8.5 (owner: panels)
Fixed from R4: items 2 (mostly), 3 (mostly), 4 (mostly), 8, 9 and 13 (appears fixed: "New profile name…"), plus the button chrome in item 1. This is real progress, but the confirm dialog regressed (item 1), which holds the score.
1. The confirm dialog's first body line now runs past the dialog's right edge ("This" ends at x≈1052, the frame at ≈1043). The body is still heavy, wide-tracked and tightly led **(R3)** (`glass-dialog-full-1920-gui2`, `kit-gallery-dialog`). Fix: wrap to the content width (frame minus padding), use the BODY role with 1.5 line height, and add a test that text bounds stay inside the frame.
2. Title casing is still mixed: "Quick Play", "Hypixel API Key" and "Open to Friends" next to "Cloud backup" and "Shader packs". Cloud backup's own warning says "Cloud Backup needs…" **(R4, partly fixed)** (`wp4-quick-play`, `wp4-hypixel-key`, `wp4-open-to-friends`, `wp4-cloud-backup`). Fix: sentence case for tool titles; keep Title Case only for proper names ("Hypixel API key").
3. Dialog footers use three Cancel styles: bare text in Name your island, a Secondary button in Hypixel API key, and a bare "Back" with a Secondary "OK" in Open to Friends (`wp4-server-prompt`, `wp4-hypixel-key`, `wp4-open-to-friends`). Fix: Cancel/Back is always Secondary, and the confirming action is always Primary (or Danger).
4. Keybinds: row names are machine-built ("World map open key", "Clips save clip key", "Cosmetics emote wheel key"), vanilla names keep Title Case ("Pick Block") next to "Save hotbar", and the footer line has no full stop and capitalises "Toggle or Hold" (`wp4-keybinds`). Fix: hand-written labels ("Open world map", "Save clip", "Emote wheel"), one case rule, and "…with toggle or hold."
5. Safe Start: the result state still uses a warning-triangle icon, and there is still a ~60 px empty gap above the first line **(R4, partly fixed)** (`wp4-safe-start`). Fix: a check icon tile for the "back on" state, and remove the gap.
6. Setup Tune: "Keep my own settings" still ends ~21 px inside the list's right edge, and the Back chevron is still large and bold while Continue's is small **(R4)**. The selected mode card ("Balanced") still has a red wash plus a red check badge (`wp4-setup-tune`). Fix: align right edges, use one chevron size, and use a neutral selected fill with the red badge only.
7. 854×480: SMALL text is still about 5–6 device px in Setup cards and Schematics ("Built 0%", metadata, layer labels) **(R3)** (`wp4-setup-tune-854`, `wp4-schematics-854`). Fix: larger text roles in the compact tier.
8. Waypoints still has ~95 px of empty body under three rows **(R3)** (`wp4-waypoints`). Quick Play leaves ~420 px empty under six mode cards (`wp4-quick-play`). Fix: height = content, with a minimum.
9. Cloud backup: "Delete backup" is still not Danger-styled, and the "Not checked" status box still sits next to an offline warning that already explains the state **(R3)** (`wp4-cloud-backup`). Fix: Danger ghost; hide the status box when the warning shows.
10. Crosshair editor: the canvas top (y≈340) still doesn't line up with the Preview tiles (y≈318), with voids above and below **(R3)** (`wp4-crosshair-editor`). Fix: top-align the canvas with the first tile row.
11. Quick Play: the selected game still carries four red marks (slash, wash, red dot, red "BW" tile), and the command lines are still about 2:1 **(R4, partly fixed)** (`wp4-quick-play`). Fix: one red marker on the selection, and commands in n600.
12. Straight ASCII quotes remain in body copy: Open to Friends step 2 ("Open to Friends"), Add widget's Connection Watch ("Server not responding") and the world-invite toast ("Island") (`wp4-open-to-friends`, `wp4-hud-editor-add`, `kit-toasts-ingame`). Fix: curly quotes everywhere, as in the confirm dialog.
13. "Bed Wars" in Setup's Hypixel card vs "BedWars" in Quick Play and Add widget (`wp4-setup-styles`, `wp4-quick-play`). Fix: "BedWars" everywhere. The style cards also leave ~100 px empty under each description (`wp4-setup-styles`). Fix: shorter cards, or centre the content.

### HUD editor: 8.5 (owner: kit/panels)
Fixed from R4: items 1 (dock vs compass), 2, 3, 4 and 8.
1. At 854×480 the dock's top-right corner now overlaps the Keystrokes space bar, and HudFlow pushes the potions and Keystrokes widgets in next to the crosshair (potions at x≈450–560, y≈150–255) (`wp4-hud-editor-854`). Fix: reserve the dock's rectangle in HudFlow, and when the right column overflows, wrap it to a second column at the screen edge instead of pushing it inward.
2. The waypoint distance marker ("◂309m") is drawn in the pixel font with a doubled red ghost, sits on top of the compass's first tick and touches its top-left corner (`wp4-hud-editor-selected`, `wp4-hud-editor-854`). Fix: smooth font, the HUD soft shadow, and clamp markers inside the bar's padding.
3. The item counter still shows six empty grey squares **(R3)** (`wp4-hud-editor`). Fix: hide empty slots in the preview, or show them dashed with "No items".
4. Add widget still lists the test add-ons "Example Bar" and "Example Ticks" **(R3)** (`wp4-hud-editor-add`, `wp4-hud-editor-add-dock-854`). Fix: hide add-ons with test ids.
5. The selection readout chip still has no right padding ("100%" touches the edge) **(R4)** (`wp4-hud-editor-selected`). Fix: the chip's padding on both sides.
6. The ArrayList's first entry reads "Schematics house" (a lower-case schematic name glued to the module name) (`wp4-hud-editor`). Fix: "Schematics · house", or the module name only.
7. The shortcuts sheet mixes "Shift Click" with "Right-click" (`wp4-hud-editor-help`). The context menu covers the selected widget and its readout chip (`wp4-hud-editor-menu`). Fix: "Shift-click"; open the menu beside the selection.

### In-game HUD: 9.0 (owner: kit)
Fixed from R4: items 1, 2, 4, 5, 6 and 8, and most of 3.
1. SE and SW on the compass are still about 2.6:1 against the bar **(R3)** (`kit-hud-obsidian`). Fix: n800.
2. The panel fill is still `#191E27`, not n100 (`#0E1015`) **(R3)** (`kit-hud-obsidian`). Fix: n100 at the style opacity.
3. The ArrayList panel's top and bottom padding (~2–3 px) is half its side padding (~6 px), so the first and last names sit on the panel edge (`kit-hud-obsidian`). Fix: the same s2 inset on all four sides.
4. The world-invite toast uses straight quotes ("Island"), and its progress bars stop ~140 px short of the toast's right edge at full time (`kit-toasts-ingame`). Fix: curly quotes; the bar spans the content width.

### Launcher: 9.0 (owner: launcher)
Fixed from R4: items 2 and 4 (tile and versions).
1. Home news: the second card's image still leaves ~110 px of black on the left **(R3)** (`04-home`, `22-small-1280x720`). Fix: cover-crop every news image to the card.
2. Crash eyebrow: "OF PvP" still has a narrower word gap than the rest of the tracked line **(R4)** (`33-home-crash`). Fix: track the whole line, including the instance name.
3. Settings: the folder path still starts with ASCII "...rs/Player", and the version card still leaves ~250 px empty above "Remove the old Evade Clips app" **(R3)** (`15-settings`). Fix: elide the middle with "…", and size the card to its rows.
4. Clips: the status pill still says "Instant replay on with Minecraft" while other pages say "Clips is off"; "Library" is still both the tab and the page heading; the scrollbar track still shows with nothing to scroll; the search placeholder still ends in ASCII "..." **(R3)** (`17-clips-library`). Fix: one status vocabulary; drop the repeated heading; hide the empty track; "…".
5. Instances: truncation still reads "4 GB..." and "2 GB ·..." **(R4)** (`10-instances`), and the instance folder path starts with ASCII "...yer". Fix: "…", and drop the trailing separator before it.
6. Launcher toggles are full red (Launcher updates, Evade Glass, FPS mods, Resource pack features), while the client moved row toggles to neutral this round (`15-settings`, `10-instances`). Fix: the same neutral on-track in the launcher.

### Evade Glass: 8.0 (owner: glass)
Fixed from R4: the Lite edge vignette (part of item 1).
1. Over pure white, Lite is still flat mid-grey (sampled 56) rather than tinted toward n100, and WINDOW still casts a wide grey shadow below it **(R3, partly fixed)** (`glass-probe-lite`). Fix: tint toward n100 with less alpha over light backdrops, and tighten WINDOW's ambient shadow to match CARD.
2. Full: dark notches still appear where the backdrop's black lines cross the rim, and colour smudges still show along the bottom of WINDOW and CARD **(R3)** (`glass-probe-pattern-full`; mean difference from R4 under 1 level). Fix: clamp the refraction offset near the rim; sample the blurred backdrop for the lip.
3. SHEET still lets the stripes through far more than the other materials, and its secondary text still crosses them **(R3)** (`glass-probe-pattern-full`, unchanged from R4). Fix: the same frost floor for every material that holds text.
4. Lite over the pattern still lets the large "EVADE GLASS" lettering read clearly through WINDOW and CARD, and the stripes show under all four panels **(R4)** (`glass-probe-pattern-lite`). Fix: a minimum frost or tint in Lite under any panel that holds text.
5. Untested on a real GPU and with an Iris pack (open item, still open).

---

## 3. Coverage and test results from this run

- Screenshot runs (cloud, software GL, commit `af9015b`): `menuv3only` 62 pass / 0 fail; `titleshots` 5 pass; `wp4tests` 477 pass / 0 fail (909 shots), then the known harness exit ("did not finish on the title screen") after all shots were written; `glasstest` 15 pass. `wp4shots` (52 shots) and `menushot` (13 shots) produced all their screenshots, then hit the same known exit quirk. None of these exits is a GUI issue.
- Launcher: 49 screenshots. The Mods page with live data was skipped (it needs `-Devade.shots.live=true`).
- Not run for this review: the full client gametest, the unit tests and cosmetics QA (screenshot review only; no gradle).
- Sampled for this review: every distinct screen in the seven sets; the 854×480, 1280×720, 1366×768 and 480×854 variants; Classic; Full/Lite/Off glass at 1080 and the pattern/white probes, compared pixel by pixel with review 4's set (`/tmp/claude-0/r4`); and pixel crops for alignment (card tops, chip radii, toast edges, HUD gaps), colour (chips, swatches, HUD fill) and small text. Timing artifacts were not counted (for example the waypoint marker only shows in the editor shots once the waypoint fixture has loaded, and the Classic Singleplayer subtitle is its focus state).

## 4. Suggested order for round 6

1. Fix the regressions first: wrap the confirm dialog's body inside its frame (add a bounds test); at 854×480, reserve the HUD editor dock's rectangle and wrap the right column at the screen edge instead of pushing potions and Keystrokes towards the crosshair.
2. Evade Glass (the lowest area, unchanged in the probes): a frost floor for SHEET and for every Lite panel that holds text, rim-notch clamping and the lip sample in Full, and a Lite tint toward n100 over light backdrops.
3. Colour picker (unchanged): anchor under the trigger, an old/new split swatch, teal instead of coral, "Text colour", and clean swatch corners.
4. HUD and HUD editor polish: a smooth waypoint marker inside the compass padding, hide test add-ons and empty item slots, readout chip padding, n100 panel fill, SE/SW in n800, even ArrayList padding, and "Schematics · house".
5. Wording pass: one "Save hotbar" label everywhere, sentence-case tool titles ("Quick play", "Hypixel API key", "Open to friends"), curly quotes in all copy, "…" in Options, the launcher paths, Instances and the Clips search, "BedWars" everywhere, hand-written keybind names, and one Clips status vocabulary.
6. Red discipline, round two: neutral launcher toggles; one red marker on selected items in Quick Play, Setup Tune and the menu sidebar (drop the border and the heavy wash); no red slash on the Featured eyebrow.
7. Dialog consistency: one footer pattern (Secondary Cancel/Back, Primary or Danger action), a Danger ghost "Delete backup", Safe Start's check icon with no gap, and Setup Tune's chevrons and right edge.
8. Small-window text: whole-pixel snapping or one size up for SMALL at 1.25 dpx/dp (menu and settings at 1366/1280), and larger roles in the 854 compact tier (Setup, Schematics, title footer at 480×854).
9. Empty space and alignment: title columns centred vertically, Continue Playing sized to content (with its empty line at 1366), Waypoints, Quick Play and the launcher version card sized to content, the Crosshair canvas top-aligned, and the Your Look plinth inset.
10. Per-area leftovers: wardrobe selection offset, ring inset, bust fade and one hint chip; the emote chip radius and the "Click or let go" fade-out; mod browser hover chips and the bottom fade; the menu description column, gear rule, Clips glyph and Classic fixes; the title friends-variant leading and labelled footer tiles.
