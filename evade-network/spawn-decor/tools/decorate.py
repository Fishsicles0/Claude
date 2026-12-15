"""Decor + rule-fix pass over a spawn schematic. Writes a full decorated copy (for previews) and a PATCH
schematic that holds only the changed blocks (everything else structure_void) so it can be pasted with
  //schem load <patch>   then   //paste -o -m !structure_void
usage: decorate.py in.schem theme out_prefix [--origin X Y Z] [--keep x,y,z;...] [--seed N]
--origin = world coords of the schematic's minimum corner (index 0,0,0). Written into the patch so //paste -o lands exactly."""
import sys, os, json, argparse, random, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import schemlib, scan
from nbtlib import Compound, Int, String, List, IntArray

THEMES = {
    # post: base, shaft, light; arm: arm fence block
    # rim = planter edge block for the cherry tree planters on big open plazas
    'hub':    dict(rim='minecraft:polished_andesite', base='minecraft:stone_brick_wall', shaft='minecraft:dark_oak_fence', top='minecraft:lantern[hanging=false]',
                   pave='minecraft:stone_bricks', banners=('red', 'black')),
    'hcf':    dict(rim='minecraft:stone_bricks', base='minecraft:stone_brick_wall', shaft='minecraft:spruce_fence', top='minecraft:lantern[hanging=false]',
                   pave='minecraft:stone_bricks', banners=('red', 'black')),
    'kitpvp': dict(rim='minecraft:bricks', base='minecraft:stone_brick_wall', shaft='minecraft:dark_oak_fence', top='minecraft:lantern[hanging=false]',
                   pave='minecraft:packed_mud', banners=('red', 'black')),
    'agora':  dict(rim='minecraft:polished_andesite', base='minecraft:stone_brick_wall', shaft='minecraft:dark_oak_fence', top='minecraft:lantern[hanging=false]',
                   pave='minecraft:stone_bricks', banners=('red', 'black')),
}
FLOOR_SWAP = {
    'blackstone': 'stone_bricks', 'polished_blackstone': 'polished_andesite', 'polished_blackstone_bricks': 'stone_bricks',
    'cracked_polished_blackstone_bricks': 'cracked_stone_bricks', 'chiseled_polished_blackstone': 'chiseled_stone_bricks',
    'gilded_blackstone': 'polished_andesite', 'red_nether_bricks': 'polished_granite',
    'red_nether_brick_slab': 'polished_granite_slab', 'red_nether_brick_stairs': 'polished_granite_stairs',
    'polished_blackstone_slab': 'polished_andesite_slab', 'polished_blackstone_brick_slab': 'stone_brick_slab', 'blackstone_slab': 'stone_brick_slab',
}
PROTECT_KEYS = ('pressure_plate', 'sign', 'portal', 'slime_block', 'crying_obsidian', 'gold_block', 'command_block', 'structure_block',
                'barrier', 'beacon', 'chest', 'end_gateway', 'respawn_anchor', 'lodestone', 'jigsaw', 'button', 'lever', 'target', 'banner',
                'player_head', 'skull', 'armor_stand', 'enchanting_table', 'anvil', 'brewing_stand', 'ender_chest', 'note_block', 'jukebox')
SOLIDWALL_BAD = ('leaves', 'glass', 'fence', 'wall', 'bars', 'pane', 'chain', 'log', 'wood', 'door', 'trapdoor', 'stairs', 'slab', 'lantern',
                 'torch', 'campfire', 'carpet', 'banner', 'sign', 'flower', 'vine', 'water', 'lava', 'cobweb', 'scaffold')
FLOWERS = ['minecraft:poppy', 'minecraft:red_tulip', 'minecraft:white_tulip', 'minecraft:oxeye_daisy', 'minecraft:lily_of_the_valley',
           'minecraft:poppy', 'minecraft:red_tulip', 'minecraft:azure_bluet']

