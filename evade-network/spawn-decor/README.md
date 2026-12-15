# Evade Network spawn decor (Dec 14 2026)

Decor-only patches for the Hub, the HCF spawn, the KitPvP/Practice island and the Agora fight map,
built on the live FAWE saves taken after the 1.49.7 boot (`/mnt/project-files/live-*.schem`).
No claims, pads, portals, NPC spots, spawn points or holograms were moved. Every entity in the saves
(NPCs, displays, interactions) has a 3-block clear zone, and the Collector spot (-39.5, 85, 35.5) is untouched.

## Paste (server thread)

Each patch holds only the changed blocks; everything else is `structure_void`, so it never overwrites anything else.
The patch's minimum corner is stored in the file, so `-o` lands it exactly:

```
//world <world>
//schem load <file>
//paste -o -m !structure_void
```

If `-o` misbehaves: teleport to the min corner below (feet at that exact block) and `//paste -m !structure_void`.
Take a `//schem save` backup of each area first (the live saves already are one).

| Spawn | World | File | Min corner (x, y, z) | Size | Blocks changed |
|---|---|---|---|---|---|
| Hub | lobby | patches/hub-decor-patch.schem | -10, 74, -53 | 118 x 97 x 115 | 486 |
| HCF spawn | world | patches/hcf-decor-patch.schem | -115, 64, -115 | 231 x 86 x 231 | 5,740 |
| KitPvP / Practice island | kitpvp | patches/kitpvp-decor-patch.schem | -79, 141, -80 | 160 x 74 x 159 | 3,873 |
| Agora (under the island) | kitpvp | patches/agora-decor-patch.schem | -60, 34, -35 | 120 x 52 x 188 | 553 |

The Agora patch stops at y 99, so it never touches the island above it.
Wall banners carry their red/black Evade patterns in the patch's block entities.

## What changed

- **Rule fixes:** grass, moss, green wool/concrete and ferns in or on paving replaced (paving gaps filled with the
  neighbouring paving; planter beds and tree beds turned to podzol and planted with red/white flowers; low green
  hedges turned to pink cherry hedges; mossy bricks de-mossed; green awnings red). Hub podium checkerboard and the
  Hub's red nether brick / blackstone floor strip replaced. HCF spawn: 10 blackstone floor blocks, 9 checker blocks.
  2 glowing end-rod tips on the tops of Hub spires became lightning rods (same shape, no light on a roof).
- **Lamp posts** on solid paving only (never roofs or decks): stone-brick wall base, fence post, lantern,
  every other one with an arm and a hanging lantern over the path. Spaced 11+ blocks apart across the whole area.
- **Evade wall banners** (red with black, black with red) on building walls facing paving, 10+ blocks apart.
- **Cherry planters**: REMOVED (v2, Dec 14 22:35 UTC) to keep the HCF plaza uncluttered. Old v1 patches are in patches/v1-old/ (do not paste).
- **Flower beds**: red/white flowers and rose bushes beside paths.

| | Lamp posts | Banners | Cherry planters | Flowers |
|---|---|---|---|---|
| Hub | 4 | 7 | 0 | 74 |
| HCF | 102 | 64 | 0 | 2,315 |
| KitPvP / Practice | 27 | 12 | 0 | 987 |
| Agora | 46 | 15 | 0 | 106 |

Exact positions of every post, banner and planter are in `reports/<spawn>-report.json`.

## Checks

- Block scan of (live save + patch) for each spawn: 0 green blocks in or on paving, 0 blackstone/red nether brick floors,
  0 checkerboards, 0 bedrock on the surface, 0 lamps on roofs. Scan maps in `reports/*-scan-after.png`.
- Patch re-applied onto the live save in code equals the decorated copy block for block.
- Previews in `previews/` are rendered with the real 1.21.11 block textures and downscaled with Lanczos, so they stay sharp.

## Tools (regenerate after any spawn change)

`tools/decorate.py <live.schem> <theme> <out> --origin X Y Z [--keep x,y,z;...] [--ymax N]`, `tools/scan.py`, `tools/render.py`.
Needs `pip install nbtlib numpy pillow` and the 1.21.11 client jar's textures (see render.py `--assets`).

## Posts fix (Dec 15, after John's screenshot of posts in the middle of the HCF road)
Patches in `patches/posts-fix/`. Each one REMOVES every round-1 lamp post (the blocks go back to the paving that was
there before) and ADDS new posts only on road and plaza EDGES: on the paving cell right against a curb, wall,
building or flower bed, on straight edges only (never at corners, openings, entrances or stairs), at ground level
only (never on roofs, tower tops or boulders). The arm reaches 1 block over the road edge. The middle of every
road and plaza is left clear. The main HCF roads already have the plugin's curb lamps, so they get none.
Spacing (v2 of this fix, John 02:57 UTC): evenly spaced every 7 blocks along each edge, centred on the edge, with the matching post straight across the road where that side has an edge too.
New post: stone brick wall base, 3 wooden fence posts, lantern on top, and an arm with a hanging lantern.

| Patch | World | //paste -o min corner | Changed | Old posts removed | New edge posts |
|---|---|---|---|---|---|
| hcf-posts-fix-patch.schem | world | -111, 65, -103 | 761 | 102 | 28 |
| kitpvp-posts-fix-patch.schem | kitpvp | -41, 151, -33 | 241 | 27 | 13 |
| hub-posts-fix-patch.schem | lobby | 47, 82, -15 | 22 | 4 | 0 |
| agora-posts-fix-patch.schem | kitpvp | -58, 38, -35 | 253 | 46 | 0 (fight map left open) |

Paste the same way: back up, then `//world <w>`, `//schem load posts-fix/<file>`, `//paste -o -m !structure_void`.
Built from the v2 state (live save + v2 patch). Check after the paste that no new KitPvP post stands in front of
the 1.50.0 Duels board, which is code-placed and isn't in the saves. If one does, break that one post.
Previews: `previews/posts-fix/` (red X = removed, gold = new). The rule scan is clean on all 4.

### Path patterns (Dec 15, John: "every so often blocks in a pattern")
`patches/posts-fix/hcf-path-patterns-patch.schem` (world). On the 4 main HCF roads, every 8 blocks there's a flush
3-row band across the road: polished andesite frame rows, a smooth stone core row and a chiseled stone brick centre.
The band uses spawn-palette blocks only. Slabs stay bottom slabs, so nothing changes height. There are no green blocks
and no checkerboard, and the scan is clean. 12 bands. Paste it AFTER hcf-posts-fix-patch.schem, the same way.
Min corner for //paste -o: -108, 64, -108 (547 blocks). Preview: previews/posts-fix/hcf-path-patterns.png.
