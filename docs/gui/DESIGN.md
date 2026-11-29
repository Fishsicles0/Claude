# Evade GUI 3.0: "Obsidian" design spec

Status: research and spec only. No code has been changed.
Scope: every Evade-owned screen, the toasts and the HUD chrome (Fabric 1.21.11).
Inputs: 1043 gametest screenshots in `build/run/clientGameTest/screenshots/` (about 40 distinct screens reviewed in detail), the GUI code (`gui/**`, `util/Theme`, `util/UiFont`, `gui/Motion`, `util/Icons`, `util/Notifications`, `hud/HudDraw`, `gui/title/**`, `cosmetics/WardrobeScreen`, `cosmetics/EmoteWheelScreen`) and outside research (sources at the end).

Rules that are not negotiable:
- Be original. Do not copy the layouts, art, names or signature motifs of any other Minecraft client (Lunar, Badlion, Feather, LabyMod, Essential and so on).
- The HUD must stay cheap. Menus may cost more, but only within the budgets in section 9.
- Every effect needs an off switch that falls back cleanly (Reduce Motion, Light Effects, Classic theme, a shader that fails to compile).

---

## 0. TL;DR: the 10 decisions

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

## 1. Audit: what is wrong today

### 1.1 Cross-cutting weaknesses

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

### 1.2 Per-screen findings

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

### 1.3 Technical constraints discovered (1.21.11)

- GUI drawing is *deferred*: `DrawContext` records `GuiRenderState` elements and `GuiRenderer` batches them by pipeline and texture at the end of the frame. Custom geometry is possible through `ctx.state.addSimpleElement(SimpleGuiElementRenderState)` with any `RenderPipeline`. This is already done in `MapDraw`, `MinimapHud` and `Crosshair`. Custom shaders are already shipped (`Upscaler`, `SoftParticle`), including the "compile failed, fall back" pattern.
- `DrawContext.applyBlur()` is **once per frame** (it throws `IllegalStateException: Can only blur once per frame`). It blurs everything submitted before it. So: one full-screen frosted backdrop per frame, and **no per-panel or regional blur** without our own post pass. The spec designs "glass" around that limit (section 4.4).
- Special GUI elements (`SpecialGuiElementRenderer`, already used by `WardrobePreview` and `TeaserFigure`) render 3D into an offscreen texture, so true perspective is possible for models only.
- The swapchain is 8-bit sRGB with no HDR output, so "HDR" has to be perceptual: dither, luminance range, additive emissive glows and no clipping.
- TTF fonts: `ttf` providers with `size`, `oversample` and `shift` only. There are no OpenType features (no `tnum`) and no hinting control. The current scheme (one JSON per role per GUI scale) is correct and stays.
- The `Theme.fade` group-opacity convention is good and stays: every kit component must honour it.

---

## 2. Design principles

1. **Light defines depth.** Surfaces are lit from one direction. A raised surface catches a rim highlight and casts a soft shadow; a sunken one (inputs, tracks) has an inner shade. Never use a border just to separate.
2. **One hero per view.** Exactly one primary action, one title and one focal visual. Everything else is quieter.
3. **Red is energy.** Use it for state (on, selected, focused, live), for the single CTA and for glow. Never for body text and never for more than about 8% of the pixels on a screen.
4. **Crisp at any scale.** Everything is vector or SDF or a mip-chained texture, laid out in design units and snapped to device pixels. Test at GUI scale 1, 2, 3, 4 and 6, at 854×480 and at 3840×2160.
5. **Calm, then responsive.** At rest, nothing moves except the ambient background. Under the cursor, everything answers within 1 frame (hover) and settles within 150–250 ms.
6. **Dense where it is a tool, airy where it is a showcase.** Settings and keybinds are compact; the title, wardrobe and wizard breathe.
7. **Accessible by default.** Text ≥ 4.5:1, UI controls ≥ 3:1, colour never the only signal, every action reachable by keyboard with a visible focus ring, and Reduce Motion respected everywhere.
8. **Original.** Evade's motifs are the forward-slanted "E" stroke (a 12° italic slant), the speed lines and the ember. Use the slant as a recurring shape: tab indicators, progress heads, section dividers and the CTA chevron. Do not use the hexagons, rounded-square avatars or sidebar-plus-module-grid visual signatures of other clients.

---

## 3. Tokens

Tokens live in a new `util/Tokens.java` (constants plus per-theme tables). `Theme` keeps its public fields as aliases so the existing code keeps compiling while screens migrate.

### 3.1 Colour: neutrals "Obsidian" (Modern theme)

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

### 3.2 Colour: Evade red ramp (accent "Red")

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

### 3.3 Colour: status and semantic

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

### 3.4 Elevation layers

Each level is a fill plus a rim plus shadows. Shadows are given as `y-offset / blur σ / alpha`, in design px.

