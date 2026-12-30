# ---------------------------------------------------------------------------------------------- wave 6: items (Evade 3.9)
# Five of the plainest hats, masks, back items and auras redrawn as cut shapes, then seven new ones.


def w6_sym(pts):
    """A half outline (x, y) down the right side, closed up the left."""
    return list(pts) + [(-x, y) for x, y in pts[::-1]]


# ======================================== redesigns

# ---- Oni Mask: carved red lacquer, brows of living fire, gold tusks in a snarl

LACQUER = ["#ff7a5a", "#e8301e", "#b01616", "#700c12", "#40060c"]
ONI_FACE = w6_sym([(0, -7.6), (2.2, -8.2), (4.2, -7.6), (4.95, -5.8), (4.7, -3.4), (4.0, -1.5), (2.7, 0.1), (1.2, 0.8), (0, 0.8)])


def oni_base(S):
    m = S.poly(ONI_FACE)
    S.shade(m, LACQUER, 0.24 + np.abs(S.X) * 0.055 + (S.Y + 8) * 0.03, line="#240408")
    S.relief(m, 0.16, 0.25)
    burn = 0.5 + 0.5 * math.cos(S.ph * math.tau * 2)
    for sx in (-1, 1):
        for k in range(3):                                                  # creases fanning off the nose
            S.fill(m & S.line([(sx * (1.5 + 0.35 * k), -2.75 - 0.42 * k), (sx * (3.4 + 0.3 * k), -2.6 - 0.75 * k)], 0.1), "#4a080e")
        e = S.poly([(sx * 0.75, -4.35), (sx * 1.5, -5.15), (sx * 3.6, -5.95), (sx * 3.5, -4.7), (sx * 2.3, -4.0)])
        S.fill(grow(e, 1) & m, "#180206")
        r = np.hypot(S.X - sx * 2.3, S.Y + 4.85)
        S.shade(e, ["#ffffff", "#fff0a0", "#ffb42a", "#e85a10"], np.clip(r * 0.52 - burn * 0.22, 0, 0.999), glow=0.3 + 0.45 * burn)
        S.fill(e & (r < 0.42), "#3a0404")
    mouth = S.poly(w6_sym([(0, -1.75), (2.0, -1.95), (3.35, -2.55), (3.1, -1.1), (2.0, -0.15), (0, 0.05)]))
    S.fill(mouth, "#16020a")
    S.shade(mouth & (np.hypot(S.X, (S.Y + 0.1) * 1.6) < 1.25), ["#ff6a5a", "#b01a2a"], 0.4)                         # its tongue
    u = np.abs(((S.X + 0.36) % 0.72) - 0.36)
    S.fill(mouth & (S.Y < -1.62 - np.abs(S.X) * 0.16 + (0.36 - u) * 0.9) & (np.abs(S.X) < 2.7), "#fff4dc")


def oni_raised(S):
    nose = S.poly(w6_sym([(0, -5.6), (0.55, -5.2), (0.62, -3.9), (1.5, -3.2), (1.35, -2.4), (0.5, -2.15), (0, -2.35)]))
    S.shade(nose, LACQUER, 0.1 + np.abs(S.X) * 0.22 + (S.Y + 5.6) * 0.05, line="#4a080e")
    for sx in (-1, 1):
        S.fill(nose & S.disc(sx * 0.72, -2.68, 0.25), "#1c0206")
        cheek = S.poly([(sx * 1.9, -3.75), (sx * 3.2, -4.25), (sx * 4.7, -4.9), (sx * 4.45, -3.2), (sx * 3.4, -2.75)])
        S.shade(cheek, LACQUER, 0.1 + (S.Y + 4.9) * 0.17, line="#4a080e")
        S.fill(cheek & S.line([(sx * 3.0, -3.6), (sx * 4.2, -4.0)], 0.13), "#ffcc4a", 0.1)
        for x, y0, y1, w in ((2.55, -0.55, -3.25, 0.5), (1.25, -0.1, -1.35, 0.32)):                                    # tusks
            q = (y0 - S.Y) / (y0 - y1)
            t = (q > 0) & (q < 1) & (np.abs(S.X - sx * (x + 0.45 * q * q)) < w * (1 - q) ** 0.7)
            S.shade(t, ["#fff8c8", "#ffd45a", "#d8962a", "#8a5a10"], 0.25 + q * 0.2 + (S.X * sx - x) * 0.45, line="#5a3608" if w > 0.4 else None, glow=0.08)
    chin = S.poly(w6_sym([(0, 0.0), (1.9, -0.25), (1.5, 0.75), (0, 1.0)]))
    S.shade(chin, LACQUER, 0.25 + (S.Y + 0.3) * 0.3, line="#4a080e")
    S.fill(chin & w5_inner(chin) & (np.abs(S.X) < 0.45), "#1a0a10")


def oni_brows(S):
    T = S.ph * math.tau
    for sx in (-1, 1):
        x = S.X * sx
        base = -5.35 - (x - 0.4) * 0.42                                     # the brow line, climbing outwards
        q = (x - 0.35) / 4.4
        h = 1.0 + 1.1 * np.sin(np.clip(q * 1.15, 0, 1) * math.pi * 0.72) + 0.55 * np.sin(x * 3.4 - T * 2 + sx) + 0.35 * np.sin(x * 5.3 + T + sx)
        y = (base - S.Y) / np.maximum(h, 0.3)
        m = (q > 0) & (q < 1) & (y > -0.22) & (y < (1 - np.clip(q * 5 - 4, 0, 1) ** 2)) & (y < np.clip(q * 6, 0, 1))
        S.shade(m, ["#ffffff", "#fff08a", "#ffb42a", "#ff6a12", "#c82a0a"], np.clip(0.02 + y * 0.95, 0, 0.999), glow=0.95)
    gem = S.poly([(0, -8.1), (0.75, -7.1), (0, -6.0), (-0.75, -7.1)])
    S.shade(gem, ["#fff6c0", "#ffcc3a", "#c8821a"], 0.3 + (S.X + S.Y + 7.1) * 0.35, line="#5a3608", glow=0.2)


def oni_mask6():
    cord = w3_box(["#ffd45a", "#c8821a", "#7a4a0a"], "#3a2204")
    return [Bone("oni", "head", cubes=w5_cut((-5, -9, -4.85), (10, 10), 0.7, oni_base, "#40060c", layers=5)
                 + w5_cut((-5, -6, -5.5), (10, 7), 0.7, oni_raised, "#700c12", layers=5)
                 + [Cube((-5, -11, -5.75), (10, 6, 0), w5_face(-5, -11, oni_brows)),
                    Cube((-4.65, -5.6, -4.3), (1, 1, 8), cord, inflate=-0.15), Cube((3.65, -5.6, -4.3), (1, 1, 8), cord, inflate=-0.15)])]


