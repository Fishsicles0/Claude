"""Textured isometric + top-down renders of a .schem using the real 1.21.11 block textures.
usage: render.py file.schem out_prefix [--assets DIR] [--scale 12] [--crop x0 z0 x1 z1] [--yaw 0..3]"""
import sys, os, json, argparse, functools, numpy as np
from PIL import Image, ImageDraw, ImageFilter
sys.path.insert(0, os.path.dirname(__file__))
import schemlib

ap = argparse.ArgumentParser()
ap.add_argument('schem'); ap.add_argument('out')
ap.add_argument('--assets', default='/tmp/mc/tex/assets/minecraft')
ap.add_argument('--scale', type=int, default=12)
ap.add_argument('--crop', type=int, nargs=4)
ap.add_argument('--yaw', type=int, default=0)
ap.add_argument('--top', type=int, default=8)
a = ap.parse_args()
A = a.assets

GRASS, FOLI, WATER = (124, 189, 107), (72, 181, 24), (63, 118, 228)
TINT = {'grass_block': GRASS, 'short_grass': GRASS, 'tall_grass': GRASS, 'fern': GRASS, 'large_fern': GRASS,
        'oak_leaves': FOLI, 'jungle_leaves': FOLI, 'acacia_leaves': FOLI, 'dark_oak_leaves': FOLI, 'mangrove_leaves': FOLI,
        'vine': FOLI, 'birch_leaves': (128, 167, 85), 'spruce_leaves': (97, 153, 97), 'lily_pad': (32, 128, 48),
        'water': WATER, 'bubble_column': WATER, 'sugar_cane': GRASS}


@functools.lru_cache(None)
def tex(path):
    p = f'{A}/textures/{path.replace("minecraft:", "")}.png'
    if not os.path.exists(p):
        return None
    im = Image.open(p).convert('RGBA')
    if im.height > im.width:
        im = im.crop((0, 0, im.width, im.width))
    return im.resize((16, 16), Image.NEAREST)


@functools.lru_cache(None)
def model(mname):
    mname = mname.replace('minecraft:', '')
    p = f'{A}/models/{mname}.json'
    if not os.path.exists(p):
        return {}
    m = json.load(open(p))
    if 'parent' in m and not m['parent'].startswith('builtin'):
        base = dict(model(m['parent']))
        t = dict(base.get('textures', {})); t.update(m.get('textures', {}))
        base['textures'] = t
        if 'elements' in m:
            base['elements'] = m['elements']
        base['_chain'] = base.get('_chain', ()) + (mname,)
        return base
    m = dict(m); m['_chain'] = (mname,)
    return m


def rtex(m, ref, depth=0):
    t = m.get('textures', {})
    while ref and ref.startswith('#') and depth < 10:
        ref = t.get(ref[1:]); depth += 1
    return ref


def parse(state):
    n = state.split('[')[0].replace('minecraft:', '')
    props = {}
    if '[' in state:
        for kv in state[state.index('[') + 1:-1].split(','):
            if '=' in kv:
                k, v = kv.split('='); props[k] = v
    return n, props


@functools.lru_cache(None)
def look(state):
    """-> dict(kind, box=(x0,y0,z0,x1,y1,z1)/16, up, side, front, tint) or None for air."""
    n, props = parse(state)
    if n in ('air', 'cave_air', 'void_air', 'structure_void', 'barrier', 'light'):
        return None
    if n in ('water', 'bubble_column'):
        return dict(kind='box', box=(0, 0, 0, 16, 14, 16), up=tex('block/water_still'), side=tex('block/water_still'), front=None, tint=WATER, alpha=0.8)
    if n == 'lava':
        return dict(kind='box', box=(0, 0, 0, 16, 14, 16), up=tex('block/lava_still'), side=tex('block/lava_still'), front=None, tint=None)
    bs = f'{A}/blockstates/{n}.json'
    mname = None
    if os.path.exists(bs):
        j = json.load(open(bs))
        if 'variants' in j:
            best, bscore = None, -1
            for key, v in j['variants'].items():
                conds = [c.split('=') for c in key.split(',') if '=' in c]
                if all(props.get(k) == val for k, val in conds) and len(conds) > bscore:
                    best, bscore = v, len(conds)
            if best is None:
                best = list(j['variants'].values())[0]
            if isinstance(best, list):
                best = best[0]
            mname = best['model']
        elif 'multipart' in j:
            for part in j['multipart']:
                ap_ = part['apply']; ap_ = ap_[0] if isinstance(ap_, list) else ap_
                if 'when' not in part:
                    mname = ap_['model']; break
            if mname is None:
                ap_ = j['multipart'][0]['apply']; mname = (ap_[0] if isinstance(ap_, list) else ap_)['model']
    if mname is None:
        return None
    m = model(mname)
    els = m.get('elements')
    chain = m.get('_chain', ())
    tint = TINT.get(n)
    if any('cross' in c for c in chain) or any('crop' in c for c in chain) or not els:
        t = None
        for k in ('cross', 'plant', 'crop', 'texture', 'particle', 'all'):
            if k in m.get('textures', {}):
                t = rtex(m, '#' + k); break
        if t is None:
            return None
        return dict(kind='cross', up=tex(t), tint=tint)
    x0 = min(e['from'][0] for e in els); y0 = min(e['from'][1] for e in els); z0 = min(e['from'][2] for e in els)
    x1 = max(e['to'][0] for e in els); y1 = max(e['to'][1] for e in els); z1 = max(e['to'][2] for e in els)
    # pick the biggest element's faces
    big = max(els, key=lambda e: (e['to'][0] - e['from'][0]) * (e['to'][1] - e['from'][1]) * (e['to'][2] - e['from'][2]) + 1)
    f = big.get('faces', {})
    def ft(*ks):
        for k in ks:
            if k in f:
                return tex(rtex(m, f[k]['texture'])) if rtex(m, f[k]['texture']) else None
        return None
    up = ft('up', 'north', 'south'); side = ft('south', 'north', 'east', 'west', 'up'); front = ft('east', 'west', 'south', 'north')
    ti = tint if any('tintindex' in fc for fc in f.values()) or n in ('water',) else (tint if 'leaves' in n else None)
    if n == 'grass_block':
        up = tex('block/grass_block_top'); side = tex('block/grass_block_side'); front = side
        ti = None
        up = tintim(up, GRASS)
    if n.endswith('_stairs'):
        y1 = 16
    return dict(kind='box', box=(x0, y0, z0, x1, y1, z1), up=up, side=side, front=front, tint=ti,
                alpha=0.55 if 'glass' in n else 1.0)


