# Evade GUI 3.0 "Obsidian": second-pass critique

Reviewer stance: this is a strict review against the owner's bar ("the best Minecraft has and will ever see"). The first pass did a lot: there is a real token system, a kit, analytic shapes and a consistent dark material. But it is not yet best-in-class. What holds it back is not the big idea. It is several dozen execution misses: legibility at the extremes, red discipline, chrome consistency, empty space and icon semantics. Those are what separate "a polished dark admin UI" from "a showpiece".

Units:
- **dp** is a design px from DESIGN.md §0.8. At 1080p, 1 dp is about 2 device px.
- **dpx** is a device px.
- Screenshot paths are relative to `scratchpad/gui/`.
- Owner areas: **title** (gui/title + EvadeTitleScreen), **hub** (gui/menu, EvadeMenu, wardrobe, emote wheel, mod browser, colour picker), **panels** (EvadePanelScreen, EvadeDialog, other gui/*Screen), **kit** (gui/kit, render/ui, Tokens, Theme), **launcher** (installer/).

Known issues I do not repeat: the stray red slanted line on the selected Wardrobe card, the clipped first Wardrobe tab, and the native memory leak.

---

## 1. Verdict per area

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

## 2. Ranked second-pass fixes

They are ordered by user-visible impact multiplied by the number of screens affected.

### 1. Text legibility floor: thin glyphs drop out, and micro text appears at small fits
- **Where:** `wp1/kit-gallery-gui3.png` toasts ("Ho**l**d C" renders "Ho d C", "**I**sland" renders " sland", "Card body **t**ext" renders ":ext"). `wp3/after/menu3-854x480*.png` (unreadable, collapsed). `wp2/after-focused/0005` ("AF TERNOON", "2 9 2").
- **What's wrong:** Type scale and contrast. 1-dpx stems vanish when text is minified with nearest sampling, or when its origin lands on a half pixel. At 854×480 the fit gives 1 dpx per dp, so SMALL renders at about 7 px.
- **Change:**
  - (a) When `menuPx` is not an integer, pick the font for `floor(menuPx)` and *magnify* with LINEAR. Never minify a glyph atlas with NEAREST. Snap the text origin after the transform (`Theme.snap` on the final device coordinate, not the dp coordinate).
  - (b) Set a hard floor of 9 dpx cap-to-baseline for SMALL and LABEL, and 11 dpx for BODY. When `menuPx < 1.5`, switch to a **Compact layout**: hide row descriptions (show them in tooltips), raise every role by one step, and change the sidebar to an icon rail of 40 dp.
  - (c) Add a gametest that renders "Hold Il1| tlf" at GUI 1/2/3 and 854/1080/4K, and asserts that each stem column has at least 1 pixel above 60% coverage.
- **Owner:** kit (UiFont, Theme). The hub supplies the Compact layout.

### 2. The red focus ring is indistinguishable from error and selection
- **Where:** `wp1/kit-gallery-gui3.png` (the focused "Server address" looks like a validation error; focused cards look like the danger state). `wp3/after/menu3-toasts.png` (the focused Zoom row). `wp2/after-focused/0009`.
- **What's wrong:** Colour use and accessibility. The same red means focus, selected, error and danger, so a keyboard user cannot tell "I'm here" from "this is wrong".
- **Change:** Use a two-tone ring. The inner ring is 2 dpx `n950 @ 0.92`, offset 2 dpx from the control. Outside it goes a 3 dpx soft `red500 @ 0.45` glow (σ 2). Reserve a solid `danger #F43F5E` 1.5 dpx border plus a ⚠ icon for errors only. This meets WCAG 2.4.13's "3:1 change between focused and unfocused pixels" on any surface, light or dark ([W3C](https://www.w3.org/WAI/WCAG22/Understanding/focus-appearance), [Soueidan](https://sarasoueidan.com/blog/focus-indicators/)).
- **Owner:** kit (Tokens `focusRing`, every kit component).

### 3. Enforce the red budget: one red per view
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

### 4. Toasts cover chrome and bleed content through
- **Where:** `wp3/after/cosmetic-wardrobe.png` (over Link the shop / Shop / ×). `wp3/after/menu3-toasts.png` (over List/Cards/Compact and the Zoom toggle, with "Cards Compact" visible *through* the toast).
- **What's wrong:** Depth and lighting consistency, plus occluded controls.
- **Change:**
  - Raise the toast fill to `n300 @ 0.97` (it is about 0.85 today).
  - When a screen is open, compute a "safe lane": y starts at `headerBottom + 8 dp`, so x and y in the menu start below the 44 dp header row. If the screen exposes no header rect, fall back to bottom-right with 16 dp insets.
  - Cap width at 280 dp.
  - Add a mouse-proximity fade: when the cursor is within 24 dp, alpha goes to 0.25 and the timer pauses.
- **Owner:** kit (`util/Notifications`).

### 5. Off-state toggles and tracks fail non-text contrast
- **Where:** every list and settings row (`evade-menu.png`, `evade-menu-settings.png`) and the launcher toggles (`after-2x/10-instances.png`).
- **What's wrong:** Contrast. The off track `n150` on a row of about `n200` is roughly 1.1:1, so the switch reads as a floating grey dot.
- **Change:**
  - Off track becomes `n400 #2E323B` plus a 1 dpx `white@.10` inner border, with knob `n900`. That is ≥ 3:1 for the track boundary against the row ([WCAG 1.4.11 toggle discussion](https://lists.w3.org/Archives/Public/w3c-wai-ig/2023OctDec/0101.html)).
  - Add a 6 dp "O" glyph at `n700` inside the off track and a "|" glyph in the on track, so state is not colour-only.
  - Make the launcher match.
- **Owner:** kit (Toggle), launcher.

### 6. Emote wheel: give it a stage, align the selection, show names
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

### 7. Ship a modern default HUD preset (Obsidian HUD)
- **Where:** every in-game shot (`menu3-emote-wheel.png`, `wp4-hud-editor.png`). The ArrayList is red pixel text on per-line black slabs, and the coords and FPS are pixel font on boxes with a red top hairline.
- **What's wrong:** Overall appeal and type consistency. This is the most-seen surface and the most 2015-looking one.
- **Change:**
  - New installs default to: smooth font (BODY 9 dp equivalent, at a 2× oversample atlas), text `n950`, a 1 dpx soft shadow at 35%, and panels `n100 @ 0.62` r 4 dp with no border.
  - ArrayList: names in `n900`, with a 2 dpx slanted `red500` tick to the right of each name instead of red text, and the panel as one continuous plate with a 2 dp gap between lines (not per-line slabs).
  - Keep "Classic HUD" one click away in the wizard's Style step.
  - Cost: text is cached by HudCache and the shapes are texture quads, so it stays within the ≤ 0.15 ms budget (no SDF needed; this is the "Lite HUD" path with new colours).
- **Owner:** kit (HudDraw panel styles), with a one-line default in ClientSettings.

### 8. HUD editor: rest outlines, collision-aware chips, an opaque anchored popover
- **Where:** `wp4/after/wp4-hud-editor.png`, `-selected.png`, `-add.png`, `-help.png`
- **What's wrong:** Empty states, overlap and iconography.
- **Change:**
  - **At rest:** every widget gets a 1 dpx `white@.16` dashed rect (4 on, 3 off) with r 3 dp. The world is dimmed to `n0@.25`. Hide world overlays (schematic boxes and the world border show as cyan lines) while editing.
  - **Readout chip:** placed 6 dp *above* the selection. If that collides with the screen top or another widget, flip below; then left or right.
  - **Add widget:** popover fill `n300 @ 0.98`, anchored to the Add button: bottom edge = dock top − 8 dp, x centred on the button, 320×380 dp. Add category tabs (Info, Combat, Movement, World, Social, Custom), a per-widget glyph from ModuleIcons, and a 0.75× live preview on hover in a 96 dp right column.
  - **Shortcuts modal:** the chip column width is `max(chip) + 16 dp`, not a fixed 230 px. Add a close ×. Apply the scrim to the HUD layer as well.
- **Owner:** panels (HudEditorScreen).

### 9. Material List responsive bug and number alignment
- **Where:** `wp4/after/wp4-materials-854.png` (the "ITEM" and "NEEDED" headers overprint into "INEEDED", and the item-name column is gone). `wp4-materials.png` (the LEFT column digits sit 4 px above the other columns).
- **What's wrong:** Alignment.
- **Change:** Column min-widths: ITEM 140 dp, the numeric columns 56 dp each. Below 600 dp of width, drop PLACED and show it as `placed/needed` in a secondary line. Centre the LEFT number and its 2 dp bar as one group on the row's optical centre. Use `drawTabular` for every numeric cell (the "11" in LEFT is visibly wider-tracked than the "11" in NEEDED).
- **Owner:** panels.

### 10. Setup wizard: scale the hero and fill the stage
- **Where:** `wp4/after/wp4-setup-styles-854.png` (the cards are pushed below the fold; only icons are visible). `wp4-setup-styles.png` (a void of about 300 px under the cards; no selected state visible).
- **What's wrong:** Type scale, density and empty space.
- **Change:**
  - DISPLAY becomes `clamp(20 dp, 0.052 × windowH, 28 dp)`.
  - The window title "Welcome to Evade" drops to a CAPS eyebrow (7 dp, n700) above the DISPLAY question, so there is one headline, not two.
  - Cards stretch to `windowH − header − footer − 24 dp` (min 150, max 240). The icon becomes 32 dp inside a 72 dp circle, and the selected card gets `accentSurface`, a 2 dpx slanted edge and a check badge in the top-right (16 dp).
  - At width < 640 dp, use a 2×3 card grid with the description truncated to 2 lines.
  - "Continue" stays Primary but is labelled "Keep current mods" when nothing is picked (and is then Secondary).
- **Owner:** panels.

### 11. Title tooltips must never cover a card or survive the handoff
- **Where:** `wp2/after-focused/0007, 0012, 0013, 0019`, `wp2/after-suite/0015`
- **What's wrong:** Overlap and motion.
- **Change:**
  - For title CTAs, drop the floating tooltip entirely. Show the hint as an inline 7.5 dp n700 sub-line that fades in *inside* the hovered CTA, under its label (the xl button is 36 dp tall, enough for a 2-line stack).
  - Elsewhere, place kit tooltips above the target with 6 dp clearance and collision-test them against all title cards.
  - Kill every tooltip on screen exit and handoff (`dur.fast`).
- **Owner:** title.

### 12. Art-direct the panorama behind the logo
- **Where:** `wp2/after-focused/0003` (a block sprite behind "D"), `0005` (behind the E mark), `0007` (top-left).
- **What's wrong:** Visual hierarchy. Background detail competes with the logotype.
- **Change:** Add a "logo stage": a radial dithered `n0 @ 0.55 → 0` behind the logo, with a radius of 0.7 × logo width horizontally and 1.6 × logo height vertically. Pick the panorama yaw for each shipped panorama so the brightest high-frequency region sits in the lower thirds. Set the panorama veil to 0.30 as the spec says. The current shots are still very dark (mean L* about 12); the warm under-light from §7.1 is missing.
- **Owner:** title.

### 13. Title side columns: equal, aligned and alive
- **Where:** `wp2/after-focused/0001`, `0003`
- **What's wrong:** Alignment and empty states.
- **Change:**
  - Both columns top-align to the logo cap line (y of the "E" top) and bottom-align to the Quit baseline. Distribute card heights to fill: left column profile 80 dp plus What's New flex; right column Your Look flex plus Continue Playing 110 dp.
  - "Your Look": the model fills 85% of the card height on a lit floor ellipse (`red600@.18` additive, 1 dpx ring), replacing the red pill base.
  - "Continue Playing" empty state: replace the two text lines with a 2-row ghost list (skeleton rows at `n250@.5`) plus an "Add a server" Secondary sm button.
  - Footer: the bottom-left icon buttons get kit tooltips and 24 dp hit targets.
- **Owner:** title.

### 14. Mods list rhythm: one surface, tight columns, gear on demand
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

### 15. Icon semantics audit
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

### 16. Label the sidebar "Tools" grid
- **Where:** `evade-menu.png` (the 8 icon tiles).
- **What's wrong:** At-a-glance clarity. These are mystery icons.
- **Change:** Use a 2-column list of 24 dp rows with a 16 dp icon and a LABEL caption: HUD Layout, Keybinds, World Map, Schematics, Search, Servers, Screenshots, Wardrobe. Below 1100 dp of window width, collapse to icons with tooltips.
- **Owner:** hub.

### 17. Keep the location visible on deep pages
- **Where:** `evade-menu-settings.png` ("All mods" loses its selected state inside Zoom).
- **Change:** Keep the parent nav item selected at 60% accent strength. Add a breadcrumb in the header: "All mods ›" in LABEL n700 above the Zoom HEADLINE. Back goes to the remembered scroll position.
- **Owner:** hub.

### 18. Settings copy and control consistency
- **Where:** `menu3-settings-zoom.png`
- **Change:**
  - Use sentence case everywhere ("Zoom key", "Scroll to zoom", "Remember scroll level").
  - Use one canonical segment order, Hold \| Toggle.
  - Modifier chips (Ctrl/Shift/Alt) become checkbox-chips that show a check glyph when on and sit *after* the key chip: `[ C ] + ⌃ ⇧ ⌥`.
  - The key-conflict chip's warn outline gains a tooltip "Also bound to: …" (it exists in the kit gallery but is not wired here).
- **Owner:** hub (SettingsPage), plus a one-time copy pass over Setting names.

### 19. Anchor the colour picker
- **Where:** `wp3/after/menu3-colorpicker.png`
- **Change:**
  - Anchor 8 dp from the swatch trigger, flipping to fit.
  - Dim the parent to 35% with a 0.985 push-back (§4.7).
  - Clamp the SV handle *inside* the square with a 7 dp inset. Handles are a 14 dp ring filled with the current colour.
  - The preview chip becomes old/new split halves.
  - Recent placeholders become 50% smaller dashed squares, or are hidden until the first pick.
- **Owner:** hub (ColorPicker).

### 20. Mod browser chrome
- **Where:** `wp3/after/menu3-modbrowser.png`
- **Change:** Implement §7.8:
  - Browse/Installed becomes a header tab with a count.
  - Search, Sort ▾ and Categories ▾ sit on one row.
  - Only the *active* category chips show, each with an ×.
  - Each row gets a Secondary sm "Install" button at its right edge, which becomes a progress button and then "✓ Installed".
  - Replace the hard-clipped chip row with a 24 dp edge fade and a chevron.
  - Icons get r 6 dp masks; today the pixel-art icons have square corners while their tiles are rounded.
- **Owner:** hub.

### 21. Wardrobe framing, try-on and toasts
- **Where:** `wp3/after/cosmetic-wardrobe.png`
- **Change:**
  - **Card camera:** frame the cosmetic's bounds plus 12% padding. For capes and back items, rotate the player 160° so cape *and* shoulders show. Use the player's skin, not the mannequin.
  - **Selection:** clicking a card previews it on the stage with a "Previewing · Esc to revert" chip; Wear commits.
  - **Rarity:** replace the 10 dp gold diamond in the top corner with a floor glow in the rarity colour plus a 12 dp gem next to the name.
  - **Stage:** the "Regular" chip moves off the floor ring, to top-left with 12 dp insets. Use the empty top-left of the stage for a slow ±12° auto-sway, which is already specced.
- **Owner:** hub.

### 22. Shrink-to-content windows and real empty states
- **Where:** `wp4-schematics.png`, `wp4-materials.png`, `menu3-profiles.png`, `wp4-replay-browser.png`, `wp4-player-cards.png`
- **What's wrong:** Empty space reads as unfinished.
- **Change:**
  - Panel windows size to `clamp(280 dp, content + chrome, 0.86 × screenH)`, and grow with `spring.smooth` when content arrives.
  - Profiles: show a drop-zone card "Paste a profile code or create one" as the second row.
  - Replays: hide Delete, Rename, Queue render and Watch until a row is selected (they appear with a 150 ms fade). The empty state gains a Primary "How to record" or "Start recording" action.
  - Players: drop the duplicate footer line "Nobody else is in the tab list".
- **Owner:** panels, hub (Profiles).

### 23. One chrome dialect for windows and dialogs
- **Where:** compare `wp4-keybinds.png` (window) with `wp4-player-cards.png` and `wp4-benchmark.png` (dialog), and `wp4-crosshair-editor.png` (no ×).
- **What's wrong:** Depth, lighting and consistency.
- **Change:** Every Evade surface uses: header height 56 dp, a 32 dp icon tile, HEADLINE 18 dp, an optional SMALL subtitle, right actions, and a 24 dp close × (always present). The divider is a fade line `white@.06`. Dialogs keep e5 elevation, but their fill becomes `n300` (not about #272A32) so the hue matches the window family. Footer height is 56 dp with right-aligned actions.
- **Owner:** panels (EvadePanelScreen, EvadeDialog), kit (Window and Modal).

### 24. Size the single-input dialog to its content
- **Where:** `wp4/after/wp4-server-prompt.png` (840 px wide for one field; 80 px dead gap above the actions).
- **Change:** Max width 440 dp (spec 6.13). Helper line to actions gap 20 dp. The title icon tile should reflect the request type (a pencil for a text prompt), not a globe.
- **Owner:** panels.

### 25. Keybinds: lead with what matters
- **Where:** `wp4/after/wp4-keybinds.png` (118 identical dashed chips; rows 1380 px wide).
- **Change:**
  - Default filter: "Bound + conflicts". The "All keys" tab shows a count.
  - Group rows by category with a 16 dp icon in each section header.
  - Two-column layout at ≥ 1100 dp. Row max width 520 dp, with the key chip 16 dp after the name column, not at the far edge.
  - Conflicting rows get a ⚠ chip and sort first inside each group.
- **Owner:** panels.

### 26. Launcher red diet and a real account card
- **Where:** `launcher/after-2x/04-home.png`, `look/70-light-home.png`, `after-1x/22-small-1280x720.png`
- **Change:**
  - Manage account becomes a neutral Secondary; add-friend becomes an Icon button.
  - Open-link tiles become ghost icons in `n700`. The "EVADE CLIENT v2.0.1" pill becomes a neutral outline. NEW stays red.
  - **Avatar:** render the active account's skin as a 3D bust with the in-game rim light. If it is unavailable, use a neutral head silhouette at 40% instead of a grey full body.
  - **Server tiles:** use the server's favicon, or one neutral tile with a monogram in `n900`. No per-server red/blue/green fills.
  - **Icon rail:** 11 px labels under each icon at window width ≥ 1280. The top utility icons get tooltips and are grouped in one segmented chip.
- **Owner:** launcher.

### 27. Launcher and game tokens should match
- **Where:** compare `launcher/after-2x/10-instances.png` with `wp3/after/evade-menu.png`.
- **What's wrong:** The radii already match (launcher cards are about 24 px, and the game's r.lg 12 dp is 24 dpx at 2×). The type and components do not. The launcher uses Bold 700 for row titles; the game uses SemiBold 600. The launcher's "Changed: applied the next time…" message is bare yellow text, where the game uses a toast or callout. The launcher's selected list item uses a solid tinted box; the game uses the gradient accent surface.
- **Change:** Share a `tokens.json` exported from `Tokens.java` and consumed by `installer/` at build time (colours, radii, type weights). Port the callout component (icon, tinted @.14 background, 1 dpx border) to the launcher for "Changed…".
- **Owner:** launcher, kit.

### 28. Splash step label and calmer speed lines
- **Where:** `wp2/after-focused/0026_wp2-splash-2_45.png`
- **Change:**
  - Add the §7.2 step label: "Loading resources · 62%" in SMALL n700 with tabular digits, 14 dp under the bar.
  - The diagonal speed lines (about 1 px, red, long) read as screen scratches at 1080p. Shorten them to 18–40% of the screen, give them a 0→1→0 alpha profile along their length, and draw them at ≤ 3 per second.
  - The comet head should be an additive glow (σ 4 dp), not a white segment.
- **Owner:** title (SplashScene).

### 29. Classic theme is still "Modern with square corners"
- **Where:** `wp2/after-focused/0012_wp2-title-classic.png`
- **Change:** Implement the spec's vanilla bevel: `#C6C6C6` chrome, a 2 dpx white top-left and `#555555` bottom-right bevel, `#373737` slots, the pixel font and 0 radii. Otherwise the theme switch looks like a bug.
- **Owner:** kit (Theme), title.

### 30. Reduced-motion and Light Effects variants look identical to Full
- **Where:** `wp2/after-focused/0011` and `0013` vs `0001`.
- **Change:** The visual difference is correct (motion), but Light Effects should visibly drop the glow and blur: a flat `n0@.55` veil, no logo glow, no embers. Add a 1-frame diff assertion in the gametest so these toggles cannot silently no-op.
- **Owner:** title.

---

## 3. Cross-screen consistency problems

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

## 4. Five "wow" upgrades that stay cheap

1. **Gooey morphing selection (SDF smooth-union).** The sidebar highlight, segmented thumbs, tab underline and the HUD-editor dock "grow" use `smin(d1, d2, k)` between the old and new rect while gliding, so the indicator stretches like liquid and snaps into place ([Quilez, smooth minimum](https://iquilezles.org/articles/smin)). It costs one extra SDF evaluation in shapes that already exist, under 0.01 ms. Under Reduce Motion it becomes a crossfade.
2. **Cursor-follow key light across the whole window.** One uniform (cursor position in dp) feeds every e1–e3 shape. The top rim brightens toward the cursor x (0.06 → 0.16), and a radial `white@.04` σ = 220 dp sheen drifts across card fills. This is the single cheapest way to make flat dark surfaces feel *lit*: zero extra draws, about 4 ALU per pixel. It is off under Reduce Motion and in Light Effects.
3. **Live player everywhere.** One cached render of the player's skin, used for the title Your Look card, menu footer, wardrobe cards, emote thumbnails and launcher bust. Render once per skin change into an atlas at 2× device resolution and re-render only on equip. Cost is near zero per frame. It makes every screen personal, which beats any generic art ([Steam's "Big Art" direction](https://www.pcgamer.com/games/steams-latest-beta-brings-big-art-to-big-picture-mode-and-steam-deck-and-customizable-screensavers-too/) shows the same idea: let the user's content be the hero).
4. **Evade Glass on hero surfaces.** Edge lensing plus specular on the title cards, dialog shells, emote wheel and editor dock (section 5). It is a menu-only effect that degrades to the current tinted panels.
5. **Equip and enable "ignite".** Turning a module on, or wearing a cosmetic, triggers a 260 ms emissive sweep: a 12° slanted highlight band (the Evade motif) crosses the row or card from left to right, with 6–10 ember particles from the toggle knob. It is pure SDF plus a few sprites, under 0.02 ms, and becomes a 120 ms rim flash under Reduce Motion. It gives the product a signature "feel" moment that is not borrowed from anyone.

All five respect DESIGN §9: none touch the HUD, and the menu stays under 600 shapes.

---

## 5. Glass and signature effects

> In-product name: **Evade Glass**. Never "Liquid Glass" in UI, copy or code identifiers.

### 5.1 How Apple's Liquid Glass works (2025) and why it reads as "liquid"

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

### 5.2 Evade Glass: the recipe, where it goes, and legibility rules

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
|---|---|---|---|---|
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

### 5.3 Signature effects in the same spirit

| # | Effect | Technique | Cost on a mid GPU / on llvmpipe (software GL) | Fallback |
|---|---|---|---|---|
| a | **Gooey indicators** | During a glide, draw the indicator as `smin_poly(dOld, dNew, k = 8 dp)` with both rects in the vertex params ([Quilez smin](https://iquilezles.org/articles/smin)). Also for dock growth and toast stack merge (×N). | +1 SDF per indicator: ~0 / under 0.05 ms | Plain spring glide (Reduce Motion: crossfade) |
| b | **Cursor key light** | Uniform `lightPos`. The rim highlight peaks at the cursor x, a radial sheen `white@.04` σ 220 dp moves on card fills, and the glass specular in 5.2 uses it. | ~4 ALU/px / about 0.1 ms at 1080p | Fixed top-left light |
| c | **Emissive bloom on accents** | Keep it analytic: each emissive shape (CTA, toggle-on, focus, progress head, logo) also draws a Gaussian SDF halo in `ui_shape_add` (σ 4–10 dp, ≤ 6 on screen). No post pass. | ≤ 6 quads / ≤ 0.1 ms | Halo off (Light Effects) |
| d | **Aurora backdrop** for title/splash when the panorama is off, plus the launcher hero | A 4-colour mesh gradient: 4 moving control points blended with inverse-distance weights plus 2-octave value noise, drawn **at 1/4 resolution** into a cached texture and updated at 15 Hz, then dithered upscale. Colours `n50`, `red950`, `#1A1030`, `n0`. | 1/16 of the pixels / about 0.3 ms at 15 Hz | Static dithered radial |
| e | **Shimmer skeletons** | Mod browser, wardrobe and player-card loading. Rows draw as `n250@.6` SDF bars with a 12°-slanted highlight band (`white@.05`, 120 dp wide) sweeping in 1.4 s on `ease.standard`. | Shapes only / negligible | Static skeleton (Reduce Motion) |
| f | **Ember accents** | Additive point sprites (existing embers) bursting 6–10 particles on equip, enable or level-up, with life 400 ms and drag 0.9. ≤ 24 alive per screen. | Negligible / under 0.05 ms | 120 ms rim flash |
| g | **Pseudo-3D tilt and parallax** (already specced, §4.7) | Affine shear ≤ 1.2° on cards, plus shadow offset opposite the cursor. Add the 3-plane parallax on the title. | ~0 | Off under Reduce Motion |

Priority order is a, b, c, e, d, f. Gooey morph plus key light gives 80% of the "liquid" feeling for almost no cost.

### 5.4 Technical note (1.21.11): getting a backdrop into `ui_shape`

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

## Sources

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
