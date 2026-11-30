# Evade GUI "Obsidian": review 7 (independent re-score of 3.1.0)

Stance: strict, against the owner's bar (DESIGN.md, last section): a 10 means no flaw of any kind, however small.
I judged only what is visible in screenshots of the new build (Evade 3.1.0 / Launcher 2.9.0, commit `5442a1c`),
rendered on software GL (llvmpipe) under xvfb. I did not judge the code or the intent. "dp" means design px.
Screenshot names are the gametest/launcher output names, without their numeric prefix (sets: `titleshots`, `menushot`,
`menuv3only`, `wp4shots`, `wp4tests`, `glasstest` / `glass`, `launcher`). Items that review 6 raised and that are still
visible are marked **(R6)**; items that review 5 raised are marked **(R5)**; review 4 **(R4)**; review 3 **(R3)**.
New findings carry no marker.

Owner decision, not scored as a flaw: the title screen is back on the centred 2.9 layout by the owner's request (logo and
"Your game, sharper" tagline, red Singleplayer and red Multiplayer, a two-column grid of Evade Menu / Evade Clips /
Options / Quit Game, and content-sized side cards hugging the centre column, the whole group centred). Two red buttons
are by request. The title is judged on how well that design is carried out.

Not counted: the cut-off Tools names in the menu sidebar (`menushot-list`, `menu3-list-gui2`, `menu3-classic`). Commit
`f10fa14`, made after these shots, changed only that list (14 px glyphs on the page-icon centre line, full names).

## 0. What changed since CRITIQUE6.md

Fixed, and fixed well:
- The Cards regression is gone. Every description now wraps inside its card: the right-most pixel of any description line sits 27 px or more inside the card edge (`menushot-cards`), against a 25 px left inset.
- One release record: the launcher news card and the client What's New both say 3.1.0, 30 Nov 2026, "Evade 3.1: the new look, finished." (`04-home`, `wp2-title-1920x1080-gui2`).
- Menu: List view now shows the gear on every row, the same as Cards. In-menu toasts start under the header row and no longer cover the View control.
- Settings: the breadcrumb is a plain "All mods" eyebrow with no dead chevron, and module pages and the client Settings page now share one header pattern (eyebrow, icon tile, title, one-line description).
- Emote wheel: all eight number chips sit on one radius (chip 1, 2 and 8 all measure 400 px from the centre).
- Mod browser: the last row now fades into the footer; hovered rows keep visible tag chips.
- Panels: dialog footers follow one pattern (Secondary Cancel, Primary or Danger action); "Delete backup" and the profile "Delete" are Danger ghosts; Safe Start has no top gap; Waypoints is sized to its rows; the Crosshair canvas and Preview tiles both start at y=318; body copy uses typographic apostrophes; Keybinds reads "Zoom", "Freelook", "Nudge schematic forward/back/left" and ends "…set to toggle or hold."; Setup's eyebrow is just "Welcome to Evade"; the title is "Quick play".
- HUD editor: the context menu opens beside the selection; the readout chip hides while Add widget is open.
- HUD: the 854 PvP reach readout says "— blocks"; the ArrayList plate's left and right insets are now even (~7 and ~8 px).
- Launcher: segmented controls use the neutral pill with no red underline; Clips says "Favourites".

Partly fixed: the List description column is still fixed per section and now differs between sections (Pinned at x=752, Visuals at x=790); the mod browser gap between Featured and the first result fell from ~85 to ~61 px (rows are 12 px apart); Quick Play's command lines rose from ~2.0:1 to ~2.9:1; the Lite top highlight over white is now a gradient rather than a stripe but still reads as a band; the waypoint marker sits above the tick row now but is still smeared.

Still open, unchanged: Evade Glass Full (WINDOW spread 30–56, was 27–57); the HUD panel fill (`#191E27`); wardrobe selection offset, ring, bust cut, worn marker and pet clip; colour picker anchor and old/new split; Classic menu glyphs and tracking; small text at 1366/1280 and 854.

