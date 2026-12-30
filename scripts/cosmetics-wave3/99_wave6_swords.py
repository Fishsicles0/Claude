# ---------------------------------------------------------------------------------------------- wave 6: swords (Evade 3.9)
# Eleven more swords shared one straight blade and one cross guard and only differed in colour. Each now has a silhouette
# that says what it is: a lightning bolt, a slab of obsidian, a rainbow over clouds, glitching slices of code.


def w6_noise(S, res, seed, dx=0.0, dy=0.0):
    """Smooth looping noise in model units, sampled so it can slide without a seam: 0..1."""
    x, y = S.X * res + dx, S.Y * res + dy
    v = (np.sin(x * 1.7 + seed) + np.sin(y * 1.3 + seed * 2.1 + 1.4 * np.sin(x * 0.9)) + np.sin((x + y) * 1.1 + seed * 0.7)) / 6 + 0.5
    return np.clip(v, 0, 1)


def w6_sweep(S, slant=0.8, width=0.004, turns=1):
    """A glint that runs from hilt to tip once a loop."""
    return np.exp(-((((S.Y - np.abs(S.X - 8) * slant - 5) / 14 - S.ph * turns) % 1.0) - 0.5) ** 2 / width)


# ---- Molten Blade: a chipped slab of obsidian with lava running in its cracks

MOLTEN = [(6.2, 5), (5.9, 7.0), (5.2, 7.6), (5.5, 9.6), (4.9, 10.6), (5.3, 12.6), (5.0, 14.2), (6.0, 15.4), (6.4, 17.2), (7.8, 18.8),
          (9.0, 17.6), (10.2, 16.8), (10.5, 14.8), (11.1, 13.6), (10.5, 12.0), (11.0, 10.0), (10.4, 8.4), (10.6, 7.0), (9.8, 5)]
MOLTEN_CRACKS = [[(8.0, 5), (7.5, 7.2), (8.6, 9.0), (7.7, 11.0), (8.7, 13.0), (7.8, 15.0), (8.2, 17.6)], [(7.5, 7.2), (5.9, 8.8)],
                 [(8.6, 9.0), (10.3, 9.8)], [(7.7, 11.0), (5.6, 12.2)], [(8.7, 13.0), (10.4, 13.8)], [(7.8, 15.0), (6.4, 16.0)]]


def molten_blade6(S):
    m = S.poly(MOLTEN)
    facet = ((np.floor(S.X * 0.8 + S.Y * 0.55) + 2 * np.floor(S.Y * 0.5 - S.X * 0.7)) % 4) / 4
    S.shade(m, ["#6a5a62", "#40363e", "#28212a", "#16121a"], 0.3 + facet * 0.62, line="#0a080c")
    S.relief(m, 0.22, 0.25)
    d = np.min([seg_dist(S.X, S.Y, c) for c in MOLTEN_CRACKS], 0)
    flow = 0.5 + 0.5 * np.cos((S.Y / 7 - S.ph * 2) * math.tau)
    wide = 0.13 + 0.15 * flow
    i = w5_inner(m)
    S.shade(i & (d < wide + 0.22), ["#d8380a", "#7a1a08"], (d - wide) * 3, glow=0.55)
    S.shade(i & (d < wide), ["#fff6b0", "#ffc83a", "#ff7a12"], d / wide * 0.75 + (1 - flow) * 0.25, glow=1.0)


def molten_guard6(S):
    for x0, x1, lo, hi in ((2.4, 5.4, 4.6, 7.0), (10.6, 13.6, 4.4, 7.2), (4.6, 11.4, 3.8, 6.4)):
        m = S.poly([(x0 + 0.5, lo), (x1 - 0.3, lo + 0.2), (x1, hi - 0.8), (x1 - 0.7, hi), (x0 + 0.8, hi - 0.2), (x0, lo + 1.0)])
        f = ((np.floor(S.X * 0.9 + S.Y) + np.floor(S.Y * 0.8 - S.X * 0.5)) % 3) / 3
        S.shade(m, ["#75656c", "#463c44", "#2a232c"], 0.2 + f * 0.6, line="#0a080c")
        S.relief(m, 0.2, 0.25)
    beat = 0.7 + 0.3 * math.cos(S.ph * math.tau)
    S.shade(S.poly([(8, 3.9), (9.2, 5.1), (8, 6.3), (6.8, 5.1)]), ["#fff6b0", "#ffb02a", "#ff6a12"], np.hypot(S.X - 8, S.Y - 5.1) * 0.7, glow=beat)


w5_sword("molten_blade", "Molten Blade", "A chipped slab of obsidian, lava pulsing up through the cracks from hilt to tip.", lava_style,
         molten_blade6, molten_guard6, ["#4a2e1a", "#2e1a10", "#1a0e08"], "#ff6a12", "#2a1a1c", "#1c161e",
         guard_cols=("#5a5058", "#38303a", "#1c161e"))


# ---- Storm Blade: the blade is a bolt of lightning

