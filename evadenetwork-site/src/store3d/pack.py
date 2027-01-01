"""Cuts the renders to size and packs them for the page. usage: pack.py ITEMS STILLS PETS RANKS PLAYER MOVING_OUT"""
import sys, pathlib, runpy
from PIL import Image
I, S, P, R, PL = map(pathlib.Path, sys.argv[1:6]); root = pathlib.Path(__file__).resolve().parents[2]; A = root/'site/assets'; M = pathlib.Path(sys.argv[6]); M.mkdir(parents=True, exist_ok=True)   # the big sheet and the moving ones go to storage (R2, /media/store/)
sys.path.insert(0, str(root/'src/store')); import icons
def box(ims, pad=.03):   # one square around everything that shows, the same for every frame
    b = [i.getchannel('A').point(lambda v: 255 if v > 8 else 0).getbbox() for i in ims]; x0, y0, x1, y1 = min(k[0] for k in b), min(k[1] for k in b), max(k[2] for k in b), max(k[3] for k in b)
    s = max(x1-x0, y1-y0)*(1+2*pad); cx, cy = (x0+x1)/2, (y0+y1)/2; return tuple(round(v) for v in (cx-s/2, cy-s/2, cx+s/2, cy+s/2))
def fit(i, n, b=None): return i.crop(b or box([i])).resize((n, n), Image.LANCZOS)
size = lambda f: print(f.name, f.stat().st_size//1024, 'KB')
N, COLS = 288, 10; RK = {'rank-outlaw': 'rank-1', 'rank-warlord': 'rank-2', 'rank-evader': 'rank-3'}
pic = {n: fit(Image.open((S/f'{RK[n]}.png') if n in RK else I/f'{n}.png').convert('RGBA'), N) for n in icons.names}
sh = Image.new('RGBA', (N*COLS, N*-(-len(icons.names)//COLS)))
for k, n in enumerate(icons.names): sh.paste(pic[n], (k % COLS*N, k//COLS*N))
sh.save(M/'items-5.webp', quality=80, alpha_quality=88, method=6); size(M/'items-5.webp')
home = ['rank-evader', 'berserk', 'book-legendary', 'key-rare', 'lightning', 'trail-bubbles']; h = Image.new('RGBA', (N*6, N))
for k, n in enumerate(home): h.paste(pic[n], (k*N, 0))
h.save(A/'store-home.webp', quality=84, method=6); size(A/'store-home.webp')
pets = ['fox', 'cat', 'wolf', 'rabbit', 'allay', 'bee']; h = Image.new('RGBA', (160*6, 160))
for k, n in enumerate(pets): h.paste(fit(Image.open(S/f'{n}.png').convert('RGBA'), 160), (k*160, 0))
h.save(A/'pets-2.webp', quality=86, method=6); size(A/'pets-2.webp')
def loop(d, n, out, px, ms):
    f = [Image.open(x).convert('RGBA') for x in sorted(d.glob(n+'-*.png')) or [S/f'{n}.png']]; b = box(f); f = [fit(i, px, b) for i in f]
    f[0].save(M/f'{out}.avif', save_all=True, append_images=f[1:], duration=ms, quality=62, speed=5); f[0].save(A/f'{out}-still.webp', quality=86, method=6); size(M/f'{out}.avif')
for n in pets: loop(P, n, 'pet-'+n, 240, 50)
for n in ('rank-1', 'rank-2', 'rank-3'): loop(R, n, n, 288, 50)
p = Image.open(PL); p.resize((round(p.width*480/p.height), 480), Image.LANCZOS).save(A/'rank-player.webp', quality=86, method=6); size(A/'rank-player.webp')
