# ---------------------------------------------------------------------------------------------- wave 3: animated capes (3)


# ---- Total Eclipse: the moon over the sun, the corona's streamers flickering and turning round the black disc

ECL_PAL = ["#000000", "#05040c", "#0e0a1e", "#1e1638", "#3a2a5e", "#ff9a3a", "#ffd27a", "#fff2c8", "#ffffff", "#ff4a2a"]


def eclipse_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    cx, cy = cv.w / 2, cv.h * 0.46
    r, a = w3_polar(cv, cx, cy)
    w3_fill(cv, palette(levels(np.clip(0.45 - r / 260, 0, 1), 5, 0.4), ECL_PAL[:5]))
    put(cv, (hash_noise(cv.h, cv.w, 431) > 0.993) & (r > 90), "#3a2a5e")
    streak = (np.sin(a * 7 + T) * 0.5 + 0.5) * 0.6 + (np.sin(a * 13 - 2 * T) * 0.5 + 0.5) * 0.4
    reach = 30 + 26 * streak
    corona = (r > 26) & (r < reach)
    k = np.clip(1 - (r - 26) / np.maximum(reach - 26, 1), 0, 1)
    col = palette(levels(k, 4, 0.3), ["#ff9a3a", "#ffd27a", "#fff2c8", "#ffffff"])
    cv.arr[corona, :3] = col[corona, :3]
    w3_glow(cv, corona * (0.3 + 0.7 * k))
    put(cv, (r > 25) & (r <= 27.5), "#ffffff", 1.0)
    # a prominence licks off the rim, and a diamond-ring flash once a loop
    put(cv, disc(cv, cx + 24 * math.cos(2.2), cy + 24 * math.sin(2.2), 4) & (r > 25), "#ff4a2a", 0.9)
    put(cv, r <= 25, "#000000")
    fl = max(0.0, math.cos(T))
    if fl > 0.6:
        put(cv, disc(cv, cx + 20, cy - 16, 3 + 4 * fl), "#ffffff", 1.0)


w3_cape("total_eclipse_cape", "Total Eclipse Cape",
        "The moon slides over the sun: the corona's streamers flicker and turn round the black disc, with a diamond flash.",
        eclipse_outer, ECL_PAL, ("#05040c", "#3a2a5e", "#ffd27a"), ("#0e0a1e", "#000000", "#ff9a3a"), phys=(0.5, 1.0, 1.0))


# ---- Circuit Pulse: a circuit board, gold traces and chips, with packets of light racing along the traces

CIRC_PAL = ["#021008", "#041c10", "#082e1a", "#0e4426", "#b08a2a", "#e8c050", "#3afff0", "#c0fffa", "#ffffff",
            "#141418", "#2a2a32"]