STORM_BOLT = [(7.0, 5), (6.0, 9.4), (8.0, 9.0), (6.6, 13.4), (8.4, 13.0), (8.9, 18.9), (11.2, 11.0), (9.2, 11.5), (10.9, 7.2), (9.0, 7.6), (9.4, 5)]


def storm_blade6(S):
    m = S.poly(STORM_BOLT)
    flick = 0.72 + 0.28 * math.cos(S.ph * math.tau * 3)
    run = np.exp(-((((S.Y - 5) / 14 - S.ph * 2) % 1.0) - 0.5) ** 2 / 0.02)
    e = np.zeros(m.shape, np.float32)
    k = m
    for _ in range(5):
        k = w5_inner(k)
        e += k
    S.shade(m, ["#ffffff", "#fff6a8", "#ffd83a", "#f0a01a"], np.clip(0.95 - e * 0.17 - run * 0.35, 0, 0.999), line="#7a4a08",
            glow=0.55 * flick + 0.45 * run)
    for k, (x0, y0, s) in enumerate(((5.6, 11.4, -1), (11.2, 14.0, 1), (5.4, 15.8, -1), (11.6, 9.4, 1))):    # sparks jump off it
        if int(S.ph * 8 + k * 2) % 8 < 3:
            z = [(x0, y0), (x0 + s * 0.7, y0 + 0.5), (x0 + s * 0.6, y0 + 1.1), (x0 + s * 1.5, y0 + 1.7)]
            S.fill(S.line(z, 0.17), "#bfe8ff", 1.0)


def storm_guard6(S):
    d = np.abs(S.X - 8)
    m = np.zeros(d.shape, bool)
    for x, y, r in ((0.0, 5.2, 1.7), (1.9, 5.4, 1.5), (3.5, 5.0, 1.25), (4.8, 4.8, 0.85), (1.0, 6.4, 1.2), (2.8, 6.3, 0.9)):
        m |= np.hypot(d - x, S.Y - y) < r
    m &= S.Y > 3.95
    n = w6_noise(S, 1.6, 3.0)
    S.shade(m, ["#c8d4ec", "#8a9ac0", "#566488", "#363f5e"], np.clip((7.6 - S.Y) / 4.2 + (n - 0.5) * 0.35, 0, 0.999), line="#171c30")
    lit = m & w5_inner(m) & (S.Y < 4.9) & (n > 0.42)
    S.fill(lit, "#8fb4ff", 0.35 + 0.35 * max(0.0, math.cos(S.ph * math.tau * 3)))


w5_sword("storm_blade", "Storm Blade", "A bolt of lightning held by a thundercloud, crackling and throwing off sparks.",
         lightning_style, storm_blade6, storm_guard6, ["#3a4460", "#262e46", "#141828"], "#fff8a0", "#b87a12", "#2c3450", frametime=3,
         guard_cols=("#a8b8dc", "#5a6a94", "#2a3352"))


# ---- Galaxy Blade: a star-filled blade rising out of a crescent moon, a star at its tip

GALAXY_OUT = [(0.75, 5), (0.95, 8), (1.55, 11.0), (1.35, 13.6), (0.55, 15.6), (0.5, 15.9)]


def galaxy_blade6(S):
    m = S.poly(w5_mirror(GALAXY_OUT))
    T = S.ph * math.tau
    n = w6_noise(S, 0.9, 1.0, dx=0.8 * math.sin(T), dy=0.8 * math.cos(T))
    S.shade(m, ["#ffb0ea", "#b05ae8", "#5a34c0", "#2a1c78", "#140e40"], 0.05 + n * 0.95, line="#d8c8ff", glow=0.25 + 0.35 * (n < 0.35))
    rng = np.random.default_rng(66)
    for k in range(16):
        x, y = 8 + rng.uniform(-1.1, 1.1), 5 + ((rng.uniform(0, 10.5) + S.ph * 10.5) % 10.5)
        tw = 0.5 + 0.5 * math.cos(T * 2 + k * 1.9)
        S.fill(w5_inner(m) & (np.abs(S.X - x) + np.abs(S.Y - y) < 0.14 + 0.16 * tw), "#ffffff", 1.0)
    turn = 0.12 * math.sin(T)
    st = S.poly(w5_star(8, 16.6, 2.3, inner=0.4, turn=turn, up=True))
    r = np.hypot(S.X - 8, S.Y - 16.6)
    S.shade(st, ["#ffffff", "#fff2b0", "#ffd04a"], r * 0.42, line="#a8782a", glow=0.6 + 0.4 * math.cos(T))


def galaxy_guard6(S):
    r1, r2 = np.hypot(S.X - 8, S.Y - 8.2), np.hypot(S.X - 8, S.Y - 9.6)   # the moon, horns up
    m = (r1 < 4.9) & (r2 > 4.65) & (S.Y < 8.9)
    n = w6_noise(S, 2.2, 5.0)
    S.shade(m, ["#ffffff", "#f0ecff", "#c4bce8", "#8a80bc"], 0.14 + (r2 - 4.65) * 0.22 + 0.25 * (n > 0.66), line="#3a3068", glow=0.18)
    S.shade(S.disc(8, 4.5, 0.85), ["#ffe0ff", "#ff9ad8", "#c04ab0"], np.hypot(S.X - 7.8, S.Y - 4.8) * 0.8, glow=0.8)


