# Evade GUI "Obsidian": third-pass critique (independent re-score)

Stance: strict. A 10 means I cannot name a meaningful flaw. I judged only what is visible in the pass-2 screenshots, not the code or the intent. Paths are relative to `scratchpad/gui/`. "dp" means design px (DESIGN §0.8; 1 dp ≈ 2 device px at 1080p/GUI 2). "dpx" means device px.

Owner areas: **title** (gui/title, EvadeTitleScreen), **hub** (gui/menu, EvadeMenu, wardrobe, emote wheel, mod browser, colour picker), **panels** (EvadePanelScreen, EvadeDialog, other gui/*Screen, replay), **kit** (gui/kit, Tokens, Theme, UiFont, Notifications, HudDraw/HUD presets), **glass** (render/ui, ui_shape shaders, Glass), **launcher** (installer/).

## 0. What changed since CRITIQUE.md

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

## 1. Scores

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

## 2. What still separates each area from a 10 (ordered fixes)

Within each area, fixes are ordered by visible impact.

### 2.1 Title + splash (title)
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

### 2.2 Menu: mods list (hub)
1. **CAPS glyph breakup at 854** (`hub/menu3-854x480.png`, `-settings.png`). In Compact mode, render CAPS at 8 dp (LABEL) with tracking +0.4 instead of 7 dp with +0.9. Snap each glyph origin to an integer device px after tracking; the broken "N" and "U" come from fractional advances. Add "PINNED VISUALS OPTIONS 118" to the legibility gametest at 854/GUI 1.
2. **Tools labels truncate** (`menu3-list-gui2.png`). Rename the labels to "Schematics" and "Screenshots", and make the grid `[icon 16][label]` with a column width of `max(label) + 28 dp`. Below 1100 dp, drop to one column (8 rows of 24 dp) instead of truncating.
3. **Name column** (`menu3-list-gui2.png`). Set the description x to `min(max(nameWidth over visible rows) + 24 dp, 180 dp)`, per section. Today it is a fixed x of about 804.
4. **One selected-state language.** Remove the 1 dpx red border on the selected sidebar item. Keep the `accentSurface` gradient plus the 2 dpx slant edge, glued to the left edge at x = item.x + 4 dp, with full item height minus 8 dp.
5. **Compact view** (`menu3-compact.png`). The gear appears only on hover or focus. Give unique glyphs to Scoreboard (`list-ordered`), Tab Tweaks (`table`), Inventory Blur (`blur`) and Chunk Borders (`grid-3x3`). Extend the icon-lint test to Compact.
6. **Cards view.** In the Pinned section, when there are fewer than 3 cards, render the pinned cards as list rows, or let them span (1 card = full width, horizontal layout).
7. **Classic legibility** (`menu3-classic.png`, `kit/kit-classic-menu.png`). Section headers and descriptions in Classic should be `#404040` on `#C6C6C6` (5.9:1). Today they are about `#9C9C9C`.

### 2.3 Settings page (hub)
1. **Remove the duplicate Hold \| Toggle** (`menu3-settings-zoom.png`). The "Toggle key" row should hold only the key chip and modifiers. Its Hold \| Toggle segment duplicates "Mode". When the module has a Mode setting, hide the row segment.
2. **Key chip states.** An empty chip shows "Set key" in n700 inside a solid `n150` chip with a 1 dpx `n400` border; dashed is for drop targets only. Modifier chips become checkbox-chips with a 10 dp ✓ when on, an `n250` fill when on, and a ghost style when off.
3. **Conflict explanation.** Under a conflicting row, add an inline SMALL line in `warn`: "Also bound to: Save Hotbar Activator". The kit gallery already renders this as a tooltip.
4. **Compact CAPS** (see 2.2.1) also fixes "OPTICI-S".
5. **Tooltips.** Do not show a tooltip whose text equals the row subtitle. Place tooltips below the header line (y ≥ headerBottom + 8 dp).
6. **Red budget.** Toggle-on becomes `red700` track plus a white knob with a 1 dpx `red400` rim. Keep bright `red600` only for the header (module) toggle and the primary CTA. On this page that drops 5 saturated fills to 1.
7. **Copy.** "Ease Out Back" → "Bouncy"; "Linear" → "Steady"; "Instant" → "Instant".
8. **Test gap.** `menu3-settings-client.png` shows the mods list. Fix the capture so Client Settings is actually reviewed.

### 2.4 Wardrobe (hub)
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

### 2.5 Emote wheel (hub, glass)
1. **Geometry first** (`menu3-emote-wheel.png`). Wedges must be exact annular sectors: inner radius 128 dp, outer 300 dp, span 45° − 3° gap, corner radius 10 dp, concentric with the hub. Apply lensing only inside the band, `w = min(8 dp, 0.2 × thickness)`; it must never change the silhouette. Match the Off geometry (`glass/emotes-off-1920-gui2.png`).
2. **Selection.** The 2 dpx `red500` stroke runs along the entire outer arc, from the start angle + 4° to the end angle − 4°, at exactly r = outer − 1 dpx. The hovered wedge grows +8 dp outward on `spring.playful`.
3. **Label.** Remove the per-wedge hover label; the centre already names the emote. If it is kept, place it inside the wedge at r = 0.5 × (inner + outer) + 40 dp, never on the edge.
4. **Thumbnails.** Render each emote at its most distinctive keyframe (the peak pose), not frame 0. Loop the hovered one live.
5. **Chips.** 18 dp circles, TINY at 8 dp, `n300` fill, at r = outer + 22 dp.
6. **Hint.** "Click or let go" shows only on the first 3 opens.

### 2.6 Mod browser (hub)
1. **Hover state** (`menu3-modbrowser-hover.png`). The row goes to `n250` with a 1 dpx `white@.06` rim, and the Install button goes Secondary → hover. Add a capture with the cursor actually on a row.
2. **Button anatomy.** All Install buttons use `[+ 14 dp][8 dp gap][label]`, centred as a group, at the same 40 dp height. The Featured button can be lg (48 dp) but keeps the same anatomy.
3. **Section header rhythm.** 24 dp above "MOST POPULAR", 10 dp below, and x aligned to the row content (232 at 1080).
4. **Icons.** Downloads use `download`; the update age uses `clock` or plain text.
5. **Featured.** Drop the red wash and use the `accentSurface` gradient at 15% from the left only. "FEATURED" becomes CAPS `n700` with a 2 dpx slant tick. Fill the void with the mod's gallery strip (3 thumbnails, 96×54 dp) or reduce the height to content + 24 dp.
6. **Installed tab.** Show a count ("Installed · 9").

### 2.7 Colour picker (hub, kit)
1. **Anchor** (`menu3-colorpicker.png`). Scroll the trigger into view, then place the popover 8 dp under the swatch, flipping above it if it would clip. Dim the parent to `n0@.35` with a 0.985 push-back (§4.7).
2. **Bottom row layout.** `[old|new 56×32 split chip][12 dp][# hex field 120 dp][16 dp]["Chroma" LABEL][8 dp][toggle]`, with a 12 dp minimum gap enforced by the kit Row helper.
3. **Old/new split** preview: 50/50 with a 1 dpx `white@.12` divider.
4. **Copy.** "Text colour" (UK spelling throughout, to match the kit gallery's "Colour picker", "Colour swatch").
5. **Swatches.** Order them by hue with one brand red first, then the neutrals. Add a "Recent" row only after the first pick.

### 2.8 Panels and dialogs (panels, kit)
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

### 2.9 HUD editor (panels, kit)
1. **Small-window collisions** (`r3/wp4-hud-editor-854.png`). Before layout, scale the HUD by `min(1, windowW / 960 dp)`. Resolve widget rects with a simple push-apart pass (anchor-aware, 4 dp gap), and run the same pass in-game. Add a gametest asserting that no two widget rects intersect at 854×480 with the default preset.
2. **Readout chip** (`-selected.png`). Place it 6 dp above the selection. If it would cross y < 8 dp or another widget, flip below; then right; then left. Also clamp the selection handles inside the screen (inset 2 dp).
3. **Popover anchoring** (`-add.png`). The popover's bottom is at dock top − 8 dp, centred on the Add button, at 560×420 dp. Use an opaque fill `n300@.98` (glass Tinted at most), and fade the dock to 40% while it is open.
4. **World clean-up.** Hide schematic boxes, world border and chunk lines while editing. Dim the world to `n0@.25`.
5. **Add-widget list.** Use unique icons (Day Counter → `sun-moon`), group Custom Text 1–3 into one "Custom text" row with a count, and make the preview pane `content + 24 dp` tall, or show the description under it.

### 2.10 Default HUD (kit: HudDraw, HUD presets)
1. **Panel material** (`kit/kit-hud-obsidian.png`). Use `n100 @ 0.78` with a fixed obsidian base (no hue pickup). Composite as `mix(world, #0E1015, 0.78)` so it reads #1C2028-ish over sky, not #45536E. Add a 1 dpx `white@.06` top rim.
2. **Text shadow.** Use the spec's Soft Shadow (1 dpx, 35%) or none. A full offset shadow on Inter looks like a double image.
3. **Edges.** Use a 6 dp safe margin on every screen edge (ArrayList, keystrokes, FPS chip). The ArrayList tick sits 4 dp right of the text inside the panel, with 6 dp right padding, so it is never clipped. The wordmark sits 4 dp above the panel, right-aligned to the panel's inner edge.
4. **Left stack.** FPS, CPS and Coordinates share one width (`max(content)`), one radius (4 dp) and a 2 dp gap, and are left-aligned. Use `MONO_NUM` for every number.
5. **Small windows.** Apply the same push-apart pass as 2.9.1. Today the ArrayList and keystrokes overprint (`replay/evade-replay-pov.png`).
6. **Toasts in-game.** Route vanilla and system toasts through Evade's toast style when "Evade toasts" is on, so "FastQuit done!" (`replay/evade-replay-start.png`) does not appear in a different dialect.

### 2.11 Launcher (launcher)
1. **Server tiles** (`2x/04-home.png`). Use the server favicon, or a neutral `n250` tile with an `n900` monogram. Status dots stay green or red.
2. **Account bust** (`look-2x/70-light-home.png`). Render a true 3/4 3D bust (head plus shoulders, 25° yaw) with soft top-left key light. Replace the 1 px red right-edge stroke with a symmetric 6 dp `red600@.18` additive glow behind it. In light mode, drop the white fade band under the torso.
3. **Utility icons.** Group them into one segmented chip with tooltips. At ≥ 1280 wide, add 11 px labels ("Website, Guides, Changelog, Discord" already exist in Settings; reuse them).
4. **Version labels.** Home pill "Client 2.9.2"; Settings "Launcher 2.7.2 · Client 2.9.2". One source of truth (`tokens.json`/`version.json`) for every surface, including the game.
5. **Hero.** Bottom-align PLAY to the hero bottom − 32 dp. Put the carousel dots on PLAY's centre line, right-aligned to the hero inner edge. Fill the space above PLAY with "Last played 2 h ago · Evade Practice" in LABEL.
6. **Truncation.** News titles wrap to 2 lines (max 2), and the cards grow 18 px.
7. **Game overview void** (`2x/36-game-overview-playing.png`). Shrink the Crashes card to its content and move "Desktop notifications" under it. Put a session timeline sparkline (FPS over the session, 48 dp) in the freed space.
8. **Crash state red budget** (`2x/33-home-crash.png`). While the crash card is visible, PLAY becomes Secondary and "Switch it off and play" is the one Primary.

### 2.12 Evade Glass (glass, kit)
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

### 2.13 Kit (kit) — cross-area items
1. **Toasts still cover chrome and bleed through** (`hub/menu3-toasts.png`, `kit/kit-toasts-menu.png`). The View segmented control and the Zoom row toggle are readable *through* the toasts, and the toasts straddle the window's right edge.
   - Fill `n300@0.97`, or glass Tinted with `tintA ≥ 0.90`.
   - Safe lane inside the window: x = window.right − 16 dp − toastW, y = headerBottom + 8 dp, width 280 dp.
   - On mouse proximity within 24 dp, fade to 0.25 and pause.
   - "World invite" gets inline "Join" and "Dismiss" actions.
2. **Kit gallery shows red focus outlines** on buttons, dropdowns, toggles, search fields and cards (`kit/kit-gallery-gui2.png`). These contradict the menu's ring. Update `focusRing` in Tokens to the two-tone ring, and every component follows.
3. **Gallery legibility at GUI 2/3.** Toast and list-row secondary text breaks ("Hcld C to zoom", "Shows your armour durability") (`kit-gallery-gui2.png`, crops). The gallery renders at about 1 dpx/dp. Apply the SMALL ≥ 9 dpx floor there too, because the gallery is the reference.
4. **Spelling.** UK English everywhere: "Armour Status" (the kit uses "Armor Status" next to "armour durability").

---

## 3. Five cross-cutting "break the scale" ideas (cheap on low-end PCs)

1. **Responsive tiers as a kit primitive.** One `Tier { COMPACT < 640 dp, REGULAR, WIDE ≥ 1280 dp }` computed once per resize, which every screen (title, hub, panels, HUD editor, HUD) reads. Each component declares what it drops per tier (descriptions, labels, columns). Add a gametest matrix (854, 1366, 1920, 3840 × GUI 1–4) that fails on any text truncation of a headline, any rect overlap between interactive elements, and any glyph column below 60% coverage. This kills the largest remaining class of defects (overflow, overlap, breakup) in one place, at zero runtime cost.
2. **Signature "Evade edge".** The 12° slant is the brand, but it currently appears as detached slashes. Make it one SDF primitive, `edgeSlant(rect, side)`, that is always glued to a shape edge, animates in on select (120 ms grow from the centre), and doubles as the focus and selection cue across the game, HUD ticks and launcher. One consistent, ownable motif is worth more than any effect.
3. **Live world as the backdrop everywhere.** Behind menus, render a 1/8-resolution, 6 Hz copy of the world (or the panorama) with a slow 0.5°/s camera drift and a warm under-light. Glass then always has something to refract, and the title, splash, wardrobe and emote wheel share one living stage. On low-end, freeze to one cached frame.
4. **Player-first personalisation.** One cached 2× skin atlas of the user (3/4 bust, full body, peak emote poses) is reused by the title Your Look card, menu footer, wardrobe cards, emote thumbnails, launcher bust and toasts (the friend's head in invites). It is rendered on skin change only, so it costs nothing per frame. Every screen becomes "theirs".
5. **"Ignite" micro-feedback plus haptic sound.** Enable, equip and play trigger a 220 ms emissive sweep along the slant edge plus 6–10 embers, paired with one soft UI sound, a single 40 ms sample. It becomes a 100 ms rim flash and no sound under Reduced motion or Calmer. The cost is shapes and one sprite batch, under 0.02 ms. It gives the product a recognisable feel that screenshots alone cannot copy.
