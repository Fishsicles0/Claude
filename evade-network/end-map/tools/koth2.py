"""End KOTH v2: bigger, detailed sanctum on the east island. Writes patch + full 'after' region schem."""
import sys, math, numpy as np
sys.path.insert(0, '/mnt/project-files/evade-spawn-decor/tools')
import schemlib
src = schemlib.load('/tmp/endw/end-all.schem')
X0, Y0, Z0 = -128, 0, -128
CX, CZ, FY = 131, 76, 55          # plaza centre, floor level (players stand at 56)
R = 27                             # plaza radius
BX0, BX1, BZ0, BZ1, BY0, BY1 = CX - 30, CX + 30, CZ - 30, CZ + 30, 48, 80
pal = list(src['pal']); pidx = {p: k for k, p in enumerate(pal)}
def B(n):
    n = n if n.startswith('minecraft:') else 'minecraft:' + n
    if n not in pidx: pidx[n] = len(pal); pal.append(n)
    return pidx[n]
before = src['idx'][BY0 - Y0:BY1 - Y0 + 1, BZ0 - Z0:BZ1 - Z0 + 1, BX0 - X0:BX1 - X0 + 1].copy()
w = before.copy()
AIR = B('air')
def S(x, y, z, n):
    w[y - BY0, z - BZ0, x - BX0] = B(n) if isinstance(n, str) else n
def G(x, y, z):
    return pal[w[y - BY0, z - BZ0, x - BX0]]
def h(x, z):  # deterministic noise 0..1
    v = math.sin(x * 12.9898 + z * 78.233) * 43758.5453
    return v - math.floor(v)

# 1) clear everything above the floor inside the plaza, pave the floor, fill gaps underneath
for x in range(CX - R, CX + R + 1):
    for z in range(CZ - R, CZ + R + 1):
        dx, dz = x - CX, z - CZ; r = math.hypot(dx, dz)
        if r > R + 0.5: continue
        for y in range(FY + 1, BY1 + 1): S(x, y, z, 'air')
        # support: island under the paving (only where the island is missing)
        for y in range(FY - 3, FY):
            if G(x, y, z) == 'minecraft:air': S(x, y, z, 'spruce_wood')
        ang = math.degrees(math.atan2(dz, dx)) % 45
        spoke = r > 9 and (min(ang, 45 - ang) * math.pi / 180 * r) < 1.0
        n = h(x, z)
        if r <= 9: m = 'polished_andesite'
        elif 12.5 < r <= 13.5: m = 'cyan_terracotta'
        elif 19.5 < r <= 20.5: m = 'purpur_block'
        elif r > 25.6: m = 'stone_bricks'
        elif spoke: m = 'chiseled_stone_bricks' if abs(r - 16.5) < 0.6 or abs(r - 23) < 0.6 else 'stone_bricks'
        elif r <= 12.5: m = 'smooth_stone'
        elif r <= 19.5: m = 'polished_andesite' if n > 0.12 else 'andesite'
        else: m = 'stone_bricks' if n > 0.18 else 'cracked_stone_bricks'
        S(x, FY, z, m)

# 2) the dais: octagon r<=7 one step up, slab ring round it; 9x9 cap platform a step higher with a slab ring
def octr(dx, dz): return max(abs(dx), abs(dz), (abs(dx) + abs(dz)) / 1.42)
for dx in range(-9, 10):
    for dz in range(-9, 10):
        x, z = CX + dx, CZ + dz; o = octr(dx, dz); c = max(abs(dx), abs(dz))
        if o <= 7.2:
            S(x, FY + 1, z, 'chiseled_stone_bricks' if o > 6.4 else 'stone_bricks')
            if c <= 4:
                S(x, FY + 2, z, 'red_terracotta' if c == 4 else 'smooth_quartz' if (dx + dz) % 2 else 'quartz_bricks')
            elif c == 5:
                S(x, FY + 2, z, 'smooth_stone_slab[type=bottom,waterlogged=false]')
        elif o <= 8.2:
            S(x, FY + 1, z, 'smooth_stone_slab[type=bottom,waterlogged=false]')
# beacon in the middle of the cap (beam marks the KOTH from the whole End); 3x3 iron under the dais
for dx in (-1, 0, 1):
    for dz in (-1, 0, 1): S(CX + dx, FY, CZ + dz, 'iron_block')
