# ---------------------------------------------------------------------------------------------- wave 3: more Angel capes
# Run inside build-cosmetics.py after 15_nines_cape.py, 17_album_capes.py and 18_angel_cape.py (their helpers are in
# scope).
#
# New capes in the style of the owner's own Angel 999 design: his wings, gold-to-violet 999, halo, crescent moon,
# purple butterflies and pink roses (all lifted from his painting) on a violet night, mixed with the ideas of the
# earlier 999 capes. The earlier capes themselves are left exactly as they are.

AN_MOON = (52, 52)                                  # the crescent moon, top left (design units)
AN_GLINT = (52, 338)                                # where the moonlight glints on the lake
AN_FRAMES = 12                                      # Heart and Vinyl: 12 frames at 32 texels a unit (the sharpest that fits)
AN_EK = 0.36                                        # the Angel 999 and wings: design units per painting px


# ---- 1. Angel Skyline: the Nines Forever scene at night in the Angel style. The hooded listener sits on a violet
# cloud above the city by the lake; the Angel 999 with its wings and halo fills the sky, the broken-heart
# constellation shines by the crescent moon, purple butterflies drift, roses grow along the foot.

def an_skyline_outer(cv):
    X, Y, S = tr_setup(cv)
    k = int(round(cv.phase * NF_FRAMES)) % NF_FRAMES
    ev = k - NF_CYCLE + 1 if k >= NF_CYCLE else 0
    t = (k if not ev else ev - 1) / NF_CYCLE
    T = math.tau * t
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    storm = 0.0
    flash = 0.0
    HZ = 336                                            # the horizon's height at the middle (design rows)
    sx_, sy_ = AN_GLINT
    # ---- the night sky of the Angel cape: deep violet at the top, a magenta-violet glow along the horizon, and
    # curtains of violet and pale-blue aurora rippling across it
    rgb = tr_vgrad(Y, S, ["#0a0420", "#110630", "#1a0b42", "#261056", "#34166a", "#47207e", "#5e2a90", "#7a389e",
                          "#9448a6"], 24, HZ)
    rs = np.sqrt((xs - sx_) ** 2 + ((ys - sy_) * 1.6) ** 2)
    tr_add(rgb, np.exp(-rs / 90) * 0.22, "#c060d0")
    for ai, (ay, amp, wl, col, k_, ph_) in enumerate([(120, 26, 0.018, "#9a5aff", 0.22, 0.0),
                                                       (170, 20, 0.024, "#7ab8ff", 0.12, 0.4),
                                                       (92, 18, 0.03, "#c07aff", 0.12, 0.7)]):
        cy_ = ay + amp * np.sin(xs * wl * math.tau / 2 + T + ph_ * math.tau)
        band = np.exp(-((ys - cy_) / 22) ** 2) * np.clip((ys - cy_ + 30) / 30, 0, 1)
        rays = 0.55 + 0.45 * np.sin(xs * 0.35 + 1.7 * np.sin(xs * 0.07 + T + ai) + T * 2)
        tr_add(rgb, band * rays * k_, col)
    # stars fading out towards the warm horizon, some with four-point sparkles
    rng = np.random.default_rng(1911)
    for i in range(110):
        px, py = rng.random() * 320, 24 + rng.random() * 230
        fade = np.clip(1 - (py - 60) / 200, 0, 1)
        br = rng.random() ** 2
        tw = 0.6 + 0.4 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
        d2 = (xs - px) ** 2 + (ys - py) ** 2
        core = np.exp(-d2 / (0.35 + br)) * (0.35 + 0.65 * br) * tw * fade
        tr_add(rgb, core, "#f4e8ff")
        if br > 0.5:
            sp = (np.exp(-np.abs(xs - px) * 2.5) * np.exp(-np.abs(ys - py) / (5 * br)) +
                  np.exp(-np.abs(ys - py) * 2.5) * np.exp(-np.abs(xs - px) / (5 * br))) * br * tw * fade
            tr_add(rgb, sp * 0.8, "#ffffff")
            glow(np.clip(core + sp, 0, 1), "#ffffff")
    # ---- the broken-heart constellation, upper left: a true heart curve traced in stars, split down a jagged crack
    # into two halves drifting a little apart, each joined by fine lines with a faint pink nebula inside. It beats
    # twice a loop (a soft double pulse) and a spark of light runs round each half's outline.
    hcx, hcy, hsz = 276, 52, 24
    beat_ph = (2 * t) % 1.0
    beat = math.exp(-((beat_ph - 0.08) / 0.05) ** 2) + 0.6 * math.exp(-((beat_ph - 0.26) / 0.05) ** 2)

    def hpt(th):
        return (16 * math.sin(th) ** 3 / 17, -(13 * math.cos(th) - 5 * math.cos(2 * th) - 2 * math.cos(3 * th)
                                              - math.cos(4 * th)) / 17)
    crack_n = [(0, -0.29), (0.09, -0.06), (-0.07, 0.17), (0.08, 0.4), (-0.05, 0.62), (0.04, 0.82), (0, 1.0)]
    halves = []
    for side in (1, -1):                                 # right half, then left
        th = [side * math.pi * k / 12 for k in range(1, 12)]  # the outline from the top notch round to the tip
        outline = [hpt(a) for a in th]
        ring = [crack_n[0]] + outline + [crack_n[-1]] + crack_n[-2:0:-1]
        rot, dx, dy = 0.07 * side, 3.0 * side, -1.0 if side > 0 else 1.0
        cr, sr = math.cos(rot), math.sin(rot)
        pts = []
        for x, y in ring:                              # turn each half about the tip, then push it out
            yy = y - 1.0
            pts.append((hcx + (x * cr - yy * sr) * hsz + dx, hcy + (x * sr + yy * cr + 1.0) * hsz + dy))
        halves.append((pts, len(outline) + 2))
    dmin = np.full(xs.shape, 1e9, np.float32)
    hot_l = np.zeros(xs.shape, np.float32)
    neb = np.zeros(xs.shape, np.float32)
    for hi_, (pts, n_out) in enumerate(halves):
        neb = np.maximum(neb, evc_poly_mask(cv, [[(x * S, y * S) for x, y in pts]]))
        L = len(pts)
        for li in range(L):
            (x0, y0), (x1, y1) = pts[li], pts[(li + 1) % L]
            vx, vy = x1 - x0, y1 - y0
            ln2 = vx * vx + vy * vy + 1e-6
            u = np.clip(((xs - x0) * vx + (ys - y0) * vy) / ln2, 0, 1)
            d = np.hypot(xs - x0 - u * vx, ys - y0 - u * vy)
            dmin = np.minimum(dmin, d)
            pos = ((t + hi_ * 0.5) % 1.0) * L - li         # the running spark, half a loop apart on each half
            hot = np.clip(1 - np.abs(pos - u) * 1.4, 0, 1) if -1 < pos < 2 else 0.0
            hot_l = np.maximum(hot_l, hot * np.exp(-(d / 0.9) ** 2))
    neb = evc_blur(neb, 4 * S)
    tr_add(rgb, neb * (0.16 + 0.12 * beat), "#ff6ab8")
    tr_add(rgb, evc_blur(neb, 10 * S) * (0.07 + 0.06 * beat), "#b05aff")
    line = np.exp(-(dmin / 0.45) ** 2)
    halo = np.exp(-(dmin / 2.2) ** 2)
    tr_add(rgb, line * (0.55 + 0.25 * beat), "#ffe0f4")
    tr_add(rgb, halo * (0.12 + 0.12 * beat), "#ff8ad0")
    tr_add(rgb, hot_l * 0.9, "#ffffff")
    glow(np.clip(line * (0.55 + 0.3 * beat) + hot_l, 0, 1), "#ffd0ee")
    for hi_, (pts, n_out) in enumerate(halves):
        for j, (px, py) in enumerate(pts):
            big = j in (0, 3, 6, n_out - 1)              # the notch, the lobe tops, the side and the tip shine most
            on_crack = j == 0 or j >= n_out - 1
            br = (1.0 if big else 0.7 if not on_crack else 0.5)
            tw = 0.75 + 0.25 * math.cos(math.tau * (2 * t + j * 0.23 + hi_ * 0.4))
            d2 = (xs - px) ** 2 + (ys - py) ** 2
            st = np.exp(-d2 / (0.9 + 0.7 * br)) * tw * br * (1 + 0.3 * beat)
            tr_add(rgb, st * 1.2, "#ffffff")
            tr_add(rgb, np.exp(-np.sqrt(d2) / 3.0) * 0.25 * tw * br, "#ffb8e4")
            if big:
                sp = (np.exp(-np.abs(xs - px) * 3) * np.exp(-np.abs(ys - py) / 4.5) +
                      np.exp(-np.abs(ys - py) * 3) * np.exp(-np.abs(xs - px) / 4.5)) * tw
                tr_add(rgb, sp * 0.7, "#ffffff")
                st = st + sp * 0.6
            glow(np.clip(st * 1.5, 0, 1), "#ffffff")
    # the painting's plus-shaped stars, twinkling in turn
    for (px, py, sz_, ph_) in [(22, 128, 7, 0.0), (130, 34, 6, 0.3), (196, 22, 8, 0.6), (306, 132, 6, 0.15),
                               (34, 236, 6, 0.45), (300, 222, 7, 0.8), (106, 112, 5, 0.9), (226, 262, 5, 0.25),
                               (150, 288, 5, 0.55), (20, 40, 5, 0.7)]:
        tw = 0.55 + 0.45 * math.cos(math.tau * (t + ph_))
        ag_plus_star(rgb, glow, xs, ys, S, px, py, sz_, tw)
    # ---- the crescent moon of the Angel cape, top left, lighting the clouds and the lake
    mo_rgb, mo_a, mo_e = ag_sprite_rgba("moon")
    tr_add(rgb, np.exp(-np.hypot(xs - AN_MOON[0], ys - AN_MOON[1]) / 30) * 0.22, "#ffe6b0")
    ag_place(rgb, glow, X, Y, S, mo_rgb * 1.08, mo_a, mo_a * 0.6, (mo_a.shape[1] / 2, mo_a.shape[0] / 2), AN_MOON,
             0.3, "#ffe6b0", halo=0.12)
    # ---- the 999 with angel wings and a halo, straight from the owner's Angel cape: the wings beat, the halo floats,
    # light sweeps across the gold-to-violet 999
    NX, NY = 160, 184
    e_rgb, e_a, e_em = ag_emblem(t)
    ag_place(rgb, glow, X, Y, S, e_rgb, e_a, e_em, (330, 430), (NX, NY), AN_EK, "#b070ff", halo=0.35)
    # violet and pink motes drifting up through the sky
    rngb = np.random.default_rng(1931)
    for j in range(22):
        bx0, ph, sz = rngb.random() * 320, rngb.random(), 0.8 + rngb.random() * 1.6
        life = (t + ph) % 1.0
        by = 60 + rngb.random() * 260 - life * 30
        bx = bx0 + 3 * math.sin(math.tau * (t + ph))
        al = math.sin(math.pi * life) * (0.35 + 0.4 * rngb.random())
        sl = av_win(xs, ys, S, bx - 6, by - 6, bx + 6, by + 6)
        if sl is None:
            continue
        d2 = (xs[sl] - bx) ** 2 + (ys[sl] - by) ** 2
        bok = np.zeros(xs.shape, np.float32)
        bok[sl] = np.exp(-(d2 / (sz * sz)) ** 2) * al
        tr_add(rgb, bok * 0.6, "#ff9ce8" if j % 2 else "#c9a0ff")
        glow(np.clip(bok * 0.8, 0, 1), "#ffb4f0" if j % 2 else "#d8a8ff")
    # ---- the owner's purple butterflies drifting across the sky, flapping
    rng = np.random.default_rng(1913)
    flies = [(28, 206, 42, "b1"), (296, 196, 40, "b2"), (70, 298, 32, "b3"), (234, 300, 30, "b1"),
             (124, 48, 26, "b3"), (302, 266, 26, "b3"), (24, 120, 26, "b2")]
    for i, (bx0, by0, sz, name) in enumerate(flies):
        ph = rng.random()
        if not sz:
            continue
        rx, ry = 4 + rng.random() * 4, 2 + rng.random() * 3
        bx = bx0 + math.cos(math.tau * (t + ph)) * rx
        by = by0 + math.sin(math.tau * (t + ph) * 2) * ry
        op = 0.74 + 0.26 * math.cos(math.tau * (2 * t + ph))
        ag_butterfly(rgb, glow, X, Y, S, name, bx, by, sz, op, 12 * math.sin(math.tau * (t + ph)))
    # sparkles shed by the cloud 999, drifting down and fading
    for j in range(16):
        ph = rng.random()
        life = (t + ph) % 1.0
        gx0 = NX - 40 + rng.random() * 80
        gy0 = NY + 30 + rng.random() * 30 + life * 22
        al = math.sin(math.pi * life) * (1 - storm)
        d2 = (xs - gx0 - 3 * math.sin(math.tau * (t + ph))) ** 2 + (ys - gy0) ** 2
        sp_ = np.exp(-d2 / 0.7) * al
        tr_add(rgb, sp_, "#ffe6b0" if j % 2 else "#e8c8ff")
        glow(np.clip(sp_, 0, 1), "#fff0d0")
    # ---- far below: a great lake at dusk, a city skyline on its shore against the sunset (stepped towers, two with
    # twin masts), windows coming on and twinkling, the city and the sun reflected in the water
    curve = HZ + ((xs - 160) / 160) ** 2 * 6
    ocean = ys > curve
    ov = np.clip((ys - curve) / 120, 0, 1)
    ocol = np.array([0.36, 0.2, 0.56])[None, None] * (1 - ov[..., None]) + np.array([0.07, 0.03, 0.18])[None, None] * ov[..., None]
    glint = np.exp(-((xs - sx_) / (14 + (ys - curve) * 0.6)) ** 2) * np.exp(-(ys - curve) / 70)
    shim = 0.75 + 0.25 * np.sin(ys * 1.3 + np.sin(xs * 0.09 + T) * 2 - T * 2)
    ocol = ocol + (glint * shim)[..., None] * np.array([1.0, 0.85, 0.62]) * 0.55
    rgb = np.where(ocean[..., None], ocol, rgb)
    city = np.zeros(X.shape, np.float32)
    lights = np.zeros(X.shape, np.float32)
    rng = np.random.default_rng(1931)
    towers = [(8, 9, 14), (18, 7, 20), (26, 10, 28), (37, 8, 18), (46, 11, 42, "twin"), (58, 7, 24), (66, 9, 33),
              (76, 6, 16), (83, 10, 50, "stepped"), (95, 8, 30), (104, 6, 22), (111, 9, 38, "taper"), (121, 7, 19),
              (129, 8, 26), (138, 6, 15), (146, 9, 22), (156, 7, 12)]
    for tw_ in towers:
        bx0, bw, bh = tw_[:3]
        kind = tw_[3] if len(tw_) > 3 else ""
        bx0 += 2
        base = HZ + 0.5
        m = (xs >= bx0) & (xs < bx0 + bw) & (ys >= base - bh) & (ys < base)
        if kind == "stepped":                       # set-backs as it rises, two masts on top
            m &= ~((ys < base - bh * 0.62) & ((xs < bx0 + 2) | (xs >= bx0 + bw - 2)))
            m &= ~((ys < base - bh * 0.84) & ((xs < bx0 + 3.5) | (xs >= bx0 + bw - 3.5)))
            for mx_ in (bx0 + 3.8, bx0 + bw - 4.8):
                m |= (np.abs(xs - mx_) < 0.45) & (ys >= base - bh - 9) & (ys < base - bh)
        elif kind == "taper":                       # narrowing to the top, two masts
            frac = np.clip((base - ys) / bh, 0, 1)
            m = (np.abs(xs - (bx0 + bw / 2)) < bw / 2 * (1 - 0.35 * frac)) & (ys >= base - bh) & (ys < base)
            for mx_ in (bx0 + bw / 2 - 1.6, bx0 + bw / 2 + 1.6):
                m |= (np.abs(xs - mx_) < 0.4) & (ys >= base - bh - 8) & (ys < base - bh)
        elif kind == "twin":
            m |= (np.abs(xs - (bx0 + bw / 2)) < 0.45) & (ys >= base - bh - 6) & (ys < base - bh)
        city = np.maximum(city, m.astype(np.float32))
        # windows: a few lit, some twinkling on and off
        for _ in range(int(bh * bw / 16)):
            wx, wy = bx0 + 1 + rng.random() * (bw - 2), base - 2 - rng.random() * (bh - 4)
            on = 0.55 + 0.45 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
            lights = np.maximum(lights, ((np.abs(xs - wx) < 0.5) & (np.abs(ys - wy) < 0.5)) * on * m)
    # mast-top lights blinking red
    for mx_, my_ in ((84 + 2 + 3.8, HZ - 59.5), (84 + 2 + 10 - 4.8, HZ - 59.5), (113 + 2 + 4.5 - 1.6, HZ - 46)):
        bl = (0.5 + 0.5 * math.cos(T * 2)) * np.exp(-((xs - mx_) ** 2 + (ys - my_) ** 2) / 0.8)
        tr_add(rgb, bl, "#ff5ad0")
        glow(np.clip(bl, 0, 1), "#ff5ad0")
    ccol_ = np.array([0.1, 0.05, 0.2])
    rgb = rgb * (1 - city[..., None]) + ccol_ * city[..., None]
    cb = evc_blur(city, 0.8 * S)
    cgy, cgx = np.gradient(cb)
    crim = np.clip(-(cgx * -1.0 + cgy * 0.2) * 5 / S, 0, 1) * city
    tr_lay(rgb, crim * 0.8, "#c89aff")
    tr_lay(rgb, lights, "#ffe6a8")
    glow(lights, "#ffe6a8")
    # the city in the water: its lights as broken vertical streaks
    hzr = int(HZ * S) + 1
    for yy in range(hzr, min(cv.h, hzr + int(40 * S))):
        d = yy - hzr
        sy0 = hzr - 1 - d
        if sy0 < 0:
            break
        sh_ = int(round(math.sin(yy * 0.9 + T * 2) * (0.5 + d * 0.05)))
        k_ = 0.45 * (1 - d / (40 * S))
        lr = np.roll(lights[sy0], sh_)
        rgb[yy] += lr[:, None] * np.array([1.0, 0.82, 0.6]) * k_
        cr = np.roll(city[sy0], sh_)
        rgb[yy] = rgb[yy] * (1 - cr[:, None] * 0.35 * (1 - d / (40 * S)))
    atm = np.exp(-np.abs(ys - curve) / 2.2) * (0.5 + 0.5 * np.exp(-np.abs(xs - sx_) / 90)) * (1 - city)
    tr_add(rgb, atm * 0.55, "#d890f0")
    glow(atm * 0.5, "#e0a8ff")
    # ---- the clouds: a back bank on the left by the sun, the big bank the figure sits on to the right, and a front
    # bank across the foot
    cols_back = ("#22134a", "#4a2e7e", "#7e5cb8", "#d07ae0", "#e2c4fa")
    cols_front = ("#1c1042", "#402a74", "#7458b0", "#dc84e6", "#e8ccfc")
    back = [(-10, 300, 26), (20, 292, 22), (48, 304, 18), (300, 290, 24), (330, 300, 26), (270, 304, 18)]
    big = [(210, 372, 30), (246, 356, 34), (286, 360, 32), (322, 352, 30), (180, 392, 30), (232, 392, 36),
           (276, 394, 34), (318, 390, 32), (204, 420, 34), (258, 424, 36), (310, 426, 34)]
    front = [(-6, 458, 30), (36, 470, 32), (80, 476, 30), (122, 482, 30), (164, 486, 28), (206, 480, 32),
             (250, 476, 34), (296, 470, 32), (336, 462, 30), (20, 500, 30), (110, 506, 32), (200, 506, 32),
             (290, 504, 32)]
    nf_cloud_bank(rgb, glow, X, Y, S, t, back, AN_MOON, cols_back, 1914, glow_k=0.2)
    nf_cloud_bank(rgb, glow, X, Y, S, t, big, AN_MOON, cols_front, 1915, glow_k=0.2)
    # ---- the figure: a young man seen from behind, sitting on the edge of the big cloud, hood up, legs dangling
    nf_figure(rgb, glow, cv, X, Y, S, t, night=True)
    # the front bank over the figure's legs and the foot of the cape
    nf_cloud_bank(rgb, glow, X, Y, S, t, front, AN_MOON, cols_front, 1916, glow_k=0.2)
    # ---- the Angel cape's pink roses on green vines, growing along the foot of the cape and out of the cloud by
    # the figure, with glowing motes rising out of them
    an_rose_vines(rgb, glow, cv, X, Y, S, t)
    # ---- a shooting star once a cycle, early in it, across the top right
    f = t * 2.0
    if f < 1 and not storm:
        hx_, hy_ = (150 + 150 * f), (30 + 40 * f)
        ux, uy = 150 / math.hypot(150, 40), 40 / math.hypot(150, 40)
        pxx, pyy = xs - hx_, ys - hy_
        along = -(pxx * ux + pyy * uy)
        across = np.abs(-pxx * uy + pyy * ux)
        tail = np.clip(1 - along / 90, 0, 1) * (along > -1.5) * np.exp(-across ** 2 / 1.0) * math.sin(math.pi * f)
        tr_add(rgb, tail * 1.6, "#f4e4ff")
        glow(np.clip(tail * 1.5, 0, 1), "#ffffff")
    f2 = (t - 0.55) * 2.4
    if 0 < f2 < 1 and not storm:
        hx_, hy_ = (120 - 110 * f2), (150 + 34 * f2)
        ux, uy = -110 / math.hypot(110, 34), 34 / math.hypot(110, 34)
        pxx, pyy = xs - hx_, ys - hy_
        along = -(pxx * ux + pyy * uy)
        across = np.abs(-pxx * uy + pyy * ux)
        tail = np.clip(1 - along / 50, 0, 1) * (along > -1.5) * np.exp(-across ** 2 / 0.6) * math.sin(math.pi * f2)
        tr_add(rgb, tail * 1.2, "#e8f0ff")
        glow(np.clip(tail * 1.5, 0, 1), "#ffffff")
    u, v2 = X / cv.w, Y / cv.h
    vg = np.clip(1 - ((u - 0.5) ** 2 * 1.1 + (v2 - 0.45) ** 2 * 0.6) * 1.0, 0.65, 1)
    rgb = rgb * vg[..., None]
    cv.arr[..., :3] = np.clip(rgb, 0, 1)
    cv.arr[..., 3] = 1
    glow.out(cv)