| Level | Fill | Rim (top 1 dpx) | Border (all) | Contact shadow | Ambient shadow | Use |
|---|---|---|---|---|---|---|
| e0 scrim | gradient `n0@0.55 → n0@0.78` plus 6% accent tint at the bottom, dithered | none | none | none | none | behind windows |
| e1 window | `n100 @ 0.90` (glass) | white @ 0.10 | `white @ 0.06` | 2 / 3 / 0.45 | 24 / 32 / 0.55 | menu window, panel window |
| e2 card | `n200` | white @ 0.06 | `white @ 0.05` | 1 / 1.5 / 0.35 | 6 / 10 / 0.30 | cards, rows (rows: no ambient) |
| e3 raised | `n250` | white @ 0.09 | `white @ 0.08` | 2 / 2 / 0.40 | 10 / 16 / 0.35 | hovered card, dropdown trigger |
| e4 popover | `n300 @ 0.96` | white @ 0.12 | `white @ 0.09` | 3 / 4 / 0.45 | 18 / 28 / 0.50 | dropdown, color picker, context menu |
| e5 modal | `n350 @ 0.97` | white @ 0.14 | `white @ 0.10` | 4 / 6 / 0.50 | 32 / 48 / 0.60 | modal, tooltip (tooltip: no ambient) |
| sunken | `n150` | none | `white @ 0.04` | inner-top shade `n0 @ 0.5`, 2 px | none | inputs, slider tracks, toggle tracks |

Borders are drawn as an SDF ring of 1 *device* px (not GUI px), so they stay hairline-thin at 4K.

### 3.5 Glass and blur levels

There is one real blur per frame (vanilla `applyBlur`, radius set from Menu Blur), so "glass" means *blurred world, then translucent tinted panel, then grain, then rim*.

| Level | Backdrop | Panel alpha | Grain | Use |
|---|---|---|---|---|
| `glass.none` | world as-is | 1.0 | none | Blur off, Light Effects, Classic |
| `glass.soft` | blur radius 4 | 0.86 | 1.5% | in-game menus over the world |
| `glass.deep` | blur radius 8 | 0.78 | 2% | title side cards over the panorama |
| `glass.hud` | no blur (HUD!) | style opacity | none | HUD panels |

Grain is a 64×64 tiling blue-noise texture (`textures/gui/noise_64.png`, LINEAR off, repeat) drawn at 2% *inside* the shape shader (one texture sample), offset per panel so tiles don't align. It breaks up flat translucent fills and kills residual banding.

### 3.6 Gradients

All gradients go through the shape shader and are dithered.
- `grad.cta`: top `red500`, bottom `red700`. Plus an inner top sheen: a linear white @ 0.18 → 0 over the top 45%, ending in a soft edge (not the current hard half-split).
- `grad.ctaHover`: top `#FF3D50`, bottom `red600`.
- `grad.window`: `n100 → n50` top to bottom (very subtle, 3 L*).
- `grad.accentSurface`: left `mix(e2, red900, .45)` to right `e2` (selected nav and selected row: light enters from the left edge).
- `grad.scrim`: radial from the window centre, `n0 @ 0.50` centre to `n0 @ 0.82` edge, plus a linear 6% accent tint at the bottom.
- `grad.emissive`: radial `red600 @ a` core, `red950 @ 0` edge, *additive*.

### 3.7 Glow

Glows are additive (BlendFunction `ADDITIVE`, src·α + dst) radial SDF falloffs, with a Gaussian profile, not linear.
- `glow.focus`: σ 3, red600 @ 0.55 around the focus ring.
- `glow.cta`: σ 10, offset y 4, red600 @ 0.35 (CTA hover, × hover spring).
- `glow.on`: σ 4, red600 @ 0.30 under an "on" toggle knob.
- `glow.logo`: σ 0.35 × logo width, red600 @ 0.28 (breathing ± 0.04, 7 s).
- `glow.ember`: the splash/title ember sprites, already additive.

Cap: at most 6 glows on screen in menus and 0 in the HUD.

### 3.8 Radii (design px)

| Token | Value | Use |
|---|---|---|
| `r.xs` | 3 | chips, badges, key chips |
| `r.sm` | 5 | buttons, inputs, list rows, toggles (pill = h/2) |
| `r.md` | 8 | cards, popovers |
| `r.lg` | 12 | windows, modals, title side cards |
| `r.xl` | 18 | wardrobe stage, emote wheel inner plate |
| `r.pill` | h/2 | segmented, tags, toggles |

Nested rule: inner radius = outer radius − inset (a card at 8 inside a window padding of 6 means content corners of 2–3). Classic theme: all radii 0.

### 3.9 Spacing scale (design px)

`s0 0 · s1 2 · s2 4 · s3 6 · s4 8 · s5 12 · s6 16 · s7 20 · s8 24 · s9 32 · s10 40 · s11 56 · s12 72`