w3_head_item("oni_mask", "Oni Mask", "MASK", "A snarling demon carved in red lacquer, gold tusks in its jaw and its brows burning with real fire.",
             oni_mask6(), view=dict(HEAD_VIEW, yaw=20, pitch=8))


# ---- Bright Idea: a proper filament bulb that sputters, then blazes

BULB_Y = -15.0


def bulb_art(S):
    f = int(round(S.ph * 16)) % 16
    on = f not in (0, 1, 3, 6)
    x, y = S.X, S.Y - BULB_Y
    r = np.hypot(x, y)
    half = np.where(y < 1.0, np.sqrt(np.clip(2.7 ** 2 - y * y, 0, None)), 1.05 + 1.48 * np.clip(1 - (y - 1.0) / 2.0, 0, 1) ** 1.7)
    glass = (np.abs(x) < half) & (y > -2.7) & (y < 3.1)
    S.shade(glass, ["#fffbe0", "#ffe98a", "#ffcc3a", "#f0a01a"] if on else ["#e8eef4", "#c4ccd6", "#98a2b0", "#707a8a"], r * 0.3,
            line="#c87a10" if on else "#4e5664", glow=0.75 if on else 0.0)
    S.cv.arr[w5_inner(glass), 3] = 0.72 if on else 0.4
    def seg(p):
        return seg_dist(x, y, p)
    S.fill(glass & ((seg([(-0.5, 3.0), (-0.95, 0.4)]) < 0.13) | (seg([(0.5, 3.0), (0.95, 0.4)]) < 0.13)), "#a8742a" if on else "#4a4a52")
    coil = glass & (seg([(-0.95, 0.4), (-0.6, -0.6), (-0.3, 0.3), (0, -0.7), (0.3, 0.3), (0.6, -0.6), (0.95, 0.4)]) < (0.24 if on else 0.12))
    S.fill(coil, "#ffffff" if on else "#5a4a3a", 1.0 if on else 0.0)
    S.fill(w5_inner(glass) & (np.abs(r - 2.05) < 0.17) & (np.abs(np.arctan2(y, x) + 2.35) < 0.42), "#ffffff", 0.6 if on else 0.0)
    cap = (np.abs(x) < 1.25 - 0.55 * np.clip((y - 4.9) / 0.7, 0, 1)) & (y > 2.95) & (y < 5.5)
    S.shade(cap, ["#f4f8ff", "#b8c0d0", "#7a8296", "#444a5a"], 0.25 + np.abs(x + 0.4) * 0.35 + 0.3 * (((y + x * 0.25) % 0.75) < 0.3), line="#22262e")
    if on:                                                                  # rays thrown off it, long and short by turns
        a = np.arctan2(x, -y)
        s = (a / (math.tau / 12)) - np.round(a / (math.tau / 12))
        k = np.round(a / (math.tau / 12)).astype(int)
        long = 4.3 + 0.45 * np.where(k % 2 == 0, 1, -1) * (1 if f % 4 < 2 else -1)
        ray = (np.abs(s) * r * 0.52 < 0.17) & (r > 3.35) & (r < long) & (np.abs(a) < 2.2)
        S.fill(ray, "#ffe88a", 1.0)


def bright_idea6():
    cubes = []
    bones = []
    for k in range(3):
        c = Cube((-5, -20, 0), (10, 11, 0), w5_face(-5, -20, bulb_art))
        if cubes:
            c.share = cubes[0]
        cubes.append(c)
        bones.append(Bone(f"bulb{k}", "head", (0, -15, 0), (0, 60 * k, 0), cubes=[c], parent="idea"))
    root = Bone("idea", "head", (0, -15, 0), (0, 0, 9), cubes=[], anim={"type": "bob", "amp": 0.6, "speed": 0.7})
    return [root] + bones


w3_head_item("bright_idea", "Bright Idea", "HAT", "A filament bulb over your head that sputters twice, then blazes. You've had a thought.",
             bright_idea6(), view=dict(HEAD_VIEW, pitch=10))


# ---- Crystal Tiara: silver filigree climbing to a teardrop amethyst

GEM_V = ["#ffffff", "#e8ccff", "#b47aff", "#7a3ae0", "#421a96"]


def w6_gem(S, m, cx, cy, r, cols, ph, line="#2a0e5a"):
    """A cut stone: facets round a flat table, a glint crossing it."""
    x, y = S.X - cx, S.Y - cy
    a = np.arctan2(y, x)
    d = np.hypot(x, y) / r
    facet = np.array([0.15, 0.62, 0.34, 0.8, 0.5, 0.24, 0.7, 0.42])[np.floor((a + math.pi) / math.tau * 7.999).astype(int)]
    g = np.exp(-((((x + y) / r * 0.25 - ph) % 1.0) - 0.5) ** 2 / 0.006)
    S.shade(m, cols, np.clip(np.where(d < 0.45, 0.3 + (x + y) / r * 0.2, facet) - g * 0.6, 0, 0.999), line=line, glow=0.35 + 0.6 * g)


def tiara_art(S):
    S.X, S.Y = S.X * 1.13, (S.Y + 8.1) * 1.08 - 8.8
    X = np.abs(S.X)
    d = np.full(X.shape, 9.0)
    for pts in ([(5.2, -9.0), (4.2, -10.0), (3.4, -9.4), (2.6, -11.0), (1.9, -10.2), (1.35, -12.2), (0, -14.6)],
                [(1.35, -12.2), (1.9, -13.1)], [(2.6, -11.0), (3.1, -11.9)], [(0.0, -9.5), (1.2, -10.4), (1.9, -10.2)], [(4.2, -10.0), (4.5, -10.8)]):
        d = np.minimum(d, seg_dist(X, S.Y, pts))
    for cx, cy, r in ((0.95, -9.55, 0.62), (2.75, -9.5, 0.6), (4.0, -9.3, 0.42)):
        d = np.minimum(d, np.abs(np.hypot(X - cx, S.Y - cy) - r))
    m = (d < 0.24) | ((S.Y > -9.1) & (S.Y < -8.1) & (X < 5.2))
    for cx, cy in ((1.95, -13.2), (3.15, -12.0), (4.55, -10.9), (0, -14.7)):
        m |= np.hypot(X - cx, S.Y - cy) < 0.36
    g = np.exp(-((((S.X + S.Y * 0.5) / 12 - S.ph) % 1.0) - 0.5) ** 2 / 0.003)
    S.shade(m, ["#ffffff", "#e4e8f4", "#a8b0c8", "#6a7290"], np.clip(0.3 + (S.Y + 9.4) * 0.14 + d * 0.9 - g * 0.5, 0, 0.999), glow=0.08 + 0.6 * g)
    S.fill(m & (S.Y > -8.25), "#6a7290")
    drop = (np.hypot(S.X, S.Y + 11.2) < 1.0) | S.poly([(-0.92, -11.6), (0, -13.6), (0.92, -11.6)])
    w6_gem(S, drop, 0, -11.4, 1.6, GEM_V, S.ph)
    for sx in (-1, 1):
        w6_gem(S, S.disc(sx * 2.75, -9.5, 0.5), sx * 2.75, -9.5, 0.5, GEM_V, S.ph + 0.2 * sx, line=None)
        S.fill(S.disc(sx * 4.0, -8.6, 0.27) | S.disc(sx * 2.0, -8.6, 0.27), "#c89aff", 0.6)
    S.fill(S.disc(0, -8.6, 0.3), "#c89aff", 0.6)
    for k, (x, y) in enumerate(((0, -14.7), (1.95, -13.2), (-1.95, -13.2), (0.4, -11.8))):                                # sparkles
        t = max(0.0, math.cos((S.ph - k * 0.27) * math.tau)) ** 5
        u, v = np.abs(S.X - x), np.abs(S.Y - y)
        S.fill((u + v < 1.25 * t) & (np.minimum(u, v) < 0.13), "#ffffff", 1.0)


