# Evade GUI "Obsidian": review 6 (independent re-score of 3.0.3)

Stance: strict, against the owner's bar (DESIGN.md, last section): a 10 means no flaw of any kind, however small.
I judged only what is visible in screenshots of the new build (Evade 3.0.3 / Launcher 2.8.3, commit `13c8db0`),
rendered on software GL (llvmpipe) under xvfb. I did not judge the code or the intent. "dp" means design px.
Screenshot names are the gametest/launcher output names, without their numeric prefix (sets: `titleshots`, `menushot`,
`menuv3only`, `wp4shots`, `wp4tests`, `glasstest` / `glass`, `launcher`). Items that review 5 raised and that are still
visible are marked **(R5)**; items that review 4 raised and that are still visible are marked **(R4)**; items that
review 3 already raised and are still visible are marked **(R3)**. New findings carry no marker.

## 0. What changed since CRITIQUE5.md

Fixed, and fixed well:
- Both regressions from review 5 are gone. The confirm dialog's body now wraps inside its frame (the first line ends at x≈1005, the frame at ≈1043). At 854×480 the HUD editor no longer pushes potions and Keystrokes towards the crosshair: both move to the free left column, and the dock clears every widget.
- HUD and HUD editor: SE and SW on the compass are now legible; the ArrayList plate has padding on all four sides; the selection readout chip has right padding; the ArrayList reads "Schematics · house"; the item counter shows sample armour instead of six empty squares; the shortcuts sheet says "Shift-click"; the world-invite toast uses curly quotes. The waypoint marker is now in the smooth font, and its red ghost is much fainter.
- Colour picker: the title is "Text colour", coral is replaced by teal, and the preview swatch has clean rounded corners.
- Panels: the Safe Start result uses a check tile; Cloud backup hides the "Not checked" box behind the offline warning; Setup Tune's selected card is neutral with only the red badge, Back has no chevron, and "Keep my own settings" lines up with the list (within ~5 px); "Hypixel API key" is sentence case; "BedWars" is spelled the same everywhere; Add widget uses curly quotes; Keybinds uses hand-written names for most rows ("Open world map", "Save clip", "Emote wheel") and "Pick block" in sentence case; the Quick Play game tile is neutral (one small red dot instead of a red tile).
- Settings: the conflict text now says "Save hotbar", the same as Keybinds.
- Title: the Options tile reads "Options…".
- Mod browser: the "FEATURED" eyebrow has lost its red slash.
- Launcher: every toggle uses the neutral on-track (white track, dark knob), the same as the client rows.
- Evade Glass: Lite over the pattern is now almost opaque under text (the darkest-to-lightest spread inside WINDOW fell from 13–59 to 15–28, standard deviation 18.0 → 4.1), Lite over white is tinted toward n100 (sampled `#17191E` inside WINDOW, was flat grey), WINDOW's shadow over white is tighter (222 at 5 px below, was 204), and Full SHEET no longer shows the stripes (spread 16–25, was 16–57).

Regressions and new problems found this round (detailed below): in the Cards view the module descriptions now run past the card's right edge (into the gutter between cards); the launcher's news card dates 3.0.3 as 29 Nov 2026 while the client's What's New dates it 30 Nov 2026, and the two describe the release differently; in Classic the second What's New bullet now truncates ("…whose text…"); Clips says "Favorites" (US spelling).

Net: about **8.8 → 9.0**. The biggest moves are Evade Glass (8.0 → 8.5), the colour picker (8.5 → 9.0), panels (8.5 → 9.0) and the HUD editor (8.5 → 9.0). The menu drops half a point for the Cards overflow. Evade Glass Full is pixel-for-pixel the same as in review 5 outside SHEET, so the rim notches and lettering smudges are untouched.

---

## 1. Scores

