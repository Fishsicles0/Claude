"""Paving accents (John, Dec 15: "every so often blocks in a pattern" along the paths).
On straight roads 3-12 wide, every --every blocks lay one flush band across the road:
  3 rows: polished andesite frame rows, a smooth stone core row with a chiseled stone brick centre (spawn palette only)
  (one row only, so never a checkerboard). Slabs stay slabs of the same half (smooth stone / polished andesite slab), stairs and
  anything else are left alone, so nothing changes height and nobody trips. Plazas (wider than 12) and diagonal paths are skipped.
usage: accents.py base_full.schem out --origin X Y Z [--every 12] [--ymax-road N] [--ymax N]"""
import sys, os, json, argparse, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import schemlib, scan
ap = argparse.ArgumentParser()
ap.add_argument('schem'); ap.add_argument('out')
ap.add_argument('--origin', type=int, nargs=3, default=[0, 0, 0])
ap.add_argument('--every', type=int, default=12)
ap.add_argument('--ymax-road', type=int, default=None)
ap.add_argument('--min-w', type=int, default=3)
ap.add_argument('--max-w', type=int, default=12)
ap.add_argument('--min-len', type=int, default=10)
ap.add_argument('--regions', default='', help='x0,z0,x1,z1;... only lay bands inside these boxes')
a = ap.parse_args()
d = schemlib.load(a.schem)
idx = d['idx'].astype(np.int64).copy(); pal = list(d['pal']); pid = {p: i for i, p in enumerate(pal)}
def P(s):
    s = s if s.startswith('minecraft:') else 'minecraft:' + s
    if s not in pid:
        pid[s] = len(pal); pal.append(s)
    return pid[s]
orig = idx.copy(); H, L, W = idx.shape
nn = np.array([schemlib.name(p) for p in pal])
SKIP = ('air', 'fence', 'chain', 'lantern', 'leaves', 'banner', 'cobweb', 'vine', 'torch', 'carpet', 'rod', 'bars', 'pane', 'flower', 'poppy',
        'tulip', 'daisy', 'bluet', 'lily', 'rose', 'short_grass', 'tall_grass', 'fern', 'bush', 'sapling', 'wall', 'lightning')
S = np.array([any(k in n for k in SKIP) for n in nn])[idx]
sm = np.full((L, W), -1, int)
for z in range(L):
    for x in range(W):
        c = np.nonzero(~S[:, z, x])[0]
        sm[z, x] = c.max() if len(c) else -1
ROADK = ('stone_brick', 'polished_andesite', 'smooth_stone', 'cobblestone', 'polished', 'packed_mud', 'mud_brick', 'tiles', 'bricks')
def road(x, z):
    if not (0 <= x < W and 0 <= z < L) or sm[z, x] < 0:
        return False
    y = sm[z, x]
    if a.ymax_road is not None and y > a.ymax_road:
        return False
    n = nn[idx[y, z, x]]
    st = pal[idx[y, z, x]]
    if 'stairs' in n or ('slab' in n and 'type=top' in st) or scan.green(n) or scan.FLOORBAN(n):
        return False
    return any(k in n for k in ROADK) and scan.pave(n) and 'wall' not in n
R = np.array([[road(x, z) for x in range(W)] for z in range(L)])
REG = np.ones((L, W), bool)
if a.regions:
    REG[:] = False
    for r_ in filter(None, a.regions.split(';')):
        x0_, z0_, x1_, z1_ = map(int, r_.split(','))
        REG[z0_:z1_ + 1, x0_:x1_ + 1] = True
log = dict(bands=0, cells=0)
done = set()
def runx(x, z):
    x0 = x
    while x0 - 1 >= 0 and R[z, x0 - 1] and abs(sm[z, x0 - 1] - sm[z, x0]) <= 1: x0 -= 1
    x1 = x
    while x1 + 1 < W and R[z, x1 + 1] and abs(sm[z, x1 + 1] - sm[z, x1]) <= 1: x1 += 1
    return x0, x1
def runz(x, z):
    z0 = z
    while z0 - 1 >= 0 and R[z0 - 1, x] and abs(sm[z0 - 1, x] - sm[z0, x]) <= 1: z0 -= 1
    z1 = z
    while z1 + 1 < L and R[z1 + 1, x] and abs(sm[z1 + 1, x] - sm[z1, x]) <= 1: z1 += 1
    return z0, z1
