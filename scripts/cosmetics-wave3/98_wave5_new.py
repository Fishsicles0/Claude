# ---------------------------------------------------------------------------------------------- wave 5: new items (3.9)
# Hats, masks, back items, pets, auras, item skins and emotes nobody had yet. Cut shapes (w5_cut) come from
# 97_wave5_items.py; pets are drawn like the others (mcp painters, two texels to a unit).


def w5_edges(cv, col, a=1.0):
    y, x = cv.grid()
    e = (y == 0) | (x == 0) | (y == cv.h - 1) | (x == cv.w - 1)
    cv.arr[e, :3] = hexc(col)[:3]
    cv.arr[e, 3] = a
    return e


# ======================================== hats

# ---- Rubber Duck: afloat on a little pool on your head, bobbing on its ripples

DUCK = ["#fff08a", "#ffdc3a", "#f8bc1a", "#d8920e", "#a8680a"]


def duck_box(extra=None):
    def fn(cv, face, ph):
        t, u = cv.yy(), cv.xx()
        k = {"top": 0.08, "bottom": 0.8}.get(face, 0.2 + t * 0.55)
        cv.arr[:] = bands(np.clip(k + 0.12 * np.abs(u - 0.5), 0, 0.999), DUCK, 0.3)
        if extra:
            extra(cv, face, ph)
    return w3_anim_box(fn, "#a8680a")


def duck_face(cv, face, ph):
    y, x = cv.units()
    if face in ("east", "west"):
        f = (4 - x) if face == "west" else x                            # units back from the face's front edge
        shut = 0.44 < ph < 0.5
        put(cv, (np.abs(f - 1.2) < 0.5) & (np.abs(y - 1.4) < (0.12 if shut else 0.6)), "#1a1210")
        if not shut:
            put(cv, (np.abs(f - 1.0) < 0.2) & (np.abs(y - 1.15) < 0.2), "#ffffff")


def duck_wing(cv, face, ph):
    y, x = cv.units()
    if face in ("east", "west"):
        put(cv, (np.abs(np.sin(x * 2.2)) < 0.16) & (y > 0.8), "#d8920e")


def duck_pool(face, cv):
    cv.hand = True
    cv.arr[:] = 0
    if face not in ("top", "bottom"):
        return
    X, Z = cv.xx() * 12 - 6, cv.yy() * 12 - 6
    r, a = np.hypot(X, Z), np.arctan2(Z, X)
    R = 5.6 + 0.18 * np.sin(a * 5 + cv.phase * math.tau)
    m = r < R
    w = np.cos((r * 0.55 - cv.phase * 2) * math.tau)
    cv.arr[m] = bands(np.clip(0.5 - w * 0.22 + r * 0.04, 0, 0.999), ["#c8f8ff", "#6adcf4", "#2ab0e0", "#1a86c0"], 0.3)[m]
    cv.arr[m, 3] = 0.85
    rim = m & (r > R - 0.35)
    cv.arr[rim] = hexc("#e8ffff")
    em_rgb(cv, cv.arr, (m * 0.1 + (m & (w > 0.93)) * 0.5).astype(np.float32))


def rubber_duck():
    beak = w3_box(["#ffb04a", "#ff8a1a", "#c85a0a"], "#8a3a06")
    pool = Bone("pool", "head", (0, -8.7, 0), cubes=[Cube((-6, -8.7, -6), (12, 0, 12), duck_pool)])
    duck = Bone("duck", "head", (0, -9, 0), cubes=[
        Cube((-3, -12.2, -3.2), (6, 4, 7), duck_box()), Cube((-2, -13, 2.4), (4, 2, 2), duck_box()),
        Cube((-2, -15.8, -4.2), (4, 4, 4), duck_box(duck_face), inflate=0.2),
        Cube((-1.5, -13.9, -6.1), (3, 1, 2), beak)],
        anim={"type": "bob", "amp": 0.35, "speed": 0.8})
    wing = Bone("duck_wing_r", "head", (-3, -11.5, 0), (0, 0, 8), cubes=[Cube((-4, -12, -1.6), (1, 3, 5), duck_box(duck_wing))],
                anim={"type": "sway", "amp": 5, "speed": 0.8}, parent="duck")
    return [pool, duck, wing, mirrored_bone(wing, "duck_wing_l")]


w3_head_item("rubber_duck_hat", "Rubber Duck", "HAT",
             "A rubber duck afloat on a little pool on top of your head, bobbing on the ripples.", rubber_duck(), frametime=2)


# ---- Ram Horns: heavy curled horns round your ears, gold bands on them, runes smouldering along the curl

def ram_spiral():
    pts = []
    for k in range(46):
        q = k / 45
        a = math.radians(-78 - 470 * q)
        r = 3.75 * (1 - q) ** 0.72 + 0.7
        pts.append((r * math.cos(a) * 1.05, r * math.sin(a)))
    return pts


RAM = ram_spiral()


def ram_art(S):
    d = np.full(S.X.shape, 1e9, np.float32)
    al, side = np.zeros_like(d), np.zeros_like(d)
    for k, ((x0, y0), (x1, y1)) in enumerate(zip(RAM, RAM[1:])):
        L = math.hypot(x1 - x0, y1 - y0)
        q = np.clip(((S.X - x0) * (x1 - x0) + (S.Y + 3.9 - y0) * (y1 - y0)) / (L * L), 0, 1)
        dx, dy = S.X - (x0 + q * (x1 - x0)), S.Y + 3.9 - (y0 + q * (y1 - y0))
        w = 1.55 * (1 - (k + q) / 45) ** 0.6 + 0.12
        e = np.hypot(dx, dy) / w
        n = e < d
        d = np.where(n, e, d)
        al = np.where(n, (k + q) / 45, al)
        side = np.where(n, (dx * (y1 - y0) - dy * (x1 - x0)) / L / w, side)
    m = d < 1
    ridge = np.abs(((al * 17 + 0.12 * side * side) % 1) - 0.5) * 2
    S.shade(m, ["#f0e2c4", "#d0b48a", "#a8845a", "#785638", "#4c3322"], 0.3 + (1 - ridge) * 0.35 + (0.5 - side * 0.5) * 0.3, line="#24160e")
    for at in (0.1, 0.3):
        S.shade(m & (np.abs(al - at) < 0.026), ["#fff4b0", "#ffcc3a", "#b87a14"], 0.5 - side * 0.45, line=None, glow=0.1)
    run = np.clip(np.cos((al * 1.5 - S.ph) * math.tau), 0, 1)
    glyph = m & (np.abs(side) < 0.24) & (np.abs(((al * 17) % 1) - 0.5) < 0.17) & (al > 0.36) & (al < 0.82)
    S.fill(glyph, "#ff7a1a")
    S.cv.arr[glyph, :3] = mix(hexc("#7a2a10")[:3], hexc("#ffb040")[:3], run[glyph][:, None])
    em_rgb(S.cv, S.cv.arr, np.where(glyph, run, 0).astype(np.float32))


def ram_horns():
    # drawn in x, y and turned to lie along the side of the head (x -> forward/back)
    side = Bone("ram_r", "head", (-5.6, -5, 0.4), (0, 90, 0),
                cubes=[Cube((c.origin[0] - 5.6, c.origin[1], c.origin[2] + 0.4), c.size, c.paint)
                       for c in w5_cut((-7, -11, 0), (14, 12), 2.0, ram_art, "#5a3e28", layers=9)])
    return [side, mirrored_bone(side, "ram_l")]


w3_head_item("ram_horns", "Ram Horns", "HAT",
             "Heavy horns curling back round your ears, banded in gold, embers smouldering in the runes along them.",
             ram_horns(), view=dict(HEAD_VIEW, yaw=38, pitch=12), frametime=2)


# ---- Campfire: a stone ring, two crossed logs and a proper fire on your head, a marshmallow toasting over it

