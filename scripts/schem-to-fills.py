#!/usr/bin/env python3
"""Turn a Sponge .schem (v2) into "x y z x2 block" rows (runs along x) for HcfScene's -Devade.hcfshots.blocks.
Usage: python3 scripts/schem-to-fills.py /mnt/project-files/evade-hcf/spawn/evade-hcf-spawn.schem build/hcf-spawn.fills
Needs nbtlib (pip install nbtlib)."""
import sys
import nbtlib

f = nbtlib.load(sys.argv[1])
r = f.get("Schematic", f)
W, H, L = int(r["Width"]), int(r["Height"]), int(r["Length"])
pal = {int(v): k for k, v in r["Palette"].items()}
data = bytes(b & 0xff for b in r["BlockData"])
vals, i = [], 0
while i < len(data):  # varints
    v = s = 0
    while True:
        b = data[i]; i += 1; v |= (b & 0x7f) << s; s += 7
        if not b & 0x80:
            break
    vals.append(v)
rows = []
for y in range(H):
    for z in range(L):
        x = 0
        while x < W:
            st = pal[vals[(y * L + z) * W + x]]
            x2 = x
            while x2 + 1 < W and pal[vals[(y * L + z) * W + x2 + 1]] == st:
                x2 += 1
            if st != "minecraft:air":
                rows.append(f"{x} {y} {z} {x2} {st}")
            x = x2 + 1
open(sys.argv[2], "w").write("\n".join(rows) + "\n")
print(f"{W}x{H}x{L}: {len(rows)} fill rows -> {sys.argv[2]}")