New problems found this round (detailed below): on the restored title the gaps on the two sides of the centre column differ (32 px left, 46 px right), so the group sits ~10 px right of centre, and the logo and tagline sit 9–14 px left of the button column's axis; Classic's tagline is close to invisible (~2:1); "Nothing equipped yet" breaks onto a one-word line at 1366 and GUI 3; "All servers" shortens to "All" at some sizes; the launcher news headline doubles its label ("3.1.0: Evade 3.1: …"); the Backup failed toast uses a straight apostrophe; the Accent colour setting says it colours toggles, which are neutral.

Net: about **9.0 → 9.1**. The menu recovers its half point (8.5 → 9.0), panels move to 9.5 and mod browser to 9.5. The title keeps 9.0: the restored layout is clean and well proportioned, but its centring is not exact.

---

## 1. Scores

| Area | R1 | R2 | R3 | R4 | R5 | R6 | **R7** |
|---|---|---|---|---|---|---|---|
| Title + splash | 7.0 | 8.5 | 9.0 | 9.0 | 9.0 | 9.0 | **9.0** |
| Menu (mods list) | 7.0 | 8.5 | 8.5 | 8.5 | 9.0 | 8.5 | **9.0** |
| Settings page | 7.0 | 8.0 | 8.5 | 9.0 | 9.0 | 9.0 | **9.0** |
| Wardrobe | 6.5 | 7.5 | 8.0 | 9.0 | 9.0 | 9.0 | **9.0** |
| Emote wheel | 5.0 | 8.0 | 8.5 | 9.5 | 9.5 | 9.5 | **9.5** |
| Mod browser | 6.0 | 8.0 | 8.5 | 9.0 | 9.0 | 9.0 | **9.5** |
| Colour picker | 6.5 | 7.5 | 8.0 | 8.5 | 8.5 | 9.0 | **9.0** |
| Panels and dialogs | 6.5 | 7.5 | 8.5 | 8.5 | 8.5 | 9.0 | **9.5** |
| HUD editor | 5.5 | 6.5 | 7.0 | 8.0 | 8.5 | 9.0 | **9.0** |
| In-game HUD | – | 6.5 | 7.0 | 8.0 | 9.0 | 9.0 | **9.0** |
| Launcher | 7.0 | 8.5 | 9.0 | 9.0 | 9.0 | 9.0 | **9.0** |
| Evade Glass | – | 7.5 | 8.0 | 8.0 | 8.0 | 8.5 | **8.5** |
| **Overall** | ~6.6 | ~7.8 | ~8.2 | ~8.7 | ~8.8 | ~9.0 | **~9.1** |

---

## 2. Fix list per area (every item is a flaw under the zero-flaw bar)