def crystal_tiara6():
    silver = w3_box(["#ffffff", "#c8d0e0", "#8a94ac"], "#4a5268")
    return [Bone("tiara", "head", (0, -8, -4.6), (-7, 0, 0), cubes=w5_cut((-6, -16, -4.75), (12, 8), 0.5, tiara_art, "#6a7290", layers=5)),
            Bone("band", "head", cubes=[Cube((-4.75, -8.35, -4.6), (1, 1, 7), silver, inflate=-0.15), Cube((3.75, -8.35, -4.6), (1, 1, 7), silver, inflate=-0.15)])]


w3_head_item("crystal_tiara", "Crystal Tiara", "HAT", "Silver filigree climbing to a teardrop amethyst, sparkles catching on its points one by one.",
             crystal_tiara6(), view=dict(HEAD_VIEW, yaw=18), frametime=2)


# ---- Crystal Cluster: a fan of five long cut crystals floating behind your shoulders

SHARDS = [("#ffffff", "#c8f4ff", "#6ad0f8", "#2a8ad0", "#0e4a90"), ("#ffffff", "#ccffe6", "#5ae8a8", "#1a9a6a", "#0a5444"),
          ("#ffffff", "#f0d8ff", "#b47aff", "#7a3ae0", "#42169a"), ("#ffffff", "#ffd8f0", "#ff7ac8", "#d02a90", "#7a0e5a"),
          ("#ffffff", "#fff0c0", "#ffc04a", "#e07a1a", "#8a3a0a")]


def shard_art(k, w, h, y1):
    cols = list(SHARDS[k])

    def art(S):
        x, y = S.X, y1 - S.Y                                                # y: 0 at the foot, h at the point
        half = np.minimum(w, np.minimum((h - y) * 0.62, 0.35 + y * 0.55))
        m = (np.abs(x) < half) & (y > 0) & (y < h)
        ridge = -0.28 * w                                                   # the edge running up its face
        shoulder = h - w / 0.62
        v = np.where(x < ridge, 0.28, 0.6)
        v = np.where(x > 0.55 * w, 0.82, v)
        v = np.where(y > shoulder - (x - ridge) * 0.5, v - 0.2, v)          # the point's own facets
        v = np.where(y < 1.6 + x * 0.4, v + 0.14, v)
        g = np.exp(-((((y + x) / (h + 4) - S.ph + k * 0.2) % 1.0) - 0.5) ** 2 / 0.004)
        S.shade(m, cols, np.clip(v - g * 0.6, 0, 0.999), line=cols[4], glow=0.3 + 0.65 * g)
        S.fill(w5_inner(m) & (np.abs(x - ridge) < 0.09), cols[1], 0.6)
    return art


def crystal_cluster6():
    out = []
    for k, (ang, w, h, off) in enumerate(((-64, 1.3, 7, 2.2), (-32, 1.6, 10, 2.4), (0, 2.0, 12, 2.6), (32, 1.6, 10, 2.4), (64, 1.3, 7, 2.2))):
        y1 = 6 - off
        y0 = math.ceil(h) + 1
        out.append(Bone(f"crystal{k}", "body", (0, 6, 4.6), (0, 0, ang),
                        cubes=w5_cut((-2, y1 - y0, 4.6 + 0.35 * abs(k - 2)), (4, y0), 1.3, shard_art(k, w, h, y1), SHARDS[k][3], layers=6),
                        anim={"type": "bob", "amp": 0.5, "speed": 0.45, "phase": k * 0.2}))
    return out


w3_back_item("crystal_cluster", "Crystal Cluster", "Five long cut crystals fanned out behind your shoulders, light running up each one in turn.",
             crystal_cluster6(), frametime=1.5)


# ---- Frost Star: a star of cut ice underfoot, frost ferns between its points

def aura_froststar_fn(cv, X, Z):
    r, a = np.hypot(X, Z), np.arctan2(Z, X)
    ph, q = cv.phase, math.tau / 4
    C = np.ones(r.shape + (3,), np.float32) * hexc("#8ad8ff")[:3]
    A = np.clip(1 - r, 0, 1) * 0.28
    ice = [hexc(c)[:3] for c in ("#ffffff", "#c8f0ff", "#7ad0f8", "#3a9ae0", "#1a5ab0")]

    def put_(m, c, al=1.0):
        C[m] = c
        A[m] = al
    for k in range(4):                                                      # frost ferns in the gaps
        b = (a - q * (k + 0.25)) % math.tau
        for off in (0.0, q / 2):
            d = (b - off + math.pi) % math.tau - math.pi
            u, v = r * np.cos(d), r * np.sin(d)
            fern = (np.abs(v) < 0.011) & (u > 0.3) & (u < 0.9)
            t = u - np.abs(v) * 0.9
            fern |= (np.abs(((t * 11) % 1) - 0.5) < 0.12) & (np.abs(v) < (0.92 - u) * 0.28) & (u > 0.38) & (u < 0.9)
            put_(fern, ice[1], 0.75)
    ring = (np.abs(r - 0.955) < 0.017) | ((np.abs(r - 0.9) < 0.01) & (np.cos(a * 32) > 0))
    put_(ring, ice[1], 0.95)

    def shard(ang, r0, rm, r1, w, base):
        d = (a - ang + math.pi) % math.tau - math.pi
        u, v = r * np.cos(d), r * np.sin(d)
        half = np.where(u < rm, (u - r0) / (rm - r0), (r1 - u) / (r1 - rm)) * w
        m = (np.abs(v) < half) & (u > r0) & (u < r1)
        g = np.exp(-(((u - ph * 1.6 + 0.3) % 1.6) - 0.5) ** 2 / 0.004)
        for side, near, far in ((v < 0, base, base + 1), (v >= 0, base + 2, base + 1)):
            put_(m & side & (u < rm), ice[min(near, 4)])
            put_(m & side & (u >= rm), ice[min(far, 4)])
        e = m & ((half - np.abs(v)) < 0.014)
        put_(e, ice[4])
        put_(m & (np.abs(v) < 0.007), ice[0])
        gl = m & ~e & (g > 0.45)
        put_(gl, ice[0])
    for k in range(4):
        shard(q * k + q / 2, 0.08, 0.34, 0.72, 0.105, 1)
    for k in range(4):
        shard(q * k, 0.05, 0.36, 0.94, 0.13, 0)
    s = (a + ph * q) % (q / 2) - q / 4                                       # a small star turning at the middle
    core = r * (1 + 0.9 * np.abs(s) / (q / 4)) < 0.24
    put_(core, ice[2])
    put_(core & (s > 0), ice[1])
    put_(r < 0.06, ice[0])
    cv.arr[..., :3] = C
    cv.arr[..., 3] = np.round(np.clip(A * (r < 1), 0, 1) * 16) / 16
    em_rgb(cv, C, cv.arr[..., 3] * 0.6)