def an_rose_vines(rgb, glow, cv, X, Y, S, t, vines=None, roses=None, motes=None):
    """The Angel cape's roses on vines: green vines with pointed leaves swaying a little, the owner's own pink roses
    (cut from his painting) on them, and pink and violet motes rising out of them and fading."""
    xs, ys = X / S, Y / S
    T = math.tau * t
    if vines is None:
        vines = [[(-6, 500), (30, 486), (62, 496), (96, 478), (128, 492), (150, 512)],
                 [(326, 470), (296, 482), (268, 470), (240, 488), (212, 500), (190, 516)],
                 [(258, 372), (268, 360), (282, 352), (292, 344)]]
    if roses is None:
        roses = [("rose2", 48, 486, 0.34, 0.0), ("rose1", 120, 490, 0.3, 0.4), ("rose3", 250, 482, 0.34, 0.2),
                 ("rose4", 306, 464, 0.32, 0.7), ("rose4", 288, 344, 0.2, 0.5), ("rose1", 8, 470, 0.26, 0.9)]
    if motes is None:
        motes = [(40, 480), (110, 486), (250, 476), (300, 460), (286, 340), (180, 500)]
    vm = np.zeros(xs.shape, np.float32)
    lm = np.zeros(xs.shape, np.float32)
    for vi, pts in enumerate(vines):
        sw = [(x + 1.2 * math.sin(T + vi + y * 0.05), y + 0.8 * math.cos(T + vi * 1.3 + x * 0.04)) for x, y in pts]
        sm = []
        for k in range(len(sw) - 1):                    # smooth it: a Catmull-Rom curve through the points
            p0, p1, p2, p3 = sw[max(k - 1, 0)], sw[k], sw[k + 1], sw[min(k + 2, len(sw) - 1)]
            for q in range(6):
                u = q / 6
                u2, u3 = u * u, u * u * u
                sm.append(tuple(0.5 * ((2 * p1[i]) + (-p0[i] + p2[i]) * u + (2 * p0[i] - 5 * p1[i] + 4 * p2[i] - p3[i]) * u2
                                       + (-p0[i] + 3 * p1[i] - 3 * p2[i] + p3[i]) * u3) for i in (0, 1)))
        sm.append(sw[-1])
        vm = np.maximum(vm, av_stroke(xs, ys, S, sm, 2.2, soft=1.2))
        for k in range(2, len(sm) - 1, 4):              # a leaf every few steps, on alternate sides
            (x0, y0), (x1, y1) = sm[k - 1], sm[k + 1]
            ang = math.atan2(y1 - y0, x1 - x0) + (1 if k % 8 < 4 else -1) * 0.9 + 0.12 * math.sin(T + k)
            lx, ly = sm[k][0] + math.cos(ang) * 4.2, sm[k][1] + math.sin(ang) * 4.2
            ca, sa = math.cos(ang), math.sin(ang)
            sl = av_win(xs, ys, S, lx - 7, ly - 7, lx + 7, ly + 7)
            if sl is None:
                continue
            u = (xs[sl] - lx) * ca + (ys[sl] - ly) * sa
            v = -(xs[sl] - lx) * sa + (ys[sl] - ly) * ca
            w_ = 2.2 * np.clip(1 - (u / 4.6) ** 2, 0, 1) ** 0.8
            sub = lm[sl]
            sub[...] = np.maximum(sub, np.clip((w_ - np.abs(v)) * S * 0.8 + 0.5, 0, 1) * (np.abs(u) < 4.8))
    edge = np.clip(evc_blur(np.maximum(vm, lm), 0.8 * S) * 1.6, 0, 1)
    tr_lay(rgb, edge * 0.85, "#0e1a14")
    tr_lay(rgb, vm, "#2e6a48")
    tr_lay(rgb, lm, "#3f8a58")
    gy_, gx_ = np.gradient(evc_blur(lm, 0.6 * S))
    tr_lay(rgb, np.clip(-gy_ * 4 / S, 0, 1) * lm * 0.6, "#8ad08a")
    for name, rx, ry, k, ph in roses:
        r_rgb, r_a, _ = ag_sprite_rgba(name)
        sc = k * (1 + 0.02 * math.sin(T + ph * math.tau))
        ag_place(rgb, glow, X, Y, S, r_rgb * 1.05, r_a, r_a * 0.25, (r_a.shape[1] / 2, r_a.shape[0] / 2), (rx, ry), sc,
                 "#ff6ad0", halo=0.14)
    mot = np.zeros(xs.shape, np.float32)
    mcol = np.zeros(xs.shape + (3,), np.float32)
    for i, (mx, my) in enumerate(motes):
        for j in range(2):
            ph = (i * 0.37 + j * 0.5) % 1.0
            f = (t + ph) % 1.0
            yy = my - 60 * f
            xx = mx + (j * 2 - 1) * 6 + 3 * math.sin(math.tau * (f * 1.5 + ph))
            fade = math.sin(math.pi * f) ** 1.5
            sl = av_win(xs, ys, S, xx - 4, yy - 4, xx + 4, yy + 4)
            if sl is None:
                continue
            m = np.zeros(xs.shape, np.float32)
            m[sl] = np.exp(-((xs[sl] - xx) ** 2 + (ys[sl] - yy) ** 2) / 1.3) * fade
            mcol[m > mot] = hexc("#ff9ce8" if (i + j) % 2 else "#d8a8ff")[:3]
            mot = np.maximum(mot, m)
    rgb[...] = rgb * (1 - mot[..., None]) + mcol * mot[..., None]
    tr_add(rgb, evc_blur(mot, 2.5 * S) * 0.5, "#e090ff")
    glow(np.clip(mot * 1.3, 0, 1), "#ffc0f0")





