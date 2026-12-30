#!/usr/bin/env python3
"""Draws the original player skins used in Evade's ad footage (no real player's skin): techwear sets; the lead wears off-white so they read against any sky."""
import random, sys
from PIL import Image
OUT = 'src/gametest/resources/assets/minecraft/textures/entity/player/wide/'

def skin(name, base, trim, hair, tone, eye, seed):
    r = random.Random(seed)
    im = Image.new('RGBA', (64, 64)); px = im.load()
    def sh(c, k): return tuple(max(0, min(255, int(v * k))) for v in c) + (255,)
    def box(x, y, w, h, c, amp=.07, grad=.16):
        for j in range(h):
            for i in range(w):
                px[x+i, y+j] = sh(c, 1 + r.uniform(-amp, amp) + grad * (.5 - j / max(1, h-1)))
    def part(u, v, w, h, d, c):          # a cuboid's whole unwrap
        box(u+d, v, w, d, c, grad=0); box(u+d+w, v, w, d, sh(c, .7)[:3], grad=0)
        box(u, v+d, 2*(w+d), h, c)
    # head
    part(0, 0, 8, 8, 8, tone)
    box(8, 0, 8, 8, hair, grad=0)
    for x0, w in ((0, 8), (16, 8), (24, 8)): box(x0, 8, w, 8 if x0 == 24 else 5, hair)
    box(8, 8, 8, 2, hair)
    for x in (8, 9, 13, 15): px[x, 10] = sh(hair, .9)
    for x, c in ((9, (245, 245, 245)), (10, eye), (13, eye), (14, (245, 245, 245))): px[x, 12] = c + (255,)
    for x in range(8, 16):                # half mask
        for y in (13, 14, 15): px[x, y] = sh(base, 1.15 if y == 13 else .95)
    for x in list(range(0, 8)) + list(range(16, 24)):
        for y in (13, 14, 15): px[x, y] = sh(base, .95)
    for x in (10, 11, 12, 13): px[x, 14] = sh(trim, .95)
    # body, arms, legs
    part(16, 16, 8, 12, 4, base)
    for y in range(20, 32):
        for x in (23, 24): px[x, y] = sh(base, .62)
    for x in range(20, 28): px[x, 20] = sh(base, 1.5)
    for (x, y) in ((25, 22), (26, 22), (25, 23), (26, 23), (25, 24)): px[x, y] = sh(trim, 1)
    for x in range(16, 40): px[x, 29] = sh((58, 60, 66), 1 + r.uniform(-.1, .1))
    for x in (23, 24): px[x, 29] = sh((180, 184, 190), 1)
    for i in range(6): px[33+i//2, 21+i] = sh(trim, 1); px[38-i//2, 21+i] = sh(trim, 1)   # back chevron
    for u, v in ((40, 16), (32, 48)):
        part(u, v, 4, 12, 4, base)
        for x in range(u, u+16):
            px[x, v+8] = sh(trim, 1 + r.uniform(-.06, .06))
            for y in (v+13, v+14, v+15): px[x, y] = sh((40, 41, 46), 1 + r.uniform(-.12, .12))
    for u, v in ((0, 16), (16, 48)):
        part(u, v, 4, 12, 4, sh(base, 1.35)[:3] if sum(base) < 400 else (52, 54, 62))
        for x in range(u, u+16):
            for y in (v+13, v+14): px[x, y] = sh((24, 25, 28), 1 + r.uniform(-.12, .12))
            px[x, v+15] = sh((225, 226, 230), 1 + r.uniform(-.05, .05))
            if x % 4 == 0: px[x, v+8] = sh((70, 72, 80), 1)
    # hood (outer layer); the lead has it down
    if sum(base) > 400: im.save(OUT + name + '.png'); return
    for x in range(32, 64):
        for y in range(8, 16):
            front = 40 <= x < 48
            if not front or y == 8 or (x in (40, 47) and y < 13): px[x, y] = sh(base, 1.2 + r.uniform(-.07, .07))
    box(40, 0, 8, 8, sh(base, 1.2)[:3], grad=0)
    for x in range(40, 48): px[x, 8] = sh(trim, .9)
    im.save(OUT + name + '.png')

skin('evade_ace', (206, 207, 212), (225, 29, 46), (96, 66, 44), (222, 178, 146), (70, 120, 160), 1)
skin('evade_foe1', (92, 98, 108), (238, 238, 240), (70, 50, 34), (205, 158, 122), (60, 90, 60), 2)
skin('evade_foe2', (62, 74, 92), (226, 160, 52), (26, 24, 26), (140, 98, 72), (60, 40, 30), 3)
skin('evade_foe3', (110, 92, 72), (60, 130, 120), (170, 130, 70), (232, 190, 160), (60, 110, 150), 4)
