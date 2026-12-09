# ---------------------------------------------------------------------------------------------- wave 3: vinyl capes
# Run inside build-cosmetics.py after 15_nines_cape.py (the tr_* and nf_* helpers are in scope).
#
# Vinyl capes: a painted scene behind a big clear coloured record that spins slowly, with light music notes pressed into
# the disc turning with it and a few more drifting up out of it. Each scene is original art that only borrows a mood
# and a palette: no names, faces, logos, titles, cover art or lyrics.
#
# 24 texels per unit (240 x 384 face), 16 frames of 768 x 240 (3840 px strip). The disc's notes repeat every 60 degrees,
# so one 16-frame loop turns it 60 degrees and the loop is seamless; the game blends each frame into the next.

AV_SCALE = 24
AV_FRAMES = 16
AV_SYM = 6                  # the disc's pattern repeats 6 times round, so a loop turns it 1/6 of a turn
AV_SS = 3                   # painted at 3x and averaged down


def av_seg(xs, ys, pts):
    """Distance (design units) from every point to the polyline `pts`."""
    d = np.full(xs.shape, 1e9, np.float32)
    for (x0, y0), (x1, y1) in zip(pts[:-1], pts[1:]):
        vx, vy = x1 - x0, y1 - y0
        u = np.clip(((xs - x0) * vx + (ys - y0) * vy) / (vx * vx + vy * vy + 1e-9), 0, 1)
        d = np.minimum(d, np.hypot(xs - x0 - u * vx, ys - y0 - u * vy))
    return d


def av_note(xs, ys, S, cx, cy, h, rot, kind):
    """Coverage (0..1) of one music note `h` design units tall, its head at (cx, cy), turned by `rot`.
    kind 0: a single eighth note with a flag; 1: two notes joined by a beam."""
    out = np.zeros(xs.shape, np.float32)
    r = h * 1.6 + 2
    hgt, wid = xs.shape
    y0, y1 = max(0, int((cy - r) * S)), min(hgt, int((cy + r) * S) + 1)
    x0, x1 = max(0, int((cx - r) * S)), min(wid, int((cx + r) * S) + 1)
    if y0 >= y1 or x0 >= x1:
        return out
    sl = (slice(y0, y1), slice(x0, x1))
    ca, sa = math.cos(rot), math.sin(rot)
    dx, dy = xs[sl] - cx, ys[sl] - cy
    u, v = (dx * ca + dy * sa) / h, (-dx * sa + dy * ca) / h       # local units of the note's height, v down
    px = 1.0 / (h * S)                                            # one texel in local units

    def head(hx):
        tl = -0.35
        c, s = math.cos(tl), math.sin(tl)
        a, b = u - hx, v
        ar, br = a * c + b * s, -a * s + b * c
        return (np.sqrt((ar / 0.25) ** 2 + (br / 0.17) ** 2) - 1) * 0.17

    def seg(pts):
        d = np.full(u.shape, 1e9, np.float32)
        for (ax, ay), (bx, by) in zip(pts[:-1], pts[1:]):
            vx, vy = bx - ax, by - ay
            k = np.clip(((u - ax) * vx + (v - ay) * vy) / (vx * vx + vy * vy + 1e-9), 0, 1)
            d = np.minimum(d, np.hypot(u - ax - k * vx, v - ay - k * vy))
        return d
    if kind == 0:
        d = np.minimum(head(0), seg([(0.22, -0.04), (0.22, -1.0)]) - 0.045)
        d = np.minimum(d, seg([(0.22, -1.0), (0.38, -0.82), (0.5, -0.62), (0.46, -0.4)]) - 0.05)
    else:
        d = np.minimum(head(0), head(0.72))
        d = np.minimum(d, seg([(0.22, -0.04), (0.22, -1.0)]) - 0.045)
        d = np.minimum(d, seg([(0.94, -0.04), (0.94, -1.08)]) - 0.045)
        d = np.minimum(d, seg([(0.22, -0.95), (0.94, -1.03)]) - 0.085)
    out[sl] = np.clip(0.5 - d / px, 0, 1)
    return out


def av_spun_note(xs, ys, S, cx, cy, nr, th, h, kind, n=3):
    """A note on the disc at radius nr, angle th, smeared over the arc it turns through in one frame (a little motion
    blur), so the game's frame blending reads as one smooth spin instead of two ghosted notes."""
    step = math.tau / AV_SYM / AV_FRAMES
    m = np.zeros(xs.shape, np.float32)
    for j in range(n):
        a = th + step * 0.6 * ((j + 0.5) / n - 0.5)
        m += av_note(xs, ys, S, cx + nr * math.cos(a), cy + nr * math.sin(a), h, a + math.pi / 2, kind)
    return m / n


def av_vinyl(rgb, glow, xs, ys, S, t, cx, cy, R, tint, rim, label, label_ink, note_col, sheen=-0.75, note_glow=True,
             body=0.82):
    """A clear coloured record on top of the scene: the scene shows through it tinted, fine grooves and track gaps,
    a fixed glossy sheen (the light doesn't turn, so the spin reads against it), a lit rim, and six light music notes
    pressed into the vinyl that turn with it. `t` 0..1 turns it 1/AV_SYM of a turn (clockwise)."""
    dx, dy = xs - cx, ys - cy
    r = np.hypot(dx, dy)
    ang = np.arctan2(dy, dx)
    spin = math.tau / AV_SYM * t
    disc = np.clip((R - r) * S + 0.5, 0, 1)
    RL = R * 0.3
    vin = disc * np.clip((r - RL) * S + 0.5, 0, 1)
    tc = np.asarray(hexc(tint)[:3])
    # the see-through body: the scene filtered through the coloured vinyl, a touch lifted so dark scenes still read
    seen = rgb * (0.35 + 0.75 * tc) + tc * 0.16
    a = vin[..., None] * body
    rgb[...] = rgb * (1 - a) + seen * a
    # grooves: fine rings, three track gaps, and the run-out area just outside the label
    fine = 0.5 + 0.5 * np.sin(r * 2.6)
    tr_lay(rgb, vin * fine * 0.07, "#0a0418")
    for g in (0.52, 0.69, 0.85):
        gap = np.exp(-((r - R * g) / 0.9) ** 2)
        tr_lay(rgb, vin * gap * 0.22, "#0a0418")
        tr_add(rgb, vin * np.exp(-((r - R * g - 1.3) / 0.6) ** 2) * 0.10, "#ffffff")
    tr_lay(rgb, vin * np.exp(-((r - RL * 1.28) / 3.0) ** 2) * 0.12, "#0a0418")
    # the light: two opposite glossy wedges that stay put while the disc turns, brightest toward the middle of the vinyl
    wed = np.cos(ang - sheen) ** 2
    wed = wed ** 10
    band = np.clip((r - RL) / (R - RL), 0, 1)
    shine = vin * wed * (0.25 + 0.75 * np.sin(math.pi * band)) * 0.42
    tr_add(rgb, shine, "#ffffff")
    glow(shine * 1.2, "#ffffff")
    # lit rim and its soft halo
    ring = np.exp(-((r - R + 0.6) / 0.7) ** 2) * (r < R + 2)
    tr_add(rgb, ring * 0.55, rim)
    halo = np.exp(-np.clip(r - R, 0, None) / 4.0) * (r >= R) * 0.18
    tr_add(rgb, halo, rim)
    glow(np.clip(ring * 0.9, 0, 1), rim)
    # the music notes pressed into the vinyl: half-clear, with a brighter edge, turning with the disc
    nc = np.asarray(hexc(note_col)[:3])
    for i in range(2 * AV_SYM):                    # twelve notes, the two kinds taking turns (still 6-fold)
        th = spin + math.tau * i / (2 * AV_SYM) - math.pi / 2
        nr = R * (0.6 if i % 2 == 0 else 0.76)
        m = av_spun_note(xs, ys, S, cx, cy, nr, th, R * (0.17 if i % 2 == 0 else 0.15), i % 2)
        if not m.any():
            continue
        edge = np.clip((m - evc_blur(m, 1.5 * S)) * 2.5, 0, 1)
        fill = m * vin
        rgb[...] = rgb * (1 - fill[..., None] * 0.62) + (rgb * 0.35 + nc * 0.8) * fill[..., None] * 0.62
        tr_add(rgb, edge * vin * 0.5, note_col)
        if note_glow:
            glow(fill * 0.7, note_col)
    # the label: a soft, slightly clear disc with its own pattern (six dots and a ring, turning) and the spindle hole
    lab = disc * np.clip((RL - r) * S + 0.5, 0, 1)
    lc = np.asarray(hexc(label)[:3])
    l_rgb = rgb * 0.25 + lc * 0.75
    rgb[...] = rgb * (1 - lab[..., None] * 0.9) + l_rgb * lab[..., None] * 0.9
    tr_lay(rgb, lab * np.exp(-((r - RL * 0.78) / 0.55) ** 2) * 0.8, label_ink)
    tr_lay(rgb, lab * np.exp(-((r - RL * 0.96) / 0.5) ** 2) * 0.5, label_ink)
    for i in range(AV_SYM):
        th = spin + math.tau * i / AV_SYM - math.pi / 2
        m = av_spun_note(xs, ys, S, cx, cy, RL * 0.52, th, RL * 0.3, 0)
        tr_lay(rgb, m * lab * 0.85, label_ink)
    tr_add(rgb, lab * wed * 0.18, "#ffffff")
    hole = np.clip((2.4 - r) * S + 0.5, 0, 1)
    tr_lay(rgb, hole, "#0a0614")


def av_rising_notes(rgb, glow, xs, ys, S, t, cx, cy, R, col, n=4, seed=7, lay=False):
    """Music notes floating up out of the record's edge, swaying and fading: each one makes a whole trip per loop."""
    rng = np.random.default_rng(seed)
    for i in range(n):
        off = i / n
        p = (t + off) % 1.0
        side = -1 if i % 2 else 1
        a0 = -math.pi / 2 + side * (0.55 + rng.random() * 0.5)
        sx, sy = cx + R * 0.98 * math.cos(a0), cy + R * 0.98 * math.sin(a0)
        x = sx + side * (10 + 22 * p) + 5 * math.sin(math.tau * (p * 1.5 + rng.random()))
        y = sy - 70 * p
        alpha = math.sin(math.pi * p) ** 1.2
        h = 13 + 5 * rng.random()
        m = av_note(xs, ys, S, x, y, h, side * (0.25 - 0.35 * p), i % 2) * alpha
        if lay:
            tr_lay(rgb, m * 0.85, col)
            continue
        tr_add(rgb, m * 0.75, col)
        tr_add(rgb, evc_blur(m, 3 * S) * 0.35, col)
        glow(m * 0.9, col)