w5_sword("galaxy_blade", "Galaxy Blade", "A blade of drifting nebula rising out of a crescent moon, with a bright star for a tip.", galaxy_style,
         galaxy_blade6, galaxy_guard6, ["#2a1a4a", "#1a0e30", "#0e0620"], "#ff9ad8", "#4a3a8a", "#8a80bc",
         guard_cols=("#d8c8ff", "#8a7ac8", "#4a3a8a"))


# ---- Rainbow Blade: a rainbow standing on two clouds

RAINBOW = ["#ff4a4a", "#ff9a2a", "#ffe03a", "#4ad86a", "#3aa8ff", "#a05aff"]


def rainbow_blade6(S):
    t = np.clip((S.Y - 5) / 13.6, 0, 1)
    c = 7.2 + 2.9 * np.sin(t * math.pi * 0.62)                            # the bow leans out and comes back
    half = 1.75 * np.clip((1.02 - t) / 0.3, 0, 1) ** 0.6
    d = S.X - c
    m = (np.abs(d) < half) & (S.Y < 18.6)
    k = np.clip(((d + 1.75) / 3.5 * 6).astype(int), 0, 5)
    S.shade(m, ["#ffffff"], 0, line="#ffffff", glow=0.35)
    sweep = np.exp(-(((t - S.ph * 1.6 + 0.3)) / 0.09) ** 2)
    i = w5_inner(m)
    S.cv.arr[i, :3] = mix(palette(k, RAINBOW)[..., :3], np.ones(3, np.float32), (0.1 + sweep * 0.65)[..., None])[i]
    em_rgb(S.cv, S.cv.arr, np.where(m, 0.35 + 0.6 * sweep, 0).astype(np.float32))
    for j, (y, dx) in enumerate(((8.4, -2.6), (12.0, -2.9), (15.2, -2.7), (10.0, 2.5))):             # twinkles beside it
        tw = max(0.0, math.cos((S.ph - j / 4) * math.tau))
        x = 7.2 + 2.9 * math.sin((y - 5) / 13.6 * math.pi * 0.62) + dx
        a, b = np.abs(S.X - x), np.abs(S.Y - y)
        S.fill((a * b < 0.035) & (a + b < 0.85 * tw), "#ffffff", 1.0)


def rainbow_guard6(S):
    d = np.abs(S.X - 8)
    m = np.zeros(d.shape, bool)
    for x, y, r in ((0.0, 5.3, 1.6), (1.8, 5.7, 1.75), (3.6, 5.4, 1.4), (4.9, 5.0, 0.95)):
        m |= np.hypot(d - x, S.Y - y) < r
    m &= S.Y > 4.1
    S.shade(m, ["#ffffff", "#f4f8ff", "#d4e2fa", "#a8bce4"], np.clip((7.4 - S.Y) / 3.6, 0, 0.999), line="#7a8ec0", glow=0.12)
    for x in (1.7, 3.5):                                                  # puffs
        q = np.hypot(d - x, S.Y - 5.3)
        S.fill(w5_inner(m) & (np.abs(q - 0.85) < 0.11) & (S.Y > 5.3), "#c0d2f2")


w5_sword("rainbow_blade", "Rainbow Blade", "A whole rainbow standing up out of two soft clouds, light sweeping along its colours.", rainbow_style,
         rainbow_blade6, rainbow_guard6, ["#ff8ac0", "#ff3a8a", "#a01a5a"], "#ffffff", "#e8ecff", "#b4c6ec",
         guard_cols=("#ffffff", "#e0e4f0", "#a8acc0"))


# ---- Venom Blade: a fang of dark steel with a green snake wound round it

VENOM_FANG = [(6.8, 5), (6.5, 8), (6.8, 11.2), (7.6, 14.6), (9.6, 18.6), (9.9, 14.8), (9.8, 11.0), (9.4, 7.6), (9.2, 5)]


