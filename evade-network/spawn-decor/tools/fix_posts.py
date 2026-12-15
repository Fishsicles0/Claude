"""Move lamp posts out of roads and plazas (John, Dec 15: round-1 posts stood in the middle of the road).
Takes the round-1 posts out (every post block goes back to what the pre-decor live save had there), then puts new posts
ONLY on road edges: on the paving cell right against a curb, wall or verge, on straight edges, with the arm and its
hanging lantern reaching over the road edge. The middle of every road and plaza stays clear.
usage: fix_posts.py pre_decor.schem current_full.schem round1_report.json theme out --origin X Y Z [--keep ...] [--ymax N]
Writes <out>-patch.schem (changed blocks only, rest structure_void, Offset = world min), -full.schem, -report.json, -scan."""
import sys, os, json, argparse, random, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import schemlib, scan, nbtlib

ap = argparse.ArgumentParser()
ap.add_argument('pre'); ap.add_argument('cur'); ap.add_argument('report'); ap.add_argument('theme'); ap.add_argument('out')
ap.add_argument('--origin', type=int, nargs=3, default=[0, 0, 0])
ap.add_argument('--keep', default='')
ap.add_argument('--ymax', type=int, default=None)
ap.add_argument('--spacing', type=int, default=8)
ap.add_argument('--phase', type=int, default=0)
ap.add_argument('--min-run', type=int, default=3)
ap.add_argument('--min-road', type=int, default=4, help='paving cells needed straight inward from the edge')
ap.add_argument('--seed', type=int, default=7)
ap.add_argument('--straight', type=int, default=2)
ap.add_argument('--post-ymax', type=int, default=None)
a = ap.parse_args()
rnd = random.Random(a.seed)
SHAFT = {'hub': 'dark_oak_fence', 'hcf': 'spruce_fence', 'kitpvp': 'dark_oak_fence', 'agora': 'dark_oak_fence'}[a.theme]

pre = schemlib.load(a.pre); cur = schemlib.load(a.cur)
pal = list(cur['pal']); pid = {p: i for i, p in enumerate(pal)}
def P(s):
    s = s if s.startswith('minecraft:') else 'minecraft:' + s
    if s not in pid:
        pid[s] = len(pal); pal.append(s)
    return pid[s]
# map the pre-decor save into the current palette
pmap = np.array([P(s) for s in pre['pal']], dtype=np.int64)
pre_idx = pmap[pre['idx']]
idx = cur['idx'].astype(np.int64).copy()
H, L, W = idx.shape
assert pre_idx.shape == idx.shape, (pre_idx.shape, idx.shape)
AIR = P('minecraft:air')
if a.ymax is not None:
    idx[a.ymax:] = pre_idx[a.ymax:]
live = idx.copy()  # what is on the server now
rep = json.load(open(a.report))
log = dict(removed_posts=0, removed_blocks=0, new_posts=0)

# ---------- 1. take the round-1 posts out ----------
POSTBITS = ('fence', 'wall', 'lantern', 'chain', 'lightning_rod')
for x, yb, z in rep.get('lamp_posts', []):
    log['removed_posts'] += 1
    for dy in range(0, 6):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                xx, yy, zz = x + dx, yb + dy, z + dz
                if 0 <= xx < W and 0 <= yy < H and 0 <= zz < L and idx[yy, zz, xx] != pre_idx[yy, zz, xx]:
                    n = schemlib.name(pal[idx[yy, zz, xx]])
                    if any(k in n for k in POSTBITS):
                        pn = schemlib.name(pal[pre_idx[yy, zz, xx]])
                        idx[yy, zz, xx] = AIR if (scan.green(pn) or pn in ('short_grass', 'tall_grass', 'fern', 'large_fern')) else pre_idx[yy, zz, xx]
                        log['removed_blocks'] += 1

