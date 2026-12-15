"""HCF warzone/wilderness terrain pass (John, Dec 15: "so it's not so flat for PvP", square pond with dirt/coal walls,
loose dirt and sand). Works on the assembled warzone save (world -250..250, y 50..140).
Never touches: the spawn box, the four roads (+ margin), event sites / any built structure (+ margin), the safezone edge.
  1. Ponds: natural shores. Land right next to surface water steps down to a sand/gravel beach at the water line, walls of
     dirt/coal/stone showing over water become sand/gravel/clay, square corners get rounded.
  2. Loose blocks: single dirt/sand/gravel/clay bumps on the grass are removed, bare dirt on top becomes grass.
  3. Rolling hills: smooth bumps 2-7 blocks high, fading to flat near roads and builds (grass on dirt, stone showing on
     the steep parts).
  4. PvP cover spread evenly over the whole ring: rock outcrops, broken ruin walls, ruined towers, fallen logs.
Writes <out>-full.schem, one patch per warzone quarter (<out>-<q>-patch.schem, Offset = world min, structure_void elsewhere),
<out>-report.json."""
import sys, os, json, argparse, random, math, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import schemlib

ap = argparse.ArgumentParser()
ap.add_argument('schem'); ap.add_argument('out')
ap.add_argument('--origin', type=int, nargs=3, default=[-250, 50, -250])
ap.add_argument('--spawn-half', type=int, default=118)
ap.add_argument('--road-half', type=int, default=14)
ap.add_argument('--build-margin', type=int, default=12)
ap.add_argument('--seed', type=int, default=1215)
ap.add_argument('--hills', type=int, default=46)
ap.add_argument('--rocks', type=int, default=70)
ap.add_argument('--ruins', type=int, default=36)
ap.add_argument('--towers', type=int, default=10)
ap.add_argument('--logs', type=int, default=24)
a = ap.parse_args()
rnd = random.Random(a.seed)

d = schemlib.load(a.schem)
idx = d['idx'].astype(np.int64).copy(); pal = list(d['pal']); pid = {p: i for i, p in enumerate(pal)}
def P(s):
    s = s if s.startswith('minecraft:') else 'minecraft:' + s
    if s not in pid:
        pid[s] = len(pal); pal.append(s)
    return pid[s]
orig = idx.copy()
H, L, W = idx.shape
ox, oy, oz = a.origin
AIR = P('air')
def names():
    return np.array([schemlib.name(p) for p in pal])
nn = names()
N = nn[idx]
NATURAL = {'grass_block', 'dirt', 'coarse_dirt', 'stone', 'andesite', 'diorite', 'granite', 'gravel', 'sand', 'clay', 'water', 'coal_ore',
           'iron_ore', 'copper_ore', 'short_grass', 'tall_grass', 'fern', 'large_fern', 'poppy', 'dandelion', 'oxeye_daisy', 'azure_bluet',
           'red_tulip', 'white_tulip', 'orange_tulip', 'pink_tulip', 'cornflower', 'lily_of_the_valley', 'rose_bush', 'lilac', 'peony',
           'sunflower', 'bedrock', 'air', 'cave_air', 'seagrass', 'tall_seagrass', 'kelp', 'kelp_plant', 'sugar_cane', 'lily_pad', 'tuff',
           'deepslate', 'gold_ore', 'redstone_ore', 'lapis_ore', 'diamond_ore', 'emerald_ore', 'podzol', 'mud', 'sandstone', 'moss_block',
           'oak_log', 'spruce_log', 'birch_log', 'oak_leaves', 'spruce_leaves', 'birch_leaves', 'dark_oak_log', 'dark_oak_leaves', 'bush',
           'firefly_bush', 'leaf_litter', 'wildflowers', 'short_dry_grass', 'tall_dry_grass', 'dead_bush', 'pumpkin', 'melon', 'cobweb'}
PLANT = {'short_grass', 'tall_grass', 'fern', 'large_fern', 'poppy', 'dandelion', 'oxeye_daisy', 'azure_bluet', 'red_tulip', 'white_tulip',
         'orange_tulip', 'pink_tulip', 'cornflower', 'lily_of_the_valley', 'rose_bush', 'lilac', 'peony', 'sunflower', 'bush', 'firefly_bush',
         'leaf_litter', 'wildflowers', 'short_dry_grass', 'tall_dry_grass', 'dead_bush', 'sugar_cane', 'lily_pad'}