w3_aura("frost_star", "Frost Star", "A great star of cut ice at your feet, frost ferns growing between its points and glints racing out along them.",
        aura_froststar_fn, {"type": "aura", "particle": "snow", "colors": ["#FFFFFF"], "rate": 3}, spin=12, frames=20, frametime=2)


# ======================================== new

# ---- Bonsai: a little pine in a blue glazed tray, fireflies round it, a stone lantern lit beneath

def bonsai_tray(cv, face, ph):
    t = cv.yy()
    cv.arr[:] = bands(np.clip(0.15 + t * 0.7, 0, 0.999), ["#7ac8f0", "#2a7ac0", "#1a4e92", "#0e2e60"], 0.3)
    y, x = cv.units()
    if face not in ("top", "bottom"):
        k = np.abs(((x + 0.5 * (np.floor(y * 2) % 2)) % 1) - 0.5) < 0.12
        put(cv, k & (t > 0.35) & (t < 0.75), "#c8ecff")
        put(cv, t < 0.2, "#a8e0ff")


def bonsai_moss(face, cv):
    cv.hand = True
    n = pnoise(cv.h, cv.w, 3, 1301, 3)
    cv.arr[:] = bands(np.clip(n, 0, 0.999), ["#b8e06a", "#7ab83a", "#4a8a2a", "#2e6220"], 0.3)


def bonsai_trunk(S):
    d = np.full(S.X.shape, 9.0)
    for pts, w0, w1 in (([(-0.8, -10.0), (-0.2, -11.4), (1.0, -12.4), (1.2, -13.6), (0.0, -14.8), (0.2, -16.6)], 0.95, 0.45), ([(1.0, -12.6), (3.4, -13.4)], 0.4, 0.28),
                        ([(0.3, -14.4), (-3.0, -14.9)], 0.42, 0.28)):
        n = len(pts) - 1
        for k, (p, q_) in enumerate(zip(pts, pts[1:])):
            w = w0 + (w1 - w0) * (k + 0.5) / n
            d = np.minimum(d, seg_dist(S.X, S.Y, [p, q_]) / w)
    m = d < 1
    n = pnoise(S.cv.h, S.cv.w, 3, 1302, 3, aspect=0.4)
    S.shade(m, ["#c08a5a", "#8a5a36", "#5e3a22", "#3a2214"], np.clip(0.25 + n * 0.5 + S.X * 0.03, 0, 0.999), line="#241208")
    for sx in (-1, 1):
        S.fill(S.line([(-0.8, -10.3), (-0.8 + sx * 1.3, -9.75)], 0.28), "#5e3a22")


def bonsai_leaves(seed):
    def fn(cv, face, ph):
        n = pnoise(cv.h, cv.w, 2.4, 1310 + seed, 3)
        k = {"top": 0.0, "bottom": 0.5}.get(face, 0.12 + cv.yy() * 0.35)
        cv.arr[:] = bands(np.clip(k + n * 0.5, 0, 0.999), ["#c8f07a", "#7ed04a", "#3e9a3a", "#1e6a34", "#0e4428"], 0.35)
        y, x = cv.grid()
        if face not in ("top", "bottom"):                                   # a ragged underside
            cut = (hash_noise(1, cv.w, 1320 + seed)[0] * 5).astype(int)
            cv.arr[(cv.h - 1 - y) < cut[x.astype(int)], 3] = 0
        return None
    return w3_anim_box(fn)


def fireflies(S):
    rng = np.random.default_rng(1331)
    for k in range(7):
        x, y, p = rng.uniform(-5.4, 5.4), rng.uniform(-18.5, -11), rng.random()
        t = (S.ph + p) % 1
        on = max(0.0, math.sin(t * math.tau)) ** 1.5
        cx, cy = x + 0.8 * math.sin((S.ph + p) * math.tau), y + 0.5 * math.cos((S.ph + p) * math.tau)
        if on > 0.15:
            S.fill(S.disc(cx, cy, 0.17 + 0.2 * on), "#f0ff8a", on)


def stone_lantern(cv, face, ph):
    cv.arr[:] = bands(np.clip(0.2 + cv.yy() * 0.6, 0, 0.999), ["#d0d4dc", "#a0a6b2", "#6a707e"], 0.3)
    if face in ("top", "bottom"):
        return None
    w = (np.abs(cv.xx() - 0.5) < 0.28) & (np.abs(cv.yy() - 0.5) < 0.28)
    put(cv, w, "#ffd86a")
    return w * (0.7 + 0.3 * math.cos(ph * math.tau * 2))


def bonsai():
    stone = w3_box(["#d0d4dc", "#a0a6b2", "#6a707e"], "#3a3e4a")
    pads = [("a", (0.2, -17, 0), [((-2, -18, -2), (5, 2, 4), 0.15), ((-1, -19, -1), (3, 1, 2), 0.2)], 0.0),
            ("b", (-3, -15, 0), [((-6, -16, -2), (4, 2, 4), 0.1), ((-5, -17, -1), (3, 1, 2), 0.1)], 0.35),
            ("c", (3.4, -13.4, 0), [((2, -15, -2), (4, 2, 4), 0.05), ((3, -16, -1), (2, 1, 2), 0.1)], 0.65)]
    out = [Bone("tray", "head", cubes=[Cube((-5, -10.2, -3), (10, 2, 6), w3_anim_box(bonsai_tray, "#0a2248"), inflate=0.05),
                                       Cube((-4, -10.5, -2), (8, 1, 4), bonsai_moss, inflate=0.25),
                                       Cube((2.6, -11.5, -1.8), (1, 1, 1), stone), Cube((2.6, -12.4, -1.8), (1, 1, 1), w3_anim_box(stone_lantern), inflate=0.1),
                                       Cube((2.1, -13.1, -2.3), (2, 1, 2), stone, inflate=-0.22)]
                + w5_cut((-4, -17, 0), (8, 8), 1.2, bonsai_trunk, "#4a2c1a", layers=7))]
    for k, (n, piv, boxes, p) in enumerate(pads):
        out.append(Bone(f"pad_{n}", "head", piv, cubes=[Cube(o, s, bonsai_leaves(k * 3 + j), inflate=i) for j, (o, s, i) in enumerate(boxes)],
                        anim={"type": "sway", "amp": 2.5, "speed": 0.5, "phase": p}))
    out += [Bone(f"flies{k}", "head", (0, -14, 0), (0, 45 + 90 * k, 0), cubes=[Cube((-6, -19, 0), (12, 9, 0), w5_face(-6, -19, fireflies))]) for k in range(2)]
    return out