nn = np.array([schemlib.name(p) for p in pal])
def nm(x, y, z): return nn[idx[y, z, x]]
def isair(x, y, z): return 0 <= x < W and 0 <= y < H and 0 <= z < L and nn[idx[y, z, x]] in ('air', 'cave_air')
def inb2(x, z): return 0 <= x < W and 0 <= z < L

# ---------- protection ----------
PROTECT = ('pressure_plate', 'sign', 'portal', 'slime_block', 'crying_obsidian', 'gold_block', 'command_block', 'barrier', 'beacon', 'chest',
           'end_gateway', 'respawn_anchor', 'lodestone', 'button', 'lever', 'target', 'player_head', 'enchanting_table', 'anvil', 'brewing_stand',
           'ender_chest', 'door', 'gate', 'ladder')
prot = np.zeros((L, W), bool)
for y, z, x in zip(*np.nonzero(np.array([any(k in n for k in PROTECT) for n in nn])[idx])):
    r = 2
    prot[max(0, z - r):z + r + 1, max(0, x - r):x + r + 1] = True
for k in filter(None, a.keep.split(';')):
    x, y, z = map(int, k.split(','))
    prot[max(0, z - 4):z + 5, max(0, x - 4):x + 5] = True
r0 = nbtlib.load(a.pre); r0 = r0.get('Schematic', r0)
for e in r0.get('Entities', []):
    px, py, pz = [float(v) for v in e['Pos']]
    prot[max(0, int(pz) - 3):int(pz) + 4, max(0, int(px) - 3):int(px) + 4] = True

SKIP = ('air', 'fence', 'chain', 'lantern', 'leaves', 'banner', 'cobweb', 'vine', 'torch', 'carpet', 'rod', 'bars', 'pane', 'string',
        'tripwire', 'flower', 'poppy', 'tulip', 'daisy', 'bluet', 'lily', 'rose', 'short_grass', 'tall_grass', 'fern', 'bush', 'sapling')
skipm = np.array([any(k in n for k in SKIP) or n in ('cave_air',) for n in nn])
sm = np.full((L, W), -1, int)
S = skipm[idx]
for zz in range(L):
    for xx in range(W):
        col = np.nonzero(~S[:, zz, xx])[0]
        sm[zz, xx] = col.max() if len(col) else -1
LIGHTS = ('lantern', 'torch', 'glowstone', 'sea_lantern', 'shroomlight', 'froglight', 'campfire', 'end_rod', 'redstone_lamp', 'jack_o_lantern')
lights = [(int(x), int(y), int(z)) for y, z, x in zip(*np.nonzero(np.array([any(k in n for k in LIGHTS) for n in nn])[idx]))]

def walk(x, z, y=None):
    """flat walkable paving at this column (and at height y if given)"""
    if not inb2(x, z) or sm[z, x] < 0:
        return False
    yy = sm[z, x]
    if y is not None and yy != y:
        return False
    n = nn[idx[yy, z, x]]; st_ = pal[idx[yy, z, x]]
    if 'slab' in n and 'type=top' in st_:
        return False
    road = any(k in n for k in ('brick', 'polished', 'smooth', 'tiles', 'path', 'chiseled', 'cut_', 'packed_mud', 'mud_brick', 'quartz'))
    return road and scan.pave(n) and 'stairs' not in n and 'wall' not in n and not scan.FLOORBAN(n) and not scan.green(n)

DIRS = [(1, 0), (-1, 0), (0, 1), (0, -1)]
def paveish(x, z, y):
    if not inb2(x, z) or sm[z, x] < 0 or abs(int(sm[z, x]) - y) > 1:
        return False
    n = nn[idx[sm[z, x], z, x]]
    return scan.pave(n) and not scan.green(n) and 'wall' not in n and 'fence' not in n and 'stairs' not in n
def barrier(x, z, y):
    """the cell beside the road is a curb/wall/verge/building, not more road (steps of 1 still count as road)"""
    return not paveish(x, z, y)

