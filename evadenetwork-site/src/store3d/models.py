"""The six Hub pets and the three rank emblems as own voxel models, with a short idle loop.
usage: models.py OUTDIR SIZE FRAMES [name ...]   (FRAMES 1 = one still picture)"""
import sys, pathlib, math, random
from base import *
out = pathlib.Path(sys.argv[1]); size = int(sys.argv[2]); frames = int(sys.argv[3]); want = sys.argv[4:]; out.mkdir(exist_ok=True, parents=True)
U = .1; S = math.sin; TAU = 2*math.pi

class Part:
    """boxes of voxels around a pivot; x right, y to the back, z up. Later boxes paint over earlier ones."""
    def __init__(s, pivot=(0, 0, 0)): s.p = pivot; s.c = {}
    def b(s, x0, x1, y0, y1, z0, z1, col, metal=0, glow=0, rough=.55, noise=.05):
        for x in range(x0, x1):
            for y in range(y0, y1):
                for z in range(z0, z1):
                    if col is None: s.c.pop((x, y, z), None); continue
                    c = hexc(col); k = 1+noise*(random.Random((x*73856093) ^ (y*19349663) ^ (z*83492791)).random()*2-1); s.c[x, y, z] = (tuple(min(255, v*k) for v in c), metal, glow, rough)
        return s
    def m(s, *a, **k):   # the same box on both sides of x = 0
        x0, x1, *r = a; s.b(x0, x1, *r, **k); return s.b(-x1, -x0, *r, **k)
    def make(s, parent, u, glass=None):
        o = voxels(s.c, u, tuple(-v*u for v in s.p), glass or SKIN); o.parent = parent; o.location = tuple(v*u for v in s.p); s.o = o; return o
def glass(col, a=.55, glow=.5):
    m = mat('glass', hexc(col), 0, .2, glow); m.node_tree.nodes['Principled BSDF'].inputs['Alpha'].default_value = a; return m

def legs(col, xs, ys, h, w=2, foot=None):
    L = []
    for x in xs:
        for y in ys:
            p = Part((x+w/2, y+w/2, h)).b(x, x+w, y, y+w, 0, h, col)
            if foot: p.b(x, x+w, y, y+w, 0, 1, foot)
            L.append(p)
    return L
def fox():
    o, d, w, k = '#f07f2e', '#c95a16', '#fff6ec', '#3a2420'
    body = Part().b(-3, 3, -5, 6, 4, 10, o).b(-3, 3, -5, 6, 4, 5, w).b(-2, 2, -6, -5, 5, 9, w).b(-3, 3, 2, 4, 9, 10, d)
    head = Part((0, -5, 10)).b(-5, 5, -12, -5, 7, 14, o).b(-5, 5, -12, -10, 7, 9, w).m(3, 5, -12, -8, 7, 10, w).b(-2, 2, -15, -12, 7, 10, w).b(-2, 2, -15, -12, 9, 10, o).b(-1, 1, -16, -15, 9, 10, k)
    head.m(2, 4, -12, -11, 10, 12, k, rough=.15, noise=0).m(3, 4, -12, -11, 11, 12, '#ffffff', glow=.5, noise=0)
    head.m(2, 5, -9, -7, 14, 16, o).m(3, 5, -9, -7, 16, 17, k).m(3, 4, -10, -9, 14, 16, '#ffd7bd')
    tail = Part((0, 6, 8)).b(-1, 1, 6, 8, 7, 9, o).b(-2, 2, 8, 15, 6, 10, o).b(-2, 2, 13, 17, 6, 10, w).b(-1, 1, 17, 18, 7, 9, w)
    return {'body': body, 'head': head, 'tail': tail}, legs(k, (-3, 1), (-4, 3), 4)