- Window padding: s6 (16). Sidebar padding: s5 (12).
- Card padding: s5 (12). Row padding: s4 horizontal, s3 vertical.
- Gap between controls in a row: s3. Between stacked rows: s1 (2) for lists, s3 (6) for cards.
- Section gap: s8 (24) with the section header taking 20.
- Hit targets ≥ 20 design px tall (≈ 40 device px at 2×). Primary buttons are 28 tall, and title CTAs 36.

### 3.10 Typography (smooth font = Inter 4.x, OFL)

Fonts are added to `assets/evade/font/`: keep `inter-medium.ttf` and `inter-semibold.ttf`, add `inter-display-bold.ttf` (Inter Display Bold, optical size for large text). Optionally add `inter-regular.ttf` for long body text. All are OFL; bundle the licence file.

| Role | Face | Size (design px) | Line height | Tracking | Use |
|---|---|---|---|---|---|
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

### 3.11 Icon grid

- A 24-unit grid, a 20-unit live area, a 1.75-unit stroke (2 at ≤12 px), round caps and joins, and corner radius 2 on the grid. This is consistent with the existing nav icons.
- Sizes used: 12, 14, 16, 20, 24 (design px). Shipped as a mip chain at **24 / 48 / 96 / 192** px (add 192: a 24 px icon at GUI 6 needs 144 device px, and today it is magnified from 96).
- Better: ship one **MSDF atlas** (`textures/gui/icons_msdf.png`, 64 px cells, range 4) and draw icons through the shape shader in "msdf" mode, so they are perfectly crisp at any size from one texture. Generate it offline with msdfgen from the SVG sources (put the sources under `assets/evade/icons-src/*.svg`, excluded from the jar).
- New icons needed: one per module category plus about 40 module glyphs (fog, eye-off, tooltip, camera, blur, map pin, map, sun, droplet, sparkle, layers, clock, shield, sword, keyboard, mouse, crosshair, compass, gauge, palette, film, users, user-plus, message, ban, trash, rotate, mirror, layers, box, list, copy, folder, refresh, download, check, x, warning, info, chevrons, drag-handle, lock, eye, grid, align ×6, undo, redo, plus, search, filter, sort, star, hanger, emote, sparkles, trophy and controller).
- Colour: icons inherit the text role colour, and are accent (`red400`) only when the control is "on" or selected.

---

## 4. Rendering techniques ("8K / HDR feel")

### 4.1 The SDF shape pipeline (core of WP1)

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

### 4.2 Dithered smooth gradients ("10-bit feel")

- Use interleaved gradient noise `fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))))`, amplitude ±0.5 LSB, applied *after* blending is impossible in fixed-function, so apply it to the shape's own colour before output. That is sufficient for opaque and near-opaque shapes. For low-alpha large gradients (scrim, vignette), amplitude is ±1.0 LSB / alpha (clamped to 3 LSB).
- Replace `ctx.fillGradient`, `TitleArt.glow`, `TitleArt.vignette` and `TitleArt.rampH` with `UiShape` gradient modes. The vignette becomes a radial SDF gradient: no 4K texture, and no banding.
- Avoid stacking more than 2 translucent gradients over each other (each re-quantises).

### 4.3 Crisp text at any GUI scale

- Keep the per-scale font JSONs (they are correct). Extend them to `MAX_G = 8` for 8K at GUI scale 8, and generate them with a script (`tools/gen_fonts.py`, owned by WP1) instead of by hand.
- In *design-unit* screens where `menuPx` is not an integer (fit < 1), pick the font file for `ceil(menuPx)` and render it with matrix scale `menuPx / ceil(menuPx)` (slight minification looks sharper than magnification).
- Snap every text origin to device px (`Theme.snap`). Never translate text by sub-pixel springs. Animate the container and snap the text inside it.

### 4.4 Glass done tastefully

- The order per frame: world/panorama → `applyBlur` (once) → scrim → panels. EvadeMenu and the panels already rely on vanilla's `renderBackground` blur, so keep that and add only the tint, grain and rim.
- Fake "local frost" for the title side cards without a second blur: draw the panorama at 0.6 alpha, then the blur, so the cards get blurred content behind them. The title already blurs the whole panorama. Make the *centre* stack sit on a non-glass vignette so it reads as "in front".
- The specular rim is a top 1 dpx line, white at 10% fading to 0 over the left and right 20% (a light-catch). On hover it brightens to 16% and shifts its brightest point toward the cursor's x (the cursor-follow light).
- Contrast safety: glass panels are ≥ 0.78 opaque over a blurred backdrop, and all text on glass is tested against the worst case (a white sky); the minimum text role on glass is `n800`.

### 4.5 Emissive red ("HDR highlights")