ap = argparse.ArgumentParser()
ap.add_argument('schem'); ap.add_argument('theme'); ap.add_argument('out')
ap.add_argument('--origin', type=int, nargs=3, default=None)
ap.add_argument('--keep', default='', help='world-free schematic-index points x,y,z;... to keep 4 blocks clear (NPCs, pads)')
ap.add_argument('--seed', type=int, default=999)
ap.add_argument('--post-spacing', type=int, default=11)
ap.add_argument('--banner-spacing', type=int, default=10)
ap.add_argument('--flower-chance', type=float, default=0.22)
ap.add_argument('--no-banners', action='store_true')
ap.add_argument('--no-planters', action='store_true')
ap.add_argument('--tree-spacing', type=int, default=18)
ap.add_argument('--ymax', type=int, default=None, help='ignore everything at or above this schematic y (e.g. an island overhead)')
ap.add_argument('--region', type=int, nargs=4, help='only decorate inside x0 z0 x1 z1 (schematic index)')
a = ap.parse_args()
T = THEMES[a.theme]
rnd = random.Random(a.seed)

d = schemlib.load(a.schem)
idx = d['idx'].copy(); pal = list(d['pal'])
if a.ymax is not None:
    _air = pal.index('minecraft:air') if 'minecraft:air' in pal else None
    if _air is None:
        pal.append('minecraft:air'); _air = len(pal) - 1
    idx[a.ymax:] = _air
    d['idx'] = idx.copy()
H, L, W = idx.shape
orig = d['idx'].copy()
pid = {p: i for i, p in enumerate(pal)}
def P(state):
    if not state.startswith('minecraft:'):
        state = 'minecraft:' + state
    if state not in pid:
        pid[state] = len(pal); pal.append(state)
    return pid[state]
AIR = P('minecraft:air')
names = lambda: np.array([schemlib.name(p) for p in pal])
bes_new = []
log = {'fix_green_in_paving': 0, 'fix_green_on_paving': 0, 'fix_dark_floor': 0, 'fix_checkerboard': 0, 'fix_bedrock': 0,
       'lamp_posts': [], 'banners': [], 'flowers': 0}

def st(x, y, z):
    return pal[idx[y, z, x]]
def nm(x, y, z):
    return schemlib.name(pal[idx[y, z, x]])
def setb(x, y, z, s):
    if 0 <= x < W and 0 <= y < H and 0 <= z < L:
        idx[y, z, x] = P(s)

# ---------------- protection ----------------
nn = names()
prot_block = np.array([any(k in n for k in PROTECT_KEYS) for n in nn])[idx]
prot = np.zeros((L, W), bool)
ys, zs, xs = np.nonzero(prot_block)
for y, z, x in zip(ys, zs, xs):
    r = 4 if any(k in nn[idx[y, z, x]] for k in ('pressure_plate', 'portal', 'slime', 'end_gateway', 'crying_obsidian')) else 2
    prot[max(0, z - r):z + r + 1, max(0, x - r):x + r + 1] = True
keep = []
for k in filter(None, a.keep.split(';')):
    x, y, z = map(int, k.split(','))
    keep.append((x, y, z))
    prot[max(0, z - 4):z + 5, max(0, x - 4):x + 5] = True
import nbtlib as _nbt
_r = _nbt.load(a.schem); _r = _r.get('Schematic', _r)
ents = []
for e in _r.get('Entities', []):
    px, py, pz = [float(v) for v in e['Pos']]
    ents.append((px, py, pz, str(e['Id'])))
    x, z = int(px), int(pz)
    prot[max(0, z - 3):z + 4, max(0, x - 3):x + 4] = True
log['entities_kept_clear'] = len(ents)
region = np.ones((L, W), bool)
if a.region:
    region[:] = False
    x0, z0, x1, z1 = a.region
    region[z0:z1 + 1, x0:x1 + 1] = True

# ---------------- surface ----------------
sm, nn = scan.surface(idx, pal)
def topn(x, z):
    return nm(x, sm[z, x], z) if sm[z, x] >= 0 else ''
def is_pave(x, z):
    n = topn(x, z); return bool(n) and scan.pave(n)
FULLISH = lambda s: not any(k in s for k in ('stairs', 'slab', 'wall', 'fence', 'carpet', 'button', 'plate'))

def neighbour_pave_state(x, z, y, r=2):
    from collections import Counter
    c = Counter()
    for dz in range(-r, r + 1):
        for dx in range(-r, r + 1):
            xx, zz = x + dx, z + dz
            if 0 <= xx < W and 0 <= zz < L and sm[zz, xx] == y:
                s = st(xx, y, zz); n = schemlib.name(s)
                if scan.pave(n) and FULLISH(n) and n != 'bedrock' and not scan.FLOORBAN(n):
                    c[s] += 1
    return c.most_common(1)[0][0] if c else T['pave']