def cat():
    g, d, w, p = '#9aa3af', '#6a7480', '#f5f7fa', '#ff9fb8'
    body = Part().b(-3, 3, -5, 6, 4, 10, g).b(-2, 2, -6, 6, 4, 6, w)
    for y in (-3, 0, 3): body.b(-3, 3, y, y+1, 8, 10, d).m(2, 3, y, y+1, 6, 10, d)
    head = Part((0, -5, 10)).b(-5, 5, -12, -5, 8, 15, g).b(-3, 3, -13, -12, 8, 10, w).b(-1, 1, -14, -13, 9, 10, p).b(-1, 1, -12, -6, 14, 15, d).m(2, 3, -12, -6, 14, 15, d).m(4, 5, -9, -8, 9, 13, d)
    head.m(2, 4, -12, -11, 10, 12, '#49d17c', glow=.25, rough=.15, noise=0).m(2, 3, -12, -11, 10, 12, '#10231a', rough=.1, noise=0)
    head.m(2, 5, -9, -7, 15, 17, g).m(3, 4, -9, -7, 17, 18, g).m(3, 4, -10, -9, 15, 17, p)
    tail = Part((0, 6, 9)).b(-1, 1, 6, 9, 8, 10, g).b(-1, 1, 9, 11, 8, 15, g).b(-1, 1, 9, 11, 11, 12, d).b(-1, 1, 9, 11, 14, 17, d)
    return {'body': body, 'head': head, 'tail': tail}, legs(g, (-3, 1), (-4, 3), 4, foot=w)
def wolf():
    w, g, k, r = '#eef1f5', '#c3cad4', '#25272e', '#e11d2e'
    body = Part().b(-3, 3, -1, 7, 4, 10, w).b(-4, 4, -6, 0, 4, 11, g).b(-3, 3, 1, 7, 9, 10, g)
    head = Part((0, -6, 10)).b(-4, 4, -12, -6, 8, 15, w).b(-2, 2, -16, -12, 8, 11, w).b(-1, 1, -17, -16, 10, 11, k).b(-2, 2, -16, -12, 8, 9, g).b(-4, 4, -8, -6, 7, 9, r, rough=.35).b(-1, 1, -10, -9, 6, 8, '#ffcf3f', metal=.5, rough=.25)
    head.m(2, 4, -12, -11, 11, 13, k, rough=.1, noise=0).m(3, 4, -12, -11, 12, 13, '#ffffff', glow=.4, noise=0)
    head.m(2, 4, -9, -7, 15, 18, g).m(2, 3, -10, -9, 15, 17, '#f2b6bd')
    tail = Part((0, 7, 9)).b(-1, 1, 7, 12, 8, 10, w).b(-1, 1, 10, 14, 8, 11, g)
    return {'body': body, 'head': head, 'tail': tail}, legs(w, (-3, 1), (-4, 4), 4, foot=g)
def rabbit():
    b, d, w, p = '#b98a5a', '#94683d', '#fff3e2', '#ff9fb0'
    body = Part().b(-3, 3, -3, 5, 2, 9, b).b(-4, 4, 0, 6, 1, 8, b).b(-2, 2, -4, -3, 2, 8, w).b(-3, 3, 1, 5, 8, 9, d).b(-4, -2, -2, 6, 0, 2, b).b(2, 4, -2, 6, 0, 2, b).m(1, 3, -5, -2, 0, 2, w)
    head = Part((0, -3, 9)).b(-4, 4, -9, -2, 8, 15, b).b(-2, 2, -10, -9, 8, 11, w).b(-1, 1, -11, -10, 10, 11, p).m(3, 4, -9, -7, 8, 10, w)
    head.m(2, 4, -9, -8, 11, 13, '#1d1412', rough=.1, noise=0).m(3, 4, -9, -8, 12, 13, '#ffffff', glow=.4, noise=0)
    ears = Part((0, -5, 15)).m(1, 4, -6, -4, 15, 23, b).m(2, 3, -7, -6, 16, 22, p)
    tail = Part((0, 6, 5)).b(-1, 2, 6, 9, 4, 7, w).b(-2, 1, 6, 9, 4, 7, w)
    return {'body': body, 'head': head, 'ears': ears, 'tail': tail}, []
