# ---------------------------------------------------------------------------------------------- wave 3: animated capes (2)


# ---- Heartbeat: a hospital monitor's trace sweeps across a dark grid, a glowing heart throbbing with each beat

ECG_PAL = ["#020806", "#04140e", "#082a1c", "#0c3a26", "#14603a", "#22a85a", "#4af08a", "#bfffd6", "#ffffff",
           "#ff2a4a", "#ff7a8a", "#8a0a1e", "#0e3a26", "#145034", "#1a6a44", "#228a58"]


def ecg(t):
    """One heartbeat (t 0..1): flat, a small P bump, the sharp QRS spike, a T wave."""
    p = 0.12 * np.exp(-((t - 0.18) / 0.03) ** 2)
    q = -0.15 * np.exp(-((t - 0.3) / 0.008) ** 2)
    r = 1.0 * np.exp(-((t - 0.33) / 0.012) ** 2)
    s = -0.3 * np.exp(-((t - 0.36) / 0.01) ** 2)
    tw = 0.25 * np.exp(-((t - 0.58) / 0.05) ** 2)
    return p + q + r + s + tw


def heartbeat_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    w3_fill(cv, palette(levels(np.clip(0.4 - np.abs(v - 0.55) * 0.6, 0, 1), 3, 0.4), ["#0e3a26", "#145034", "#1a6a44"]))
    grid = ((x % 16) == 0) | ((y % 16) == 0)
    put(cv, grid, "#228a58")
    put(cv, ((x % 16) == 0) & ((y % 16) == 0), "#4af08a")
    # the trace: two beats across the width; the sweep head moves across once per loop, the line fading behind it
    base = cv.h * 0.66
    xs = np.arange(cv.w)
    ys = base - ecg((xs / cv.w * 2) % 1.0) * 56
    head = ph * cv.w
    age = ((head - xs) % cv.w) / cv.w
    for i in range(cv.w - 1):
        a = age[i]
        if a > 0.85:
            continue
        lv = "#ffffff" if a < 0.03 else "#bfffd6" if a < 0.12 else "#4af08a" if a < 0.45 else "#22a85a"
        m = pmask(cv, lambda d, i=i: d.line([(i, ys[i]), (i + 1, ys[i + 1])], fill=255, width=4 if a < 0.12 else 3))
        put(cv, m, lv, 1.0 - a)
    # the heart beats when the sweep crosses a spike
    beat = max(math.exp(-(((ph * 2) % 1.0 - 0.34) / 0.06) ** 2), 0.0)
    R = 15 + 4 * beat
    cx, cy = cv.w / 2, cv.h * 0.3
    hm = pmask(cv, lambda d: d.polygon(heart_poly(cx, cy, R), fill=255))
    sprite(cv, hm, "#ff2a4a", line="#8a0a1e", hi="#ff7a8a", glow=0.4 + 0.6 * beat)


w3_cape("heartbeat_cape", "Heartbeat Cape",
        "A heart monitor's glowing trace sweeps across the cape while a red heart throbs with every beat.",
        heartbeat_outer, ECG_PAL, ("#04140e", "#14603a", "#4af08a"), ("#082a1c", "#020806", "#22a85a"),
        phys=(0.5, 1.0, 1.0))


# ---- Kaleidoscope: six mirrored wedges of jewel-coloured glass, turning and blooming round the centre

KALEI_PAL = ["#0a0614", "#1c0c3a", "#3a1878", "#6a28c8", "#e02a8a", "#ff7a3a", "#ffd23a", "#3ae0c8", "#3a8aff",
             "#ffffff", "#fff0b0"]


