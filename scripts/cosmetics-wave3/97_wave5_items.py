# ---------------------------------------------------------------------------------------------- wave 5: cut shapes (3.9)
# A box model can only be blocky, so anything with a real outline (a heart lens, a star, a curved blade) is drawn here as
# a "cut shape": the same outline on a few flat planes stacked a fraction of a unit apart. The two outer planes carry the
# art, the ones between them a plain dark edge colour, so from the side it reads as one solid piece with that outline.


class W5Shape:
    """A plane's face in the model's own coordinates: X, Y in units (Y up for item models, down for worn ones)."""

    def __init__(self, cv, x0, y0, up):
        self.cv, self.ph, s = cv, cv.phase, cv.s
        y, x = cv.grid()
        w, h = cv.w / s, cv.h / s
        self.X = x0 + (x + 0.5) / s if cv.face == "north" else x0 + w - (x + 0.5) / s
        self.Y = (y0 + h - (y + 0.5) / s) if up else (y0 + (y + 0.5) / s)
        self.up, self.s = up, s
        cv.hand = True
        cv.arr[:] = 0

    def poly(self, pts):
        """Inside a polygon (even-odd), every texel tested at its centre."""
        m = np.zeros(self.X.shape, bool)
        for (xa, ya), (xb, yb) in zip(pts, list(pts[1:]) + [pts[0]]):
            if ya == yb:
                continue
            m ^= ((ya > self.Y) != (yb > self.Y)) & (self.X < (xb - xa) * (self.Y - ya) / (yb - ya) + xa)
        return m

    def line(self, pts, r):
        return seg_dist(self.X, self.Y, pts) < r

    def disc(self, x, y, r):
        return np.hypot(self.X - x, self.Y - y) < r

    def shade(self, m, cols, v, line=None, glow=0.0):
        """Fill m with flat bands of cols by the field v, outlined in `line` along the inside of its edge."""
        c = bands(np.clip(v * np.ones_like(self.X), 0, 0.999), cols, 0.3)
        self.cv.arr[m] = c[m]
        self.cv.arr[m, 3] = 1
        if np.isscalar(glow):
            glow = np.full(self.X.shape, glow, np.float32)
        e = np.where(m, glow, 0).astype(np.float32)
        if line:
            r = m & ~w5_inner(m)
            self.cv.arr[r, :3] = hexc(line)[:3]
            e[r] = 0
        self.cv.em[m] = 0
        em_rgb(self.cv, self.cv.arr, np.clip(e, 0, 1))
        return m

    def fill(self, m, col, glow=0.0):
        self.cv.arr[m, :3] = hexc(col)[:3]
        self.cv.arr[m, 3] = 1
        self.cv.em[m] = 0
        if glow:
            em_rgb(self.cv, self.cv.arr, m * np.float32(glow))
        return m

    def relief(self, m, hi=0.22, lo=0.3):
        """A lit top-left edge and a shaded bottom-right one, just inside the outline."""
        i = w5_inner(m)
        a = self.cv.arr
        a[lit_rim(i), :3] = a[lit_rim(i), :3] * (1 - hi) + hi
        a[shade_rim(i), :3] *= 1 - lo


def w5_inner(m):
    return m & ~grow(~m, 1, False) & np.pad(np.ones((m.shape[0] - 2, m.shape[1] - 2), bool), 1)


def w5_cut(origin, size, thick, art, edge, up=False, layers=5):
    """The planes of a cut shape: origin (x, y, middle z), size (w, h), art(S) paints a W5Shape, `edge` colours its sides."""
    x0, y0, zc = origin
    w, h = size

    def outer(face, cv):
        if face in ("north", "south"):
            art(W5Shape(cv, x0, y0, up))

    def inner(face, cv):
        if face not in ("north", "south"):
            return
        art(W5Shape(cv, x0, y0, up))
        cv.arr[..., :3] = hexc(edge)[:3]
        cv.em[:] = 0
    zs = [zc - thick / 2 + thick * k / (layers - 1) for k in range(layers)]
    return [Cube((x0, y0, z), (w, h, 0), outer if k in (0, layers - 1) else inner) for k, z in enumerate(zs)]