def venom_blade6(S):
    m = S.poly(VENOM_FANG)
    S.shade(m, ["#d8f0c8", "#8aa884", "#4e6650", "#2a3a30"], np.where(S.X < 8.2 + (S.Y - 5) * 0.05, 0.25, 0.62), line="#0e1810")
    S.relief(m, 0.3, 0.2)
    tipglow = m & (S.Y > 15.4)
    S.shade(tipglow, ["#e8ffb0", "#7aff3a"], 0.8 - (S.Y - 15.4) * 0.25, glow=0.8)
    T = S.ph * math.tau

    def sx(y):
        return 8.2 + (y - 5) * 0.05 + 2.0 * np.sin(y * 0.95 + 0.4)
    ys = np.arange(5.2, 14.2, 0.18)
    pts = [(float(sx(y)), float(y)) for y in ys]
    d = seg_dist(S.X, S.Y, pts)
    slope = 1.9 * np.cos(S.Y * 0.95 + 0.4)
    front = slope > -0.55                                                  # every other pass goes behind the blade
    r = 0.42 + 0.26 * np.clip((S.Y - 5) / 7, 0, 1)
    b = (d < r) & (front | ~m)
    scale = (np.sin(S.Y * 5 - T * 2) * np.cos(S.X * 5)) > 0.35
    S.shade(b, ["#d6ff8a", "#7ae03a", "#3a9a26", "#1a5a1e"], np.clip(d / r * 0.7 + 0.2 * scale, 0, 0.999), line="#0a2a10", glow=0.2)
    hx, hy = float(sx(14.3)), 14.7                                       # the head, tongue flicking
    head = S.poly([(hx - 0.9, hy - 0.9), (hx - 1.1, hy + 0.5), (hx - 0.5, hy + 1.6), (hx + 0.4, hy + 1.6), (hx + 1.0, hy + 0.5), (hx + 0.8, hy - 0.9)])
    if S.ph % 0.5 < 0.2:
        S.fill(S.line([(hx, hy + 1.4), (hx - 0.1, hy + 2.4), (hx - 0.6, hy + 3.0)], 0.13) | S.line([(hx - 0.1, hy + 2.4), (hx + 0.4, hy + 3.0)], 0.13), "#ff3a5a")
    S.shade(head, ["#d6ff8a", "#7ae03a", "#3a9a26"], 0.2 + np.abs(S.X - hx) * 0.45, line="#0a2a10", glow=0.2)
    for s in (-1, 1):
        S.fill(S.disc(hx + s * 0.5, hy + 0.55, 0.26), "#ffe03a", 1.0)


def venom_guard6(S):
    d = np.abs(S.X - 8)
    bar = S.poly(w5_mirror([(0, 4.3), (3.6, 4.7), (5.0, 5.8), (5.2, 6.8), (3.6, 6.2), (0, 6.4)]))
    S.shade(bar, ["#5a7a5e", "#34503a", "#1c3022"], (6.8 - S.Y) * 0.42, line="#0a140c")
    S.relief(bar, 0.25, 0.25)
    for x in (2.0, 4.1):                                                  # venom beads fall from it
        q = (S.ph + x * 0.37) % 1.0
        S.fill(np.hypot(d - x, (S.Y - (4.6 - q * 1.4)) * 0.8) < 0.36 * (1 - q * 0.5), "#9aff4a", 0.9)
    S.shade(S.poly([(8, 4.1), (9.0, 5.4), (8, 6.8), (7.0, 5.4)]), ["#f0ffb0", "#7aff3a", "#2a9a1e"], d * 0.6, glow=0.8)


w5_sword("venom_blade", "Venom Blade", "A curved fang of dark steel with a green viper coiled up it, its tongue flicking and venom dripping.", toxic_style,
         venom_blade6, venom_guard6, ["#2a4a1a", "#1a2e10", "#0e1a08"], "#7aff3a", "#24382a", "#1c3022",
         guard_cols=("#4a6a4e", "#2c4632", "#162619"))


# ---- Sakura Blade: a pale petal of steel growing out of a cherry blossom, a flowering twig up one side

SAKURA_OUT = [(7.2, 5), (6.7, 8), (6.7, 11.6), (7.3, 15.0), (8.9, 18.7), (9.7, 14.6), (9.7, 10.6), (9.1, 7.4), (8.8, 5)]


def sakura_petal(S, x, y, r, th, col="#ffb4d2", glow=0.35):
    dx, dy = (S.X - x) / r, (S.Y - y) / r
    a, b = dx * math.cos(th) + dy * math.sin(th), -dx * math.sin(th) + dy * math.cos(th)
    m = (a * a / (0.5 + 0.18 * b) ** 2 + b * b < 1) & ~((b > 0.72) & (np.abs(a) < (b - 0.72) * 0.9))
    S.fill(m, col, glow)


def sakura_flower(S, x, y, r, th=0.0):
    dx, dy = S.X - x, S.Y - y
    q, a = np.hypot(dx, dy) / r, np.arctan2(dx, dy) + th
    k = np.abs(((a / math.tau * 5) % 1) - 0.5) * 2                        # 1 between petals, 0 down a petal's middle
    edge = 1.0 - 0.52 * k ** 3 - 0.16 * np.exp(-(k / 0.16) ** 2)
    m = q < edge
    S.shade(m, ["#ff7ab0", "#ffa8cc", "#ffd0e4", "#fff0f6"], np.clip(q * 0.95, 0, 0.999), line="#b8447a" if r > 1.4 else None, glow=0.22)
    if r > 1.4:
        S.fill(m & (k > 0.9) & (q > 0.25) & (q < 0.6), "#e0709e")
        S.fill(m & (np.abs(q - 0.4) < 0.07) & (np.cos(a * 10) > 0.4), "#ffe07a", 0.6)
    S.fill(q < 0.2, "#ffe07a", 0.7)