# ---- 2. Angel Drift: the owner's road-to-the-moon painting at night. The blue car drifts round the bend in moonlit
# smoke that rises and writes 999 in the sky, and the 999 becomes his Angel 999 with its wings and halo before it
# breaks up into purple butterflies; the marigolds are rose pink, roses grow at the foot, fireworks burst in gold and
# violet.

def an_drift_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    rgb = av_art("angel-road-night.png", cv.w, cv.h)
    base = rgb.copy()
    # the moon turning into a globe for a moment: faint meridians and parallels glowing across it while the 999 holds
    moon = np.clip(((base[..., 0] > 0.78) & (base[..., 1] > 0.7) & (base[..., 2] > 0.45) & (ys < 330)).astype(np.float32), 0, 1)
    # the moon glows in the night and lights the sky round it
    mr = np.hypot(xs - 153, ys - 318)
    tr_add(rgb, np.exp(-np.clip(mr - 150, 0, None) / 26) * (1 - moon) * np.clip((300 - ys) / 40, 0, 1) * 0.22,
           "#ffd9a0")
    glow(moon * 0.1, "#fff0c8")
    mcx, mcy, mR = 153.0, 318.0, 152.0
    gdx, gdy = (xs - mcx) / mR, (ys - mcy) / mR
    gr = np.clip(gdx * gdx + gdy * gdy, 0, 1)
    gz = np.sqrt(1 - gr)
    lat = np.arcsin(np.clip(gdy, -1, 1))
    lon = np.arctan2(gdx, gz + 1e-6) + math.tau / 8 * t                # turns one meridian-gap a loop: seamless
    lines = np.maximum(np.exp(-((np.modf(lon / (math.tau / 8) + 10)[0] - 0.5) * 2 * 0.5 * 8 / (1 + 0 * gz) / 0.06) ** 2)
                       * 0 + np.exp(-(np.abs(np.sin(lon * 4)) * mR * gz / 1.1) ** 2),
                       np.exp(-(np.abs(np.sin(lat * 6)) * mR / 1.3) ** 2))
    globe_a = 0.0
    av_globe = [moon * lines * gz]
    # road lettering, painted on the road in worn white: NO VANITY near you, THE ABYSS out by the bend
    for txt, cx_, cy_, hh, rot, sq in (("NO VANITY", 96, 474, 15, 0.52, 0.55), ("THE ABYSS", 140, 372, 10, 0.3, 0.5)):
        tm = av_text_mask(cv, txt, cx_, cy_, hh, rot, sq)
        tr_lay(rgb, tm * (0.55 + 0.35 * nf_clouds(X, Y, S, 0.0, 517, 20, 0)), "#f4efe8")
    # fireworks in the painting's own white strokes, each bursting once a loop at its own time
    for i, (fx, fy, fr, ph) in enumerate([(60, 56, 24, 0.0), (262, 48, 20, 0.33), (34, 300, 18, 0.66),
                                          (296, 186, 20, 0.15), (40, 170, 14, 0.5)]):
        p = (t + ph) % 1.0
        if p > 0.7:
            continue
        q = p / 0.7
        rr = fr * (0.3 + 0.7 * math.sqrt(q))
        fade = (1 - q) ** 1.3
        m = np.zeros(xs.shape, np.float32)
        for k in range(12):
            a = k * math.tau / 12 + i
            m = np.maximum(m, av_stroke(xs, ys, S, [(fx + rr * 0.45 * math.cos(a), fy + rr * 0.45 * math.sin(a)),
                                                    (fx + rr * math.cos(a), fy + rr * math.sin(a) + 3 * q)], 1.4))
        fc = ("#ffd98a", "#d8a8ff", "#ff9ce8")[i % 3]
        tr_lay(rgb, m * fade * 0.9, fc)
        glow(m * fade, fc)
    rng = np.random.default_rng(321)
    for i in range(40):
        px, py = rng.random() * 320, rng.random() * 150
        tw = 0.5 + 0.5 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
        sl = av_win(xs, ys, S, px - 4, py - 4, px + 4, py + 4)
        if sl is None:
            continue
        tr_add(rgb[sl], np.exp(-((xs[sl] - px) ** 2 + (ys[sl] - py) ** 2) / 0.5) * tw * 0.6, "#f4e8ff")
    # and the Angel cape's plus-shaped stars
    for (px, py, sz_, ph_) in [(24, 24, 7, 0.0), (292, 30, 7, 0.35), (300, 120, 6, 0.6), (18, 128, 6, 0.8),
                               (112, 16, 5, 0.2), (214, 14, 5, 0.5), (276, 160, 5, 0.1), (40, 196, 5, 0.7)]:
        ag_plus_star(rgb, glow, xs, ys, S, px, py, sz_, 0.55 + 0.45 * math.cos(math.tau * (t + ph_)))
    smoke_c = np.asarray(hexc("#d6c6f0")[:3])                # moonlit smoke
    nz = nf_clouds(X, Y, S, t, 515, 7, 30)

    def smoke(a):
        a = np.clip(a, 0, 1) * (0.55 + 0.45 * nz)
        rgb[...] = rgb * (1 - a[..., None]) + smoke_c * a[..., None]

    # the tyre smoke rises off the bend in a stream that curls up into the sky and fills in each 9 from the bottom,
    # one after another; the 999 holds, billowing, then breaks up and drifts away
    nm = nf_digits(cv, cv.w / 2, 112 * S, 70 * S, -2 * S, [180, 180, 180])
    cols_on = np.nonzero(nm.max(0) > 0.3)[0]
    rows_on = np.nonzero(nm.max(1) > 0.3)[0]
    gx0, gx1 = cols_on.min() / S, cols_on.max() / S
    gy0, gy1 = rows_on.min() / S, rows_on.max() / S
    dw = (gx1 - gx0) / 3
    digit = np.clip(((xs - gx0) / dw).astype(np.int32), 0, 2)
    up = np.clip((gy1 - ys) / (gy1 - gy0), 0, 1)                       # 0 at the bottom of the digits, 1 at the top
    P = float(np.clip((t - 0.08) / 0.5, 0, 1)) * 1.45                  # how far the filling has got
    puff0 = nz * 0.6 + nf_clouds(X, Y, S, t, 516, 14, -20) * 0.4
    fill_ = np.clip((P - (digit * 0.3 + (up + (puff0 - 0.5) * 0.35) * 0.62)) / 0.16, 0, 1)
    fade = float(np.clip((t - 0.78) / 0.2, 0, 1))                        # breaking up at the end of the loop
    puff = puff0
    body = evc_blur(nm, 2.4 * S) * 0.75 + evc_blur(nm, 6 * S) * 0.45
    erode = np.clip((puff - fade * 1.1 + 0.25) * 3, 0, 1)
    nine = body * fill_ * erode
    if fade > 0:
        nine = np.roll(nine, -int(7 * S * fade), axis=0)
    smoke(nine * 1.05 * (1 - 0.85 * float(np.clip((P - 1.15) / 0.25, 0, 1))))
    glow(np.clip(nine, 0, 1) * 0.3, "#ffe8f2")
    whole = float(np.clip((P - 1.15) / 0.25, 0, 1)) * (1 - fade)       # the 999 is complete
    if whole > 0.01:
        # the smoke 999 turns into the owner's Angel 999: gold-to-violet, its wings beating and its halo floating
        e_rgb, e_a, e_em = ag_emblem(t)
        ew = whole * (1 - fade)
        ag_place(rgb, glow, X, Y, S, e_rgb, e_a * ew, e_em * ew, (330, 430), (160, 116), 0.3, "#b070ff",
                 halo=0.3 * ew)
        # and the moon shows the WRLD for a moment
        ga = av_globe[0] * whole * 0.42
        tr_add(rgb, ga, "#ffffff")
        glow(np.clip(ga * 2, 0, 1), "#fff6e0")
    # as it breaks up, the smoke turns into butterflies that flutter up and away
    bf = float(np.clip((t - 0.74) / 0.06, 0, 1))
    if bf > 0:
        rngb = np.random.default_rng(9)
        ptsb = np.argwhere(nm > 0.6)
        for k in range(16):
            py_, px_ = ptsb[int(rngb.random() * len(ptsb))] / S
            q = float(np.clip((t - 0.74) / 0.26, 0, 1))
            ang = -math.pi / 2 + (rngb.random() - 0.5) * 2.2
            dist = 70 * q ** 1.3 * (0.6 + 0.6 * rngb.random())
            bx_ = px_ + math.cos(ang) * dist + 4 * math.sin(math.tau * (3 * q + rngb.random()))
            by_ = py_ + math.sin(ang) * dist
            al = bf * (1 - q) ** 0.8
            op = 0.5 + 0.5 * math.cos(math.tau * (6 * q + rngb.random()))
            ag_butterfly(rgb, glow, X, Y, S, ("b1", "b2", "b3")[k % 3], bx_, by_, 22 + 8 * rngb.random(),
                         0.6 + 0.4 * op, 17 * math.sin(math.tau * q + k), alpha=al)
    # the stream feeding it: from the bend, curling up to the bottom of the 9 being filled
    cur = min(int(P / 0.3), 2) if P < 1.45 else 2
    if t < 0.7:
        tx_ = gx0 + dw * (cur + 0.55)
        ty_ = gy1 - (gy1 - gy0) * float(np.clip((P - cur * 0.3) / 0.62, 0, 1)) * 0.6
        strength = float(np.clip(t / 0.08, 0, 1)) * float(np.clip((0.7 - t) / 0.12, 0, 1))
        pts = []
        for k in range(28):
            f = k / 27
            bx_ = 172 + (tx_ - 172) * f ** 1.6 + 16 * math.sin(f * math.pi * 1.5 + math.tau * t) * (1 - f) * f * 2
            by_ = 300 + (ty_ - 300) * f
            pts.append((bx_, by_))
        col_ = np.zeros(xs.shape, np.float32)
        for k in range(len(pts) - 1):
            f = k / 27
            col_ = np.maximum(col_, av_stroke(xs, ys, S, [pts[k], pts[k + 1]], 34 - 18 * f, soft=14))
        smoke(col_ * (0.3 + 0.7 * puff) * strength * 0.9)
    # skid marks round the bend
    for side in (-1, 1):
        pts = []
        for k in range(24):
            x_, y_, sc_, tl_ = av_road_pose(k / 23 * 0.55)
            pts.append((x_ + side * 30 * sc_ * math.cos(tl_), y_ + 8 * sc_ + side * 30 * sc_ * math.sin(tl_)))
        tr_lay(rgb, av_stroke(xs, ys, S, pts, 3.0, soft=2.5) * 0.2, "#3a2a34")
    # a smoke bank hanging at the bend, and puffs pouring off the tyres behind the car
    bank = np.exp(-(((xs - 170 - 6 * math.sin(math.tau * t)) / 52) ** 2 + ((ys - 304) / 24) ** 2))
    smoke(bank * 1.1)
    for k in range(18):
        tau_ = t - (k + 1) * 0.03
        x_, y_, sc_, tl_ = av_road_pose(AV_CAR_U * (tau_ % 1.0))
        age = (k + 1) * 0.03
        heat = 1.0 if AV_CAR_U * (tau_ % 1.0) < 0.45 else 0.22                # thickest while it slides round the bend
        if tau_ < 0:
            continue
        for side in (-1, 1):
            px_ = x_ + side * 30 * sc_ + side * 18 * age * 4
            py_ = y_ + 6 * sc_ - 40 * age
            r_ = (6 + 80 * age) * (0.5 + 0.5 * sc_)
            sl = av_win(xs, ys, S, px_ - r_ * 1.6, py_ - r_ * 1.6, px_ + r_ * 1.6, py_ + r_ * 1.6)
            if sl is None:
                continue
            a = np.exp(-((xs[sl] - px_) ** 2 + (ys[sl] - py_) ** 2) / (r_ * r_)) * 0.95 * heat * (1 - age / 0.56)
            a = np.clip(a, 0, 1) * (0.55 + 0.45 * nz[sl]) * min(1.0, max(0.35, 1.35 - 0.5 * sc_))
            sub = rgb[sl]
            sub[...] = sub * (1 - a[..., None]) + smoke_c * a[..., None]
    # the car, cut out of the painting, drifting down the road toward you
    # Motion blur: the game cross-fades one frame into the next, so a car drawn sharp at two places reads as two cars.
    # Each frame averages the car over its own slice of time (a shutter as long as the frame), so the cross-fade
    # joins the slices into one smooth movement. Far away the car barely moves and stays sharp.
    spr = av_art_rgba("tpne-car.png")
    cx_, cy_ = 307.0, 198.0                              # the car's middle in the sprite
    nsub = 7
    acc = np.zeros((cv.h, cv.w, 4), np.float32)
    for q in range(nsub):
        tq = t + ((q + 0.5) / nsub - 0.5) * 0.55 / 16.0      # shutter a bit over half a frame
        x_, y_, sc_, tl_ = av_road_pose(AV_CAR_U * (tq % 1.0))
        k_ = sc_ * S / 4.0                               # sprite pixels -> texels (painting 1280 px = 320 units)
        ca, sa = math.cos(tl_), math.sin(tl_)
        a_, b_ = ca / k_, sa / k_                        # inverse affine: canvas texel -> sprite pixel
        d_, e_ = -sa / k_, ca / k_
        tx, ty = x_ * S, y_ * S
        c_ = cx_ - a_ * tx - b_ * ty
        f_ = cy_ - d_ * tx - e_ * ty
        w_ = np.asarray(spr.transform((cv.w, cv.h), Image.AFFINE, (a_, b_, c_, d_, e_, f_),
                                      resample=Image.BICUBIC), np.float32) / 255.0
        # it drives out of shot near the camera instead of popping back to the bend
        fo = 1.0 - min(max(((tq % 1.0) - 0.8) / 0.17, 0.0), 1.0)
        w_[..., 3] *= fo
        w_[..., :3] *= w_[..., 3:]
        acc += w_
    acc /= nsub
    wa = acc.copy()
    wa[..., :3] = acc[..., :3] / np.maximum(acc[..., 3:], 1e-4)
    x_, y_, sc_, tl_ = av_road_pose(AV_CAR_U * t)
    sh = evc_blur(wa[..., 3], 3 * S)                                    # a soft shadow under it
    sh = np.roll(sh, int(5 * S * sc_), axis=0)
    tr_lay(rgb, sh * 0.4, "#140a24")
    wa[..., :3] *= np.array([0.74, 0.72, 0.9], np.float32)            # in the moonlight
    rgb[...] = rgb * (1 - wa[..., 3:]) + wa[..., :3] * wa[..., 3:]
    # the owner's roses growing at the foot of the field, and his purple butterflies over it
    an_rose_vines(rgb, glow, cv, X, Y, S, t,
                  vines=[[(326, 486), (298, 494), (268, 486), (244, 500), (226, 518)]],
                  roses=[("rose3", 300, 480, 0.3, 0.2), ("rose1", 252, 494, 0.24, 0.6), ("rose4", 320, 440, 0.22, 0.4)],
                  motes=[(300, 470), (252, 486), (318, 430)])
    for i, (bx_, by_, sz, ph) in enumerate([(262, 412, 34, 0.1), (300, 376, 30, 0.45), (232, 452, 28, 0.75),
                                             (24, 394, 26, 0.3)]):
        cx_ = bx_ + 9 * math.cos(math.tau * (t + ph))
        cy_ = by_ + 6 * math.sin(math.tau * (2 * t + ph))
        op = 0.74 + 0.26 * math.cos(math.tau * (2 * t + ph))
        ag_butterfly(rgb, glow, X, Y, S, ("b1", "b2", "b3")[i % 3], cx_, cy_, sz, op, 15 * math.sin(math.tau * (t + ph)))
    av_finish(cv, rgb, glow, X, Y, vig=0.85)