built = ~np.isin(N, list(NATURAL))
airm = np.isin(N, ['air', 'cave_air'])
plantm = np.isin(N, list(PLANT))
solid = ~airm & ~plantm & (N != 'water')
# ground = top solid (natural) block; water top kept separately
def topmost(mask):
    return np.where(mask.any(0), H - 1 - np.argmax(mask[::-1], axis=0), -1)
gnd = topmost(solid & ~np.isin(N, ['oak_leaves', 'spruce_leaves', 'birch_leaves', 'dark_oak_leaves']))
wtop = topmost(N == 'water')
surface_water = (wtop >= gnd) & (wtop >= 0)
floor = int(np.median(gnd[(~built.any(0))]))
log = dict(floor_index=floor)

# ---------- keep-out mask ----------
X = np.arange(W)[None, :] + ox; Z = np.arange(L)[:, None] + oz
keep = (np.abs(X) <= a.spawn_half) & (np.abs(Z) <= a.spawn_half)
keep |= (np.abs(X) <= a.road_half) | (np.abs(Z) <= a.road_half)
bcol = built.any(0)
def dilate(m, r):
    out = m.copy()
    for _ in range(r):
        o = out.copy()
        o[1:] |= out[:-1]; o[:-1] |= out[1:]; o[:, 1:] |= out[:, :-1]; o[:, :-1] |= out[:, 1:]
        out = o
    return out
keep |= dilate(bcol, a.build_margin)
# distance from keep-out (for fading hills), up to 16
dist = np.full((L, W), 16, np.int32)
cur = keep.copy()
dist[cur] = 0
for r in range(1, 16):
    nxt = dilate(cur, 1)
    dist[nxt & ~cur] = r
    cur = nxt
free = ~keep
log['free_columns'] = int(free.sum())

def setb(x, y, z, s):
    if 0 <= x < W and 0 <= z < L and 0 <= y < H:
        idx[y, z, x] = P(s)
def nm(x, y, z):
    return schemlib.name(pal[idx[y, z, x]])

# ---------- 1. ponds ----------
log['pond_cells'] = int((surface_water & free).sum())
sw = surface_water & ~keep
beach = 0
for z in range(1, L - 1):
    for x in range(1, W - 1):
        if not free[z, x] or surface_water[z, x]:
            continue
        # land next to surface water
        nb = [(x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)]
        wl = [wtop[zz, xx] for xx, zz in nb if surface_water[zz, xx]]
        if not wl:
            continue
        lvl = max(wl)
        g = gnd[z, x]
        # step the shore down to a beach at the water line
        for y in range(lvl + 1, g + 1):
            setb(x, y, z, 'air')
        for y in range(lvl + 1, min(H, g + 3)):
            if plantm[y, z, x]:
                setb(x, y, z, 'air')
        setb(x, lvl, z, rnd.choice(['sand', 'sand', 'sand', 'gravel']))
        setb(x, lvl - 1, z, 'sand')
        gnd[z, x] = lvl
        beach += 1
# second ring: soften to a 1-block step of grass, and patch exposed walls under water level
for z in range(1, L - 1):
    for x in range(1, W - 1):
        if not free[z, x] or surface_water[z, x]:
            continue
        for xx, zz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            if surface_water[zz, xx]:
                continue
        # exposed wall faces under the water surface next to water: sand/clay
        for xx, zz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            if surface_water[zz, xx]:
                for y in range(max(0, wtop[zz, xx] - 4), wtop[zz, xx] + 1):
                    n = nm(x, y, z)
                    if n in ('dirt', 'coal_ore', 'stone', 'copper_ore', 'iron_ore', 'grass_block', 'andesite', 'diorite', 'granite'):
                        setb(x, y, z, rnd.choice(['sand', 'clay', 'gravel', 'sand']))
log['pond_beach_cells'] = beach
# pond floors: bare stone/ore/dirt at the bottom of surface water -> sand/gravel/clay
for z in range(L):
    for x in range(W):
        if surface_water[z, x] and free[z, x]:
            y = wtop[z, x]
            while y > 0 and nm(x, y, z) == 'water':
                y -= 1
            if nm(x, y, z) in ('dirt', 'coal_ore', 'stone', 'copper_ore', 'iron_ore', 'grass_block'):
                setb(x, y, z, rnd.choice(['sand', 'gravel', 'clay', 'sand']))

