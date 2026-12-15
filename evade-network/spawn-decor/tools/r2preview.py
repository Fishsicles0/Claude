"""Round-2 preview: the after top-down render with every new lantern marked by a warm glow, plus a night-style dim version.
usage: r2preview.py report.json top.png schem_width schem_length out.png [--title T]"""
import sys, json, argparse
from PIL import Image, ImageDraw, ImageFilter, ImageFont
ap = argparse.ArgumentParser()
ap.add_argument('report'); ap.add_argument('top'); ap.add_argument('W', type=int); ap.add_argument('L', type=int); ap.add_argument('out')
ap.add_argument('--title', default='')
a = ap.parse_args()
r = json.load(open(a.report))
im = Image.open(a.top).convert('RGB')
sx, sz = im.width / a.W, im.height / a.L
spots = [(x, z) for x, y, z in r.get('lantern_spots', [])] + [(x, z) for x, y, z in r.get('eave_spots', [])]
night = Image.eval(im, lambda v: int(v * 0.35))
glow = Image.new('RGB', im.size, (0, 0, 0))
g = ImageDraw.Draw(glow)
rad = max(6, int(sx * 3.2))
for x, z in spots:
    cx, cy = (x + 0.5) * sx, (z + 0.5) * sz
    g.ellipse((cx - rad, cy - rad, cx + rad, cy + rad), fill=(255, 170, 60))
glow = glow.filter(ImageFilter.GaussianBlur(rad * 0.6))
lit = Image.composite(Image.blend(night, glow, 0.0), night, Image.new('L', im.size, 0))
lit = Image.fromarray(__import__('numpy').clip(__import__('numpy').asarray(night, 'int32') + __import__('numpy').asarray(glow, 'int32') * 0.9, 0, 255).astype('uint8'))
d = ImageDraw.Draw(lit)
for x, z in spots:
    cx, cy = (x + 0.5) * sx, (z + 0.5) * sz
    d.ellipse((cx - 2.5, cy - 2.5, cx + 2.5, cy + 2.5), fill=(255, 235, 160))
try:
    f = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 34)
except Exception:
    f = ImageFont.load_default()
pad = 70
out = Image.new('RGB', (im.width * 2 + 30, im.height + pad), (20, 20, 24))
out.paste(im, (0, pad)); out.paste(lit, (im.width + 30, pad))
dd = ImageDraw.Draw(out)
dd.text((16, 16), (a.title + '  day view').strip(), fill='white', font=f)
dd.text((im.width + 46, 16), f'night view: {len(spots)} new lanterns', fill=(255, 210, 140), font=f)
out.save(a.out)
