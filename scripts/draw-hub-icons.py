#!/usr/bin/env python3
"""Draws the Evade hub's module glyphs (one per module, see gui/menu/ModuleIcons.java) into
assets/evade/textures/gui/hub/: white line icons on the same 96-unit grid, stroke and 24/48/96/192 px mip chain as
the nav icons (it reuses draw-nav-icons.py's canvas and save()).

Usage: python3 scripts/draw-hub-icons.py   (needs Pillow)
"""
import importlib.util
import math
import pathlib
import sys

HERE = pathlib.Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("navicons", HERE / "draw-nav-icons.py")
nav = importlib.util.module_from_spec(spec)
spec.loader.exec_module(nav)
nav.OUT = nav.ROOT / "hub"
W, WHITE = nav.W, nav.WHITE
canvas, save, cap = nav.canvas, nav.save, nav.round_cap

ICONS = {}


def icon(fn):
    ICONS[fn.__name__] = fn
    return fn


def line(d, *pts, w=W):
    """A stroke through pts. Every point gets a dot, so ends and corners are round and no joint shows a notch."""
    d.line(list(pts), fill=WHITE, width=w)
    for p in pts:
        cap(d, *p, w)


def loop(d, *pts, w=W):
    """A closed stroke."""
    line(d, *pts, pts[0], w=w)


def bezier(p0, p1, p2, p3, n=48):
    """Points along a cubic curve, for line() and loop()."""
    out = []
    for i in range(n + 1):
        t = i / n
        a, b, c, e = (1 - t) ** 3, 3 * t * (1 - t) ** 2, 3 * t * t * (1 - t), t ** 3
        out.append((a * p0[0] + b * p1[0] + c * p2[0] + e * p3[0], a * p0[1] + b * p1[1] + c * p2[1] + e * p3[1]))
    return out


def circle(d, cx, cy, r, w=W, fill=False):
    if fill:
        d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=WHITE)
    else:
        d.ellipse((cx - r, cy - r, cx + r, cy + r), outline=WHITE, width=w)


def box(d, x1, y1, x2, y2, r=10, w=W):
    d.rounded_rectangle((x1, y1, x2, y2), radius=r, outline=WHITE, width=w)


def arc(d, cx, cy, r, a1, a2, w=W):
    """An arc whose stroke is centred on r (Pillow draws it inside the box), so its round ends sit on the stroke."""
    o = r + w / 2
    d.arc((cx - o, cy - o, cx + o, cy + o), a1, a2, fill=WHITE, width=w)
    for a in (a1, a2):
        t = math.radians(a)
        cap(d, cx + r * math.cos(t), cy + r * math.sin(t), w)


def wave(d, y, x1=14, x2=82, amp=5, w=W):
    pts = [(x, y + amp * math.sin((x - x1) / (x2 - x1) * math.tau * 1.5)) for x in range(x1, x2 + 1)]
    line(d, *pts, w=w)


def slash(d):
    line(d, (16, 16), (80, 80))


# ---------------------------------------------------------------- visuals

@icon
def fog_off():
    im, d = canvas()
    for y in (30, 48, 66):
        wave(d, y)
    slash(d)
    save(im, "fog_off")


@icon
def eye_off():
    im, d = canvas()
    pts = [(48 + 40 * math.cos(math.radians(a)), 48 + 24 * math.sin(math.radians(a))) for a in range(0, 361, 2)]
    loop(d, *pts)
    circle(d, 48, 48, 10, fill=True)
    slash(d)
    save(im, "eye_off")


@icon
def sun():
    im, d = canvas()
    circle(d, 48, 48, 15)
    for i in range(8):
        t = math.radians(i * 45)
        line(d, (48 + 26 * math.cos(t), 48 + 26 * math.sin(t)), (48 + 38 * math.cos(t), 48 + 38 * math.sin(t)))
    save(im, "sun")


@icon
def droplet():
    im, d = canvas()
    pts = [(48, 10)]
    for a in range(-30, 211, 2):
        t = math.radians(a)
        pts.append((48 + 26 * math.cos(t), 60 + 26 * math.sin(t)))
    pts.append((48, 10))
    line(d, *pts)
    arc(d, 48, 60, 14, 100, 160, w=W - 2)
    save(im, "droplet")


def star4(d, cx, cy, r, w=W):
    k = r * 0.28
    pts = [(cx, cy - r), (cx + k, cy - k), (cx + r, cy), (cx + k, cy + k), (cx, cy + r), (cx - k, cy + k), (cx - r, cy), (cx - k, cy - k)]
    d.polygon(pts, fill=WHITE)