def av_melting_globe(rgb, glow, xs, ys, S, t, cx, cy, R):
    """A glossy little Earth-like globe with paint melting off its lower half in long drips that stretch and pull back."""
    rng = np.random.default_rng(404)
    # drips first (they hang below the globe)
    drips = np.zeros(xs.shape, np.float32)
    dcol = np.zeros(xs.shape + (3,), np.float32)
    pal = [hexc(c)[:3] for c in ("#2a8ae8", "#3ac0e0", "#5ad07a", "#ff8ac0", "#2a6ad0", "#8ae0a0")]
    for i in range(11):
        f = -0.85 + 1.7 * i / 10 + (rng.random() - 0.5) * 0.08
        x = cx + R * f
        y0 = cy + R * math.sqrt(max(0.0, 1 - f * f)) - 4
        L = (18 + rng.random() * 50) * (1 - 0.5 * abs(f)) * (0.85 + 0.15 * math.sin(math.tau * (t + rng.random())))
        w_ = 6 + rng.random() * 5
        m = np.maximum(av_stroke(xs, ys, S, [(x, y0), (x, y0 + L)], w_),
                       av_stroke(xs, ys, S, [(x, y0 + L), (x, y0 + L + 0.01)], w_ * 1.35))
        c = np.asarray(pal[i % len(pal)])
        more = m > drips
        dcol[more] = c
        drips = np.maximum(drips, m)
    rgb[...] = rgb * (1 - drips[..., None]) + dcol * drips[..., None]
    tr_lay(rgb, np.clip(drips - evc_blur(drips, 1.5 * S), 0, 1) * 0.3, "#ffffff")
    gl = (_av_hash(np.floor(xs * 1.5) * 57 + np.floor(ys * 1.5), 5) > 0.985) * drips
    tw = 0.5 + 0.5 * np.sin(math.tau * (2 * t) + _av_hash(np.floor(xs * 1.5), 6) * 6.28)
    tr_lay(rgb, gl * tw, "#ffffff")
    glow(gl * tw * 0.8, "#ffffff")
    dx, dy = (xs - cx) / R, (ys - cy) / R
    d = np.hypot(dx, dy)
    body = np.clip((1 - d) * R * S + 0.5, 0, 1)
    z = np.sqrt(np.clip(1 - d * d, 0, 1))
    lon = np.arctan2(dx, z + 1e-6) / math.pi
    lat = np.arcsin(np.clip(dy, -1, 1)) / (math.pi / 2)
    n = pnoise(256, 256, 4, 909, 5, 0.55)
    land = n[((lat + 1) * 127).astype(np.int32) % 256, ((lon + 1) * 127 + 40).astype(np.int32) % 256]
    lm = np.clip((land - 0.52) * 14, 0, 1)
    ocean = np.asarray(hexc("#2a8ae8")[:3]) * (1 - z[..., None] * 0.0) + np.asarray(hexc("#6ad8ff")[:3]) * \
        (0.35 * z[..., None])
    landc = np.asarray(hexc("#5ad07a")[:3]) * (1 - np.clip((land - 0.62) * 8, 0, 1))[..., None] + \
        np.asarray(hexc("#ff9ac8")[:3]) * np.clip((land - 0.62) * 8, 0, 1)[..., None]
    col = ocean * (1 - lm[..., None]) + landc * lm[..., None]
    light = np.clip(0.55 + 0.6 * (-dx * 0.5 - dy * 0.55 + z * 0.65), 0.35, 1.15)
    col = col * light[..., None]
    rgb[...] = rgb * (1 - body[..., None]) + col * body[..., None]
    tr_lay(rgb, body * np.exp(-((dx + 0.38) ** 2 + (dy + 0.42) ** 2) / 0.02) * 0.8, "#ffffff")
    tr_lay(rgb, np.exp(-((d - 1) * R / 0.9) ** 2) * 0.6, "#1a3a7a")


def av_pour(rgb, glow, xs, ys, S, t):
    """A tipped cup at the top pouring a pink stream down onto the globe, bands of light running down it."""
    cx, cy, rot = 128, 60, 0.9
    ca, sa = math.cos(rot), math.sin(rot)
    cup = [(-11, -14), (11, -14), (8, 14), (-8, 14)]
    pts = [(cx + x * ca - y * sa, cy + x * sa + y * ca) for x, y in cup]
    m = evc_poly_mask(type("C", (), {"w": xs.shape[1], "h": xs.shape[0]}), [[(x * S, y * S) for x, y in pts]])
    lip = (cx + 0 * ca + 14 * sa, cy - 14 * ca + 0)
    lx, ly = cx + (-11) * ca - (-14) * sa, cy + (-11) * sa + (-14) * ca
    sx0, sy0 = (lx + pts[1][0]) / 2, (ly + pts[1][1]) / 2
    stream = [(sx0 + 2, sy0)] + [(sx0 + 2 + (160 - sx0 - 2) * (k / 12) ** 0.6 + 1.5 * math.sin(k * 0.9 + math.tau * t),
                                  sy0 + (170 - sy0) * k / 12) for k in range(1, 13)]
    st = av_stroke(xs, ys, S, stream, 6)
    flow = 0.5 + 0.5 * np.sin(ys * 0.5 - math.tau * 3 * t)
    tr_lay(rgb, st, "#ff7ab8")
    tr_add(rgb, st * flow * 0.18, "#ffffff")
    tr_lay(rgb, m, "#f4eefa")
    tr_lay(rgb, np.clip(m - evc_blur(m, 1.2 * S), 0, 1), "#6a4a8a")
    tr_lay(rgb, m * np.clip((ys - cy - 2) / 4, 0, 1) * 0.0, "#ff7ab8")
    band = m * (np.abs((xs - cx) * sa - (ys - cy) * ca + 2) < 3)
    tr_lay(rgb, band * 0.85, "#ff5aa0")


def av_race_car(rgb, glow, xs, ys, S, t, cx, base, k=1.0):
    """A wide low race car seen from behind: tyres, body, dark rear glass, a glowing tail-light bar, twin flames.
    Drawn in units scaled by k about (cx, base)."""
    xs = cx + (xs - cx) / k
    ys = base + (ys - base) / k
    S = S * k

    def stroke(pts, w_):
        return np.clip((w_ / 2 - av_seg(xs, ys, pts)) * S + 0.5, 0, 1).astype(np.float32)
    for sg in (-1, 1):                                   # exhaust flames, flickering
        fl = 14 + 6 * math.sin(math.tau * (4 * t + (0.3 if sg > 0 else 0)))
        ex, ey = cx + sg * 40, base - 12
        f = stroke([(ex, ey), (ex + sg * 4, ey + fl * 0.5), (ex + sg * 2, ey + fl)], 7)
        tr_add(rgb, evc_blur(f, 3 * S) * 0.6, "#ff6a1a")
        tr_add(rgb, f * 0.9, "#ffb040")
        glow(np.clip(f, 0, 1), "#ffa030")
    tyre = np.maximum(stroke([(cx - 52, base - 14), (cx - 52, base - 2)], 18),
                      stroke([(cx + 52, base - 14), (cx + 52, base - 2)], 18))
    tr_lay(rgb, tyre, "#060406")
    lower = [(cx - 66, base - 40), (cx + 66, base - 40), (cx + 68, base - 14), (cx + 60, base - 8), (cx - 60, base - 8),
             (cx - 68, base - 14)]
    roof = [(cx - 48, base - 40), (cx + 48, base - 40), (cx + 34, base - 64), (cx - 34, base - 64)]
    def poly(pts):
        q = np.asarray(pts, np.float64)
        d = np.full(xs.shape, 1e9)
        inside = np.zeros(xs.shape, bool)
        n_ = len(q)
        for j in range(n_):
            (x0, y0), (x1, y1) = q[j], q[(j + 1) % n_]
            vx, vy = x1 - x0, y1 - y0
            u = np.clip(((xs - x0) * vx + (ys - y0) * vy) / (vx * vx + vy * vy), 0, 1)
            d = np.minimum(d, np.hypot(xs - x0 - u * vx, ys - y0 - u * vy))
            cross = ((y0 > ys) != (y1 > ys)) & (xs < x0 + (ys - y0) * vx / (vy + 1e-12))
            inside ^= cross
        sd = np.where(inside, -d, d)
        return np.clip(0.5 - sd * S, 0, 1).astype(np.float32)
    lm = poly(lower)
    rm = poly(roof)
    glass = poly([(cx - 42, base - 42), (cx + 42, base - 42), (cx + 31, base - 61), (cx - 31, base - 61)])
    bodym = np.maximum(lm, rm)
    tr_lay(rgb, bodym, "#3a0c12")
    tr_lay(rgb, bodym * np.clip((base - 36 - ys) / 20, 0, 1) * 0.5, "#ff5a3a")          # city glow on the roof
    tr_add(rgb, np.clip(bodym - evc_blur(bodym, 1.2 * S), 0, 1) * 0.6, "#ff8a5a")       # lit edges
    for sg in (-1, 1):                                                                   # a spoiler
        pass
    sp = np.clip((70 - np.abs(xs - cx)) * S + 0.5, 0, 1) * np.clip((2 - np.abs(ys - (base - 44))) * S + 0.5, 0, 1)
    tr_lay(rgb, sp, "#12060a")
    tr_add(rgb, sp * np.clip((base - 45 - ys) * S, 0, 1) * 0.5, "#ff8a5a")
    tr_lay(rgb, glass, "#07060c")
    tr_add(rgb, glass * np.exp(-(((xs - cx) + (ys - base + 50) * 1.2) / 6) ** 2) * 0.35, "#d070ff")
    bar = np.clip((60 - np.abs(xs - cx)) * S + 0.5, 0, 1) * np.clip((2.6 - np.abs(ys - (base - 32))) * S + 0.5, 0, 1)
    pulse = 0.85 + 0.15 * math.sin(math.tau * 2 * t)
    tr_add(rgb, evc_blur(bar, 5 * S) * 0.9 * pulse, "#ff1a2a")
    tr_lay(rgb, bar, "#ff3a3a")
    lamps = np.zeros(xs.shape, np.float32)
    for sg in (-1, 1):
        lamps = np.maximum(lamps, np.clip((9 - np.abs(xs - cx - sg * 52)) * S + 0.5, 0, 1) *
                           np.clip((4.5 - np.abs(ys - (base - 32))) * S + 0.5, 0, 1))
    tr_lay(rgb, lamps, "#ff2030")
    tr_add(rgb, lamps * 0.5, "#ffd0d0")
    glow(np.clip(lamps, 0, 1), "#ff3040")
    refl = np.exp(-((xs - cx) / 58) ** 4) * np.clip((ys - base + 2) / 3, 0, 1) * np.exp(-np.clip(ys - base, 0, None) / 10)
    tr_add(rgb, refl * (0.5 + 0.5 * np.sin(xs * 1.3)) * 0.35 * pulse, "#ff2a2a")
    tr_add(rgb, bar * 0.4, "#ffc0c0")
    glow(np.clip(bar + evc_blur(bar, 3 * S), 0, 1) * pulse, "#ff2a2a")
    tr_lay(rgb, np.clip((10 - np.abs(xs - cx)) * S + 0.5, 0, 1) * np.clip((3 - np.abs(ys - (base - 20))) * S + 0.5, 0, 1),
           "#e8e0e0")                                    # a blank plate


