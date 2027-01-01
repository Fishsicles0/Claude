"""Every store item as a small 3D model, built from its pixel picture in ../store/icons.py. usage: items.py OUTDIR [name ...]"""
import sys, pathlib, math
from base import *
import icons as I
out = pathlib.Path(sys.argv[1]); want = sys.argv[2:]; out.mkdir(exist_ok=True, parents=True)
GOLD, STEEL = {I.rgb(I.C[c]) for c in 'yYO' if c in I.C}, {I.rgb(I.C[c]) for c in 'WgGw' if c in I.C}
METAL_Y = {'time-warp','crown','key','key-common','key-rare','crate','bell','tag-goat','rank-evader','rank-warlord','kill-goldrush','trail-gold','tracker','pocket-bard','join-legend','legendary-plunder','gem','kit'}
METAL_W = {'ninja-star','berserk','grappling-hook','guard-shell','rank-warlord','tag-sweat','kit','pearl-lock','anti-trap-beacon','key-common','key-rare','lightning'}
GLOW = {'look','adrenaline','bloodlust','flash','lightning','sparks','fireworks','sunstone','soul','sigil','kill-frost','frost-nova','ender','trail-gold','kill-confetti','trail-bubbles','trail-snow','power-cut','shatter','heart','stone-gaze'}
FLAT = {'sparks','fireworks','trail-snow','kill-confetti','trail-gold','trail-bubbles','web-bomb'}
SRC = {**I.A, **I.NEW}
for t, m in I.KEY.items(): SRC['key-'+t] = I.A['key'].translate(str.maketrans(m))
BOOKS = {f'{t}-{n}'+('-'+'i'*l[0] if l else ''): (t, n, l[0] if l else 0) for t, n, *l in I.B}; BOOKS.update({'book-'+t: (t, 'scholar', 0) for t in I.COVER})

def relief(g, cap):
    """how thick each pixel is: thin at the edge, thicker inside, so a ball gets round"""
    n = len(g); on = lambda x, y: 0 <= x < n and 0 <= y < n and g[y][x] is not None; d = {}
    for y in range(n):
        for x in range(n):
            if not on(x, y): continue
            best = 99
            for b in range(-9, 10):
                for a in range(-9, 10):
                    if not on(x+a, y+b): best = min(best, math.hypot(a, b))
            d[x, y] = 1+min(cap, round(math.sqrt(max(0, best-.5))*1.5))
    return d
import os
FINE = True
def item(name):
    g = I.grid(SRC[name], 14); g = I.double(g) if FINE else g; n = len(g); th = relief(g, 0 if name in FLAT else 3 if FINE else 2); cells = {}
    for (x, y), d in th.items():
        c = g[y][x]; gold = c in GOLD and name in METAL_Y; steel = c in STEEL and name in METAL_W
        for z in range(-d, d): cells[x, z, n-1-y] = (c, .55 if gold else .5 if steel else 0, .35 if name in GLOW else 0, .24 if gold or steel else .36)
    xs = [k[0] for k in cells]; zs = [k[2] for k in cells]; w = max(max(xs)-min(xs), max(zs)-min(zs))+1; u = 2.42/w
    o = voxels(cells, u, (-(min(xs)+max(xs)+1)/2*u, 0, -(min(zs)+max(zs)+1)/2*u)); turn([o], -26, 0)
def book(tier, emb, level):
    base, hi, lo, trim = (hexc(h) for h in I.COVER[tier]); lea = mat('lea', base, 0, .5, 0, .35); dark = mat('dark', lo, 0, .5); gold = mat('gold', trim, .9 if tier != 'common' else .6, .24); page = mat('page', hexc('#efe3cb'), 0, .8, 0, 0); edge = mat('edge', hexc('#b9ab93'), 0, .9, 0, 0)
    O = [box((0, -.33, 0), (1.9, .12, 2.5), lea, .05), box((0, .33, 0), (1.9, .12, 2.5), lea, .05), box((-.93, 0, 0), (.16, .74, 2.5), dark, .06), box((.03, 0, 0), (1.74, .54, 2.32), page, .02)]
    for k in range(-3, 4): O.append(box((.04, k*.075, 0), (1.745, .018, 2.325), edge, 0))
    for z in (-.78, .78): O.append(box((-.95, 0, z), (.17, .8, .13), gold, .03))
    def corner(x, z): O.append(box((x-.17*(1 if x > 0 else -1), -.4, z), (.44, .05, .13), gold, .02)); O.append(box((x, -.4, z-.16*(1 if z > 0 else -1)), (.13, .05, .44), gold, .02))
    for x, z in {'common': [], 'rare': [(.86, 1.16), (.86, -1.16)], 'legendary': [(.86, 1.16), (.86, -1.16), (-.7, 1.16), (-.7, -1.16)]}[tier]: corner(x, z)
    if tier == 'legendary':
        for z in (1.16, -1.16): O.append(box((.08, -.395, z), (1.3, .03, .06), gold, .01))
    g = I.double(I.grid(I.EMB[emb], 12)); th = relief(g, 2); cells = {}
    for (x, y), d in th.items(): cells.update({(x, -z, 23-y): (g[y][x], 0, .28, .3) for z in range(d+1)})
    u = 1.3/24; O.append(voxels(cells, u, (.09-12*u, -.4, .1-12*u)))
    for k in range(level): O.append(box((.62-.2*k, -.42, -.86), (.1, .07, .3), mat('lv', (255, 255, 255), 0, .3, .4), .02))
    turn(O, -28, 0)
studio(448, 48)
for n in want or I.names:
    if (out/f'{n}.png').exists() and not want: continue
    wipe(); book(*BOOKS[n]) if n in BOOKS else item(n); shoot(out/f'{n}.png'); print('ok', n, flush=True)