def bee():
    y, k, w = '#ffc933', '#3b2418', '#eafcff'
    body = Part().b(-5, 5, -7, 7, 4, 13, y).b(-5, 5, -2, 1, 4, 13, k).b(-5, 5, 3, 6, 4, 13, k).b(-1, 1, 7, 9, 8, 10, k).b(-5, 5, -7, 6, 12, 13, '#ffdb66')
    for a, b in ((-2, 1), (3, 6)): body.b(-5, 5, a, b, 12, 13, '#543524')
    body.m(2, 5, -7, -6, 7, 10, '#241512', rough=.1, noise=0).m(3, 5, -7, -6, 9, 10, '#ffffff', glow=.4, noise=0).m(3, 5, -7, -6, 5, 6, '#ff9f86')
    body.m(1, 2, -9, -7, 13, 15, k).m(1, 2, -11, -9, 14, 16, k).m(1, 3, -5, -4, 2, 4, k).m(1, 3, 0, 1, 2, 4, k)
    L = Part((-2, 0, 13)).b(-12, -1, -4, 4, 13, 14, w); R = Part((2, 0, 13)).b(1, 12, -4, 4, 13, 14, w)
    return {'body': body, 'wl': L, 'wr': R}, []
def allay():
    b, l, c = '#4fb7f5', '#9be4ff', '#d6f8ff'
    body = Part().b(-2, 2, -2, 2, 3, 10, b, glow=.12).b(-3, 3, -2, 2, 7, 10, b, glow=.12).b(-2, 2, -1, 1, 1, 3, '#348fd6', glow=.1).b(-1, 1, -1, 1, 0, 1, '#2a78bd', glow=.1).b(-1, 1, -3, -2, 7, 9, l, glow=.3)
    head = Part((0, 0, 10)).b(-4, 4, -4, 4, 10, 17, b, glow=.12).b(-4, 4, -4, 4, 15, 17, l, glow=.2).m(1, 3, -4, -3, 11, 14, '#ffffff', glow=.9, noise=0).m(1, 2, -4, -3, 11, 13, '#173a63', rough=.1, noise=0)
    al = Part((-3, 0, 10)).b(-5, -3, -4, 1, 7, 9, b, glow=.12).b(-5, -3, -5, -4, 7, 9, l, glow=.2); ar = Part((3, 0, 10)).b(3, 5, -4, 1, 7, 9, b, glow=.12).b(3, 5, -5, -4, 7, 9, l, glow=.2)
    L = Part((-1, 2, 9)).b(-12, -1, 2, 3, 7, 14, c).b(-9, -1, 2, 3, 3, 7, c).b(-12, -10, 2, 3, 12, 14, None); R = Part((1, 2, 9)).b(1, 12, 2, 3, 7, 14, c).b(1, 9, 2, 3, 3, 7, c).b(10, 12, 2, 3, 12, 14, None)
    return {'body': body, 'head': head, 'al': al, 'ar': ar, 'wl': L, 'wr': R}, []

def raider():
    """a masked face under a wide hat"""
    s, h, hd, b, bd, bl = '#e9b88f', '#8a5a34', '#5f3a20', '#2f7dff', '#1f57c4', '#7cc8ff'
    f = Part().b(-8, 8, -8, 8, 0, 16, s, noise=.02).b(-8, 8, 1, 8, 2, 16, '#3a2418').m(7, 8, -4, 8, 6, 16, '#3a2418')
    f.b(-9, 9, -9, 6, 1, 8, b, noise=.04).b(-9, 9, -9, 6, 7, 8, bl).b(-7, 7, -10, -9, 0, 7, b).b(-5, 5, -10, -9, -2, 0, b).b(-3, 3, -10, -9, -4, -2, b).b(-1, 1, -10, -9, -5, -4, bd)
    for x, z in ((-6, 4), (-2, 2), (2, 5), (5, 2), (-4, 0), (1, -1), (-7, 1), (0, -3)): f.b(x, x+1, -11, -10, z, z+1, '#ffffff', noise=0)
    f.m(2, 6, -9, -8, 9, 12, '#ffffff', noise=0).m(2, 4, -10, -9, 9, 12, '#16233f', rough=.1, noise=0).m(2, 7, -10, -8, 12, 13, '#3a2418').b(7, 10, 6, 11, 2, 7, b).b(-10, -7, 6, 11, 2, 7, b)
    hat = Part((0, 0, 14)).b(-14, 14, -14, 14, 14, 16, h)
    for a, z in ((14, 0), (13, 0)): pass
    for x in range(-14, 14):
        for y in range(-14, 14):
            if (x+.5)**2+(y+.5)**2 > 14.3**2:
                for z in (14, 15): hat.c.pop((x, y, z), None)
    hat.b(-9, 9, -9, 9, 16, 19, b).b(-8, 8, -8, 8, 19, 24, h).b(-6, 6, -6, 6, 24, 25, h).b(-2, 2, -8, 8, 24, 25, hd).b(-9, 9, -9, 9, 18, 19, bl).m(13, 15, -5, 5, 16, 17, h)
    return {'body': f, 'hat': hat}, []