- Bright accents read as *light* when they have (a) a near-white core, (b) a saturated mid and (c) an additive falloff into the dark. Apply this to: toggle-on knob halo, focus ring, CTA hover, progress-bar head, selected tab underline, logo and embers.
- Never clip: keep accent fills at red600 and reserve red300–red100 for the cores of tiny highlights (≤2 dpx). This is "specular" usage.
- The dark range carries the "HDR": base `n0 #040507`, not `#000`, keeps shadow detail (OLED theme excepted), and windows sit 4–6 L* above it, so that shadows are *visible*.

### 4.6 Hi-res assets

- Logo: ship the wordmark and mark as MSDF too (perfect at any size), or at least add 320/640 px raster levels.
- Splash/title textures: author at 2× the current size, with LINEAR sampling plus a mip chain.
- Wardrobe and emote previews: render the special-element texture at device resolution (`devicePx × logical size`), not at GUI px (check `WardrobePreview`).

### 4.7 Perspective and depth system

- **Planes (title screen):** P0 world/panorama (parallax 0.6% of the screen), P1 ambient embers/glows (1.0%), P2 side cards (1.4%), P3 centre stack and logo (2.0%, opposite sign for the logo, ±0.5% so it "floats"). Offsets come from the existing `TitleScene` spring (`offX/offY`).
- **Card tilt (hover, menus and wardrobe):** a max 1.2° pseudo-rotation built as `scale(1 + 0.012·h)` + `shear(x: 0.010·cy, y: 0.006·cx)`, where (cx, cy) is the cursor position within the card in −1..1 and `h` the hover spring. The specular highlight (a radial white @ 0.06, σ = 40% of the card) moves to the cursor. The shadow offset moves opposite (−2..2 px). Disable it in lists longer than 1 screen (cards grid only) and under Reduce Motion.
- **Light direction:** a constant vector L = (−0.17, −0.98) (≈100°). The rim highlight goes on the top edge; contact shadows offset +y. The inner shade of sunken controls goes on the top edge.
- **Press depth:** pressed controls translate +0.5 dpx, the shadow shrinks to the contact one, and the fill darkens 6% for 90 ms.
- **Modal depth:** while a modal is open, the window behind scales to 0.985 and dims 35%. This is a "push back" effect that reuses the WindowState scale.

---

## 5. Motion system

### 5.1 Tokens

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

### 5.2 Patterns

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

### 5.3 Reduced motion

`ClientSettings.animations` becomes three-state: **Full / Reduced / Off** (migrate `true` → Full and `false` → Off). Also respect the existing title "reduce motion" flag. Reduced means:
- no parallax, tilt, stagger, breathing, ember drift or shared-element flight;
- every transition becomes an opacity crossfade ≤ 120 ms;
- springs become critically damped at ω = 40;
- progress and loading stay animated (functional).

Off: everything snaps.

---

## 6. Components (gui/kit)

All components are immediate-mode helpers in the style of today's `EvadePanelScreen.button(...)`: draw plus register a `Hit`. They keep per-id state (springs) in a small `KitState` map owned by the screen. Every component supports **idle / hover / pressed / focused / disabled / (selected|on)**. Measurements are in design px.

### 6.1 Panels and cards
- **Window:** e1, r.lg, padding s6. Header 40 tall: back IconButton (24, ghost) · HEADLINE title · optional subtitle (SMALL, n700) on a second line · right-side actions · close IconButton (24, ghost). The divider below the header is a fade line (`white @ .06`, fading at both ends).
- **Card:** e2, r.md, padding s5. Hover → e3, plus the tilt (grid only), plus the rim brightens. Selected → `grad.accentSurface` plus a 2 dpx left **slanted** edge light (red500, 12° slant at the ends) instead of a full red outline.
- **Section:** a CAPS header in n700 with an optional count in n600, followed by a s3 gap and then content. Sections are separated by s8.

### 6.2 Buttons
| Variant | Idle | Hover | Pressed | Focus | Disabled |
|---|---|---|---|---|---|
| **Primary** (one per view) | `grad.cta`, rim white@.18, text white STRONG | `grad.ctaHover` + `glow.cta` | red700 flat, +0.5 dpx | ring 2 dpx red400 + glow.focus, offset 2 | n400 fill, n600 text |
| **Secondary** | e3 fill, border white@.08, text n950 | n300, rim .14 | n250, +0.5 dpx | ring | 40% opacity |
| **Ghost** | transparent, text n800 | n250 @ .6 fill, text n950 | n200 | ring | n600 text |
| **Danger** | ghost with danger text | fill danger@.14, text danger | fill danger@.22 | ring in danger | |
| **Icon** | ghost square 24/28, icon n800 | as ghost, icon n950 | | ring | |

Sizes: sm 20 tall (LABEL), md 24 (STRONG), lg 28 (STRONG), xl 36 (title CTAs, STRONG 11). Horizontal padding is height × 0.55. The icon and label gap is s3. A trailing chevron is slanted 12°, the Evade motif.