def kaleido_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    cx, cy = cv.w / 2, cv.h * 0.52
    r, a = w3_polar(cv, cx, cy)
    k = 6
    seg = math.tau / k
    am = np.abs(((a + T / 6) % seg) - seg / 2)          # folded into one mirrored wedge, the whole thing turning
    rr = r / 70.0
    px_, py_ = rr * np.cos(am), rr * np.sin(am)
    f = (np.sin(px_ * 9 - T) * np.cos(py_ * 11 + T) + np.sin((px_ + py_) * 6 + 2 * T)) * 0.5
    hue = (f * 0.5 + 0.5 + rr * 0.35 + cv.phase) % 1.0
    cols = ["#e02a8a", "#ff7a3a", "#ffd23a", "#3ae0c8", "#3a8aff", "#6a28c8"]
    col = palette(np.clip((hue * 6).astype(int), 0, 5), cols)
    lead = np.abs(f) < 0.07
    w3_fill(cv, col)
    put(cv, lead, "#0a0614")
    put(cv, r > 72, "#0a0614")
    put(cv, (r > 72) & (r < 75), "#ffd23a", 0.8)
    put(cv, disc(cv, cx, cy, 5), "#ffffff", 1.0)
    w3_glow(cv, (~lead & (r <= 72)) * 0.45)


w3_cape("kaleidoscope_cape", "Kaleidoscope Cape",
        "Six mirrored wedges of jewel-coloured glass turn and bloom round a bright centre, endlessly.",
        kaleido_outer, KALEI_PAL, ("#1c0c3a", "#6a28c8", "#ffd23a"), ("#3a1878", "#0a0614", "#e02a8a"),
        phys=(0.5, 1.0, 1.0))


# ---- Hypnotic: a spiral that turns and turns, violet into black, pulling your eye into the middle

HYPNO_PAL = ["#000000", "#0e0420", "#2a0a52", "#5a1a9a", "#9a3ae0", "#d08aff", "#ffffff"]


def hypno_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    cx, cy = cv.w / 2, cv.h * 0.5
    r, a = w3_polar(cv, cx, cy)
    s = np.sin(a * 2 + np.log(np.maximum(r, 1)) * 5.5 - T * 2)
    lv = np.clip(s * 0.5 + 0.5, 0, 1) * np.clip(r / 16, 0, 1)
    w3_fill(cv, palette(levels(lv, 6, 0.25), HYPNO_PAL[:6]))
    put(cv, disc(cv, cx, cy, 4), "#ffffff", 1.0)
    w3_glow(cv, np.clip(lv - 0.6, 0, 1) * 1.5)


w3_cape("hypnotic_cape", "Hypnotic Cape",
        "A violet spiral that turns and turns, pulling everyone's eyes into the middle. Look away. If you can.",
        hypno_outer, HYPNO_PAL, ("#0e0420", "#5a1a9a", "#d08aff"), ("#2a0a52", "#000000", "#9a3ae0"),
        phys=(0.45, 1.1, 1.1))


# ---- Firefly Forest: a moonlit forest of pine silhouettes; fireflies drift and blink among the trunks

FIREFLY_PAL = ["#02060a", "#061220", "#0c2034", "#16344a", "#245066", "#3a7484", "#050a08", "#0a1810", "#122818",
               "#d8ff6a", "#fffbb0", "#8adc3a"]


def pine(cv, cx, base, h, w):
    pts = []
    tiers = 4
    for k in range(tiers):
        top = base - h * (k + 1) / tiers - h * 0.12
        bot = base - h * k / tiers
        ww = w * (1 - k / (tiers + 1))
        pts.append([(cx, top), (cx - ww, bot), (cx + ww, bot)])
    return pmask(cv, lambda d: [d.polygon(p, fill=255) for p in pts] + [d.rectangle((cx - 2, min(base - 4, cv.h - 1), cx + 2, cv.h), fill=255)])