def log_box(face, cv):
    cv.hand = True
    y, x = cv.units()
    if cv.w == cv.h:                                                      # the sawn ends
        r = np.hypot(x - cv.w / cv.s / 2, y - cv.h / cv.s / 2)
        cv.arr[:] = bands(np.clip((r * 2.2) % 1 * 0.6 + 0.1, 0, 0.999), ["#e8c088", "#c8965a", "#9a6a3a"], 0.3)
    else:
        n = pnoise(cv.h, cv.w, 3, 911, 3, aspect=4 if cv.w > cv.h else 0.3)
        cv.arr[:] = bands(np.clip(n * 1.1 - 0.05, 0, 0.999), ["#8a5a34", "#6a4226", "#4a2c1a", "#301a10"], 0.3)
    cv.arr[..., 3] = 1
    w5_edges(cv, "#22120a")


def fire_art(seed):
    def art(S):
        T = S.ph * math.tau
        y = (-8.8 - S.Y) / 8.6                                            # 0 at the logs, 1 at the top
        m = np.zeros(S.X.shape, bool)
        core = np.zeros(S.X.shape, np.float32)
        for k, (cx, w, h) in enumerate(((0.0, 2.5, 1.0), (-1.7, 1.5, 0.66), (1.8, 1.4, 0.74))):
            top = h * (0.86 + 0.12 * math.sin(T * 2 + k * 2.1 + seed))
            q = np.clip(y / top, 0, 1)
            wob = 0.55 * q * np.sin(y * 7 - T * 2 + k * 1.7 + seed)
            half = w * (1 - q) ** 0.8 * (0.72 + 0.6 * np.sin(np.clip(q * 1.4 + 0.25, 0, 1) * math.pi) * 0.5)
            e = 1 - np.abs(S.X - cx * (1 - 0.35 * q) - wob) / np.maximum(half, 1e-3)
            inn = (e > 0) & (y < top) & (y > -0.05)
            m |= inn
            core = np.where(inn, np.maximum(core, e * (1 - q * 0.75)), core)
        S.shade(m, ["#fffbd8", "#ffe46a", "#ffb02a", "#ff6a12", "#d8340a"], np.clip(1 - core * 1.5, 0, 0.999), glow=0.95)
        for k in range(3):                                                # sparks let go at the top
            q = (S.ph + k / 3) % 1
            S.fill(S.disc(-1.8 + k * 1.7 + 0.5 * math.sin(T + k), -12.5 - q * 5.2, 0.24 * (1 - q) + 0.08), "#ffd84a", 1.0)
    return art


def mallow_box(cv, face, ph):
    toast = 0.5 + 0.5 * math.cos(ph * math.tau)
    k = {"top": 0.0, "bottom": 0.8}.get(face, 0.1 + cv.yy() * 0.7)
    cv.arr[:] = bands(np.clip(k * np.ones((cv.h, cv.w)), 0, 0.999), ["#fffaf0", "#f8e4c4", "#e0a866", "#b0682e"], 0.4)
    return np.full((cv.h, cv.w), 0.08 + 0.12 * toast, np.float32) if face == "bottom" else None


def campfire():
    stone = w3_box(["#b0b4bc", "#868a94", "#5a5e68", "#3a3c46"], "#22242c")
    cubes = []
    for k in range(8):
        a = math.tau * (k + 0.5) / 8
        cubes.append(Cube((4.6 * math.cos(a) - 1, -9.9 + 0.2 * (k % 2), 4.6 * math.sin(a) - 1), (2, 1, 2), stone, inflate=0.1 * (k % 3)))
    base = Bone("stones", "head", cubes=cubes)
    logs = [Bone(f"log{k}", "head", (0, -9.6, 0), (0, y, r), cubes=[Cube((-3.5, -10.6 - 0.5 * k, -1), (7, 2, 2), log_box, inflate=-0.2)])
            for k, (y, r) in enumerate(((38, 6), (-52, -6)))]
    fire = [Bone(f"fire{k}", "head", (0, -9, 0), (0, 45 + 90 * k, 0),
                 cubes=[Cube((-4, -18, 0), (8, 9, 0), w5_face(-4, -18, fire_art(k * 1.3)))]) for k in range(2)]
    stick = Bone("stick", "head", (5.4, -9, 1), (0, 0, -24), cubes=[
        Cube((5, -15.5, 0.5), (1, 7, 1), log_box, inflate=-0.3), Cube((4.5, -17.4, 0), (2, 2, 2), w3_anim_box(mallow_box, "#b88a5a"), inflate=-0.1)],
        anim={"type": "sway", "amp": 3, "speed": 0.4})
    return [base] + logs + fire + [stick]


def w5_face(x0, y0, art):
    def p(face, cv):
        if face in ("north", "south"):
            art(W5Shape(cv, x0, y0, False))
    return p


w3_head_item("campfire_hat", "Campfire", "HAT",
             "A crackling campfire in a ring of stones on your head, with a marshmallow toasting over the flames.",
             campfire(), frametime=1.5)


# ---- Snow Globe: a glass dome with a snowy pine in it, flakes whirling round

def globe_glass(face, cv):
    cv.hand = True
    y, x = cv.units()
    w, h = cv.w / cv.s, cv.h / cv.s
    cv.arr[:] = hexc("#bfe8ff", 0.0)
    if face == "bottom":
        return
    cv.arr[..., 3] = 0.12
    if face != "top":
        g = (np.abs(x + y * 0.8 - 2.2) < 0.26) | (np.abs(x + y * 0.8 - 2.9) < 0.1)
        cv.arr[g] = hexc("#ffffff", 0.5)
    w5_edges(cv, "#e4f6ff", 0.75)


def globe_tree(S):
    m = np.zeros(S.X.shape, bool)
    S.fill((np.abs(S.X) < 0.4) & (S.Y > -11.6) & (S.Y < -10.4), "#6a4226")
    for k, (top, bot, w) in enumerate(((-13.6, -11.0, 2.9), (-15.0, -12.7, 2.3), (-16.2, -14.3, 1.6))):
        q = (S.Y - top) / (bot - top)
        t = (q > 0) & (q < 1) & (np.abs(S.X) < w * q)
        S.shade(t, ["#5ac87a", "#2e9a56", "#1a6e40", "#0e4a2c"], 0.25 + 0.5 * q + S.X * 0.12)
        S.fill(t & (q < 0.42 + 0.12 * np.sin(S.X * 7 + k)), "#f4fcff", 0.1)
        m |= t
    for k, (x, y, c) in enumerate(((-1.4, -11.7, "#ff4a5a"), (1.2, -11.9, "#ffd23a"), (-0.7, -13.3, "#4ac8ff"), (0.8, -13.6, "#ff7ad8"))):
        S.fill(S.disc(x, y, 0.3), c, 0.35 + 0.65 * (math.cos((S.ph * 2 + k / 4) * math.tau) > 0))
    S.fill(S.poly(w5_star(0, -16.1, 0.85)), "#ffe46a", 0.8)


def globe_snow(seed):
    def art(S):
        rng = np.random.default_rng(seed)
        for k in range(11):
            x0, y0, sp, r = rng.uniform(-2.7, 2.7), rng.random(), rng.integers(1, 3), rng.uniform(0.2, 0.32)
            q = (y0 + S.ph * sp) % 1
            S.fill(S.disc(x0 + 0.45 * math.sin((q + y0) * math.tau), -16.6 + q * 5.8, r), "#ffffff", 0.95)
    return art


def globe_snowbank(face, cv):
    cv.hand = True
    cv.arr[:] = bands(np.clip(0.1 + pnoise(cv.h, cv.w, 3, 77, 2) * 0.5, 0, 0.999), ["#ffffff", "#e4f2fc", "#bcd8ee"], 0.3)


def snow_globe():
    wood = w3_box(["#d84a4a", "#a82a34", "#7a1a28", "#4e0e1a"], "#30060e")
    gold = w3_box(["#fff0a0", "#ffcc3a", "#c08a1a"], "#6a4608")
    inner = [Bone(f"tree{k}", "head", (0, -11, 0), (0, 45 + 90 * k, 0), cubes=[Cube((-3, -17, 0), (6, 7, 0), w5_face(-3, -17, globe_tree))],
                  anim=None) for k in range(2)]
    snow = [Bone(f"snow{k}", "head", (0, -11, 0), (0, 60 * k, 0), cubes=[Cube((-3, -17, z), (6, 7, 0), w5_face(-3, -17, globe_snow(31 + k)))],
                 anim={"type": "spin", "speed": 25}) for k, z in enumerate((-1.3, 1.3))]
    return [Bone("globe", "head", cubes=[Cube((-4, -9.65, -4), (8, 1, 8), wood, inflate=0.25), Cube((-4, -10.8, -4), (8, 1, 8), gold, inflate=-0.05),
                                         Cube((-3, -11.7, -3), (6, 1, 6), globe_snowbank)])] + inner + snow + [
        Bone("glass", "head", cubes=[Cube((-4, -18, -4), (8, 7, 8), globe_glass, inflate=-0.1)])]


