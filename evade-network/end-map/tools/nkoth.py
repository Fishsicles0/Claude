"""Nether Outpost: bigger, decorated blackstone citadel at the old Nether KOTH (110,60,110) on the Nether plain.
Reads the Nether plain as the decor thread left it (live disc + nether-wild patches) and writes patch / after / before schems."""
import sys, math, numpy as np
from collections import Counter
sys.path.insert(0, '/mnt/project-files/evade-spawn-decor/tools')
import schemlib
src = schemlib.load('/mnt/project-files/evade-spawn-decor/patches/nether-wild/nether-wild-full.schem')
X0, Y0, Z0 = -210, 55, -210
CX, CZ, FY = 110, 110, 60          # centre, ground level (players stand at 61; on the cap at 63)
R = 24                             # plaza radius
BX0, BX1, BZ0, BZ1, BY0, BY1 = CX - 27, CX + 27, CZ - 27, CZ + 27, 55, 90
pal = list(src['pal'])
pal = [p if p.startswith('minecraft:') else 'minecraft:' + p for p in pal]
pidx = {p: k for k, p in enumerate(pal)}
def B(n):
    n = n if n.startswith('minecraft:') else 'minecraft:' + n
    if n not in pidx: pidx[n] = len(pal); pal.append(n)
    return pidx[n]
full = np.asarray(src['idx']).reshape(src['H'], src['L'], src['W'])
before = full[BY0 - Y0:BY1 - Y0 + 1, BZ0 - Z0:BZ1 - Z0 + 1, BX0 - X0:BX1 - X0 + 1].astype(np.int32).copy()
w = before.copy()
def S(x, y, z, n):
    w[y - BY0, z - BZ0, x - BX0] = B(n)
def G(x, y, z):
    return pal[w[y - BY0, z - BZ0, x - BX0]]
def h(x, z):
    v = math.sin(x * 12.9898 + z * 78.233) * 43758.5453
    return v - math.floor(v)
def octr(dx, dz): return max(abs(dx), abs(dz), (abs(dx) + abs(dz)) / 1.42)

# 0) what we would clear (must be only the old KOTH pad, never the decor thread's wild builds)
cleared = Counter(); far = Counter()
for x in range(CX - R - 1, CX + R + 2):
    for z in range(CZ - R - 1, CZ + R + 2):
        r = math.hypot(x - CX, z - CZ)
        if r > R + 0.5: continue
        for y in range(FY + 1, BY1 + 1):
            n = G(x, y, z)
            if n != 'minecraft:air':
                cleared[n.split('[')[0]] += 1
                if max(abs(x - CX), abs(z - CZ)) > 10: far[(n.split('[')[0], x, y, z)] += 1
print('cleared above ground:', dict(cleared))
print('cleared outside the old pad (Chebyshev > 10):', len(far), list(far)[:12])

# 1) clear the plaza, pave the ground, solid under it
for x in range(CX - R, CX + R + 1):
    for z in range(CZ - R, CZ + R + 1):
        dx, dz = x - CX, z - CZ; r = math.hypot(dx, dz)
        if r > R + 0.5: continue
        for y in range(FY + 1, BY1 + 1): S(x, y, z, 'air')
        for y in range(FY - 3, FY):
            if G(x, y, z) in ('minecraft:air', 'minecraft:lava'): S(x, y, z, 'netherrack')
        ang = math.degrees(math.atan2(dz, dx)) % 45
        spoke = r > 9 and (min(ang, 45 - ang) * math.pi / 180 * r) < 1.0
        n = h(x, z)
        if r <= 9: m = 'polished_blackstone'
        elif 12.5 < r <= 13.5: m = 'red_nether_bricks'
        elif 17.5 < r <= 18.5: m = 'gilded_blackstone' if n < 0.25 else 'polished_blackstone_bricks'
        elif r > 22.6: m = 'nether_bricks'
        elif spoke: m = 'chiseled_polished_blackstone' if abs(r - 15.5) < 0.6 or abs(r - 20.5) < 0.6 else 'polished_blackstone_bricks'
        elif r <= 12.5: m = 'polished_basalt[axis=y]' if n > 0.5 else 'smooth_basalt'
        elif r <= 17.5: m = 'polished_blackstone_bricks' if n > 0.14 else 'cracked_polished_blackstone_bricks'
        else: m = 'nether_bricks' if n > 0.18 else 'cracked_nether_bricks'
        S(x, FY, z, m)

# 2) dais: octagon r<=7 one up with a slab ring, 9x9 cap square one higher with a slab lip
for dx in range(-9, 10):
    for dz in range(-9, 10):
        x, z = CX + dx, CZ + dz; o = octr(dx, dz); c = max(abs(dx), abs(dz))
        if o <= 7.2:
            S(x, FY + 1, z, 'chiseled_polished_blackstone' if o > 6.4 else 'polished_blackstone_bricks')
            if c <= 4:
                S(x, FY + 2, z, 'gilded_blackstone' if c == 4 and (dx == 0 or dz == 0) else 'red_nether_bricks' if c == 4 else 'quartz_bricks' if (dx + dz) % 2 else 'smooth_quartz')
            elif c == 5:
                S(x, FY + 2, z, 'polished_blackstone_slab[type=bottom,waterlogged=false]')
        elif o <= 8.2:
            S(x, FY + 1, z, 'polished_blackstone_slab[type=bottom,waterlogged=false]')
