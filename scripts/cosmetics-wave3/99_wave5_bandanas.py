# ---------------------------------------------------------------------------------------------- wave 5: bandanas (3.9)
# Two folded over the lower face (a real pointed drop, not a box), one tied over the hair, one headband with a plate.


def w5_cloth(cols, line, trim=None):
    """Folded cloth: soft diagonal creases, a stitched trim along the top and bottom."""
    def p(face, cv):
        cv.hand = True
        y, x = cv.units()
        crease = 0.5 + 0.5 * np.sin(x * 1.3 + y * 2.4) * np.sin(x * 0.5 - y * 0.9 + 1)
        k = {"top": 0.05, "bottom": 0.7}.get(face, 0.15 + cv.yy() * 0.3)
        cv.arr[:] = bands(np.clip(k + crease * 0.35, 0, 0.999), cols, 0.3)
        if trim:
            h = cv.h / cv.s
            put(cv, ((np.abs(y - 0.35) < 0.09) | (np.abs(y - h + 0.35) < 0.09)) & ((x % 0.7) < 0.42), trim)
        w5_edges(cv, line)
    return p


def w5_knot(y, cols, line, trim=None, z=4.6, attach="head"):
    """The knot at the back of the head and its two tails, streaming as you run."""
    c = w5_cloth(cols, line, None)
    tail = w5_cloth(cols, line, None)
    return [Bone("knot", attach, cubes=[Cube((-1, y, z - 0.2), (2, 2, 1), c, inflate=0.1)]),
            Bone("tail_a", attach, (0, y + 1, z + 0.4), (20, 0, 14), cubes=[Cube((-1.4, y + 1, z + 0.4), (2, 6, 0), tail)],
                 anim={"type": "dangle", "amp": 0.8}, parent="knot"),
            Bone("tail_b", attach, (0, y + 1, z + 0.6), (30, 0, -16), cubes=[Cube((-0.6, y + 1, z + 0.6), (2, 5, 0), tail)],
                 anim={"type": "dangle", "amp": 1.0}, parent="knot")]


def w5_face_bandana(art, cols, line, trim, edge):
    side = w5_cloth(cols, line, trim)
    return [Bone("wrap", "head", cubes=w5_cut((-5, -5, -4.95), (10, 8), 0.5, art, edge, layers=4)
                 + [Cube((-4.75, -4.2, -4.7), (1, 3, 9), side), Cube((3.75, -4.2, -4.7), (1, 3, 9), side),
                    Cube((-4, -4.2, 3.7), (8, 3, 1), side)])] + w5_knot(-4, cols, line)


DROP = [(-4.75, -4.3), (-2.4, -4.55), (0, -4.35), (2.4, -4.55), (4.75, -4.3), (4.8, -1.2), (3.3, 0.6), (1.5, 1.7), (0, 2.6), (-1.5, 1.7), (-3.3, 0.6),
        (-4.8, -1.2)]


def cloth_v(S):
    return 0.2 + (S.Y + 4.4) * 0.06 + 0.12 * np.sin(np.abs(S.X) * 1.6 + S.Y * 1.5)


# ---- Grinner Bandana: a wide neon grin that opens, clacks shut and flickers

GRIN = ["#3a3448", "#282334", "#1a1624", "#110e18"]


def grinner_art(S):
    m = S.poly(DROP)
    S.shade(m, GRIN, cloth_v(S), line="#08060c")
    k = max(0.0, math.sin(S.ph * math.tau * 2)) ** 0.7                    # the bite: open, shut, twice a loop
    c = -1.55 - 0.085 * S.X ** 2 * 1.35 + 0.35                             # the smile's middle line, corners turned up
    gap = 0.12 + 0.42 * k * np.clip(1 - (S.X / 4.2) ** 2, 0, 1)
    dy = S.Y - c
    tall = 1.25 * np.sqrt(np.clip(1 - (S.X / 4.35) ** 2, 0, 1)) + 0.12
    teeth = m & (np.abs(S.X) < 4.3) & (np.abs(dy) > gap) & (np.abs(dy) < gap + tall)
    slot = np.abs(((S.X + 0.5) % 1.0) - 0.5)
    tip = np.abs(dy) - gap                                                # every tooth is rounded where it bites
    tooth = teeth & (slot > 0.1) & ~((slot < 0.2) & (tip < 0.16))
    on = 0.55 if int(S.ph * 16) in (6, 13) else 1.0                        # a bad tube: it flickers
    S.shade(tooth, ["#ffffff", "#e8ffd0", "#b8ff6a", "#6ad82a"], np.clip(tip * 0.62, 0, 0.999), glow=on)
    S.fill(m & (np.abs(S.X) < 4.0) & (np.abs(dy) < gap - 0.05) & (k > 0.15), "#12300a", 0.25)