w3_head_item("snow_globe_hat", "Snow Globe", "HAT",
             "A snow globe on your head: a lit-up little pine under the glass and snow that never settles.",
             snow_globe(), frametime=3)


# ======================================== masks

# ---- Plague Doctor: a stitched leather beak, brass-rimmed lenses with something green moving behind them

LEATHER = ["#7a5c44", "#5c4230", "#432e22", "#2c1c16"]


def leather_fn(stitch=None):
    def p(face, cv):
        cv.hand = True
        y, x = cv.units()
        n = pnoise(cv.h, cv.w, 4, 313, 3)
        k = {"top": 0.1, "bottom": 0.75}.get(face, 0.22 + cv.yy() * 0.35)
        cv.arr[:] = bands(np.clip(k + (n - 0.5) * 0.7, 0, 0.999), LEATHER, 0.3)
        w5_edges(cv, "#1a100c")
        if stitch == "beak" and face in ("top", "bottom", "north"):
            c = np.abs(x - cv.w / cv.s / 2)
            put(cv, c < 0.09, "#1a100c")
            put(cv, (c < 0.38) & ((y % 0.75) < 0.22), "#e0c898")
    return p


def plague_plate(S):
    m = S.poly([(-4.0, -7.0), (4.0, -7.0), (4.8, -6.0), (4.7, -2.6), (3.2, -0.4), (1.6, 0.5), (-1.6, 0.5), (-3.2, -0.4), (-4.7, -2.6), (-4.8, -6.0)])
    n = pnoise(S.cv.h, S.cv.w, 5, 313, 3)
    S.shade(m, LEATHER, 0.2 + (S.Y + 7) * 0.05 + (n - 0.5) * 0.7, line="#1a100c")
    S.relief(m, 0.12, 0.2)
    S.fill(w5_inner(m) & (np.abs(S.Y + 6.3) < 0.1) & ((S.X % 0.75) < 0.42), "#e0c898")
    S.fill(w5_inner(m) & (np.abs(S.X) < 0.1) & (S.Y < -4.4), "#1a100c")
    for sx in (-1, 1):                                                    # breathing holes on the cheeks
        for k in range(3):
            S.fill(S.disc(sx * (2.7 + 0.35 * k), -1.5 - 0.62 * k, 0.17), "#120a08")


def plague_lens(S):
    for sx in (-1, 1):
        cx, cy = sx * 2.35, -4.1
        r = np.hypot(S.X - cx, S.Y - cy)
        a = np.arctan2(S.Y - cy, (S.X - cx) * sx)
        S.shade(r < 1.7, ["#fff0a8", "#e8b84a", "#a8761e", "#6a4610"], 0.3 + (S.Y - cy) * 0.16 + (S.X - cx) * 0.08, line="#33200a")
        S.fill((r > 1.2) & (r < 1.5) & (np.cos(a * 6) > 0.9), "#5a3a0c")
        sw = 0.5 + 0.5 * np.sin(a * 2 + r * 3.4 - S.ph * math.tau * 2 * 1)
        S.shade(r < 1.18, ["#eaffb0", "#9aff5a", "#3ac84a", "#0e6a34", "#04301c"], np.clip(0.15 + sw * 0.6 + r * 0.12, 0, 0.999),
                glow=np.clip(0.95 - sw * 0.5, 0, 1))
        S.fill(S.disc(cx - 0.42, cy - 0.45, 0.24), "#ffffff", 0.7)


def plague_doctor():
    beak = leather_fn("beak")
    strap = w3_box(["#4a3426", "#30201a", "#1c120e"], "#120a08")
    brass = w3_box(["#ffe08a", "#d8a23a", "#8a6014"], "#4a2e08")
    return [Bone("plague", "head", cubes=w5_cut((-5, -7, -4.8), (10, 8), 0.7, plague_plate, "#2c1c16", layers=5)
                 + w5_cut((-5, -7, -5.35), (10, 6), 0.6, plague_lens, "#8a6014", layers=4)
                 + [Cube((-4.65, -4.8, -4), (1, 1, 8), strap), Cube((3.65, -4.8, -4), (1, 1, 8), strap),
                    Cube((-4.5, -4.8, 3.7), (9, 1, 1), strap), Cube((3.9, -5.3, -1), (1, 2, 2), brass)]),
            Bone("beak1", "head", (0, -2.8, -5), (14, 0, 0), cubes=[Cube((-2, -4, -7.6), (4, 3, 3), beak)], parent="plague"),
            Bone("beak2", "head", (0, -2.6, -7.4), (10, 0, 0), cubes=[Cube((-1.5, -3.7, -10), (3, 2, 3), beak, inflate=0.05)], parent="beak1"),
            Bone("beak3", "head", (0, -2.6, -9.8), (12, 0, 0), cubes=[Cube((-1, -3.5, -12.4), (2, 1, 3), beak, inflate=0.12),
                                                                     Cube((-1, -3.5, -12.7), (2, 1, 1), brass, inflate=0.2)], parent="beak2")]


w3_head_item("plague_doctor", "Plague Doctor", "MASK",
             "A stitched leather plague mask with a long hooked beak, green miasma swirling behind its brass-rimmed lenses.",
             plague_doctor(), view=dict(HEAD_VIEW, yaw=34, pitch=8), frametime=2)


# ---- Soulfire Skull: a cracked bone skull, blue fire pouring up out of its eyes, its jaw chattering

BONE = ["#fbf6e6", "#e6dcc2", "#c4b594", "#8e7e62"]
SKULL = [(-4.7, -7.4), (-3.6, -8.8), (3.6, -8.8), (4.7, -7.4), (4.8, -4.0), (4.1, -2.6), (3.3, -2.2), (3.0, -0.9), (-3.0, -0.9), (-3.3, -2.2),
         (-4.1, -2.6), (-4.8, -4.0)]


def skull_art(S):
    m = S.poly(SKULL)
    S.shade(m, BONE, 0.12 + (S.Y + 8.8) * 0.055 + np.abs(S.X) * 0.05, line="#4a3e2e")
    S.fill(m & (seg_dist(S.X, S.Y, [(1.2, -8.8), (0.7, -7.8), (1.5, -7.2), (1.1, -6.3)]) < 0.11), "#4a3e2e")
    S.fill(m & (seg_dist(S.X, S.Y, [(0.7, -7.8), (-0.2, -7.4)]) < 0.09), "#4a3e2e")
    for sx in (-1, 1):
        x = (S.X - sx * 2.1) * sx
        e = S.poly([(sx * 0.75, -4.6), (sx * 1.2, -5.7), (sx * 3.5, -6.1), (sx * 3.8, -4.4), (sx * 2.9, -3.3), (sx * 1.3, -3.4)])
        S.fill(e, "#06101c")
        r = np.hypot(x, S.Y + 4.6)
        S.shade(e & (r < 1.15 + 0.12 * math.sin(S.ph * math.tau * 2 + sx)), ["#ffffff", "#a8f8ff", "#3ad0ff", "#1278d8"], r * 0.8, glow=1.0)
        S.fill(m & (np.abs(S.X - sx * 3.4) < 0.5) & (np.abs(S.Y + 2.7) < 0.16), "#8e7e62")
    S.fill(S.poly([(0, -3.6), (0.75, -2.3), (0.2, -2.45), (-0.2, -2.45), (-0.75, -2.3)]), "#1a1410")
    S.fill(m & (S.Y > -1.75) & (np.abs(((S.X + 0.5) % 1) - 0.5) < 0.1), "#5a4c3a")


