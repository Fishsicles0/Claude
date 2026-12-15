"""Banned-block scan for spawn decor (John's rules).
usage: scan.py file.schem [--json out.json] [--map out.png] [--region x0 z0 x1 z1]
Reports: green blocks on/in paving, moss anywhere walkable, blackstone / red nether brick floors,
checkerboards (2-block alternating floor patterns), bedrock road edges, lights on roofs."""
import sys, os, json, argparse, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import schemlib
from PIL import Image

GREEN_EXACT = {'grass_block', 'moss_block', 'moss_carpet', 'short_grass', 'tall_grass', 'fern', 'large_fern', 'vine', 'lily_pad',
               'azalea', 'flowering_azalea', 'big_dripleaf', 'big_dripleaf_stem', 'small_dripleaf', 'slime_block', 'emerald_block',
               'sea_pickle', 'kelp', 'kelp_plant', 'seagrass', 'tall_seagrass', 'cactus', 'sugar_cane', 'bamboo', 'melon',
               'glow_lichen', 'pale_moss_block', 'pale_moss_carpet', 'oxidized_copper', 'weathered_copper', 'oxidized_cut_copper',
               'weathered_cut_copper', 'green_glazed_terracotta', 'lime_glazed_terracotta', 'short_dry_grass', 'tall_dry_grass', 'bush',
               'leaf_litter', 'mangrove_roots', 'mossy_cobblestone', 'mossy_stone_bricks', 'pink_petals', 'wildflowers', 'firefly_bush'}
def green(n):
    return (n in GREEN_EXACT or n.startswith('green_') or n.startswith('lime_') or n.startswith('mossy_')
            or n.endswith('_leaves') and n not in ('cherry_leaves',) or 'moss' in n or n.startswith('oxidized_') or n.startswith('weathered_'))
PAVE_KEYS = ('brick', 'stone', 'andesite', 'diorite', 'granite', 'deepslate', 'tuff', 'path', 'cobble', 'concrete', 'terracotta',
             'planks', 'smooth', 'polished', 'tiles', 'slab', 'stairs', 'quartz', 'sandstone', 'blackstone', 'calcite', 'gravel', 'mud_bricks',
             'packed_mud', 'wool', 'basalt', 'prismarine', 'purpur', 'copper', 'dripstone_block')
NOT_PAVE = ('concrete_powder', 'stone_button', 'pressure_plate', 'stonecutter', 'grindstone', 'lodestone', 'wall', 'redstone', 'glowstone')
def pave(n):
    return any(k in n for k in PAVE_KEYS) and not any(k in n for k in NOT_PAVE) and not green(n)
LIGHT = ('lantern', 'torch', 'lamp', 'glowstone', 'sea_lantern', 'shroomlight', 'end_rod', 'campfire', 'froglight', 'candle', 'jack_o_lantern', 'beacon')
def light(n):
    return any(k in n for k in LIGHT) and 'pumpkin' not in n.replace('jack_o_lantern', '')
ROOF = lambda n: n.endswith('_stairs') or n.endswith('_slab') or 'tiles' in n or 'shingle' in n
FLOORBAN = lambda n: n in ('blackstone', 'polished_blackstone', 'polished_blackstone_bricks', 'cracked_polished_blackstone_bricks',
                         'chiseled_polished_blackstone', 'gilded_blackstone', 'red_nether_bricks', 'red_nether_brick_slab', 'red_nether_brick_stairs',
                         'polished_blackstone_slab', 'polished_blackstone_brick_slab', 'blackstone_slab')
PASSABLE = lambda n: n in ('air', 'cave_air', 'void_air', 'structure_void', 'light') or any(k in n for k in (
    'carpet', 'button', 'pressure_plate', 'torch', 'flower', 'sapling', 'short_grass', 'tall_grass', 'fern', 'rail', 'sign', 'banner',
    'poppy', 'dandelion', 'tulip', 'orchid', 'allium', 'azure', 'daisy', 'cornflower', 'lily_of', 'rose', 'snow', 'petals', 'vine', 'lichen', 'dead_bush', 'bush', 'leaf_litter'))


def surface(idx, pal):
    """Top walkable block per column: highest block with headroom (2 passable above). Returns y map (-1 none)."""
    names = np.array([schemlib.name(p) for p in pal])
    pas = np.array([PASSABLE(n) for n in names])[idx]
    H, L, W = idx.shape
    sm = np.full((L, W), -1)
    for y in range(H - 3, -1, -1):
        cand = (~pas[y]) & pas[y + 1] & pas[y + 2] & (sm < 0)
        sm[cand] = y
    return sm, names