w3_head_item("grinner_bandana", "Grinner Bandana", "MASK",
             "A black bandana with a wide neon grin on it that opens, clacks shut and flickers like a bad sign.",
             w5_face_bandana(grinner_art, GRIN, "#08060c", "#6ad82a", "#1a1624"), view=dict(HEAD_VIEW, yaw=26, pitch=8))


# ---- Cinder Bandana: charcoal cloth burning away from its point, never burning up

CINDER = ["#6a6068", "#4a4248", "#322c32", "#1e1a1e"]


def cinder_art(S):
    m = S.poly(DROP)
    S.shade(m, CINDER, cloth_v(S), line="#120e10")
    for x, y in ((-3.2, -2.9), (3.2, -2.9), (0, -2.7), (-1.7, -1.4), (1.7, -1.4)):       # a sparse print: little flames
        d = S.poly([(x, y - 0.75), (x + 0.42, y + 0.1), (x + 0.22, y + 0.5), (x - 0.22, y + 0.5), (x - 0.42, y + 0.1)])
        S.fill(m & d, "#c8b8a8")
    T = S.ph * math.tau
    edge = 0.35 + 0.42 * np.sin(S.X * 2.3 + T) + 0.28 * np.sin(S.X * 5.1 - T * 2) - 0.1 * np.abs(S.X)
    gone = S.Y > edge + 0.75
    burn = m & (S.Y > edge - 0.15) & ~gone
    S.shade(m & (S.Y > edge - 0.95) & ~gone, ["#1a1010", "#3a1410"], np.clip(S.Y - edge + 0.95, 0, 0.999), glow=0.1)
    S.shade(burn, ["#ff6a12", "#ffb02a", "#fff0a0"], np.clip((S.Y - edge + 0.15) / 0.9, 0, 0.999), glow=1.0)
    S.cv.arr[gone] = 0
    S.cv.em[gone] = 0
    for k in range(7):                                                    # sparks dropping off the burning hem
        q = (S.ph + k * 0.37) % 1
        x = -3 + k + 0.35 * math.sin(T + k * 2)
        S.fill(S.disc(x, 0.9 + q * 1.9, 0.17 * (1 - q) + 0.05), "#ffc04a", 1.0)


w3_head_item("cinder_bandana", "Cinder Bandana", "MASK",
             "A charcoal bandana smouldering at the hem, sparks dropping off it. It never burns up.",
             w5_face_bandana(cinder_art, CINDER, "#120e10", "#ff8a2a", "#2a2024"), view=dict(HEAD_VIEW, yaw=26, pitch=8))


# ---- Corsair Bandana: tied over your hair, gold coins sewn on it catching the light, a hoop in one ear

CORSAIR = ["#3ac8b0", "#1e9a8c", "#12706a", "#0a4a4a"]


def corsair_fn(cv, face, ph):
    y, x = cv.units()
    w, h = cv.w / cv.s, cv.h / cv.s
    crease = 0.5 + 0.5 * np.sin(x * 0.9 + y * 1.7 + {"north": 0, "east": 2, "south": 4, "west": 1}.get(face, 3))
    k = 0.05 if face == "top" else 0.2 + 0.3 * cv.yy()
    cv.arr[:] = bands(np.clip(k + crease * 0.3, 0, 0.999), CORSAIR, 0.3)
    g = np.zeros((cv.h, cv.w), np.float32)
    if face == "bottom":
        return None
    side = {"north": 0, "west": 1, "south": 2, "east": 3}.get(face, 0)
    if face == "top":                                                     # a printed star over the crown
        r, a = np.hypot(x - w / 2, y - h / 2), np.arctan2(x - w / 2, h / 2 - y)
        for k_, n_ in enumerate((8, 16)):                                 # a compass rose: eight points, a ring of dots
            if k_ == 0:
                b_ = np.abs((a + math.pi / 8) % (math.pi / 4) - math.pi / 8)
                long_ = np.where(np.abs((a + math.pi / 4) % (math.pi / 2) - math.pi / 4) < math.pi / 8, 2.9, 1.7)
                rose = r * np.cos(b_) / long_ + r * np.sin(b_) / 0.62 < 1
                put(cv, rose, "#e8fff6")
                put(cv, rose & (((a % (math.pi / 4)) > math.pi / 8)), "#9adccc")
            else:
                b_ = np.abs((a + math.pi / n_) % (math.tau / n_) - math.pi / n_)
                put(cv, np.hypot(r * np.cos(b_) - 3.45, r * np.sin(b_)) < 0.2, "#ffcc3a")
        return None
    put(cv, (y > h - 0.62), "#0a4a4a")
    for k_ in range(int(w)):
        d = np.hypot(x - k_ - 0.5, y - h + 0.75)
        coin = d < 0.44
        lit = max(0.0, math.cos((ph - (side * 8 + k_) / 16) * math.tau)) ** 8
        cv.arr[coin, :3] = mix(hexc("#d8982a"), hexc("#fff8c8"), lit)[:3]
        put(cv, coin & (d > 0.32), "#7a4a0c")
        g[coin & (d < 0.32)] = lit
    return g