def w5_star(cx, cy, r, inner=0.45, n=5, turn=0.0, up=False):
    sgn = 1 if up else -1
    return [(cx + math.sin(turn + k * math.pi / n) * r * (1 if k % 2 == 0 else inner),
             cy + sgn * math.cos(turn + k * math.pi / n) * r * (1 if k % 2 == 0 else inner)) for k in range(2 * n)]


# ---- Heart Glasses: two real heart lenses in a gold-pink frame that swell with each beat

def heart_lenses(S):
    ph = S.ph
    beat = max(math.exp(-(((ph * 2) % 1) - 0.12) ** 2 / 0.006), 0.7 * math.exp(-(((ph * 2) % 1) - 0.38) ** 2 / 0.008))
    S.fill(S.line([(-1.2, -4.9), (0, -5.2), (1.2, -4.9)], 0.28), "#ff9ac4")
    for sx in (-1, 1):
        def heart(r):
            x = (S.X - sx * 2.65) / r
            y = -(S.Y + 4.15) / r
            return (x * x + y * y - 1) ** 3 - x * x * y ** 3 < 0
        out, lens = heart(2.0), heart(1.5 + 0.08 * beat)
        S.shade(out, ["#ffe0ee", "#ff9ac4", "#f0589a", "#b82a6c"], (S.Y + 6.6) / 5, line="#7a1444")
        dx, dy = (S.X - sx * 2.65), S.Y + 4.6
        v = np.clip(0.75 - 0.6 * beat + 0.24 * np.hypot(dx, dy), 0, 0.999)
        S.shade(lens, ["#ffd0e2", "#ff6a9e", "#ff2f78", "#c4105a", "#7c0a40"], v, glow=0.25 + 0.7 * beat)
        glare = lens & (np.abs(dx + dy * 0.8 + 0.75) < 0.2) & (dy < 0.7)
        S.fill(glare, "#ffffff", 0.7)


w3_head_item("heart_glasses", "Heart Glasses", "MASK",
             "Big heart-shaped glasses whose lenses thump with a glowing double heartbeat.",
             [Bone("hearts", "head", cubes=w5_cut((-6, -7, -5.0), (12, 6), 0.6, heart_lenses, "#a82464")
                   + w4_temples(["#ffb0d0", "#ff5a9a", "#c0286a", "#4a0828"]))],
             view=dict(HEAD_VIEW, yaw=18))


# ---- Star Halo: five-pointed gold stars riding a thin ring of light

def star_art(k):
    def art(S):
        tw = max(0.0, math.cos((S.ph - k / 6) * math.tau)) ** 6
        m = S.poly(w5_star(0, -12.1, 1.9))
        r = np.hypot(S.X, S.Y + 12.1)
        a = np.arctan2(S.X, -(S.Y + 12.1))
        facet = (np.floor(a / (math.pi / 5)) % 2) * 0.28              # each arm folded down its middle
        S.shade(m, ["#fffbe0", "#ffe46a", "#ffc02a", "#d88a14"], np.clip(0.18 + facet + r * 0.16 - tw * 0.5, 0, 0.999),
                line="#8a5208", glow=0.3 + 0.7 * tw)
    return art


def star_ring(face, cv):
    cv.hand = True
    cv.arr[:] = 0
    if face not in ("top", "bottom"):
        return
    X, Z = cv.xx() * 2 - 1, cv.yy() * 2 - 1
    r, a = np.hypot(X, Z), np.arctan2(Z, X)
    m = np.abs(r - 0.86) < 0.045
    run = 0.5 + 0.5 * np.cos(a * 2 - cv.phase * math.tau)
    cv.arr[m] = bands(1 - run, ["#fffbe0", "#ffe46a", "#e8a020"], 0.3)[m]
    cv.arr[m, 3] = 1
    em_rgb(cv, cv.arr, m * (0.35 + 0.65 * run).astype(np.float32))


star_core = w3_box(["#ffd84a", "#e8a020", "#a8680c"])