### Title + splash: 9.0 (owner: title)
The centred layout is back as asked. Fixed from R6: the dead band under the columns (the group now sits in the middle), the Continue Playing void (now sized to content, with its empty-state line at 1366 too), the friends-variant stretching and the "1 online" chip, the Your Look plinth inset (~25 px, the same as the Wardrobe button), and the Classic chevron and bullet truncation (no bullets any more).
1. The group is not exactly centred. The gap between the left cards and the centre column is 32 px (691 → 723) but the gap on the right is 46 px (1202 → 1248), so the group spans 308–1631 and its centre sits ~10 px right of the screen centre (`wp2-title-1920x1080-gui2`). Fix: one gap value (s6) on both sides, and centre the group from its measured width.
2. The logo (735–1163, centre ≈949) and the tagline (858–1049, centre ≈953) sit 9–14 px left of the button column's axis (723–1202, centre ≈962) (`wp2-title-1920x1080-gui2`). Fix: centre the logo by its letterforms, not by an image box that includes the speed lines, and drop the trailing letter-spacing from the tagline's measured width.
3. The three column bottoms are ragged: left cards end at y=796, Quit Game at 835 and Continue Playing at 840; the 5 px near-miss on the right reads as an error. With friends online the left column ends at 818 (`wp2-title-1920x1080-gui2`, `wp2-title-friends`). Fix: bottom-align the side columns to the grid, or let each column centre on the button block.
4. "Nothing equipped yet" breaks onto a one-word second line at 1366×768 and at 1920 GUI 3; at GUI 3 the What's New headline also breaks before "finished." (`wp2-title-1366x768-gui2`, `wp2-title-1920x1080-gui3`). The header link reads "All servers ›" at 1920 GUI 2 but "All ›" at 1366 and in Classic (`wp2-title-classic`). Fix: a shorter empty-state title ("Nothing on yet") or a wider text column, and one link label.
5. Classic: the tagline is almost invisible (brightest pixel `#404040` on ~`#1D0909`, about 2:1), and the caps headers are still tracked wide ("W H A T ' S  N E W", "C O N T I N U E  P L A Y I N G") **(R3)** (`wp2-title-classic`). Fix: the tagline at n600 or lighter in Classic, and +1 px tracking.
6. The footer tiles are still unlabelled; at 480×854 and 720×1280 the hanger still appears twice (pill row and footer); the footer at 854×480 is ~5 px; at 640×480 and in portrait the version line is dropped altogether **(R3)** (`wp2-title-854x480-gui1`, `wp2-title-480x854-gui1`, `wp2-title-720x1280-gui2`, `title-640x480-gui2`). Fix: tooltips, visible labels at widths of 1280 or more, no duplicate hanger, a minimum TINY size, and keep the version line.
7. The first-run "Title Screen" toast sits on top of the copyright line and truncates its own body ("Prefer the vanilla one? Turn…") (`title-keyboard-focus`). Fix: lift the toast stack above the footer on the title screen and wrap the body to two lines.
8. In portrait (720×1280, 480×854) the logo is wider than the button column and comes within ~30 px of the screen edge, and the content sits in the top two thirds with a large empty band below (`wp2-title-720x1280-gui2`, `wp2-title-480x854-gui1`). Fix: cap the logo at the column width and centre the stack vertically.
9. In the grid, the icon-plus-label groups are centred per button, so the icons do not share an x (Evade Menu ≈757 vs Options ≈771; Evade Clips ≈1012 vs Quit ≈1019), and the gear is a filled glyph among outline icons (camera, power, hanger) (`wp2-title-1920x1080-gui2`). Fix: left-align icon and label at a fixed inset, and an outline gear.
10. What's New adds a third red element (the red "v3.1.0" pill) beside the two requested red buttons (`wp2-title-1920x1080-gui2`). Fix: a neutral version chip.

### Menu (mods list): 9.0 (owner: hub)
Fixed from R6: item 1 (Cards overflow), item 4 (gear on every row) and most of item 7 (toasts start under the header). Item 8 (Tools icons) was changed after these shots and is not scored. Item 9 (Clips/Replay glyph): neither entry is in this round's sidebar.
1. The List description column now differs per section: Pinned starts at x=752 and Visuals at x=790, so the two blocks do not line up; the ~190 px gutter after short names remains **(R3, partly fixed)** (`menu3-list-gui2`, `menu3-classic`). Fix: one column for the whole list, at the longest visible name plus s6, capped.
2. The selected sidebar item still stacks a rim border, a red gradient wash and a red slash **(R3)** (`menu3-list-gui2`, `menushot-cards`). Fix: drop the border; keep the slash and a lighter wash.
3. At 1366×768 GUI 4 and 1280×720 GUI 3 descriptions and chips are still ~5–6 device px with uneven letter spacing **(R5)** (`menushot-1366x768-gui4`, `menushot-1280x720-gui3`). Fix: snap smooth text to whole device pixels at fractional dpx/dp, or one size up for SMALL.
4. Classic: the "Γ" glyph on off toggles and the wide caps tracking are unchanged **(R3)** (`menu3-classic`). Fix: as in R3.
5. Toasts now clear the header but still cover the first two rows' descriptions, gears and toggles (`glass-toasts-full-1920-gui2`) **(R5, partly fixed)**. Fix: inside a full-screen Evade screen, dock toasts to the bottom right of the list area.