def av_painter(outer, trim):
    """Painted at AV_SS times the size and averaged down, kept at 6 bits a channel with a faint dither."""
    def paint(cv):
        hi = Canvas(np.zeros((cv.h * AV_SS, cv.w * AV_SS, 4), np.float32),
                    np.zeros((cv.h * AV_SS, cv.w * AV_SS, 4), np.float32), cv.face, cv.cube, cv.flip, cv.s * AV_SS)
        hi.phase = cv.phase
        hi.arr[..., 3] = 1
        outer(hi)

        def down(a):
            return a.reshape(cv.h, AV_SS, cv.w, AV_SS, 4).mean((1, 3))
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
        th4 = 0.5 + (np.tile(by4, (hh // 4 + 1, ww // 4 + 1))[:hh, :ww, None] - 0.5) * 0.5
        cv.arr[..., :3] = np.floor(np.clip(cv.arr[..., :3], 0, 1) * lv + th4) / lv
        mc_cape_trim(cv, *trim)
    return paint


def av_frame_t(cv):
    k = int(round(cv.phase * AV_FRAMES)) % AV_FRAMES
    return k / AV_FRAMES


# ---- 1. Dusk Bloom: a violet dusk over a field of red and orange wildflowers, a crescent moon, pink-lit clouds,
# orange butterflies, and a clear violet record.

def av_bloom_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    HZ = 330
    rgb = tr_vgrad(Y, S, ["#120e3c", "#1d1856", "#2e2474", "#4a3392", "#7a46a6", "#b65aa8", "#e27a98", "#f6a488",
                          "#ffc896"], 10, HZ)
    sun = (236, 348)
    rs = np.sqrt((xs - sun[0]) ** 2 + ((ys - sun[1]) * 1.5) ** 2)
    tr_add(rgb, np.exp(-rs / 80) * 0.35, "#ff9a7a")
    glow(np.exp(-rs / 30) * 0.5, "#ffc8a0")
    # stars, fading toward the warm horizon
    rng = np.random.default_rng(2020)
    for i in range(90):
        px, py = rng.random() * 320, 6 + rng.random() * 200
        fade = np.clip(1 - (py - 40) / 170, 0, 1)
        br = rng.random() ** 2
        tw = 0.6 + 0.4 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
        core = np.exp(-((xs - px) ** 2 + (ys - py) ** 2) / (0.3 + br)) * (0.35 + 0.65 * br) * tw * fade
        tr_add(rgb, core, "#fff4ff")
        if br > 0.55:
            glow(np.clip(core * 1.4, 0, 1), "#ffffff")
    # a thin crescent moon, top left
    mx, my, mr = 58, 56, 15
    d1 = np.hypot(xs - mx, ys - my)
    d2 = np.hypot(xs - mx - 6.5, ys - my + 4)
    moon = np.clip((mr - d1) * S + 0.5, 0, 1) * np.clip((d2 - mr * 0.92) * S + 0.5, 0, 1)
    tr_add(rgb, np.exp(-d1 / 22) * 0.18, "#c8b4ff")
    tr_lay(rgb, moon, "#fff3dc")
    glow(moon, "#fff3dc")
    # pink-lit clouds drifting across the middle of the sky, behind the record
    nf_cloud_bank(rgb, glow, X, Y, S, t,
                  [(250, 150, 26), (282, 140, 22), (222, 164, 20), (300, 170, 24), (40, 236, 22), (12, 226, 20),
                   (70, 248, 18), (150, 284, 26), (190, 290, 22), (118, 292, 20), (270, 268, 20), (240, 280, 16)],
                  sun, ["#4a3278", "#8a5aa6", "#f2a0b0", "#ff9ac0", "#ffe2d2"], 77, noise_k=0.3, glow_k=0.3)
    # two ranges of hills in the haze
    for base, amp, k1, col, haze in ((322, 16, 0.021, "#5a3f8e", 0.5), (334, 10, 0.034, "#3c2668", 0.25)):
        ridge = base - amp * (0.6 * np.sin(xs * k1 + 1.3) + 0.4 * np.sin(xs * k1 * 2.7 + 0.2))
        m = np.clip((ys - ridge) * S + 0.5, 0, 1)
        c = np.asarray(hexc(col)[:3]) * (1 - haze) + np.asarray(hexc("#e08aa0")[:3]) * haze * 0.5
        rgb[...] = rgb * (1 - m[..., None]) + c * m[..., None]
    # the field: deep plum ground, then wildflowers row by row, small and hazy far away, big and bright up close
    ground = np.clip((ys - 338) * S + 0.5, 0, 1)
    fg = tr_vgrad(Y, S, ["#4a2048", "#30122e", "#1c0818"], 338, 512)
    rgb[...] = rgb * (1 - ground[..., None]) + fg * ground[..., None]
    rng = np.random.default_rng(1998)
    cols = ["#ff3a2e", "#ff5a2a", "#ff7a30", "#e8263c", "#ff9a48", "#ff6a7a", "#d81e40"]
    for i in range(420):
        fy = 340 + (rng.random() ** 0.8) * 176
        depth = (fy - 338) / 176
        fx = rng.random() * 340 - 10
        rr = 1.2 + 10 * depth ** 1.6 + rng.random() * 1.4
        ph = rng.random()
        fx += (0.6 + 2.4 * depth) * math.sin(math.tau * (t + ph))
        R0 = rr * 1.6 + 2
        y0, y1 = max(0, int((fy - R0) * S)), min(cv.h, int((fy + R0) * S) + 1)
        x0, x1 = max(0, int((fx - R0) * S)), min(cv.w, int((fx + R0) * S) + 1)
        if y0 >= y1 or x0 >= x1:
            continue
        sl = (slice(y0, y1), slice(x0, x1))
        ddx, ddy = xs[sl] - fx, (ys[sl] - fy) * 1.35
        dd = np.hypot(ddx, ddy)
        a = np.arctan2(ddy, ddx) + ph * 6
        petal = rr * (0.78 + 0.22 * np.abs(np.cos(a * 2.5)))
        cov = np.clip((petal - dd) * S + 0.5, 0, 1)
        col = np.asarray(hexc(cols[int(rng.integers(len(cols)))])[:3])
        haze = (1 - depth) * 0.45
        col = col * (1 - haze) + np.asarray(hexc("#b0609a")[:3]) * haze
        shade = (0.75 + 0.35 * np.clip(-ddy / (rr + 1e-3), -1, 1))[..., None]
        sub = rgb[sl]
        sub[...] = sub * (1 - cov[..., None]) + np.clip(col * shade, 0, 1) * cov[..., None]
        ctr = np.clip((rr * 0.28 - dd) * S + 0.5, 0, 1) * (depth > 0.25)
        sub[...] = sub * (1 - ctr[..., None]) + np.asarray(hexc("#2a0a10")[:3]) * ctr[..., None]
    # a lone street-sign post standing in the flowers (a blank green sign)
    pole = np.clip((1.5 - np.abs(xs - 40)) * S + 0.5, 0, 1) * (ys > 262) * (ys < 380)
    tr_lay(rgb, pole, "#3a3446")
    tr_lay(rgb, pole * np.clip((40.3 - xs) * S, 0, 1) * 0.6, "#8a7aa0")
    plate = np.clip((26 - np.abs(xs - 40)) * S + 0.5, 0, 1) * np.clip((8 - np.abs(ys - 258)) * S + 0.5, 0, 1)
    inner = np.clip((24.2 - np.abs(xs - 40)) * S + 0.5, 0, 1) * np.clip((6.2 - np.abs(ys - 258)) * S + 0.5, 0, 1)
    tr_lay(rgb, plate, "#f2f2ea")
    tr_lay(rgb, inner, "#1e6a3a")
    tr_lay(rgb, inner * np.clip((254 - ys) / 4, 0, 1) * 0.25, "#ffffff")
    # warm light on the far field from the low sun
    tr_add(rgb, ground * np.exp(-np.hypot(xs - sun[0], (ys - 342) * 3) / 60) * 0.25, "#ffb080")
    # the record
    vcx, vcy, vR = 160, 222, 112
    av_rising_notes(rgb, glow, xs, ys, S, t, vcx, vcy, vR, "#f4e8ff")
    av_vinyl(rgb, glow, xs, ys, S, t, vcx, vcy, vR, tint="#8c6cff", rim="#d8c8ff", label="#efe4ff",
             label_ink="#5a3aa8", note_col="#ffffff")
    # orange butterflies on small loops, in front of everything, beating three times a loop
    for i, (bx, by, sz, ph) in enumerate([(40, 384, 15, 0.1), (276, 404, 18, 0.5), (92, 458, 22, 0.3),
                                          (236, 474, 17, 0.8), (292, 318, 11, 0.65), (30, 300, 10, 0.25),
                                          (188, 380, 12, 0.9), (290, 88, 9, 0.4), (130, 424, 14, 0.15),
                                          (300, 470, 20, 0.7), (18, 486, 16, 0.45), (66, 250, 8, 0.05),
                                          (250, 236, 9, 0.85), (160, 500, 13, 0.55)]):
        cx_ = bx + 6 * math.cos(math.tau * (t + ph))
        cy_ = by + 4 * math.sin(math.tau * (t + ph) * 2)
        op = 0.55 + 0.45 * math.cos(math.tau * (3 * t + ph))
        tr_draw_butterfly(rgb, glow, X, Y, cx_ * S, cy_ * S, sz * S, op, 0.25 * math.sin(math.tau * (t + ph)),
                          "#ffc040", "#ff6410", edge="#1a0a10", glow_k=0.5)
    av_finish(cv, rgb, glow, X, Y)


def av_finish(cv, rgb, glow, X, Y, vig=0.68):
    u, v2 = X / cv.w, Y / cv.h
    vg = np.clip(1 - ((u - 0.5) ** 2 * 1.0 + (v2 - 0.45) ** 2 * 0.55), vig, 1)
    rgb = rgb * vg[..., None]
    cv.arr[..., :3] = np.clip(rgb, 0, 1)
    cv.arr[..., 3] = 1
    glow.out(cv)


def av_win(xs, ys, S, x0, y0, x1, y1):
    """The texel window covering design box (x0, y0)-(x1, y1), or None when it misses the face."""
    h, w = xs.shape
    a, b = max(0, int(y0 * S)), min(h, int(y1 * S) + 1)
    c, d = max(0, int(x0 * S)), min(w, int(x1 * S) + 1)
    if a >= b or c >= d:
        return None
    return (slice(a, b), slice(c, d))


def av_stroke(xs, ys, S, pts, width, soft=1.0):
    """Anti-aliased coverage of a polyline `width` design units wide (computed only round it)."""
    out = np.zeros(xs.shape, np.float32)
    px_ = [p[0] for p in pts]
    py_ = [p[1] for p in pts]
    pad = width + 2
    sl = av_win(xs, ys, S, min(px_) - pad, min(py_) - pad, max(px_) + pad, max(py_) + pad)
    if sl is None:
        return out
    d = av_seg(xs[sl], ys[sl], pts)
    out[sl] = np.clip((width / 2 - d) * S / soft + 0.5, 0, 1)
    return out


def av_capsule(xs, ys, S, cx, cy, L, r, rot):
    """Coverage of a pill (stadium) and which half each texel is on (+1 / -1)."""
    out = np.zeros(xs.shape, np.float32)
    half = np.zeros(xs.shape, np.float32)
    sl = av_win(xs, ys, S, cx - L - r - 2, cy - L - r - 2, cx + L + r + 2, cy + L + r + 2)
    if sl is None:
        return out, half
    ca, sa = math.cos(rot), math.sin(rot)
    dx, dy = xs[sl] - cx, ys[sl] - cy
    u, v = dx * ca + dy * sa, -dx * sa + dy * ca
    d = np.hypot(u - np.clip(u, -L, L), v) - r
    out[sl] = np.clip(0.5 - d * S, 0, 1)
    half[sl] = np.sign(u + 1e-6)
    return out, half


def av_item(id_, name, desc, outer, lining, trim, frametime=3):
    tr_item(id_, name, desc, av_painter(outer, trim), lining, list(range(AV_FRAMES)), frames=AV_FRAMES,
            scale=AV_SCALE, frametime=frametime, interpolate=True)
    ITEMS[-1]["exclusive"] = True        # the owner's own cape: granted by hand, hidden from everyone else
    ITEMS[-1]["full_colour"] = True




def _av_hsv(h, s_, v):
    import colorsys
    return np.asarray(colorsys.hsv_to_rgb(h % 1.0, s_, v), np.float32)


def _av_hash(a, k=0):
    return np.modf(np.sin(a * 12.9898 + k * 78.233) * 43758.5453)[0] % 1.0


# ---- 2. Candy Daydream: a bright white page of pastel pills, sweets and daisies under rainbow paint dripping from the
# top edge, and a clear lavender record.

def av_candy_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    rgb = tr_vgrad(Y, S, ["#fffaf3", "#fff3f8", "#f6f2ff", "#eefaff"], 0, 512)
    nz = nf_clouds(X, Y, S, t, 501, 3, 0)
    tr_add(rgb, (nz - 0.5) * 0.08, "#ffd0f0")
    rng = np.random.default_rng(1999)
    pastel = ["#ff8ab8", "#8ad8ff", "#ffd36a", "#9af0b8", "#c8a0ff", "#ff9a6a", "#ffffff", "#6ac8ff", "#ff6a9a"]
    things = []
    for i in range(120):
        things.append((rng.random() * 330 - 5, 30 + rng.random() * 490, int(rng.integers(0, 3)), rng.random(),
                       rng.random() * math.pi, int(rng.integers(len(pastel))), int(rng.integers(len(pastel))),
                       0.9 + rng.random() * 1.1))
    things.sort(key=lambda q: q[7])
    for (x, y, kind, ph, rot, c1, c2, sc) in things:
        x += 3 * math.cos(math.tau * (t + ph))
        y += 3 * math.sin(math.tau * (t + ph))
        rot += 0.25 * math.sin(math.tau * (t + ph))
        if kind == 0:                                      # a two-colour pill with a shine and a soft shadow
            L, r = 6 * sc, 4.2 * sc
            sh, _ = av_capsule(xs, ys, S, x + 1.6, y + 2.4, L, r + 0.8, rot)
            tr_lay(rgb, sh * 0.13, "#7a5a9a")
            m, half = av_capsule(xs, ys, S, x, y, L, r, rot)
            col = np.where((half > 0)[..., None], np.asarray(hexc(pastel[c1])[:3]), np.asarray(hexc(pastel[c2])[:3]))
            rgb[...] = rgb * (1 - m[..., None]) + col * m[..., None]
            hl, _ = av_capsule(xs, ys, S, x - 1.2 * math.sin(-rot) * 1.6, y - 1.6 * math.cos(rot), L * 0.75, r * 0.3, rot)
            tr_lay(rgb, hl * 0.55, "#ffffff")
            tr_lay(rgb, np.clip(m - evc_blur(m, 0.8 * S), 0, 1) * 0.5, "#6a4a8a")
        elif kind == 1:                                    # a round sweet
            r = 5.5 * sc
            sl = av_win(xs, ys, S, x - r - 3, y - r - 3, x + r + 4, y + r + 4)
            if sl is None:
                continue
            d = np.hypot(xs[sl] - x, ys[sl] - y)
            dsh = np.hypot(xs[sl] - x - 1.6, ys[sl] - y - 2.4)
            tr_lay(rgb[sl], np.clip((r + 0.6 - dsh) * S * 0.5 + 0.5, 0, 1) * 0.13, "#7a5a9a")
            m = np.clip((r - d) * S + 0.5, 0, 1)
            col = np.asarray(hexc(pastel[c1])[:3])
            swirl = 0.5 + 0.5 * np.sin(np.arctan2(ys[sl] - y, xs[sl] - x) * 3 + d * 0.9 + rot * 3)
            c = col * (0.85 + 0.15 * swirl[..., None]) + (1 - col) * 0.25 * swirl[..., None]
            rgb[sl] = rgb[sl] * (1 - m[..., None]) + c * m[..., None]
            hl = np.clip((r * 0.3 - np.hypot(xs[sl] - x + r * 0.35, ys[sl] - y + r * 0.35)) * S + 0.5, 0, 1)
            tr_lay(rgb[sl], hl * 0.7, "#ffffff")
        else:                                              # a daisy
            r = 7 * sc
            sl = av_win(xs, ys, S, x - r - 3, y - r - 3, x + r + 4, y + r + 4)
            if sl is None:
                continue
            dx, dy = xs[sl] - x, ys[sl] - y
            d = np.hypot(dx, dy)
            a = np.arctan2(dy, dx) + rot
            pet = r * (0.55 + 0.45 * np.abs(np.cos(a * 4)) ** 0.6)
            dsh = np.hypot(dx - 1.5, dy - 2.2)
            tr_lay(rgb[sl], np.clip((pet - dsh) * S * 0.5 + 0.5, 0, 1) * 0.1, "#7a5a9a")
            m = np.clip((pet - d) * S + 0.5, 0, 1)
            pc = "#ffffff" if c1 % 3 else pastel[c2]
            tr_lay(rgb[sl], m, pc)
            tr_lay(rgb[sl], m * np.clip((d - pet + 1.2) / 1.2, 0, 1) * 0.35, "#b8a0d8")
            tr_lay(rgb[sl], np.clip((r * 0.28 - d) * S + 0.5, 0, 1), "#ffc838")
    # sparkles
    for i in range(26):
        x, y = rng.random() * 320, 40 + rng.random() * 470
        b = 0.5 + 0.5 * math.cos(math.tau * (2 * t + rng.random()))
        sp = (np.exp(-np.abs(xs - x) * 1.6) * np.exp(-np.abs(ys - y) / 4) +
              np.exp(-np.abs(ys - y) * 1.6) * np.exp(-np.abs(xs - x) / 4)) * b
        tr_lay(rgb, np.clip(sp, 0, 1) * 0.8, ["#ff8ad8", "#6ac8ff", "#ffc838"][i % 3])
    # rainbow paint dripping from the top edge, the drips stretching and pulling back
    band = np.clip((16 - ys) * S + 0.5, 0, 1)
    hue = (xs / 320 * 0.9 + 0.93)
    for i in range(34):
        x = i * 9.7 + rng.random() * 4
        w_ = 4.5 + rng.random() * 3.5
        L = 18 + rng.random() * 46
        L *= 0.82 + 0.18 * math.sin(math.tau * (t + rng.random()))
        m = av_stroke(xs, ys, S, [(x, 4), (x, 4 + L)], w_)
        bulb = av_stroke(xs, ys, S, [(x, 4 + L), (x, 4 + L + 0.01)], w_ * 1.35)
        band = np.maximum(band, np.maximum(m, bulb))
    col = np.stack([_av_hsv(h, 0.45, 1.0) for h in np.linspace(0, 1, 64)])
    hc = col[((hue % 1.0) * 63).astype(np.int32)]
    rgb[...] = rgb * (1 - band[..., None]) + hc * band[..., None]
    tr_lay(rgb, np.clip(band - evc_blur(band, 1.2 * S), 0, 1) * 0.35, "#ffffff")
    av_melting_globe(rgb, glow, xs, ys, S, t, 160, 246, 76)
    av_pour(rgb, glow, xs, ys, S, t)
    vcx, vcy, vR = 160, 236, 112
    av_rising_notes(rgb, glow, xs, ys, S, t, vcx, vcy, vR, "#8a4ad8", lay=True)
    av_vinyl(rgb, glow, xs, ys, S, t, vcx, vcy, vR, tint="#c49aff", rim="#ff8ad8", label="#ffffff",
             label_ink="#ff4a98", note_col="#5a1aa8", note_glow=False, body=0.7)
    av_finish(cv, rgb, glow, X, Y, vig=0.9)


# ---- 3. Sketchbook: a ruled notebook page covered in blue-ink and red-pen doodles (hearts, a broken heart, stars,
# spirals, little clouds), the lines boiling like a hand-drawn cartoon, and a clear blue record.

def av_sketch_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    rgb = tr_vgrad(Y, S, ["#fbf8ef", "#f6f1e2", "#efe8d4"], 0, 512)
    grain = pnoise(256, 160, 40, 33, 3)
    g = grain[(ys * 0.5).astype(np.int32) % 256, (xs * 0.5).astype(np.int32) % 160]
    tr_add(rgb, (g - 0.5) * 0.07, "#ffffff")
    for k in range(int(46 / 1), 512, 17):
        tr_lay(rgb, np.exp(-((ys - k) / 0.45) ** 2) * 0.45, "#8eb0e0")
    tr_lay(rgb, np.exp(-((xs - 34) / 0.5) ** 2) * 0.55, "#e07a7a")
    boil = int(t * 4) % 4                                  # the lines redraw four times a loop

    def jit(pts, seed, amt=0.7):
        r_ = np.random.default_rng(seed * 13 + boil)
        return [(x + (r_.random() - 0.5) * amt * 2, y + (r_.random() - 0.5) * amt * 2) for x, y in pts]

    def ink(pts, seed, w_, col, a=0.9):
        tr_lay(rgb, av_stroke(xs, ys, S, jit(pts, seed), w_) * a, col)

    blue, red, pencil = "#1f3c9a", "#d6283a", "#55555f"
    hp = tr_heart_pts(40)
    hp = hp + [hp[0]]
    for i, (hx, hy, hs, col, rot) in enumerate([(66, 80, 15, blue, -0.2), (206, 40, 9, red, 0.25),
                                                (282, 392, 13, blue, 0.15), (300, 318, 10, red, -0.1),
                                                (24, 252, 9, blue, 0.3)]):
        ca, sa = math.cos(rot), math.sin(rot)
        ink([(hx + (x * ca - y * sa) * hs, hy + (x * sa + y * ca) * hs) for x, y in hp], 10 + i, 1.5, col)
    # a big broken heart in red pen, low on the page, its crack zig-zagging down the middle
    bx, by, bs = 262, 112, 24
    ink([(bx + x * bs, by + y * bs) for x, y in hp], 30, 2.2, red)
    ink([(bx + x * bs * 0.9 - 0.06 * bs, by + y * bs) for x, y in TR_CRACK[1:-1]], 31, 2.0, red)
    for j in range(9):                                     # hatching inside its left half
        y0 = by - 0.2 * bs + j * 3.6
        ink([(bx - 0.75 * bs + j * 1.5, y0), (bx - 0.15 * bs, y0 - 6)], 40 + j, 0.9, red, 0.6)
    # a sports car drawn in blue marker along the bottom of the page, scribble-shaded
    def car_pts(pts, ox=66, oy=404, k=1.05):
        return [(ox + x * k, oy + y * k) for x, y in pts]
    body = [(0, 44), (4, 34), (30, 29), (60, 25), (82, 11), (112, 9), (136, 23), (170, 27), (180, 36), (179, 48),
            (156, 49)] + [(140 + 16 * math.cos(a), 49 - 16 * math.sin(a)) for a in np.linspace(0, math.pi, 10)] + \
           [(124, 49), (56, 49)] + [(40 + 16 * math.cos(a), 49 - 16 * math.sin(a)) for a in np.linspace(0, math.pi, 10)] + \
           [(24, 49), (2, 48), (0, 44)]
    fillm = evc_poly_mask(cv, [[(x * S, y * S) for x, y in car_pts(body)]])
    hatch = (np.modf((xs + ys) / 3.4 + boil * 0.25)[0] < 0.35) * fillm
    tr_lay(rgb, fillm * 0.28, "#7ab0ff")
    tr_lay(rgb, hatch * 0.55, "#3a6ae0")
    ink(car_pts(body), 200, 2.2, blue)
    win = [(66, 25), (84, 14), (108, 13), (126, 24), (66, 25)]
    winm = evc_poly_mask(cv, [[(x * S, y * S) for x, y in car_pts(win)]])
    tr_lay(rgb, winm * 0.85, "#f7f3e8")
    ink(car_pts(win), 201, 1.6, blue)
    ink(car_pts([(96, 13), (96, 25)]), 202, 1.4, blue)
    ink(car_pts([(70, 28), (70, 46), (124, 46)]), 203, 1.1, blue, 0.7)
    ink(car_pts([(170, 31), (178, 34)]), 204, 1.8, red)              # a tail light in red pen
    ink(car_pts([(4, 36), (12, 35)]), 205, 1.8, "#e0a020")           # a headlight
    for wx in (40, 140):
        for rr, w_ in ((12.5, 2.4), (5.0, 1.3)):
            ink(car_pts([(wx + rr * math.cos(a), 49 + rr * math.sin(a)) for a in np.linspace(0, math.tau, 26)]),
                210 + wx + int(rr), w_, "#14183a")
    for k in range(6):                                     # speed lines behind it
        ink([(26 + 4 * k, 420 + 8 * k), (52 + 2 * k, 420 + 8 * k)], 230 + k, 1.0, pencil, 0.6)
    # a cracked phone doodle on the left, tilted
    ph_c, ph_r = (50, 320), 0.28
    cr_, sr_ = math.cos(ph_r), math.sin(ph_r)

    def phone(pts):
        return [(ph_c[0] + x * cr_ - y * sr_, ph_c[1] + x * sr_ + y * cr_) for x, y in pts]
    rect = [(-13 + 3, -26), (13 - 3, -26), (13, -23), (13, 23), (10, 26), (-10, 26), (-13, 23), (-13, -23), (-10, -26)]
    pm = evc_poly_mask(cv, [[(x * S, y * S) for x, y in phone(rect)]])
    tr_lay(rgb, pm * 0.9, "#20222c")
    scr = [(-10, -20), (10, -20), (10, 19), (-10, 19)]
    sm = evc_poly_mask(cv, [[(x * S, y * S) for x, y in phone(scr)]])
    tr_lay(rgb, sm, "#dfe6f2")
    ink(phone(rect), 240, 1.4, "#14183a")
    for k, cpts in enumerate([[(2, -4), (-6, -12), (-9, -19)], [(2, -4), (8, 2), (9, 12)], [(2, -4), (-3, 6), (-8, 10)],
                              [(2, -4), (9, -10)], [(-3, 6), (1, 17)]]):
        ink(phone(cpts), 250 + k, 0.8, "#14183a")
    # stars
    for i, (sx, sy, sr) in enumerate([(150, 48, 10), (300, 160, 8), (22, 186, 7), (300, 372, 7), (270, 500, 8)]):
        pts = []
        for k in range(11):
            a = -math.pi / 2 + k * math.tau / 10
            rr = sr if k % 2 == 0 else sr * 0.42
            pts.append((sx + rr * math.cos(a), sy + rr * math.sin(a)))
        ink(pts, 60 + i, 1.4, blue if i % 2 else red)
    # spirals
    for i, (sx, sy) in enumerate([(296, 250), (24, 404), (298, 410)]):
        pts = [(sx + (0.6 + a * 1.3) * math.cos(a * 1.0), sy + (0.6 + a * 1.3) * math.sin(a * 1.0))
               for a in np.linspace(0, 4 * math.pi, 60)]
        ink(pts, 70 + i, 1.2, pencil, 0.75)
    # little scribbled clouds
    for i, (cx_, cy_) in enumerate([(70, 150), (190, 72), (40, 500)]):
        pts = []
        for k in range(5):
            a0 = math.pi + k * math.pi / 4
            for a in np.linspace(0, math.pi, 8):
                ox = cx_ - 20 + k * 10
                rb = 6.5 if k in (0, 4) else 9.5
                pts.append((ox + rb * math.cos(math.pi - a), cy_ - rb * math.sin(a) * (1.2 if k == 2 else 1.0)))
        ink(pts, 80 + i, 1.3, blue)
        ink([(cx_ - 26.5, cy_), (cx_ + 26.5, cy_)], 90 + i, 1.3, blue)
    for i in range(14):                                   # little ticks, dots and crosses scattered about
        r_ = np.random.default_rng(500 + i)
        x, y = 40 + r_.random() * 275, 30 + r_.random() * 470
        if i % 3 == 0:
            ink([(x - 3, y - 3), (x + 3, y + 3)], 300 + i, 1.1, red)
            ink([(x + 3, y - 3), (x - 3, y + 3)], 320 + i, 1.1, red)
        elif i % 3 == 1:
            ink([(x - 3, y), (x - 0.5, y + 3), (x + 4, y - 4)], 340 + i, 1.2, blue)
        else:
            ink([(x + 3 * math.cos(a), y + 3 * math.sin(a)) for a in np.linspace(0, math.tau, 14)], 360 + i, 1.0, pencil, 0.7)
    # a coffee-cup ring, two strips of tape at the top corners
    rc = np.hypot(xs - 268, ys - 372)
    tr_lay(rgb, np.exp(-((rc - 17) / 1.3) ** 2) * (0.25 + 0.1 * np.sin(np.arctan2(ys - 372, xs - 268) * 3)), "#a0703a")
    tr_lay(rgb, np.clip((17 - rc) / 17, 0, 1) * 0.05, "#a0703a")
    for (tx, ty, ta) in ((20, 34, -0.7), (300, 34, 0.7)):
        ca, sa = math.cos(ta), math.sin(ta)
        u, v = (xs - tx) * ca + (ys - ty) * sa, -(xs - tx) * sa + (ys - ty) * ca
        tp = np.clip((22 - np.abs(u)) * S + 0.5, 0, 1) * np.clip((6 - np.abs(v) + 0.6 * np.sin(u * 2.1)) * S + 0.5, 0, 1)
        tr_lay(rgb, tp * 0.55, "#efe2b8")
        tr_lay(rgb, tp * 0.15, "#ffffff")
    ink([(300, 104), (292, 118), (300, 118), (290, 134)], 260, 1.3, "#e0a020")          # a lightning bolt
    ink([(104 + 5 * math.cos(a), 34 + 5 * math.sin(a)) for a in np.linspace(0, math.tau, 18)], 261, 1.2, "#e0a020")
    for k in range(8):                                                                   # a little sun
        a = k * math.tau / 8
        ink([(104 + 7.5 * math.cos(a), 34 + 7.5 * math.sin(a)), (104 + 11 * math.cos(a), 34 + 11 * math.sin(a))],
            262 + k, 1.0, "#e0a020")
    # a squiggle underline and arrows, like margin notes
    ink([(150 + k * 7, 478 + 2.2 * math.sin(k * 1.4)) for k in range(14)], 95, 1.2, pencil, 0.7)
    ink([(200, 26), (236, 34), (230, 28), (236, 34), (229, 39)], 96, 1.2, pencil, 0.7)
    vcx, vcy, vR = 160, 236, 110
    av_rising_notes(rgb, glow, xs, ys, S, t, vcx, vcy, vR, blue, lay=True)
    av_vinyl(rgb, glow, xs, ys, S, t, vcx, vcy, vR, tint="#4a8cff", rim="#1f5ae0", label="#fbf8ef",
             label_ink="#1f3c9a", note_col="#0f2470", note_glow=False, body=0.72)
    av_finish(cv, rgb, glow, X, Y, vig=0.88)


# ---- 4. Night Race: a racing road at night running straight into the record, its neon lines and lights streaming past,
# sparks, a waving chequered strip, and a clear fire-orange record.

def av_race_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    VX, VY = 160, 226
    rgb = tr_vgrad(Y, S, ["#040206", "#0c0308", "#2a0508", "#6a1008", "#b8320c"], 20, VY)
    # a far-off city glow and skyline at the horizon
    tr_add(rgb, np.exp(-np.hypot((xs - VX) / 3, ys - VY) / 14) * 0.6, "#ff6a1a")
    rng = np.random.default_rng(2018)
    for i in range(40):
        bx, bw, bh = rng.random() * 320, 5 + rng.random() * 12, 5 + rng.random() ** 2 * 34
        m = ((np.abs(xs - bx) < bw / 2) & (ys > VY - bh) & (ys < VY)).astype(np.float32)
        tr_lay(rgb, m, "#14060a")
        cell = np.floor(xs / 2.4) * 131 + np.floor(ys / 2.4) * 17 + i * 7
        lit = (_av_hash(cell, 3) < 0.22) & (np.modf(xs / 2.4)[0] < 0.55) & (np.modf(ys / 2.4)[0] < 0.55)
        tr_add(rgb, m * lit * 0.55 * (0.6 + 0.4 * math.cos(math.tau * (t + rng.random()))), "#ffb860")
    # streaks of light rushing out from the vanishing point
    ang = np.arctan2(ys - VY, xs - VX)
    rho = np.hypot(xs - VX, ys - VY) + 1e-3
    for i in range(22):
        a0 = rng.random() * math.tau
        if math.sin(a0) > 0.05:
            continue                                     # only over the sky
        da = np.angle(np.exp(1j * (ang - a0)))
        lane = np.exp(-(da * rho / 0.8) ** 2)
        ph = np.modf(np.log(rho) * 1.1 - t + rng.random())[0] % 1.0
        st = lane * (ph < 0.22) * np.clip(rho / 60, 0, 1)
        sc_ = "#ffb070" if i % 2 else "#d070ff"
        tr_add(rgb, st * 0.7, sc_)
        glow(np.clip(st, 0, 1) * 0.7, sc_)
    # the road: perspective lanes, neon edges and dashes rushing toward you
    below = ys > VY
    z = np.where(below, 290.0 / np.maximum(ys - VY, 0.5), 1e6)
    roadw = 230.0 / z
    lx = (xs - VX) / np.maximum(roadw, 1e-3)              # -1..1 across the road
    on = (np.abs(lx) < 1) & below
    road = np.clip((1 - np.abs(lx)) * roadw * S * 0.5, 0, 1) * below
    rc = tr_vgrad(Y, S, ["#1a0a0c", "#0e0608", "#080406"], VY, 512)
    rgb[...] = rgb * (1 - road[..., None]) + rc * road[..., None]
    asph = np.modf(z * 6 + 2 * t)[0] % 1.0                # faint asphalt seams rushing past
    tr_add(rgb, road * below * np.exp(-((asph - 0.5) / 0.04) ** 2) * 0.05, "#ff8a5a")
    tr_add(rgb, road * np.exp(-((lx) * 1.2) ** 2) * below * 0.06, "#ff6a3a")
    fog = np.exp(-(ys - VY) / 30) * below
    tr_add(rgb, fog * road * 0.35, "#ff4a1a")
    for side in (-1, 1):
        e = np.exp(-((lx - side * 0.97) * roadw / 1.1) ** 2) * below
        tr_add(rgb, e * 1.0, "#ff2a1a")
        glow(np.clip(e, 0, 1), "#ff3a1a")
        e2 = np.exp(-((lx - side * 0.97) * roadw / 4) ** 2) * below
        tr_add(rgb, e2 * 0.25, "#ff2a1a")
    ph = np.modf(z * 1.6 + 2 * t)[0] % 1.0
    for lane_x in (-0.34, 0.34):
        dash = np.exp(-((lx - lane_x) * roadw / 0.9) ** 2) * (ph < 0.45) * on
        tr_add(rgb, dash * 0.9, "#ffd070")
        glow(np.clip(dash, 0, 1) * 0.8, "#ffd070")
    # posts with lights along both sides, rushing past
    php = np.modf(z * 0.8 + 2 * t)[0] % 1.0
    for side in (-1, 1):
        post = np.exp(-((lx - side * 1.25) * roadw / 1.4) ** 2) * below * np.exp(-((php - 0.05) / 0.03) ** 2)
        tr_add(rgb, post * 1.2, "#ff8a3a")
        glow(np.clip(post, 0, 1), "#ff8a3a")
    # sparks flying up off the road
    for i in range(26):
        ph0 = rng.random()
        p = (t * 2 + ph0) % 1.0
        sx = VX + (rng.random() - 0.5) * 300 * (0.3 + p)
        sy = 512 - 30 * rng.random() - 110 * p + 70 * p * p
        sl = av_win(xs, ys, S, sx - 6, sy - 6, sx + 6, sy + 6)
        if sl is None:
            continue
        m = np.exp(-(np.hypot(xs[sl] - sx, (ys[sl] - sy) * 0.6)) ** 2 / 1.2) * (1 - p)
        tr_add(rgb[sl], m * 1.4, "#ffc060")
    # a purple neon bar down the left side
    nb = np.exp(-((xs - 16) / 1.6) ** 2) * (ys > 56) * (ys < 300)
    tr_add(rgb, nb * 1.1, "#d06aff")
    tr_add(rgb, np.exp(-((xs - 16) / 8) ** 2) * (ys > 50) * (ys < 306) * 0.25, "#9a3aff")
    glow(np.clip(nb, 0, 1), "#d06aff")
    # the race car seen from behind, bouncing a little, flames from the exhausts
    av_race_car(rgb, glow, xs, ys, S, t, 160, 482 + 1.2 * math.sin(math.tau * 2 * t), k=1.45)
    grit = pnoise(256, 160, 60, 71, 2)
    gg = grit[(ys * 0.5).astype(np.int32) % 256, (xs * 0.5).astype(np.int32) % 160]
    tr_add(rgb, (gg - 0.5) * 0.12, "#ffffff")
    # a chequered strip across the top, waving
    wv = 3.5 * np.sin(xs * 0.05 - math.tau * t)
    yy = ys - 24 - wv
    chk = ((np.floor(xs / 9 + wv * 0.05) + np.floor(yy / 9)) % 2 == 0)
    strip = np.clip((9 - np.abs(yy)) * S + 0.5, 0, 1)
    shade = 0.75 + 0.25 * np.cos(xs * 0.05 - math.tau * t)
    tr_lay(rgb, strip, "#0c0c10")
    tr_lay(rgb, strip * chk * shade, "#f2f2f2")
    vcx, vcy, vR = VX, VY, 112
    av_rising_notes(rgb, glow, xs, ys, S, t, vcx, vcy, vR, "#ffd8b0")
    av_vinyl(rgb, glow, xs, ys, S, t, vcx, vcy, vR, tint="#ff6a2a", rim="#ffa060", label="#1a0a0a",
             label_ink="#ff5a2a", note_col="#ffffff")
    av_finish(cv, rgb, glow, X, Y, vig=0.6)


# ---- 5. Storm Water: a grey storm over black water, rain, a cold light breaking through the clouds, lightning once a
# loop, dark shapes reaching up out of the water, and a clear smoke-silver record.

def av_storm_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    HZ = 330
    flash = math.exp(-(((t - 0.53) % 1.0) / 0.04) ** 2) if (t - 0.5) % 1.0 < 0.2 else 0.0
    rgb = tr_vgrad(Y, S, ["#0a0d14", "#141a24", "#222a36", "#3a4452", "#56606e"], 0, HZ)
    lbx, lby = 214, 128
    rl = np.hypot(xs - lbx, (ys - lby) * 1.3)
    tr_add(rgb, np.exp(-rl / 50) * 0.45, "#c8d6ea")
    glow(np.exp(-rl / 26) * 0.6, "#dfe8f6")
    cl = nf_clouds(X, Y, S, t, 909, 3, 40)
    cl2 = nf_clouds(X, Y, S, t, 910, 6, -24)
    dens = np.clip((cl * 0.65 + cl2 * 0.35 - 0.42) * 2.6, 0, 1) * np.clip((HZ - 20 - ys) / 80, 0, 1)
    lit = np.clip(1 - rl / 140, 0, 1)
    cc = np.asarray(hexc("#1a1f28")[:3]) * (1 - lit[..., None]) + np.asarray(hexc("#8a96a8")[:3]) * lit[..., None]
    rgb[...] = rgb * (1 - dens[..., None] * 0.85) + cc * dens[..., None] * 0.85
    tr_add(rgb, dens * np.clip(cl2 - 0.5, 0, 1) * lit * 0.6, "#e8f0ff")
    # lightning once a loop, far left, with a sky flash
    if flash > 0.02:
        r_ = np.random.default_rng(66)
        pts = [(64, 0)]
        while pts[-1][1] < HZ - 10:
            x, y = pts[-1]
            pts.append((x + (r_.random() - 0.5) * 22, y + 10 + r_.random() * 14))
        bolt = av_stroke(xs, ys, S, pts, 1.6)
        br = [pts[6], (pts[6][0] + 24, pts[6][1] + 30), (pts[6][0] + 30, pts[6][1] + 52)]
        bolt = np.maximum(bolt, av_stroke(xs, ys, S, br, 1.0))
        tr_add(rgb, (bolt + evc_blur(bolt, 4 * S) * 0.6) * flash * 1.5, "#e0ecff")
        glow(np.clip(bolt * flash * 1.5, 0, 1), "#e8f0ff")
        tr_add(rgb, np.exp(-np.hypot(xs - 64, ys - 160) / 120) * flash * 0.35 * (ys < HZ), "#b8c8e8")
    # far shore
    ridge = HZ - 6 - 5 * np.sin(xs * 0.04 + 0.6) - 3 * np.sin(xs * 0.11)
    tr_lay(rgb, np.clip((ys - ridge) * S + 0.5, 0, 1), "#10141c")
    # the black water: the light's long reflection shimmering, rings spreading where rain lands
    wat = np.clip((ys - HZ) * S + 0.5, 0, 1)
    wc = tr_vgrad(Y, S, ["#141a24", "#0a0e14", "#05070a"], HZ, 512)
    rgb[...] = rgb * (1 - wat[..., None]) + wc * wat[..., None]
    shim = 0.5 + 0.5 * np.sin(ys * 1.7 + 3 * np.sin(xs * 0.2) - math.tau * 2 * t)
    refl = np.exp(-((xs - lbx) / np.maximum(10 + (ys - HZ) * 0.25, 1.0)) ** 2) * wat * np.exp(-(ys - HZ) / 120)
    tr_add(rgb, refl * shim * 0.45, "#b8c8e0")
    tr_add(rgb, wat * flash * 0.2, "#b8c8e8")
    rng = np.random.default_rng(1220)
    for i in range(9):
        rx, ry, ph = rng.random() * 320, HZ + 20 + rng.random() * 170, rng.random()
        p = (t + ph) % 1.0
        rr = 3 + 22 * p
        sl = av_win(xs, ys, S, rx - rr - 3, ry - rr * 0.35 - 3, rx + rr + 3, ry + rr * 0.35 + 3)
        if sl is None:
            continue
        d = np.hypot(xs[sl] - rx, (ys[sl] - ry) * 2.8)
        tr_add(rgb[sl], np.exp(-((d - rr) / 0.6) ** 2) * (1 - p) * 0.35, "#a8b8d0")
    # dark shapes reaching up out of the water, swaying
    for i, (bx, h_, w_, ph) in enumerate([(22, 120, 9, 0.1), (62, 80, 7, 0.6), (270, 130, 10, 0.35),
                                          (304, 90, 7, 0.8), (112, 56, 6, 0.2), (222, 64, 6, 0.55)]):
        pts = []
        for k in range(16):
            f = k / 15
            sway = 9 * f * f * math.sin(math.tau * (t + ph) + f * 2.4)
            pts.append((bx + sway + 6 * math.sin(f * 3 + i), 512 + 4 - h_ * f, w_ * (1 - f * 0.8)))
        m = np.zeros(xs.shape, np.float32)
        for (x0, y0, w0), (x1, y1, w1) in zip(pts[:-1], pts[1:]):
            m = np.maximum(m, av_stroke(xs, ys, S, [(x0, y0), (x1, y1)], (w0 + w1) / 2 * 2))
        # an open hand at the top: a palm, four fingers spread and a thumb
        tx, ty, tw = pts[-1]
        hs = 0.8 + 0.25 * (w_ / 10)
        m = np.maximum(m, av_stroke(xs, ys, S, [(tx, ty + 1), (tx, ty - 5 * hs)], 9 * hs))
        for k, fa in enumerate((-0.42, -0.14, 0.14, 0.42)):
            ln = (11 if k in (1, 2) else 9) * hs
            curl = 0.12 * math.sin(math.tau * (t + ph) + k)
            a = -math.pi / 2 + fa + curl
            fx0, fy0 = tx + (k - 1.5) * 2.2 * hs, ty - 8 * hs
            m = np.maximum(m, av_stroke(xs, ys, S, [(fx0, fy0), (fx0 + ln * math.cos(a), fy0 + ln * math.sin(a))],
                                        2.4 * hs))
        sg = 1 if i % 2 else -1
        m = np.maximum(m, av_stroke(xs, ys, S, [(tx + sg * 4 * hs, ty - 2 * hs), (tx + sg * 10 * hs, ty - 8 * hs)],
                                    2.6 * hs))
        tr_add(rgb, evc_blur(m, 6 * S) * 0.18, "#5a6a84")
        tr_lay(rgb, m, "#020305")
        tr_add(rgb, np.clip(m - evc_blur(m, 1.2 * S), 0, 1) * 0.6, "#8a9ab4")
    # a lone figure in a long dark coat standing in the water, seen as a silhouette
    fx, fw = 160, 468
    fig = evc_poly_mask(cv, [[(x * S, y * S) for x, y in
                              [(fx + 7.5 * math.cos(a), fw - 118 + 9 * math.sin(a)) for a in np.linspace(0, math.tau, 24)]]])
    fig = np.maximum(fig, av_stroke(xs, ys, S, [(fx, fw - 110), (fx, fw - 100)], 7))     # neck
    coat = [(fx - 5, fw - 103), (fx + 5, fw - 103), (fx + 18, fw - 97), (fx + 22, fw - 90), (fx + 20, fw - 60),
            (fx + 25, fw - 2), (fx + 3, fw - 2), (fx, fw - 30), (fx - 3, fw - 2), (fx - 25, fw - 2),
            (fx - 20, fw - 60), (fx - 22, fw - 90), (fx - 18, fw - 97)]
    fig = np.maximum(fig, evc_poly_mask(cv, [[(x * S, y * S) for x, y in coat]]))
    for sg in (-1, 1):                                                                   # arms, a gap from the coat
        fig = np.maximum(fig, av_stroke(xs, ys, S, [(fx + sg * 21, fw - 92), (fx + sg * 27, fw - 60),
                                                    (fx + sg * 28, fw - 42)], 7))
        fig = np.maximum(fig, av_stroke(xs, ys, S, [(fx + sg * 28, fw - 42), (fx + sg * 28.5, fw - 36)], 5.5))
    refl_f = np.zeros_like(fig)                                                        # his reflection, rippling
    src_y = (2 * fw - ys + 1.2 * np.sin(ys * 0.9 - math.tau * 2 * t)) * S
    src_x = (xs + 1.0 * np.sin(ys * 0.7 + math.tau * t)) * S
    yi = np.clip(src_y.astype(np.int32), 0, fig.shape[0] - 1)
    xi = np.clip(src_x.astype(np.int32), 0, fig.shape[1] - 1)
    refl_f = fig[yi, xi] * (ys > fw) * np.exp(-np.clip(ys - fw, 0, None) / 40)
    fig = fig * (ys < fw)
    beam_c = (fx - 214) / (fw - 128)
    bx_ = 214 + (ys - 128) * beam_c
    beam = np.exp(-((xs - bx_) / (10 + (ys - 128) * 0.12)) ** 2) * (ys > 128) * (ys < fw + 6)
    tr_add(rgb, beam * 0.12 * (0.85 + 0.15 * math.sin(math.tau * t)), "#c8d6ea")
    tr_add(rgb, np.exp(-np.hypot(xs - fx, (ys - fw) * 3) / 30) * 0.25, "#b8c8e0")       # light pooling on the water
    tr_lay(rgb, refl_f * 0.55, "#030406")
    tr_add(rgb, evc_blur(fig, 5 * S) * 0.25, "#6a7a94")
    tr_lay(rgb, fig, "#030406")
    rim_ = np.clip(fig - nshift_f(fig, -2), 0, 1) if False else np.clip(fig - evc_blur(fig, 1.0 * S), 0, 1)
    tr_add(rgb, rim_ * (xs > fx) * 0.7, "#a8b8d0")
    for k in range(3):                                                                   # rings round his legs
        p = (t + k / 3) % 1.0
        rr = 22 + 34 * p
        d = np.hypot(xs - fx, (ys - fw) * 3.2)
        tr_add(rgb, np.exp(-((d - rr) / 0.8) ** 2) * (1 - p) * 0.4 * (ys > fw - 3), "#a8b8d0")
    # rain
    col_id = np.floor((xs - 0.22 * ys) / 3.2)
    r1, r2 = _av_hash(col_id, 1), _av_hash(col_id, 2)
    cxp = (xs - 0.22 * ys) - (col_id + 0.5) * 3.2
    seg = np.modf(ys / 70 - 2 * t + r1 + 10)[0] < 0.16
    rain = seg * (r2 < 0.45) * np.exp(-(cxp / 0.35) ** 2)
    tr_add(rgb, rain * 0.22, "#c8d4e8")
    vcx, vcy, vR = 160, 222, 112
    av_rising_notes(rgb, glow, xs, ys, S, t, vcx, vcy, vR, "#e8f0ff")
    av_vinyl(rgb, glow, xs, ys, S, t, vcx, vcy, vR, tint="#b8c6dc", rim="#e8f0ff", label="#1c222c",
             label_ink="#c8d4e4", note_col="#ffffff")
    av_finish(cv, rgb, glow, X, Y, vig=0.6)


# ---- 6. Cosmic Party: deep space full of bright cartoon planets (one ringed), stars, a nebula, falling confetti and
# cyan hologram sparks orbiting a crystal-clear record.

def av_party_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    rgb = tr_vgrad(Y, S, ["#07041a", "#120830", "#1e0a46", "#2a0c52", "#160830"], 0, 512)
    n1 = nf_clouds(X, Y, S, t, 61, 3, 20)
    n2 = nf_clouds(X, Y, S, t, 62, 4, -16)
    tr_add(rgb, np.clip(n1 - 0.45, 0, 1) * 0.9, "#ff3ab0")
    tr_add(rgb, np.clip(n2 - 0.48, 0, 1) * 0.8, "#2ad8ff")
    rng = np.random.default_rng(2021)
    for i in range(140):
        px, py = rng.random() * 320, rng.random() * 512
        br = rng.random() ** 2
        tw = 0.55 + 0.45 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
        sl = av_win(xs, ys, S, px - 6, py - 6, px + 6, py + 6)
        if sl is None:
            continue
        d2 = (xs[sl] - px) ** 2 + (ys[sl] - py) ** 2
        core = np.exp(-d2 / (0.3 + br)) * (0.4 + 0.6 * br) * tw
        tr_add(rgb[sl], core, ["#ffffff", "#ffe0f8", "#d0f8ff", "#fff0b0"][i % 4])
    # cartoon planets with a bold outline, bands and a highlight
    for (px, py, pr, c1, c2, ring, ph) in [(58, 76, 30, "#ff6a3a", "#ffb03a", True, 0.0),
                                           (258, 78, 32, "#3ad8ff", "#9af0ff", True, 0.3),
                                           (282, 420, 26, "#ff5ad8", "#ffd0f0", True, 0.6),
                                           (40, 432, 16, "#ffe04a", "#ff8a2a", False, 0.8),
                                           (250, 300, 9, "#8a6aff", "#d0c0ff", False, 0.45)]:
        py += 4 * math.sin(math.tau * (t + ph))
        sl = av_win(xs, ys, S, px - pr * 2.2, py - pr * 1.4, px + pr * 2.2, py + pr * 1.4)
        if sl is None:
            continue
        dx, dy = xs[sl] - px, ys[sl] - py
        d = np.hypot(dx, dy)
        sub = rgb[sl]
        tilt = -0.35
        ru, rv = dx * math.cos(tilt) + dy * math.sin(tilt), -dx * math.sin(tilt) + dy * math.cos(tilt)
        er = np.hypot(ru / (pr * 1.9), rv / (pr * 0.5))
        ringm = (np.clip((1 - er) * pr * S * 0.5 + 0.5, 0, 1) * np.clip((er - 0.72) * pr * S * 0.5 + 0.5, 0, 1)) if ring else 0 * d
        back = ringm * (rv < 0)
        tr_lay(sub, back, c2)
        body = np.clip((pr - d) * S + 0.5, 0, 1)
        band = 0.5 + 0.5 * np.sin((rv / pr) * 9 + math.tau * t * 0)
        col = np.asarray(hexc(c1)[:3]) * (1 - 0.25 * band[..., None]) + np.asarray(hexc(c2)[:3]) * 0.25 * band[..., None]
        light = np.clip(1.15 - np.hypot(dx + pr * 0.4, dy + pr * 0.4) / (pr * 1.6), 0.45, 1.1)
        sub[...] = sub * (1 - body[..., None]) + col * light[..., None] * body[..., None]
        tr_lay(sub, np.clip((pr * 0.22 - np.hypot(dx + pr * 0.42, dy + pr * 0.42)) * S + 0.5, 0, 1) * 0.7, "#ffffff")
        outl = np.exp(-((d - pr) * S / 1.6) ** 2)
        tr_lay(sub, outl * 0.9, "#14061e")
        front = ringm * (rv >= 0)
        tr_lay(sub, front, c2)
        if ring:
            tr_lay(sub, front * np.exp(-((er - 0.86) * pr / 0.8) ** 2) * 0.5, "#ffffff")
    # a comet streaking across once a loop
    f = t
    hx_, hy_ = -20 + 360 * f, 140 + 60 * f
    ux, uy = 360 / math.hypot(360, 60), 60 / math.hypot(360, 60)
    pxx, pyy = xs - hx_, ys - hy_
    along = -(pxx * ux + pyy * uy)
    across = np.abs(-pxx * uy + pyy * ux)
    tail = np.clip(1 - along / 70, 0, 1) * (along > -2) * np.exp(-across ** 2 / np.maximum(1.2 + along * 0.05, 0.5))
    tr_add(rgb, tail * 1.2, "#bff8ff")
    tr_add(rgb, tail * np.clip(along / 70, 0, 1) * 0.6, "#ff6ad8")
    glow(np.clip(tail, 0, 1), "#bff8ff")
    # chunky cartoon stars with a dark outline, pulsing
    for i, (sx, sy, sr, sc_) in enumerate([(132, 40, 9, "#ffe04a"), (300, 190, 7, "#ff6ad8"), (24, 250, 8, "#7af8ff"),
                                           (190, 390, 7, "#ffe04a"), (110, 470, 9, "#ff8a3a"), (310, 330, 6, "#9aff6a"),
                                           (24, 150, 6, "#ff6ad8"), (200, 140, 5, "#ffffff")]):
        k_ = 1 + 0.15 * math.sin(math.tau * (t * 2 + i * 0.3))
        pts = []
        for k in range(10):
            a = -math.pi / 2 + k * math.tau / 10 + 0.2 * math.sin(math.tau * t + i)
            rr = sr * k_ * (1 if k % 2 == 0 else 0.45)
            pts.append((sx + rr * math.cos(a), sy + rr * math.sin(a)))
        m = evc_poly_mask(cv, [[(x * S, y * S) for x, y in pts]])
        tr_lay(rgb, m, sc_)
        tr_lay(rgb, np.clip(m - evc_blur(m, 0.9 * S), 0, 1) * 1.0, "#14061e")
        glow(m * 0.5, sc_)
    # confetti falling and tumbling
    cols = ["#ff3a8a", "#3ae0ff", "#ffe04a", "#8aff6a", "#ff8a2a", "#c06aff", "#ffffff"]
    for i in range(70):
        x0, y0, ph = rng.random() * 320, rng.random() * 512, rng.random()
        y = (y0 + 512 * t) % 540 - 14
        x = x0 + 6 * math.sin(math.tau * (t * 2 + ph))
        spin = math.tau * (t * (1 + i % 2) + ph)
        w_, h_ = 2.6, 1.3 + 1.3 * abs(math.cos(spin))
        sl = av_win(xs, ys, S, x - 4, y - 4, x + 4, y + 4)
        if sl is None:
            continue
        rot = spin * 0.5
        dx, dy = xs[sl] - x, ys[sl] - y
        u, v = dx * math.cos(rot) + dy * math.sin(rot), -dx * math.sin(rot) + dy * math.cos(rot)
        m = np.clip((w_ - np.abs(u)) * S + 0.5, 0, 1) * np.clip((h_ - np.abs(v)) * S + 0.5, 0, 1)
        tr_lay(rgb[sl], m, cols[i % len(cols)])
    vcx, vcy, vR = 160, 232, 112
    # cyan hologram sparks orbiting the record on a tilted ring (each goes once round a loop)
    for i in range(18):
        a = math.tau * (i / 18 + t)
        ox, oy = vcx + (vR + 18) * math.cos(a), vcy + (vR + 18) * 0.32 * math.sin(a) + 40 * math.cos(a) * 0.0
        oy = vcy + (vR + 18) * math.sin(a) * 0.3 - (vR + 18) * math.cos(a) * 0.18
        sl = av_win(xs, ys, S, ox - 8, oy - 8, ox + 8, oy + 8)
        if sl is None:
            continue
        m = np.exp(-((xs[sl] - ox) ** 2 + (ys[sl] - oy) ** 2) / 2.2)
        tr_add(rgb[sl], m * 1.1, "#7af8ff")
    av_rising_notes(rgb, glow, xs, ys, S, t, vcx, vcy, vR, "#9af8ff")
    av_vinyl(rgb, glow, xs, ys, S, t, vcx, vcy, vR, tint="#eef6ff", rim="#9af8ff", label="#ffffff",
             label_ink="#ff3aa8", note_col="#ffffff", body=0.6)
    # the front half of the orbit glows over the disc
    for i in range(18):
        a = math.tau * (i / 18 + t)
        if math.sin(a) < 0:
            continue
        ox = vcx + (vR + 18) * math.cos(a)
        oy = vcy + (vR + 18) * math.sin(a) * 0.3 - (vR + 18) * math.cos(a) * 0.18
        sl = av_win(xs, ys, S, ox - 8, oy - 8, ox + 8, oy + 8)
        if sl is None:
            continue
        m = np.exp(-((xs[sl] - ox) ** 2 + (ys[sl] - oy) ** 2) / 2.2)
        tr_add(rgb[sl], m * 1.1, "#7af8ff")
        g = np.zeros(xs.shape, np.float32)
        g[sl] = np.clip(m * 1.2, 0, 1)
        glow(g, "#7af8ff")
    av_finish(cv, rgb, glow, X, Y, vig=0.65)




# ---- John's own painting as a cape: his road-to-the-moon painting (lettering painted out), a clear pink record over
# the moon, his fireworks bursting in turn, twinkling stars.
_AV_ART = {}


def av_art(name, w, h):
    key = (name, w, h)
    if key not in _AV_ART:
        im = Image.open(ROOT / "scripts/cosmetics-wave3/art" / name).convert("RGB").resize((w, h), Image.LANCZOS)
        _AV_ART[key] = np.asarray(im, np.float32) / 255.0
    return _AV_ART[key].copy()


# the road's centre line from the bend under the moon down to the bottom left (design units), and how big the car is
# at each point (1 = as painted)
AV_ROAD = [(157, 300, 0.30), (161, 322, 0.48), (152, 350, 0.75), (138, 374, 1.0), (112, 420, 1.28), (78, 464, 1.55),
           (38, 512, 1.85), (8, 548, 2.1)]


AV_CAR_U = 0.8        # how far down the road the car gets in one loop (less = smaller steps between frames)


def av_road_pose(u):
    """Where the car is (x, y, scale, tilt) at u (0 at the bend .. 1 off the bottom). It slides round the bend, tail out,
    then straightens up."""
    u = min(max(u, 0.0), 1.0)
    f = u * (len(AV_ROAD) - 1)
    k = min(int(f), len(AV_ROAD) - 2)
    w = f - k
    x0, y0, s0 = AV_ROAD[k]
    x1, y1, s1 = AV_ROAD[k + 1]
    x, y, sc = x0 + (x1 - x0) * w, y0 + (y1 - y0) * w, s0 + (s1 - s0) * w
    tilt = -0.32 * math.sin(math.pi * min(u / 0.45, 1.0)) + 0.05 * math.sin(math.tau * u * 3) * (u > 0.45)
    x += 9 * math.sin(math.pi * min(u / 0.45, 1.0))                    # the tail swinging out round the bend
    return x, y, sc, tilt


def av_road_outer(cv):
    X, Y, S = tr_setup(cv)
    t = av_frame_t(cv)
    glow = TrGlow(cv)
    xs, ys = X / S, Y / S
    rgb = av_art("tpne-road-nocar.png", cv.w, cv.h)
    base = rgb.copy()
    # the moon turning into a globe for a moment: faint meridians and parallels glowing across it while the 999 holds
    moon = np.clip(((base[..., 0] > 0.82) & (base[..., 1] > 0.74) & (base[..., 2] > 0.5) & (ys < 330)).astype(np.float32), 0, 1)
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
        tr_lay(rgb, m * fade * 0.9, "#fff2f6")
        glow(m * fade, "#ffe0ee")
    rng = np.random.default_rng(321)
    for i in range(40):
        px, py = rng.random() * 320, rng.random() * 150
        tw = 0.5 + 0.5 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
        sl = av_win(xs, ys, S, px - 4, py - 4, px + 4, py + 4)
        if sl is None:
            continue
        tr_add(rgb[sl], np.exp(-((xs[sl] - px) ** 2 + (ys[sl] - py) ** 2) / 0.5) * tw * 0.6, "#ffffff")
    smoke_c = np.asarray(hexc("#f3e9ef")[:3])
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
    smoke(nine * 1.05)
    glow(np.clip(nine, 0, 1) * 0.3, "#ffe8f2")
    whole = float(np.clip((P - 1.15) / 0.25, 0, 1)) * (1 - fade)       # the 999 is complete
    if whole > 0.01:
        # smoke angel wings either side of the 999, beating slowly
        for side in (-1, 1):
            ax_ = (gx0 - 3) if side < 0 else (gx1 + 3)
            ay_ = gy0 + (gy1 - gy0) * 0.45
            beat = 0.12 * math.sin(math.tau * 2 * t)
            wing = np.zeros(xs.shape, np.float32)
            for k in range(7):                       # feathers fanning from the top (long) to the bottom (short)
                L_ = 58 - 6 * k
                a0 = 0.95 - k * 0.24 + beat * (1 - k / 7)
                pts = []
                for q in range(12):
                    f = q / 11
                    a = a0 - 0.35 * f
                    pts.append((ax_ + side * L_ * f * math.cos(a), ay_ - L_ * f * math.sin(a)))
                w0 = 8.5 - k * 0.5
                for q in range(len(pts) - 1):
                    wing = np.maximum(wing, av_stroke(xs, ys, S, [pts[q], pts[q + 1]], w0 * (1 - 0.7 * q / 11), soft=3))
            smoke(wing * whole * (0.5 + 0.5 * puff))
            glow(np.clip(wing, 0, 1) * whole * 0.25, "#ffe8f2")
        # a halo over the middle 9
        hx_, hy_ = (gx0 + gx1) / 2, gy0 - 9 - 1.5 * math.sin(math.tau * 2 * t)
        ring = np.exp(-((np.hypot((xs - hx_) / 20, (ys - hy_) / 5.5) - 1) * 6 / 0.55) ** 2)
        pulse = 0.8 + 0.2 * math.sin(math.tau * 4 * t)
        hw = whole * (1 - fade) ** 2
        tr_add(rgb, ring * hw * pulse * 0.9, "#fff1b8")
        tr_add(rgb, evc_blur(ring, 4 * S) * hw * 0.6, "#ffd86a")
        glow(np.clip(ring * hw * pulse * 1.3, 0, 1), "#fff1b8")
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
            tr_draw_butterfly(rgb, glow, X, Y, bx_ * S, by_ * S, (9 + 4 * rngb.random()) * S, op,
                              0.3 * math.sin(math.tau * q + k), "#cfeeff", "#4aa8ee", edge="#16224a", alpha=al,
                              glow_k=0.6)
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
    tr_lay(rgb, sh * 0.35, "#2a1a24")
    rgb[...] = rgb * (1 - wa[..., 3:]) + wa[..., :3] * wa[..., 3:]
    # little blue butterflies fluttering over the marigolds
    for i, (bx_, by_, sz, ph) in enumerate([(262, 412, 11, 0.1), (300, 456, 12, 0.45), (236, 488, 11, 0.75),
                                             (24, 394, 9, 0.3), (290, 372, 9, 0.6)]):
        cx_ = bx_ + 9 * math.cos(math.tau * (t + ph))
        cy_ = by_ + 6 * math.sin(math.tau * (2 * t + ph))
        op = 0.55 + 0.45 * math.cos(math.tau * (5 * t + ph))
        tr_draw_butterfly(rgb, glow, X, Y, cx_ * S, cy_ * S, sz * S, op, 0.3 * math.sin(math.tau * (t + ph)),
                          "#cfeeff", "#4aa8ee", edge="#16224a", glow_k=0.35)
    av_finish(cv, rgb, glow, X, Y, vig=0.85)


def av_text_mask(cv, text, cx, cy, h, rot, squash):
    """Mask of `text` in Evade's display face, h design units tall, squashed (perspective on the road) and turned."""
    S = cv.w / 320.0
    from PIL import ImageFont
    f = ImageFont.truetype(str(NF_FONT), max(8, int(h * S * 4)))
    bb = f.getbbox(text)
    im = Image.new("L", (bb[2] - bb[0] + 8, bb[3] - bb[1] + 8), 0)
    ImageDraw.Draw(im).text((4 - bb[0], 4 - bb[1]), text, fill=255, font=f)
    im = im.resize((max(1, im.size[0] // 4), max(1, int(im.size[1] * squash / 4))), Image.LANCZOS)
    im = im.rotate(math.degrees(rot), resample=Image.BICUBIC, expand=True)
    out = Image.new("L", (cv.w, cv.h), 0)
    out.paste(im, (int(cx * S - im.size[0] / 2), int(cy * S - im.size[1] / 2)))
    return np.asarray(out, np.float32) / 255.0


def av_art_rgba(name):
    key = (name, "rgba")
    if key not in _AV_ART:
        im = Image.open(ROOT / "scripts/cosmetics-wave3/art" / name).convert("RGBA")
        if name == "tpne-car.png":                    # ANTI on the number plate
            from PIL import ImageFont
            d = ImageDraw.Draw(im)
            f = ImageFont.truetype(str(NF_FONT), 26)
            bb = f.getbbox("ANTI")
            d.text((216 - (bb[2] + bb[0]) / 2, 309 - (bb[3] + bb[1]) / 2), "ANTI", fill=(30, 26, 40, 255), font=f)
        _AV_ART[key] = im
    return _AV_ART[key]


av_item("vinyl_party_road_cape", "999",
        "A painted road running to a giant moon through pink mountains and marigold fields: a blue car drifts round the "
        "bend in a cloud of tyre smoke that rises and writes 999 across the sky, while fireworks burst.",
        av_road_outer, lining_hd("#5a1a4a", "#2a0a24", "#ff7ac8"), ("#2a0a24", "#ff7ac8", "#ffd0ea"), frametime=5)