w3_head_item("bonsai_hat", "Bonsai", "HAT", "A little old pine in a blue glazed tray, a stone lantern lit beneath it and fireflies drifting through its branches.",
             bonsai(), view=dict(HEAD_VIEW, yaw=24, pitch=10), frametime=3)


# ---- Carousel: a fairground ride turning on your head, four horses rising and falling

def tent_fn(cv, face, ph):
    y, x = cv.units()
    w, h = cv.w / cv.s, cv.h / cv.s
    if face in ("top", "bottom"):
        a = np.arctan2(y - h / 2, x - w / 2)
        k = (np.floor((a / math.tau + 0.5) * 16 + 0.5) % 2) == 0
    else:
        k = (np.floor(x / w * 4 + 0.5) % 2) == 0
    cv.arr[:] = np.where(k[..., None], hexc("#ff4a6e"), hexc("#fff4e4"))
    cv.arr[..., :3] *= {"top": 1.0, "bottom": 0.62}.get(face, 0.9)
    return None


def bulbs_fn(cv, face, ph):
    y, x = cv.units()
    cv.arr[:] = bands(np.clip(0.2 + cv.yy() * 0.6, 0, 0.999), ["#fff0a0", "#ffcc3a", "#c8861a"], 0.3)
    if face in ("top", "bottom"):
        return None
    m = np.hypot((x % 1) - 0.5, y - 0.5) < 0.3
    on = ((np.floor(x) + int(ph * 8)) % 2) == 0
    put(cv, m & on, "#ffffff")
    put(cv, m & ~on, "#ff7a4a")
    return m * np.where(on, 1.0, 0.25)


HORSE = [(-2.5, -1.6), (-2.0, -2.9), (-1.2, -3.3), (-0.9, -3.0), (-0.5, -1.7), (1.1, -1.6), (1.8, -1.9), (2.6, -1.0), (2.4, -0.4), (1.9, -1.1), (1.7, -0.2), (2.3, 0.6),
         (2.0, 1.4), (1.6, 1.3), (1.7, 0.7), (0.9, 0.1), (-0.5, 0.1), (-0.9, 0.5), (-1.7, 0.4), (-2.1, 1.1), (-2.5, 0.9), (-2.0, -0.1), (-1.2, -0.3), (-1.3, -1.4), (-1.9, -1.5), (-2.2, -1.2)]


def horse_art(col, cy):
    def art(S):
        S.fill((np.abs(S.X) < 0.17), "#ffd86a", 0.15)
        m = S.poly([(x, y + cy) for x, y in HORSE])
        S.shade(m, ["#ffffff", "#f0ecf4", "#c8c0d4"], 0.2 + (S.Y - cy + 2) * 0.2, line="#4a3a5e")
        mane = S.poly([(-1.5, cy - 3.4), (-0.6, cy - 3.0), (-0.1, cy - 1.6), (-0.8, cy - 1.5), (-1.2, cy - 2.6)])
        S.fill(mane, col)
        S.fill(S.poly([(1.6, cy - 1.9), (2.9, cy - 1.3), (2.6, cy + 0.2), (2.2, cy - 0.9)]), col)
        S.fill(S.poly([(-0.5, cy - 1.9), (0.8, cy - 1.8), (0.7, cy - 0.7), (-0.3, cy - 0.7)]), col)
        S.fill(S.poly([(-0.2, cy - 1.9), (0.5, cy - 1.8), (0.4, cy - 1.2), (-0.1, cy - 1.2)]), "#ffd86a", 0.2)
        S.fill(S.disc(-1.75, cy - 2.35, 0.2), "#2a1a3a")
    return art


def flag_art(S):
    S.fill((np.abs(S.X) < 0.16), "#ffd86a", 0.2)
    w = 0.25 * np.sin(S.X * 2 - S.ph * math.tau)
    S.fill((S.X > 0) & (S.X < 2.6) & (np.abs(S.Y + 20.9 + w) < 0.85 * (1 - S.X / 2.7)), "#3ab8ff")


def carousel():
    out = [Bone("ride", "head", (0, -9, 0), cubes=[
        Cube((-5, -9.7, -5), (10, 1, 10), w3_anim_box(bulbs_fn, "#7a4a0a")), Cube((-1, -15, -1), (2, 6, 2), w3_anim_box(tent_fn), inflate=-0.05),
        Cube((-5, -16, -5), (10, 1, 10), w3_anim_box(bulbs_fn, "#7a4a0a"), inflate=0.1), Cube((-5, -17, -5), (10, 1, 10), w3_anim_box(tent_fn), inflate=-0.2),
        Cube((-4, -18, -4), (8, 1, 8), w3_anim_box(tent_fn), inflate=-0.1), Cube((-3, -18.9, -3), (6, 1, 6), w3_anim_box(tent_fn), inflate=-0.2),
        Cube((-1, -19.6, -1), (2, 1, 2), w3_box(["#fff0a0", "#ffcc3a", "#c8861a"], "#7a4a0a"), inflate=-0.1),
        Cube((-1, -22, 0), (4, 3, 0), w5_face(-1, -22, flag_art))],
        anim={"type": "spin", "speed": 40})]
    for k, col in enumerate(("#ff4a8a", "#3ab8ff", "#ffa82a", "#8a5af0")):
        out.append(Bone(f"arm{k}", "head", (0, -9, 0), (0, 90 * k, 0), cubes=[], parent="ride"))
        out.append(Bone(f"horse{k}", "head", (0, -12, -3.6), cubes=w5_cut((-3, -15, -3.6), (6, 6), 0.7, horse_art(col, -11.4), "#a89ab8", layers=4),
                        anim={"type": "bob", "amp": 0.55, "speed": 1.1, "phase": k * 0.25}, parent=f"arm{k}"))
    return out


w3_head_item("carousel_hat", "Carousel", "HAT", "A fairground carousel turning on your head: four painted horses rising and falling under a striped, lit-up canopy.",
             carousel(), view=dict(HEAD_VIEW, yaw=20, pitch=10), frametime=3)


# ---- Dreamcatcher: a woven web in a wrapped hoop, dreams caught as drops of light, long feathers swaying

DC = (0.0, 3.6)