### Settings page: 9.0 (owner: hub)
Fixed from R6: items 1 (breadcrumb) and 2 (one header pattern).
1. Key mode still differs between modules: FPS's On/off key row carries Hold/Toggle beside "Set key", while Zoom keeps Hold/Toggle as a separate "Mode" row **(R6)** (`menu3-colorpicker`, `menushot-settings`). Fix: one pattern.
2. At 1366 GUI 4 descriptions are still ~5 px and the amber conflict text ~6 px **(R5)** (`menushot-1366x768-gui4-settings`). Fix: see Menu 3.
3. The Accent colour row says "The highlight colour used for toggles, sliders and selected items. Custom uses Custom accent." Row toggles are neutral, so the first claim is wrong, and the second sentence is circular (`menu3-settings-client`). Fix: "Used for sliders, the page header switch and selected items." and drop or reword the Custom sentence.
4. The page-header switch is red (Zoom, FPS) while every row switch is the neutral white track (`menushot-settings`, `menu3-colorpicker`). Fix: one switch style, or state in the design why the master switch carries the accent.

### Wardrobe: 9.0 (owner: hub)
Nothing from R6 is fixed.
1. The selected card is still larger than its neighbours (242–639 against 244–636) **(R4)** (`menu3-wardrobe-hats`). Fix: border or fill only, no scale.
2. The stage floor ring's dotted bottom edge still meets the stage's inner floor edge **(R3)** (`menu3-wardrobe-hats`). Fix: inset the ring by 12 dp.
3. The bust crops still end in a hard horizontal cut above the name **(R4)** (`menu3-wardrobe-hats`). Fix: fade the bottom 16 dp.
4. The stage hint is still a "Previewing · Esc to revert" chip here and a bare "Drag to turn" elsewhere **(R4)** (`menu3-wardrobe-hats`, `glass-wardrobe-full-1920-gui2`). Fix: one chip in one place.
5. The worn marker is still colour only (a red left edge) **(R5)** (`menu3-wardrobe-hats`). Fix: a neutral "Wearing" chip.
6. The pet's wing still overlaps the wizard hat's brim **(R5)** (`menu3-wardrobe-gui3`). Fix: push the shoulder-pet anchor out by the brim radius when a hat is worn.
7. The "Shop" button uses the same hanger glyph as Wardrobe itself (`menu3-wardrobe-hats`). Fix: a bag or tag glyph for Shop.

### Emote wheel: 9.5 (owner: hub)
Fixed from R6: item 2 (chip radius).
1. "Click or let go" is always shown **(R3)** (`menu3-emote-wheel`). Fix: show it for the first 3 opens.

### Mod browser: 9.5 (owner: hub)
Fixed from R6: items 1 (hover chips) and 2 (bottom fade).
1. The gap between the Featured card and the first result is still ~61 px against 12 px between rows **(R5, partly fixed)** (`menu3-modbrowser`). Fix: s6 above the "RESULTS" eyebrow, s2 below it.

### Colour picker: 9.0 (owner: hub)
Nothing from R6 is fixed.
1. The popover still covers the trigger row and sits centred over the page **(R3)** (`menu3-colorpicker`). Fix: anchor it under the trigger swatch.
2. There is still no visible old/new split in the preview swatch **(R3)** (`menu3-colorpicker`). Fix: half original, half live, divider only while they differ; click the old half to revert.

### Panels and dialogs: 9.5 (owner: panels)
Fixed from R6: items 2, 4, 5, 8, 9, 10 and 11, the Waypoints half of 7, and the title in 3.
1. The confirm dialog body is still wide-tracked with tight leading **(R3)** (`glass-dialog-full-1920-gui2`, `kit-gallery-dialog`). Fix: the BODY role with zero tracking and its line height.
2. Quick play: the selected game still carries a slash, a red wash and a rim border; commands are ~2.9:1 (brightest `#5B5F66` on `#131519`); ~420 px stays empty under six cards **(R4, partly fixed)** (`wp4-quick-play`). Fix: one red marker, commands at n600 or lighter, height = content.
3. The Setup style cards still leave 90–140 px empty under each description **(R5)** (`wp4-setup-styles`). Fix: height = content, with a minimum.
4. 854×480: SMALL text is still ~5–6 device px in Setup, Schematics and Add widget **(R3)** (`wp4-setup-tune-854`, `wp4-schematics-854`, `wp4-hud-editor-add-dock-854`). Fix: larger roles in the compact tier.
5. Open to Friends is informational but its only button is a red Primary "OK" (`wp4-open-to-friends`). Fix: a Secondary "Got it", keeping red for actions.
6. Name your island says the limit twice ("Up to 24 letters" above the field, "0 / 24" below) (`wp4-server-prompt`). Fix: keep the counter only.