def sakura_blade6(S):
    m = S.poly(SAKURA_OUT)
    sweep = w6_sweep(S)
    S.shade(m, ["#ffffff", "#ffeaf3", "#ffc8de", "#e898bc"], np.where(S.X < 8.0 + (S.Y - 5) * 0.05, 0.12, 0.5) + 0.03 * (18 - S.Y) - sweep * 0.4,
            line="#a84a78", glow=sweep * 0.7)
    twig = [(7.2, 5), (6.3, 7.6), (6.6, 10.4), (5.9, 13.2)]
    S.fill(S.line(twig, 0.24) | S.line([(6.4, 8.4), (5.0, 9.6)], 0.17) | S.line([(6.5, 10.8), (7.6, 12.2)], 0.16), "#5a3428")
    for x, y, r, th in ((5.0, 9.8, 1.0, 0.2), (5.9, 13.5, 1.15, 0.8), (7.6, 12.4, 0.75, 0.4), (6.2, 7.3, 0.8, 1.1)):
        sakura_flower(S, x, y, r, th)
    for k in range(3):                                                    # petals let go and drift up
        q = (S.ph + k / 3) % 1
        sakura_petal(S, 11.0 + 0.7 * math.sin(q * 7 + k), 6 + q * 11, 0.62 * math.sin(math.pi * min(1, q * 1.05)) + 0.05, q * 5 + k)


def sakura_guard6(S):
    sakura_flower(S, 8, 5.9, 2.95, 0.0)


w5_sword("sakura_blade", "Sakura Blade", "A pale petal of steel growing out of a cherry blossom, a flowering twig up its side and petals drifting off.",
         sakura_style, sakura_blade6, sakura_guard6, ["#6a3a44", "#4a2630", "#2e161e"], "#ff8ab8", "#d880a8", "#e888b0",
         guard_cols=("#ffffff", "#ffd0e0", "#c88aa8"))


# ---- Code Blade: glitching slices of screen between a pair of brackets, code raining down them

def code_slices(ph):
    """(y0, y1, x offset, half width) of every slice; two of them jump sideways for a frame or two."""
    out, y = [], 5.0
    for k, (h, w) in enumerate(((2.0, 1.5), (1.25, 1.75), (2.25, 1.75), (1.0, 1.5), (2.5, 1.75), (1.25, 1.5), (1.75, 1.25), (1.0, 0.75), (0.75, 0.5))):
        base = (0.0, 0.25, 0.0, -0.375, 0.0, 0.25, 0.0, -0.25, 0.0)[k]
        f = int(ph * 16)
        jump = 0.75 if (f * 5 + k * 7) % 16 == 0 else -0.75 if (f * 3 + k * 11) % 16 == 1 else 0
        out.append((y, y + h, base + jump, w))
        y += h
    return out


def code_blade6(S):
    m = np.zeros(S.X.shape, bool)
    red = np.zeros(S.X.shape, bool)
    for y0, y1, dx, w in code_slices(S.ph):
        band = (S.Y >= y0) & (S.Y < y1)
        m |= band & (np.abs(S.X - 8 - dx) < w)
        if abs(dx) > 0.5:
            red |= band & (np.abs(S.X - 8 + dx * 0.4) < w)
    S.fill(red, "#ff3a6a", 0.7)
    S.shade(m, ["#12301c", "#0a1c12", "#060f0a"], (np.floor(S.X * 2) % 3) / 3, line="#46e06a", glow=0.1)
    edge = m & ~w5_inner(m)
    S.fill(edge, "#46e06a", 0.6)
    col = np.floor((S.X - 4) * 2)                                         # glyph columns half a unit wide
    speed = 1 + (col * 7 % 2)
    head = ((-S.Y / 14 - S.ph * speed + col * 0.37) % 1.0)
    cell = np.floor(S.Y * 2)
    gx, gy = ((S.X - 4) * 2) % 1, (S.Y * 2) % 1
    h = (np.sin(col * 12.9 + cell * 78.2 + np.floor(gx * 2) * 3.1 + np.floor(gy * 2) * 7.7) * 43758.5) % 1
    glyph = w5_inner(m) & (h > 0.42)
    br = np.clip(1 - head * 1.7, 0, 1)
    S.shade(glyph & (br > 0.05), ["#eaffea", "#7aff8a", "#2ec04e", "#14602a"], 1 - br, glow=0.25 + 0.75 * br)