| Area | R1 | R2 | R3 | R4 | R5 | **R6** |
|---|---|---|---|---|---|---|
| Title + splash | 7.0 | 8.5 | 9.0 | 9.0 | 9.0 | **9.0** |
| Menu (mods list) | 7.0 | 8.5 | 8.5 | 8.5 | 9.0 | **8.5** |
| Settings page | 7.0 | 8.0 | 8.5 | 9.0 | 9.0 | **9.0** |
| Wardrobe | 6.5 | 7.5 | 8.0 | 9.0 | 9.0 | **9.0** |
| Emote wheel | 5.0 | 8.0 | 8.5 | 9.5 | 9.5 | **9.5** |
| Mod browser | 6.0 | 8.0 | 8.5 | 9.0 | 9.0 | **9.0** |
| Colour picker | 6.5 | 7.5 | 8.0 | 8.5 | 8.5 | **9.0** |
| Panels and dialogs | 6.5 | 7.5 | 8.5 | 8.5 | 8.5 | **9.0** |
| HUD editor | 5.5 | 6.5 | 7.0 | 8.0 | 8.5 | **9.0** |
| In-game HUD | – | 6.5 | 7.0 | 8.0 | 9.0 | **9.0** |
| Launcher | 7.0 | 8.5 | 9.0 | 9.0 | 9.0 | **9.0** |
| Evade Glass | – | 7.5 | 8.0 | 8.0 | 8.0 | **8.5** |
| **Overall** | ~6.6 | ~7.8 | ~8.2 | ~8.7 | ~8.8 | **~9.0** |

---

## 2. Fix list per area (every item is a flaw under the zero-flaw bar)

### Title + splash: 9.0 (owner: title)
Fixed from R5: item 7 ("Options…"). Nothing else moved.
1. There is still a ~20% dead band under the columns at 1080p (cards end at y≈828, footer at 1050) **(R3)** (`wp2-title-1920x1080-gui2`). Fix: centre the three columns vertically between the top margin and the footer.
2. Continue Playing (empty) still has ~120 px of void between "Servers you join show up here." and "Add a server" at 1080, and at 1366 the empty-state line is still missing, which leaves a blank box under the header rule **(R4)** (`wp2-title-1920x1080-gui2`, `wp2-title-1366x768-gui2`). Fix: size the card to its content and show the empty-state line at every size.
3. The friends variant still stretches What's New: the two-line headline gets ~40 px leading (24 px in the normal shot) and the bullets spread out to fill the card; Multiplayer's chip is still cut to "1 friend on" while the profile card says "1 friend online" **(R5)** (`wp2-title-friends`). Fix: top-align the card content with fixed leading; let the chip read "1 online".
4. The globe and accessibility footer tiles are still unlabelled. At 480×854 the hanger still appears twice (pill row and footer). The footer text at 854×480 and 480×854 is ~5 px and loses its dots ("Minecraft 1 21 11", "Evade Client 3 0 3") **(R3)** (`wp2-title-854x480-gui1`, `wp2-title-480x854-gui1`). Fix: tooltips, visible labels at widths of 1280 or more, drop the duplicate hanger, and a minimum TINY size for the footer.
5. Classic: Multiplayer's chevron is still barely visible (dark grey on mid grey), the caps headers are still tracked wide ("W H A T ' S  N E W", "C O N T I N U E  P L A Y I N G"), and the second What's New bullet now truncates ("…and dialogs whose text…") while Modern shows it in full **(R3)** (`wp2-title-classic`). Fix: a white chevron at 60%, +1 px tracking, and wrap rather than truncate changelog bullets.
6. Your Look: the plinth ring still sits ~10 px from the card's bottom edge while the Wardrobe button keeps ~27 px **(R4)** (`wp2-title-1920x1080-gui2`). Fix: inset the plinth by the card padding.