# ---- the Angel cape's night, shared by the next capes: deep violet sky with aurora, twinkling plus-shaped stars,
# the crescent moon top left, and soft violet mist clouds drifting low.

def an_night(rgb, glow, X, Y, S, t, moon=(54, 52)):
    xs, ys = X / S, Y / S
    T = math.tau * t
    rgb[...] = tr_vgrad(Y, S, ["#0a0420", "#120832", "#1c0c46", "#28125a", "#34186c", "#3e1e78", "#3a1a70", "#2c1258",
                               "#1e0c40"], 0, 512)
    for ai, (ay, amp, wl, col, k_, ph_) in enumerate([(110, 24, 0.018, "#9a5aff", 0.2, 0.0),
                                                       (170, 18, 0.024, "#7ab8ff", 0.1, 0.4),
                                                       (80, 16, 0.03, "#c07aff", 0.1, 0.7)]):
        cy_ = ay + amp * np.sin(xs * wl * math.tau / 2 + T + ph_ * math.tau)
        band = np.exp(-((ys - cy_) / 22) ** 2) * np.clip((ys - cy_ + 30) / 30, 0, 1)
        rays = 0.55 + 0.45 * np.sin(xs * 0.35 + 1.7 * np.sin(xs * 0.07 + T + ai) + T * 2)
        tr_add(rgb, band * rays * k_, col)
    # mist clouds: two drifting fbm layers, lit violet from above
    c1 = nf_clouds(X, Y, S, t, 2101, 7, 14)
    c2 = nf_clouds(X, Y, S, t, 2102, 12, -10)
    low = np.clip((ys - 330) / 120, 0, 1)
    mist = evc_blur(np.clip((c1 * 0.7 + c2 * 0.5 - 0.55) * 2.2, 0, 1) * low, 3 * S)
    gy_ = np.gradient(evc_blur(mist, 4 * S), axis=0)
    tr_lay(rgb, mist * 0.5, "#4a2e7a")
    tr_add(rgb, np.clip(-gy_ * 14 / S, 0, 1) * mist * 0.5, "#b88ae8")
    rng = np.random.default_rng(2103)
    for i in range(70):
        px, py = rng.random() * 320, rng.random() * 400
        br = rng.random() ** 2
        tw = 0.6 + 0.4 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
        sl = av_win(xs, ys, S, px - 3, py - 3, px + 3, py + 3)
        if sl is None:
            continue
        tr_add(rgb[sl], np.exp(-((xs[sl] - px) ** 2 + (ys[sl] - py) ** 2) / (0.3 + br)) * (0.3 + 0.7 * br) * tw,
               "#f4e8ff")
    for (px, py, sz_, ph_) in [(22, 128, 7, 0.0), (130, 30, 6, 0.3), (210, 22, 8, 0.6), (300, 110, 7, 0.15),
                               (28, 300, 6, 0.45), (298, 300, 7, 0.8), (110, 120, 5, 0.9), (240, 70, 5, 0.25),
                               (290, 30, 6, 0.55), (60, 230, 5, 0.7), (264, 380, 5, 0.35), (48, 390, 5, 0.05)]:
        ag_plus_star(rgb, glow, xs, ys, S, px, py, sz_, 0.55 + 0.45 * math.cos(math.tau * (t + ph_)))
    mo_rgb, mo_a, _ = ag_sprite_rgba("moon")
    tr_add(rgb, np.exp(-np.hypot(xs - moon[0], ys - moon[1]) / 30) * 0.2, "#ffe6b0")
    ag_place(rgb, glow, X, Y, S, mo_rgb * 1.08, mo_a, mo_a * 0.6, (mo_a.shape[1] / 2, mo_a.shape[0] / 2), moon, 0.3,
             "#ffe6b0", halo=0.12)