import collections
dbg = collections.Counter()
cands = []
for z in range(2, L - 2):
    for x in range(2, W - 2):
        if not walk(x, z):
            continue
        if a.post_ymax is not None and sm[z, x] > a.post_ymax:
            continue  # ground-level roads and plazas only, never roofs or tower tops
        # a real road/plaza: the 5x5 around is mostly flat paving (rocks and boulders are lumpy)
        fl = sum(1 for fx in range(-2, 3) for fz in range(-2, 3) if paveish(x + fx, z + fz, sm[z, x]))
        if fl < 13:
            continue
        dbg['walk'] += 1
        if prot[z, x]:
            continue
        dbg['unprot'] += 1
        y = sm[z, x]
        if not all(isair(x, y + k, z) for k in range(1, 7)):
            continue
        dbg['clear'] += 1
        outs = [(dx, dz) for dx, dz in DIRS if barrier(x + dx, z + dz, y)]
        if len(outs) != 1:
            continue
        dbg['edge1'] += 1  # corners, single-wide paths and openings are skipped
        ox, oz = outs[0]; ix, iz = -ox, -oz
        # road continues inward
        if not all(paveish(x + ix * k, z + iz * k, y) for k in range(1, a.min_road + 1)):
            continue
        dbg['road'] += 1
        # straight edge: the 2 cells each way along the edge are edge cells with the same barrier side, no gap (entrance) next to us
        px, pz = -oz, ox
        ok = True
        for s in (1, -1):
            for k in range(1, a.straight + 1):
                ex, ez = x + px * s * k, z + pz * s * k
                if not paveish(ex, ez, y) or not barrier(ex + ox, ez + oz, y):
                    ok = False
        if not ok:
            continue
        dbg['straight'] += 1
        # the barrier is a real side (curb, wall, verge), not a hole to fall into
        bx, bz = x + ox, z + oz
        if inb2(bx, bz) and sm[bz, bx] < y - 2:
            continue
        # nothing green right next to the post (keeps the no-green scan clean)
        if any(nm(x + gx, y + gy, z + gz).startswith(('green_', 'lime_')) for gx in range(-2, 3) for gz in range(-2, 3) for gy in (-1, 0, 1, 2)
               if 0 <= x + gx < W and 0 <= z + gz < L and 0 <= y + gy < H):
            continue
        # arm + hanging lantern space over the edge of the road
        if not all(isair(x + ix, y + k, z + iz) for k in (3, 4, 5)):
            continue
        cands.append((x, y, z, (ix, iz)))
log['dbg'] = dict(dbg); C = {(x, z): (y, d) for x, y, z, d in cands}
# straight runs of edge cells that face the same way, on the same line
runs = {}
for x, y, z, d in cands:
    key = (d, z if d[0] == 0 else x)
    runs.setdefault(key, []).append((x if d[0] == 0 else z, x, y, z))
segs = []
for key, cells in runs.items():
    cells.sort()
    cur = [cells[0]]
    for c in cells[1:]:
        if c[0] <= cur[-1][0] + 4:
            # small gaps (a bench, a bed corner) don't break the run; fill the run index so spacing stays in blocks
            for g in range(cur[-1][0] + 1, c[0]):
                cur.append((g, None, None, None))
            cur.append(c)
        else:
            segs.append((key[0], cur)); cur = [c]
    segs.append((key[0], cur))
segs = [sg for sg in segs if len(sg[1]) >= a.min_run]
log["seg_lengths"] = sorted([len(sg[1]) for sg in segs], reverse=True)
segs.sort(key=lambda sg: -len(sg[1]))
placed = []
FACE = {(1, 0): 'east', (-1, 0): 'west', (0, 1): 'south', (0, -1): 'north'}
def setb(x, y, z, s): idx[y, z, x] = P(s)
def free(x, y, z):
    if any((x - px) ** 2 + (z - pz) ** 2 < 25 and abs(y - py) < 6 for px, py, pz, _ in placed):
        return False
    return not any((x - lx) ** 2 + (z - lz) ** 2 < 9 and abs(y - ly) < 6 for lx, ly, lz in lights)