@icon
def sparkles():
    im, d = canvas()
    star4(d, 40, 52, 30)
    star4(d, 74, 22, 14)
    star4(d, 76, 76, 10)
    save(im, "sparkles")


@icon
def orbit():
    im, d = canvas()
    box(d, 24, 36, 72, 70, r=8)
    circle(d, 48, 53, 6, fill=True)
    line(d, (38, 36), (42, 28), (54, 28), (58, 36))
    arc(d, 48, 50, 42, 200, 330)
    line(d, (85, 13), (84.4, 29), (68, 28))
    save(im, "orbit")


@icon
def blur():
    im, d = canvas()
    line(d, (34, 28), (82, 28))
    line(d, (20, 48), (82, 48))
    line(d, (40, 68), (82, 68))
    line(d, (12, 28), (20, 28), w=W - 2)
    line(d, (22, 68), (28, 68), w=W - 2)
    save(im, "blur")


@icon
def zoom_in():
    im, d = canvas()
    circle(d, 40, 40, 26)
    line(d, (60, 60), (84, 84), w=W + 2)
    line(d, (40, 28), (40, 52))
    line(d, (28, 40), (52, 40))
    save(im, "zoom_in")


@icon
def tooltip():
    im, d = canvas()
    box(d, 12, 16, 84, 64, r=10)
    d.polygon([(34, 62), (48, 62), (34, 80)], fill=WHITE)
    line(d, (28, 34), (68, 34))
    line(d, (28, 48), (56, 48))
    save(im, "tooltip")


@icon
def bar():
    im, d = canvas()
    box(d, 10, 38, 86, 58, r=10)
    d.rounded_rectangle((16, 44, 56, 52), radius=4, fill=WHITE)
    line(d, (36, 22), (60, 22))
    save(im, "bar")


@icon
def grid():
    im, d = canvas()
    box(d, 12, 12, 84, 84, r=8)
    for v in (36, 60):
        line(d, (v, 16), (v, 80))
        line(d, (16, v), (80, v))
    save(im, "grid")


@icon
def hash():
    im, d = canvas()
    line(d, (38, 14), (30, 82))
    line(d, (66, 14), (58, 82))
    line(d, (16, 34), (82, 34))
    line(d, (12, 62), (78, 62))
    save(im, "hash")


@icon
def heart():
    im, d = canvas()
    pts = []
    for a in range(0, 361, 2):
        t = math.radians(a)
        x = 16 * math.sin(t) ** 3
        y = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
        pts.append((48 + x * 2.3, 46 + y * 2.3))
    loop(d, *pts)
    save(im, "heart")


@icon
def brackets():
    im, d = canvas()
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        cx, cy = 48 - sx * 34, 48 - sy * 34
        line(d, (cx + sx * 18, cy), (cx, cy), (cx, cy + sy * 18))
    box(d, 36, 36, 60, 60, r=4)
    save(im, "brackets")


@icon
def highlight():
    im, d = canvas()
    box(d, 14, 22, 70, 78, r=8)
    star4(d, 72, 22, 16)
    save(im, "highlight")


@icon
def drop():
    im, d = canvas()
    d.rounded_rectangle((32, 12, 64, 44), radius=6, outline=WHITE, width=W)
    line(d, (48, 54), (48, 82))
    line(d, (36, 70), (48, 82), (60, 70))
    save(im, "drop")


@icon
def sword():
    im, d = canvas()
    line(d, (78, 18), (34, 62))
    line(d, (78, 18), (82, 14))
    line(d, (26, 50), (46, 70))
    line(d, (30, 66), (16, 80), w=W + 2)
    save(im, "sword")


@icon
def layers():
    im, d = canvas()
    for i, y in enumerate((30, 48, 66)):
        pts = [(48, y - 16), (84, y), (48, y + 16), (12, y), (48, y - 16)]
        if i == 0:
            line(d, *pts)
        else:
            line(d, (12, y), (48, y + 16), (84, y))
    save(im, "layers")


@icon
def lines():
    im, d = canvas()
    box(d, 14, 14, 82, 82, r=10)
    for y in (34, 48, 62):
        line(d, (28, y), (68, y))
    save(im, "lines")


