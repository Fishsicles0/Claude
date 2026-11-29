# Evade GUI 3.0 ("Obsidian"): status and working docs

**Shipped:** Evade 3.0.0 / Launcher 2.8.0 (29 Nov 2026), after review round 3.

## Files
| File | What it is |
|---|---|
| `DESIGN.md` | The design spec: tokens, kit, per-screen designs and performance budgets. It ends with the owner's scoring bar. |
| `CRITIQUE.md` | Review 1 (overall about 6.6/10), including the "Glass and signature effects" research. |
| `CRITIQUE2.md` | Review 2 (overall about 7.8/10), with a fix list for every area. |
| `COSMETICS-BUILD-RULES.md` | Rules for anyone building cosmetics. |
| `shots/` | Key screenshots: before/after for the title and menu, plus the 3.0 menu, settings, wardrobe, mod browser, glass emote wheel, launcher, and the cape fix. |

## Owner's bar
A 10/10 means a fresh reviewer finds no flaw of any kind, however small: no 1 px misalignment, no uneven spacing,
no faint banding and no inconsistent wording. The owner wants every area at 10, and a client release after each
round so progress can be seen in game.

## Scores so far
| Area | Review 1 | Review 2 | After round 3 |
|---|---|---|---|
| Title + loading screen | 7.0 | 8.5 | not re-scored |
| Mods list | 7.0 | 8.5 | not re-scored |
| Launcher | 7.0 | 8.5 | not re-scored |
| Settings | 7.0 | 8.0 | not re-scored |
| Emote wheel | 5.0 | 8.0 | not re-scored |
| Mod browser | 6.0 | 8.0 | not re-scored |
| Wardrobe | 6.5 | 7.5 | not re-scored |
| Colour picker | 6.5 | 7.5 | not re-scored |
| Panels and dialogs | 6.5 | 7.5 | not re-scored |
| Evade Glass | – | 7.5 | not re-scored |
| HUD editor | 5.5 | 6.5 | not re-scored |
| In-game HUD | – | 6.5 | not re-scored |

## Next step
Run review 3: a fresh critic scores every area against the zero-flaw bar, using screenshots from the 3.0.0 build.
Then builders fix each area's list, then release 3.0.x, and repeat.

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
