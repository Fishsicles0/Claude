"""Round 2 detail pass over a spawn schematic that already has round-1 decor (a live save).
Adds, only where it is safe and never on walk paths or roofs:
  - window shutters: open spruce/dark-oak trapdoors flat on the wall beside small exterior windows
  - flower boxes: top slab + potted flower under upper-floor exterior windows (3+ above the ground, head room kept)
  - hanging lanterns (with a chain when the ceiling is high) under overhangs, arcades and porches over paving
Writes <out>-patch.schem (changed blocks only, rest structure_void, Offset = world min), -full.schem, -report.json, -scan.
usage: round2.py in.schem theme out --origin X Y Z [--ents-from live.schem] [--keep x,y,z;...] [--ymax N] [--ymin N]"""
import sys, os, json, argparse, random, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import schemlib, scan
import nbtlib

ap = argparse.ArgumentParser()
ap.add_argument('schem'); ap.add_argument('theme'); ap.add_argument('out')
ap.add_argument('--origin', type=int, nargs=3, default=[0, 0, 0])
ap.add_argument('--ents-from', default=None)
ap.add_argument('--keep', default='')
ap.add_argument('--ymax', type=int, default=None)
ap.add_argument('--ymin', type=int, default=None)
ap.add_argument('--seed', type=int, default=2026)
ap.add_argument('--lantern-spacing', type=int, default=7)
ap.add_argument('--floor-above', type=int, default=6)
ap.add_argument('--floor-below', type=int, default=None)
ap.add_argument('--floor', type=int, default=None)
ap.add_argument('--allow-grass', action='store_true')
ap.add_argument('--eaves', action='store_true')
ap.add_argument('--eave-above', type=int, default=40)
ap.add_argument('--eave-spacing', type=int, default=6)
ap.add_argument('--weather', type=float, default=0.0)
ap.add_argument('--no-shutters', action='store_true')
ap.add_argument('--no-boxes', action='store_true')
ap.add_argument('--no-lanterns', action='store_true')
a = ap.parse_args()
rnd = random.Random(a.seed)
WOOD = {'hub': 'dark_oak', 'hcf': 'spruce', 'kitpvp': 'dark_oak', 'agora': 'dark_oak', 'duel': 'spruce'}[a.theme]
POTS = ['potted_poppy', 'potted_red_tulip', 'potted_white_tulip', 'potted_oxeye_daisy', 'potted_lily_of_the_valley', 'potted_poppy', 'potted_azure_bluet']

d = schemlib.load(a.schem)
idx = d['idx'].copy(); pal = list(d['pal'])
H, L, W = idx.shape
pid = {p: i for i, p in enumerate(pal)}
def P(s):
    if not s.startswith('minecraft:'):
        s = 'minecraft:' + s
    if s not in pid:
        pid[s] = len(pal); pal.append(s)
    return pid[s]
AIR = P('minecraft:air')
if a.ymax is not None:
    idx[a.ymax:] = AIR
if a.ymin is not None:
    idx[:a.ymin] = AIR
orig = idx.copy()
nn = np.array([schemlib.name(p) for p in pal])
def nm(x, y, z):
    return nn[idx[y, z, x]] if idx[y, z, x] < len(nn) else schemlib.name(pal[idx[y, z, x]])
def inb(x, y, z):
    return 0 <= x < W and 0 <= y < H and 0 <= z < L
def isair(x, y, z):
    return inb(x, y, z) and pal[idx[y, z, x]] in ('minecraft:air', 'minecraft:cave_air')
changed_cells = set()
def setb(x, y, z, s):
    idx[y, z, x] = P(s); changed_cells.add((x, y, z))

SOLID_BAD = ('leaves', 'glass', 'fence', 'wall', 'bars', 'pane', 'chain', 'door', 'trapdoor', 'stairs', 'slab', 'lantern', 'torch', 'campfire',
             'carpet', 'banner', 'sign', 'flower', 'vine', 'water', 'lava', 'cobweb', 'scaffold', 'air', 'button', 'plate', 'rail', 'pot', 'head',
             'skull', 'candle', 'rod', 'snow', 'grass', 'fern', 'bush', 'tulip', 'poppy', 'daisy', 'bluet', 'lily', 'sapling', 'structure', 'barrier',
             'shulker', 'chest', 'bed', 'ladder', 'torch', 'lever', 'hopper', 'anvil', 'cake', 'web', 'kelp', 'moss_carpet', 'light')