# ---------- 2. loose blocks ----------
loose = 0
for z in range(1, L - 1):
    for x in range(1, W - 1):
        if not free[z, x] or surface_water[z, x]:
            continue
        g = gnd[z, x]
        n = nm(x, g, z)
        nbh = [gnd[z, x + 1], gnd[z, x - 1], gnd[z + 1, x], gnd[z - 1, x]]
        if n in ('dirt', 'sand', 'gravel', 'clay', 'coarse_dirt', 'grass_block') and all(h < g for h in nbh) and g > floor:
            setb(x, g, z, 'air'); gnd[z, x] = g - 1; loose += 1
            g -= 1
        n = nm(x, g, z)
        near_water = any(surface_water[zz, xx] for xx, zz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)))
        if n in ('dirt', 'coarse_dirt') or (n in ('sand', 'gravel', 'clay') and not near_water and gnd[z, x] >= floor):
            if isinstance(n, str) and not near_water:
                setb(x, g, z, 'grass_block[snowy=false]'); loose += 1
log['loose_blocks_fixed'] = loose
# bare dirt verges/trenches anywhere outside the spawn box (incl. road shoulders between curb lamps): grass over, fill 1-deep grooves
verge = 0
outside = ~((np.abs(X) <= a.spawn_half) & (np.abs(Z) <= a.spawn_half))
for z, x in np.argwhere(outside):
    z, x = int(z), int(x)
    if z in (0, L - 1) or x in (0, W - 1):
        continue
    g = gnd[z, x]
    if g < 0 or nm(x, g, z) not in ('dirt', 'coarse_dirt'):
        continue
    if not all(airm[y, z, x] or plantm[y, z, x] for y in range(g + 1, min(H, g + 4))):
        continue
    nb = [gnd[z, x + 1], gnd[z, x - 1], gnd[z + 1, x], gnd[z - 1, x]]
    if sum(h > g for h in nb) >= 2 and g + 1 < H and airm[g + 1, z, x] | plantm[g + 1, z, x]:
        setb(x, g + 1, z, 'grass_block[snowy=false]'); gnd[z, x] = g + 1
        if g + 2 < H and plantm[g + 2, z, x]:
            setb(x, g + 2, z, 'air')
    else:
        setb(x, g, z, 'grass_block[snowy=false]')
    verge += 1
log['dirt_verges_fixed'] = verge

# ---------- 3. rolling hills ----------
hill = np.zeros((L, W), np.float64)
cand = np.argwhere(free & (dist >= 10) & ~surface_water)
blobs = []
tries = 0
while len(blobs) < a.hills and tries < 5000:
    tries += 1
    z, x = cand[rnd.randrange(len(cand))]
    if any((x - bx) ** 2 + (z - bz) ** 2 < 30 ** 2 for bx, bz, _, _ in blobs):
        continue
    blobs.append((int(x), int(z), rnd.uniform(9, 20), rnd.uniform(2.5, 7.0)))
zz, xx = np.mgrid[0:L, 0:W]
for bx, bz, r, h in blobs:
    # slightly oval, rotated
    ang = rnd.uniform(0, math.pi); sx, sz = rnd.uniform(0.7, 1.3), rnd.uniform(0.7, 1.3)
    dx, dz = xx - bx, zz - bz
    u = (dx * math.cos(ang) + dz * math.sin(ang)) / (r * sx)
    v = (-dx * math.sin(ang) + dz * math.cos(ang)) / (r * sz)
    hill += h * np.exp(-(u * u + v * v) * 1.6)
fade = np.clip((dist - 3) / 9.0, 0, 1)
hill = np.round(hill * fade * (~surface_water)).astype(int)
# no hill next to water (keeps the new shores)
hill[dilate(surface_water, 3)] = 0
raised = 0
for z, x in np.argwhere(hill > 0):
    z, x = int(z), int(x)
    g = gnd[z, x]
    t = g + hill[z, x]
    if t >= H - 2:
        continue
    # clear plants on the old ground
    for y in range(g + 1, min(H, g + 3)):
        if plantm[y, z, x] or nm(x, y, z) in PLANT:
            setb(x, y, z, 'air')
    # steepness -> stone face
    nb = [hill[z, min(W - 1, x + 1)], hill[z, max(0, x - 1)], hill[min(L - 1, z + 1), x], hill[max(0, z - 1), x]]
    steep = max(abs(hill[z, x] - n) for n in nb) >= 2
    for y in range(g, t):
        setb(x, y, z, 'dirt' if y < t - 3 or not steep else rnd.choice(['stone', 'andesite', 'stone', 'cobblestone']))
    setb(x, t, z, rnd.choice(['stone', 'andesite']) if steep and rnd.random() < 0.6 else 'grass_block[snowy=false]')
    gnd[z, x] = t; raised += 1
    if not steep and rnd.random() < 0.10:
        setb(x, t + 1, z, rnd.choice(['short_grass', 'short_grass', 'poppy', 'oxeye_daisy', 'dandelion']))