def code_guard6(S):
    for s in (-1, 1):                                                     # < and >
        z = [(8 + s * 2.3, 7.8), (8 + s * 4.6, 5.8), (8 + s * 2.3, 3.8)]
        m = seg_dist(S.X, S.Y, z) < 0.72
        S.shade(m, ["#4a545e", "#2c343c", "#181e24"], (7.8 - S.Y) * 0.22, line="#0a0e10")
        S.fill(seg_dist(S.X, S.Y, z) < 0.2, "#7aff8a", 0.6 + 0.4 * math.cos(S.ph * math.tau))
    bar = (np.abs(S.X - 8) < 2.2) & (np.abs(S.Y - 4.7) < 0.7)
    S.shade(bar, ["#4a545e", "#2c343c", "#181e24"], (5.4 - S.Y) * 0.6, line="#0a0e10")
    if S.ph % 0.5 < 0.25:                                                 # a blinking cursor
        S.fill((np.abs(S.X - 8) < 0.5) & (np.abs(S.Y - 4.7) < 0.32), "#7aff8a", 1.0)


w5_sword("matrix_blade", "Code Blade", "Slices of a black screen that glitch out of line, green code raining down them between two brackets.", matrix_style,
         code_blade6, code_guard6, ["#1a2a1e", "#0e1a12", "#080e0a"], "#7aff8a", "#1c6a30", "#181e24", frametime=1,
         guard_cols=("#3a3e48", "#22242c", "#14161c"))


# ---- Heartbeat Blade: split up the middle by a live heartbeat trace, a beating heart for a guard

ECG = [(0.0, 5.0), (0.0, 6.6), (0.5, 7.1), (0.0, 7.5), (-0.5, 7.8), (1.35, 8.5), (-1.25, 9.3), (0.35, 9.8), (0.0, 10.2), (0.0, 11.4),
       (0.4, 11.8), (0.0, 12.2), (-0.4, 12.5), (1.05, 13.1), (-0.9, 13.8), (0.2, 14.2), (0.0, 14.6), (0.0, 17.2)]


def heart_blade6(S):
    m = S.poly([(6.1, 5), (5.8, 7.6), (6.1, 10), (5.9, 12.4), (6.4, 15.2), (8.0, 18.9), (9.6, 15.2), (10.1, 12.4), (9.9, 10), (10.2, 7.6), (9.9, 5)])
    S.shade(m, ["#6a6c7a", "#444654", "#2a2b36", "#1a1a24"], np.where(S.X < 8, 0.22, 0.6) + np.abs(S.X - 8) * 0.08, line="#0c0a10")
    S.relief(m, 0.35, 0.2)
    pts = [(8 + x, y) for x, y in ECG]
    d = seg_dist(S.X, S.Y, pts)
    q = (S.ph * 1.35 - (S.Y - 5) / 14) % 1.35
    lit = np.clip(1 - q * 1.5, 0, 1)
    i = w5_inner(m)
    S.shade(i & (d < 0.42), ["#7a0e24", "#3a0812"], d * 2, glow=0.15)
    S.fill(i & (d < 0.2), "#c01a3a", 0.35)
    hot = i & (d < 0.24) & (lit > 0.05)
    S.shade(hot, ["#ffffff", "#ff8aa0", "#ff3a5a"], 1 - lit, glow=0.5 + 0.5 * lit)


def heart_guard6(S):
    beat = max(math.exp(-((S.ph % 1) - 0.12) ** 2 / 0.004), 0.7 * math.exp(-((S.ph % 1) - 0.36) ** 2 / 0.005))
    d = np.abs(S.X - 8)
    for k, (L, y) in enumerate(((5.7, 7.4), (4.9, 6.2), (3.9, 5.1))):     # three steel feathers a side
        c = y - 0.9 + 0.17 * d
        m = (d > 1.2) & (d < L) & (np.abs(S.Y - c) < 0.62 * np.clip((L - d) / 1.2, 0, 1) ** 0.5)
        S.shade(m, ["#f0f2f8", "#b4b8c8", "#747a8e"], 0.3 + (c - S.Y) * 0.5, line="#262834")
    r = 2.05 + 0.18 * beat
    x, y = (S.X - 8) / r, (S.Y - 5.65) / r
    h = (x * x + y * y - 1) ** 3 - x * x * y ** 3 < 0
    S.shade(h, ["#ffd0d8", "#ff5a78", "#e0183e", "#8a0a26"], np.clip(0.55 + 0.2 * (np.hypot(x + 0.35, y - 0.4)) - beat * 0.4, 0, 0.999), line="#4a0414",
            glow=0.3 + 0.7 * beat)
    S.fill(h & (np.hypot(x + 0.48, y - 0.42) < 0.17), "#ffffff", 0.6)


w5_sword("heartbeat_blade", "Heartbeat Blade", "A dark blade with a live heartbeat racing up it, thumping out of the winged heart in its guard.",
         heartbeat_style, heart_blade6, heart_guard6, ["#3a0e14", "#2a080c", "#1a0406"], "#ff4a6a", "#1c1a24", "#8a0a26",
         guard_cols=("#c8c8d0", "#8a8a98", "#4a4a58"))


# ---- Amethyst Blade: one great cut gem growing out of a broken geode

AMETHYST = ["#ffffff", "#ecd4ff", "#c490ff", "#9450e8", "#6a2cc0", "#44188a"]