def run(path, region=None, out_json=None, out_map=None, quiet=False):
    d = schemlib.load(path)
    return analyze(d['idx'], d['pal'], region, out_json, out_map, quiet, os.path.basename(path))


def analyze(idx, pal, region=None, out_json=None, out_map=None, quiet=False, label=''):
    if region:
        x0, z0, x1, z1 = region
        idx = idx[:, z0:z1 + 1, x0:x1 + 1]
    H, L, W = idx.shape
    sm, names = surface(idx, pal)
    zz, xx = np.nonzero(sm >= 0)
    top = np.full((L, W), '', dtype=object)
    for z, x in zip(zz, xx):
        top[z, x] = names[idx[sm[z, x], z, x]]
    ispave = np.vectorize(lambda n: bool(n) and pave(n))(top)
    isgreen = np.vectorize(lambda n: bool(n) and green(n))(top)
    # what sits on top of the surface (carpet, plants)
    above = np.full((L, W), '', dtype=object)
    for z, x in zip(zz, xx):
        if sm[z, x] + 1 < H:
            above[z, x] = names[idx[sm[z, x] + 1, z, x]]
    greenabove = np.vectorize(lambda n: bool(n) and green(n))(above)
    # green in paving: green surface with >=2 paving neighbours (4-dir) at similar height, or green on top of paving
    findings = []
    def nb(z, x):
        for dz, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if 0 <= z + dz < L and 0 <= x + dx < W:
                yield z + dz, x + dx
    # natural ground (grass/moss blocks): a gap in paving = small green patch mostly ringed by paving, or a cell with 3+ paving sides
    ground = np.vectorize(lambda n: n in ('grass_block', 'moss_block', 'pale_moss_block', 'mycelium', 'green_concrete_powder', 'lime_concrete_powder', 'green_wool', 'lime_wool', 'green_terracotta', 'lime_terracotta', 'green_concrete', 'lime_concrete'))(top)
    seen = np.zeros((L, W), bool)
    for z0, x0 in zip(*np.nonzero(isgreen & ground)):
        if seen[z0, x0]:
            continue
        comp, stack = [], [(z0, x0)]; seen[z0, x0] = True
        while stack:
            z, x = stack.pop(); comp.append((z, x))
            for a, b in nb(z, x):
                if not seen[a, b] and isgreen[a, b] and ground[a, b] and abs(sm[a, b] - sm[z, x]) <= 1:
                    seen[a, b] = True; stack.append((a, b))
        border = pv = 0
        for z, x in comp:
            for a, b in nb(z, x):
                tn = top[a, b]
                if (a, b) not in comp and not isgreen[a, b] and tn not in ('podzol', 'dirt', 'coarse_dirt', 'rooted_dirt', 'farmland') \
                        and not tn.endswith('_leaves') and not tn.endswith('_log') and not tn.endswith('_wood') and tn != '':
                    border += 1
                    if ispave[a, b] and abs(sm[a, b] - sm[z, x]) <= 1:
                        pv += 1
        small_gap = len(comp) <= 12 and border and pv / border >= 0.6
        planter = (not small_gap) and len(comp) <= 160 and border and pv / border >= 0.6
        if planter:
            for z, x in comp:
                findings.append(('green_planter_in_paving', int(x), int(sm[z, x]), int(z), top[z, x]))
            continue
        for z, x in comp:
            n = sum(1 for a, b in nb(z, x) if ispave[a, b] and abs(sm[a, b] - sm[z, x]) <= 1)
            if small_gap or n >= 3 or 'moss' in top[z, x]:
                findings.append(('green_in_paving', int(x), int(sm[z, x]), int(z), top[z, x]))
    for z, x in zip(*np.nonzero(isgreen & ~ground)):
        tn = top[z, x]
        natural = tn.endswith('_leaves') or tn in ('vine', 'short_grass', 'tall_grass', 'fern', 'large_fern', 'bush', 'sugar_cane', 'bamboo', 'cactus', 'lily_pad', 'kelp', 'kelp_plant', 'seagrass', 'tall_seagrass')
        if natural:
            n = sum(1 for a, b in nb(z, x) if ispave[a, b] and abs(sm[a, b] - sm[z, x]) <= 1)
        else:  # building material in green (wool, concrete, terracotta...): banned anywhere near paving
            win = ispave[max(0, z - 2):z + 3, max(0, x - 2):x + 3] & (np.abs(sm[max(0, z - 2):z + 3, max(0, x - 2):x + 3] - sm[z, x]) <= 1)
            n = 2 if win.any() else 0
        if n >= 2:
            findings.append(('green_in_paving', int(x), int(sm[z, x]), int(z), top[z, x]))
    for z, x in zip(*np.nonzero(greenabove & ispave)):
        findings.append(('green_on_paving', int(x), int(sm[z, x]) + 1, int(z), above[z, x]))
    fb = np.vectorize(lambda n: bool(n) and FLOORBAN(n))(top)
    for z, x in zip(*np.nonzero(fb)):
        findings.append(('blackstone_or_rnb_floor', int(x), int(sm[z, x]), int(z), top[z, x]))
    # checkerboard: 2x2 alternating pattern of two different paving blocks, repeated (>=3x3 window)
    chk = np.zeros((L, W), bool)
    for z in range(L - 2):
        for x in range(W - 2):
            if not ispave[z, x]:
                continue
            a, b = top[z, x], top[z, x + 1]
            if a == b or not b:
                continue
            ok = True
            for i in range(3):
                for j in range(3):
                    want = a if (i + j) % 2 == 0 else b
                    if top[z + i, x + j] != want or sm[z + i, x + j] != sm[z, x]:
                        ok = False; break
                if not ok:
                    break
            if ok:
                chk[z:z + 3, x:x + 3] = True
    for z, x in zip(*np.nonzero(chk)):
        findings.append(('checkerboard', int(x), int(sm[z, x]), int(z), top[z, x]))
    # bedrock anywhere at surface
    for z, x in zip(*np.nonzero(top == 'bedrock')):
        findings.append(('bedrock_surface', int(x), int(sm[z, x]), int(z), 'bedrock'))
    # lights on roofs: a light whose supporting block below is a roof-type block more than 4 above the local surface
    ys, zs, xs = np.nonzero(np.array([light(n) for n in names])[idx])
    for y, z, x in zip(ys, zs, xs):
        n = names[idx[y, z, x]]
        if 'hanging=true' in pal[idx[y, z, x]] or 'lit=false' in pal[idx[y, z, x]] or y == 0 or 'wall_' in n:
            continue
        if (~np.array([PASSABLE(m) for m in names[idx[y + 1:, z, x]]])).any() if y + 1 < H else False:
            continue  # something above it: it's indoors or under an eave, not a lamp on a roof
        below = names[idx[y - 1, z, x]]
        s = sm[z, x]
        # walk down the support column (posts: fences/walls) to what it stands on
        yy = y - 1
        while yy > 0 and any(k in names[idx[yy, z, x]] for k in ('fence', 'wall', 'chain', 'bars')) :
            yy -= 1
        high = yy > np.median(sm[max(0, z - 8):z + 9, max(0, x - 8):x + 9]) + 3
        roof = ROOF(names[idx[yy, z, x]]) and 'wall' not in names[idx[yy, z, x]]
        hollow = any(names[idx[yy - k, z, x]] in ('air', 'cave_air') for k in range(1, 5) if yy - k >= 0)
        if high and (roof or hollow):
            findings.append(('light_on_roof', int(x), int(y), int(z), n))
    from collections import Counter
    c = Counter(f[0] for f in findings)
    if not quiet:
        print(label, dict(c))
    if out_json:
        json.dump(findings, open(out_json, 'w'))
    if out_map:
        T = 4
        img = np.zeros((L * T, W * T, 3), np.uint8)
        base = np.where(sm >= 0, 60 + (sm * 120 // max(1, H)), 15).astype(np.uint8)
        img[:] = np.repeat(np.repeat(base, T, 0), T, 1)[..., None]
        img[np.repeat(np.repeat(ispave, T, 0), T, 1)] = (110, 110, 120)
        col = {'green_in_paving': (40, 255, 40), 'green_on_paving': (180, 255, 60), 'blackstone_or_rnb_floor': (255, 40, 40),
               'checkerboard': (255, 220, 0), 'green_planter_in_paving': (0, 140, 0), 'bedrock_surface': (255, 0, 255), 'light_on_roof': (0, 200, 255)}
        for k, x, y, z, n in findings:
            img[z * T:(z + 1) * T, x * T:(x + 1) * T] = col[k]
        Image.fromarray(img).save(out_map)
    return findings, sm, top


if __name__ == '__main__':
    ap = argparse.ArgumentParser(); ap.add_argument('schem'); ap.add_argument('--json'); ap.add_argument('--map')
    ap.add_argument('--region', type=int, nargs=4)
    a = ap.parse_args()
    run(a.schem, a.region, a.json, a.map)