def full(n):
    return n != '' and not any(k in n for k in SOLID_BAD)
WINDOW_OK = ('glass', 'glass_pane', 'tinted_glass', 'white_stained_glass', 'white_stained_glass_pane', 'light_gray_stained_glass', 'light_gray_stained_glass_pane', 'gray_stained_glass', 'gray_stained_glass_pane')
GLASS = lambda n: n in WINDOW_OK
SOFT_GROUND = ('dirt_path', 'podzol', 'coarse_dirt', 'rooted_dirt', 'packed_mud', 'mud_bricks', 'gravel', 'sand', 'red_sand')

# ---------- protection (entities, specials, keep points) ----------
PROTECT = ('pressure_plate', 'sign', 'portal', 'slime_block', 'crying_obsidian', 'gold_block', 'command_block', 'structure_block', 'barrier',
           'beacon', 'chest', 'end_gateway', 'respawn_anchor', 'lodestone', 'button', 'lever', 'target', 'player_head', 'enchanting_table',
           'anvil', 'brewing_stand', 'ender_chest', 'note_block', 'jukebox')
prot = np.zeros((L, W), bool)
pmask = np.array([any(k in n for k in PROTECT) for n in nn])[idx]
for y, z, x in zip(*np.nonzero(pmask)):
    prot[max(0, z - 2):z + 3, max(0, x - 2):x + 3] = True
for k in filter(None, a.keep.split(';')):
    x, y, z = map(int, k.split(','))
    prot[max(0, z - 4):z + 5, max(0, x - 4):x + 5] = True
nents = 0
src = a.ents_from or a.schem
r = nbtlib.load(src); r = r.get('Schematic', r)
for e in r.get('Entities', []):
    px, py, pz = [float(v) for v in e['Pos']]
    x, z = int(px), int(pz)
    prot[max(0, z - 3):z + 4, max(0, x - 3):x + 4] = True; nents += 1

# ---------- light map (existing lights) ----------
LIGHTS = ('lantern', 'torch', 'glowstone', 'sea_lantern', 'shroomlight', 'froglight', 'campfire', 'end_rod', 'redstone_lamp', 'jack_o_lantern', 'candle', 'light')
lmask = np.array([any(k in n for k in LIGHTS) for n in nn])[idx]
lights = [(int(x), int(y), int(z)) for y, z, x in zip(*np.nonzero(lmask))]

sm, _ = scan.surface(idx, pal)
def ground_below(x, y, z):
    # first non-air block below (x,y,z); returns its y or -1
    for yy in range(y - 1, -1, -1):
        if not isair(x, yy, z):
            return yy
    return -1
def outside_line(x, y, z, dx, dz, n=4):
    return all(isair(x + dx * k, y, z + dz * k) for k in range(1, n + 1))
def sky_near(x, y, z):
    # open sky above the outside cell within 1 block sideways (eaves allowed)
    for ox in (-1, 0, 1):
        for oz in (-1, 0, 1):
            xx, zz = x + ox, z + oz
            if 0 <= xx < W and 0 <= zz < L and sm[zz, xx] < y:
                return True
    return False

log = dict(shutters=0, flower_boxes=0, hanging_lanterns=0, entities_kept_clear=nents)
DIRS = [(1, 0, 'east'), (-1, 0, 'west'), (0, 1, 'south'), (0, -1, 'north')]