@icon
def potion():
    im, d = canvas()
    line(d, (38, 14), (58, 14))
    line(d, (42, 16), (42, 34))
    line(d, (54, 16), (54, 34))
    circle(d, 48, 60, 24)
    wave(d, 62, 30, 66, amp=3, w=W - 2)
    save(im, "potion")


@icon
def tnt():
    im, d = canvas()
    box(d, 16, 30, 80, 82, r=6)
    line(d, (20, 48), (76, 48))
    line(d, (20, 64), (76, 64))
    line(d, (48, 30), (52, 18), (62, 12))
    star4(d, 70, 10, 8)
    save(im, "tnt")


@icon
def shield():
    im, d = canvas()
    right = bezier((80, 46), (80, 66), (66, 79), (48, 86))
    left = [(96 - x, y) for x, y in reversed(right)]
    pts = [(48, 10), (80, 22), *right, *left, (16, 22), (48, 10)]
    line(d, *pts)
    save(im, "shield")


@icon
def fov():
    im, d = canvas()
    line(d, (14, 66), (82, 22))
    line(d, (14, 66), (82, 82))
    arc(d, 14, 66, 30, -33, 13)
    save(im, "fov")


@icon
def gauge():
    im, d = canvas()
    arc(d, 48, 58, 36, 180, 360)
    line(d, (48, 58), (68, 36))
    circle(d, 48, 58, 6, fill=True)
    line(d, (12, 76), (84, 76))
    save(im, "gauge")


@icon
def lock():
    im, d = canvas()
    box(d, 20, 42, 76, 84, r=8)
    arc(d, 48, 40, 16, 180, 360)
    line(d, (32, 40), (32, 44))
    line(d, (64, 40), (64, 44))
    circle(d, 48, 62, 5, fill=True)
    save(im, "lock")


@icon
def speaker():
    im, d = canvas()
    loop(d, (14, 38), (26, 38), (42, 24), (42, 72), (26, 58), (14, 58))
    arc(d, 42, 48, 20, -40, 40)
    arc(d, 42, 48, 36, -40, 40)
    save(im, "speaker")


@icon
def clock():
    im, d = canvas()
    circle(d, 48, 48, 36)
    line(d, (48, 26), (48, 48), (64, 58))
    save(im, "clock")


@icon
def sprint():
    im, d = canvas()
    line(d, (18, 22), (44, 48), (18, 74))
    line(d, (48, 22), (74, 48), (48, 74))
    save(im, "sprint")


@icon
def cloud():
    im, d = canvas()
    # the outline of three puffs on a flat base: the whole shape, then the same shape smaller cut out of it
    for grow, colour in ((W / 2, WHITE), (-W / 2, nav.CLEAR)):
        for cx, cy, r in ((30, 58, 18), (50, 44, 22), (69, 60, 16)):
            k = r + grow
            d.ellipse((cx - k, cy - k, cx + k, cy + k), fill=colour)
        d.rounded_rectangle((30, 50, 69, 76 + grow), fill=colour)
    save(im, "cloud")


@icon
def chat():
    im, d = canvas()
    box(d, 12, 14, 84, 66, r=14)
    d.polygon([(26, 64), (42, 64), (22, 84)], fill=WHITE)
    save(im, "chat")


@icon
def chat_dots():
    im, d = canvas()
    box(d, 12, 14, 84, 66, r=14)
    d.polygon([(26, 64), (42, 64), (22, 84)], fill=WHITE)
    for x in (32, 48, 64):
        circle(d, x, 40, 5, fill=True)
    save(im, "chat_dots")


@icon
def face():
    im, d = canvas()
    box(d, 18, 18, 78, 78, r=6)
    d.rounded_rectangle((32, 40, 40, 48), radius=1, fill=WHITE)
    d.rounded_rectangle((56, 40, 64, 48), radius=1, fill=WHITE)
    line(d, (36, 62), (60, 62))
    save(im, "face")


@icon
def tabs():
    im, d = canvas()
    box(d, 12, 30, 84, 82, r=8)
    line(d, (16, 38), (16, 18), (36, 18), (42, 32))
    line(d, (52, 18), (66, 18), (72, 32))
    save(im, "tabs")


@icon
def film():
    im, d = canvas()
    box(d, 12, 20, 84, 76, r=8)
    line(d, (30, 24), (30, 72))
    line(d, (66, 24), (66, 72))
    d.polygon([(42, 36), (58, 48), (42, 60)], fill=WHITE)
    save(im, "film")