def skull_jaw(S):
    m = S.poly([(-2.9, -0.9), (2.9, -0.9), (2.6, 0.6), (1.7, 1.2), (-1.7, 1.2), (-2.6, 0.6)])
    S.shade(m, BONE, 0.3 + (S.Y + 0.9) * 0.22, line="#4a3e2e")
    S.fill(m & (S.Y < -0.1) & (np.abs(((S.X + 0.5) % 1) - 0.5) < 0.1), "#5a4c3a")


def soul_flames(S):
    T = S.ph * math.tau
    for sx in (-1, 1):
        y = (-4.7 - S.Y) / (5.9 + 0.5 * math.sin(T * 2 + sx))
        q = np.clip(y, 0, 1)
        c = sx * (2.3 + 0.7 * q) + 0.45 * q * np.sin(y * 6 - T * 2 + sx)
        half = 1.45 * (1 - q) ** 0.62 * (0.8 + 0.28 * np.sin(y * 9 - T * 2 + sx * 0.7))
        e = 1 - np.abs(S.X - c) / np.maximum(half, 1e-3)
        m = (e > 0) & (y > 0) & (y < 1)
        S.shade(m, ["#ffffff", "#a8f8ff", "#3ad0ff", "#1278d8", "#0a3a9a"], np.clip(1.05 - e * 0.9 + q * 0.4 - 0.35, 0, 0.999), glow=0.95)


def soulfire_skull():
    side = w3_box(["#4a3a30", "#30241e", "#1c1410"], "#120c0a")
    return [Bone("skull", "head", cubes=w5_cut((-5, -9, -5.1), (10, 9), 0.9, skull_art, "#a8977a", layers=6)
                 + [Cube((-4.65, -6, -4.4), (1, 1, 8), side), Cube((3.65, -6, -4.4), (1, 1, 8), side),
                    Cube((-5, -12, -5.75), (10, 9, 0), w5_face(-5, -12, soul_flames))]),
            Bone("jaw", "head", (0, -0.9, -5), cubes=w5_cut((-3, -1, -5.1), (6, 3), 0.9, skull_jaw, "#a8977a", layers=6),
                 anim={"type": "bob", "amp": 0.3, "speed": 2.2})]


w3_head_item("soulfire_skull", "Soulfire Skull", "MASK",
             "A cracked bone skull over your face, blue soulfire pouring up out of its eyes while its jaw chatters.",
             soulfire_skull(), view=dict(HEAD_VIEW, yaw=22, pitch=10))


# ======================================== back items

# ---- Cat Carrier: a canvas backpack with a round window, a cat looking out of it

def pack_fn(face, cv):
    cv.hand = True
    y, x = cv.units()
    n = hash_noise(cv.h, cv.w, 1201)
    k = {"top": 0.1, "bottom": 0.85}.get(face, 0.25 + cv.yy() * 0.4)
    cv.arr[:] = bands(np.clip(k + (n - 0.5) * 0.14, 0, 0.999), ["#ffc4a0", "#f49a78", "#d8745c", "#a84e46"], 0.3)
    w5_edges(cv, "#5e2626")
    if face in ("east", "west"):
        put(cv, (np.abs(y - 6.2) < 0.12) & ((x % 0.6) < 0.36), "#ffe8d0")
        for k_ in range(3):
            put(cv, np.hypot(x - 1.0 - k_, y - 2.2) < 0.3, "#5e2626")      # air holes


def cat_window(S):
    ph = S.ph
    cx, cy = 0, 5.0
    r = np.hypot(S.X - cx, S.Y - cy)
    S.shade(r < 3.5, ["#ffffff", "#e8ecf4", "#b8c0d0", "#7a8296"], 0.25 + (S.Y - cy) * 0.11, line="#3a4052")
    glass = r < 2.85
    S.shade(glass, ["#4a5a8a", "#2e3a62", "#1c2442"], 0.2 + (S.Y - 2) * 0.12)
    look = 0.5 * math.sin(ph * math.tau)                                  # it looks slowly from side to side
    hx, hy = cx + look, cy + 0.75
    head = ((S.X - hx) / 2.05) ** 2 + ((S.Y - hy) / 1.6) ** 2 < 1
    ears = np.zeros(r.shape, bool)
    for sx in (-1, 1):
        ears |= S.poly([(hx + sx * 0.55, hy - 1.2), (hx + sx * 1.55, hy - 2.45), (hx + sx * 1.9, hy - 0.5)])
    cat = (head | ears) & glass
    S.shade(cat, ["#ffd8a0", "#f8b060", "#e08a3a"], 0.25 + (S.Y - hy + 1.6) * 0.2, line="#6a3a14")
    S.fill(cat & w5_inner(cat) & (S.Y < hy - 0.7) & (np.abs(((S.X - hx) / 0.62) - np.round((S.X - hx) / 0.62)) < 0.2) & (np.abs(S.X - hx) < 0.95), "#a85a1e")
    S.fill(cat & (((S.X - hx) / 0.85) ** 2 + ((S.Y - hy - 0.75) / 0.6) ** 2 < 1), "#fff2dc")
    shut = 0.55 < ph < 0.62
    for sx in (-1, 1):
        ex = hx + sx * 0.92 + look * 0.25
        if shut:
            S.fill((np.abs(S.X - ex) < 0.42) & (np.abs(S.Y - hy + 0.02) < 0.08), "#3a1e0c")
        else:
            S.fill(S.disc(ex, hy - 0.05, 0.48), "#8af07a", 0.55)
            S.fill((np.abs(S.X - ex - look * 0.2) < 0.15) & (np.abs(S.Y - hy + 0.05) < 0.42), "#10180c")
    S.fill(S.poly([(hx - 0.28, hy + 0.4), (hx + 0.28, hy + 0.4), (hx, hy + 0.72)]), "#e05a6a")
    S.fill(glass & (np.abs(S.X + S.Y - 2.9) < 0.22) & (r > 1.6), "#e8f4ff", 0.25)


