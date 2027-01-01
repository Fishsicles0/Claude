"""The stand-in player of the preview in 3D, from his front picture (rank-player.png in ../store3d). usage: player.py OUT.png"""
import sys, pathlib
from base import *
from PIL import Image
im = Image.open(pathlib.Path(__file__).with_name('player-front.png')).convert('RGB').resize((16, 32), 0); px = im.load()
studio(900, 64, pitch=24, dist=12); u = .1; c = {}; hair = hexc('#3a2418')
def part(x0, x1, z0, z1, d, side=None, grow=0):
    for x in range(x0, x1):
        for y in range(-d, d):
            for z in range(z0, z1):
                edge = x in (x0, x1-1) or z in (z0, z1-1) or y in (-d, d-1)
                if not edge: continue
                col = px[x+8, 31-z]
                if y > -d and side: col = side(x, y, z, col)
                c[x, y, z] = (col, 0, 0, .6)
part(-8, -4, 12, 24, 2); part(4, 8, 12, 24, 2); part(-4, 4, 12, 24, 2); part(-4, 0, 0, 12, 2); part(0, 4, 0, 12, 2)
part(-4, 4, 24, 32, 4, lambda x, y, z, col: hair if z > 29 or y > 0 or (z > 27 and y > -3) else hexc('#d9a07a'))
o = voxels(c, u, (0, 0, -1.6), mat('skin', bevel=.01)); turn([o], 42); shoot(sys.argv[1])
i = Image.open(sys.argv[1]); i.crop(i.getbbox()).save(sys.argv[1])
