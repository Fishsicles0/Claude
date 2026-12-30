# Evade GUI kit (GUI 3.0 "Obsidian")

The shared component kit every Evade screen builds on. Spec: `DESIGN.md` ("Obsidian"), sections 3–6.
See every component in every state: chat `.kitgallery` (`KitGalleryScreen`).

## Layers

| Layer | Class | What it does |
|---|---|---|
| Shape primitive | `render/ui/UiShape` | One quad per shape, drawn per pixel by `evade:core/ui_shape` (SDF rounded rect with per-corner radii, 1-device-px borders, linear / radial / mirrored gradients, specular top rim, inner shade, grain, Gaussian shadows with knockout, additive glows, ring arcs). Every pixel is dithered (±0.5 LSB). Shapes batch: all shapes between two text runs are one draw call. |
| Fallback | `util/Theme` (texture shapes) | Used automatically when `UiShape.available()` is false: Classic theme, shader failed to compile, the HUD (`UiShape.legacyScope`), or `UiShape.forceFallback(true)` (tests). `Theme.round / stroke / hairline / disc / pill / shadow / fadeLine / knobShadow / toggle` route through `UiShape` by themselves, so unmigrated screens already get exact corners and Gaussian shadows. |
| Tokens | `util/Tokens` | Neutral ramp `N0..N950` (Obsidian / Midnight / OLED / Clean Light / Classic; `Tokens.light` is true on paper), `LINE` (hairlines: white on dark, ink on paper; never write 0xFFFFFFFF for one), accent ramp `A50..A950` (`A400` = accent text, `A600` = brand core), status `OK WARN DANGER INFO`, rarity, elevations `E1..E5, SUNKEN`, radii `R_XS..R_XL`, spacing `S0..S12`, heights `H_SM..H_XL`, `ROW_DENSE/COMFY`, user options (`reduceTransparency`, `highContrast`, `comfortable`, `uiScale`). `Tokens.refresh()` is called by the kit every frame (no-op when nothing changed). |
| Motion | `gui/Motion` | `DUR_*`, `standard(t)` / `exit(t)` / `Bezier`, springs `SNAPPY SMOOTH PLAYFUL`, `level()` (Full / Reduced / Off, from Client Settings › Animations plus the title's Reduce Motion), `decorative()`, `duration(ms)`, `spring(s, target, token, dt)`. |
| Type | `util/UiFont` | Roles `DISPLAY HEADLINE TITLE STRONG BODY LABEL SMALL TINY CAPS CAPS_SM`, `centredY(role, centreY, smooth)` (optical cap-height centring), `drawTabular / tabularWidth` (tabular digits). Fonts per role per GUI scale 1–8 (`scripts/build-ui-fonts.py`). |
| Paint | `gui/kit/Paint` | Shader-or-fallback drawing: `rect pill circle ring vgradient hgradient radial fadeLine surface sunken focusRing glow slant dashed scrim beginTilt/endTilt`. |
| Evade Glass | `render/ui/Glass`, `gui/kit/GlassStyle` | The glass material (see below): backdrop capture, levels Full / Lite / Off, the contrast rule. |
| Kit | `gui/kit/Kit` | Per-screen state: hits, focus, springs, text fields, popovers, tooltips, glow budget. |

## Evade Glass

A thick glass slab, drawn by the `ui_shape_glass_N` pipelines (the same SDF shader with two backdrop samplers).

- **Look.** A circular bevel across the lip (`GlassStyle.lip`) bends the backdrop along the SDF normal, strongest
  at the rim, with a faint red/blue split there. The middle shows the frosted backdrop (more saturated) under a tint
  whose luminance is capped so secondary text (n800) keeps 5.5:1 even over a white sky (tinted by default); over a
  bright backdrop the tint turns to a cooler, lighter smoked glass (#2A2E37 with a faint haze and a brighter rim).
  The lip reads the pre-blurred half-resolution backdrop (never a sharp source), brightened like a lens edge, and
  its dispersion fades out over high-contrast detail, so lines crossing the rim bend without printing notches. A specular band follows
  the key light (top left) and leans toward the cursor; the far rim catches some light, an inner shadow gives the
  slab thickness, and the lip glows faintly. Dithered like every shape.
- **Backdrop.** `mixin/GuiRendererGlassMixin` splits the GUI render pass right before the first draw that uses a
  glass slot's pipeline; `Glass.capture` blurs the framebuffer as it is at that point (dual Kawase: 1/2 for the
  refracted lip, 1/16 back up to 1/4 for the frost, six tiny passes, no readback) and the pass resumes. It never
  calls `applyBlur`, and frames without Full glass do nothing. The backdrop is captured **once per frame**: the
  first Full slot recorded owns it (slot 0 for glass on the scene, slot 1 for `SHEET` glass over a non-glass
  screen), and glass of the other slot that frame draws as Lite (a dialog over the glass menu is tinted over it).
  A slab is drawn before its own shadows, so it never refracts its shadow into its rim.
- **Levels** (Client Settings › Evade Glass): **Full** (refraction, dispersion, frost, adaptive tint, specular, morph),
  **Lite** (the tint over what is already drawn, which the menu blur has frosted, with the same lip lighting and
  morph; no backdrop reads; dense enough for 4.5:1 over white), **Off** (the solid surfaces). **Auto** (default):
  Full on a real GPU, Lite on a software renderer. Reduce Transparency, High Contrast, the Classic theme and the HUD
  always win (Off); an Iris shader pack or a glass shader that fails drops Full to Lite. Animations Reduced / Off
  turn the morph stretch off. At most `Paint.MAX_FULL_GLASS` (12) Full glass shapes a frame; the rest draw as Lite.

| Call | Notes |
|---|---|
| `Surface.glass(k, x, y, w, h, radius, GlassStyle)` → `Glass.Mode` | hover-lit glass surface; keep content inside `Surface.glassInset(style, w, h)` (past the lip + 4) |
| `Paint.glass(k, x1, y1, x2, y2, r, style, lift)` / `Paint.glass(ctx, …, lift, mx, my, mdx, mdy)` | the drawing call: drop shadows + slab; `(mdx, mdy)` morphs it with a shifted copy; Off draws `style.solid()` |
| `Paint.glassSector(ctx, cx, cy, rIn, rOut, deg, span, corner, style, tint, lift, mx, my)` | a rounded annular-sector slab (emote wheel wedges); false with glass off |
| `Paint.droplet(k, x1, y1, x2, y2, r, mdx, mdy, lift)` | a `CHIP` selection droplet (Segmented thumb, Sidebar highlight); false with glass off |
| `Glass.text(argb)` | lifts a text colour to the glass text floor (n800) while glass is on |

Styles: `WINDOW` (edge only: narrow lip, near-solid content), `CARD` (title side cards, wardrobe stage, emote
wedges), `DOCK` (HUD-editor dock, secondary title CTA), `SHEET` (dialog shells, menu toasts, emote hub: slot 1),
`CHIP` (small glass on other surfaces: always Lite, so it never punches a hole through the surface under it).

Rules: **glass never changes a silhouette** (the material only works inside the shape; `GlassTest` checks the
alpha mask of a card, a pill and an emote wedge against the solid render, IoU ≥ 0.995). Glass only on hero surfaces (never on lists, rows or the HUD); a glass shape never sits on another slot-0
glass shape (nest with `CHIP` or plain shapes); text never on the lip; body copy longer than one line on glass gets
a faint `n0@.25` plate.

Shape-level API (`UiShape.Shape`): `.glass(slot, lip, refraction, specular, innerShadow, glow, maxLum)`,
`.cursor(x, y, amount)`, `.morph(dx, dy, k)` (SDF smooth union with a shifted copy: fills, shadows, glows),
`.sector(cx, cy, rIn, rOut, deg, span, corner)`, `.sheen(x, y, sigma, amount)` (the cursor key light on a fill).

## Signature motion

- **Liquid indicators.** With glass on and Animations Full, the Segmented thumb, the Tabs underline, the Sidebar
  highlight and the Toggle knob glide with their leading edge on `Motion.SNAPPY` and their trailing edge on a slower
  spring (`Toggle.TRAIL`). Both ends are live drops, smooth-unioned in one draw over `Paint.MORPH_K` (10) plus the
  gap between them, and they thin slightly while apart, so the joint necks and the drop snaps round on landing.
- **Cursor key light.** Every e1–e3 `Paint.surface` drawn during a kit frame has its rim peak at the cursor x and
  brighten as the cursor nears (0.06 → 0.16); on Full glass a faint white sheen follows the cursor across the fill.
- **Focus ring.** Two-tone: the ring in `Tokens.FOCUS_RING` 2 dpx outside the control. The accent means
  "on", "the main action" or "focused", and nothing else.
- **Toggle.** The off track is n400 with a light 1 dpx inner border (3:1 against the row) and an "O" glyph; on shows
  a "|" glyph. State is never colour-only.

## Using the kit in a screen

```java
public final class MyScreen extends Screen {
    private final Kit kit = new Kit();

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        kit.begin(ctx, mx, my);                 // refreshes tokens, resolves hover from the last frame
        Surface.window(kit, x1, y1, x2, y2);
        int right = Surface.header(kit, "win", x1, y1, x2, "Shader Packs", "2 packs", this::back, this::close);
        Button.draw(kit, "apply", x, y, 0, Button.Size.MD, Button.Variant.PRIMARY, "Apply", null, true, this::apply);
        Toggle.draw(kit, "fog", x, y, true, fogOn, true, () -> fogOn = !fogOn);
        kit.end();                              // popovers, dropdown menus and the tooltip draw last, on top
    }

    // Forward input; each returns true when the kit used it.
    @Override public boolean mouseClicked(Click c, boolean d) { return kit.mouseClicked(c.x(), c.y(), c.button()) || super.mouseClicked(c, d); }
    @Override public boolean mouseReleased(Click c) { return kit.mouseReleased(c.x(), c.y(), c.button()) || super.mouseReleased(c); }
    @Override public boolean mouseDragged(Click c, double dx, double dy) { return kit.mouseDragged(c.x(), c.y(), c.button()) || super.mouseDragged(c, dx, dy); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return kit.mouseScrolled(x, y, v) || super.mouseScrolled(x, y, h, v); }
    @Override public boolean keyPressed(KeyInput i) { return kit.keyPressed(i.key(), i.modifiers()) || super.keyPressed(i); }
    @Override public boolean charTyped(CharInput i) { return kit.charTyped(i.codepoint()) || super.charTyped(i); }
}
```

Rules:
- **Ids** are any strings unique on the screen; components derive sub-ids (`id + "#h"` …). Use stable ids (a module's name, not a list index that changes when filtering).
- **Coordinates** are GUI px (design px). If you scale your layout (design units), pass the *transformed* mouse position to `begin` and to the input methods (see `KitGalleryScreen.dx/dy`).
- **Group fade**: set `Theme.fade` around a group as before; every kit draw honours it once.
- **Hit order**: later hits are on top. Popovers register in `end()`, so they cover the page. A modal registers a `barrier` (its scrim) and Tab focus is trapped above the last `…#scrim` barrier.
- **Pinned states** (screenshots): `kit.force(Kit.HOVER | Kit.FOCUSED)` applies to the next component only.
- **Glow budget**: at most `Tokens.MAX_GLOWS` (6) glows a frame; `Paint.glow` / `kit.glow()` return silently when spent, or when High Contrast / Reduce Transparency is on. Never in the HUD.
- **One accent, four uses.** Switched-on toggles, sliders, the primary button and focus. Selection, hover and decoration are neutral.
- **Dark scenes.** The main menu and pause menu sit on the game's picture, so they set `Tokens.scene` and stay dark in every theme.
- **HUD**: don't use the kit in the HUD. `Hud.render` runs inside `UiShape.legacyScope`, so `Theme` stays on its texture path there.

## Components (all in `gui/kit`)

Every component supports idle / hover / pressed / keyboard focus ring / disabled (and selected/on where it applies).

| Component | Call | Notes |
|---|---|---|
| Window | `Surface.window(k, x1, y1, x2, y2)` | e1 glass, r12, grain |
| Window header | `Surface.header(k, id, x1, y1, x2, title, subtitle, onBack, onClose)` → x for right-side actions | 40 tall, HEADLINE or TITLE+subtitle, fading divider |
| Card | `Surface.card(k, id, x1, y1, x2, y2, selected, tilt, onClick)` … `Surface.endCard(k)` | hover → e3, rim follows the cursor, selected = a neutral lift |
| Section header | `Surface.section(k, title, count, x, y)` → y below | sentence case, n700, semibold |
| Button | `Button.draw(k, id, x, y, w, Size, Variant, label, icon, [chevron,] enabled, onClick)` → width | `Variant.PRIMARY/SECONDARY/GHOST/DANGER`, `Size.SM/MD/LG/XL` (20/24/28/36); `Button.width(...)` |
| Icon button | `Button.icon(k, id, x, y, size, icon, tooltip, enabled, onClick)` | ghost square 24/28 |
| Toggle | `Toggle.draw(k, id, x, y, large, on, enabled, onToggle)` | 36×18 / 28×14, knob spring (liquid stretch), halo glow, O / \| glyphs |
| Slider | `Slider.draw(k, id, x, y, w, value, min, max, step, valueText, enabled, onChange)` | accent fill; drag, arrows/Home/End, ticks ≤10 steps, value bubble, tabular value column (40) |
| Dropdown | `Dropdown.draw(k, id, x, y, w, options, selected, enabled, onPick)` | replaces `‹ Hold ›` cyclers; keyboard + type-ahead; wheel cycles the closed trigger |
| Segmented | `Segmented.draw(k, id, x, y, options, selected, enabled, onPick)` → width | gliding thumb, never red |
| Tabs | `Tabs.draw(k, id, x, y, maxW, tabs, selected, onPick)` → width | gliding neutral underline; wider than `maxW`: chevrons at both ends, scrolls by whole tabs |
| Sidebar | `Sidebar.highlight(k, group, x, w)` then `Sidebar.item(k, group, id, x, y, w, icon, label, count, selected, dot, onClick)`; `Sidebar.header(k, text, x, y)` | gliding neutral highlight, dot badge |
| Key chip | `KeyChip.draw(k, id, x, y, Mode, text, tooltip, onClick)` → width | `BOUND / NONE` (dashed) `/ LISTENING` (pulse) `/ CONFLICT` (warn); `KeyChip.label("Ctrl+F")` → "⌃F" |
| Search / text field | `SearchField.draw(k, id, x, y, w, placeholder, hintChip, icon)` → text | `SearchField.text(k, id)`, `SearchField.set(k, id, s)`; caret, Ctrl+word moves, paste, clear ×; max 360 wide in toolbars |
| Tooltip | `k.tooltip(id, text, sub, x1, y1, x2, y2)` (while hovered) | above the target, never over it; 450 ms delay; vanilla text tooltips on Evade screens are rerouted here automatically |
| Toast | `Notifications.push(title, body, Level, lifeMs)` | `Level.INFO/SUCCESS/WARN/ERROR`; dedupe ×N within 3 s, max 3 + "+N more", hover pauses; `Notifications.preview(...)` draws one statically |
| Dialog | `Dialog.draw(k, id, title, body, List<Dialog.Action>, openedAt)`; `Dialog.pushBack(k, id, open)` | draw last; Esc = first action, Enter = last; scrim barrier + focus trap |
| Scrollbar | `Scrollbar.draw(k, id, rightX, y1, y2, scroll, max, onScroll)`; `Scrollbar.edgeFades(k, x1, y1, x2, y2, bg, top, bottom)` | overlay, auto-hides 800 ms after scrolling |
| List row | `ListRow.draw(k, id, x, y, w, icon, title, desc, Boolean on, onToggle, onGear, onClick)`; `ListRow.height()` | 32/40 by Density; no red bar/outline (toggle + icon tint carry "on") |
| Colour picker | `ColorPicker.swatch(k, id, x, y, w, h, argb, onChange)` (opens the popover) or `ColorPicker.popover(...)` inline | SV, hue, alpha, hex, 12 swatches, 8 recents |
| Progress | `Progress.linear(k, x, y, w, value or NaN, label)`, `Progress.circle(k, cx, cy, r, value or NaN)` | emissive head, indeterminate sweep, tabular % |
| Ping | `PingBars.draw(ctx, x, mid, state, ping)` | five live bars; light runs along them while pinging (main menu, pause menu, server list) |
| Badge | `Badge.draw(k, x, y, text, Tone)` → width | `NEUTRAL ACCENT OK WARN DANGER INFO` |
| Empty state | `EmptyState.draw(k, id, cx, y, icon, title, line, button, onButton)` → height | |

Icons (`util/Icons`, `textures/gui/nav`, 24/48/96/192): all, controls, server, misc, hud, visuals, edit, profiles,
friends, settings, settings_sm, search, close, reset, chevron_l, chevron_r, camera, check, warn, info, error, plus,
and the older keyboard, map, mods, schematic, star, wardrobe, waypoint. New glyphs go in `scripts/draw-nav-icons.py`.

## Central behaviour (no screen changes needed)

- `Theme`'s shape methods draw through the shader (exact corners at GUI 1–8, Gaussian shadows, 1-device-px hairlines).
- Modern theme neutrals are the Obsidian ramp; accent text (`Theme.RED_BRIGHT`) is red 400 `#FF5566`.
- Vanilla `ButtonWidget`s on Evade screens are painted as kit Secondary buttons in the smooth font; other vanilla
  pressable widgets get the kit background (`mixin/ButtonWidgetKitMixin`, `PressableWidgetKitMixin`).
- Vanilla text tooltips on Evade screens are kit tooltips (`mixin/TooltipKitMixin`).
- `DrawContext.fillGradient` on Evade screens is dithered (`mixin/GradientKitMixin`).
- Toasts are kit toasts (smooth font, status icon, dedupe).
- Fonts: explicit space advance (≥3 device px) in every role, so words never run together at GUI scale 1; Inter
  Display Bold for DISPLAY / HEADLINE.

## Second pass (legibility, red budget, toasts, HUD, Classic)

- **Legibility floor.** `UiFont.draw` never minifies a glyph atlas: inside any scaled group (design units, the HUD
  scale, a fit) it rasterises at `floor(device px per GUI px)` and snaps the text origin to a device pixel after the
  transform. Design-unit screens: `UiFont.compact(devicePerDesign)` (below `UiFont.COMPACT_FIT` = 1.5) says when to
  switch to a Compact layout, and `UiFont.floorRole(role, devicePx)` gives the role that meets the cap-height floor
  (9 device px for SMALL/LABEL, 11 for BODY/STRONG). `GuiKitTest` probes "Hold Il1| tlf" for dropped stems.
- **Red budget.** Slider fills are neutral (n800 → n900); red is only the knob ring while hovered, dragged or
  focused. `GuiKitTest` fails any checked view with more than 8% red pixels. Primary (red) buttons are for commit
  verbs only; Done / Close / Got it are Secondary.
- **Selected edge light.** `Paint.edgeLight(ctx, x, y1, y2, color)`: a short (≤22 px) slanted bar centred on the
  item, so it never leans out of tall cards. Cards and the sidebar use it.
- **Tabs overflow.** An overflowing row shows chevrons at both ends and only scrolls to whole tabs (no cut-off stub).
- **Toasts.** n300 at 97%, ≤280 wide, a safe lane (below `Notifications.screenTopInset` + 8 when a screen sets it,
  otherwise the bottom-right corner), and a proximity fade (within 24 px of the cursor: 25% and paused).
- **Obsidian HUD.** Background Style "Obsidian" (n100 at 62%, r4, light shadow, no border) and Smooth Font are the
  defaults for new widgets; saved configs keep their style. The module list draws one plate, neutral names, a slanted
  accent tick and a soft 1 device px shadow. Texture path only.
- **Classic.** A real vanilla container skin: #C6C6C6 chrome, dark text, #8B8B8B slots, grey borders drawn as the
  vanilla bevel, square corners and the pixel font everywhere (`UiFont` forces it). The HUD stays dark.

## Not done here (for WP2–WP4)

Screen layouts (design units, per-screen redesigns), the MSDF icon atlas, `TitleArt` glows / vignette through
`UiShape` (WP2), the Classic vanilla-bevel skin, a Narratable adapter for kit components, and click handling for toast
action chips.