def tintim(im, c):
    if im is None:
        return None
    arr = np.asarray(im).astype(np.float32)
    arr[..., :3] *= np.array(c, np.float32) / 255
    return Image.fromarray(arr.clip(0, 255).astype(np.uint8), 'RGBA')


d = schemlib.load(a.schem)
idx, pal = d['idx'], d['pal']
H, L, W = idx.shape
air = np.array([look(p) is None for p in pal])
if a.crop:
    x0c, z0c, x1c, z1c = a.crop
    idx = idx[:, z0c:z1c + 1, x0c:x1c + 1]; H, L, W = idx.shape
idx = np.rot90(idx, k=a.yaw, axes=(2, 1)).copy(); H, L, W = idx.shape
S = a.scale
# iso projection: x -> right-down, z -> left-down
def P(x, y, z):
    return (x - z) * S, (x + z) * S / 2 - y * S

solid = ~air[idx]
fullish = np.array([(lambda l: l is not None and l['kind'] == 'box' and l['box'][1] == 0 and l['box'][4] == 16 and l.get('alpha', 1) == 1 and (l['box'][0], l['box'][2], l['box'][3], l['box'][5]) == (0, 0, 16, 16))(look(p)) for p in pal])
full = fullish[idx]

@functools.lru_cache(None)
def face(state, which, shade):
    l = look(state)
    t = l['up'] if which == 'top' else (l['side'] if which == 'z' else (l['front'] or l['side']))
    if t is None:
        t = l['up'] or l['side']
    if t is None:
        return None
    if l.get('tint') is not None:
        t = tintim(t, l['tint'])
    x0, y0, z0, x1, y1, z1 = l['box']
    k = S / 16.0
    if which == 'top':
        src = t.crop((x0, z0, x1, z1)) if x1 > x0 and z1 > z0 else t
        w, h = (x1 - x0), (z1 - z0)
        # map square (u along x, v along z) to rhombus
        big = src.resize((max(1, int(w * 8)), max(1, int(h * 8))), Image.NEAREST)
        sw, sh = big.size
        # forward affine: X = (u - v)*k*(16/ (8*16))...
        kk = k / 8.0
        ox, oy = -h * k, 0
        Wd, Hd = int(np.ceil((w + h) * k)) + 1, int(np.ceil((w + h) * k / 2)) + 1
        # inverse: u = (X+ox_shift)/(2kk) + Y/kk ; solve from X = (u - v)*kk + h*k ; Y = (u + v)*kk/2
        a_ = 1 / (2 * kk); b_ = 1 / kk
        coeffs = (a_, b_, -h * k * a_, -a_, b_, h * k * a_)
        img = big.transform((Wd, Hd), Image.AFFINE, coeffs, Image.NEAREST)
        off = (P(x0 / 16, y1 / 16, z0 / 16)[0] - h * k, P(x0 / 16, y1 / 16, z0 / 16)[1])
    else:
        if which == 'x':   # east face, plane x=x1, spans z (right-down... ) and y
            u0, u1 = z0, z1
        else:              # south face, plane z=z1, spans x
            u0, u1 = x0, x1
        src = t.crop((u0, 16 - y1, u1, 16 - y0)) if u1 > u0 and y1 > y0 else t
        w, h = (u1 - u0), (y1 - y0)
        big = src.resize((max(1, int(w * 8)), max(1, int(h * 8))), Image.NEAREST)
        kk = k / 8.0
        Wd, Hd = int(np.ceil(w * k)) + 1, int(np.ceil(w * k / 2 + h * k)) + 1
        if which == 'z':
            # X = u*kk ; Y = u*kk/2 + v*kk  -> u = X/kk ; v = (Y - X/2)/kk
            coeffs = (1 / kk, 0, 0, -0.5 / kk, 1 / kk, 0)
            off = P(x0 / 16, y1 / 16, z1 / 16)
        else:
            # east face: moving along +z goes left-down: X = -u*kk + w*k ; Y = u*kk/2 + v*kk + ... start at (x1,y1,z1) left end
            coeffs = (-1 / kk, 0, w * k / kk, 0.5 / kk, 1 / kk, -0.5 * w * k / kk)
            off = (P(x1 / 16, y1 / 16, z1 / 16)[0], P(x1 / 16, y1 / 16, z1 / 16)[1] - w * k / 2)
        img = big.transform((Wd, Hd), Image.AFFINE, coeffs, Image.NEAREST)
    arr = np.asarray(img).astype(np.float32)
    arr[..., :3] *= shade
    if l.get('alpha', 1) < 1:
        arr[..., 3] *= l['alpha']
    return Image.fromarray(arr.clip(0, 255).astype(np.uint8), 'RGBA'), off