# ---------- windows ----------
gl = np.array([GLASS(n) for n in nn])[idx]
win_cells = list(zip(*np.nonzero(gl)))
done_box = set()
for y, z, x in win_cells:
    x, y, z = int(x), int(y), int(z)
    if prot[z, x]:
        continue
    for dx, dz, face in DIRS:
        ox, oz = x + dx, z + dz
        if not inb(ox, y, oz) or not isair(ox, y, oz) or not outside_line(x, y, z, dx, dz, 4):
            continue
        if not sky_near(ox + dx, y, oz + dz):
            continue
        # the opposite side must be inside (not air for 4) so this is a wall, not a free-standing pane
        if outside_line(x, y, z, -dx, -dz, 3) or not isair(x - dx, y, z - dz):
            continue
        g = ground_below(ox, y, oz)
        # window size along the wall
        px, pz = -dz, dx  # along-wall axis
        run = [0]
        for s in (1, -1):
            k = 1
            while k < 6 and inb(x + px * s * k, y, z + pz * s * k) and GLASS(nm(x + px * s * k, y, z + pz * s * k)):
                k += 1
            run.append(k - 1)
        width = 1 + run[1] + run[2]
        hk = 1
        while hk < 6 and inb(x, y + hk, z) and GLASS(nm(x, y + hk, z)):
            hk += 1
        lk = 1
        while lk < 6 and inb(x, y - lk, z) and GLASS(nm(x, y - lk, z)):
            lk += 1
        height = hk + lk - 1
        if width > 3 or height > 3:
            continue
        # a real wall: 2 full blocks on both sides of the window, in the same plane, with open air in front of them
        wall_ok = True
        for s_ in (1, -1):
            k0 = (run[1] if s_ == 1 else run[2]) + 1
            for k in (k0, k0 + 1):
                wx, wz = x + px * s_ * k, z + pz * s_ * k
                if not inb(wx, y, wz) or not full(nm(wx, y, wz)) or not isair(wx + dx, y, wz + dz):
                    wall_ok = False
        if not wall_ok:
            continue
        # shutters beside the window: wall block next to the glass, trapdoor in front of that wall block
        if not a.no_shutters and y - g >= 2:
            for s in (1, -1):
                k = run[1] + 1 if s == 1 else run[2] + 1
                wx, wz = x + px * s * k, z + pz * s * k
                tx, tz = wx + dx, wz + dz
                if not inb(tx, y, tz) or prot[tz, tx] or not full(nm(wx, y, wz)) or not isair(tx, y, tz):
                    continue
                if not isair(tx + dx, y, tz + dz):
                    continue
                gt = ground_below(tx, y, tz)
                if y - gt < 2:
                    continue
                half = 'top' if (y + 1 < H and GLASS(nm(x, y + 1, z))) else 'bottom'
                setb(tx, y, tz, f'minecraft:{WOOD}_trapdoor[facing={face},half={half},open=true,powered=false,waterlogged=false]')
                log['shutters'] += 1
        # flower box under the lowest glass row, upper floors only
        if not a.no_boxes and lk == 1:
            by = y - 1
            if (x, by, z, face) in done_box:
                continue
            if by >= 0 and full(nm(x, by, z)) and isair(ox, by, oz) and isair(ox, y, oz) and not prot[oz, ox]:
                gb = ground_below(ox, by, oz)
                if by - gb >= 4:
                    setb(ox, by, oz, f'minecraft:{WOOD}_slab[type=top,waterlogged=false]')
                    setb(ox, y, oz, 'minecraft:' + rnd.choice(POTS))
                    done_box.add((x, by, z, face)); log['flower_boxes'] += 1