### 6.3 Toggle
36×18 (lg) / 28×14 (md). Off: sunken track n150 with an inner shade, a knob of n800 with a contact shadow. On: track `red600` with a 1 dpx red300 top rim, a white knob, and `glow.on`. Focus ring around the track. Disabled at 40%. *No red text label change*: the switch carries the state, and the row label stays n950.

### 6.4 Slider
Track 4 tall, sunken, r.pill. The fill is red600 → red500 gradient. The knob is 12 (14 on hover, 16 while dragging) white with a contact shadow and a 2 dpx red ring while dragging. While dragging a value bubble (e4, TINY tabular) appears above. Optional ticks for enums and integer ranges ≤ 10 steps (1 dpx n500). The value field on the right is an editable chip (click to type) in MONO_NUM, at a fixed 40 width so the column aligns.

### 6.5 Dropdown / select (replaces `‹ Hold ›` cyclers)
The trigger is a secondary button with the value plus a down chevron, min width 96. The menu is e4, r.md, with 4 padding; options are 22 tall with a check icon on the selected one, and the hover fill is n300. It opens downward with y −4→0 and opacity (dur.quick). Arrow keys and type-ahead work. Keep the scroll-wheel cycling on the trigger as a power-user path.

### 6.6 Segmented control
A pill container (sunken n150, r.pill). The selected segment is a raised e3 thumb that **glides** (spring.smooth) between segments. The selected text is n950 and the others are n700. A segmented control is never red. This fixes X4 (All/Enabled, Relevance/Downloads/Updated, Browse/Installed).

### 6.7 Tabs
Text tabs (STRONG, n700, selected n950) with an underline indicator: 2 dpx, red500, a slanted parallelogram 12° (motif), gliding with spring.smooth. Use them for Friends sub-pages, the Mod Browser type and Wardrobe categories (horizontally scrollable with edge fades and chevrons when they overflow; never wrap).

### 6.8 Sidebar / nav
Item 28 tall, icon 16 plus BODY label plus an optional count badge.
- Hover: n250 @ .7 fill.
- Selected: a gliding highlight (spring.smooth), `grad.accentSurface` fill, a 2 dpx slanted red500 edge on the left, the icon in red400 and the label n950. No outline.
- Section headers are CAPS n600, 1 tracking.
- The account footer is a compact profile chip (head, name, presence dot). Notifications show as a red **dot badge** only, not a red box.

### 6.9 Keybind chip
Min 44×18, r.xs, sunken n150, text TINY SemiBold n900, with key glyphs for modifiers (⌃ ⇧ ⌥). "None" is shown as a dashed n500 outline with an n600 "—", so empty slots recede. While listening: a pulsing red400 ring (1 Hz) and "Press a key…". On conflict: a warn outline plus a ⚠ icon, and a tooltip listing the conflicts.

### 6.10 Search
Height 24, sunken, r.sm, a search icon in n600, placeholder n600, text n950. Focused: a 1 dpx red400 border plus glow.focus (σ 2, 0.35). A clear "×" appears when there is text. An `Ctrl F` key-chip hint sits right-aligned inside the field (not floating text). Max width 360 in toolbars (no 1100 px fields). Typing anywhere focuses it (keep).

### 6.11 Tooltip (replaces vanilla tooltips on Evade screens)
e5, r.sm, padding 6×8, max width 220, BODY n950 with an optional SMALL n700 second paragraph and an optional key-chip line. No arrow. It is placed *above* the target by default (below if there is no room), never covering the target's own row/control (fixes X3). Delay 450 ms. For vanilla `Tooltip` objects on Evade screens, add a mixin that reroutes drawing to `kit.Tooltip`, or set them through kit only.

### 6.12 Toast / notification
- Size 260×44 (max 320), e4 glass (no blur in-game: alpha 0.94), r.md.
- Layout: a leading 20 icon in a 28 status-tinted circle (status colour @ .16 bg, icon in the status colour); title STRONG n950; body SMALL n800 (never red); an optional action chip on the right ("Join", "Undo").
- A progress hairline at the bottom in the status colour @ .6, inside the radius.
- Stacking: max 3 visible plus a "+2 more" chip. Identical title/body within 3 s merge with a ×N counter (fixes "Server rules ×3").
- Position: top-right, 8 from the edges, **below** any screen-close button zone (offset y by 36 when a screen has a header close in that corner). Hover pauses the timer.
- In-game it stays below the boss-bar and HUD dodge logic (keep `Hud.ToastDodge`). The vanilla recipe/advancement toasts optionally get the same skin (mixin into `ToastManager` drawing; this already exists as `ToastManagerMixin`).