ox = L * S + 20
minY = 0
cw = int((W + L) * S + 40)
ch = int((W + L) * S / 2 + H * S + 40)
canvas = Image.new('RGBA', (cw, ch), (0, 0, 0, 0))
oy = H * S + 20
vis = ~air[idx]
cov = np.zeros_like(vis)
cov_t = np.zeros_like(vis); cov_t[:-1] = full[1:]
cov_x = np.zeros_like(vis); cov_x[:, :, :-1] = full[:, :, 1:]
cov_z = np.zeros_like(vis); cov_z[:, :-1, :] = full[:, 1:, :]
vis &= ~(full & cov_t & cov_x & cov_z)
ys, zs, xs = np.nonzero(vis)
order = np.lexsort((ys, xs + zs))  # back to front: by x+z, then y
cross = {}
for i in order:
    y, z, x = ys[i], zs[i], xs[i]
    st = pal[idx[y, z, x]]
    l = look(st)
    if l['kind'] == 'cross':
        t = l['up']
        if t is None:
            continue
        if l.get('tint'):
            t = tintim(t, l['tint'])
        im = t.resize((S, S), Image.NEAREST)
        px, py = P(x + 0.5, y + 1, z + 0.5)
        canvas.alpha_composite(im, (int(ox + px - S / 2), int(oy + py)))
        continue
    yl = y + 1 < H and full[y + 1, z, x]
    xr = x + 1 < W and full[y, z, x + 1]
    zr = z + 1 < L and full[y, z + 1, x]
    base = P(x, y, z)
    for which, hid, sh in (('top', yl, 1.0), ('x', xr, 0.62), ('z', zr, 0.8)):
        if hid and l['box'][{'top': 4, 'x': 3, 'z': 5}[which]] == 16:
            continue
        r = face(st, which, sh)
        if r is None:
            continue
        im, off = r
        canvas.alpha_composite(im, (int(round(ox + base[0] + off[0])), int(round(oy + base[1] + off[1]))))
bb = canvas.getbbox()
canvas = canvas.crop(bb)
bg = Image.new('RGBA', canvas.size, (0, 0, 0, 255))
g = np.linspace(0, 1, canvas.size[1])[:, None]
sky = (np.array([118, 160, 214]) * (1 - g) + np.array([196, 214, 236]) * g).astype(np.uint8)
bgarr = np.repeat(sky[:, None, :], canvas.size[0], axis=1)
bg = Image.fromarray(np.dstack([bgarr, np.full(bgarr.shape[:2], 255, np.uint8)]), 'RGBA')
bg.alpha_composite(canvas)
bg.convert('RGB').save(a.out + '-iso.png')

# top-down: highest non-air per column, textured top, light height shading
T = a.top
top = np.zeros((L * T, W * T, 3), np.uint8)
hm = np.full((L, W), -1)
for y in range(H):
    m = ~air[idx[y]]
    hm[m] = y
for z in range(L):
    for x in range(W):
        y = hm[z, x]
        if y < 0:
            top[z * T:(z + 1) * T, x * T:(x + 1) * T] = (20, 20, 26); continue
        st = pal[idx[y, z, x]]
        l = look(st)
        t = l['up'] if l['kind'] == 'box' else l['up']
        if t is None:
            continue
        if l.get('tint'):
            t = tintim(t, l['tint'])
        tt = np.asarray(Image.alpha_composite(Image.new('RGBA', (16, 16), (40, 40, 44, 255)), t).resize((T, T), Image.NEAREST).convert('RGB')).astype(np.float32)
        sh = 0.8 + 0.4 * (y - hm.max() / 2) / max(1, H)
        if x > 0 and hm[z, x - 1] > y:
            sh *= 0.85
        top[z * T:(z + 1) * T, x * T:(x + 1) * T] = (tt * sh).clip(0, 255).astype(np.uint8)
Image.fromarray(top).save(a.out + '-top.png')
print('iso', bg.size, 'top', top.shape)