AN_BOTTOM_VINES = [[(-6, 498), (30, 484), (62, 494), (96, 476), (128, 490), (150, 512)],
                   [(326, 468), (296, 480), (268, 468), (240, 486), (212, 498), (190, 516)]]
AN_BOTTOM_ROSES = [("rose2", 48, 486, 0.34, 0.0), ("rose1", 120, 490, 0.3, 0.4), ("rose3", 250, 482, 0.34, 0.2),
                   ("rose4", 306, 464, 0.32, 0.7), ("rose1", 8, 470, 0.26, 0.9), ("rose4", 184, 500, 0.24, 0.3)]
AN_BOTTOM_MOTES = [(40, 480), (110, 486), (250, 476), (300, 460), (180, 496), (14, 464)]


def an_heart(rgb, glow, xs, ys, S, t, cx, cy, size, cell):
    """A big pixel-art heart in the painting's chunky style, broken down a jagged crack: the halves drift apart and
    back once a loop, and when they meet the crack fills with light (mended for a moment). size = half its width."""
    T = math.tau * t
    gap = 3.2 * (0.5 + 0.5 * math.cos(T))                 # 0 = closed at mid-loop
    mend = math.exp(-((t - 0.5) / 0.09) ** 2)
    crack = [(0.0, -0.32), (0.12, -0.1), (-0.1, 0.12), (0.1, 0.34), (-0.06, 0.56), (0.04, 0.78), (0.0, 1.05)]
    cxs = np.array([p[0] for p in crack])
    cys = np.array([p[1] for p in crack])
    out_a = np.zeros(xs.shape, np.float32)
    out_c = np.zeros(xs.shape + (3,), np.float32)
    sl = av_win(xs, ys, S, cx - size * 1.6, cy - size * 1.4, cx + size * 1.6, cy + size * 1.6)
    if sl is None:
        return
    X_, Y_ = xs[sl], ys[sl]
    for side in (-1, 1):
        rot = -0.06 * side * (0.5 + 0.5 * math.cos(T))
        ox = side * gap
        # each half's own grid: shift, turn about the tip, then snap to the pixel cells
        u0, v0 = X_ - cx - ox, Y_ - cy
        cr, sr = math.cos(rot), math.sin(rot)
        tipy = size * 1.0
        u = u0 * cr - (v0 - tipy) * sr
        v = u0 * sr + (v0 - tipy) * cr + tipy
        uq = (np.floor(u / cell) + 0.5) * cell
        vq = (np.floor(v / cell) + 0.5) * cell
        hx, hy = uq / size, -(vq / size) * 1.05 + 0.25
        f = (hx * hx + hy * hy - 1) ** 3 - hx * hx * hy ** 3
        inside = f <= 0
        cxl = np.interp(vq / size, cys, cxs) * size
        mine = (uq - cxl) * side > 0
        m = (inside & mine).astype(np.float32)
        # shading: gold-pink at the top through pink to deep magenta, a light rim up and left, darker cells on the
        # outline (like the painting's roses)
        fo = (hx * hx + hy * hy - 1)
        edge = np.clip(-f / 0.12, 0, 1)
        k = np.clip((vq / size + 0.6) / 1.6, 0, 1)[..., None]
        top = np.asarray(hexc("#ffb0e0")[:3]); mid = np.asarray(hexc("#ff4aa8")[:3]); bot = np.asarray(hexc("#8a1a8a")[:3])
        col = np.where(k < 0.5, top * (1 - k * 2) + mid * k * 2, mid * (2 - k * 2) + bot * (k * 2 - 1))
        col = col * (0.78 + 0.22 * edge[..., None])
        hl = np.clip(1 - np.hypot(hx + 0.42 * side * 0 + (0.42 if side < 0 else -0.5), hy - 0.55) / 0.26, 0, 1)
        col = col + (np.floor(hl * 3) / 3)[..., None] * np.array([0.5, 0.42, 0.45])
        chk = ((np.floor(u / cell) + np.floor(v / cell)) % 2)[..., None]
        col = col * (0.96 + 0.06 * chk)
        more = m > out_a[sl] * 0 - 1
        out_c[sl] = np.where(m[..., None] > 0, col, out_c[sl])
        out_a[sl] = np.maximum(out_a[sl], m)
    a = out_a[..., None]
    halo = evc_blur(out_a, 6 * S)
    tr_add(rgb, halo * (0.35 + 0.25 * mend), "#ff5ad0")
    rgb[...] = rgb * (1 - a) + out_c * a
    glow(out_a * (0.45 + 0.3 * mend), "#ff7ad8")
    # the crack's light: brightest when the halves meet
    seam = np.zeros(xs.shape, np.float32)
    pts = [(cx + px * size, cy + py * size) for px, py in crack]
    seam = av_stroke(xs, ys, S, pts, 1.2 + 2.5 * mend, soft=2.0) * out_a.clip(0, 1).max() 
    tr_add(rgb, seam * (0.15 + 1.1 * mend), "#fff0c0")
    tr_add(rgb, evc_blur(seam, 4 * S) * 1.4 * mend, "#ffd98a")
    glow(np.clip(seam * (0.2 + mend), 0, 1), "#fff0c0")