@icon
def smile():
    im, d = canvas()
    circle(d, 48, 48, 36)
    circle(d, 36, 40, 5, fill=True)
    circle(d, 60, 40, 5, fill=True)
    arc(d, 48, 50, 18, 25, 155)
    save(im, "smile")


@icon
def badge():
    im, d = canvas()
    pts = []
    for i in range(13):
        t = math.radians(i * 30 - 90)
        r = 38 if i % 2 == 0 else 30
        pts.append((48 + r * math.cos(t), 48 + r * math.sin(t)))
    line(d, *pts)
    line(d, (36, 48), (45, 57), (61, 39))
    save(im, "badge")


@icon
def ping():
    im, d = canvas()
    circle(d, 48, 48, 8, fill=True)
    circle(d, 48, 48, 22)
    arc(d, 48, 48, 38, 200, 340)
    save(im, "ping")


@icon
def broadcast():
    im, d = canvas()
    circle(d, 48, 48, 7, fill=True)
    for r in (20, 34):
        arc(d, 48, 48, r, -40, 40)
        arc(d, 48, 48, r, 140, 220)
    save(im, "broadcast")


@icon
def mic():
    im, d = canvas()
    d.rounded_rectangle((36, 10, 60, 56), radius=12, outline=WHITE, width=W)
    arc(d, 48, 42, 26, 10, 170)
    line(d, (48, 68), (48, 84))
    line(d, (34, 84), (62, 84))
    save(im, "mic")


@icon
def home():
    im, d = canvas()
    line(d, (12, 46), (48, 14), (84, 46))
    line(d, (24, 38), (24, 82), (72, 82), (72, 38))
    line(d, (40, 82), (40, 60), (56, 60), (56, 82))
    save(im, "home")


@icon
def trophy():
    im, d = canvas()
    line(d, (28, 14), (68, 14))
    arc(d, 48, 30, 20, 0, 180)
    line(d, (28, 14), (28, 30))
    line(d, (68, 14), (68, 30))
    arc(d, 26, 30, 10, 90, 270, w=W - 2)
    arc(d, 70, 30, 10, -90, 90, w=W - 2)
    line(d, (48, 50), (48, 82))
    line(d, (32, 82), (64, 82))
    save(im, "trophy")


@icon
def coin():
    im, d = canvas()
    circle(d, 48, 48, 36)
    circle(d, 48, 48, 24, w=W - 3)
    line(d, (48, 36), (48, 60))
    save(im, "coin")


@icon
def play():
    im, d = canvas()
    loop(d, (30, 18), (78, 48), (30, 78))
    save(im, "play")


@icon
def mouse():
    im, d = canvas()
    d.rounded_rectangle((24, 10, 72, 86), radius=24, outline=WHITE, width=W)
    line(d, (48, 14), (48, 38))
    line(d, (28, 38), (68, 38))
    save(im, "mouse")


@icon
def stopwatch():
    im, d = canvas()
    circle(d, 48, 54, 32)
    line(d, (40, 12), (56, 12))
    line(d, (48, 12), (48, 22))
    line(d, (48, 54), (48, 36))
    line(d, (74, 26), (80, 20))
    save(im, "stopwatch")


@icon
def compass():
    im, d = canvas()
    circle(d, 48, 48, 36)
    loop(d, (48, 25), (56, 48), (48, 71), (40, 48), w=W - 3)
    d.polygon([(48, 25), (56, 48), (40, 48)], fill=WHITE)
    save(im, "compass")


@icon
def text():
    im, d = canvas()
    line(d, (18, 20), (78, 20))
    line(d, (48, 20), (48, 80))
    line(d, (36, 80), (60, 80))
    save(im, "text")


@icon
def wifi():
    im, d = canvas()
    for r in (16, 32, 48):
        arc(d, 48, 78, r, 225, 315)
    circle(d, 48, 78, 6, fill=True)
    save(im, "wifi")


@icon
def graph():
    im, d = canvas()
    line(d, (12, 14), (12, 82), (84, 82))
    line(d, (24, 62), (40, 44), (54, 56), (80, 24))
    save(im, "graph")


@icon
def chip():
    im, d = canvas()
    box(d, 24, 24, 72, 72, r=6)
    box(d, 38, 38, 58, 58, r=3, w=W - 3)
    for v in (36, 48, 60):
        line(d, (v, 10), (v, 22), w=W - 2)
        line(d, (v, 74), (v, 86), w=W - 2)
        line(d, (10, v), (22, v), w=W - 2)
        line(d, (74, v), (86, v), w=W - 2)
    save(im, "chip")