# ---------- hanging lanterns under overhangs ----------
placed = []
pv = np.array([[sm[z, x] >= 0 and scan.pave(nm(x, sm[z, x], z)) for x in range(W)] for z in range(L)])
floor_med = a.floor if a.floor is not None else (int(np.median(sm[pv])) if pv.any() else 0)
ap_lo, ap_hi = floor_med - (a.floor_below if a.floor_below is not None else 3), floor_med + a.floor_above
log['floor_level_index'] = floor_med
if not a.no_lanterns:
    import collections; dbg = collections.Counter()
    cand = []
    for z in range(1, L - 1):
        for x in range(1, W - 1):
            if prot[z, x]:
                continue
            top = sm[z, x]
            if top < 0:
                continue
            # walk down through the column: find a ceiling block with air below it and paving at the bottom
            y = top
            while y > 2:
                cn = nm(x, y, z)
                if (full(cn) or (('stairs' in cn or cn.endswith('_slab')) and 'glass' not in cn)) and isair(x, y - 1, z):
                    g = ground_below(x, y - 1, z)
                    gap = y - g - 1
                    gn = nm(x, g, z) if g >= 0 else ''
                    dbg['ceil'] += 1
                    if 4 <= gap <= 12: dbg['gap'] += 1
                    if 4 <= gap <= 12 and ap_lo <= g <= ap_hi: dbg['band'] += 1
                    if 4 <= gap <= 12 and ap_lo <= g <= ap_hi and (scan.pave(gn) or gn in SOFT_GROUND or gn.endswith('_planks') or (gn.endswith('_carpet') and not scan.green(gn))) and not scan.FLOORBAN(gn) and not scan.green(gn) or (4 <= gap <= 12 and ap_lo <= g <= ap_hi and gn in ('grass_block',) and a.allow_grass):
                        # must be near the open air (porch / arcade / eave), not deep inside a building
                        open_side = any(g - 1 <= sm[z + oz, x + ox] <= g + 1 for ox, oz in [(d_ * sx, 0) for d_ in (2, 3, 4) for sx in (1, -1)] + [(0, d_ * sz) for d_ in (2, 3, 4) for sz in (1, -1)]
                                        if 0 <= x + ox < W and 0 <= z + oz < L)
                        flat = 0
                        for fx in range(-2, 3):
                            for fz in range(-2, 3):
                                if inb(x + fx, g + 1, z + fz) and not isair(x + fx, g, z + fz) and isair(x + fx, g + 1, z + fz):
                                    fn = nm(x + fx, g, z + fz)
                                    if 'stairs' not in fn and 'slab' not in fn:
                                        flat += 1
                        dbg['ground'] += 1; dbg['open'] += open_side; dbg['flat'] += flat >= 10
                        if open_side and flat >= 10 and 'stairs' not in gn and 'slab' not in gn:
                            cand.append((x, y, z, gap))
                    y = g if g >= 0 else 0
                else:
                    y -= 1
    log['dbg'] = dict(dbg); rnd.shuffle(cand)
    for x, y, z, gap in cand:
        if any((x - lx) ** 2 + (z - lz) ** 2 < a.lantern_spacing ** 2 and abs(y - ly) < 8 for lx, ly, lz in placed):
            continue
        if any((x - lx) ** 2 + (z - lz) ** 2 < 16 and abs(y - ly) < 6 for lx, ly, lz in lights):
            continue
        chain = 1 if gap >= 6 else 0
        if gap >= 9:
            chain = 2
        ok = all(isair(x, y - 1 - k, z) for k in range(chain + 1))
        if not ok:
            continue
        for k in range(chain):
            setb(x, y - 1 - k, z, 'minecraft:chain[axis=y,waterlogged=false]')
        setb(x, y - 1 - chain, z, 'minecraft:lantern[hanging=true,waterlogged=false]')
        placed.append((x, y, z)); log['hanging_lanterns'] += 1


