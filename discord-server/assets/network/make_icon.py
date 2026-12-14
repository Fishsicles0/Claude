import math, os, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
OUT = sys.argv[1]
W = 512; N = 60; SS = 2  # supersample the vector bits
src = Image.open("assets/rich-presence-cover.jpg").convert("RGB")
E = src.crop((150, 270, 870, 810))
sc = 340 / E.width; E = E.resize((int(E.width*sc), int(E.height*sc)), Image.LANCZOS)
r, g, b = E.split()
m = ImageChops.multiply(r.point(lambda v: 255 if v > 150 else 0), ImageChops.subtract(r, g).point(lambda v: 255 if v > 95 else 0))
m = m.filter(ImageFilter.MinFilter(3)).filter(ImageFilter.MaxFilter(3)).filter(ImageFilter.GaussianBlur(0.7))
ox, oy = (W-E.width)//2 + 4, (W-E.height)//2
Em = Image.new("L", (W, W)); Em.paste(m, (ox, oy))
Eimg = Image.new("RGB", (W, W)); Eimg.paste(E, (ox, oy))
# Background: deep radial red
bg = Image.new("RGB", (W, W), (6, 3, 5))
rad = Image.new("L", (W, W)); ImageDraw.Draw(rad).ellipse((60, 60, W-60, W-60), fill=255)
rad = rad.filter(ImageFilter.GaussianBlur(110))
bg = Image.composite(Image.new("RGB", (W, W), (48, 8, 14)), bg, rad)
glow_col = Image.new("RGB", (W, W), (255, 36, 52))
gl1 = Em.filter(ImageFilter.GaussianBlur(10)); gl2 = Em.filter(ImageFilter.GaussianBlur(34))
rnd = random.Random(7)
emb = [(rnd.uniform(40, W-40), rnd.uniform(0, 1), rnd.uniform(0.6, 1.0), rnd.uniform(1.2, 3.2), rnd.uniform(0, 6.28)) for _ in range(46)]
frames = []
for i in range(N):
    t = i / N; ph = 2*math.pi*t
    pulse = 0.5 + 0.5*math.sin(ph)
    f = bg.copy()
    # rotating ring arcs (supersampled)
    ring = Image.new("L", (W*SS, W*SS)); d = ImageDraw.Draw(ring)
    c = W*SS/2; R1 = 228*SS; R2 = 214*SS
    rot = 360*t
    for k in range(3):
        a0 = rot + k*120; d.arc((c-R1, c-R1, c+R1, c+R1), a0, a0+70, fill=150, width=3*SS)
    for k in range(4):
        a0 = -rot*1.5 + k*90; d.arc((c-R2, c-R2, c+R2, c+R2), a0, a0+22, fill=90, width=2*SS)
    ring = ring.resize((W, W), Image.LANCZOS)
    ringg = ring.filter(ImageFilter.GaussianBlur(6))
    f = Image.composite(Image.new("RGB", (W, W), (255, 60, 70)), f, ImageChops.add(ring, ringg.point(lambda v: v//2)))
    # glow
    f = Image.composite(glow_col, f, gl2.point(lambda v: int(v*(0.45+0.45*pulse))))
    f = Image.composite(Image.new("RGB", (W, W), (255, 80, 90)), f, gl1.point(lambda v: int(v*0.35)))
    # embers rising, looping seamlessly
    el = Image.new("L", (W*SS, W*SS)); de = ImageDraw.Draw(el)
    for x, y0, br, sz, wob in emb:
        y = ((y0 - t) % 1.0)
        py = (60 + y*(W-60)) * SS; px = (x + 10*math.sin(ph*2 + wob)) * SS
        a = br * math.sin(math.pi*y)  # fade in/out at edges
        s = sz*SS
        de.ellipse((px-s, py-s, px+s, py+s), fill=int(255*a))
    el = el.resize((W, W), Image.LANCZOS)
    f = Image.composite(Image.new("RGB", (W, W), (255, 150, 110)), f, ImageChops.add(el, el.filter(ImageFilter.GaussianBlur(4))))
    # the E
    f.paste(Eimg, (0, 0), Em)
    # inner highlight sweep (twice per loop is too busy: once, first half)
    if t < 0.5:
        x = int(-220 + (W+440)*(t/0.5)); band = Image.new("L", (W, W))
        ImageDraw.Draw(band).polygon([(x, 0), (x+60, 0), (x-120, W), (x-180, W)], fill=200)
        band = ImageChops.multiply(band.filter(ImageFilter.GaussianBlur(12)), Em)
        f = Image.composite(Image.new("RGB", (W, W), (255, 240, 242)), f, band)
    # flash on the sweep exit
    frames.append(f)
pal = [fr.quantize(colors=255, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG) for fr in frames]
pal[0].save(OUT, save_all=True, append_images=pal[1:], duration=40, loop=0, optimize=False, disposal=1)
print(os.path.getsize(OUT)//1024, "KB")
strip = Image.new("RGB", (256*5, 256))
for j, k in enumerate((0, 10, 20, 35, 50)): strip.paste(frames[k].resize((256, 256), Image.LANCZOS), (j*256, 0))
strip.save(os.path.join(os.path.dirname(OUT), "strip.png"))