### Menu (mods list): 8.5 (owner: hub)
Nothing from R5 is fixed, and the Cards view regressed (item 1).
1. **Regression.** In Cards view the descriptions wrap wider than the card: "…totem animation," ends at x≈1362 against a card edge at 1355, "…smoother-looking motion. Can" at ≈1365, "…you've explored, with your" at ≈919 against 913, and "…your hit particles: more" at ≈1362. The text crosses the card border into the gutter (`menushot-cards`; in R5 the same lines wrapped one word earlier). Fix: wrap to the card's content width (card minus 2 × s5) using the same font metrics the text is drawn with, and add a bounds test for card text as was added for the dialog.
2. The description column still starts at a fixed x (790), leaving a ~190 px gutter after "No Fog" **(R3)** (`menushot-list`). Fix: start the column at the longest visible name plus s6, capped.
3. The selected sidebar item still stacks a rim border, a red gradient wash and a red slash **(R3)** (`menushot-list`, `glass-morph-sidebar-settled-1920-gui2`). Fix: drop the border, and keep the slash and a lighter wash.
4. The gear rule still differs between views: Cards shows a gear on every card, List only on enabled rows (and on hover) **(R3)** (`menushot-cards`, `menushot-list`, `menushot-1366x768-gui4`). Fix: show the gear when the module has settings, in every view.
5. At 1366×768 GUI 4 and 1280×720 GUI 3 descriptions and chips are still ~5–6 device px with uneven letter spacing **(R5)** (`menushot-1366x768-gui4`, `menushot-1280x720-gui3`). Fix: snap smooth text to whole device pixels at fractional dpx/dp, or use one size up for SMALL at these scales.
6. Classic: unchanged from R5 (Tools order, "Screensh…", "Γ" glyph on off toggles, wide caps tracking) **(R3)** (`menu3-classic`). Fix: as in R3.
7. In-menu toasts still cover the View segmented control and the first row's description **(R5)** (`glass-toasts-full-1920-gui2`). Fix: inside a full-screen Evade screen, start the toast stack under the header row.
8. The Tools grid icons start ~5 px left of the section icons above them (x≈120–122 vs 125–128) and are drawn smaller (`menushot-list`). Fix: one icon column and one icon size for the whole sidebar.
9. Clips and Replay still share almost the same film glyph **(R5)** (`glass-morph-sidebar-settled-1920-gui2`). Fix: a clapper or scissors for Clips.

### Settings page: 9.0 (owner: hub)
Fixed from R5: item 1 ("Save hotbar" in the conflict text).
1. The breadcrumb is still "All mods ›" with a trailing chevron that leads nowhere **(R4)** (`menushot-settings`). Fix: "All mods › Zoom", or drop the chevron.
2. The page header still differs between module pages (breadcrumb) and the client Settings page (eyebrow "Evade") **(R4)** (`menu3-settings-client`). Fix: one header pattern.
3. At 1366 GUI 4 descriptions are still ~5 px and the amber conflict text ~6 px **(R5)** (`menushot-1366x768-gui4-settings`). Fix: see Menu 5.
4. The FPS page's On/off key row carries a Hold/Toggle segmented control and a "Set key" chip side by side, while Zoom's On/off key row has only "Set key" and Zoom keeps Hold/Toggle as a separate "Mode" row (`menu3-colorpicker`, `menushot-settings`). Fix: one pattern for key mode across modules.

### Wardrobe: 9.0 (owner: hub)
Nothing from R5 is fixed.
1. The selected card still sits ~3 px higher than its neighbours (top edge at 241 vs 244) **(R4)** (`menu3-wardrobe-hats`). Fix: draw selection as a border or fill only, with no offset.
2. The stage floor ring's dotted bottom edge still meets the stage's inner floor edge **(R3)** (`menu3-wardrobe-hats`, `menu3-wardrobe-gui3`). Fix: inset the ring by 12 dp.
3. The bust crops still end in a hard horizontal cut above the name **(R4)** (`menu3-wardrobe-hats`). Fix: fade the bottom 16 dp of the figure into the card.
4. The stage hint is still "Previewing · Esc to revert" in a centred chip here and a bare right-aligned "Drag to turn" elsewhere **(R4)** (`menu3-wardrobe-hats`, `glass-wardrobe-full-1920-gui2`). Fix: one chip in one place.
5. The worn marker is still colour only (a red left edge) **(R5)** (`menu3-wardrobe-hats`). Fix: a neutral "Wearing" chip in the card corner.
6. The pet's wing still clips the wizard hat's brim, and its tail tip now pokes into the head (`menu3-wardrobe-gui3`) **(R5)**. Fix: push the shoulder-pet anchor out by the hat's brim radius when a hat is worn.

### Emote wheel: 9.5 (owner: hub)
Nothing from R5 is fixed.
1. "Click or let go" is always shown **(R3)** (`menu3-emote-wheel`). Fix: show it for the first 3 opens, then hide it.
2. The selected wedge's number chip still pops out (chip 2 at ~416 px from the centre, chip 8 at ~400) **(R4)** (`menu3-emote-wheel`). Fix: keep the chips on a fixed radius.

### Mod browser: 9.0 (owner: hub)
Fixed from R5: item 1 (Featured slash).
1. On hover the tag chips still lose their fill **(R4)** (`menu3-modbrowser-hover`). Fix: chips one step lighter than the hover fill.
2. The last row still meets the footer rule with a hard cut through the icon, name and Install button **(R4, partly fixed)** (`menu3-modbrowser`). Fix: a 24 dp fade over the whole row above the footer.
3. The gap between the Featured card and the first result (~85 px, with "RESULTS" in it) is still far larger than the gap between result rows (~14 px) **(R5)** (`menu3-modbrowser`). Fix: s6 above the section eyebrow.