# ---------- eave-corner lanterns (outer corners of overhanging roofs) ----------
log['eave_lanterns'] = 0
nn = np.array([schemlib.name(p) for p in pal])
lights += [(x, y - 2, z) for x, y, z in placed]
if a.eaves:
    stair_mask = np.array([('stairs' in n or n.endswith('_slab')) and 'glass' not in n for n in nn])[idx]
    ecand = []
    for y, z, x in zip(*np.nonzero(stair_mask)):
        x, y, z = int(x), int(y), int(z)
        if y < 4 or x < 1 or z < 1 or x >= W - 1 or z >= L - 1 or prot[z, x]:
            continue
        st_ = pal[idx[y, z, x]]
        if 'type=top' in st_ or 'half=top' in st_:
            pass
        if not all(isair(x, y - k, z) for k in range(1, 5)):
            continue
        if y + 1 < H and not isair(x, y + 1, z) and not any(k in nm(x, y + 1, z) for k in ('stairs', '_slab', 'trapdoor')):
            continue  # roof edges only (open above), never the underside of an island or a bridge
        if not (floor_med - 2 <= y <= floor_med + a.eave_above):
            continue
        g_ = ground_below(x, y - 1, z)
        if g_ < 0 or y - g_ > 24 or g_ < floor_med - 6:
            continue  # hangs over something near, not into the void
        ax = [isair(x + 1, y, z), isair(x - 1, y, z)]; az = [isair(x, y, z + 1), isair(x, y, z - 1)]
        if not (any(ax) and any(az)) or (all(ax) or all(az)):
            continue
        # part of a roof: a roof block diagonally inward and upward / inward
        ix = -1 if ax[0] else 1; iz = -1 if az[0] else 1
        if isair(x + ix, y, z) and isair(x, y, z + iz):
            continue
        if not (not isair(x + ix, y + 1, z + iz) or not isair(x + ix, y, z + iz)):
            continue
        # not hanging into a walk path: floor under must be 4+ below, or nothing
        ecand.append((x, y, z))
    rnd.shuffle(ecand)
    eplaced = []
    for x, y, z in ecand:
        if any(abs(x - ex) + abs(z - ez) < a.eave_spacing and abs(y - ey) < 3 for ex, ey, ez in eplaced):
            continue
        if any((x - lx) ** 2 + (z - lz) ** 2 < 9 and abs(y - ly) < 4 for lx, ly, lz in lights):
            continue
        setb(x, y - 1, z, 'minecraft:chain[axis=y,waterlogged=false]')
        setb(x, y - 2, z, 'minecraft:lantern[hanging=true,waterlogged=false]')
        eplaced.append((x, y, z)); log['eave_lanterns'] += 1
    log['eave_spots'] = [[int(x), int(y), int(z)] for x, y, z in eplaced]

# ---------- weathering: a few cracked/chiseled blocks in big plain walls (never floors) ----------
log['weathered'] = 0
if a.weather > 0:
    WEATHER = {'stone_bricks': 'cracked_stone_bricks', 'deepslate_bricks': 'cracked_deepslate_bricks', 'deepslate_tiles': 'cracked_deepslate_tiles',
               'polished_blackstone_bricks': 'cracked_polished_blackstone_bricks', 'nether_bricks': 'cracked_nether_bricks'}
    nn = np.array([schemlib.name(p) for p in pal])
    names_arr = nn[idx]
    airm = np.isin(names_arr, ['air', 'cave_air'])
    for src_, dst in WEATHER.items():
        m = names_arr == src_
        wall = np.zeros_like(m)
        wall[1:-1] = m[1:-1] & m[2:] & m[:-2]
        side = np.zeros_like(m)
        side[:, :, 1:-1] = airm[:, :, 2:] | airm[:, :, :-2]
        side[:, 1:-1, :] |= airm[:, 2:, :] | airm[:, :-2, :]
        cand_ = wall & side & ~prot[None, :, :]
        for y, z, x in zip(*np.nonzero(cand_)):
            if rnd.random() < a.weather:
                setb(int(x), int(y), int(z), 'minecraft:' + dst); log['weathered'] += 1

# ---------- output ----------
changed = idx != orig
print(log, 'changed', int(changed.sum()))
ys, zs, xs = np.nonzero(changed)
if len(ys):
    y0, y1, z0, z1, x0, x1 = ys.min(), ys.max(), zs.min(), zs.max(), xs.min(), xs.max()
    sub = idx[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1].copy()
    sub[~changed[y0:y1 + 1, z0:z1 + 1, x0:x1 + 1]] = P('minecraft:structure_void')
    wmin = [a.origin[0] + int(x0), a.origin[1] + int(y0), a.origin[2] + int(z0)]
    schemlib.save(a.out + '-patch.schem', sub, pal, weoffset=(0, 0, 0), bes=[], offset=wmin)
    log['patch'] = dict(world_min_corner=wmin, size=[int(x1 - x0 + 1), int(y1 - y0 + 1), int(z1 - z0 + 1)], changed_blocks=int(changed.sum()))
full_idx = idx
schemlib.save(a.out + '-full.schem', full_idx, pal)
log['lantern_spots'] = [[int(x), int(y), int(z)] for x, y, z in placed]
json.dump(log, open(a.out + '-report.json', 'w'), indent=1)
scan.analyze(idx, pal, out_map=a.out + '-scan.png', out_json=a.out + '-scan.json', label='AFTER R2')