def cat_carrier():
    trim = w3_box(["#fff0dc", "#e8c8a0", "#b08a62"], "#5e3a22")
    tail = Bone("cat_tail", "body", (2.6, 0, 4.4), (0, 0, 16), cubes=[
        Cube((2.1, -4.4, 3.9), (1, 5, 1), mcp("#f0a050", lambda f, A: A.tput((A.y // 2) % 2 == 0, "#b86a24")))],
        anim={"type": "sway", "amp": 14, "speed": 0.55}, parent="pack")
    return [Bone("pack", "body", cubes=[
        Cube((-4, 0.6, 2.3), (8, 10, 4), pack_fn), Cube((-3.5, -0.2, 2.8), (7, 1, 3), trim), Cube((-1, -1.1, 3.8), (2, 1, 1), trim),
        Cube((-3, 8.6, 5.7), (6, 2, 1), trim)]
        + w5_cut((-4, 1, 6.55), (8, 8), 0.5, cat_window, "#7a8296", layers=4) + W3_STRAPS()), tail]


w3_back_item("cat_carrier", "Cat Carrier", "A backpack with a round window and a ginger cat inside, looking about and swishing its tail out of the top.",
             cat_carrier(), frametime=3)


# ---- Potion Rack: two shelves of bottles on your back, every brew bubbling

BREWS = [("#ff8a9a", "#ff2a4a", "#9a0a2a"), ("#9af0ff", "#2ab8ff", "#0a5aa8"), ("#c8ff8a", "#5ad82a", "#1a7a1a"),
         ("#ffe08a", "#ffaa1a", "#b05a0a"), ("#e8b0ff", "#a83aff", "#5a0aa8"), ("#ffb8f0", "#ff4ac8", "#a00a78")]


def bottle_art(k, cx, base):
    hi, mid, lo = BREWS[k]

    def art(S):
        x, y = S.X - cx, S.Y - base                                      # y: 0 at the shelf, negative going up
        kind = k % 3
        if kind == 0:
            body = np.hypot(x, y + 1.35) < 1.4                            # a round flask
        elif kind == 1:
            body = (np.abs(x) < 0.95) & (y > -2.7) & (y < 0)              # a square jar
        else:
            body = (y > -2.9) & (y < 0) & (np.abs(x) < 0.45 + 0.95 * np.clip((y + 2.9) / 2.9, 0, 1))      # a cone
        neck = (np.abs(x) < 0.42) & (y > -3.5) & (y < -1.5)
        cork = (np.abs(x) < 0.5) & (y > -4.0) & (y < -3.4)
        S.shade(body | neck, ["#ffffff", "#d0e8f4", "#8ab0c8"], 0.4 + x * 0.25, line="#2c4456")
        wave = -1.95 + 0.16 * np.sin(x * 3 + S.ph * math.tau + k)
        liq = w5_inner(body | neck) & (y > wave)
        S.shade(liq, [hi, mid, lo], np.clip(0.2 + (y - wave) * 0.3 + x * 0.12, 0, 0.999), glow=0.55)
        for j in range(3):
            q = (S.ph * (1 + j % 2) + j * 0.37 + k * 0.21) % 1
            S.fill(liq & (np.hypot(x + 0.5 - j * 0.45, y + 0.2 + q * 1.8) < 0.17), "#ffffff", 0.9)
        S.fill((np.abs(x + 0.5) < 0.1) & (np.abs(y + 1.2) < 0.45) & body, "#ffffff", 0.4)
        S.shade(cork, ["#e0b078", "#b07a44", "#7a4e26"], (y + 4) * 1.2)
    return art


def potion_rack():
    wood = w3_box(["#a8764a", "#7e5430", "#583820", "#382212"], "#1e1008")
    iron = w3_box(["#c8ccd8", "#8a90a0", "#4e5260"], "#22242e")
    cubes = [Cube((-5, y, 2.4), (10, 1, 3), wood) for y in (-1, 4.5, 10)]
    cubes += [Cube((-5, -0.4, 2.6), (1, 11, 1), wood, inflate=0.05), Cube((4, -0.4, 2.6), (1, 11, 1), wood, inflate=0.05),
              Cube((-4, 0, 2.3), (8, 10, 0), wood)]
    cubes += [Cube((-5, y - 1.2, 4.9), (10, 1, 0), w5_rail) for y in (4.5, 10)]
    for k in range(6):
        cx, base = (-2.75, 0, 2.75)[k % 3], (4.5, 10)[k // 3]
        cubes += w5_cut((round(cx * 2) / 2 - 1.5, base - 4, 4.0), (3, 4), 1.3, bottle_art(k, cx, base), BREWS[k][2], layers=5)
    return [Bone("rack", "body", cubes=cubes + [Cube((-0.5, -1.8, 3), (1, 1, 2), iron)] + W3_STRAPS())]


def w5_rail(face, cv):
    cv.hand = True
    cv.arr[:] = 0
    if face in ("north", "south"):
        y, x = cv.units()
        m = np.abs(y - 0.5) < 0.16
        cv.arr[m] = bands(np.clip((x * 0.35) % 1, 0, 0.999), ["#e8c078", "#b8883e", "#7e5a20"], 0.3)[m]


w3_back_item("potion_rack", "Potion Rack", "Six potions on a wooden rack across your back, every one a different brew and all of them bubbling.",
             potion_rack(), frametime=2)


# ======================================== pets

# ---- Capybara: utterly calm, an orange balanced on its head

CAPY, CAPY_D, CAPY_L = "#a8784e", "#7e5636", "#c89a6c"
CAP = (PERCH[0], PERCH[1], PERCH[2])


def capy_body(face, A):
    if face == "top":
        A.tput((A.x + A.y * 2) % 5 == 0, CAPY_D, amt=0.6)
    elif face == "bottom":
        A.tput(np.ones((A.h, A.w), bool), CAPY_L)
    elif face in ("east", "west"):
        A.tput(A.y >= A.h - 1, CAPY_L)
        A.tput((A.x * 2 + A.y * 3) % 7 == 0, CAPY_D, amt=0.6)


def capy_head(face, A):
    if face in ("east", "west"):                                         # 6 x 4: the eye high up and well back
        c = (lambda x: x) if face == "east" else A.mx
        A.dot([(c(3), 1)], "#1a120e")
        A.dot([(c(4), 1)], "#e8dcc8")
        A.tpix([(c(0), 1), (c(0), 2), (c(1), 2)], CAPY_D)
    elif face == "north":                                                # 4 x 4: the big blunt nose
        A.tput(A.y >= 1, CAPY_D)
        A.dot([(0, 1), (3, 1)], "#2a1a14")
        A.tpix([(1, 3), (2, 3)], CAPY_L)


def capy_orange(face, A):
    if face == "top":
        A.dot([(0, 0)], "#5ab83a")
        A.dot([(1, 1)], "#3a8a2a")
    else:
        A.tpix([(0, 0)], "#ffc05a")
        for k, (x, y) in enumerate(((0, 0), (1, 0), (1, 1), (0, 1))):      # a soft gleam sliding round it
            g = max(0.0, math.cos((A.cv.phase - k / 4) * math.tau)) ** 2
            A.dot([(x, y)], tuple(mix(hexc("#f0821a")[:3], hexc("#ffe8a8")[:3], g)))


def capybara():
    a = CAP
    body = pet_body("capy", a, [
        PC(a, (-1.5, -3.5, -1.5), (3, 3, 5), mcp(CAPY, capy_body)),
        PC(a, (-1.5, -1, -1.25), (1, 1, 1), mcp(CAPY_D)), PC(a, (0.5, -1, -1.25), (1, 1, 1), mcp(CAPY_D)),
        PC(a, (-1.5, -1, 2.25), (1, 1, 1), mcp(CAPY_D)), PC(a, (0.5, -1, 2.25), (1, 1, 1), mcp(CAPY_D))])
    head = Bone("head", "root", P(a, 0, -3, -1.5), cubes=[
        PC(a, (-1, -4.75, -4.0), (2, 2, 3), mcp(CAPY, capy_head)),
        PC(a, (-1.25, -5.25, -1.75), (1, 1, 1), mcp(CAPY_D), inflate=-0.2), PC(a, (0.25, -5.25, -1.75), (1, 1, 1), mcp(CAPY_D), inflate=-0.2),
        PC(a, (-0.5, -5.75, -3.25), (1, 1, 1), mcp("#ff9a2a", capy_orange), inflate=0.05)],
        anim={"type": "pet_head", "amp": 7}, parent="capy")
    lids = side_lids("lids", "head", a, -1.02, 1.02, -4.75, -3.0, mc_lid(CAPY, top=CAPY))
    return [body, head, lids]


w3_pet("capybara", "Capybara", "A completely unbothered capybara on your shoulder with an orange balanced on its head.",
       capybara(), "#ffb060")


# ---- Snowy Owl: white with grey flecks, amber eyes, ruffling its wings

OWL_W, OWL_F, OWL_G = "#eef0f4", "#a4a9b6", "#c8ccd6"
OWL = (PERCH[0], PERCH[1], PERCH[2])


def owl_body(face, A):
    if face in ("north", "south", "east", "west"):
        A.tput((A.y % 2 == 1) & ((A.x + A.y // 2) % 2 == 0), OWL_F if face != "north" else OWL_G, amt=0.5)


def owl_head(face, A):
    if face == "north":                                                  # 6 x 5... two amber discs either side of the beak
        for x0 in (0, 4):
            A.dot([(x0, 1), (x0 + 1, 1), (x0, 2), (x0 + 1, 2)], "#ffb81a", glow=0.45 + 0.4 * math.cos(A.cv.phase * math.tau))
        A.dot([(1, 1), (4, 1)], "#14100c")
        A.dot([(1, 2), (4, 2)], "#14100c")
        A.tpix([(0, 0), (1, 0), (4, 0), (5, 0)], OWL_G)
    elif face in ("top", "south"):
        A.tput((A.x * 2 + A.y * 3) % 5 == 0, OWL_F, amt=0.5)


def owl_wing(face, A):
    A.tput((A.y % 2 == 1) & ((A.x + A.y // 2) % 2 == 0), OWL_F, amt=0.5)
    A.tput(A.y >= A.h - 1, OWL_F)


def snowy_owl():
    a = OWL
    body = pet_body("owl", a, [
        PC(a, (-1.5, -4, -1.25), (3, 3, 2), mcp(OWL_W, owl_body)),
        PC(a, (-1.25, -1, -1), (1, 1, 1), mcp("#d8d0c0")), PC(a, (0.25, -1, -1), (1, 1, 1), mcp("#d8d0c0")),
        PC(a, (-1, -1.75, 0.6), (2, 1, 1), mcp(OWL_G))])
    head = Bone("head", "root", P(a, 0, -4, -0.25), cubes=[
        PC(a, (-1.5, -6, -1.5), (3, 2, 2), mcp(OWL_W, owl_head)), PC(a, (-0.5, -5, -2), (1, 1, 1), mcp("#2e2a30"), inflate=-0.22)],
        anim={"type": "pet_head", "amp": 24}, parent="owl")
    lids = blink_bone("lids", "head", a, (-1.5, -5.75, -1.53), (3, 1, 0), mc_lid(OWL_W, [(0, 2), (4, 2)], top=OWL_W))
    wing = Bone("wing_r", "root", P(a, -1.62, -3.3, -0.5), cubes=[PC(a, (-1.62, -3.3, -1), (0, 3, 2), mcp(OWL_W, owl_wing))],
                anim={"type": "wing", "side": 1, "base": 0, "amp": 9, "speed": 0.7, "fold": 0}, parent="owl")
    return [body, head, lids] + pet_pair(wing, a)


w3_pet("snowy_owl", "Snowy Owl", "A snowy owl with glowing amber eyes that swivels its head right round to look at everyone.", snowy_owl(), "#d8e4ff")


# ---- Penguin: a small round penguin in a red scarf, flapping when it gets excited

PEN_K, PEN_W, PEN_O = "#2c3244", "#f0f2f6", "#ff9a2a"
PEN = (PERCH[0] + 0.2, PERCH[1], PERCH[2])


def pen_body(face, A):
    if face == "north":
        A.tput((A.x >= 1) & (A.x < A.w - 1), PEN_W)
    elif face == "bottom":
        A.tput(np.ones((A.h, A.w), bool), PEN_W)
    elif face in ("east", "west", "south"):
        pen_snow(face, A, 5)


def pen_snow(face, A, n):
    """Snow settled on it, each flake glinting at its own moment."""
    rng = np.random.default_rng(mc_seed("pen_snow", face, n))
    for k in range(n):
        x, y = int(rng.integers(0, A.w)), int(rng.integers(0, A.h))
        A.dot([(x, y)], "#ffffff" if int(A.cv.phase * 8 + k * 3) % 8 < 3 else "#8a9cc0")


def pen_head(face, A):
    if face in ("top", "south"):
        pen_snow(face, A, 5)
    if face == "north":                                                  # 6 x 4: white cheeks, black eyes
        A.tpix([(0, 1), (1, 1), (4, 1), (5, 1), (0, 2), (1, 2), (2, 2), (3, 2), (4, 2), (5, 2), (1, 3), (2, 3), (3, 3), (4, 3)], PEN_W)
        A.dot([(1, 1), (4, 1)], "#10121a")
        A.dot([(0, 2), (5, 2)], "#ffb0b8")
    elif face in ("east", "west"):
        c = (lambda x: x) if face == "east" else A.mx
        A.tpix([(c(0), 2)], PEN_W)


def pen_scarf(face, A):
    A.tput((A.x + A.y) % 3 == 0, "#ff8a8a")


def penguin():
    a = PEN
    body = pet_body("penguin", a, [
        PC(a, (-1.5, -3.85, -1), (3, 3, 2), mcp(PEN_K, pen_body)),
        PC(a, (-1.5, -1, -1.75), (1, 1, 2), mcp(PEN_O), inflate=-0.1), PC(a, (0.5, -1, -1.75), (1, 1, 2), mcp(PEN_O), inflate=-0.1),
        PC(a, (-1.5, -4, -1), (3, 1, 2), mcp("#e8344a", pen_scarf), inflate=0.2)])
    head = Bone("head", "root", P(a, 0, -4.2, 0), cubes=[
        PC(a, (-1.5, -6.2, -1), (3, 2, 2), mcp(PEN_K, pen_head)), PC(a, (-0.5, -5.2, -1.75), (1, 1, 1), mcp(PEN_O), inflate=-0.2)],
        anim={"type": "pet_head", "amp": 14}, parent="penguin")
    lids = blink_bone("lids", "head", a, (-1.5, -6.2, -1.03), (3, 1, 0), mc_lid(PEN_W, [(1, 1), (4, 1)], top=PEN_K))
    flip = Bone("flip_r", "root", P(a, -1.6, -3.4, 0), (0, 0, 14), cubes=[PC(a, (-1.9, -3.4, -0.75), (0, 2, 1), mcp(PEN_K))],
                anim={"type": "sway", "amp": 13, "speed": 1.3}, parent="penguin")
    tail = Bone("scarf_end", "root", P(a, 1, -3.6, 1.2), (12, 0, 0), cubes=[PC(a, (0.4, -3.4, 1.32), (1, 2, 0), mcp("#e8344a", pen_scarf))],
                anim={"type": "sway", "amp": 9, "speed": 0.9}, parent="penguin")
    return [body, head, lids] + pet_pair(flip, a) + [tail]


w3_pet("scarf_penguin", "Penguin", "A small round penguin in a red scarf that waddles on the spot and flaps its flippers.", penguin(), "#9ad0ff")


# ======================================== auras

def aura_koi_fn(cv, X, Z):
    """A dark pond at your feet: four koi swim round it, rings spreading, lily pads with a lotus by the edge."""
    r, a = np.hypot(X, Z), np.arctan2(Z, X)
    q = math.tau / 4
    T = cv.phase * math.tau
    R = 0.95 + 0.012 * np.cos(a * 8 + T)
    pond = r < R
    b = (a + q / 2) % q - q / 2                                          # the pattern repeats every quarter turn
    A = pond * (0.62 - 0.12 * r)
    w = np.cos((r * 5 - cv.phase * 2) * math.tau)
    C = bands(np.clip(0.55 + 0.25 * r - 0.16 * w, 0, 0.999), ["#8af0f0", "#2ab4c8", "#127a9a", "#0a4a6e", "#082c4a"], 0.25)[..., :3]
    rim = pond & (r > R - 0.035)
    C[rim] = hexc("#c8ffff")[:3]
    A = np.where(rim, 1.0, A)
    for k, (rad, col, pat, way) in enumerate(((0.62, "#ff5a1e", "#fff0e4", 1), (0.3, "#ffd04a", "#fff0b0", -1))):
        a0 = way * cv.phase * q + k * 0.7
        d = (a - a0 + q / 2) % q - q / 2                                  # angle from the nearest fish's middle
        s = d * rad * way                                                 # units ahead of its middle
        L = 0.2 if k == 0 else 0.13
        wig = 0.022 * np.sin(s * 16 + T * 3) * np.clip(0.4 - s / L, 0, 1.4)
        o = (r - rad - wig) / L
        t = s / L
        body = (np.abs(t) < 1) & (np.abs(o) < 0.3 * np.sqrt(np.clip(1 - t * t, 0, 1)) * (1.12 + 0.35 * t))
        tail = (t < -0.72) & (t > -1.5) & (np.abs(o) < 0.12 + (-0.72 - t) * 0.42) & ~((t < -1.2) & (np.abs(o) < (-1.2 - t) * 0.5))
        fin = (np.abs(t - 0.25 + np.abs(o) * 0.7) < 0.13) & (np.abs(o) < 0.58)
        shadow = np.hypot(t, o * 2.4) < 1.15
        A = np.where(pond & shadow, np.maximum(A, 0.75), A)
        C[pond & shadow] = C[pond & shadow] * 0.7
        for m, c in ((tail | fin, "#ffb48a" if k == 0 else "#ffe89a"), (body, col)):
            C[m] = hexc(c)[:3]
            A = np.where(m, 1.0, A)
        C[body & ((np.abs(t - 0.45) < 0.2) | (np.abs(t + 0.3) < 0.2)) & (np.abs(o) < 0.24)] = hexc(pat)[:3]
        C[body & (np.abs(t - 0.78) < 0.07) & (np.abs(np.abs(o) - 0.13) < 0.05)] = hexc("#1a1210")[:3]
    for ang, rad, sz, lotus in ((0.62, 0.8, 0.13, True), (0.2, 0.84, 0.08, False)):
        d = (a - ang + q / 2) % q - q / 2
        px, pz = r * np.cos(d) - rad, r * np.sin(d)
        rr, pa = np.hypot(px, pz) / sz, np.arctan2(pz, px)
        pad = (rr < 1) & ~((np.abs(pa - 2.4) < 0.28) & (rr > 0.15))
        C[pad] = hexc("#4ac06a")[:3]
        C[pad & ((rr > 0.84) | (np.cos(pa * 7) > 0.96))] = hexc("#1e7a44")[:3]
        A = np.where(pad, 1.0, A)
        if lotus:
            fl = rr < 0.42 + 0.2 * np.abs(np.cos(pa * 4))
            C[fl] = hexc("#ff9ad0")[:3]
            C[fl & (rr < 0.4)] = hexc("#ffd8ee")[:3]
            C[rr < 0.17] = hexc("#ffe06a")[:3]
    cv.arr[..., :3] = C
    cv.arr[..., 3] = np.round(np.clip(A * pond, 0, 1) * 16) / 16
    em_rgb(cv, C, cv.arr[..., 3])


w3_aura("koi_pond", "Koi Pond", "Koi glide in circles through a moonlit pond at your feet, past lily pads and a pink lotus.",
        aura_koi_fn, {"type": "aura", "pattern": "ground", "particle": "soft", "colors": ["#C8FFFF", "#FF9AD0"], "rate": 3,
                      "size": 0.3, "life": 1.2, "sizeEnd": 0.1, "gravity": -0.08}, spin=0, frames=20, frametime=2)


MAPLE = [(0, 1.0), (0.17, 0.62), (0.4, 0.72), (0.33, 0.36), (0.78, 0.5), (0.7, 0.3), (1.0, 0.12), (0.62, -0.06), (0.66, -0.26), (0.12, -0.2), (0.05, -0.75)]
MAPLE = MAPLE + [(-x, y) for x, y in MAPLE[::-1]]


def aura_maple_fn(cv, X, Z):
    """Maple leaves whirled into a ring by the wind, turning over as they go round, gusts streaking between them."""
    r, a = np.hypot(X, Z), np.arctan2(Z, X)
    q = math.tau / 4
    ph = cv.phase
    A = np.exp(-((r - 0.66) / 0.24) ** 2) * 0.22
    C = np.ones(r.shape + (3,), np.float32) * hexc("#ff8a2a")[:3]
    for rad, sp, off in ((0.9, 1, 0.0), (0.72, 1, 0.8), (0.42, 1, 0.4)):  # gusts: thin arcs with a fading tail
        d = (ph * q * sp + off - a) % q
        gust = (np.abs(r - rad - 0.02 * np.sin(d * 5)) < 0.011) & (d < 1.0)
        A = np.where(gust, np.maximum(A, 0.9 * (1 - d)), A)
        C[gust] = hexc("#ffe8c0")[:3]
    leaves = ((0.78, 0.1, 0.17, "#e8341e", "#8a1210", 1), (0.62, 0.62, 0.13, "#ff8a1e", "#b0480a", -1), (0.84, 1.1, 0.12, "#ffc02e", "#c0780e", 1),
              (0.38, 1.3, 0.12, "#d8481e", "#7e1c0c", -1), (0.4, 0.45, 0.09, "#ffa82e", "#b8600e", 1))
    for rad, off, sz, col, vein, turn in leaves:
        d = (a - off - ph * q + q / 2) % q - q / 2
        px, pz = (r * np.cos(d) - rad) / sz, r * np.sin(d) / sz
        th = turn * ph * math.tau + off * 5
        flip = 0.55 + 0.45 * abs(math.cos(ph * math.tau + off * 3))       # tumbling: it narrows and widens
        x, y = (px * math.cos(th) + pz * math.sin(th)) / flip, -px * math.sin(th) + pz * math.cos(th)
        m = np.zeros(r.shape, bool)
        for (xa, ya), (xb, yb) in zip(MAPLE, MAPLE[1:] + MAPLE[:1]):
            if ya != yb:
                m ^= ((ya > y) != (yb > y)) & (x < (xb - xa) * (y - ya) / (yb - ya) + xa)
        C[m] = hexc(col)[:3]
        A = np.where(m, 1.0, A)
        v = m & ((np.abs(x) < 0.05) | (np.abs(np.abs(x) - (y + 0.15) * 0.9) < 0.05) | (np.abs(np.abs(x) * 0.22 - y) < 0.045))
        C[v] = hexc(vein)[:3]
    cv.arr[..., :3] = C
    cv.arr[..., 3] = np.round(np.clip(A * (r < 1), 0, 1) * 16) / 16
    em_rgb(cv, C, cv.arr[..., 3])


w3_aura("maple_whirl", "Maple Whirl", "Red and gold maple leaves caught in a whirl of wind round your feet, tumbling over as they go.",
        aura_maple_fn, {"type": "aura", "pattern": "orbit", "particle": "soft", "colors": ["#E8341E", "#FF8A1E", "#FFC02E"], "rate": 4,
                        "size": 0.35, "life": 1.3, "sizeEnd": 0.25, "gravity": -0.05}, spin=0, frames=20, frametime=2)


# ======================================== item skins

# ---- Rose Rapier: a needle of a blade in a swept gold hilt, a rose at its heart

def rapier_blade(S):
    d = S.X - 8
    half = 0.52 * np.clip((18.9 - S.Y) / 9, 0, 1) ** 0.5
    m = np.abs(d) < half
    g = np.exp(-((((S.Y - 5) / 14 - S.ph) % 1.0) - 0.5) ** 2 / 0.003)
    S.shade(m, ["#ffffff", "#e4e8f2", "#a8b0c4", "#6a728a"], np.where(d < 0, 0.2, 0.62) - g * 0.6, glow=g)
    for k in range(4):                                                    # a thorned stem winding up the first third
        pass
    stem = (np.abs(d - 0.62 * np.sin(S.Y * 1.9)) < 0.17) & (S.Y < 12.4) & (np.cos(S.Y * 1.9) > -0.35)
    S.fill(stem, "#2e8a3e")
    for y, sx in ((7.4, 1), (9.4, -1), (11.4, 1)):
        S.fill(((S.X - 8 - sx * 1.1) / 0.62) ** 2 + ((S.Y - y - 0.2 * sx * (S.X - 8)) / 0.28) ** 2 < 1, "#4ab85a")


def rapier_guard(S):
    d = S.X - 8
    lines = [[(-4.6, 6.6), (-3.6, 5.3), (0, 5.0), (3.6, 5.3), (4.6, 4.0)], [(3.4, 5.2), (4.3, 3.4)],
             [(-2.9, 5.2), (-2.0, 7.3), (0, 7.8), (2.0, 7.3), (2.9, 5.2)]]
    m = np.zeros(d.shape, bool)
    for l in lines:
        m |= seg_dist(d, S.Y, l) < 0.4
    m |= (np.hypot(d + 4.6, S.Y - 6.8) < 0.7) | (np.hypot(d - 4.7, S.Y - 3.8) < 0.7)
    S.shade(m, ["#fff6c0", "#ffd84a", "#d8982a", "#8a5a14"], 0.35 + (6 - S.Y) * 0.12 + d * 0.03, line="#5a3608", glow=0.05)
    r, a = np.hypot(d, S.Y - 5.6), np.arctan2(S.Y - 5.6, d)
    rose = r < 1.75 + 0.14 * np.cos(a * 5 + 0.6)
    pul = 0.5 + 0.5 * math.cos(S.ph * math.tau)
    S.shade(rose, ["#ff8a9a", "#f0304a", "#b0122e", "#6a061c"], 0.2 + 0.6 * (((r * 1.15 + a / math.tau) % 1) > 0.62) + r * 0.1, line="#4a0412",
            glow=0.1 + 0.25 * pul)


w5_sword("rose_rapier", "Rose Rapier", "A needle-thin duelling blade in a swept gold hilt, a rose at its heart and its stem winding up the steel.",
         holy_style, rapier_blade, rapier_guard, ["#7a2a3a", "#54182a", "#30081a"], "#f0304a", "#7a8298", "#8a5a14", span=(6, 4),
         guard_cols=("#ffe07a", "#d8982a", "#8a5a14"))


# ---- Chef's Cleaver: a slab of a kitchen knife with a grin in it

CLEAVER = [(5.0, 5.6), (10.6, 5.6), (11.3, 6.6), (11.3, 17.2), (10.4, 18.2), (6.6, 18.2), (6.1, 17.4), (6.1, 7.2), (5.0, 6.6)]


def cleaver_steel(t, u, ph, face, cv):
    g = np.exp(-(((t - u * 0.4 - ph * 1.6 + 0.3) % 1.6) - 0.5) ** 2 / 0.006)
    return bands(np.clip(0.35 + 0.3 * np.abs(u - 0.5) - g * 0.4, 0, 0.999), ["#ffffff", "#d8dee8", "#9aa4b6", "#626c80"], 0.3), g * 0.7


def cleaver_blade(S):
    m = S.poly([(x - 0.35, y) for x, y in CLEAVER])
    x = S.X + 0.35
    n = pnoise(S.cv.h, S.cv.w, 5, 404, 2, aspect=3)
    g = np.exp(-((((S.Y - x * 0.6) / 14 - S.ph) % 1.0) - 0.5) ** 2 / 0.002)
    S.shade(m, ["#f4f8ff", "#c4ccda", "#8e98ac", "#5c667c"], 0.42 + (n - 0.5) * 0.4 - g * 0.5, line="#2a303e", glow=g * 0.7)
    S.shade(m & (x > 10.1) & w5_inner(m), ["#ffffff", "#e8eef8"], (x - 10.1), glow=0.12 + g * 0.6)      # the ground edge
    hole = np.hypot(x - 7.2, S.Y - 16.6) < 0.55
    S.cv.arr[hole, 3] = 0
    S.cv.em[hole] = 0
    wink = 0.45 < S.ph < 0.6                                             # the face stamped in the steel
    for k, ex in enumerate((7.4, 9.2)):
        S.fill((np.abs(x - ex) < 0.42) & (np.abs(S.Y - 13.1) < (0.13 if wink and k else 0.62)), "#1c212c")
        if not (wink and k):
            S.fill(np.hypot(x - ex - 0.14, S.Y - 13.35) < 0.17, "#ffffff", 0.4)
    mo = (((x - 8.3) / 1.7) ** 2 + ((S.Y - 11.6) / 1.6) ** 2 < 1) & (S.Y < 11.6)
    S.fill(mo, "#1c212c")
    S.fill(mo & (S.Y > 11.05), "#ffffff", 0.1)
    S.fill(mo & (np.hypot(x - 8.3, S.Y - 10.0) < 0.62), "#ff5a6a")


def cleaver_grip(face, cv):
    cv.hand = True
    y, x = cv.units()
    cv.arr[:] = bands(np.clip(0.25 + pnoise(cv.h, cv.w, 2, 71, 3, aspect=0.3) * 0.6, 0, 0.999), ["#b87a4a", "#8a5430", "#5e361e"], 0.3)
    w5_edges(cv, "#2e180c")
    if face in ("north", "south"):
        put(cv, (np.hypot(x - 0.5, (y % 2) - 1) < 0.26), "#ffe08a")


w5_sword("chefs_cleaver", "Chef's Cleaver", "A slab of kitchen steel with a cheeky face stamped in it that winks at you.",
         cleaver_steel, cleaver_blade, None, ["#b87a4a", "#8a5430", "#5e361e"], "#ffe08a", "#4e586c", None, span=(4, 8),
         guard_cols=("#e8ecf4", "#a8b0c0", "#5a6274"),
         solid=[Cube((7.5, -1, 7.5), (1, 6, 1), cleaver_grip, inflate=0.16), Cube((7, 5, 7.5), (2, 1, 1), w3_box(["#e8ecf4", "#a8b0c0", "#5a6274"], "#22262e"), inflate=0.06)])


# ======================================== emotes

w3_emote("cartwheel", "Cartwheel", "Throw your arms up and turn a clean cartwheel on the spot.", 1.6, False,
         {"root": [[0, 0, 0, 0], [0.3, 0, 0, -8], [1.15, 0, 0, 360], [1.6, 0, 0, 360]],
          "offset": [[0, 0, 0, 0], [0.3, 0, 1, 0], [0.52, 0, -7, 0], [0.73, 0, -10, 0], [0.94, 0, -7, 0], [1.15, 0, 0, 0], [1.6, 0, 0, 0]],
          "rightArm": [[0, 0, 0, 0], [0.3, 0, 0, 155], [1.15, 0, 0, 155], [1.6, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.3, 0, 0, -155], [1.15, 0, 0, -155], [1.6, 0, 0, 0]],
          "rightLeg": [[0, 0, 0, 0], [0.4, 0, 0, 34], [1.05, 0, 0, 34], [1.2, 0, 0, 6], [1.6, 0, 0, 0]],
          "leftLeg": [[0, 0, 0, 0], [0.4, 0, 0, -34], [1.05, 0, 0, -34], [1.2, 0, 0, -6], [1.6, 0, 0, 0]]},
         {"rightArm": (0, 0, 155), "leftArm": (0, 0, -155), "rightLeg": (0, 0, 34), "leftLeg": (0, 0, -34)}, "#ffd23a",
         root=(0, 0, 115), offset=(0, -7, 0), yaw=-14,
         fx={"type": "spiral", "shape": "orbit", "particle": "soft", "colors": ["#FFF0A0", "#FFB03A"], "rate": 14, "radius": 0.9,
             "height": 1.2, "size": 0.4, "sizeEnd": 0.1, "life": 0.5, "from": 0.3, "to": 1.15},
         fx_pic=SPARKS("#ffd23a"))

w3_emote("take_a_seat", "Take a Seat", "Drop to the floor, lean back on your hands and kick your feet while you wait.", 4.0, True,
         {"offset": [[0, 0, 10, 0], [4.0, 0, 10, 0]],
          "root": [[0, -8, 0, 0], [4.0, -8, 0, 0]],
          "rightArm": [[0, 38, 0, 14], [2.0, 42, 0, 14], [4.0, 38, 0, 14]],
          "leftArm": [[0, 38, 0, -14], [2.0, 42, 0, -14], [4.0, 38, 0, -14]],
          "rightLeg": _alt(0, 0.5, 9, [-88, 8, 0], [-77, 8, 0]),
          "leftLeg": _alt(0, 0.5, 9, [-77, -8, 0], [-88, -8, 0]),
          "head": [[0, 4, 0, 0], [1.0, 0, 24, 4], [2.0, 4, 0, 0], [3.0, 0, -24, -4], [4.0, 4, 0, 0]]},
         {"rightArm": (40, 0, 14), "leftArm": (40, 0, -14), "rightLeg": (-84, 8, 0), "leftLeg": (-72, -8, 0), "head": (0, 20, 4)},
         "#7ae0a0", root=(-8, 0, 0), offset=(0, 10, 0),
         fx={"type": "aura", "shape": "rise", "particle": "note", "colors": ["#FFFFFF"], "rate": 1.5, "radius": 0.8, "height": 1.4},
         fx_pic=NOTES)

w3_emote("push_ups", "Push-Ups", "Drop and give them twenty.", 1.2, True,
         {"root": [[0, 66, 0, 0], [0.55, 82, 0, 0], [1.2, 66, 0, 0]],
          "offset": [[0, 0, 7, 0], [0.55, 0, 9.5, 0], [1.2, 0, 7, 0]],
          "rightArm": [[0, -70, 0, 6], [0.55, -84, 62, 0], [1.2, -70, 0, 6]],
          "leftArm": [[0, -70, 0, -6], [0.55, -84, -62, 0], [1.2, -70, 0, -6]],
          "head": [[0, -38, 0, 0], [0.55, -26, 0, 0], [1.2, -38, 0, 0]]},
         {"rightArm": (-70, 0, 6), "leftArm": (-70, 0, -6), "head": (-38, 0, 0)}, "#ff6a3a", root=(66, 0, 0), offset=(0, 7, 0), yaw=-58,
         fx={"type": "aura", "shape": "puff", "particle": "poof", "colors": ["#D8CCB8"], "rate": 3, "height": 0.2},
         fx_pic=SPARKS("#ff8a4a"))