### Colour picker: 9.0 (owner: hub)
Fixed from R5: items 3 (teal), 4 ("Text colour") and 5 (swatch corners).
1. The trigger row is still hidden behind the popover, which still sits in a different place per shot **(R3)** (`menu3-colorpicker`, `color-picker-list`). Fix: anchor it under the trigger swatch and keep the trigger row visible.
2. There is still no visible old/new split; only a faint vertical seam at the swatch centre, which reads as a rendering flaw when both halves match **(R3)** (`menu3-colorpicker`). Fix: half the swatch shows the original colour and half the live one with a 1 dpx divider only while they differ; click the old half to revert.

### Panels and dialogs: 9.0 (owner: panels)
Fixed from R5: items 1 (overflow), 2 (mostly), 5 (icon), 6, 9 (status box), 12 (curly quotes), 13 ("BedWars"), and most of 4.
1. The confirm dialog's body is inside the frame now, but it is still wide-tracked with ~10 dp leading (BODY asks for 12) **(R3, partly fixed)** (`glass-dialog-full-1920-gui2`, `kit-gallery-dialog`). Fix: the BODY role with its line height and zero tracking.
2. Dialog footers still use three Cancel styles: bare "Cancel" in Name your island, Secondary "Cancel" in Hypixel API key, bare "Back" with a Secondary "OK" in Open to Friends **(R5)** (`wp4-server-prompt`, `wp4-hypixel-key`, `wp4-open-to-friends`). Fix: Cancel/Back always Secondary; the confirming action always Primary (or Danger).
3. Quick Play: the title is still "Quick Play" (Title Case beside "Cloud backup", "Crosshair editor"); the selected game still carries a slash, a red wash and a rim border; the command lines are still ~2.0:1 (sampled `#434750` on `#131519`); ~420 px stays empty under six cards **(R4, partly fixed)** (`wp4-quick-play`). Fix: "Quick play", one red marker on the selection, commands in n600 or lighter, height = content.
4. Keybinds: "Zoom key" and "Freelook key" still end in "key" while the new rows don't ("Open world map", "Save clip"); "Schematics nudge forward/back/left" are still machine-built; the footer still has no full stop and capitalises "Toggle or Hold" **(R5, partly fixed)** (`wp4-keybinds`). Fix: "Zoom", "Freelook", "Nudge schematic forward", and "…with toggle or hold."
5. Safe Start still has a ~55 px empty gap between the header rule and the first line **(R4)** (`wp4-safe-start`). Fix: remove the gap.
6. 854×480: SMALL text is still ~5–6 device px in Setup cards, Schematics and Add widget **(R3)** (`wp4-setup-tune-854`, `wp4-schematics-854`, `wp4-hud-editor-add-dock-854`). Fix: larger text roles in the compact tier.
7. Waypoints still has ~95 px of empty body under three rows **(R3)** (`wp4-waypoints`). The Setup style cards still leave ~100 px empty under each description **(R5)** (`wp4-setup-styles`). Fix: height = content, with a minimum.
8. Cloud backup: "Delete backup" is still a plain Secondary (disabled grey), not a Danger ghost **(R3)** (`wp4-cloud-backup`). Fix: Danger ghost, dimmed when disabled.
9. Crosshair editor: the canvas top (y≈340) still doesn't line up with the Preview tiles (y≈318) **(R3)** (`wp4-crosshair-editor`). Fix: top-align the canvas with the first tile row.
10. Apostrophes are still ASCII in body copy ("They're", "can't", "You're", "didn't", "team's") while quotes are now curly (`wp4-cloud-backup`, `wp4-safe-start`, `glass-dialog-full-1920-gui2`, `wp4-hud-editor-add`). Fix: typographic apostrophes in the same pass.
11. Setup shows the step twice: the stepper and the eyebrow "STEP 2 OF 3" (`wp4-setup-tune`, `wp4-setup-styles`). Fix: keep the stepper; the eyebrow says "Welcome to Evade" only.