def warlord():
    """a horned steel helmet with a burning look"""
    st, sl, sd, go, pu, pk = '#c9d1de', '#f2f5fa', '#7f8a9c', '#f6c33c', '#b86bff', '#ff6bff'; M = dict(metal=.55, rough=.26, noise=.03)
    f = Part().b(-8, 8, -8, 8, 0, 18, st, **M).b(-6, 6, -6, 6, 18, 20, st, **M).b(-7, 7, -9, -8, 1, 17, st, **M)
    f.b(-7, 7, -9, -7, 8, 12, '#0c0812', noise=0).m(2, 6, -9, -8, 9, 11, pk, glow=1.6, noise=0).b(-1, 1, -10, -7, 3, 17, go, metal=.6, rough=.22)
    for z in (1, 3, 5): f.m(3, 6, -10, -8, z, z+1, '#14101c', noise=0)
    f.b(-9, 9, -9, 9, 12, 14, go, metal=.6, rough=.22).m(3, 5, -10, -9, 12, 14, pu, glow=.6, noise=0).b(-9, 9, -9, 9, 0, 1, sd, **M).m(8, 9, -7, 8, 1, 8, sl, **M)
    for y in range(-8, 9): h = round(5*math.sqrt(max(0, 1-(y/9)**2))); f.b(-1, 1, y, y+1, 19, 21+h, pu if y % 3 else pk, glow=.18, rough=.6)
    for i in range(60):   # horns: out, then up, thinner to the tip
        a = i/59; x = 8.5+7.5*math.sin(a*2.1); z = 14+15*a**1.6; y = -3*a*a; r = 3.1*(1-a)**.8+.55; c = ['#fff6df', '#f2dfb2', '#d8b97e'][min(2, int((1-a)*3))]
        for X in range(int(x-4), int(x+5)):
            for Y in range(-8, 5):
                for Z in range(int(z-4), int(z+5)):
                    if (X+.5-x)**2+(Y+.5-y)**2+(Z+.5-z)**2 < r*r and (X, Y, Z) not in f.c: f.m(X, X+1, Y, Y+1, Z, Z+1, c, noise=.04)
    return {'body': f}, []
def evader():
    """a full gold crown with red stones, and the one on top floats"""
    go, gl, gd, r, rl = '#ffc62e', '#ffe38a', '#d99512', '#f0142d', '#ff7a86'; M = dict(metal=.62, rough=.2, noise=.03); f = Part()
    for i in range(-13, 13):
        for j in range(-13, 13):
            d = math.hypot(i+.5, j+.5)
            if 10.2 < d < 12.6:
                a = math.atan2(j+.5, i+.5); t = abs(((a/TAU*8+2) % 1)-.5)*2; h = round(8+11*max(0, t)**1.5)
                f.b(i, i+1, j, j+1, 0, h, go, **M)
            if 9.6 < d < 13.4: f.b(i, i+1, j, j+1, 0, 2, gl, **M); f.b(i, i+1, j, j+1, 5, 6, gd, **M)
            if d < 10.2: f.b(i, i+1, j, j+1, 1, 9 if d < 7 else 8, '#8f0d1e', rough=.9, noise=.1)
    for k in range(8):
        a = k/8*TAU; x, y = 11.5*math.cos(a), 11.5*math.sin(a); X, Y = round(x), round(y); f.b(X-1, X+1, Y-1, Y+1, 14, 21, gl, metal=.5, rough=.15, noise=0)
        b = a+TAU/16; x, y = 12.4*math.cos(b), 12.4*math.sin(b); X, Y = round(x), round(y); f.b(X-1, X+1, Y-1, Y+1, 2, 5, r, glow=.25, rough=.1, noise=0)
    g = Part((0, 0, 24))
    for z in range(-6, 7):
        for x in range(-5, 5):
            for y in range(-5, 5):
                if abs(x+.5)+abs(y+.5)+abs(z)*.9 < 5.6: g.b(x, x+1, y, y+1, 24+z, 25+z, '#ff3348' if (z > 1) ^ (x < -1) else r, glow=.3, rough=.06, noise=.12)
    return {'body': f, 'gem': g}, []