def firefly_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    w3_fill(cv, palette(levels(np.clip(0.8 - v * 0.9, 0, 1), 6, 0.35), FIREFLY_PAL[:6]))
    put(cv, disc(cv, cv.w * 0.28, cv.h * 0.24, 11), "#fffbb0", 0.5)
    far = np.zeros(x.shape, bool)
    for cx, b, h, w in [(10, 200, 120, 18), (52, 196, 140, 20), (96, 204, 118, 17), (140, 198, 132, 19)]:
        far |= pine(cv, cx, cv.h * b / 256, cv.h * h / 256, w)
    put(cv, far, "#0a1810")
    near = np.zeros(x.shape, bool)
    for cx, b, h, w in [(-6, 256, 190, 28), (78, 262, 170, 26), (160, 256, 200, 30)]:
        near |= pine(cv, cx, cv.h * b / 256, cv.h * h / 256, w)
    put(cv, near, "#050a08")
    put(cv, (v > 0.9), "#050a08")
    rng = np.random.default_rng(351)
    for i in range(26):
        x0, y0 = rng.random() * cv.w, cv.h * (0.35 + rng.random() * 0.55)
        ax, ay, k = 8 + rng.random() * 14, 5 + rng.random() * 8, rng.integers(1, 3)
        xx = x0 + ax * math.sin(math.tau * (ph * k + i * 0.13))
        yy = y0 + ay * math.sin(math.tau * (ph * k * 2 + i * 0.29))
        blink = 0.5 + 0.5 * math.cos(math.tau * (ph * 2 + i * 0.41))
        if blink < 0.3:
            continue
        put(cv, disc(cv, xx, yy, 3.2), "#8adc3a", blink * 0.6)
        put(cv, disc(cv, xx, yy, 1.7), "#d8ff6a" if blink < 0.8 else "#fffbb0", 1.0)


w3_cape("firefly_forest_cape", "Firefly Forest Cape",
        "A moonlit pine forest where fireflies drift between the trunks, blinking on and off.",
        firefly_outer, FIREFLY_PAL, ("#061220", "#245066", "#d8ff6a"), ("#0c2034", "#02060a", "#8adc3a"),
        phys=(0.45, 1.05, 1.05))


# ---- Winter Night: a snowy village under the stars, warm windows glowing, snow falling in three layers

WINTER_PAL = ["#050a1c", "#0c1636", "#16245a", "#243a80", "#3a58a8", "#dce8ff", "#ffffff", "#ffd27a", "#ff9a3a",
              "#1a1a2e", "#2c2c48", "#8aa0d0"]