def star_halo5():
    out = [Bone("halo", "head", (0, -12, 0), (7, 0, 0), cubes=[Cube((-6, -12, -6), (12, 0, 12), star_ring)],
                anim={"type": "spin", "speed": 40})]
    for k in range(6):
        out.append(Bone(f"star{k}", "head", (0, -12, 0), (0, k * 60, 0), parent="halo",
                        cubes=w5_cut((-2, -14, -5.2), (4, 4), 0.6, star_art(k % 3), "#a8680c", layers=5)
                        + [Cube((-0.5, -13, -5.7), (1, 2, 1), star_core, inflate=-0.22)]))   # solid when seen edge-on
    return out


w3_head_item("star_halo", "Star Halo", "HAT",
             "Six gold stars ride a ring of light over your head, flaring one after another as it turns.",
             star_halo5(), frametime=2)


# ---- Wind-Up Key: a proper clockwork key, two open loops on a turned shaft

def key_bow(S):
    y = S.Y
    glint = lambda: np.exp(-(((S.X * 0.12 + y * 0.12 - S.ph * 2.6) % 2.6) - 0.5) ** 2 / 0.01)
    m = np.zeros(S.X.shape, bool)
    for sx in (-1, 1):
        r = np.hypot((S.X - sx * 3.3) / 1.12, y - 11.4)
        m |= (r < 3.0) & (r > 1.45)
    m |= (np.abs(S.X) < 1.0) & (y > 8) & (y < 13.2)
    m &= ~S.disc(0, 11.4, 0.5)
    g = glint()
    S.shade(m, ["#fffbe0", "#ffe07a", "#e8ae34", "#b87a1c", "#7c4e10"],
            0.42 + 0.06 * (y - 11) + 0.03 * S.X - g * 0.5, line="#4a2c08", glow=g * 0.6)
    S.relief(m, 0.3, 0.3)


def windup_key5():
    b = w3_anim_box(brass_fn, "#4a2c08")
    axis = Bone("key_axis", "body", (0, 5, 2), (90, 0, 0))
    key = Bone("key", "body", (0, 5, 2), (0, 58, 0), parent="key_axis", anim={"type": "spin", "speed": 90},
               cubes=[Cube((-0.5, 5, 1.5), (1, 4, 1), b), Cube((-1.5, 5, 0.5), (3, 1, 3), b), Cube((-1, 7.5, 1), (2, 1, 2), b)]
               + w5_cut((-7, 8, 2.0), (14, 7), 1.0, key_bow, "#8a5a14", layers=6))
    return [axis, key]


w3_back_item("windup_key", "Wind-Up Key", "A big brass wind-up key in your back, turning round and round like a clockwork toy.",
             windup_key5(), frametime=1.5)


# ======================================== swords with blades of their own

W5_SWORD_VIEW = dict(ITEM_VIEW, margin=1.06)


def w5_sword(id, name, desc, style, blade, guard, grip_cols, gem_col, edge, guard_edge, grip=(1, 4), solid=(), guard_t=1.7,
             frametime=1.5, guard_cols=("#8a8a9a", "#5a5a6a", "#2a2a34"), pommel=None, span=(3, 10)):
    """A sword cut to its own outline: blade(S) and guard(S) draw it (y -1 pommel .. 19 tip, the blade's middle at x 8).
    `style` still gives the skin's pickaxe, axe and other tools their material."""
    paint = w3_blade(style)
    gp, gd = w3_box(grip_cols, "#0e0e14"), w3_box(list(guard_cols), "#0e0e14")
    gem = w3_anim_box(lambda cv, f, ph: (cv.arr.__setitem__(slice(None), hexc(gem_col)),
                                         np.full((cv.h, cv.w), 0.6 + 0.4 * math.cos(ph * math.tau * 2)))[1])
    cubes = [Cube((7.5, grip[0], 7.5), (1, grip[1], 1), gp, inflate=0.12)]
    cubes += list(solid) if solid else [Cube((7, grip[0] - 2, 7), (2, 2, 2), pommel or gd)]
    cubes += w5_cut((span[0], 5, 8.0), (span[1], 14), 0.7, blade, edge, up=True, layers=5)
    if guard:
        cubes += w5_cut((2, 3, 8.0), (12, 6), guard_t, guard, guard_edge, up=True, layers=7)
    b = Bone("blade", "item", (8, 8, 8), (0, 0, -45), cubes)
    b.tool_paints = dict(blade=paint, tip=paint, guard=gd, grip=gp, pommel=gd, gem=gem)
    item(id, name, "ITEM_SKIN", "SPECIAL", 0, desc, [b], item_space=True, display=SWORD_DISPLAY, view=W5_SWORD_VIEW,
         animation=dict(W3_HEAD_ANIM, frametime=frametime))