# ---- 3. Angel Heart: the broken heart of the Nines cape drawn in the Angel cape's pixel style, between the owner's
# angel wings and under his halo; it breaks and mends once a loop, his 999 shines below it.

def an_heart_outer(cv):
    X, Y, S = tr_setup(cv)
    t = (int(round(cv.phase * AN_FRAMES)) % AN_FRAMES) / AN_FRAMES
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    rgb = np.zeros(X.shape + (3,), np.float32)
    an_night(rgb, glow, X, Y, S, t)
    e_rgb, e_a, e_em = ag_emblem(t, digits=False)
    ag_place(rgb, glow, X, Y, S, e_rgb, e_a, e_em, (330, 430), (160, 196), 0.42, "#b070ff", halo=0.3)
    an_heart(rgb, glow, xs, ys, S, t, 160, 196, 42, 4.0)
    d, dc = ag_digits()
    br = 0.5 + 0.5 * math.sin(math.tau * t)
    ag_place(rgb, glow, X, Y, S, d[0] * (1 + 0.08 * br), d[1], d[2], dc, (160, 336), 0.26, "#c080ff", halo=0.25)
    for i, (bx0, by0, sz, name, ph) in enumerate([(38, 262, 44, "b1", 0.1), (284, 258, 42, "b2", 0.5),
                                                   (66, 372, 34, "b3", 0.3), (256, 366, 34, "b1", 0.8),
                                                   (150, 52, 28, "b3", 0.65)]):
        bx = bx0 + 5 * math.cos(math.tau * (t + ph))
        by = by0 + 3 * math.sin(math.tau * (2 * t + ph))
        op = 0.74 + 0.26 * math.cos(math.tau * (2 * t + ph))
        ag_butterfly(rgb, glow, X, Y, S, name, bx, by, sz, op, 12 * math.sin(math.tau * (t + ph)))
    an_rose_vines(rgb, glow, cv, X, Y, S, t, AN_BOTTOM_VINES, AN_BOTTOM_ROSES, AN_BOTTOM_MOTES)
    av_finish(cv, rgb, glow, X, Y, vig=0.8)