# ---------------- fixes ----------------
GROUNDLIKE = ('grass_block', 'moss_block', 'pale_moss_block', 'mycelium', 'green_concrete_powder', 'lime_concrete_powder', 'green_wool', 'lime_wool', 'green_terracotta', 'lime_terracotta', 'green_concrete', 'lime_concrete', 'podzol')
hedge_done = set()
def swap_hedge(x0, y0, z0):
    # a low bush/hedge turns pink as one piece; leaves that belong to a tree are trimmed instead
    stack, blob, seen, tree = [(x0, y0, z0)], [], {(x0, y0, z0)}, False
    while stack and len(blob) < 400:
        x, y, z = stack.pop()
        blob.append((x, y, z))
        for dx, dy, dz in ((1,0,0),(-1,0,0),(0,0,1),(0,0,-1),(0,1,0),(0,-1,0)):
            q = (x + dx, y + dy, z + dz)
            if q in seen or not (0 <= q[0] < W and 0 <= q[2] < L and 0 <= q[1] < H):
                continue
            seen.add(q)
            n = nm(*q)
            if n.endswith('_log') or n.endswith('_wood') or n.endswith('_stem'):
                tree = True
            elif n.endswith('_leaves') and n != 'cherry_leaves':
                if abs(q[1] - y0) <= 3:
                    stack.append(q)
                else:
                    tree = True
    if tree or len(blob) >= 400:
        setb(x0, y0, z0, 'minecraft:air')
        return
    for q in blob:
        setb(*q, 'minecraft:cherry_leaves[persistent=true]')

def green_swap(s):
    n = schemlib.name(s)
    if n.endswith('_leaves'):
        return 'minecraft:cherry_leaves[persistent=true]'
    if n in ('azalea', 'flowering_azalea'):
        return 'minecraft:air'
    if n in ('mossy_stone_bricks',): return s.replace('mossy_stone_bricks', 'stone_bricks')
    if n.startswith('mossy_'): return s.replace('mossy_', '', 1)
    if n in ('green_wool', 'lime_wool', 'green_concrete_powder', 'lime_concrete_powder', 'green_terracotta', 'lime_terracotta', 'green_concrete', 'lime_concrete'): return None  # terrain colour: handled like grass
    if n == 'green_carpet': return 'minecraft:red_carpet'
    if n == 'lime_carpet': return 'minecraft:white_carpet'
    if n.startswith('green_') and n not in ('green_glazed_terracotta',): return s.replace('green_', 'red_', 1)
    if n.startswith('lime_'): return s.replace('lime_', 'white_', 1)
    if n in ('green_glazed_terracotta', 'lime_glazed_terracotta'): return 'minecraft:red_glazed_terracotta'
    if n.startswith('oxidized_') or n.startswith('weathered_'): return s.replace('oxidized_', '', 1).replace('weathered_', '', 1)
    if n in ('emerald_block', 'slime_block'): return None
    if n in ('grass_block', 'moss_block', 'pale_moss_block'): return None
    if n == 'melon':
        return 'minecraft:cherry_leaves[persistent=true]'  # melons used as little bushes
    if n in ('emerald_block', 'slime_block', 'cactus', 'bamboo', 'sugar_cane'):
        return None
    if scan.PASSABLE(n) or n in ('vine', 'lily_pad', 'glow_lichen', 'moss_carpet', 'pale_moss_carpet', 'azalea', 'flowering_azalea', 'big_dripleaf', 'small_dripleaf'):
        return 'minecraft:air'  # plants, carpets, vines on paving
    return None