### HUD editor: 9.0 (owner: kit/panels)
Fixed from R5: items 1 (854 dock), 3 (empty slots), 4 (test add-ons are hidden in screenshot runs by design), 5, 6 and the "Shift-click" part of 7.
1. The waypoint distance marker is smooth now but still sits on the compass's first tick and touches the bar's top-left corner, with a faint doubled edge at 1080 and a heavier one at 854 **(R5, partly fixed)** (`wp4-hud-editor-selected`, `wp4-hud-editor-854`). Fix: clamp markers inside the bar's padding, above the tick row, and draw them once.
2. The context menu still opens over the selected widget and its readout chip **(R5)** (`wp4-hud-editor-menu`). Fix: open the menu beside the selection.
3. The Add widget panel's left edge cuts the readout chip ("100%" is clipped at x≈480) (`wp4-hud-editor-add`). Fix: hide the readout chip while a sheet is open.
4. The potion icons on the right-hand column sit ~7 px from the panel's right edge while the text keeps ~10 px on the left (`wp4-hud-editor-selected`). Fix: the same s2 inset on both sides.

### In-game HUD: 9.0 (owner: kit)
Fixed from R5: items 1 (SE/SW), 3 (padding) and the quotes in 4.
1. The panel fill is still `#191E27`, not n100 (`#0E1015`) **(R3)** (`kit-hud-obsidian`). Fix: n100 at the style opacity.
2. The toast progress bars still stop ~130 px short of the toast's right edge (bars end at x≈1775, toasts at 1907) **(R5)** (`kit-toasts-ingame`). Fix: the bar spans the content width.
3. The ArrayList plate's right inset (~11 px past the slashes) is now larger than its left inset (~7 px) (`kit-hud-obsidian`). Fix: one s2 inset on all sides.
4. In the 854 PvP layout the reach readout shows "-.-- blocks" and the Sprinting chip floats ~40 px below the top edge with nothing above it (`kit-hud-854-pvp`). Fix: an em dash ("— blocks") or hide until the first hit; let the chip take the top slot when the compass is off.

### Launcher: 9.0 (owner: launcher)
Fixed from R5: item 6 (neutral toggles).
1. **New mismatch.** The Home news card dates 3.0.3 as 29 Nov 2026 and calls it "Updating is painless, and one mod removed.", while the client's What's New dates v3.0.3 30 Nov 2026 and calls it "Polish round three: calmer glass and clearer names." (`04-home`, `wp2-title-1920x1080-gui2`). Fix: one release record feeds both.
2. Home news: the second card's image still leaves ~110 px of black on the left **(R3)** (`04-home`, `22-small-1280x720`). Fix: cover-crop every news image to the card.
3. Crash eyebrow: "OF PvP" still has a narrower word gap **(R4)** (`33-home-crash`). Fix: track the whole line.
4. Settings: the folder path still starts with three dots ("...rs/Player"), and the version card still leaves ~250 px empty above "Remove the old Evade Clips app" **(R3)** (`15-settings`). Fix: elide the middle with "…", and size the card to its rows.
5. Clips: the status pill still says "Instant replay on with Minecraft" while other pages say "Clips is off"; "Library" is still both tab and heading; the empty scrollbar track still shows; the search placeholder still ends in "..."; and the filter chip says "Favorites" (US spelling) **(R3)** (`17-clips-library`). Fix: one status vocabulary, drop the repeated heading, hide the empty track, "…", "Favourites".
6. Instances: truncation still reads "4 GB..." and "2 GB ·..." and the folder path starts with "...yer" **(R4)** (`10-instances`). Fix: "…", and drop the trailing separator before it.
7. Segmented controls in the launcher mark the selection with a red underline (4 GB, Dark, 100%, Library), which the client's segmented controls don't (`15-settings`, `10-instances`, `17-clips-library`). Fix: neutral selected pill only, as in the client.