# ---- 4. Angel Vinyl: the album capes' clear spinning record, violet, under the owner's winged 999 and halo, music
# notes rising off it into the night, roses below.

def an_vinyl_outer(cv):
    X, Y, S = tr_setup(cv)
    t = (int(round(cv.phase * AN_FRAMES)) % AN_FRAMES) / AN_FRAMES
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    rgb = np.zeros(X.shape + (3,), np.float32)
    an_night(rgb, glow, X, Y, S, t)
    vcx, vcy, vR = 160, 318, 84
    av_vinyl(rgb, glow, xs, ys, S, t, vcx, vcy, vR, tint="#a070ff", rim="#e0c0ff", label="#ffd98a",
             label_ink="#7a2ac0", note_col="#ffe0f8")
    av_rising_notes(rgb, glow, xs, ys, S, t, vcx, vcy, vR, "#ffc8f0", n=5, seed=2111)
    e_rgb, e_a, e_em = ag_emblem(t)
    ag_place(rgb, glow, X, Y, S, e_rgb, e_a, e_em, (330, 430), (160, 150), 0.33, "#b070ff", halo=0.3)
    for i, (bx0, by0, sz, name, ph) in enumerate([(34, 262, 42, "b1", 0.1), (290, 250, 40, "b2", 0.5),
                                                   (124, 34, 28, "b3", 0.3), (282, 404, 32, "b3", 0.8)]):
        bx = bx0 + 5 * math.cos(math.tau * (t + ph))
        by = by0 + 3 * math.sin(math.tau * (2 * t + ph))
        op = 0.74 + 0.26 * math.cos(math.tau * (2 * t + ph))
        ag_butterfly(rgb, glow, X, Y, S, name, bx, by, sz, op, 12 * math.sin(math.tau * (t + ph)))
    an_rose_vines(rgb, glow, cv, X, Y, S, t, AN_BOTTOM_VINES, AN_BOTTOM_ROSES, AN_BOTTOM_MOTES)
    av_finish(cv, rgb, glow, X, Y, vig=0.8)