@icon
def apple():
    im, d = canvas()
    pts = []
    for a in range(0, 361, 3):
        t = math.radians(a)
        r = 30 + 4 * math.cos(2 * t)
        pts.append((48 + r * math.cos(t), 56 + r * 0.95 * math.sin(t) + 8 * math.exp(-((a - 270) / 24) ** 2)))
    loop(d, *pts)
    line(d, (48, 36), (51, 14))
    line(d, (56, 20), (68, 14))
    save(im, "apple")


@icon
def ruler():
    im, d = canvas()
    loop(d, (14, 64), (64, 14), (82, 32), (32, 82))
    for i in range(4):
        x, y, k = 24 + i * 10, 54 - i * 10, 10 if i % 2 else 6
        line(d, (x, y), (x + k, y + k), w=W - 3)
    save(im, "ruler")


@icon
def bars():
    im, d = canvas()
    for i, h in enumerate((20, 36, 52, 68)):
        x = 14 + i * 20
        d.rounded_rectangle((x, 82 - h, x + 12, 82), radius=3, fill=WHITE)
    save(im, "bars")


@icon
def bed():
    im, d = canvas()
    line(d, (12, 24), (12, 80))
    line(d, (12, 56), (84, 56), (84, 80))
    box(d, 20, 38, 40, 56, r=5, w=W - 2)
    line(d, (44, 44), (80, 44), (84, 56))
    save(im, "bed")


@icon
def person():
    im, d = canvas()
    circle(d, 48, 28, 14)
    arc(d, 48, 84, 32, 180, 360)
    save(im, "person")


@icon
def watermark():
    im, d = canvas()
    box(d, 12, 20, 84, 76, r=10)
    line(d, (30, 58), (40, 38), (48, 52), (56, 38), (66, 58))
    save(im, "watermark")


@icon
def cube():
    im, d = canvas()
    pts = [(48, 12), (82, 30), (82, 66), (48, 84), (14, 66), (14, 30), (48, 12)]
    line(d, *pts)
    line(d, (14, 30), (48, 48), (82, 30))
    line(d, (48, 48), (48, 84))
    save(im, "cube")


@icon
def armor():
    im, d = canvas()
    line(d, (30, 14), (18, 22), (18, 44), (28, 44), (28, 82), (68, 82), (68, 44), (78, 44), (78, 22), (66, 14), (58, 24), (38, 24), (30, 14))
    save(im, "armor")


@icon
def hourglass():
    im, d = canvas()
    line(d, (22, 12), (74, 12))
    line(d, (22, 84), (74, 84))
    line(d, (28, 12), (28, 24), (48, 48), (28, 72), (28, 84))
    line(d, (68, 12), (68, 24), (48, 48), (68, 72), (68, 84))
    save(im, "hourglass")


@icon
def list_ordered():
    im, d = canvas()
    for i, y in enumerate((24, 48, 72)):
        circle(d, 18, y, 5, fill=True)
        line(d, (34, y), (82, y))
    save(im, "list_ordered")


@icon
def table():
    im, d = canvas()
    box(d, 12, 16, 84, 80, r=8)
    d.rounded_rectangle((14, 18, 82, 34), radius=6, fill=WHITE)
    line(d, (16, 56), (80, 56))
    line(d, (40, 34), (40, 76))
    save(im, "table")


@icon
def motion():
    im, d = canvas()
    circle(d, 62, 48, 18)
    arc(d, 50, 48, 18, 110, 250, w=W - 2)
    arc(d, 38, 48, 18, 120, 240, w=W - 3)
    line(d, (10, 36), (22, 36), w=W - 3)
    line(d, (10, 60), (22, 60), w=W - 3)
    save(im, "motion")


@icon
def download():
    im, d = canvas()
    line(d, (48, 12), (48, 60))
    line(d, (30, 44), (48, 62), (66, 44))
    line(d, (16, 66), (16, 82), (80, 82), (80, 66))
    save(im, "download")


@icon
def link():
    im, d = canvas()
    d.rounded_rectangle((10, 34, 50, 62), radius=14, outline=WHITE, width=W)
    d.rounded_rectangle((46, 34, 86, 62), radius=14, outline=WHITE, width=W)
    save(im, "link")


# ---------------------------------------------------------------- round 5: one glyph per module