def amethyst_blade6(S):
    m = S.poly(w5_mirror([(1.3, 5), (2.3, 7.6), (2.3, 12.6), (1.5, 15.6), (0, 18.9)]))
    dx, t = S.X - 8, S.Y
    v = np.full(S.X.shape, 0.44)
    table = S.poly(w5_mirror([(0.7, 6.4), (1.15, 8.2), (1.15, 12.0), (0, 15.4)]))    # an emerald cut: a flat table and slanted sides
    v = np.where(dx < 0, np.where(t < 7.8, 0.72, np.where(t < 12.4, 0.2, 0.08)), np.where(t < 7.8, 0.9, np.where(t < 12.4, 0.66, 0.5)))
    v = np.where(table, 0.36 + 0.14 * ((t + dx * 1.2) % 4 > 2), v)
    core = np.exp(-(((t - 5) / 14 - (S.ph * 1.5 - 0.25)) / 0.1) ** 2)
    S.shade(m, AMETHYST, np.clip(v - core * 0.45, 0, 0.999), line="#2a0e58", glow=0.16 + 0.75 * core)
    edges = [[(8 - 0.7, 6.4), (8 - 1.15, 8.2), (8 - 1.15, 12.0), (8, 15.4), (8 + 1.15, 12.0), (8 + 1.15, 8.2), (8 + 0.7, 6.4), (8 - 0.7, 6.4)],
             [(8, 15.4), (8, 18.6)], [(6.85, 12.0), (5.8, 12.6)], [(9.15, 12.0), (10.2, 12.6)], [(6.85, 8.2), (5.8, 7.6)], [(9.15, 8.2), (10.2, 7.6)]]
    S.fill(w5_inner(m) & (np.min([seg_dist(S.X, S.Y, e) for e in edges], 0) < 0.1), "#f4e4ff", 0.35)


def amethyst_guard6(S):
    d, a = np.hypot((S.X - 8) * 0.62, S.Y - 7.4), np.arctan2(S.Y - 7.4, (S.X - 8) * 0.62)
    R = 3.35 + 0.22 * np.sin(a * 9) + 0.12 * np.sin(a * 17)
    bowl = (d < R) & (S.Y < 7.4 + 0.5 * np.sin(S.X * 2.4)) & (np.abs(S.X - 8) < 4.8)                # half a geode, its rim broken
    n = w6_noise(S, 2.4, 9.0)
    S.shade(bowl, ["#8a8494", "#645e70", "#443f50", "#2c2836"], 0.15 + n * 0.75, line="#17141e")
    ring = bowl & (d < R - 0.95)
    S.shade(ring, ["#f0e8ff", "#d8c8f4"], n, glow=0.1)
    core = bowl & (d < R - 1.3)
    f = ((np.floor(a * 5) + np.floor(d * 2.6)) % 3) / 3
    tw = 0.5 + 0.5 * np.cos(S.ph * math.tau + np.floor(a * 5) * 2.2)
    S.shade(core, AMETHYST[1:], 0.15 + f * 0.75 - 0.2 * tw, glow=0.15 + 0.35 * tw)


w5_sword("amethyst_blade", "Amethyst Blade", "One great cut amethyst growing out of half a geode, light welling up through its facets.", amethyst_style,
         amethyst_blade6, amethyst_guard6, ["#5a5468", "#3c384a", "#24212e"], "#e0c0ff", "#5a24a8", "#38334a",
         guard_cols=("#a8a2b8", "#6a647c", "#3a3648"))


# ---- Aurora Blade: ribbons of northern light twisting up from a snowy ridge

def aurora_blade6(S):
    t = np.clip((S.Y - 5) / 13.9, 0, 1)
    T = S.ph * math.tau
    for k, (amp, w, cols) in enumerate(((1.25, 1.15, ["#e0c8ff", "#a06af0", "#5a34c0"]), (-1.15, 1.2, ["#c8fff8", "#3ad8d0", "#148aa8"]),
                                        (0.55, 1.05, ["#eaffd8", "#7aff9a", "#1ec07a"]))):
        c = 8 + amp * np.sin(t * 6.2 + k * 0.9 + 0.35 * math.sin(T + k)) * (0.35 + 0.65 * np.sin(np.clip(t * 1.05, 0, 1) * math.pi))
        half = w * np.clip((1 - t) / 0.4, 0, 1) ** 0.7
        d = S.X - c
        m = (np.abs(d) < half) & (S.Y < 18.9)
        ray = 0.5 + 0.5 * np.sin(S.X * 4.2 + k * 2 + S.Y * 0.5 - T)
        S.shade(m, cols, np.clip(0.5 + d / np.maximum(half, 0.2) * 0.4 - ray * 0.25, 0, 0.999), glow=0.55 + 0.35 * ray)
        S.fill(m & (d < -half + 0.2), "#f6fffa", 0.9)
    for j in range(5):
        x, y = 8 + (1.9 + 0.7 * (j % 2)) * (-1) ** j, 7 + j * 2.1
        tw = max(0.0, math.cos((S.ph - j / 5) * math.tau))
        S.fill(np.abs(S.X - x) + np.abs(S.Y - y) < 0.36 * tw, "#ffffff", 1.0)