def an_painter(outer, trim, ss=3, dither=0.5):
    """Painted at ss times the size and averaged down, 6 bits a channel with a faint dither (as the Nines cape)."""
    def paint(cv):
        hi = Canvas(np.zeros((cv.h * ss, cv.w * ss, 4), np.float32), np.zeros((cv.h * ss, cv.w * ss, 4), np.float32),
                    cv.face, cv.cube, cv.flip, cv.s * ss)
        hi.phase = cv.phase
        hi.arr[..., 3] = 1
        outer(hi)

        def down(a):
            return a.reshape(cv.h, ss, cv.w, ss, 4).mean((1, 3))
        cv.arr[...] = down(hi.arr)
        em = hi.em.copy()
        em[..., :3] *= em[..., 3:]
        em = down(em)
        em[..., :3] /= np.maximum(em[..., 3:], 1e-6)
        cv.em[...] = em
        cv.arr[..., 3] = 1
        lv = 63.0
        by4 = np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]], np.float32) / 16 + 1 / 32
        hh, ww = cv.arr.shape[:2]
        th4 = 0.5 + (np.tile(by4, (hh // 4 + 1, ww // 4 + 1))[:hh, :ww, None] - 0.5) * dither
        cv.arr[..., :3] = np.floor(np.clip(cv.arr[..., :3], 0, 1) * lv + th4) / lv
        mc_cape_trim(cv, *trim)
    return paint


def an_lining(cv):
    """The lining: deep violet quilt with the Angel 999 in gold-to-violet stitching."""
    lining_hd("#2a0f5e", "#0a0522", "#7a3ad0")(cv)


tr_item("angel_skyline_cape", "Angel Skyline Cape",
        "A hooded listener sits on a violet cloud above a city by the lake while a gold-and-violet 999 with angel wings "
        "and a halo fills the night sky, beside a broken-heart constellation, purple butterflies and pink roses.",
        an_painter(an_skyline_outer, ("#120830", "#6a2ab0", "#ff8ad8"), dither=0.0), an_lining, list(range(NF_FRAMES)),
        frames=NF_FRAMES, scale=NF_SCALE, frametime=5, interpolate=True)
ITEMS[-1]["full_colour"] = True


av_item("angel_drift_cape", "Angel Drift Cape",
        "The road to the giant moon at night: a blue car drifts round the bend in moonlit smoke that writes 999 across "
        "the sky, where it becomes a gold-and-violet 999 with angel wings and a halo, then breaks into purple butterflies.",
        an_drift_outer, lining_hd("#3a1670", "#120626", "#b07aff"), ("#120626", "#b07aff", "#ff9ce8"), frametime=5)

def an_item(id_, name, desc, outer, frametime=5):
    """32 texels a unit (320 x 512 face), 12 blended frames, painted at 3x and averaged down."""
    tr_item(id_, name, desc, an_painter(outer, ("#120626", "#b07aff", "#ff9ce8")),
            lining_hd("#3a1670", "#120626", "#b07aff"), list(range(AN_FRAMES)), frames=AN_FRAMES, scale=32,
            frametime=frametime, interpolate=True)
    ITEMS[-1]["full_colour"] = True


an_item("angel_heart_cape", "Angel Heart Cape",
        "A pixel heart between angel wings under a gold halo breaks and mends with a flash of light, a gold-and-violet "
        "999 shining below, purple butterflies and pink roses round it on a starry violet night.",
        an_heart_outer, frametime=5)

an_item("angel_vinyl_cape", "Angel Vinyl Cape",
        "A clear violet record spins under a gold-and-violet 999 with angel wings and a halo, music notes rising off "
        "it into the aurora, purple butterflies and pink roses round it.",
        an_vinyl_outer, frametime=4)