@icon
def palette():
    im, d = canvas()
    # a round board with a bite out of its lower right for the thumb
    arc(d, 48, 48, 36, 80, 370)
    line(d, *bezier((83.45, 54.25), (80, 70), (60, 52), (54, 66)), *bezier((54, 66), (50, 75), (60, 80), (54.25, 83.45)))
    for cx, cy in ((32, 34), (50, 26), (66, 36), (30, 54)):
        circle(d, cx, cy, 5, fill=True)
    save(im, "palette")


@icon
def dots():
    im, d = canvas()
    for cx, cy, r in ((28, 30, 8), (62, 22, 5), (50, 50, 10), (78, 50, 6), (24, 68, 5), (60, 78, 8)):
        circle(d, cx, cy, r, fill=True)
    save(im, "dots")


@icon
def rewind():
    im, d = canvas()
    loop(d, (42, 30), (42, 66), (16, 48))
    loop(d, (80, 30), (80, 66), (54, 48))
    save(im, "rewind")


@icon
def bulb():
    im, d = canvas()
    arc(d, 48, 40, 26, 150, 390)
    line(d, (26, 54), (36, 66), (36, 72))
    line(d, (70, 54), (60, 66), (60, 72))
    line(d, (36, 74), (60, 74))
    line(d, (40, 84), (56, 84))
    save(im, "bulb")


@icon
def bell():
    im, d = canvas()
    line(d, (22, 70), (28, 58), (28, 40))
    line(d, (74, 70), (68, 58), (68, 40))
    arc(d, 48, 40, 20, 180, 360)
    line(d, (16, 70), (80, 70))
    arc(d, 48, 76, 9, 20, 160)
    line(d, (48, 12), (48, 20))
    save(im, "bell")


@icon
def chest():
    im, d = canvas()
    box(d, 14, 24, 82, 76, r=8)
    line(d, (18, 44), (78, 44))
    d.rounded_rectangle((40, 38, 56, 54), radius=3, outline=WHITE, width=W - 2)
    save(im, "chest")


@icon
def calendar():
    im, d = canvas()
    box(d, 14, 20, 82, 82, r=10)
    line(d, (18, 38), (78, 38))
    line(d, (32, 12), (32, 26))
    line(d, (64, 12), (64, 26))
    for cx, cy in ((32, 54), (48, 54), (64, 54), (32, 68), (48, 68)):
        circle(d, cx, cy, 4, fill=True)
    save(im, "calendar")


@icon
def clapper():
    """Clips: a clapperboard (Replay keeps the film strip, so the two no longer share a glyph)."""
    im, d = canvas()
    box(d, 14, 40, 82, 82, r=8)
    # the open clapstick, hinged at the top left, with its two stripes
    line(d, (16, 32), (78, 18))
    line(d, (34, 28), (39, 40))
    line(d, (56, 23), (62, 40))
    save(im, "clapper")


def main():
    nav.OUT.mkdir(parents=True, exist_ok=True)
    for f in ICONS.values():
        f()
    print(f"wrote {len(ICONS)} hub icons -> {nav.OUT}", file=sys.stderr)


if __name__ == "__main__":
    main()


def wedge():
    """textures/gui/hub/wedge.png: one emote-wheel wedge (inner r 70, outer r 178 of a 184-radius canvas, 43 degrees,
    pointing up) as an anti-aliased white mask, 1024 px. The wheel draws it rotated and tinted for each slot."""
    from PIL import Image
    N, SS = 1024, 4
    R = 184.0
    big = N * SS
    im = Image.new("L", (big, big), 0)
    px = im.load()
    c = big / 2.0
    k = big / (2 * R)
    r1, r2, half = 70 * k, 178 * k, math.radians(43 / 2)
    rc = 5 * k  # corner rounding (approx.) by shrinking and blurring after
    for y in range(0, int(c) + 1):
        dy = c - y
        for x in range(big):
            dx = x - c
            r = math.hypot(dx, dy)
            if r < r1 or r > r2:
                continue
            a = math.atan2(dx, dy)  # 0 = up
            if abs(a) <= half:
                px[x, y] = 255
    im = im.resize((N, N), Image.LANCZOS)
    out = Image.new("RGBA", (N, N), (255, 255, 255, 0))
    out.putalpha(im)
    nav.write(out, nav.ROOT / "hub" / "wedge.png")


if __name__ == "__main__" and "--wedge" in sys.argv:
    wedge()