def fix_pass():
    global sm
    sm, _nn = scan.surface(idx, pal)
    findings, _, _ = scan.analyze(idx, pal, quiet=True)
    from collections import defaultdict
    checker_cells = []
    for kind, x, y, z, n in findings:
        if not region[z, x]:
            continue
        if kind == 'green_in_paving':
            log['fix_green_in_paving'] += 1
            if nm(x, y, z).endswith('_leaves'):
                swap_hedge(x, y, z); continue
            sw = green_swap(st(x, y, z))
            if sw:
                setb(x, y, z, sw); continue
            if nm(x, y, z) not in GROUNDLIKE:
                log.setdefault('left_alone', []).append([int(x), int(y), int(z), nm(x, y, z)]); continue
            setb(x, y, z, neighbour_pave_state(x, z, y))
            if y + 1 < H and scan.green(nm(x, y + 1, z)):
                setb(x, y + 1, z, 'minecraft:air')
                if y + 2 < H and nm(x, y + 2, z) in ('tall_grass', 'large_fern'):
                    setb(x, y + 2, z, 'minecraft:air')
        elif kind == 'green_on_paving':
            log['fix_green_on_paving'] += 1
            sw = green_swap(st(x, y, z))
            setb(x, y, z, sw if sw else 'minecraft:air')
            if y + 1 < H and nm(x, y + 1, z) in ('tall_grass', 'large_fern'):
                setb(x, y + 1, z, 'minecraft:air')
        elif kind == 'green_planter_in_paving':
            setb(x, y, z, 'minecraft:podzol[snowy=false]'); log.setdefault('fix_planters_to_podzol', 0); log['fix_planters_to_podzol'] += 1
            if y + 1 < H and scan.green(nm(x, y + 1, z)):
                setb(x, y + 1, z, 'minecraft:air')
                if y + 2 < H and nm(x, y + 2, z) in ('tall_grass', 'large_fern'):
                    setb(x, y + 2, z, 'minecraft:air')
        elif kind == 'blackstone_or_rnb_floor':
            s = st(x, y, z); n = schemlib.name(s)
            setb(x, y, z, s.replace(n, FLOOR_SWAP.get(n, 'stone_bricks'), 1)); log['fix_dark_floor'] += 1
        elif kind == 'light_on_roof':
            s0 = st(x, y, z); n0 = schemlib.name(s0)
            if n0 == 'end_rod':
                setb(x, y, z, s0.replace('end_rod', 'lightning_rod'))
            elif 'campfire' in n0:
                setb(x, y, z, s0.replace('lit=true', 'lit=false') if 'lit=' in s0 else s0 + '[lit=false]')
            elif any(k in n0 for k in ('lantern', 'torch', 'candle')) and 'sea_lantern' not in n0:
                setb(x, y, z, 'minecraft:air')
            else:
                setb(x, y, z, 'minecraft:stone_bricks')
            log.setdefault('fix_light_on_roof', 0); log['fix_light_on_roof'] += 1
        elif kind == 'bedrock_surface':
            checker_cells.append(('bed', x, y, z))
        elif kind == 'checkerboard':
            checker_cells.append(('chk', x, y, z))
    # bedrock: replace whole visible bedrock (surface and the exposed sides above y=0 of the frame) with nearby paving
    bed = [(x, y, z) for k, x, y, z in checker_cells if k == 'bed']
    for x, y, z in bed:
        setb(x, y, z, neighbour_pave_state(x, z, y, r=4)); log['fix_bedrock'] += 1
    # checkerboards: dominant material, 12% of the other at random (no pattern)
    groups = defaultdict(list)
    for k, x, y, z in checker_cells:
        if k == 'chk':
            groups[y].append((x, z))
    for y, cells in groups.items():
        from collections import Counter
        c = Counter(st(x, y, z) for x, z in cells)
        mats = [m for m, _ in c.most_common(2)]
        for x, z in cells:
            setb(x, y, z, mats[0] if len(mats) == 1 or rnd.random() > 0.12 else mats[1]); log['fix_checkerboard'] += 1

    return len(findings)

for _pass in range(8):
    _n = fix_pass(); print("pass", _pass, _n)
    if _n == 0:
        break

# tree beds: a small grass bed (<= 60 cells) holding a tree, set in or beside paving, becomes podzol + flowers
_n = 0
_done = set()
_sm0, _ = scan.surface(idx, pal)
def _isg(x, y, z):
    return 0 <= x < W and 0 <= z < L and nm(x, y, z) in GROUNDLIKE and nm(x, y, z) != 'podzol' and (y + 1 >= H or nm(x, y + 1, z) not in ('grass_block', 'dirt', 'stone'))