def dream_hoop(S):
    x, y = S.X - DC[0], S.Y - DC[1]
    r, a = np.hypot(x, y), np.arctan2(y, x)
    ph = S.ph
    n, q = 10, math.tau / 10
    b = (a + math.pi / 2 + q / 2) % q - q / 2
    for k, (R, off) in enumerate(((4.3, 0), (3.35, 0.5), (2.5, 0), (1.75, 0.5), (1.1, 0))):  # each round of the web sags between its knots
        c = (a + math.pi / 2 + off * q + q / 2) % q - q / 2
        sag = R * (1 - 0.17 * np.cos(c / q * math.pi) ** 2) if k else 0
        if k:
            S.fill(np.abs(r - sag) < 0.1, "#efe4ff", 0.35)
    S.fill((np.abs(np.sin(b)) * r < 0.08) & (r > 1.0) & (r < 4.4), "#cbb8f0", 0.25)
    hoop = np.abs(r - 4.5) < 0.42
    wrap = ((a / math.tau * 30 + r * 0.8) % 1) < 0.5
    S.shade(hoop, ["#c89aff", "#9a62e0", "#6a38b0", "#42207a"], 0.2 + 0.3 * wrap + (r - 4.1) * 0.35, line="#2a1250")
    for k in range(5):
        S.fill(hoop & (np.abs((a - math.tau * k / 5 - 0.4 + math.pi) % math.tau - math.pi) < 0.07), "#ffd86a", 0.2)
    for k, (R, j) in enumerate(((3.0, 1), (2.2, 4), (3.1, 6), (1.6, 8), (2.4, 9), (3.1, 3))):                             # caught dreams
        t = 0.5 + 0.5 * math.cos((ph + k / 6) * math.tau)
        aa = j * q
        d = np.hypot(x - R * math.cos(aa), y - R * math.sin(aa))
        S.fill(d < 0.24 + 0.16 * t, "#ffffff" if t > 0.66 else "#8ae4ff", 0.5 + 0.5 * t)
    star = S.poly(w5_star(DC[0], DC[1], 1.05, inner=0.42, n=4))
    S.shade(star, ["#ffffff", "#a8f0ff", "#4ac0ff"], r * 0.8, glow=0.95)


def dream_feather(x0, y0, L, cols, seed):
    def art(S):
        t = (S.Y - y0 - 1.2) / L
        x = S.X - x0 - 0.35 * np.sin(np.clip(t, 0, 1) * 3 + seed)
        S.fill((np.abs(S.X - x0) < 0.12) & (S.Y < y0 + 1.6), "#cbb8f0")
        for k, c in enumerate(("#5ad0ff", "#ffd86a")):
            S.fill(S.disc(x0, y0 + 0.35 + 0.62 * k, 0.36), c, 0.45)
        half = 1.15 * np.sin(np.clip(t, 0, 1) ** 0.7 * math.pi) ** 0.62
        slit = ((S.Y * 1.3 + np.abs(x) * 1.6 + seed) % 2.6) < 0.22                                                       # the vane parts here and there
        m = (t > 0) & (t < 1) & (np.abs(x) < half) & ~(slit & (np.abs(x) > 0.35))
        g = np.exp(-(((t - S.ph + seed * 0.3) % 1.0) - 0.5) ** 2 / 0.008)
        barb = 0.1 * (((S.Y * 2.2 - np.abs(x) * 2) % 1) < 0.5)
        S.shade(m, cols, np.clip(0.12 + t * 0.75 + barb - g * 0.18, 0, 0.999), line=cols[-1], glow=0.05 + 0.4 * g)
        S.fill(m & (np.abs(x) < 0.12), "#ffffff", 0.15)
    return art


def dreamcatcher():
    cubes = w5_cut((-5, -1, 3.4), (10, 10), 0.8, dream_hoop, "#42207a", layers=5)
    out = [Bone("dream", "body", (0, -1, 3.4), cubes=cubes, anim={"type": "sway", "amp": 2, "speed": 0.45})]
    for k, (x, y, L, cols) in enumerate(((-3.2, 6.9, 6.0, ["#fff8ff", "#e0c8ff", "#a87af0", "#5a2ab0"]), (0, 8.0, 8.2, ["#ffffff", "#c8f4ff", "#5ac8f8", "#1a6ab8"]),
                                         (3.2, 6.9, 6.0, ["#fff8ff", "#ffd0ec", "#ff8ac8", "#a82a7a"]))):
        out.append(Bone(f"plume{k}", "body", (x, y, 3.4), (0, 0, (1 - k) * 7), cubes=w5_cut((round(x) - 2, round(y), 3.4), (4, 10), 0.3, dream_feather(x, y, L, cols, k), cols[2], layers=3),
                        anim={"type": "sway", "amp": 5, "speed": 0.55, "phase": k * 0.3}, parent="dream"))
    return out


w3_back_item("dreamcatcher", "Dreamcatcher", "A violet hoop with a starlit web on your back, good dreams caught in it as drops of light and long feathers swaying below.",
             dreamcatcher(), frametime=2.5)


# ---- Hedgehog: a ball of quills with a cream face, a strawberry stuck on its back

HOG_D, HOG_M, HOG_L, HOG_F = "#4a3626", "#7a5a3e", "#d8b88c", "#f0d8b4"
HOG = (PERCH[0], PERCH[1], PERCH[2])


def hog_quills(n):
    """One row of quills: dark at the root, pale at the tip."""
    def p(face, cv):
        cv.hand = True
        cv.arr[:] = 0
        if face not in ("north", "south"):
            return
        y, x = cv.units()
        a, d = np.arctan2(x - 2.5, 4.0 - y), np.hypot(x - 2.5, 4.0 - y)
        k = a / math.tau * 26 + 0.5 * (n % 2)
        spike = 1 - np.abs((k % 1) - 0.5) * 2
        R = 2.1 + 0.25 * ((np.floor(k) * 7) % 3)
        q = np.clip((d - R) / 1.55, 0, 1)
        m = (d < R) | ((spike > q) & (d < R + 1.55))
        v = np.where(d < R, 0.72 - 0.25 * spike, 0.5 - q * 0.5)
        cv.arr[m] = bands(np.clip(v, 0, 0.999), ["#f4e0bc", "#c8a476", "#7e5c3e", "#4a3424", "#33231a"], 0.2)[m]
        cv.arr[m, 3] = 1
    return p


def hog_body(face, A):
    if face in ("top", "east", "west", "south"):
        A.tput((A.x * 2 + A.y * 3) % 4 == 0, HOG_L, amt=0.8)
        A.tput((A.x + A.y * 2) % 5 == 0, HOG_D, amt=0.7)
    if face in ("east", "west", "bottom"):
        A.tput(A.y >= A.h - 1, HOG_F)


def hog_head(face, A):
    if face == "top":
        A.tput(A.y < 2, HOG_M)
    elif face in ("east", "west"):
        c = (lambda x: x) if face == "east" else A.mx
        A.dot([(c(2), 1)], "#14100e")
        A.dot([(c(3), 0)], "#ffffff")
        A.tpix([(c(1), 2)], "#ffb0a0")