# glowing heart under the cap: shroomlight cross seen through the floor joints of the quartz
for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)): S(CX + dx, FY + 1, CZ + dz, 'shroomlight')

# 3) pavilion: 8 blackstone pillars off the axes, crown ring, hanging soul lanterns, a big shroomlight chandelier
pillars = []
for k in range(8):
    a = math.radians(22.5 + 45 * k)
    pillars.append((round(6.6 * math.cos(a)), round(6.6 * math.sin(a))))
TOP = FY + 10
for dx, dz in pillars:
    x, z = CX + dx, CZ + dz
    S(x, FY + 2, z, 'chiseled_polished_blackstone')
    for y in range(FY + 3, TOP): S(x, y, z, 'polished_basalt[axis=y]' if y not in (FY + 5, FY + 8) else 'gilded_blackstone')
for dx in range(-9, 10):
    for dz in range(-9, 10):
        o = octr(dx, dz); x, z = CX + dx, CZ + dz
        if 5.6 < o <= 7.2:
            S(x, TOP, z, 'nether_bricks')
            if 6.4 < o: S(x, TOP + 1, z, 'nether_brick_fence[east=false,north=false,south=false,west=false,waterlogged=false]' if (dx + dz) % 2 else 'nether_brick_slab[type=bottom,waterlogged=false]')
        if 4.6 < o <= 5.6:
            S(x, TOP, z, 'nether_brick_slab[type=top,waterlogged=false]')
for dx, dz in pillars:
    x, z = CX + dx, CZ + dz
    S(x, TOP + 1, z, 'chiseled_nether_bricks'); S(x, TOP + 2, z, 'soul_lantern[hanging=false,waterlogged=false]')
for k in range(8):
    a = math.radians(45 * k)
    x, z = CX + round(6 * math.cos(a)), CZ + round(6 * math.sin(a))
    S(x, TOP - 1, z, 'iron_chain[axis=y,waterlogged=false]'); S(x, TOP - 2, z, 'soul_lantern[hanging=true,waterlogged=false]')
# chandelier: hangs from crossed beams over the cap, high enough to stand under (bottom at y TOP+1.. so cap stays clear)
for t in range(-5, 6):
    S(CX + t, TOP + 2, CZ, 'nether_brick_slab[type=bottom,waterlogged=false]' if abs(t) < 5 else 'nether_bricks')
    S(CX, TOP + 2, CZ + t, 'nether_brick_slab[type=bottom,waterlogged=false]' if abs(t) < 5 else 'nether_bricks')
S(CX, TOP + 2, CZ, 'shroomlight')
for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)): S(CX + dx, TOP + 3, CZ + dz, 'crimson_fence[east=false,north=false,south=false,west=false,waterlogged=false]')
S(CX, TOP + 3, CZ, 'shroomlight'); S(CX, TOP + 4, CZ, 'gilded_blackstone')
S(CX, TOP + 1, CZ, 'iron_chain[axis=y,waterlogged=false]'); S(CX, TOP, CZ, 'lantern[hanging=true,waterlogged=false]')

# 4) four basalt obelisks on the diagonals at r~15 (cover)
def obelisk(x, z):
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            S(x + dx, FY + 1, z + dz, 'chiseled_polished_blackstone' if dx and dz else 'polished_blackstone_bricks')
            S(x + dx, FY + 2, z + dz, 'polished_blackstone_bricks' if not (dx and dz) else 'polished_blackstone_slab[type=bottom,waterlogged=false]')
    for y in range(FY + 3, FY + 11): S(x, y, z, 'polished_basalt[axis=y]')
    for y in (FY + 7, FY + 8):
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)): S(x + dx, y, z + dz, 'red_stained_glass')
    S(x, FY + 9, z, 'shroomlight'); S(x, FY + 11, z, 'gilded_blackstone'); S(x, FY + 12, z, 'soul_lantern[hanging=false,waterlogged=false]')
for sx in (-1, 1):
    for sz in (-1, 1): obelisk(CX + sx * 11, CZ + sz * 11)