for z0 in range(L):
    for x0 in range(W):
        if not region[z0, x0]:
            continue
        # find a log standing on grass in this column
        for y0 in range(1, H - 1):
            if nm(x0, y0, z0).endswith('_log') and (nm(x0, y0 - 1, z0) in GROUNDLIKE or nm(x0, y0 - 1, z0) == 'dirt'):
                gy = y0 - 1
                break
        else:
            continue
        # the bed: grass cells at gy connected to the trunk's neighbours
        bed, stack = [], [(x0 + dx, z0 + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))]
        seen = set(stack) | {(x0, z0)}
        big = False
        while stack:
            x, z = stack.pop()
            if not _isg(x, gy, z):
                continue
            bed.append((x, z))
            if len(bed) > 60:
                big = True; break
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                q = (x + dx, z + dz)
                if q not in seen:
                    seen.add(q); stack.append(q)
        if big or not bed or (x0, gy, z0) in _done:
            continue
        # only beds that touch paving
        near = any(0 <= x + dx < W and 0 <= z + dz < L and scan.pave(nm(x + dx, gy + dy, z + dz))
                   for x, z in bed for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)) for dy in (0, 1))
        if not near:
            continue
        _done.add((x0, gy, z0))
        for x, z in bed:
            setb(x, gy, z, 'minecraft:podzol[snowy=false]'); _n += 1
            if gy + 1 < H and scan.green(nm(x, gy + 1, z)) and not nm(x, gy + 1, z).endswith('_leaves'):
                setb(x, gy + 1, z, 'minecraft:air')
            if gy + 1 < H and nm(x, gy + 1, z) == 'air' and rnd.random() < 0.7:
                setb(x, gy + 1, z, rnd.choice(FLOWERS))
log['fix_bed_grass_under_trees'] = _n
# recompute surface after fixes
sm, nn = scan.surface(idx, pal)
nn = names()
light_mask = np.array([scan.light(n) for n in nn])[idx]
lights = list(zip(*np.nonzero(light_mask)))  # (y,z,x)

def air(x, y, z):
    return 0 <= x < W and 0 <= z < L and 0 <= y < H and nm(x, y, z) in ('air', 'cave_air', 'structure_void')

# ---------------- lamp posts ----------------
pave_mask = np.zeros((L, W), bool)
for z in range(L):
    for x in range(W):
        if sm[z, x] >= 0 and scan.pave(nn[idx[sm[z, x], z, x]]) and region[z, x]:
            pave_mask[z, x] = True
def grounded(x, y, z, k=4):
    # real paving sits on solid fill; roofs and decks have rooms or air under them
    for d in range(1, k + 1):
        if y - d < 0:
            return True
        if nm(x, y - d, z) in ('air', 'cave_air', 'water') or scan.PASSABLE(nm(x, y - d, z)):
            return False
    return True
cands = []
for z in range(2, L - 2):
    for x in range(2, W - 2):
        if not pave_mask[z, x] or prot[z, x]:
            continue
        y = sm[z, x]
        n = nn[idx[y, z, x]]
        if 'stairs' in n or 'slab' in n and 'type=top' not in st(x, y, z) and 'type=double' not in st(x, y, z):
            continue
        win = pave_mask[z - 2:z + 3, x - 2:x + 3] & (np.abs(sm[z - 2:z + 3, x - 2:x + 3] - y) <= 0)
        if win.sum() < 14:
            continue
        if not all(air(x, y + k, z) for k in range(1, 7)) or not grounded(x, y, z):
            continue
        # edge score: number of non-paving or step cells in the 3x3 ring
        ring = pave_mask[z - 1:z + 2, x - 1:x + 2] & (sm[z - 1:z + 2, x - 1:x + 2] == y)
        edge = 9 - ring.sum()
        # outer edge at distance 2 also counts (we keep 1 block from the very edge so posts don't sit on borders)
        edge2 = 25 - win.sum()
        score = (edge2 > 0) * 2 + (edge > 0) - (edge > 2) * 3
        cands.append((score, rnd.random(), x, y, z))