ALL = {'fox': (fox, .112, -38, (0, -2, 8.5)), 'cat': (cat, .12, -38, (0, -2, 8.5)), 'wolf': (wolf, .11, -38, (0, -3, 9)), 'rabbit': (rabbit, .112, -36, (0, -1, 10.5)), 'allay': (allay, .122, -28, (0, 0, 8.5)), 'bee': (bee, .112, -36, (0, -1, 9.5)),
       'rank-1': (raider, .088, -24, (0, 0, 10)), 'rank-2': (warlord, .084, -24, (0, 0, 12)), 'rank-3': (evader, .091, -24, (0, 0, 13.5))}
studio(size, 40 if frames > 1 else 64, pitch=15)
SKIN = None
for n in want or ALL:
    wipe(); SKIN = mat('skin', bevel=.014); fn, u, yaw, mid = ALL[n]; P, L = fn(); root = turn([], yaw); gw = glass('#dff6ff', 1, .22) if n in ('bee', 'allay') else None
    hold = bpy.data.objects.new('h', None); bpy.context.scene.collection.objects.link(hold); hold.parent = root; hold.location = tuple(-v*u for v in mid)
    for k, p in P.items(): p.make(hold, u, gw if k in ('wl', 'wr') else None)
    for p in L: p.make(hold, u)
    at = {k: tuple(p.o.location) for k, p in P.items()}; z0 = hold.location.z
    for f in range(frames):
        t = f/frames*TAU; R = lambda k, x=0, y=0, z=0: setattr(P[k].o, 'rotation_euler', Euler((math.radians(x), math.radians(y), math.radians(z)))) if k in P else None
        up = lambda k, d: setattr(P[k].o.location, 'z', at[k][2]+d*u)
        if n in ('fox', 'cat', 'wolf'):
            R('tail', 12+(6*S(t) if n == 'cat' else 0), 0, {'fox': 22*S(t), 'cat': 12*S(t), 'wolf': 30*S(2*t)}[n]); R('head', 2*S(t+1), 7*max(0, S(t)) if n != 'cat' else 0, 7*S(t-.6)); up('head', .35*S(t+.5))
        elif n == 'rabbit': R('ears', -8+9*S(2*t), 0, 0); R('head', 3*S(2*t+1)); hold.location.z = z0+1.4*u*max(0, S(t))**1.5
        elif n in ('bee', 'allay'):
            w = 26*S(3*t); R('wl', *( (0, 18+w, 0) if n == 'bee' else (0, 0, 18+w))); R('wr', *((0, -18-w, 0) if n == 'bee' else (0, 0, -18-w))); hold.location.z = z0+1.1*u*S(t); R('head', 3*S(t+1)); R('al', 8*S(t)); R('ar', -8*S(t))
        else:
            root.rotation_euler.z = math.radians(yaw+(26*S(t) if frames > 1 else 0))
            if n == 'rank-3': R('gem', 0, 0, f/frames*90); up('gem', 1.2*S(2*t))
            if n == 'rank-1': R('hat', 2.5*S(2*t+.6))
        shoot(out/(f'{n}.png' if frames == 1 else f'{n}-{f:02d}.png'))