# soften the terrace lines: grass tufts at the foot of each 1-block step
fringe = 0
near = dilate(hill > 0, 2) & free
for z, x in np.argwhere(near):
    z, x = int(z), int(x)
    if z in (0, L - 1) or x in (0, W - 1):
        continue
    g = gnd[z, x]
    if g + 2 >= H or not airm[g + 1, z, x] or idx[g + 1, z, x] != orig[g + 1, z, x] and nm(x, g + 1, z) != 'air':
        continue
    if nm(x, g, z) != 'grass_block':
        continue
    if not any(gnd[zz, xx] == g + 1 for xx, zz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1))):
        continue
    if rnd.random() < 0.45:
        if rnd.random() < 0.3:
            setb(x, g + 1, z, 'tall_grass[half=lower]'); setb(x, g + 2, z, 'tall_grass[half=upper]')
        else:
            setb(x, g + 1, z, rnd.choice(['short_grass', 'short_grass', 'fern', 'short_grass']))
        fringe += 1
log['hills'] = len(blobs); log['hill_columns_raised'] = raised; log['step_tufts'] = fringe

# ---------- 4. PvP cover ----------
placed = []
towers_at = []
def spot(minr, avoid_water=True, pool=None, need=0):
    pool = placed if pool is None else pool
    for _ in range(600):
        z, x = cand[rnd.randrange(len(cand))]
        z, x = int(z), int(x)
        if dist[z, x] < 6 + need or (avoid_water and dilate_w[z, x]):
            continue
        if any((x - px) ** 2 + (z - pz) ** 2 < minr ** 2 for px, pz in pool):
            continue
        if any((x - px) ** 2 + (z - pz) ** 2 < 10 ** 2 for px, pz in placed):
            continue
        if need and not all(0 <= x + dx < W and 0 <= z + dz < L and free[z + dz, x + dx] for dx in range(-need, need + 1) for dz in range(-need, need + 1)):
            continue
        placed.append((x, z)); pool.append((x, z)) if pool is not placed else None
        return x, z
    return None
dilate_w = dilate(surface_water, 4)
def ground_at(x, z):
    return gnd[z, x]
STONES = ['stone', 'andesite', 'cobblestone', 'stone', 'andesite', 'tuff', 'gravel']
log['rocks'] = 0
for _ in range(a.rocks):
    p = spot(16)
    if not p:
        break
    x0, z0 = p; r = rnd.uniform(1.6, 3.2); hgt = rnd.randint(2, 4)
    for dz in range(-4, 5):
        for dx in range(-4, 5):
            x, z = x0 + dx, z0 + dz
            if not (0 <= x < W and 0 <= z < L) or not free[z, x]:
                continue
            dd = math.hypot(dx, dz * 1.2) + rnd.uniform(-0.5, 0.5)
            if dd > r:
                continue
            g = ground_at(x, z)
            hh = max(1, int(round(hgt * (1 - dd / (r + 0.6)))))
            for y in range(g + 1, min(H, g + 1 + hh)):
                setb(x, y, z, rnd.choice(STONES))
    log['rocks'] += 1
RUIN = ['stone_bricks', 'stone_bricks', 'cracked_stone_bricks', 'cobblestone', 'andesite', 'stone_bricks', 'polished_andesite']
log['ruin_walls'] = 0
for _ in range(a.ruins):
    p = spot(18)
    if not p:
        break
    x0, z0 = p
    L1 = rnd.randint(5, 9); horiz = rnd.random() < 0.5
    segs = [(horiz, L1)]
    if rnd.random() < 0.55:
        segs.append((not horiz, rnd.randint(3, 6)))   # L-shape corner
    cx, cz = x0, z0
    for k, (hz, ln) in enumerate(segs):
        for i in range(ln):
            x = cx + (i if hz else 0); z = cz + (0 if hz else i)
            if not (0 <= x < W and 0 <= z < L) or not free[z, x]:
                continue
            g = ground_at(x, z)
            top = rnd.choice([1, 2, 2, 3, 3, 4]) if 0 < i < ln - 1 else rnd.choice([3, 4])
            for y in range(g + 1, g + 1 + top):
                setb(x, y, z, rnd.choice(RUIN))
            if rnd.random() < 0.25:
                setb(x, g + 1 + top, z, 'stone_brick_slab[type=bottom,waterlogged=false]')
            # rubble at the foot
            if rnd.random() < 0.18:
                rx, rz = (x, z + rnd.choice([-1, 1])) if hz else (x + rnd.choice([-1, 1]), z)
                if 0 <= rx < W and 0 <= rz < L and free[rz, rx]:
                    setb(rx, ground_at(rx, rz) + 1, rz, rnd.choice(['cobblestone', 'stone_brick_slab[type=bottom,waterlogged=false]', 'andesite']))
        if hz:
            cx = cx + ln - 1
        else:
            cz = cz + ln - 1
    log['ruin_walls'] += 1