FULL = {'frame': 'polished_andesite', 'core': 'smooth_stone', 'mid': 'chiseled_stone_bricks'}
SLAB = {'frame': 'polished_andesite_slab', 'core': 'smooth_stone_slab', 'mid': 'smooth_stone_slab'}
def lay_row(cells, row):
    n = len(cells); mid = n // 2
    for i, (x, z) in enumerate(cells):
        y = sm[z, x]; st = pal[idx[y, z, x]]; nm_ = nn[idx[y, z, x]]
        kind = row if row == 'frame' else ('mid' if i == mid else 'core')
        if 'slab' in nm_ and 'type=double' not in st:
            blk = SLAB[kind] + '[type=bottom,waterlogged=false]'
        else:
            blk = FULL[kind]
        idx[y, z, x] = P(blk); log['cells'] += 1
def band(axis, x0, x1, z):
    """axis 'x': the band runs along x at row z (road runs along z); 'z': band runs along z at column x0..x1=z0..z1, x=z"""
    rows = []
    for k, row in ((-1, 'frame'), (0, 'core'), (1, 'frame')):
        if axis == 'x':
            zz = z + k
            if not (0 <= zz < L):
                return False
            # this row's own road run through the band centre
            cx = (x0 + x1) // 2
            if not R[zz, cx]:
                return False
            a0, a1 = runx(cx, zz)
            if abs((a1 - a0) - (x1 - x0)) > 2:
                return False
            rows.append(([(xx, zz) for xx in range(a0, a1 + 1)], row))
        else:
            xx = z + k
            if not (0 <= xx < W):
                return False
            cz = (x0 + x1) // 2
            if not R[cz, xx]:
                return False
            a0, a1 = runz(xx, cz)
            if abs((a1 - a0) - (x1 - x0)) > 2:
                return False
            rows.append(([(xx, zz) for zz in range(a0, a1 + 1)], row))
    for cells, row in rows:
        lay_row(cells, row)
    return True
def lay(cells):
    pass
for z in range(L):
    for x in range(W):
        if not R[z, x] or (x, z) in done or not REG[z, x]:
            continue
        # road running along z: crossing row along x is narrow, the road goes on along z
        x0, x1 = runx(x, z); w = x1 - x0 + 1
        if a.min_w <= w <= a.max_w and z % a.every == 0 and x == x0:
            cx = (x0 + x1) // 2
            z0, z1 = runz(cx, z)
            if z1 - z0 + 1 >= a.min_len and z - z0 >= 3 and z1 - z >= 3 and all(R[z, xx] for xx in range(x0, x1 + 1)):
                # edges of the band must touch a non-road cell (a real road side), not more road
                if not R[z, x0 - 1] if x0 - 1 >= 0 else True:
                    if not (x1 + 1 < W and R[z, x1 + 1]):
                        if band('x', x0, x1, z):
                            log['bands'] += 1
                            done.update((xx, zz) for xx in range(x0 - 2, x1 + 3) for zz in (z - 1, z, z + 1))
        z0, z1 = runz(x, z); w = z1 - z0 + 1
        if a.min_w <= w <= a.max_w and x % a.every == 0 and z == z0:
            cz = (z0 + z1) // 2
            xa, xb = runx(x, cz)
            if xb - xa + 1 >= a.min_len and x - xa >= 3 and xb - x >= 3 and all(R[zz, x] for zz in range(z0, z1 + 1)):
                if not (z0 - 1 >= 0 and R[z0 - 1, x]) and not (z1 + 1 < L and R[z1 + 1, x]):
                    if not any((x, zz) in done for zz in range(z0, z1 + 1)):
                        if band('z', z0, z1, x):
                            log['bands'] += 1
                            done.update((xx, zz) for zz in range(z0 - 2, z1 + 3) for xx in (x - 1, x, x + 1))
changed = idx != orig
print(log, int(changed.sum()))
ys, zs, xs = np.nonzero(changed)
if len(ys):
    y0, y1, z0, z1, x0, x1 = ys.min(), ys.max(), zs.min(), zs.max(), xs.min(), xs.max()
    sub = idx[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1].copy()
    sub[~changed[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1]] = P('minecraft:structure_void')
    wmin = [a.origin[0] + int(x0), a.origin[1] + int(y0), a.origin[2] + int(z0)]
    schemlib.save(a.out + '-patch.schem', sub, pal, offset=wmin)
    log['patch'] = dict(world_min_corner=wmin, size=[int(x1 - x0 + 1), int(y1 - y0 + 1), int(z1 - z0 + 1)], changed_blocks=int(changed.sum()))
schemlib.save(a.out + '-full.schem', idx, pal)
json.dump(log, open(a.out + '-report.json', 'w'), indent=1)
scan.analyze(idx, pal, out_map=a.out + '-scan.png', out_json=a.out + '-scan.json', label='ACCENTS')