### HUD editor: 9.0 (owner: kit/panels)
Fixed from R6: items 2 (menu beside the selection) and 3 (chip hidden under sheets).
1. The waypoint distance marker now clears the tick row but is still drawn doubled and reads "3Q9m" at 1080, heavier at 854, and it still hugs the bar's top-left corner **(R5, partly fixed)** (`wp4-hud-editor-selected`, `wp4-hud-editor-854`). Fix: draw it once, at whole device pixels, inside the bar's padding.
2. The potion icons sit ~8 px from the panel's right edge while the label column keeps ~15 px on the left **(R6)** (`wp4-hud-editor-selected`). Fix: the same s2 inset on both sides.

### In-game HUD: 9.0 (owner: kit)
Fixed from R6: items 3 (ArrayList insets) and the reach readout in 4. Item 2 (toast bars) is withdrawn: all bars end at the same x in both shots, which fits a shared countdown rather than a layout fault.
1. The panel fill is still `#191E27`, not n100 (`#0E1015`) **(R3)** (`kit-hud-obsidian`). Fix: n100 at the style opacity.
2. In the 854 PvP layout the Sprinting chip still floats ~40 px below the top edge with nothing above it **(R6)** (`kit-hud-854-pvp`). Fix: let it take the top slot when the compass is off.
3. The "Backup failed" toast says "Couldn't" with a straight apostrophe, while the rest of the client now uses typographic ones (`kit-toasts-ingame`). Fix: include toast strings in the apostrophe pass.

### Launcher: 9.0 (owner: launcher)
Fixed from R6: items 1 (one release record) and 7 (segmented controls), and "Favourites" in 5.
1. The news headline repeats its label: "3.1.0: Evade 3.1: the new look, finished." (`04-home`, `22-small-1280x720`). Fix: drop the version prefix when the title already names the release, or drop "Evade 3.1:" from the title.
2. Home news: the second card's image still leaves ~110 px of black on the left **(R3)** (`04-home`). Fix: cover-crop every image.
3. Crash eyebrow: the word gap is still uneven, now wider after "PvP" ("OF PvP  CRASHED") **(R4)** (`33-home-crash`). Fix: track the whole line as one string.
4. Settings: the version card still leaves ~150 px empty above "Remove the old Evade Clips app" **(R3)** (`15-settings`). Fix: size the card to its rows.
5. Clips: the pill says "Clips starts with Minecraft" while other pages say "Clips is off"; "Library" is both tab and heading; the empty scrollbar track still shows; the search placeholder ends in "..." **(R3)** (`17-clips-library`). Fix: one status vocabulary, no repeated heading, hide the empty track, "…".
6. Truncation and ellipses still use three full stops: "4 GB...", "Change..." and the leading "..." on folder paths **(R4)** (`10-instances`, `15-settings`, `19-clips-settings`). Fix: "…" and no trailing separator before it.
7. Clips Settings: Voice commands uses a bare system checkbox and straight double quotes ("clip that") (`19-clips-settings`). Fix: the neutral switch used everywhere else, and curly quotes.

### Evade Glass: 8.5 (owner: glass)
Nothing in Full has moved for three rounds.
1. Full: dark notches where the backdrop's black lines cross WINDOW's rim, colour fringes along the rim, and the "EVADE" lettering smudging through WINDOW's lower half (spread 30–56, R6 27–57) **(R3)** (`glass-probe-pattern-full`). Fix: clamp the refraction offset near the rim; blurred sample for the lip; the SHEET frost floor for WINDOW.
2. Lite over the pattern: stripes and "EVADE GLASS" are still faintly readable through WINDOW and CARD (spread 15–22 and 19–26) **(R4)** (`glass-probe-pattern-lite`). Fix: raise the floor a little, or blur under text panels.
3. Lite over white: the top highlight is now a gradient (91 → 23 over ~25 px) but still reads as a band along every panel's top edge **(R6, partly fixed)** (`glass-probe-white-lite`). Fix: half the height and alpha.
4. Untested on a real GPU and with an Iris pack (open item, still open).