def w5_mirror(pts):
    """A half outline (dx, y) up the right side closed down the left, about x = 8."""
    return [(8 + dx, y) for dx, y in pts] + [(8 - dx, y) for dx, y in pts[::-1]]


# ---- Cyber Katana: a long single-edged curve, neon along the cutting edge, data running up the flat

def katana_c(y):
    return 7.55 + 0.0105 * (y - 5) ** 2


def katana_blade(S):
    d = S.X - katana_c(S.Y)                                             # -: the spine, +: the cutting edge
    t = (S.Y - 5) / 13.6
    tip = 18.6 - np.clip(d + 0.72, 0, 9) * 1.35
    m = (d > -0.75) & (d < 0.8) & (S.Y < tip)
    S.shade(m, ["#8a94aa", "#4a5268", "#2a3042", "#181c28"], 0.75 - (d + 0.75) * 0.32, line="#0a0c14")
    hamon = 0.2 + 0.1 * np.sin(S.Y * 2.6)
    e = m & (d > hamon)
    pulse = 0.65 + 0.35 * np.cos((t * 2 - S.ph * 2) * math.tau)
    S.fill(e, "#ff2a8a")
    hot = e & (d > 0.5)
    S.fill(hot, "#ffc0e0")
    em_rgb(S.cv, S.cv.arr, np.where(e, 0.55 + 0.45 * pulse, 0).astype(np.float32))
    run = m & (np.abs(d + 0.28) < 0.1) & (((S.Y * 0.9 - S.ph * 9.0) % 3.0) < 1.7) & (S.Y < 16.4)
    S.fill(run, "#3af0ff", 1.0)
    S.fill((np.abs(d) < 0.95) & (S.Y < 5.9), "#d8b04a")                 # the brass collar


def katana_wrap(face, cv):
    cv.hand = True
    y, x = cv.units()
    k = ((y + np.abs(x - 0.5) * 1.2) % 1.5) < 0.6
    cv.arr[:] = hexc("#1a1420")
    cv.arr[k] = hexc("#ff2a8a")
    cv.arr[(x < 0.13) | (x > 0.87), :3] *= 0.6


w5_sword("cyber_katana", "Cyber Katana",
         "A long curved katana with a neon-pink cutting edge and cyan data running up the flat of the blade.",
         cyber_style, katana_blade, None, ["#ff8ac0", "#ff2a8a", "#8a0a4a"], "#3af0ff", "#7a1648", None, frametime=1, span=(6, 5),
         guard_cols=("#6a7288", "#3e4452", "#1a1e26"),
         solid=[Cube((7.5, -1.5, 7.5), (1, 6, 1), katana_wrap, inflate=0.14),
                Cube((6.5, 4.5, 6.5), (3, 1, 3), w3_box(["#6a7288", "#3e4452", "#1a1e26"], "#ff2a8a")),
                Cube((7.5, -2, 7.5), (1, 1, 1), w3_box(["#ffe08a", "#d8b04a", "#8a6a1a"], "#4a3808"), inflate=0.2)])


# ---- Void Reaver: a hooked, saw-toothed black blade split by a violet rift

REAVER = [(6.9, 5), (6.7, 7.2), (5.2, 6.7), (6.5, 9.2), (5.0, 9.4), (6.6, 11.7), (5.5, 12.4), (7.0, 14.2), (6.6, 16.4),
          (8.6, 18.8), (9.9, 16.0), (9.5, 13.6), (10.9, 12.8), (9.4, 11.2), (10.7, 9.6), (9.3, 8.6), (10.2, 6.9), (9.0, 6.6), (9.1, 5)]
RIFT = [(8.0, 5.0), (7.6, 6.8), (8.35, 8.4), (7.7, 10.2), (8.5, 12.0), (7.9, 13.8), (8.5, 15.6), (8.5, 17.4)]