def circuit_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    w3_fill(cv, palette(levels(np.clip(0.4 + (w3_noise(cv, 3, 441, 2) - 0.5) * 0.4, 0, 1), 3, 0.4), CIRC_PAL[:3]))
    rng = np.random.default_rng(442)
    top = cape_top(cv) + 6
    paths = []
    for i in range(11):
        px_, py_ = 8 + rng.random() * (cv.w - 16), top
        pts = [(px_, py_)]
        while py_ < cv.h - 12:
            if rng.random() < 0.5:
                py_ = min(cv.h - 10, py_ + rng.integers(14, 40))
            else:
                d = rng.integers(10, 30) * (1 if rng.random() < 0.5 else -1)
                nx = float(np.clip(px_ + d, 6, cv.w - 6))
                py_ = min(cv.h - 10, py_ + abs(nx - px_))      # 45 degree bends
                px_ = nx
            pts.append((px_, py_))
        paths.append(pts)
    trace = pmask(cv, lambda d: [d.line(p, fill=255, width=2) for p in paths])
    put(cv, trace, "#b08a2a")
    for p in paths:
        for q in (p[0], p[-1]):
            put(cv, disc(cv, q[0], q[1], 3), "#e8c050")
            put(cv, disc(cv, q[0], q[1], 1.2), "#041c10")
    for cx_, cy_, w_, h_ in [(40, 90, 34, 24), (100, 150, 30, 30), (60, 200, 40, 18)]:
        chip = pmask(cv, lambda d: d.rectangle((cx_ - w_ / 2, cy_ - h_ / 2, cx_ + w_ / 2, cy_ + h_ / 2), fill=255))
        pins = grow(chip, 2) & ~chip & ((((x + y) // 3) % 2) == 0)
        put(cv, pins, "#e8c050")
        sprite(cv, chip, "#141418", hi="#2a2a32")
        put(cv, disc(cv, cx_ - w_ / 2 + 4, cy_ - h_ / 2 + 4, 1.5), "#3afff0", 0.6)
    # packets: each path carries two, travelling its whole length once per loop
    for i, p in enumerate(paths):
        seg = [math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(p, p[1:])]
        L = sum(seg)
        for j in range(2):
            d = ((ph + j / 2 + i * 0.137) % 1.0) * L
            for a, b, s in zip(p, p[1:], seg):
                if d <= s:
                    f = d / max(s, 1e-3)
                    qx, qy = a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f
                    put(cv, disc(cv, qx, qy, 3.2) & grow(trace, 1), "#3afff0", 0.8)
                    put(cv, disc(cv, qx, qy, 1.6), "#ffffff", 1.0)
                    break
                d -= s


w3_cape("circuit_pulse_cape", "Circuit Pulse Cape",
        "A circuit board of gold traces and chips, with packets of cyan light racing along every trace.",
        circuit_outer, CIRC_PAL, ("#041c10", "#0e4426", "#e8c050"), ("#082e1a", "#021008", "#3afff0"), phys=(0.6, 0.95, 0.9))


# ---- Fireworks Night: a city's rooftops below, shells bursting over them one after another in different colours

FW_PAL = ["#02030a", "#060a1c", "#0e1430", "#1a2248", "#0a0a12", "#ff3a5a", "#ffd23a", "#3aff9a", "#3ab4ff", "#d07aff",
          "#ffffff", "#ffe8a0", "#101a40", "#1a2858", "#283a78", "#3a5096", "#141420"]


def fireworks_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    w3_fill(cv, palette(levels(np.clip(v * 1.1, 0, 1), 4, 0.4), ["#101a40", "#1a2858", "#283a78", "#3a5096"]))
    roofs = y > cv.h * 0.86 - (np.floor(u * 7) % 3) * 8
    put(cv, roofs, "#141420")
    put(cv, roofs & ((x % 9) < 3) & ((y % 8) < 3) & (hash_noise(cv.h, cv.w, 451) > 0.5), "#ffe8a0", 0.5)
    cols = ["#ff3a5a", "#ffd23a", "#3aff9a", "#3ab4ff", "#d07aff"]
    rng = np.random.default_rng(452)
    for k in range(4):
        bx, by = 26 + rng.random() * (cv.w - 52), cv.h * (0.22 + rng.random() * 0.35)
        t = (ph * 2 + k / 4) % 1.0                       # each shell: rise 0..0.25, burst 0.25..1
        col = cols[k % len(cols)]
        if t < 0.25:
            yy = cv.h * 0.86 + (by - cv.h * 0.86) * (t / 0.25)
            put(cv, pmask(cv, lambda d: d.line([(bx, yy), (bx, yy + 10)], fill=255, width=1)), "#ffe8a0", 0.6)
            put(cv, disc(cv, bx, yy, 1.5), "#ffffff", 1.0)
        else:
            s = (t - 0.25) / 0.75
            R = 8 + 50 * (1 - (1 - s) ** 2)
            fade = 1 - s
            for j in range(18):
                a = j * math.tau / 18 + k
                for tail in range(3):
                    rr = R - tail * 4
                    if rr <= 0:
                        continue
                    px_, py_ = bx + rr * math.cos(a), by + rr * math.sin(a) + s * s * 12
                    put(cv, disc(cv, px_, py_, 2.4 - tail * 0.5), "#ffffff" if (s < 0.2 and tail == 0) else col,
                        fade * (1 - tail * 0.3))


w3_cape("fireworks_night_cape", "Fireworks Night Cape",
        "Shell after shell rises over the rooftops and bursts in red, gold, green, blue and violet.",
        fireworks_outer, FW_PAL, ("#060a1c", "#1a2248", "#ffd23a"), ("#0e1430", "#02030a", "#ff3a5a"), phys=(0.45, 1.1, 1.1))


# ---- Signal Lost: a broken broadcast: colour bars torn by sliding glitch bands, RGB split, a NO SIGNAL flicker

GL_PAL = ["#000000", "#ffffff", "#c8c8c8", "#ffe600", "#00f0ff", "#00e000", "#ff00e6", "#ff1a1a", "#1a1aff",
          "#141414", "#3a3a3a"]


def glitch_outer(cv):
    y, x, u, v = w3_grid(cv)
    f = int(round(cv.phase * W3_FRAMES)) % W3_FRAMES
    rng = np.random.default_rng(460 + f)
    bars = ["#c8c8c8", "#ffe600", "#00f0ff", "#00e000", "#ff00e6", "#ff1a1a", "#1a1aff"]
    idx = np.clip((u * 7).astype(int), 0, 6)
    w3_fill(cv, palette(idx, bars))
    low = v > 0.72
    put(cv, low & (((x // 20) % 2) == 0), "#141414")
    put(cv, low & (((x // 20) % 2) == 1), "#ffffff")
    put(cv, low & (v > 0.86), "#3a3a3a")
    # tear: a few bands slide sideways by a random amount this frame, one with the colours split
    for _ in range(rng.integers(2, 5)):
        y0 = rng.integers(cape_top(cv), cv.h - 10)
        hh = rng.integers(3, 14)
        sh = rng.integers(-40, 41)
        cv.arr[y0:y0 + hh] = np.roll(cv.arr[y0:y0 + hh], sh, 1)
        if rng.random() < 0.5:
            cv.arr[y0:y0 + hh, :, 0] = np.roll(cv.arr[y0:y0 + hh, :, 0], 4, 1)
    noise = hash_noise(cv.h, cv.w, 470 + f) > 0.97
    put(cv, noise, "#ffffff")
    if f % 8 in (3, 4):
        box = pmask(cv, lambda d: d.rectangle((24, cv.h * 0.42, cv.w - 24, cv.h * 0.56), fill=255))
        put(cv, box, "#000000")
        # NO SIGNAL as chunky pixel letters
        font = {"N": ["101", "111", "111", "101"], "O": ["111", "101", "101", "111"], "S": ["111", "100", "011", "111"],
                "I": ["111", "010", "010", "111"], "G": ["111", "100", "101", "111"], "A": ["010", "101", "111", "101"],
                "L": ["100", "100", "100", "111"], " ": ["000", "000", "000", "000"]}
        text = "NO SIGNAL"
        px_ = 3
        x0 = (cv.w - len(text) * 4 * px_) / 2
        y0 = cv.h * 0.49 - 2 * px_
        for i, ch in enumerate(text):
            for r_, row in enumerate(font[ch]):
                for c_, bit in enumerate(row):
                    if bit == "1":
                        xx, yy = x0 + (i * 4 + c_) * px_, y0 + r_ * px_
                        put(cv, pmask(cv, lambda d: d.rectangle((xx, yy, xx + px_ - 1, yy + px_ - 1), fill=255)), "#ffffff", 1.0)
    w3_glow(cv, np.ones(x.shape) * 0.25)


w3_cape("signal_lost_cape", "Signal Lost Cape",
        "A broken broadcast: colour bars torn apart by sliding glitches, colours splitting, NO SIGNAL flickering on.",
        glitch_outer, GL_PAL, ("#141414", "#3a3a3a", "#00f0ff"), ("#141414", "#000000", "#ff00e6"), phys=(0.5, 1.0, 1.0),
        edge=0.0)


# ---- Rainbow Wave: bold rainbow bands rolling diagonally down the cape like a flag in the wind

RBW_PAL = ["#ff3a4a", "#ff8a2a", "#ffd83a", "#4ad86a", "#3aa8ff", "#7a5aff", "#c05aff", "#ffffff", "#1a1020"]


def rainbow_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    s = v * 1.6 + u * 0.6 + 0.08 * np.sin(u * math.tau * 1.5 - T) - cv.phase
    band = np.floor((s % 1.0) * 7).astype(int)
    w3_fill(cv, palette(band, RBW_PAL[:7]))
    edge = np.abs(((s % 1.0) * 7) % 1 - 0.5) > 0.44
    put(cv, edge, "#ffffff", 0.3)
    shade = 0.5 + 0.5 * np.sin(u * math.tau * 1.5 - T)
    cv.arr[..., :3] *= (0.82 + 0.18 * shade)[..., None]
    w3_glow(cv, shade * 0.3)


w3_cape("rainbow_wave_cape", "Rainbow Wave Cape",
        "Bold rainbow bands roll down the cape in waves, rippling like a flag in the wind.",
        rainbow_outer, RBW_PAL, ("#1a1020", "#7a5aff", "#ffffff"), ("#3aa8ff", "#7a5aff", "#ffd83a"), phys=(0.38, 1.25, 1.2))


# ---- Lava Lamp: a chrome rocket lamp glowing in a dark room; wax blobs heat at the bottom, swell, rise, stretch,
# split and sink again through glowing liquid. Drawn round (the glass, liquid, wax and chrome are all shaded as
# cylinders and spheres), with a reflection streak down the glass and the lamp's light spilling round it.

LL_BG = ["#0c0618", "#140a26", "#1e0e36", "#2c1248", "#3e1858"]
LL_LIQ = ["#3a0a3a", "#5a0e4a", "#7e1656", "#a4225e", "#c8346a", "#e04e6e"]
LL_WAX = ["#9a1a12", "#d0300e", "#f05a10", "#ff8a1a", "#ffb83a", "#ffe07a", "#fff6c8"]
LL_CHROME = ["#1a1c24", "#3a3e4c", "#626878", "#8e95a6", "#c0c8d6", "#eef2f8"]
LL_PAL = LL_BG + LL_LIQ + LL_WAX + LL_CHROME + ["#ffffff"]


def ll_bands(v, cols):
    return palette(levels(np.clip(v, 0, 1), len(cols), 0.18), cols)


def lava_lamp_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    T = math.tau * ph
    top = cape_top(cv) / cv.h
    # the room: dark violet, lit warm from the lamp
    cx = 0.5
    glow_r = np.sqrt(((u - cx) / 0.62) ** 2 + ((v - 0.58) / 0.75) ** 2)
    w3_fill(cv, ll_bands(np.clip(1 - glow_r, 0, 1) * 1.05, LL_BG))
    # the lamp's outline in (u, v): cap, glass (narrow top, wide bottom), base (flaring)
    g0, g1 = top + 0.13, 0.78
    cap = (v >= top + 0.04) & (v < g0)
    base = (v >= g1) & (v < 0.975)
    glass = (v >= g0) & (v < g1)
    def half(vv):
        t = np.clip((vv - g0) / (g1 - g0), 0, 1)
        return 0.17 + 0.17 * t ** 0.9
    hw_cap = 0.08 + 0.09 * np.clip((v - top - 0.04) / (g0 - top - 0.04), 0, 1)
    hw_base = 0.34 - 0.06 * np.clip((v - g1) / 0.05, 0, 1) + 0.12 * np.clip((v - g1 - 0.05) / 0.145, 0, 1)
    hw = np.where(glass, half(v), np.where(cap, hw_cap, hw_base))
    xn = (u - cx) / np.maximum(hw, 1e-3)              # -1..1 across the lamp
    inside = (np.abs(xn) <= 1) & (cap | glass | base)
    round_ = np.sqrt(np.clip(1 - xn ** 2, 0, 1))         # cylinder normal facing us
    # liquid: darker at the curved edges, hotter (brighter) toward the bulb at the bottom
    gv = np.clip((v - g0) / (g1 - g0), 0, 1)
    liq = round_ * 0.7 + gv * 0.25 + 0.05 * np.sin(T + v * 9)
    lq = glass & inside
    cv.arr[lq, :3] = ll_bands(liq, LL_LIQ)[lq, :3]
    # wax: metaballs, each on its own slow loop (whole cycles per loop, so it repeats seamlessly)
    rng = np.random.default_rng(482)
    field = np.zeros(x.shape, np.float32)
    for i in range(9):
        k = 1 if i % 3 else 2
        off = rng.random()
        t = (ph * k + off) % 1.0
        rise = 0.5 - 0.5 * math.cos(math.tau * t)       # 0 at the bottom .. 1 at the top
        by = g1 - 0.06 - rise * (g1 - g0 - 0.12)
        speed = abs(math.sin(math.tau * t))
        bx = cx + (rng.random() - 0.5) * 0.2 + 0.025 * math.sin(T * k + i)
        r = 0.022 + rng.random() * 0.02
        sx, sy = 1.0 - 0.2 * speed, 1.0 + 0.45 * speed   # stretched tall while moving
        field += r * r / np.maximum(((u - bx) / sx) ** 2 + ((v - by) / sy * 0.62) ** 2, 1e-5)
    # a pool of wax always sitting on the warm bottom of the glass
    field += 0.0009 / np.maximum((v - g1) ** 2 * 4 + (u - cx) ** 2 * 0.25, 1e-5) * (v > g0)
    wax = (field > 1.0) & lq
    # shade the wax as soft spheres: bright core, darker rim; lit from the upper left
    lit = np.clip((field - 1.0) * 0.55, 0, 1)
    fu = np.roll(field, 2, 0)
    fl = np.roll(field, 2, 1)
    light = np.clip(0.5 + (field - fu) * 0.25 + (field - fl) * 0.12, 0, 1)
    wv = np.clip(lit * 0.65 + light * 0.35 + round_ * 0.15 - 0.05, 0, 1)
    cv.arr[wax, :3] = ll_bands(wv, LL_WAX)[wax, :3]
    rim = wax & grow(~wax, 1)
    put(cv, rim, "#9a1a12")
    # glass: a bright streak down the left, a thin one on the right, rim lines
    streak = lq & (xn > -0.72) & (xn < -0.5)
    cv.arr[streak, :3] = np.clip(cv.arr[streak, :3] * 0.7 + 0.3, 0, 1)
    put(cv, lq & (xn > 0.62) & (xn < 0.7), "#e04e6e")
    edge = lq & (np.abs(xn) > 0.9)
    cv.arr[edge, :3] *= 0.7
    # chrome cap and base: cylinders with sharp reflections and ridge lines
    for m in (cap & inside, base & inside):
        refl = np.clip(0.55 + 0.45 * np.sin(xn * 2.6 + 0.9), 0, 1) * (0.45 + 0.55 * round_)
        cv.arr[m, :3] = ll_bands(refl, LL_CHROME)[m, :3]
    ridge = (base & inside) & (np.abs(v - (g1 + 0.05)) < 0.006)
    put(cv, ridge, "#1a1c24")
    ring = inside & ((np.abs(v - g0) < 0.006) | (np.abs(v - g1) < 0.006))
    put(cv, ring, "#eef2f8")
    outline = grow(inside, 1) & ~inside
    put(cv, outline, "#0c0618")
    # light: wax glows hot, liquid softly, the chrome catches it
    halo = np.clip(1 - glow_r * 1.4, 0, 1) * 0.25 * (~inside)
    w3_glow(cv, np.where(wax, 0.55 + 0.45 * wv, np.where(lq, 0.3 + 0.3 * liq, halo)))


w3_cape("lava_lamp_cape", "Lava Lamp Cape",
        "A chrome rocket lava lamp glowing in a dark room: wax blobs swell, rise, stretch and sink through warm liquid.",
        lava_lamp_outer, LL_PAL, ("#1a1c24", "#8e95a6", "#ffb83a"), ("#2c1248", "#0c0618", "#ff8a1a"), phys=(0.5, 1.0, 1.0),
        edge=0.06)


# ---- Rose Window: a cathedral's stained glass rose window; sunlight sweeps across it, lighting each pane in turn

SG_PAL = ["#08060a", "#16121a", "#2a2430", "#c01a2a", "#ff4a5a", "#1a3ac0", "#4a7aff", "#e0a01a", "#ffd25a", "#1a8a4a",
          "#4ad87a", "#ffffff", "#7a1ab0", "#b04aff"]


def stained_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    cx, cy = cv.w / 2, cv.h * 0.48
    r, a = w3_polar(cv, cx, cy)
    w3_fill(cv, palette(levels(np.clip(0.4 - v * 0.2, 0, 1), 3, 0.4), SG_PAL[:3]))
    R = 66
    ring = np.floor(np.clip(r / R, 0, 0.999) * 4).astype(int)
    n = np.array([1, 8, 12, 16])[ring]
    sector = np.floor(((a + math.pi) / math.tau) * n + ring * 0.5).astype(int) % n
    pid = ring * 31 + sector * 7
    pane_cols = [("#c01a2a", "#ff4a5a"), ("#1a3ac0", "#4a7aff"), ("#e0a01a", "#ffd25a"), ("#1a8a4a", "#4ad87a"),
                 ("#7a1ab0", "#b04aff")]
    k = pid % 5
    # the sweep: a band of sunlight crossing diagonally once per loop
    sweep = np.exp(-(((u * 0.6 + v * 0.4) - (ph * 1.3 - 0.15)) / 0.11) ** 2)
    inside = r < R
    dark = palette(k, [c[0] for c in pane_cols])
    light = palette(k, [c[1] for c in pane_cols])
    # between sweeps single panes catch the light and glint in turn, so the window never stands still
    glint = np.cos(ph * math.tau * 2 + pid * 1.7) > 0.86
    lit = (sweep > 0.4) | glint
    cv.arr[inside & ~lit, :3] = dark[inside & ~lit, :3]
    cv.arr[inside & lit, :3] = light[inside & lit, :3]
    frac = np.clip(r / R, 0, 0.999) * 4
    lead = inside & ((np.abs(frac - np.round(frac)) < 0.05) |
                     (np.abs(((a + math.pi) / math.tau * n + ring * 0.5) % 1 - 0.5) > 0.47))
    put(cv, lead, "#16121a")
    put(cv, (r >= R) & (r < R + 5), "#2a2430")
    put(cv, (r >= R + 1) & (r < R + 2), "#8a8090")
    put(cv, disc(cv, cx, cy, 6), "#ffd25a", 0.9)
    w3_glow(cv, np.where(inside & ~lead, 0.25 + 0.75 * np.maximum(sweep, glint * 0.6), 0))


w3_cape("rose_window_cape", "Rose Window Cape",
        "A cathedral's stained glass rose window: a sweep of sunlight crosses it and every pane blazes as it passes.",
        stained_outer, SG_PAL + ["#8a8090"], ("#16121a", "#2a2430", "#ffd25a"), ("#2a2430", "#08060a", "#e0a01a"),
        phys=(0.6, 0.95, 0.9))


# ---- Meteor Shower: streaks of light falling diagonally across a deep starry sky, a few big ones with burning heads

MET_PAL = ["#02020a", "#060a1e", "#0e1436", "#1a2250", "#2a3a72", "#9ac8ff", "#ffffff", "#ffd27a", "#ff8a3a", "#c0d8ff", "#3a508e", "#4e68aa"]


def meteor_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    w3_fill(cv, palette(levels(np.clip(0.2 + v * 0.7 + (w3_noise(cv, 3, 491, 3) - 0.5) * 0.25, 0, 1), 5, 0.4), ["#0e1436", "#1a2250", "#2a3a72", "#3a508e", "#4e68aa"]))
    st = hash_noise(cv.h, cv.w, 492)
    tw = np.sin(st * 60 + math.tau * cv.phase * 2) > 0.3
    put(cv, (st > 0.992) & tw, "#ffffff")
    put(cv, (st > 0.985) & (st <= 0.992), "#9ac8ff")
    rng = np.random.default_rng(493)
    span = cv.h + cv.w
    for i in range(14):
        big = i < 3
        s0 = rng.random()
        t = (s0 + ph * (1 if big else 2)) % 1.0
        d = t * span * 1.2 - 60
        x0 = rng.random() * cv.w * 1.4
        hx, hy = x0 - d * 0.6, d
        L = 46 if big else 26
        tx, ty = hx + L * 0.6, hy - L
        put(cv, pmask(cv, lambda dd: dd.line([(tx, ty), (hx, hy)], fill=255, width=4 if big else 2)), "#9ac8ff", 0.8)
        put(cv, pmask(cv, lambda dd: dd.line([(hx + L * 0.3, hy - L * 0.5), (hx, hy)], fill=255, width=2 if big else 1)), "#ffffff", 0.9)
        if big:
            put(cv, disc(cv, hx, hy, 4), "#ff8a3a", 0.9)
            put(cv, disc(cv, hx, hy, 2.4), "#ffd27a", 1.0)


w3_cape("meteor_shower_cape", "Meteor Shower Cape",
        "Meteors streak across a deep starry sky, a few big ones burning gold as they fall.",
        meteor_outer, MET_PAL, ("#060a1e", "#2a3a72", "#9ac8ff"), ("#0e1436", "#02020a", "#ffd27a"), phys=(0.42, 1.1, 1.15))


# ---- Sandstorm: golden dunes under a hazy sun, sand streaming across in waves and the dunes' crests smoking

SAND_PAL = ["#3a2010", "#6a3a18", "#9a5e28", "#c88a3e", "#e8b45a", "#fcd88a", "#fff0c0", "#ffefb0", "#d07a2a", "#a85a20"]


def sandstorm_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    haze = np.clip(0.9 - v * 0.6, 0, 1)
    w3_fill(cv, palette(levels(haze, 4, 0.4), ["#c88a3e", "#e8b45a", "#fcd88a", "#fff0c0"]))
    put(cv, disc(cv, cv.w * 0.66, cv.h * 0.25, 18), "#fff0c0", 0.6)
    for k, (base, amp, fr, col, lit) in enumerate([(0.55, 0.06, 2.0, "#c88a3e", "#e8b45a"), (0.68, 0.07, 1.4, "#9a5e28", "#c88a3e"),
                                                   (0.82, 0.08, 1.1, "#6a3a18", "#9a5e28")]):
        crest = cv.h * (base - amp * np.sin(u * math.tau * fr + k * 1.3))
        dune = y > crest
        put(cv, dune, col)
        put(cv, dune & (y < crest + 3) & (np.cos(u * math.tau * fr + k * 1.3) > 0), lit)
        smoke = (y < crest) & (y > crest - 6) & (hash_noise(cv.h, cv.w, 500 + k) > 0.6)
        put(cv, np.roll(smoke, int(round(ph * cv.w * 2)) % cv.w, 1), "#fcd88a")
    streak = pnoise(cv.h, cv.w, 6, 503, 3, 0.5, aspect=6.0)
    s = np.roll(streak, int(round(ph * cv.w)) % cv.w, 1)
    put(cv, (s > 0.7) & (v < 0.62), "#fff0c0", 0.15)
    put(cv, (s > 0.66) & (s <= 0.7) & (v < 0.62), "#e8b45a")


w3_cape("sandstorm_cape", "Sandstorm Cape",
        "Golden dunes under a hazy desert sun, with sand streaming across in waves and smoking off every crest.",
        sandstorm_outer, SAND_PAL, ("#6a3a18", "#c88a3e", "#fff0c0"), ("#9a5e28", "#3a2010", "#e8b45a"), phys=(0.45, 1.05, 1.1))


# ---- Toxic Spill: radioactive green ooze bubbling and popping, a hazard stripe across the collar

TOX_PAL = ["#041004", "#0a2a08", "#145010", "#22801a", "#3ab42a", "#7aff3a", "#ccff8a", "#f6ffd8", "#ffd800", "#1a1a1a"]


def toxic_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    ooze = w3_noise(cv, 3, 511, 4, dy=ph * cv.h / 2, tile_h=cv.h // 2)
    w3_fill(cv, palette(levels(np.clip(ooze * 1.3 - 0.15, 0, 1), 6, 0.35), TOX_PAL[:6]))
    rng = np.random.default_rng(512)
    for i in range(24):
        x0, y0 = rng.random() * cv.w, cape_top(cv) + 30 + rng.random() * (cv.h - 40)
        t = (ph * (1 + i % 2) + i * 0.173) % 1.0
        R = 2 + 6 * t
        if t < 0.85:
            m = disc(cv, x0, y0, R)
            sprite(cv, m, "#3ab42a", line="#145010", hi="#ccff8a")
            put(cv, disc(cv, x0 - R * 0.35, y0 - R * 0.35, max(0.8, R * 0.25)), "#f6ffd8", 0.8)
        else:
            put(cv, w3_ring(cv, x0, y0, R + 1, R + 2.5), "#7aff3a", 0.8)
    top = cape_top(cv)
    band = (y >= top + 2) & (y < top + 14)
    put(cv, band, "#ffd800")
    put(cv, band & ((((x + y) - ph * 20) % 20) < 10), "#1a1a1a")
    w3_glow(cv, np.clip(ooze - 0.45, 0, 1) * 1.6)


w3_cape("toxic_spill_cape", "Toxic Spill Cape",
        "Radioactive green ooze bubbles and pops down the cape under a sliding hazard stripe.",
        toxic_outer, TOX_PAL, ("#1a1a1a", "#3a3a3a", "#ffd800"), ("#0a2a08", "#041004", "#7aff3a"), phys=(0.45, 1.05, 1.05))


# ---- Crystal Cave: towering violet and cyan crystals in a dark cave, glints running up their edges, glow pulsing

CRY_PAL = ["#04020c", "#0c0820", "#160e36", "#2a1a5a", "#4a2a8a", "#7a4ac8", "#b08aff", "#e8d8ff", "#1a8aa8",
           "#3ad8f0", "#b0f8ff", "#ffffff"]


def crystal_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    w3_fill(cv, palette(levels(np.clip(0.35 - np.abs(v - 0.6) * 0.5, 0, 1), 3, 0.4), CRY_PAL[:3]))
    rng = np.random.default_rng(521)
    for i in range(9):
        bx = 10 + i * (cv.w - 20) / 8 + rng.normal(0, 5)
        H = cv.h * (0.35 + rng.random() * 0.4)
        W = 9 + rng.random() * 9
        lean = rng.normal(0, 8)
        base = cv.h + 4
        tipx, tipy = bx + lean, base - H
        poly = [(bx - W, base), (bx - W + lean * 0.8, base - H * 0.82), (tipx, tipy), (bx + W + lean * 0.8, base - H * 0.82), (bx + W, base)]
        m = pmask(cv, lambda d: d.polygon(poly, fill=255))
        cyan = i % 3 == 1
        cols = ("#1a8aa8", "#3ad8f0", "#b0f8ff") if cyan else ("#4a2a8a", "#7a4ac8", "#b08aff")
        left = m & (x + 0.5 < bx + lean * (1 - (y - tipy) / H))
        put(cv, m, cols[0])
        put(cv, left, cols[1])
        put(cv, grow(m, 1) & ~m, "#0c0820")
        pulse = 0.5 + 0.5 * math.sin(T + i)
        g = (y - tipy) / H
        glint = m & (np.abs(g - ((cv.phase * 2 + i * 0.29) % 1.0)) < 0.04)
        put(cv, glint, cols[2], 1.0)
        w3_glow(cv, m * (0.2 + 0.3 * pulse))
    put(cv, disc(cv, cv.w * 0.5, cv.h * 0.3, 2), "#ffffff", 1.0)


w3_cape("crystal_cave_cape", "Crystal Cave Cape",
        "Towering violet and cyan crystals in a dark cave, glowing softly, with glints running up their edges.",
        crystal_outer, CRY_PAL, ("#0c0820", "#4a2a8a", "#b0f8ff"), ("#160e36", "#04020c", "#7a4ac8"), phys=(0.55, 1.0, 0.95))


# ---- Moonlit Sea: a full moon over calm night water, its long reflection shimmering in the swell

MOON_PAL = ["#02040c", "#060c1e", "#0c1832", "#14264a", "#1e3a66", "#e8f0ff", "#ffffff", "#9ab8e8", "#4a6aa0", "#2a3e70"]


def moonlit_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    hz = cv.h * 0.56
    w3_fill(cv, palette(levels(np.clip(v * 1.3, 0, 1), 5, 0.4), MOON_PAL[:5]))
    put(cv, (hash_noise(cv.h, cv.w, 531) > 0.992) & (y < hz), "#9ab8e8")
    mx, my = cv.w / 2, cv.h * 0.28
    put(cv, disc(cv, mx, my, 26), "#2a3e70", 0.3)
    put(cv, disc(cv, mx, my, 22), "#e8f0ff", 0.9)
    put(cv, disc(cv, mx - 6, my - 4, 5) | disc(cv, mx + 8, my + 6, 4) | disc(cv, mx + 3, my - 10, 3), "#9ab8e8", 0.6)
    sea = y >= hz
    put(cv, sea, "#060c1e")
    depth = np.clip((y - hz) / (cv.h - hz), 0, 1)
    swell = np.sin(y * 0.9 + np.sin(x * 0.12 + T) * 2 - T * 2)
    width = 10 + depth * 34
    glit = sea & (np.abs(x + 0.5 - mx) < width * (0.6 + 0.4 * swell)) & (swell > -0.2)
    put(cv, glit & (((y.astype(int) + int(cv.phase * 24)) % 3) != 0), "#9ab8e8", 0.5)
    put(cv, glit & (swell > 0.7), "#ffffff", 0.9)
    put(cv, sea & (np.abs(y - hz) < 1), "#4a6aa0")


w3_cape("moonlit_sea_cape", "Moonlit Sea Cape",
        "A full moon over calm night water, its long silver reflection shimmering in the swell.",
        moonlit_outer, MOON_PAL, ("#060c1e", "#1e3a66", "#e8f0ff"), ("#0c1832", "#02040c", "#9ab8e8"), phys=(0.42, 1.1, 1.1))