---

## 3. Coverage and test results from this run

- Screenshot runs (cloud, software GL, commit `5442a1c`): `menuv3only` 62 pass / 0 fail; `titleshots` 5 pass / 0 fail; `wp4tests` 477 pass / 0 fail, then the known harness exit ("did not finish on the title screen") after all shots were written; `glasstest` 15 pass / 0 fail. `wp4shots` (52 shots) and `menushot` (13 shots) produced all their screenshots, then hit the same known exit quirk. None of these exits is a GUI issue.
- Launcher: 48 screenshots. The Mods page with live data was skipped (it needs `-Devade.shots.live=true`).
- Tests on this code: the full client gametest passed 1,240 / 1,240, and the launcher and Clips unit tests passed.
- Sampled for this review: every distinct screen in the seven sets; the title at 1920 GUI 1–4, 3840, 1366, 1280, 854, 640, 480×854 and 720×1280, plus friends, Classic, hover, keyboard and reduced; the menu at 1366/1280/854/3840 and Classic; Full/Lite/Off glass and the pattern/white probes. Pixel checks: title column edges, gaps and axes; card and column bottoms; Classic tagline contrast; Cards description bounds; List column x per section; wardrobe card edges; emote chip radii; mod browser gaps; Quick play command contrast; Crosshair canvas top; HUD fill and ArrayList insets; glass panel spreads. Review 6's shots are no longer available, so comparisons with review 6 use its text and numbers.
- Not counted: the cut-off Tools names (fixed after these shots in `f10fa14`), the owner's requested title layout and its two red buttons, example add-ons hidden from Add widget in screenshot runs, and timing artifacts (focus subtitles, the fading title in `evade-loading-screen`, the "EVAI" splash frame, the pet pose).

## 4. Suggested order for round 9

1. Title centring, since the owner asked for the centred layout: equal side gaps (one s6 value), logo and tagline on the button column's axis, the group centred from its measured width, and the column bottoms aligned.
2. Title polish within the same design: no one-word line in "Nothing equipped yet", one "All servers" label, a neutral version chip, a readable Classic tagline, the first-run toast above the footer, footer labels and version line at every size, portrait logo width and vertical centring, and a fixed icon inset in the grid.
3. Evade Glass Full (unchanged for three rounds): the SHEET frost floor for WINDOW, rim-notch clamping and a blurred lip sample; then the last bit of Lite floor and a softer Lite top highlight.
4. HUD editor and HUD: draw the waypoint marker once at whole pixels inside the padding, even potion insets, n100 panel fill, and the Sprinting chip in the top slot.
5. Red discipline, round four: menu and Quick play sidebars keep only the slash and a light wash; one switch style for the page header; a Secondary button for informational dialogs; Accent colour copy that matches what it colours.
6. Wording and typography: no doubled news label, "…" everywhere in the launcher, curly quotes and apostrophes in Clips settings and toasts, one Clips status vocabulary, the Name your island limit said once, and the crash eyebrow tracked as one string.
7. Small-window text: whole-pixel snapping or one size up for SMALL at 1.25 dpx/dp (menu and settings at 1366/1280), and larger roles in the 854 compact tier.
8. Layout leftovers: one List description column across sections, toasts docked away from list rows, Quick play and Setup style cards sized to content, the mod browser section gap, and the launcher version card and news image.
9. Per-area leftovers: colour picker anchor and old/new split; wardrobe selection without scale, ring inset, bust fade, one hint chip, "Wearing" chip, pet anchor and a Shop glyph; emote hint fade-out; one key-mode pattern; Classic toggle glyph and tracking; confirm dialog BODY role.
