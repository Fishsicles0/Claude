#!/usr/bin/env python3
"""Draws the small isometric block scenes behind the home page's feature panels (site/assets/iso-*.svg).
Plain voxel cubes in Evade's own palette: no game textures. Run it again after changing a scene."""
import pathlib

OUT = pathlib.Path(__file__).resolve().parent.parent / "site" / "assets"
S = 34                      # cube edge in px (half-width of the top rhombus)
H = S * 0.58                # rhombus half-height

# name -> (top, left, right)
MAT = {
    "grass": ("#4f7a3c", "#3a2a1f", "#2c2018"),
    "dirt":  ("#5a4030", "#3a2a1f", "#2c2018"),
    "stone": ("#4a4a55", "#33333c", "#26262d"),
    "dark":  ("#2a2a31", "#1c1c22", "#151519"),
    "water": ("#2a5d8f", "#1f4569", "#18344f"),
    "wood":  ("#6b4a2e", "#4d3420", "#3a2718"),
    "leaf":  ("#3f7a3a", "#2e5c2b", "#234621"),
    "red":   ("#ff3b4c", "#c4182a", "#8e0f1d"),
    "glass": ("#9fd8ff", "#6fb2e0", "#4f8cba"),
    "sand":  ("#c9b27a", "#a08a58", "#7d6b43"),
}


def cube(x, y, z, m, ox, oy):
    t, l, r = MAT[m]
    cx = ox + (x - y) * S
    cy = oy + (x + y) * H - z * S * 1.15
    top = f"{cx},{cy - H} {cx + S},{cy} {cx},{cy + H} {cx - S},{cy}"
    left = f"{cx - S},{cy} {cx},{cy + H} {cx},{cy + H + S * 1.15} {cx - S},{cy + S * 1.15}"
    right = f"{cx + S},{cy} {cx},{cy + H} {cx},{cy + H + S * 1.15} {cx + S},{cy + S * 1.15}"
    op = ' fill-opacity=".85"' if m in ("water", "glass") else ""
    glow = ' filter="url(#g)"' if m == "red" else ""
    return (f'<g{glow}><polygon points="{left}" fill="{l}"{op}/><polygon points="{right}" fill="{r}"{op}/>'
            f'<polygon points="{top}" fill="{t}"{op}/><polyline points="{cx - S},{cy} {cx},{cy + H} {cx + S},{cy}" '
            f'fill="none" stroke="#fff" stroke-opacity=".06"/></g>')


def scene(blocks, w=560, h=540, ox=280, oy=250):
    # painter's order: back to front, bottom to top
    blocks = sorted(blocks, key=lambda b: (b[0] + b[1], b[2]))
    body = "".join(cube(x, y, z, m, ox, oy) for x, y, z, m in blocks)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{w}" height="{h}" aria-hidden="true">'
            '<defs><filter id="g" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="6" '
            'result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter></defs>'
            f'{body}</svg>\n')


def island(n, top="grass", skip=()):
    out = []
    for x in range(n):
        for y in range(n):
            if (x, y) in skip:
                continue
            out.append((x, y, 0, "dirt" if top == "grass" else top))
            out.append((x, y, 1, top))
    return out


def tree(x, y, z=2):
    t = [(x, y, z + i, "wood") for i in range(2)]
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            t.append((x + dx, y + dy, z + 2, "leaf"))
    t.append((x, y, z + 3, "leaf"))
    return t


def main():
    # 1. Mods: a grassy island with a pond, a tree and a glowing beacon block.
    pond = {(3, 4), (4, 4), (4, 3), (3, 3)}
    a = [b for b in island(6) if not ((b[0], b[1]) in pond and b[2] == 1)]
    a += [(x, y, 1, "water") for x, y in pond]
    a += tree(1, 1)
    a += [(5, 0, 2, "stone"), (5, 0, 3, "red")]
    # 2. HUD: a stone build with steps and a glass window.
    b = island(6, "stone")
    for i in range(4):
        b += [(0, y, 2 + i, "dark") for y in range(i, 4)]
    b += [(2, 0, 2, "dark"), (3, 0, 2, "dark"), (2, 0, 3, "glass"), (3, 0, 3, "glass"), (2, 0, 4, "dark"), (3, 0, 4, "dark")]
    b += [(5, 5, 2, "red")]
    # 3. Emotes: three small plots (a sand arena, grass and a stone tower).
    c = island(6, "sand", skip={(2, y) for y in range(6)} | {(x, 2) for x in range(6)})
    c = [blk if not (blk[0] > 2 and blk[1] < 2 and blk[2] == 1) else (blk[0], blk[1], 1, "grass") for blk in c]
    c = [blk if not (blk[0] < 2 and blk[1] > 2 and blk[2] == 1) else (blk[0], blk[1], 1, "stone") for blk in c]
    c += [(0, 4, z, "dark") for z in range(2, 5)] + [(0, 4, 5, "red")]
    c += tree(4, 0) + [(4, 4, 2, "red")]
    for name, blocks in (("iso-mods", a), ("iso-hud", b), ("iso-emotes", c)):
        (OUT / f"{name}.svg").write_text(scene(blocks))
        print(name, len(blocks), "blocks")


if __name__ == "__main__":
    main()