def reaver_blade(S):
    m = S.poly(REAVER)
    n = (np.floor(S.X * 1.9 + S.Y * 0.7) + np.floor(S.Y * 0.8 - S.X * 1.1)) % 3 / 3
    S.shade(m, ["#5a4488", "#33264e", "#1e1530", "#120b1e"], 0.35 + n * 0.55, line="#0a0610")
    S.relief(m, 0.3, 0.2)
    d = seg_dist(S.X, S.Y, RIFT)
    wide = 0.24 + 0.12 * np.cos((S.Y / 7 - S.ph) * math.tau * 2)
    S.shade(m & (d < wide + 0.3), ["#7a2ae0", "#4a12a0"], (d - wide) * 3, glow=0.8)
    S.fill(m & (d < wide), "#d8a8ff", 1.0)
    S.fill(m & (d < wide * 0.4), "#ffffff", 1.0)


def reaver_guard(S):
    a = w5_mirror([(0.0, 4.2), (1.5, 4.0), (3.2, 4.3), (4.8, 3.2), (5.6, 5.0), (5.3, 7.6), (4.2, 6.1), (2.6, 6.2), (1.4, 7.2), (0, 7.0)])
    m = S.poly(a)
    S.shade(m, ["#6a54a0", "#42306a", "#281a44", "#160c28"], (7.6 - S.Y) / 4.4, line="#0a0610")
    S.relief(m, 0.28, 0.25)
    open_ = min(1.0, 4 * abs(((S.ph + 0.5) % 1) - 0.5) * 2)              # the eye blinks once a loop
    eye = (np.abs(S.X - 8) / 1.15) ** 2 + (np.abs(S.Y - 5.55) / (0.12 + 0.72 * open_)) ** 2
    S.fill(eye < 1, "#c08aff", 1.0)
    S.fill((eye < 1) & (np.abs(S.X - 8) < 0.2), "#1a0630")


w5_sword("void_reaver", "Void Reaver",
         "A hooked, saw-toothed black blade split down the middle by a violet rift, with an eye in its guard that blinks.",
         void_style, reaver_blade, reaver_guard, ["#3a2850", "#22163a", "#0e0818"], "#c08aff", "#1a1028", "#1a1028",
         guard_cols=("#3a2e58", "#24183a", "#12081e"))


# ---- Glacier Fang: a cluster of clear ice shards, faceted like real crystal

ICE = ["#ffffff", "#d8f6ff", "#a0e4fa", "#5fc0ea", "#2e8cc8", "#1a5e9a"]


def ice_shard(S, base, tip, w, k, glint):
    """One crystal: a long hexagon from base to tip, split into three facets that each take the light differently."""
    (bx, by), (tx, ty) = base, tip
    L = math.hypot(tx - bx, ty - by)
    ux, uy = (tx - bx) / L, (ty - by) / L
    a = (S.X - bx) * ux + (S.Y - by) * uy                               # along it
    s = (S.X - bx) * -uy + (S.Y - by) * ux                              # across it
    half = w * np.clip(np.minimum((L - a) / (L * 0.3), 1.0), 0, 1) * (0.72 + 0.28 * np.clip(a / (L * 0.5), 0, 1))
    m = (a > 0) & (a < L) & (np.abs(s) < half)
    f = np.where(s < -half * 0.3, 0.62, np.where(s < half * 0.42, 0.24, 0.8))
    f = f + 0.16 * ((np.floor(a * 0.55 + s * 0.8 + k) % 2) == 0)
    sweep = np.exp(-((((a - s) / 13 - glint) % 1.0) - 0.5) ** 2 / 0.004)
    S.shade(m, ICE, np.clip(f - 0.55 * sweep, 0, 0.999), line="#124a7e", glow=0.12 + 0.75 * sweep)
    ridge = m & ((np.abs(s + half * 0.3) < 0.075) | (np.abs(s - half * 0.42) < 0.075)) & w5_inner(m)
    S.fill(ridge, "#f4fdff", 0.4)