cands.sort(key=lambda c: (-c[0], c[1]))
posts = []
SP = a.post_spacing
for score, _, x, y, z in cands:
    if any((x - px) ** 2 + (z - pz) ** 2 < SP * SP for px, py, pz, _ in posts):
        continue
    if any((x - lx) ** 2 + (z - lz) ** 2 < 36 and abs(y - ly) < 8 for ly, lz, lx in lights):
        continue
    # arm toward the most open side
    best, bdir = -1, None
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        cnt = sum(1 for k in range(1, 4) if 0 <= x + dx * k < W and 0 <= z + dz * k < L and pave_mask[z + dz * k, x + dx * k] and sm[z + dz * k, x + dx * k] == y)
        if cnt > best and air(x + dx, y + 4, z + dz) and air(x + dx, y + 3, z + dz) and air(x + dx, y + 5, z + dz):
            best, bdir = cnt, (dx, dz)
    posts.append((x, y, z, bdir))
# ---------------- cherry planters on big open plazas ----------------
log['cherry_planters'] = []
trees = []
for score, _, x, y, z in ([] if a.no_planters else sorted(cands, key=lambda c: c[1])):
    if x < 6 or z < 6 or x >= W - 6 or z >= L - 6:
        continue
    win = pave_mask[z - 4:z + 5, x - 4:x + 5] & (sm[z - 4:z + 5, x - 4:x + 5] == y)
    if win.sum() < 81 or prot[z - 4:z + 5, x - 4:x + 5].any():
        continue
    if not all(grounded(x + dx, y, z + dz) for dx in (-2, 0, 2) for dz in (-2, 0, 2)):
        continue
    if not all(air(x + dx, y + k, z + dz) for dx in range(-3, 4) for dz in range(-3, 4) for k in range(1, 11)):
        continue
    if any((x - tx) ** 2 + (z - tz) ** 2 < a.tree_spacing ** 2 for tx, ty, tz in trees):
        continue
    if any((x - px) ** 2 + (z - pz) ** 2 < 25 for px, py, pz, _ in posts):
        continue
    if any((x - lx) ** 2 + (z - lz) ** 2 < 16 and abs(y - ly) < 10 for ly, lz, lx in lights):
        continue
    trees.append((x, y, z))
for x, y, z in trees:
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if max(abs(dx), abs(dz)) == 2:
                setb(x + dx, y + 1, z + dz, T['rim'])
            else:
                setb(x + dx, y + 1, z + dz, 'minecraft:podzol[snowy=false]')
                if (dx, dz) != (0, 0):
                    setb(x + dx, y + 2, z + dz, rnd.choice(FLOWERS))
    for k in range(2, 7):
        setb(x, y + k, z, 'minecraft:cherry_log[axis=y]')
    cy = y + 7
    for dx in range(-3, 4):
        for dy in range(-2, 3):
            for dz in range(-3, 4):
                r = (dx * dx + dz * dz) / 9.0 + (dy * dy) / 4.0
                if r <= 1.0 and not (dx == 0 and dz == 0 and dy < 0) and (r < 0.75 or rnd.random() < 0.6):
                    if air(x + dx, cy + dy, z + dz):
                        setb(x + dx, cy + dy, z + dz, 'minecraft:cherry_leaves[persistent=true]')
    log['cherry_planters'].append([int(x), int(y) + 1, int(z)])

FACE = {(1, 0): 'east', (-1, 0): 'west', (0, 1): 'south', (0, -1): 'north'}
for i, (x, y, z, bdir) in enumerate(posts):
    setb(x, y + 1, z, T['base'] + '[up=true]')
    setb(x, y + 2, z, T['shaft'])
    setb(x, y + 3, z, T['shaft'])
    if bdir and i % 2 == 0:
        f = FACE[bdir]; back = FACE[(-bdir[0], -bdir[1])]
        setb(x, y + 4, z, T['shaft'] + f'[{f}=true]')
        setb(x + bdir[0], y + 4, z + bdir[1], T['shaft'] + f'[{back}=true]')
        setb(x + bdir[0], y + 3, z + bdir[1], 'minecraft:lantern[hanging=true]')
        setb(x, y + 5, z, T['top'])
    else:
        setb(x, y + 4, z, T['top'])
    log['lamp_posts'].append([int(x), int(y) + 1, int(z)])

# ---------------- wall banners ----------------
PAT = {'red': [('black', 'minecraft:border'), ('black', 'minecraft:rhombus'), ('red', 'minecraft:circle')],
       'black': [('red', 'minecraft:border'), ('red', 'minecraft:stripe_middle'), ('red', 'minecraft:triangles_bottom')]}