### 6.13 Modal / dialog
e5, r.lg, max 440 wide, padding s7. Layout: HEADLINE, then body BODY n800, then actions right-aligned (Secondary then Primary, or Ghost then Danger for destructive). It sits on a scrim of n0 @ .6 plus the push-back of the parent (4.7). Esc closes and Enter confirms. Focus is trapped. Replaces `EvadeDialog`'s ad-hoc layout and every vanilla `ButtonWidget` footer.

### 6.14 Scrollbar
Overlay style: 4 wide (6 on hover), r.pill, thumb `white @ .18` (→ .32 hover/drag), no track until hovered (then `white @ .04`). Hidden when the content fits. It fades out 800 ms after scrolling stops. Edge fades: the top and bottom 16 px of a scrolling region fade content into the background (a gradient mask drawn as a shape over the content; cheap). Never red (fixes the Mod Browser's red bar).

### 6.15 List row
Height 32 (dense) / 40 (comfortable; a user option "Density"). Columns: a leading icon tile (24, r.xs, n250 bg, glyph n800 → red400 when on), then title STRONG, then on the same line a SMALL n700 description (ellipsized; the full text is in the tooltip), then trailing controls grouped tightly (gear IconButton then toggle, s3 apart). Hover: e3. The selected/on state is shown only by the toggle and the icon tint (no left bar, no outline: fixes X15). Rows in a group are separated by 2 px gaps, not borders.

### 6.16 Color picker
An e4 popover, 232 wide.
- The SV area is 200×120 r.sm with a 1 dpx inner border `white@.08` and a 14 px ring handle (white 2 dpx plus a dark 1 dpx outline) with the current colour inside.
- Hue and alpha are horizontal 200×10 r.pill strips with the same ring handles.
- Hex input in MONO_NUM. A Chroma toggle. Eyedropper "from screen" optional.
- Swatches: 12 theme swatches plus 8 recents (r.xs 14 squares, the selected one with a ring).
- The empty-recents state is shown as 8 dashed placeholders, not text. Drag on SV/hue shows a live preview chip in the trigger.

### 6.17 Progress
- Linear: 4 tall r.pill sunken track, `grad` red700→red500 fill, an emissive head (a 6 px additive glow at the leading edge). Indeterminate: a 30% wide segment sweeping with ease.standard over 1.2 s.
- Circular (benchmark, downloads): a 2 dpx ring SDF arc with a rounded cap.
- The label is tabular, with a percentage right-aligned.

### 6.18 Badges and tags
Pill 14 tall, TINY SemiBold, bg status @ .14, text in the status colour (or n800 on n250 for neutral). Counts in the sidebar are neutral; only "new"/"requests" counts use red400 on red900 @ .5.

### 6.19 Empty state
A centred 48 icon in n600 inside a 72 circle (n200), then TITLE n900, a SMALL n700 line, and an optional Secondary button. Use it in the Players dialog, Shader Packs (empty), Material List (done), Friends (no friends) and Gallery (none).

---

## 7. Per-screen redesigns

Sketches are in design px, not to scale. `[P]` is primary, `[S]` secondary, `[G]` ghost, `( )` toggle, `◆` icon.

### 7.1 Title screen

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

### 7.2 Loading / splash

```
                     ╱E  E V A D E          (mark draws in with a slanted wipe, word letters stagger 24 ms)
               ──────────────●━━━━━━━━━━━━     progress 280 w, emissive head
               Loading resources · 62%          SMALL n700, tabular
```
- Keep the current choreography (the best screen). Changes: dithered glows (no banding), a grid at 60% of the current alpha, a step label plus percentage, and the comet head as additive glow.
- Handoff to the title: the logo position animates (a shared element) from the splash centre to the title logo slot over dur.hero 600 ms while the title fades in behind it. No double-exposed red scrim (fixes 0001).

### 7.3 Evade Menu: mods list (default "List", dense)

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

### 7.4 Evade Menu: settings page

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

### 7.5 HUD editor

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

### 7.6 Wardrobe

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

### 7.7 Emote wheel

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

### 7.8 Mod browser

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

### 7.9 Setup wizard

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

### 7.10 Friends / party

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

### 7.11 Schematics browser and material list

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

### 7.12 Notifications / toasts
See 6.12:
```
┌──────────────────────────────────────────┐
│ (◉)  World invite                 [Join] │   ◉ = 28 circle, info-blue @ .16, icon
│      Dex invited you to "Island"         │
│▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁░░░░░░░░░░░░░░░░░░░░│   time hairline
└──────────────────────────────────────────┘
```

### 7.13 Smaller panels (same frame, no extra design needed)
Keybinds (category sections with icons, conflicts-first sort, "None" receding chips), Shader Packs (cards with a pack thumbnail if `shaders.png` exists, footer = kit buttons), Benchmark (DISPLAY tabular numbers, neutral colour, with a verdict badge: "Smooth" ok / "Playable" warn / "Struggling" danger), Players (kit search, a player list with heads, an empty state), Gallery (a top and bottom scrim gradient 0→.7 under the chrome, the chrome fades out after 2 s idle, and kit buttons).

---

## 8. Accessibility

- Contrast tokens are validated in section 3: primary 16:1, secondary 9:1, tertiary 5.7:1 and accent text 5.75:1 on e2; placeholder n600 is used only for placeholders and disabled text.
- Focus ring on *every* kit component (2 dpx red400 plus a 2 dpx offset plus glow.focus). Tab/Shift-Tab order follows reading order. Arrow keys work in lists, grids, segmented controls and tabs. Esc goes back one level.
- Colour is never alone: status icons, toggle knob position, checkmarks on selected cards, and the dashed "None".
- "UI Scale" multiplier option (90–130%) applied to design units, independent of the vanilla GUI scale.
- Reduce Motion (5.3), Reduce Transparency (glass → solid e1/e2) and High Contrast (borders white@.22, text n950 only, no glow) toggles in Client Settings.
- Minimum text 7 design px (≈ 14 device px at 2×).

---

## 9. Performance budgets

Measured with the existing `cost(t0)` timing pattern (title) and gametest perf (CPU per frame, 1080p, mid GPU; llvmpipe numbers are just for regression ratios):

| Surface | CPU (record + build) | GPU | Draw elements | Notes |
|---|---|---|---|---|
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

## 10. Implementation plan

Order: **Phase 0** (WP1-A, about 1–2 days, blocking) lands the API surface with working fallback implementations. Then **WP1-B, WP2, WP3 and WP4 run in parallel**. Each package owns the listed files exclusively. Anything not listed is not touched except through the public kit/tokens API. Shared files that need a one-line hook (e.g. `ClientSettings` options, mixins.json) are owned by WP1 and requested from it.

### Phase 0 / WP1-A: Foundation API (one builder, first)
- New: `util/Tokens.java` (all of section 3), `gui/kit/Kit.java` (state, hit registry, focus manager), `gui/kit/*` with the signatures for every component in section 6, implemented on top of the *current* `Theme` texture engine so they work immediately.
- `gui/Motion.java`: add bezier, the token constants and the 3-state reduced-motion query `Motion.level()`.
- `util/UiFont.java`: new roles (DISPLAY, HEADLINE, MONO_NUM via `drawTabular`), the minimum-size rule and the space fix.
- `util/Theme.java`: alias the old fields to Tokens (no behaviour change for unmigrated screens).
- `module/client/ClientSettings.java`: Animations Full/Reduced/Off, Density, UI Scale, Reduce Transparency, High Contrast.
- Deliverable: a gametest screen `KitGalleryScreen` (new, `gui/kit/KitGalleryScreen.java`) that renders every component in every state, with screenshots at GUI 1/2/3/4/6. This is the contract the other packages build against.

### WP1-B: Rendering core and global chrome (after Phase 0, parallel)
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

### WP2: Title, splash, loading (parallel)
Owns: `gui/EvadeTitleScreen.java`, `gui/title/**` (TitleButton, TitleArt, TitleBackground, TitleScene, FriendsStrip, RecentServers, ServerRow, TeaserFigure, WardrobeTeaser, WhatsNew, Intro), `gui/EvadeSplash.java`, `gui/SplashScene.java`, `util/Logo.java`, `assets/evade/textures/title/**`, `assets/evade/textures/splash/**`, `assets/evade/textures/gui/logo_*`.
Scope: 7.1 and 7.2, design-unit layout, the parallax planes, dithered glows through UiShape (or kit gradient helpers), and the splash→title shared logo.

### WP3: Evade hub (menu, browser, picker, wardrobe, emotes) (parallel)
Owns: `gui/EvadeMenu.java` (split into `gui/menu/MenuWindow.java`, `ModsPage.java`, `SettingsPage.java`, `ProfilesPage.java`, `FriendsPage.java` and `MenuSidebar.java`; all new files under `gui/menu/**` are WP3's), `gui/ColorPicker.java`, `gui/ModBrowserScreen.java`, `cosmetics/WardrobeScreen.java`, `cosmetics/WardrobePreview.java`, `cosmetics/EmoteWheelScreen.java`, `setting/Setting.java` (the optional `group`/`dependsOn` metadata only), and module icon mapping `gui/menu/ModuleIcons.java`.
Scope: 7.3, 7.4, 7.6, 7.7, 7.8, 7.10 and 6.16.

### WP4: Panels, dialogs, editors, replay (parallel)
Owns: `gui/EvadePanelScreen.java`, `gui/EvadeDialog.java`, `gui/SetupWizardScreen.java`, `gui/FirstRun.java`, `gui/SchematicBrowserScreen.java`, `gui/MaterialListScreen.java`, `gui/KeybindsScreen.java`, `gui/WaypointManagerScreen.java`, `gui/ShaderPackScreen.java`, `gui/PackFeaturesScreen.java`, `gui/BenchmarkResultScreen.java`, `gui/SafeStartScreen.java`, `gui/ServerPromptScreen.java`, `gui/PlayerCardScreen.java`, `gui/OpenToFriendsScreen.java`, `gui/QuickPlayScreen.java`, `gui/ItemPickerScreen.java`, `gui/ItemListRow.java`, `gui/CloudBackupScreen.java`, `gui/HypixelKeyScreen.java`, `gui/LauncherJoinScreen.java`, `gui/TextHotkeysScreen.java`, `gui/ScreenshotGalleryScreen.java`, `gui/CrosshairEditorScreen.java`, `gui/WorldMapScreen.java` (chrome only), `gui/HudEditorScreen.java`, and `replay/Replay*Screen.java`.
Scope: 7.5, 7.9, 7.11, 7.13 and 6.13. Remove every vanilla `ButtonWidget`/`TextFieldWidget` from these screens in favour of kit components (keep narration via the kit's `Narratable` adapter).

### Gametests
Each WP adds and updates its own screenshots in its own test class (WP2 → `EvadeClientGameTest` title section; WP3 → `CosmeticsTest` and a new `MenuV3Test`; WP4 → `TechQolTest` and `SocialV25Test` panels; WP1 → a new `KitTest`). Coordinate `EvadeClientGameTest.java` edits by section: WP2 owns the title/splash methods, and WP1 the rest.

### Suggested order inside each WP
1. Migrate the frame to kit (Window, header, buttons), using screenshots for parity.
2. Apply tokens (colour, radius, type).
3. Layout changes (the sketches).
4. Depth and motion polish.
5. Reduced-motion, high-contrast and GUI-scale sweep (1, 2, 3, 4, 6; 854×480, 1920×1080, 3840×2160, 480×854).

---

## 11. Definition of done (visual QA checklist)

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

## Sources
- SDF rounded rect AA and analytic shadow: [Bevy UI shader](https://www.github.com/bevyengine/bevy/blob/99d9cc1e49f3624296ce50bdff44864c274d1d6b/crates/bevy_ui/src/render/ui.wgsl), [anvilkit ui.wgsl](https://docs.rs/crate/anvilkit-render/0.1.0/source/src/shaders/ui.wgsl), [KDE Kirigami shadowedrectangle.frag](https://lxr.kde.org/source/frameworks/kirigami/src/scenegraph/shaders6/shadowedrectangle.frag), [grafo erf box shadow](https://docs.rs/crate/grafo/0.16.1/source/examples/box_shadow.rs), [Unity SDF UI fwidth pitfall](https://discussions.unity.com/t/unity-sdf-ui-toolkit-sdf-based-vector-ui-package/1584234), [LowDragMC SDF rect](https://low-drag-mc.github.io/LowDragMC-Doc/ldlib2/ui/textures/sdf-rect)
- Dithering and banding: [GLSL noise and radial gradient (IGN)](https://blog.frost.kiwi/GLSL-noise-and-radial-gradient/), [Meta: shader snippets for 2D dithering](https://developers.meta.com/vr/blog/tech-note-shader-snippets-for-efficient-2d-dithering/?locale=en_US), [Unity banding thread](https://discussions.unity.com/t/gradient-banding-issue-on-mobile/810994), [egui dithering issue](https://de.github.com/emilk/egui/issues/4493), [Blender 6-bit panel dithering](https://projects.blender.org/blender/blender/issues/93627)
- Motion: [Microsoft timing and easing](https://learn.microsoft.com/en-us/windows/uwp/design/motion/timing-and-easing), [Microsoft spring animations](https://learn.microsoft.com/en-us/WINDOWS/APPS/develop/composition/spring-animations), [Easing, springs and timing](https://mantlr.com/blog/easing-springs-timing-ui-motion), [To spring or not to spring](https://lobehub.com/skills/raphaelsalaja-userinterface-wiki-to-spring-or-not-to-spring)
- Glass and accessibility: [NN/g glassmorphism](https://www.nngroup.com/articles/glassmorphism/), [Axess Lab: glassmorphism and accessibility](https://axesslab.com/?p=5111), [Accessible frosted glass](https://lifa-su.github.io/blog/ai-css-glassmorphism-accessible-design.html)
- 1.21.x blur once per frame: [Blur+ changelog](https://modrinth.com/mod/blur-plus/version/5.3.2+1.21.11-neoforge)

---
## OWNER'S SCORING BAR (binding for every review)
A 10/10 means the reviewer can find **no flaw of any kind**, meaningful or not: no nitpicks, no "minor"
issues, no 1 px misalignment, no slightly-off spacing, no faint banding, no inconsistent wording. Any flaw
at all, however small, means the area is below 10, and the review must list it with the exact fix.