def glacier_blade(S):
    ice_shard(S, (6.9, 6.0), (6.2, 13.6), 1.0, 1, S.ph)                  # three crystals grown together, stepped
    ice_shard(S, (9.2, 5.6), (9.9, 15.8), 1.0, 0, S.ph)
    ice_shard(S, (8.0, 5.0), (8.1, 18.9), 1.45, 2, S.ph)


def glacier_guard(S):
    for x, lo, hi in ((3.4, 4.6, 7.4), (4.8, 4.2, 6.6), (12.6, 4.6, 6.8), (11.2, 4.2, 7.6)):    # blunt blocks of ice
        m = S.poly([(x - 0.8, lo + 0.5), (x, lo), (x + 0.8, lo + 0.5), (x + 0.8, hi - 0.7), (x + 0.1, hi), (x - 0.8, hi - 0.4)])
        S.shade(m, ICE, np.where(S.X < x, 0.3, 0.7) - (S.Y - lo) * 0.06, line="#124a7e", glow=0.15)
    bar = S.poly([(4.6, 4.4), (11.4, 4.4), (12.0, 5.2), (11.2, 6.2), (4.8, 6.2), (4.0, 5.2)])
    S.shade(bar, ICE, (6.4 - S.Y) * 0.4, line="#124a7e", glow=0.12)
    m = S.poly([(8, 3.4), (9.6, 5.2), (8, 7.2), (6.4, 5.2)])
    S.shade(m, ICE, 0.15 + np.abs(S.X - 8) * 0.35, line="#124a7e", glow=0.5)


w5_sword("glacier_fang", "Glacier Fang", "Shards of clear blue ice grown into a blade, glints racing up every facet.",
         frost_style, glacier_blade, glacier_guard, ["#5a86b0", "#345a84", "#1a3450"], "#c8f0ff", "#4aa8dc", "#3a90c8",
         guard_cols=("#e8f4ff", "#a8c8e8", "#5a7aa8"))


# ---- Dawnbringer: a broad white-gold blade with a winged guard round a little sun

def dawn_blade(S):
    out = w5_mirror([(1.0, 5), (1.15, 7.4), (1.7, 9.0), (1.95, 11.6), (1.7, 14.4), (0.95, 17.0), (0, 18.9)])
    m = S.poly(out)
    d = np.abs(S.X - 8)
    sweep = np.exp(-((((S.Y - d * 0.9 - 5) / 14 - S.ph) % 1.0) - 0.5) ** 2 / 0.004)
    S.shade(m, ["#ffffff", "#f6f4ee", "#dcdce4", "#b0b4c4"], np.where(S.X < 8, 0.2, 0.55) + d * 0.12 - sweep * 0.5,
            line="#a87818", glow=sweep * 0.8)
    rim = m & ~grow(~m, 2, False)
    gold = m & ~rim
    S.shade(gold, ["#fff4b0", "#ffd04a", "#c8902a"], 0.45 + (S.X - 8) * 0.15 - sweep * 0.5, glow=0.15 + sweep * 0.8)
    S.fill(m & (d < 0.2) & (S.Y < 15.6), "#ffc83a", 0.55)                # the inlaid line
    for y in (8.2, 10.9, 13.6):                                          # little diamonds set along it
        dm = m & (d / 0.75 + np.abs(S.Y - y) / 1.0 < 1)
        S.fill(dm, "#ffc83a", 0.55)
        S.fill(m & (d / 0.4 + np.abs(S.Y - y) / 0.55 < 1), "#fffbe8", 0.9)


def dawn_guard(S):
    d = np.abs(S.X - 8)
    for k, (L, y, up) in enumerate(((3.2, 4.4, 0.05), (4.4, 5.1, 0.2), (5.6, 5.9, 0.42))):       # three feathers a side
        c = y + up * d + 0.028 * d * d
        half = 0.62 * np.clip((L + 0.2 - d) / 1.4, 0, 1) ** 0.6
        m = (d > 0.6) & (d < L + 0.2) & (np.abs(S.Y - c) < half)
        S.shade(m, ["#fff8d0", "#ffe07a", "#f0b83a", "#b8801a"], 0.25 + (c + half - S.Y) * 0.55, line="#7a4e0c", glow=0.08)
    r, a = np.hypot(S.X - 8, S.Y - 5.4), np.arctan2(S.Y - 5.4, S.X - 8)
    m = r < 1.75
    S.shade(m, ["#fff4b0", "#ffd04a", "#c8902a"], r * 0.5, line="#7a4e0c")
    glow = 0.7 + 0.3 * math.cos(S.ph * math.tau * 2)
    S.fill((r < 1.4) & ((r < 0.8) | (np.cos(a * 8 + S.ph * math.tau) > 0.1)), "#fffbe8", glow)