banners = []
if not a.no_banners:
    bc = []
    for z in range(1, L - 1):
        for x in range(1, W - 1):
            if not pave_mask[z, x] or prot[z, x]:
                continue
            y = sm[z, x]
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                wx, wz = x + dx, z + dz
                wall = True
                for k in range(1, 5):
                    n = nm(wx, y + k, wz) if y + k < H else 'air'
                    if n in ('air', 'cave_air') or any(b in n for b in SOLIDWALL_BAD) or scan.light(n):
                        wall = False; break
                if not wall or not air(x, y + 3, z) or not air(x, y + 2, z) or not air(x, y + 1, z) or not grounded(x, y, z):
                    continue
                bc.append((rnd.random(), x, y, z, dx, dz))
    bc.sort()
    BS = a.banner_spacing
    for _, x, y, z, dx, dz in bc:
        if any((x - bx) ** 2 + (z - bz) ** 2 < BS * BS for bx, by, bz, _ in banners):
            continue
        if any((x - px) ** 2 + (z - pz) ** 2 < 9 for px, py, pz, _ in posts):
            continue
        banners.append((x, y, z, FACE[(-dx, -dz)]))
    for i, (x, y, z, facing) in enumerate(banners):
        col = T['banners'][i % 2]
        setb(x, y + 3, z, f'minecraft:{col}_wall_banner[facing={facing}]')
        bes_new.append((x, y + 3, z, col))
        log['banners'].append([int(x), int(y) + 3, int(z), col])

# ---------------- flowers beside paving ----------------
for z in range(3, L - 3):
    for x in range(3, W - 3):
        if not region[z, x] or sm[z, x] < 0:
            continue
        y = sm[z, x]
        g = nm(x, y, z)
        if prot[z, x] and g != 'podzol':
            continue
        if g not in ('grass_block', 'podzol') or not air(x, y + 1, z):
            continue
        near = pave_mask[z - 3:z + 4, x - 3:x + 4].any()
        if g == 'grass_block' and (not near or pave_mask[z - 1:z + 2, x - 1:x + 2].sum() >= 2):
            continue
        if rnd.random() < (0.97 if g == 'podzol' else a.flower_chance):
            if rnd.random() < (0.3 if g == 'podzol' else 0.12) and air(x, y + 2, z):
                setb(x, y + 1, z, 'minecraft:rose_bush[half=lower]'); setb(x, y + 2, z, 'minecraft:rose_bush[half=upper]')
            else:
                setb(x, y + 1, z, rnd.choice(FLOWERS))
            log['flowers'] += 1

# ---------------- output ----------------
changed = idx != orig
print({k: (len(v) if isinstance(v, list) else v) for k, v in log.items()}, 'changed blocks', int(changed.sum()))
ys, zs, xs = np.nonzero(changed)
if len(ys):
    y0, y1, z0, z1, x0, x1 = ys.min(), ys.max(), zs.min(), zs.max(), xs.min(), xs.max()
    sub = idx[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1].copy()
    SV = P('minecraft:structure_void')
    sub[~changed[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1]] = SV
    bes = []
    for x, y, z, col in bes_new:
        bes.append(Compound({'Id': String('minecraft:banner'), 'Pos': IntArray([int(x - x0), int(y - y0), int(z - z0)]),
                             'patterns': List[Compound]([Compound({'color': String(c), 'pattern': String(p)}) for c, p in PAT[col]])}))
    origin = a.origin or [0, 0, 0]
    wmin = [origin[0] + int(x0), origin[1] + int(y0), origin[2] + int(z0)]
    schemlib.save(a.out + '-patch.schem', sub, pal, weoffset=(0, 0, 0), bes=bes, offset=wmin)
    log['patch'] = dict(file=os.path.basename(a.out + '-patch.schem'), world_min_corner=wmin, size=[int(x1 - x0 + 1), int(y1 - y0 + 1), int(z1 - z0 + 1)],
                        changed_blocks=int(changed.sum()), schem_index_min=[int(x0), int(y0), int(z0)])
schemlib.save(a.out + '-full.schem', idx, pal)
log['origin'] = a.origin
json.dump(log, open(a.out + '-report.json', 'w'), indent=1)
scan.analyze(idx, pal, out_map=a.out + '-scan.png', out_json=a.out + '-scan.json', label='AFTER')