def winter_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    w3_fill(cv, palette(levels(np.clip(v * 1.1, 0, 1), 5, 0.4), WINTER_PAL[:5]))
    stars = (hash_noise(cv.h, cv.w, 361) > 0.993) & (v < 0.5)
    put(cv, stars, "#dce8ff")
    hill = y > cv.h * 0.78 - np.sin(u * 4 + 0.5) * 10
    put(cv, hill, "#dce8ff")
    put(cv, hill & ~nshift(hill, 1, 0), "#ffffff")
    put(cv, hill & (v > 0.9), "#8aa0d0")
    # houses: dark walls, snowy roofs, glowing windows that flicker a little
    rng = np.random.default_rng(362)
    for k, (hx, hw, hh) in enumerate([(14, 34, 30), (60, 40, 38), (110, 36, 28)]):
        gy = cv.h * 0.79 - np.sin((hx + hw / 2) / cv.w * 4 + 0.5) * 10
        wall = pmask(cv, lambda d: d.rectangle((hx, gy - hh, hx + hw, gy + 4), fill=255))
        roof = pmask(cv, lambda d: d.polygon([(hx - 5, gy - hh), (hx + hw / 2, gy - hh - 18), (hx + hw + 5, gy - hh)], fill=255))
        put(cv, wall, "#1a1a2e")
        put(cv, roof, "#dce8ff")
        put(cv, roof & ~nshift(roof, 1, 0), "#ffffff")
        for wx in (hx + 6, hx + hw - 14):
            flick = 0.8 + 0.2 * math.sin(math.tau * (ph * 3 + k * 0.3 + wx * 0.01))
            wm = pmask(cv, lambda d: d.rectangle((wx, gy - hh + 9, wx + 8, gy - hh + 18), fill=255))
            put(cv, wm, "#ffd27a", flick)
            put(cv, wm & (((x - wx) // 4) % 2 == 1) & False, "#ff9a3a")
    # snow: three layers falling a whole number of heights per loop, nearer flakes bigger and faster
    for layer, (n, r, sp, col) in enumerate([(60, 1.0, 1, "#8aa0d0"), (40, 1.6, 2, "#dce8ff"), (18, 2.4, 3, "#ffffff")]):
        for i in range(n):
            x0, y0 = rng.random() * cv.w, rng.random() * cv.h
            yy = (y0 + ph * sp * cv.h) % cv.h
            xx = (x0 + 4 * math.sin(math.tau * (ph * sp + i * 0.17))) % cv.w
            put(cv, disc(cv, xx, yy, r), col, 0.3 if layer == 2 else 0)


w3_cape("winter_night_cape", "Winter Night Cape",
        "A snowy village under the stars, its windows glowing warm, with snow falling past in three layers.",
        winter_outer, WINTER_PAL, ("#0c1636", "#3a58a8", "#ffd27a"), ("#16245a", "#050a1c", "#8aa0d0"),
        phys=(0.5, 1.0, 1.0))


# ---- Rainy City: a city at night seen through a wet window: blurred lights behind, drops trickling down the glass

RAIN_PAL = ["#04060e", "#0a1020", "#121c34", "#1e2c4a", "#2a3e62", "#ff3a8a", "#ffb03a", "#3ae0ff", "#ffe8a0",
            "#9ab0d0", "#e0ecff", "#6a3aff"]


def rainy_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    w3_fill(cv, palette(levels(np.clip(0.2 + v * 0.6, 0, 1), 5, 0.4), RAIN_PAL[:5]))
    rng = np.random.default_rng(371)
    # skyline blocks with lit windows
    for i in range(9):
        bx = i * cv.w / 8 - 8 + rng.random() * 6
        bw, bh = 16 + rng.random() * 12, 60 + rng.random() * 110
        top = cv.h - bh
        put(cv, pmask(cv, lambda d: d.rectangle((bx, top, bx + bw, cv.h), fill=255)), "#0a1020")
        for wy in range(int(top) + 6, cv.h - 4, 9):
            for wx in range(int(bx) + 3, int(bx + bw) - 3, 6):
                if rng.random() < 0.4:
                    put(cv, pmask(cv, lambda d: d.rectangle((wx, wy, wx + 2, wy + 3), fill=255)), "#ffe8a0", 0.6)
    # bokeh: big soft discs of neon in front, slowly pulsing
    for i in range(10):
        bx, by, br = rng.random() * cv.w, cv.h * (0.2 + rng.random() * 0.7), 7 + rng.random() * 9
        col = ["#ff3a8a", "#ffb03a", "#3ae0ff", "#6a3aff"][i % 4]
        k = 0.6 + 0.4 * math.sin(math.tau * (ph + i * 0.23))
        m = disc(cv, bx, by, br)
        put(cv, m & (hash_noise(cv.h, cv.w, 372 + i) < 0.55 * k + 0.2), col, 0.45 * k)
        put(cv, m & ~grow(~m, 1), col, 0.6)
    # drops: each trickles down the glass a whole height per loop, a bright head and a wet streak behind it
    for i in range(22):
        x0, y0, sp = rng.random() * cv.w, rng.random() * cv.h, 1 + (i % 3 == 0)
        yy = (y0 + ph * sp * cv.h) % cv.h
        xx = x0 + 2 * math.sin(yy * 0.08 + i)
        L = 18 + (i % 4) * 6
        put(cv, pmask(cv, lambda d: d.line([(xx, yy - L), (xx, yy)], fill=255, width=1)), "#9ab0d0")
        put(cv, disc(cv, xx, yy, 2.4), "#9ab0d0")
        put(cv, disc(cv, xx - 0.6, yy - 0.6, 1.0), "#e0ecff", 0.5)


w3_cape("rainy_city_cape", "Rainy City Cape",
        "A city at night through a rain-streaked window: neon lights glowing behind the glass and drops trickling down.",
        rainy_outer, RAIN_PAL, ("#0a1020", "#2a3e62", "#3ae0ff"), ("#121c34", "#04060e", "#ff3a8a"),
        phys=(0.45, 1.05, 1.1))


# ---- Double Helix: a glowing strand of DNA twisting down the cape, rungs flashing as they turn to face you

DNA_PAL = ["#020a10", "#04182a", "#082c44", "#0c4060", "#2a8aff", "#7ac4ff", "#ff3a9a", "#ff9ad0", "#ffffff", "#3af0b0"]


def dna_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    w3_fill(cv, palette(levels(np.clip(0.35 - np.abs(u - 0.5) * 0.6, 0, 1), 4, 0.4), DNA_PAL[:4]))
    dots = (hash_noise(cv.h, cv.w, 381) > 0.992)
    put(cv, dots, "#0c4060")
    cx, A = cv.w / 2, cv.w * 0.3
    ys = np.arange(cape_top(cv), cv.h - 4)
    ang = ys / cv.h * math.tau * 2.5 + T
    xa, xb = cx + A * np.sin(ang), cx - A * np.sin(ang)
    za = np.cos(ang)                                     # > 0: strand a in front
    for k, yy in enumerate(ys):
        if yy % 12 == 0:
            rung = pmask(cv, lambda d: d.line([(xa[k], yy), (xb[k], yy)], fill=255, width=3))
            face = abs(za[k])
            put(cv, rung, "#3af0b0" if face < 0.35 else "#0c4060", 0.9 if face < 0.35 else 0.2)
    for k, yy in enumerate(ys):
        for xs, front, cols in ((xa, za[k] > 0, ("#2a8aff", "#7ac4ff")), (xb, za[k] <= 0, ("#ff3a9a", "#ff9ad0"))):
            r = 3.4 if front else 2.4
            m = disc(cv, xs[k], yy + 0.5, r)
            put(cv, m, cols[1] if front else cols[0], 0.9 if front else 0.35)


w3_cape("double_helix_cape", "Double Helix Cape",
        "A glowing strand of DNA twists slowly down the cape, its rungs flashing as they turn to face you.",
        dna_outer, DNA_PAL, ("#04182a", "#0c4060", "#3af0b0"), ("#082c44", "#020a10", "#7ac4ff"),
        phys=(0.5, 1.0, 1.0))


# ---- Radar: a green scope; the beam sweeps round, lighting blips that fade until it comes round again

RADAR_PAL = ["#010604", "#021208", "#052410", "#0a3a1a", "#12602a", "#22a040", "#5aff7a", "#d0ffd8", "#ffe24a", "#0a2a16", "#123c20", "#0a3a1c", "#1a7a34"]


def radar_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    cx, cy, R = cv.w / 2, cv.h * 0.52, cv.w * 0.44
    r, a = w3_polar(cv, cx, cy)
    w3_fill(cv, palette(levels(np.clip(0.3 - r / 400, 0, 1), 2, 0.4), ["#0a2a16", "#123c20"]))
    inside = r < R
    put(cv, inside, "#0a3a1c")
    for k in (0.33, 0.66, 1.0):
        put(cv, inside & (np.abs(r - R * k) < 1.2), "#22a040")
    put(cv, inside & ((np.abs(x + 0.5 - cx) < 0.8) | (np.abs(y + 0.5 - cy) < 0.8)), "#1a7a34")
    lag = ((T - a) % math.tau) / math.tau                 # how long ago the beam passed (0..1 of a turn)
    trail = inside & (lag < 0.3)
    lv = levels(np.clip(1 - lag / 0.3, 0, 1), 4, 0.3)
    col = palette(lv, ["#0a3a1c", "#12602a", "#22a040", "#5aff7a"])
    cv.arr[trail, :3] = col[trail, :3]
    put(cv, inside & (lag < 0.012), "#5aff7a", 1.0)
    rng = np.random.default_rng(391)
    for i in range(7):
        br, ba = R * (0.2 + rng.random() * 0.75), rng.random() * math.tau
        age = ((T - ba) % math.tau) / math.tau
        k = max(0.0, 1 - age * 1.6)
        bx, by = cx + br * math.cos(ba), cy + br * math.sin(ba)
        if k > 0:
            put(cv, disc(cv, bx, by, 3.0), "#5aff7a" if k > 0.5 else "#22a040", k)
            if k > 0.6:
                put(cv, disc(cv, bx, by, 1.4), "#d0ffd8", 1.0)
    put(cv, (np.abs(r - R) < 2.2), "#22a040", 0.5)
    put(cv, disc(cv, cx, cy, 2.5), "#ffe24a", 1.0)


w3_cape("radar_sweep_cape", "Radar Sweep Cape",
        "A green radar scope: the beam sweeps round and round, lighting up blips that fade until it comes back.",
        radar_outer, RADAR_PAL, ("#021208", "#12602a", "#5aff7a"), ("#052410", "#010604", "#22a040"),
        phys=(0.55, 1.0, 0.95))


# ---- Clockwork: brass gears of every size turning together, each at the speed its teeth demand, behind a clock face

CLOCK_PAL = ["#120a04", "#2a1808", "#4a2c10", "#6e4418", "#9a6424", "#c88a34", "#ecb84a", "#ffe08a", "#fff6d0",
             "#3a3a44", "#6a6a78", "#a8a8b8"]


def gear_mask(cv, cx, cy, R, teeth, ang, hole=0.35, spokes=5):
    r, a = w3_polar(cv, cx, cy)
    tooth = (np.cos((a - ang) * teeth) > 0.2)
    body = (r < R * 0.86) | ((r < R) & tooth)
    ring = (r < R * 0.66) & (r > R * 0.3)
    sp = (np.abs(np.sin((a - ang) * spokes / 2)) < 0.22) & (r < R * 0.66)
    cut = ring & ~sp
    return body & ~cut & (r > R * hole * 0.5), r


def clockwork_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    w3_fill(cv, palette(levels(np.clip(0.5 - v * 0.3 + (w3_noise(cv, 4, 401, 3) - 0.5) * 0.3, 0, 1), 3, 0.4), CLOCK_PAL[:3]))
    # gears meshing: speed is inversely proportional to tooth count; whole turns per loop
    gears = [(40, 70, 34, 12, 1, "#c88a34"), (104, 82, 26, 10, -1, "#9a6424"), (78, 150, 42, 16, -1, "#ecb84a"),
             (24, 190, 22, 8, 1, "#6e4418"), (128, 200, 30, 10, 1, "#c88a34")]
    for gx, gy, R, n, d, col in gears:
        ang = d * T * 2 / n          # two teeth per loop each: meshing speeds, and the loop is seamless
        m, r = gear_mask(cv, gx, gy, R, n, ang, spokes=n // 2)
        sprite(cv, m, col, line="#120a04", hi="#ffe08a", lo="#4a2c10")
        put(cv, disc(cv, gx, gy, R * 0.16), "#3a3a44")
        put(cv, disc(cv, gx, gy, R * 0.08), "#a8a8b8")
    # a clock face, its hands sweeping
    cx, cy, R = cv.w / 2, cv.h * 0.4, 30
    face = disc(cv, cx, cy, R)
    put(cv, face, "#fff6d0")
    put(cv, face & ~disc(cv, cx, cy, R - 3), "#9a6424")
    r, a = w3_polar(cv, cx, cy)
    for k in range(12):
        ta = k * math.tau / 12
        put(cv, disc(cv, cx + (R - 7) * math.cos(ta), cy + (R - 7) * math.sin(ta), 1.4), "#2a1808")
    for L, w_, turns in ((R - 6, 2, 1), (R - 13, 3, 0)):
        ang = T * turns - math.pi / 2 if turns else -math.pi / 2 + T / 12
        put(cv, pmask(cv, lambda d: d.line([(cx, cy), (cx + L * math.cos(ang), cy + L * math.sin(ang))], fill=255, width=w_)), "#2a1808")
    put(cv, disc(cv, cx, cy, 2.5), "#c88a34")
    w3_glow(cv, face * 0.12)


w3_cape("clockwork_cape", "Clockwork Cape",
        "Brass gears of every size mesh and turn together behind a clock face whose hands sweep round.",
        clockwork_outer, CLOCK_PAL, ("#2a1808", "#9a6424", "#ecb84a"), ("#4a2c10", "#120a04", "#c88a34"),
        phys=(0.62, 0.95, 0.9))


# ---- Deep Sea: sunbeams ripple down through blue water, bubbles rise and a jellyfish pulses up through it

SEA_PAL = ["#010814", "#031426", "#06243e", "#0a3a5e", "#105a86", "#1a80aa", "#3ab4d4", "#9ae8f4", "#ffffff",
           "#ff7ad0", "#ffc0ec", "#b03aa0"]


def deep_sea_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    ph = cv.phase
    depth = np.clip(v * 1.05, 0, 1)
    w3_fill(cv, palette(levels(1 - depth, 6, 0.4), SEA_PAL[:6]))
    rays = (np.sin(u * 9 + v * 3 + np.sin(T + u * 4) * 0.6) * 0.5 + 0.5) * np.clip(1 - v * 1.3, 0, 1)
    put(cv, rays > 0.62, "#1a80aa")
    put(cv, rays > 0.78, "#3ab4d4", 0.3)
    caus = w3_noise(cv, 6, 411, 2, dx=ph * cv.w)
    put(cv, (np.abs(caus - 0.5) < 0.02) & (v < 0.35), "#9ae8f4", 0.4)
    rng = np.random.default_rng(412)
    for i in range(28):
        x0, y0 = rng.random() * cv.w, rng.random() * cv.h
        yy = (y0 - ph * cv.h * (1 + i % 2)) % cv.h
        xx = x0 + 3 * math.sin(math.tau * (ph * 2 + i * 0.3))
        rr = 1.4 + (i % 3) * 0.8
        put(cv, disc(cv, xx, yy, rr) & ~disc(cv, xx, yy, rr - 0.9), "#9ae8f4", 0.3)
        put(cv, disc(cv, xx - rr * 0.3, yy - rr * 0.3, 0.6), "#ffffff")
    # the jellyfish: bell squeezes and relaxes twice a loop, tentacles wave, rising a little with each pulse
    pulse = 0.5 + 0.5 * math.cos(T * 2)
    jx, jy = cv.w / 2, cv.h * 0.48 - 8 * math.sin(T)
    bw, bh = 22 - 5 * pulse, 16 + 4 * pulse
    bell = pmask(cv, lambda d: d.chord((jx - bw, jy - bh, jx + bw, jy + bh), 180, 360, fill=255))
    tents = pmask(cv, lambda d: [d.line([(jx - bw + 4 + k * (2 * bw - 8) / 5 + 3 * math.sin(T + k + j * 0.6),
                                          jy + j * 7) for j in range(9)], fill=255, width=2) for k in range(6)])
    put(cv, tents, "#b03aa0", 0.5)
    sprite(cv, bell, "#ff7ad0", line="#b03aa0", hi="#ffc0ec", glow=0.7)
    put(cv, disc(cv, jx, jy - bh * 0.45, bw * 0.35, ky=1.6) & bell, "#ffc0ec", 0.9)


w3_cape("deep_sea_cape", "Deep Sea Cape",
        "Sunbeams ripple down through deep blue water as bubbles rise and a glowing jellyfish pulses its way up.",
        deep_sea_outer, SEA_PAL, ("#031426", "#105a86", "#9ae8f4"), ("#06243e", "#010814", "#3ab4d4"),
        phys=(0.4, 1.1, 1.15))


# ---- Phoenix: a firebird with wings spread, its feathers made of living flame that pours up off it

PHX_PAL = ["#0e0402", "#240806", "#4a0e08", "#8a1a08", "#d03a0a", "#ff6a12", "#ffa82a", "#ffd84a", "#fff4b0", "#ffffff"]


def phoenix_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    fire = w3_noise(cv, 4, 421, 4, dy=-ph * cv.h / 2, tile_h=cv.h // 2) * 0.7 + w3_noise(cv, 8, 422, 2, dy=-ph * cv.h) * 0.3
    w3_fill(cv, palette(levels(np.clip(0.3 - v * 0.2 + (fire - 0.5) * 0.3, 0, 1), 3, 0.4), PHX_PAL[:3]))
    cx, cy = cv.w / 2, cv.h * 0.45
    # the bird: body, head, swept wings (polygons), a long tail of three plumes
    body = pmask(cv, lambda d: d.ellipse((cx - 9, cy - 22, cx + 9, cy + 22), fill=255))
    head = disc(cv, cx, cy - 30, 8)
    crest = pmask(cv, lambda d: d.polygon([(cx - 4, cy - 34), (cx - 14, cy - 54), (cx, cy - 40), (cx + 6, cy - 58), (cx + 4, cy - 36)], fill=255))
    flap = 8 * math.sin(math.tau * ph * 2)
    wing = pmask(cv, lambda d: [d.polygon([(cx, cy - 14), (cx + s * 22, cy - 40 - flap), (cx + s * 70, cy - 64 - flap),
                                           (cx + s * 58, cy - 30), (cx + s * 74, cy - 22 - flap * 0.5), (cx + s * 48, cy - 8),
                                           (cx + s * 62, cy + 6), (cx + s * 30, cy + 2), (cx, cy + 8)], fill=255) for s in (-1, 1)])
    tail = pmask(cv, lambda d: [d.polygon([(cx - 6, cy + 16), (cx + s * 26 + 6 * math.sin(math.tau * ph + s), cy + 96),
                                           (cx + s * 8, cy + 74), (cx + 6, cy + 16)], fill=255) for s in (-1, 0, 1)])
    bird = body | head | crest | wing | tail
    # flame inside the silhouette: hotter near the body, licking upward
    dc = np.sqrt(((x + 0.5 - cx) / 70) ** 2 + ((y + 0.5 - cy) / 90) ** 2)
    heat = np.clip(1.05 - dc * 1.1 + (fire - 0.5) * 0.7, 0, 1)
    col = palette(levels(heat, 7, 0.35), PHX_PAL[3:])
    cv.arr[bird, :3] = col[bird, :3]
    rim = grow(bird, 1) & ~bird
    put(cv, rim & (fire > 0.45), "#d03a0a", 0.5)
    put(cv, disc(cv, cx + 3, cy - 31, 1.6), "#ffffff", 1.0)
    w3_glow(cv, np.where(bird, 0.3 + heat * 0.7, 0))


w3_cape("phoenix_cape", "Phoenix Cape",
        "A firebird with its wings spread, every feather made of living flame that pours up off it as it beats.",
        phoenix_outer, PHX_PAL, ("#240806", "#8a1a08", "#ffa82a"), ("#4a0e08", "#0e0402", "#ff6a12"),
        phys=(0.45, 1.1, 1.1))