S(CX, FY + 1, CZ, 'beacon')
S(CX, FY + 2, CZ, 'purple_stained_glass')

# 3) the pavilion: 8 purpur pillars off the axes (the 4 ways in stay open), arches and an open crown ring
pillars = []
for k in range(8):
    a = math.radians(22.5 + 45 * k)
    pillars.append((round(6.6 * math.cos(a)), round(6.6 * math.sin(a))))
TOP = FY + 9  # crown ring level (y 64)
for dx, dz in pillars:
    x, z = CX + dx, CZ + dz
    S(x, FY + 2, z, 'chiseled_stone_bricks')
    for y in range(FY + 3, TOP): S(x, y, z, 'purpur_pillar[axis=y]')
for dx in range(-9, 10):
    for dz in range(-9, 10):
        o = octr(dx, dz); x, z = CX + dx, CZ + dz
        if 5.6 < o <= 7.2:
            S(x, TOP, z, 'stone_bricks')
            if 6.4 < o: S(x, TOP + 1, z, 'stone_brick_slab[type=bottom,waterlogged=false]')
        if 4.6 < o <= 5.6:  # inner lip, upside-down stairs = arch edge
            S(x, TOP, z, 'stone_brick_slab[type=top,waterlogged=false]')
for dx, dz in pillars:
    x, z = CX + dx, CZ + dz
    S(x, TOP + 1, z, 'chiseled_stone_bricks'); S(x, TOP + 2, z, 'end_rod[facing=up]')
# hanging lanterns between the pillars (on the chain under the crown, outside the cap square)
for k in range(8):
    a = math.radians(45 * k)
    x, z = CX + round(6 * math.cos(a)), CZ + round(6 * math.sin(a))
    S(x, TOP - 1, z, 'iron_chain[axis=y,waterlogged=false]'); S(x, TOP - 2, z, 'lantern[hanging=true,waterlogged=false]')

# 4) four void obelisks (cover) on the diagonals at r~15, where the old trees stood
def obelisk(x, z):
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            S(x + dx, FY + 1, z + dz, 'chiseled_stone_bricks' if dx and dz else 'stone_bricks')
            S(x + dx, FY + 2, z + dz, 'stone_bricks' if not (dx and dz) else 'stone_brick_slab[type=bottom,waterlogged=false]')
    for y in range(FY + 3, FY + 11): S(x, y, z, 'purpur_pillar[axis=y]')
    for y in (FY + 7, FY + 8):
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)): S(x + dx, y, z + dz, 'purple_stained_glass')
    S(x, FY + 11, z, 'end_rod[facing=up]')
for sx in (-1, 1):
    for sz in (-1, 1): obelisk(CX + sx * 11, CZ + sz * 11)

# 5) four spires on the diagonals at r~22 (tall landmarks, solid, no climbing)
def spire(x, z):
    for y in range(FY + 1, FY + 7):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if y == FY + 6 and dx and dz: continue
                S(x + dx, y, z + dz, 'chiseled_stone_bricks' if y == FY + 1 else 'cracked_stone_bricks' if h(x + dx * 3 + y, z + dz) < 0.15 else 'stone_bricks')
    for dx, dz, f in ((1, 0, 'east'), (-1, 0, 'west'), (0, 1, 'south'), (0, -1, 'north')):
        S(x + dx, FY + 7, z + dz, f'stone_brick_stairs[facing={ {"east":"west","west":"east","south":"north","north":"south"}[f]},half=bottom,shape=straight,waterlogged=false]')
    for y in range(FY + 7, FY + 15): S(x, y, z, 'purpur_pillar[axis=y]')
    for y in (FY + 11, FY + 12): 
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)): S(x + dx, y, z + dz, 'magenta_stained_glass')
    S(x, FY + 15, z, 'end_rod[facing=up]')
for sx in (-1, 1):
    for sz in (-1, 1): spire(CX + sx * 16, CZ + sz * 16)