def put(x, y, z, d):
    ix, iz = d
    f = FACE[(ix, iz)]; back = FACE[(-ix, -iz)]
    if 'slab' in nn[idx[y, z, x]]:
        setb(x, y, z, 'minecraft:stone_brick_wall[up=true]')
        setb(x, y + 1, z, f'minecraft:{SHAFT}')
    else:
        setb(x, y + 1, z, 'minecraft:stone_brick_wall[up=true]')
    setb(x, y + 2, z, f'minecraft:{SHAFT}')
    setb(x, y + 3, z, f'minecraft:{SHAFT}')
    setb(x, y + 4, z, f'minecraft:{SHAFT}[{f}=true]')
    setb(x + ix, y + 4, z + iz, f'minecraft:{SHAFT}[{back}=true]')
    setb(x + ix, y + 3, z + iz, 'minecraft:lantern[hanging=true]')
    setb(x, y + 5, z, 'minecraft:lantern[hanging=false]')
    placed.append((x, y, z, d)); log['new_posts'] += 1
S = a.spacing
for d, cells in segs:
    n = (len(cells) - 1) // S + 1
    span = (n - 1) * S
    off = (len(cells) - 1 - span) // 2
    for i in range(n):
        j = off + i * S
        # nearest real candidate to the planned spot (gap cells are placeholders)
        pick = None
        for dj in (0, 1, -1, 2, -2):
            if 0 <= j + dj < len(cells) and cells[j + dj][1] is not None:
                pick = cells[j + dj]; break
        if pick is None:
            continue
        _, x, y, z = pick
        if not free(x, y, z):
            continue
        put(x, y, z, d)
        # the matching post straight across the road
        ix, iz = d
        for k in range(3, 17):
            q = (x + ix * k, z + iz * k)
            if q in C and C[q][1] == (-ix, -iz):
                qy = C[q][0]
                if free(q[0], qy, q[1]):
                    put(q[0], qy, q[1], (-ix, -iz))
                break
            if not paveish(q[0], q[1], y):
                break
log['posts'] = [[int(x), int(y) + 1, int(z), FACE[d]] for x, y, z, d in placed]
pairs = 0
for x, y, z, (ix, iz) in placed:
    for k in range(3, 16):
        if any(px == x + ix * k and pz == z + iz * k for px, py, pz, _ in placed):
            pairs += 1; break
log['posts_with_partner_across'] = pairs

# ---------- check: no post block more than 1 cell in from a road edge ----------
bad = 0
for x, y, z, d in placed:
    if sum(barrier(x + dx, z + dz, y) for dx, dz in DIRS) != 1:
        bad += 1
log['posts_not_on_edge'] = bad

# ---------- output ----------
changed = idx != live
print({k: v for k, v in log.items() if not isinstance(v, list)}, 'changed', int(changed.sum()))
ys, zs, xs = np.nonzero(changed)
y0, y1, z0, z1, x0, x1 = ys.min(), ys.max(), zs.min(), zs.max(), xs.min(), xs.max()
sub = idx[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1].copy()
sub[~changed[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1]] = P('minecraft:structure_void')
wmin = [a.origin[0] + int(x0), a.origin[1] + int(y0), a.origin[2] + int(z0)]
schemlib.save(a.out + '-patch.schem', sub, pal, offset=wmin)
log['patch'] = dict(world_min_corner=wmin, size=[int(x1 - x0 + 1), int(y1 - y0 + 1), int(z1 - z0 + 1)], changed_blocks=int(changed.sum()))
schemlib.save(a.out + '-full.schem', idx, pal)
json.dump(log, open(a.out + '-report.json', 'w'), indent=1)
scan.analyze(idx, pal, out_map=a.out + '-scan.png', out_json=a.out + '-scan.json', label='POSTS MOVED')