log['ruin_towers'] = 0
for _ in range(a.towers):
    p = spot(60, pool=towers_at, need=3)
    if not p:
        continue
    x0, z0 = p
    g = max(ground_at(x0 + dx, z0 + dz) for dx in range(-2, 3) for dz in range(-2, 3))
    th = rnd.randint(6, 9)
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            x, z = x0 + dx, z0 + dz
            gl = ground_at(x, z)
            for y in range(gl + 1, g + 1):  # level foundation
                setb(x, y, z, 'cobblestone')
            ring = max(abs(dx), abs(dz)) == 2
            if ring:
                # broken top: corners tall, middles lower, a doorway gap
                hh = th if max(abs(dx), abs(dz)) == 2 and abs(dx) == abs(dz) else th - rnd.randint(1, 4)
                if (dx, dz) == (0, 2) or (dx, dz) == (0, -2) and rnd.random() < 0.5:
                    for y in range(g + 3, g + 1 + hh):
                        setb(x, y, z, rnd.choice(RUIN))
                    continue
                for y in range(g + 1, g + 1 + hh):
                    setb(x, y, z, rnd.choice(RUIN))
            else:
                setb(x, g, z, 'cobblestone')
                for y in range(g + 1, g + 1 + th):
                    if idx[y, z, x] != AIR and not plantm[y, z, x]:
                        pass
                    setb(x, y, z, 'air')
    # a half floor inside for height fights + a ladder up
    fy = g + 4
    for dx in range(-1, 2):
        for dz in range(-1, 1):
            setb(x0 + dx, fy, z0 + dz, 'spruce_slab[type=top,waterlogged=false]')
    setb(x0 + 1, g + 1, z0 + 1, 'ladder[facing=north,waterlogged=false]')
    for y in range(g + 1, fy + 1):
        setb(x0 + 1, y, z0 + 1, 'ladder[facing=north,waterlogged=false]')
    log['ruin_towers'] += 1
log['fallen_logs'] = 0
for _ in range(a.logs):
    p = spot(14)
    if not p:
        break
    x0, z0 = p; ln = rnd.randint(4, 6); hz = rnd.random() < 0.5
    wood = rnd.choice(['spruce_log', 'oak_log', 'spruce_log'])
    for i in range(ln):
        x = x0 + (i if hz else 0); z = z0 + (0 if hz else i)
        if 0 <= x < W and 0 <= z < L and free[z, x]:
            setb(x, ground_at(x, z) + 1, z, f'{wood}[axis={"x" if hz else "z"}]')
    log['fallen_logs'] += 1

# ---------- output ----------
changed = idx != orig
log['changed_blocks'] = int(changed.sum())
print(log)
schemlib.save(a.out + '-full.schem', idx, pal, offset=list(a.origin))
QS = {'nw': (0, 250, 0, 250), 'ne': (250, 501, 0, 250), 'sw': (0, 250, 250, 501), 'se': (250, 501, 250, 501)}
SV = P('structure_void')
log['patches'] = {}
for q, (x0, x1, z0, z1) in QS.items():
    c = changed[:, z0:z1, x0:x1]
    ys, zs, xs = np.nonzero(c)
    if not len(ys):
        continue
    ya, yb, za, zb, xa, xb = ys.min(), ys.max(), zs.min(), zs.max(), xs.min(), xs.max()
    sub = idx[ya:yb + 1, z0 + za:z0 + zb + 1, x0 + xa:x0 + xb + 1].copy()
    sub[~c[ya:yb + 1, za:zb + 1, xa:xb + 1]] = SV
    wmin = [ox + x0 + int(xa), oy + int(ya), oz + z0 + int(za)]
    schemlib.save(f'{a.out}-{q}-patch.schem', sub, pal, offset=wmin)
    log['patches'][q] = dict(world_min_corner=wmin, size=[int(xb - xa + 1), int(yb - ya + 1), int(zb - za + 1)], changed_blocks=int(c.sum()))
json.dump(log, open(a.out + '-report.json', 'w'), indent=1)
print(log['patches'])