def aurora_guard6(S):
    d = S.X - 8
    ridge = np.max([h - np.abs(d - x) * s for x, h, s in ((-3.7, 6.7, 1.0), (-1.7, 7.7, 1.15), (0.6, 6.7, 0.9), (2.3, 8.0, 1.2), (4.3, 6.4, 1.05))], 0)
    base = 3.9 + 0.035 * d * d
    m = (S.Y < ridge) & (S.Y > base) & (np.abs(d) < 5.7)
    S.shade(m, ["#7a9ac0", "#4a6a94", "#2a4468", "#182a46"], np.clip(0.75 - (S.Y - 4) * 0.12 + 0.2 * (((d * 0.9 + S.Y * 0.7) % 1.6) > 0.8), 0, 0.999), line="#0a1426")
    snow = m & (S.Y > ridge - 1.05 - 0.3 * np.sin(d * 5))
    S.shade(snow, ["#ffffff", "#dcecff"], (d * 0.7 % 1), glow=0.12)


w5_sword("aurora_blade", "Aurora Blade", "Ribbons of northern light twisting up out of a snowy mountain ridge.", aurora_style,
         aurora_blade6, aurora_guard6, ["#2a4468", "#1a2e4a", "#0e1a2e"], "#9aff8a", "#1a8a8a", "#2a4468",
         guard_cols=("#d8fff0", "#7ad8c0", "#3a8a7a"))


# ---- Shadowflame Blade: no steel at all, a black flame with a violet edge held in two claws

def flame_shape(S, grow_=0.0):
    t = (S.Y - 5) / 13.9
    T = S.ph * math.tau
    m = np.zeros(S.X.shape, bool)
    for cx, w, h, k in ((0.0, 2.35, 1.0, 0.0), (-1.7, 1.25, 0.62, 1.7), (1.8, 1.2, 0.74, 3.1)):
        top = h * (0.93 + 0.05 * math.sin(T * 2 + k))
        q = np.clip(t / top, 0, 1)
        c = 8 + cx * (0.55 + 0.6 * q) + 0.8 * q * np.sin(t * 8.5 - T * 2 + k)
        half = w * (np.clip(1 - q, 0, 1) ** 0.85) * (0.75 + 0.45 * np.sin(np.clip(q * 1.5 + 0.2, 0, 1) * math.pi)) + grow_
        m |= (np.abs(S.X - c) < half) & (t < top) & (t >= 0)
    return m


def shadowflame_blade6(S):
    S.shade(flame_shape(S), ["#e8c8ff", "#a04aff"], 0.8, glow=1.0)
    S.shade(flame_shape(S, -0.34), ["#7a1ae0", "#4a0ea0"], (S.Y - 5) / 14, glow=0.85)
    n = w6_noise(S, 1.3, 4.0, dy=-S.ph * math.tau / 1.3 * 0)
    S.shade(flame_shape(S, -0.75), ["#2a0e4a", "#16082a", "#0a0414"], 0.2 + n * 0.7, glow=0.05)
    for k in range(3):
        q = (S.ph + k / 3) % 1
        S.fill(S.disc(8 + 2.4 * (-1) ** k * (0.7 + 0.3 * math.sin(q * 6)), 9 + q * 9, 0.3 * (1 - q) + 0.05), "#d8a8ff", 1.0)


def shadowflame_guard6(S):
    d = np.abs(S.X - 8)
    claw = S.poly(w5_mirror([(0, 3.8), (2.6, 4.0), (4.6, 5.0), (5.5, 6.8), (4.6, 8.7), (4.2, 6.9), (3.2, 6.0), (2.3, 7.6), (1.9, 6.0), (0, 6.2)]))
    S.shade(claw, ["#8a78b0", "#54447a", "#302450", "#1a1230"], np.clip((8.2 - S.Y) / 4.4, 0, 0.999), line="#0a0614")
    S.relief(claw, 0.3, 0.25)
    eye = (d / 1.0) ** 2 + ((S.Y - 5.0) / 0.62) ** 2 < 1
    S.shade(eye, ["#ffffff", "#c88aff", "#7a2ae0"], np.hypot(d, S.Y - 5.0) * 0.8, glow=0.7 + 0.3 * math.cos(S.ph * math.tau))


w5_sword("shadowflame_blade", "Shadowflame Blade", "No steel at all: a tongue of black fire edged in violet, held between two dark claws.",
         shadowflame_style, shadowflame_blade6, shadowflame_guard6, ["#2a1c40", "#180f28", "#0c0616"], "#c8a8ff", "#4a0ea0", "#241a3c",
         guard_cols=("#5a4a7a", "#3a2a5a", "#1a1030"))