def hoop_art(S):
    r = np.hypot(S.X + 5.0, S.Y + 1.3)
    m = (r < 1.15) & (r > 0.62)
    S.shade(m, ["#fff8c8", "#ffcc3a", "#c08418"], 0.3 + (S.Y + 1.3) * 0.25, glow=0.1)


def corsair():
    hoop = Bone("hoop", "head", (4.8, -2.6, 0), (0, 90, 0), cubes=[Cube((c.origin[0] + 9.8, c.origin[1], c.origin[2]), c.size, c.paint)
                                                                  for c in w5_cut((-7, -3, 0), (4, 3), 0.3, hoop_art, "#a87014", layers=3)],
                anim={"type": "sway", "amp": 8, "speed": 0.9})
    return [Bone("scarf", "head", cubes=[Cube((-4, -8.5, -4), (8, 3, 8), w3_anim_box(corsair_fn), inflate=0.68)])] + \
        w5_knot(-7, CORSAIR, "#063434", z=5.0) + [hoop]


w3_head_item("corsair_bandana", "Corsair Bandana", "HAT",
             "A sea-green bandana knotted over your hair, gold coins along its edge flashing in turn and a hoop in one ear.",
             corsair(), view=dict(HEAD_VIEW, yaw=32, pitch=16))


# ---- Moonphase Headband: a steel plate on a midnight band, the moon on it waxing and waning

NIGHT = ["#4a5a9a", "#2e3a70", "#1e264e", "#121832"]


def moon_plate(S):
    m = S.poly([(-2.9, -7.3), (2.9, -7.3), (3.3, -6.9), (3.3, -4.95), (2.9, -4.55), (-2.9, -4.55), (-3.3, -4.95), (-3.3, -6.9)])
    glint = np.exp(-(((S.X + S.Y * 0.5 + 4) / 11 - S.ph + 0.2) % 1.0 - 0.5) ** 2 / 0.002)
    S.shade(m, ["#f4f8ff", "#c0c8d8", "#8a94aa", "#5a6278"], 0.3 + (S.Y + 7.3) * 0.16 - glint * 0.4, line="#262b3a", glow=glint * 0.4)
    for x in (-2.75, 2.75):
        S.fill(S.disc(x, -5.92, 0.22), "#262b3a")
    x, y = S.X, S.Y + 5.92
    disc = np.hypot(x, y) < 1.05
    S.fill(np.hypot(x, y) < 1.22, "#1a2040")
    c = math.cos(S.ph * math.tau)                                        # 1 new moon .. -1 full, waxing then waning
    lim = c * np.sqrt(np.clip(1.05 ** 2 - y * y, 0, None))
    lit = disc & ((x > lim) if S.ph < 0.5 else (x < -lim))
    S.fill(disc, "#2a3466")
    S.fill(lit, "#e8f0ff", 0.95)
    S.fill(lit & (np.hypot(x - 0.3, y + 0.25) < 0.2), "#b8c8f0", 0.6)
    S.fill(lit & (np.hypot(x + 0.35, y - 0.3) < 0.26), "#b8c8f0", 0.6)


w3_head_item("moonphase_headband", "Moonphase Headband", "HAT",
             "A midnight-blue headband with a steel plate, the moon on it waxing to full and waning again.",
             [Bone("band", "head", cubes=[Cube((-4, -7, -4), (8, 2, 8), w5_cloth(NIGHT, "#0a0e20", "#8a9ae0"), inflate=0.62)]
                   + w5_cut((-4, -8, -4.95), (8, 4), 0.5, moon_plate, "#5a6278", layers=4))] + w5_knot(-7, NIGHT, "#0a0e20", z=5.0),
             view=dict(HEAD_VIEW, yaw=24, pitch=8), frametime=3)