### Evade Glass: 8.5 (owner: glass)
Fixed from R5: items 1 (Lite tint and WINDOW shadow over white), 3 (SHEET frost) and most of 4 (Lite floor).
1. Full: dark notches still appear where the backdrop's black lines cross WINDOW's rim, colour fringes show along the top rim, and the big "EVADE" lettering still smudges through WINDOW's lower half (spread 27–57, identical to R5) **(R3)** (`glass-probe-pattern-full`). Fix: clamp the refraction offset near the rim; sample the blurred backdrop for the lip; the same frost floor that fixed SHEET for WINDOW.
2. Lite over the pattern: the stripes and the "EVADE GLASS" lettering are now faint but still readable on a careful look (a ~10-level spread inside WINDOW and CARD) **(R4, mostly fixed)** (`glass-probe-pattern-lite`). Fix: raise the floor a little more, or add a touch of blur under text panels.
3. Lite over white: each panel now has a ~15 px grey band along its top inside edge (sampled 68 against a body of 23), which reads as a stripe rather than a sheen (`glass-probe-white-lite`). Fix: fade the top highlight to half its height and alpha in Lite.
4. Untested on a real GPU and with an Iris pack (open item, still open).

---

## 3. Coverage and test results from this run

- Screenshot runs (cloud, software GL, commit `13c8db0`): `menuv3only` 62 pass / 0 fail; `titleshots` 5 pass; `wp4tests` 477 pass / 0 fail (909 shots), then the known harness exit ("did not finish on the title screen") after all shots were written; `glasstest` 15 pass. `wp4shots` (52 shots) and `menushot` (13 shots) produced all their screenshots, then hit the same known exit quirk. None of these exits is a GUI issue.
- Launcher: 48 screenshots. The Mods page with live data was skipped (it needs `-Devade.shots.live=true`).
- Not run for this review: the full client gametest, the unit tests and cosmetics QA (screenshot review only; no gradle).
- Sampled for this review: every distinct screen in the seven sets; the 854×480, 1280×720, 1366×768 and 480×854 variants; Classic; Full/Lite/Off glass at 1080 and the pattern/white probes, compared pixel by pixel with review 5's set (`/tmp/claude-0/r6`); and pixel crops for alignment (card tops and edges, sidebar icon columns, HUD insets, toast bars), colour (HUD fill, command text contrast, glass samples) and small text. Example add-ons are hidden from Add widget in screenshot runs on purpose and were not counted. Timing artifacts were not counted (the Singleplayer subtitle in the friends and Classic shots is its focus state; the pet pose varies by animation frame, but the brim overlap shows in both rounds).

## 4. Suggested order for round 7

1. Fix the regression first: wrap Cards-view descriptions to the card's content width with the draw font's metrics, and add a bounds test for card text (the dialog test's twin).
2. One release record: the launcher news card and the client What's New must show the same date and headline for 3.0.3.
3. Evade Glass Full (unchanged for two rounds): the SHEET frost floor for WINDOW, rim-notch clamping and a blurred lip sample; then the last bit of Lite floor and a softer Lite top highlight.
4. Dialog consistency: one footer pattern (Secondary Cancel/Back, Primary or Danger action), a Danger ghost "Delete backup", Safe Start without the top gap, BODY leading and zero tracking in the confirm dialog.
5. HUD editor and HUD: clamp the waypoint marker inside the compass padding and draw it once, open the context menu beside the selection, hide the readout chip under sheets, n100 panel fill, full-width toast bars, even ArrayList and potion insets, and a proper empty reach readout.
6. Red discipline, round three: the menu and Quick Play sidebars keep only the slash and a light wash (no rim border); launcher segmented controls lose the red underline.
7. Wording pass: "Quick play", "Zoom"/"Freelook" without "key", hand-written Schematics nudge names, the Keybinds footer sentence, typographic apostrophes, "…" in the launcher paths, Instances and the Clips search, "Favourites", one Clips status vocabulary, and no duplicate step label in Setup.
8. Small-window text: whole-pixel snapping or one size up for SMALL at 1.25 dpx/dp (menu and settings at 1366/1280), and larger roles in the 854 compact tier (Setup, Schematics, Add widget, the title footer).
9. Empty space and alignment: title columns centred vertically, Continue Playing sized to content (with its line at 1366), Waypoints, Quick Play, Setup style cards and the launcher version card sized to content, the Crosshair canvas top-aligned, the Your Look plinth inset, the Tools icon column, and the mod browser section gap.
10. Per-area leftovers: colour picker anchor and old/new split; wardrobe selection offset, ring inset, bust fade, one hint chip, "Wearing" chip and pet anchor; emote chip radius and hint fade-out; mod browser hover chips and bottom fade; menu description column, gear rule, toast offset, Clips glyph and Classic fixes; title friends-variant leading, labelled footer tiles, Classic chevron and bullet wrap; breadcrumb and one settings header pattern.