def hog_berry(face, A):
    A.tput((A.x + A.y) % 2 == 0, "#ff6a6a")
    k = int(A.cv.phase * 8) % 4
    A.dot([(k % 2, k // 2)], "#ffd0c0")
    if face == "top":
        A.tput(np.ones((A.h, A.w), bool), "#4ab83a")


def hedgehog():
    a = HOG
    cubes = [PC(a, (-1.5, -3.25, -1.5 + 1.1 * k), (3, 3, 1), mcp(HOG_M, hog_body)) for k in range(4)]     # quills stand in the gaps
    cubes += [
             PC(a, (-1.25, -0.9, -1.25), (1, 1, 1), mcp(HOG_F), inflate=-0.15), PC(a, (0.25, -0.9, -1.25), (1, 1, 1), mcp(HOG_F), inflate=-0.15),
             PC(a, (-1.25, -0.9, 1.25), (1, 1, 1), mcp(HOG_F), inflate=-0.15), PC(a, (0.25, -0.9, 1.25), (1, 1, 1), mcp(HOG_F), inflate=-0.15),
             PC(a, (-0.5, -5.0, 0.7), (1, 1, 1), mcp("#f0303e", hog_berry), inflate=-0.08)]
    for k, z in enumerate((-0.45, 0.65, 1.75, 2.85)):
        cubes.append(PC(a, (-2.5, -4.6 + 0.12 * abs(k - 1), z), (5, 4, 0), hog_quills(k)))
    body = pet_body("hedgehog", a, cubes)
    head = Bone("head", "root", P(a, 0, -1.8, -1.5), cubes=[
        PC(a, (-1, -2.6, -3.0), (2, 2, 2), mcp(HOG_F, hog_head)), PC(a, (-0.5, -1.7, -3.9), (1, 1, 1), mcp(HOG_F), inflate=-0.05),
        PC(a, (-0.5, -2.0, -4.35), (1, 1, 1), mcp("#1c1412"), inflate=-0.26),
        PC(a, (-1.4, -3.1, -1.9), (1, 1, 1), mcp(HOG_L), inflate=-0.2), PC(a, (0.4, -3.1, -1.9), (1, 1, 1), mcp(HOG_L), inflate=-0.2)],
        anim={"type": "pet_head", "amp": 9}, parent="hedgehog")
    lids = side_lids("lids", "head", a, -1.02, 1.02, -2.6, -2.4, mc_lid(HOG_F, top=HOG_F))
    return [body, head, lids]


w3_pet("hedgehog", "Hedgehog", "A round little hedgehog snuffling about on your shoulder, a strawberry stuck on its quills.", hedgehog(), "#ffb0a0")


# ---- Dragon Circle: four dragons chasing each other's tails round a flaming pearl

def aura_dragon_fn(cv, X, Z):
    r, a = np.hypot(X, Z), np.arctan2(Z, X)
    ph, q = cv.phase, math.tau / 4
    T = ph * math.tau
    C = np.ones(r.shape + (3,), np.float32) * hexc("#ff7a2a")[:3]
    A = np.exp(-((r - 0.7) / 0.3) ** 2) * 0.24

    def put_(m, c, al=1.0):
        C[m] = hexc(c)[:3]
        A[m] = al
    for R in (0.975, 0.425):                                                # two gold rings, a key pattern between beads
        put_(np.abs(r - R) < 0.013, "#ffcc4a", 0.95)
    put_((np.abs(r - 0.945) < 0.011) & (np.cos(a * 40) > 0.1), "#ff9a2a", 0.8)
    b = (a + ph * q) % q                                                    # clouds curling the other way
    for k, off in enumerate((0.35, 1.13)):
        d = (b - off + q / 2) % q - q / 2
        u, v = d * 0.33, r - 0.33
        cl = np.zeros(r.shape, bool)
        for cu, cv_, cr in ((-0.05, 0, 0.036), (0, 0.014, 0.046), (0.055, 0, 0.034)):
            cl |= np.abs(np.hypot(u - cu, v - cv_) - cr) < 0.0095
        put_(cl & (v > -0.02), "#ffd8a0", 0.8)
    s = (a - ph * q) % q                                                    # along the dragon: its tail at 0, its head near 1.4
    wav = 0.045 * np.sin(s * 8.5 - T)
    o = r - 0.69 - wav * np.clip(1.5 - s, 0, 1)
    L = 1.2
    t = s / L
    w = 0.08 * np.clip(t * 2.2, 0, 1) ** 0.75 * (1 - 0.22 * np.clip(t - 0.75, 0, 1) * 4)
    body = (np.abs(o) < w) & (t > 0) & (t < 1.0)
    fr = (s * 24) % 1
    mane = (o > 0) & (o < w + 0.05 * fr * np.clip(t * 2, 0, 1)) & (t > 0.08) & (t < 1)
    put_(mane, "#ffb42a")
    put_(body, "#e02a1e")
    put_(body & (((s * 24 + np.abs(o) * 12) % 1) < 0.3), "#9a1216")
    put_(body & (o < -w * 0.42), "#ffd87a")
    put_(body & (o < -w * 0.42) & (((s * 30) % 1) < 0.25), "#d8862a")
    for at in (0.36, 0.74):                                                 # legs with three claws
        lu, lo = (s - at * L) * 0.69, -o - 0.045
        leg = (np.abs(lu - lo * 0.7) < 0.022) & (lo > 0) & (lo < 0.085)
        put_(leg, "#c0201a")
        for c in (-0.03, 0.0, 0.03):
            put_((np.abs(lu - 0.06 - c - (lo - 0.085) * 0.5) < 0.008) & (lo > 0.075) & (lo < 0.122), "#fff0c0")
    tail = (t < 0.15) & (np.abs(o) < 0.055 * np.clip(t / 0.11, 0, 1) * (0.45 + 0.55 * ((s * 26) % 1)))
    put_(tail, "#ffb42a")
    hu, ho = (s - L) * 0.69, o                                              # the head, in units ahead of the neck
    for sg, y0 in ((1, 0.045), (1, 0.02)):                                  # horns swept back
        put_((np.abs(ho - y0 - 0.02 - np.clip(-hu, 0, 1) * 0.55) < 0.0095) & (hu < 0.03) & (hu > -0.11), "#fff0c0")
    head = ((hu - 0.03) / 0.075) ** 2 + (ho / 0.068) ** 2 < 1
    snout = (hu > 0.05) & (hu < 0.165) & (ho < 0.036 + 0.014 * (hu > 0.14)) & (ho > -0.006)
    jaw = (hu > 0.03) & (hu < 0.135) & (np.abs(ho + 0.042 + (hu - 0.03) * 0.16) < 0.013)
    put_(head | snout | jaw, "#e8341e")
    put_(jaw | (head & (ho < -0.035)), "#ffd87a")
    put_((hu > 0.07) & (hu < 0.15) & (np.abs(ho + 0.013) < 0.008) & (((hu * 60) % 1) < 0.5), "#ffffff")
    put_(np.hypot(hu - 0.05, ho - 0.022) < 0.0175, "#fff48a")
    put_(np.hypot(hu - 0.055, ho - 0.022) < 0.0075, "#2a0a04")
    put_((np.abs(ho - 0.05 - 0.02 * np.sin(hu * 40 - T)) < 0.006) & (hu > 0.12) & (hu < 0.25), "#ffd87a")
    pearl = r * (1 + 0.16 * np.cos(a * 4 - T + r * 9)) < 0.2                # the pearl in its flames
    put_(pearl, "#ff7a1a")
    put_(r * (1 + 0.14 * np.cos(a * 4 - T + r * 9 + 0.6)) < 0.155, "#ffcc3a")
    put_(r < 0.1, "#fff6d0")
    put_((r < 0.1) & (np.cos(a * 4 + r * 30 - T) > 0.75), "#ffc86a")
    cv.arr[..., :3] = C
    cv.arr[..., 3] = np.round(np.clip(A * (r < 1), 0, 1) * 16) / 16
    em_rgb(cv, C, cv.arr[..., 3])


w3_aura("dragon_circle", "Dragon Circle", "Four red-gold dragons chase each other's tails round a flaming pearl at your feet.",
        aura_dragon_fn, {"type": "aura", "pattern": "orbit", "particle": "soft", "colors": ["#FFCC4A", "#FF5A2A"], "rate": 4,
                         "size": 0.35, "life": 1.2, "sizeEnd": 0.05, "gravity": -0.12}, spin=0, frames=20, frametime=2)


# ---- Paintbrush: an artist's brush loaded with every colour at once, a palette for its guard

PAINTS = ["#ff3a4e", "#ff9a1e", "#ffe03a", "#3ad86a", "#2aa8ff", "#8a5aff", "#ff5ac8"]


def brush_blade(S):
    x, y, T = S.X - 8, S.Y, S.ph * math.tau
    fer = (np.abs(x) < 1.0 + 0.32 * np.clip((y - 5) / 3, 0, 1)) & (y < 8.6)
    q = (y - 8.2) / 10.6
    bend = 0.55 * np.clip(q, 0, 1) ** 2
    half = np.where(q < 0.35, 1.25 + 0.75 * np.sin(np.clip(q / 0.35, 0, 1) * math.pi / 2), 2.0 * np.clip(1 - (q - 0.35) / 0.65, 0, 1) ** 0.72)
    hair = (np.abs(x - bend) < half) & (q > 0) & (q < 1)
    strand = 0.16 * (((x - bend) / np.maximum(half, 0.2) * 5) % 1 < 0.35)
    S.shade(hair, ["#fff2d8", "#e8c898", "#b88a56", "#7a5430"], 0.25 + strand + np.abs(x) * 0.1, line="#4a2e16")
    edge = 0.3 + 0.045 * np.sin(x * 3.1 + 0.6) + 0.03 * np.sin(x * 6.3 - T)                                              # wet paint over the hair
    wet = hair & (q > edge)
    f = ((q - S.ph + 0.12 * np.sin(x * 1.7 + q * 7)) % 1.0) * 7
    col = np.array([hexc(c)[:3] for c in PAINTS])[np.floor(f).astype(int) % 7]
    S.fill(wet, PAINTS[0], 0.35)
    sh = np.where(((x - bend) < -half * 0.45), 1.12, np.where((x - bend) > half * 0.5, 0.78, 1.0))
    S.cv.arr[wet, :3] = np.clip(col * sh[..., None], 0, 1)[wet]
    S.cv.arr[wet & ~w5_inner(hair), :3] *= 0.5
    em_rgb(S.cv, S.cv.arr, (w5_inner(hair) & wet).astype(np.float32) * 0.4)
    S.fill(wet & w5_inner(hair) & (np.abs(x - bend + half * 0.5) < 0.14) & (q < 0.8), "#ffffff", 0.7)
    for k, (dx, p) in enumerate(((-1.5, 0.0), (1.55, 0.45), (0.3, 0.7))):                                                 # drips
        t = (S.ph + p) % 1
        y0, y1 = 11.4, 11.4 - 3.4 * t
        S.fill((np.abs(x - dx) < 0.2) & (y < y0) & (y > y1) | (np.hypot(x - dx, y - y1) < 0.33), PAINTS[(k * 2 + 4) % 7], 0.35)
    S.shade(fer, ["#fffbe0", "#ffe07a", "#d89a2a", "#8a5a14"], 0.2 + np.abs(x + 0.45) * 0.42, line="#5a3608", glow=0.05)
    S.fill(fer & w5_inner(fer) & ((np.abs(y - 6.3) < 0.16) | (np.abs(y - 7.8) < 0.16)), "#8a5a14")


def brush_palette(S):
    x, y = S.X - 8, S.Y - 5.7
    r = np.hypot(x / 5.6, y / 2.7)
    m = (r < 1) & ~(np.hypot(x - 1.2, y + 2.9) < 0.95) & ~(np.hypot((x - 3.6) / 0.95, (y + 0.4) / 0.7) < 1)
    n = pnoise(S.cv.h, S.cv.w, 3, 1351, 3, aspect=3)
    S.shade(m, ["#f0c890", "#d09a5a", "#a06e38", "#6e4620"], 0.15 + n * 0.45 + r * 0.15, line="#3e2410")
    for k, (px, py) in enumerate(((-4.2, 0.2), (-3.0, 1.3), (-2.9, -1.0), (2.2, 1.55), (3.7, 1.15))):
        b = np.hypot(x - px, (y - py) * 1.15) < 0.66 + 0.07 * math.sin(S.ph * math.tau + k)
        S.fill(b & m, PAINTS[(k * 3) % 7], 0.4)
        S.fill(b & m & S.disc(8 + px - 0.22, 5.7 + py + 0.22, 0.2), "#ffffff", 0.8)


def brush_grip(face, cv):
    cv.hand = True
    y, x = cv.units()
    cv.arr[:] = bands(np.clip(0.2 + x * 0.5, 0, 0.999), ["#7ae0ff", "#2a9af0", "#1a5ac0", "#12367e"], 0.3)
    cv.arr[(y % 3) < 0.5] = hexc("#ffd86a")
    w5_edges(cv, "#0c1e4a")


w5_sword("paintbrush", "Paintbrush", "An artist's brush loaded with every colour at once, wet paint running up it and dripping onto the palette below.",
         rainbow_style, brush_blade, brush_palette, ["#7ae0ff", "#2a9af0", "#12367e"], "#ffd86a", "#7a5430", "#6e4620",
         span=(4, 8), guard_t=1.0, guard_cols=("#ffe07a", "#d89a2a", "#8a5a14"),
         solid=[Cube((7.5, -2, 7.5), (1, 7, 1), brush_grip, inflate=0.16), Cube((7.5, -2.6, 7.5), (1, 1, 1), w3_box(["#ffe07a", "#d89a2a", "#8a5a14"], "#5a3608"), inflate=0.02)])