# 6) rim wall at r 26-27 with 4 gates on the axes, posts with lanterns evenly spaced (edges only)
posts = []
for x in range(CX - R - 1, CX + R + 2):
    for z in range(CZ - R - 1, CZ + R + 2):
        dx, dz = x - CX, z - CZ; r = math.hypot(dx, dz)
        if not (26.0 < r <= 27.2): continue
        if min(abs(dx), abs(dz)) <= 3: continue  # gates
        if G(x, FY, z) == 'minecraft:air': continue
        ang = math.degrees(math.atan2(dz, dx)) % 360
        post = min((ang - 11.25) % 22.5, 22.5 - (ang - 11.25) % 22.5) < 1.2
        if post:
            S(x, FY + 1, z, 'stone_bricks'); S(x, FY + 2, z, 'chiseled_stone_bricks'); S(x, FY + 3, z, 'lantern[hanging=false,waterlogged=false]')
        else:
            S(x, FY + 1, z, 'stone_brick_wall[east=low,north=low,south=low,west=low,up=true,waterlogged=false]')
# gates: two pillars and a lintel on each axis
for ax, az in ((1, 0), (-1, 0), (0, 1), (0, -1)):
    for side in (-4, 4):
        bx = CX + ax * 27 + (side if az else 0); bz = CZ + az * 27 + (side if ax else 0)
        for y in range(FY + 1, FY + 6): S(bx, y, bz, 'stone_bricks' if y < FY + 5 else 'chiseled_stone_bricks')
        S(bx, FY + 6, bz, 'end_rod[facing=up]')
    for t in range(-4, 5):
        bx = CX + ax * 27 + (t if az else 0); bz = CZ + az * 27 + (t if ax else 0)
        S(bx, FY + 5, bz, 'stone_bricks' if abs(t) == 4 else 'stone_brick_slab[type=top,waterlogged=false]')
    S(CX + ax * 27, FY + 4, CZ + az * 27, 'iron_chain[axis=y,waterlogged=false]')
    S(CX + ax * 27, FY + 3, CZ + az * 27, 'soul_lantern[hanging=true,waterlogged=false]')

# 6b) purple banners on the outside of every gate pillar, soul braziers just inside each gate (edges, paired)
OUT = {(1, 0): 'east', (-1, 0): 'west', (0, 1): 'south', (0, -1): 'north'}
for (ax, az), f in OUT.items():
    for side in (-4, 4):
        bx = CX + ax * 28 + (side if az else 0); bz = CZ + az * 28 + (side if ax else 0)
        S(bx, FY + 3, bz, f'purple_wall_banner[facing={f}]')
        ix = CX + ax * 24 + ((side // 4) * 4 if az else 0); iz = CZ + az * 24 + ((side // 4) * 4 if ax else 0)
        S(ix, FY + 1, iz, 'chiseled_stone_bricks'); S(ix, FY + 2, iz, 'soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
# 7) every gate: where the island outside sits one block lower (top y54), a bottom-slab step at y55 across the
#    gate width so you walk straight up onto the plaza without jumping
steps = 0
for ax, az in ((1, 0), (-1, 0), (0, 1), (0, -1)):
    for t in range(-3, 4):
        for d in range(24, 31):
            x = CX + ax * d + (t if az else 0); z = CZ + az * d + (t if ax else 0)
            if G(x, 54, z) != 'minecraft:air' and G(x, 55, z) == 'minecraft:air' and G(x, 56, z) == 'minecraft:air':
                S(x, 55, z, 'stone_brick_slab[type=bottom,waterlogged=false]'); steps += 1
print('gate steps', steps)
# --- outputs
after_full = w
diff = after_full != before
patch = np.where(diff, after_full, -1)
pal2 = pal + [None]
patch[patch == -1] = len(pal2) - 1
schemlib.save('/tmp/kothb/end-koth-v2-patch.schem', patch.astype(np.int32), pal2, offset=(BX0, BY0, BZ0))
schemlib.save('/tmp/kothb/end-koth-v2-after.schem', after_full, pal, offset=(BX0, BY0, BZ0))
schemlib.save('/tmp/kothb/end-koth-v2-before.schem', before, pal, offset=(BX0, BY0, BZ0))
print('min corner', BX0, BY0, BZ0, 'size', w.shape[::-1], 'changed', int(diff.sum()))
print('cap zone x', CX - 4, CX + 4, 'z', CZ - 4, CZ + 4, 'stand y', FY + 3)