w5_sword("holy_avenger", "Dawnbringer", "A broad white-gold blade with a winged guard round a burning little sun, holy light sweeping to its tip.",
         holy_style, dawn_blade, dawn_guard, ["#f8f0e0", "#d8c8a8", "#a89878"], "#ffe07a", "#b8882a", "#b8801a",
         guard_cols=("#fff0a8", "#e8b83a", "#b8801a"))


# ---- Tidecaller: a rippling flame-bladed sword of seawater, its guard two curling waves

def tide_blade(S):
    t = (S.Y - 5) / 13.8
    c = 8 + 0.62 * np.sin(S.Y * 1.25 - 0.6) * np.clip(1.1 - t, 0, 1)
    half = 1.45 * np.clip((1 - t) / 0.42, 0, 1) ** 0.75 + 0.0
    d = S.X - c
    m = (np.abs(d) < half) & (S.Y < 18.8)
    w = 0.5 + 0.5 * np.sin(S.Y * 2.1 - S.ph * math.tau * 2 + d * 1.6)
    S.shade(m, ["#c8fbff", "#6ae0f4", "#2ab0dc", "#1478b4", "#0c4a82"], 0.1 + w * 0.6 + np.abs(d) * 0.16, line="#083258", glow=0.18)
    S.fill(m & (w < 0.045) & w5_inner(m), "#ffffff", 0.7)
    foam = m & w5_inner(m) & ~w5_inner(w5_inner(m)) & (np.sin(S.Y * 5 - S.ph * math.tau * 2) > -0.2)
    S.fill(foam, "#e8ffff", 0.45)
    for k in range(5):                                                  # bubbles rising up the middle
        by = 5.5 + ((k / 5 + S.ph) % 1.0) * 10
        b = np.hypot(S.X - (8 + 0.62 * math.sin(by * 1.25 - 0.6) * (1.1 - (by - 5) / 13.8) + 0.3 * (-1) ** k), S.Y - by)
        S.fill(m & (b < 0.27) & (b > 0.1), "#ffffff", 0.6)


def tide_guard(S):
    d = np.abs(S.X - 8)
    m = np.zeros(d.shape, bool)
    pts = [(0.0, 5.0), (2.2, 4.7), (3.8, 5.0), (4.9, 6.0), (4.9, 7.2), (4.1, 7.9), (3.3, 7.5), (3.2, 6.7), (3.8, 6.4)]
    dist = seg_dist(d, S.Y, pts)
    m = dist < 0.72 - 0.05 * d
    S.shade(m, ["#ffffff", "#a8f0ff", "#3ac0e4", "#1a84b8"], dist * 1.2 + (6.5 - S.Y) * 0.08, line="#0a3e68", glow=0.15)
    r, a = np.hypot(S.X - 8, S.Y - 4.2), np.arctan2(S.X - 8, S.Y - 4.2)
    shell = (r < 2.6 + 0.16 * np.cos(a * 14)) & (np.abs(a) < 1.15)       # a scallop shell in the middle
    S.shade(shell, ["#fff6ea", "#ffd8c0", "#f0a890", "#c07870"], 0.25 + 0.35 * (np.cos(a * 14) < -0.1) + r * 0.08, line="#6a3a38")
    S.fill(S.disc(8, 4.5, 0.55), "#ffffff", 0.4 + 0.3 * math.cos(S.ph * math.tau))


w5_sword("tidecaller", "Tidecaller", "A rippling blade of living seawater, bubbles rising through it, its guard two curling waves round a shell.",
         ocean_style, tide_blade, tide_guard, ["#2a6a8a", "#164a68", "#0a2a40"], "#9ae8f8", "#1478b4", "#1a6a9a",
         guard_cols=("#d8c8a0", "#a89870", "#6a5a3a"))