# 5) four tall spires on the diagonals at r~20 (landmarks seen from across the plain)
def spire(x, z):
    for y in range(FY + 1, FY + 8):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if y == FY + 7 and dx and dz: continue
                S(x + dx, y, z + dz, 'chiseled_nether_bricks' if y == FY + 1 else 'cracked_nether_bricks' if h(x + dx * 3 + y, z + dz) < 0.15 else 'nether_bricks')
    for dx, dz, f in ((1, 0, 'west'), (-1, 0, 'east'), (0, 1, 'north'), (0, -1, 'south')):
        S(x + dx, FY + 8, z + dz, f'nether_brick_stairs[facing={f},half=bottom,shape=straight,waterlogged=false]')
    for y in range(FY + 8, FY + 18): S(x, y, z, 'crimson_hyphae[axis=y]' if y % 3 else 'gilded_blackstone')
    for y in (FY + 13, FY + 14):
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)): S(x + dx, y, z + dz, 'red_stained_glass')
    S(x, FY + 18, z, 'shroomlight'); S(x, FY + 19, z, 'soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
for sx in (-1, 1):
    for sz in (-1, 1): spire(CX + sx * 15, CZ + sz * 15)

# 6) rim wall r 23-24 with 4 gates on the axes; lantern posts evenly spaced (edges only)
for x in range(CX - R - 1, CX + R + 2):
    for z in range(CZ - R - 1, CZ + R + 2):
        dx, dz = x - CX, z - CZ; r = math.hypot(dx, dz)
        if not (R - 0.6 < r <= R + 0.5): continue
        if min(abs(dx), abs(dz)) <= 3: continue  # gates
        ang = math.degrees(math.atan2(dz, dx)) % 22.5
        post = min(ang, 22.5 - ang) < 1.4
        if post:
            S(x, FY + 1, z, 'polished_blackstone_bricks'); S(x, FY + 2, z, 'chiseled_polished_blackstone'); S(x, FY + 3, z, 'soul_lantern[hanging=false,waterlogged=false]')
        else:
            S(x, FY + 1, z, 'polished_blackstone_brick_wall[east=low,north=low,south=low,west=low,up=true,waterlogged=false]')
# gates: pillars + lintel, crimson banners outside, soul braziers inside
for ax, az in ((1, 0), (-1, 0), (0, 1), (0, -1)):
    for side in (-4, 4):
        bx = CX + ax * R + (side if az else 0); bz = CZ + az * R + (side if ax else 0)
        for y in range(FY + 1, FY + 6): S(bx, y, bz, 'polished_blackstone_bricks' if y < FY + 5 else 'gilded_blackstone')
        S(bx, FY + 6, bz, 'soul_lantern[hanging=false,waterlogged=false]')
    for t in range(-4, 5):
        bx = CX + ax * R + (t if az else 0); bz = CZ + az * R + (t if ax else 0)
        S(bx, FY + 5, bz, 'polished_blackstone_bricks' if abs(t) == 4 else 'polished_blackstone_brick_slab[type=top,waterlogged=false]')
    S(CX + ax * R, FY + 4, CZ + az * R, 'iron_chain[axis=y,waterlogged=false]')
    S(CX + ax * R, FY + 3, CZ + az * R, 'soul_lantern[hanging=true,waterlogged=false]')
OUT = {(1, 0): 'east', (-1, 0): 'west', (0, 1): 'south', (0, -1): 'north'}
for (ax, az), f in OUT.items():
    for side in (-4, 4):
        bx = CX + ax * (R + 1) + (side if az else 0); bz = CZ + az * (R + 1) + (side if ax else 0)
        S(bx, FY + 3, bz, f'red_wall_banner[facing={f}]')
        ix = CX + ax * (R - 3) + ((side // 4) * 4 if az else 0); iz = CZ + az * (R - 3) + ((side // 4) * 4 if ax else 0)
        S(ix, FY + 1, iz, 'chiseled_polished_blackstone'); S(ix, FY + 2, iz, 'soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
# outside each gate: a short paved apron so the way in reads from afar (on the ground, no step)
for ax, az in ((1, 0), (-1, 0), (0, 1), (0, -1)):
    for t in range(-3, 4):
        for d in range(R + 1, R + 4):
            x = CX + ax * d + (t if az else 0); z = CZ + az * d + (t if ax else 0)
            if G(x, FY + 1, z) == 'minecraft:air' and G(x, FY, z) != 'minecraft:air':
                S(x, FY, z, 'polished_blackstone_bricks' if abs(t) < 3 else 'chiseled_polished_blackstone')

# --- outputs
diff = w != before
patch = np.where(diff, w, -1)
pal2 = pal + ['minecraft:structure_void']
patch[patch == -1] = len(pal2) - 1
import os; os.makedirs('/tmp/nkoth/out', exist_ok=True)
schemlib.save('/tmp/nkoth/out/nether-outpost-patch.schem', patch.astype(np.int32), pal2, offset=(BX0, BY0, BZ0))
schemlib.save('/tmp/nkoth/out/nether-outpost-after.schem', w, pal, offset=(BX0, BY0, BZ0))
schemlib.save('/tmp/nkoth/out/nether-outpost-before.schem', before, pal, offset=(BX0, BY0, BZ0))
print('min corner', BX0, BY0, BZ0, 'size', w.shape[::-1], 'changed', int(diff.sum()))
print('cap zone x', CX - 4, CX + 4, 'z', CZ - 4, CZ + 4, 'cap top y', FY + 2, 'stand y', FY + 3)
