# ---------------------------------------------------------------------------------------------- wave 3: Nines Forever
# Run inside build-cosmetics.py after 14_tribute_capes.py (its tr_* helpers are in scope).
#
# Nines Forever Cape: a tribute cape drawn as a painted dusk poster, not pixel art. A big 999 written in lit cloud
# across the sky (each nine is literally a six turned upside down, in Evade's own display face), two thin cyan rings of
# hologram light orbiting it, a broken-heart constellation, a swarm of blue and lavender butterflies, shooting stars, a
# city skyline on a lake, and a hooded listener in headphones sitting on the edge of a cloud. Every shape is original;
# no names, faces, logos, album art or lyrics.
#
# 32 texels per unit (320 x 512 face), 12 frames of 1024 x 320 (3840 px strip), one seamless cycle. Painted at three
# times the size and averaged down for smooth edges, then kept in 262,144 colours (6 bits a channel with a faint
# dither) as a full-colour PNG: about 1.9 MB, under the client's 2 MiB limit. A calm 3 second loop that the game
# blends frame to frame.

NF_SCALE = 32
NF_FRAMES = 12
NF_CYCLE = 12
NF_FONT = ROOT / "src/main/resources/assets/evade/font/inter-display-bold.ttf"

_NF_GLYPH = {}


def nf_six(cv, px):
    """Anti-aliased mask of a '6' in the display face, `px` texels tall, cropped to its ink box (cached)."""
    from PIL import ImageFont
    key = (round(px, 2),)
    if key not in _NF_GLYPH:
        ss = 4
        font = ImageFont.truetype(str(NF_FONT), int(px * ss * 1.38))
        im = Image.new("L", (int(px * ss * 2), int(px * ss * 2)), 0)
        ImageDraw.Draw(im).text((px * ss * 0.3, px * ss * 0.1), "6", font=font, fill=255)
        im = im.crop(im.getbbox())
        _NF_GLYPH[key] = im
    return _NF_GLYPH[key]


def nf_digits(cv, cx, cy, h, gap, angles):
    """Mask (0..1) of three sixes, each turned by its angle (degrees; 180 makes it a nine), centred on (cx, cy)."""
    ss = 4
    g = nf_six(cv, h)
    gw, gh = g.size
    big = Image.new("L", (cv.w * ss, cv.h * ss), 0)
    total = 3 * gw + 2 * gap * ss
    x0 = cx * ss - total / 2
    for i, a in enumerate(angles):
        r = g.rotate(a, resample=Image.BICUBIC, expand=True)
        dcx = x0 + i * (gw + gap * ss) + gw / 2
        big.paste(r, (int(dcx - r.size[0] / 2), int(cy * ss - r.size[1] / 2)), r)
    return np.asarray(big.resize((cv.w, cv.h), Image.BOX), np.float32) / 255.0


def nf_clouds(X, Y, S, t, seed, cells, drift):
    """A soft fbm cloud field (0..1) drifting `drift` design units a cycle: drawn twice a cycle apart and faded across
    it, so it loops."""
    W, H = 320, 512
    n = pnoise(H, W, cells, seed, 5, 0.55)
    xs, ys = (X / S), (Y / S)

    def at(off):
        return n[(ys.astype(np.int32)) % H, ((xs - off).astype(np.int32)) % W]
    return at(drift * t) * (1 - t) + at(drift * (t - 1)) * t


def nf_butterfly(rgb, glow, X, Y, cx, cy, size, open_, rot, hue, alpha=1.0):
    """A realistic iridescent butterfly (morpho-like): velvet black base and border, electric blue-violet scales that
    shift colour as the wings turn, white spots along the border, fine dark veins, a furry body."""
    b = tr_butterfly(X, Y, cx, cy, size, open_, rot)
    if b is None:
        return
    sl, m = b
    sub = rgb[sl]
    rr = m["rr"]
    op = m["open"]
    # iridescence: open wings flash cyan-blue, turning wings go violet
    c_open = np.array([0.25, 0.75, 1.0]) * (1 - hue) + np.array([0.75, 0.35, 1.0]) * hue
    c_turn = np.array([0.45, 0.18, 0.85])
    sheen = np.clip(op * 1.2, 0, 1)
    scales = c_open * sheen + c_turn * (1 - sheen)
    inner = np.clip(1 - rr / 0.95, 0, 1)
    f = np.clip((rr - 0.08) / 0.75, 0, 1)
    body_dark = np.array([0.03, 0.02, 0.08])
    col = body_dark[None, None] * (1 - f[..., None]) ** 2 + scales[None, None] * (1 - (1 - f[..., None]) ** 2)
    col = col * (0.75 + 0.45 * np.clip(1 - np.abs(rr - 0.5) / 0.35, 0, 1))[..., None]
    a = (m["wing"] * alpha)[..., None]
    sub[...] = sub * (1 - a) + col * a
    tr_lay(sub, m["vein"] * 0.45 * alpha, (0.05, 0.03, 0.12))
    tr_lay(sub, m["border"] * alpha, (0.02, 0.01, 0.05))
    dots = m["border"] * (np.abs(np.sin(rr * 30)) > 0.86) * (rr > 0.6)
    tr_lay(sub, dots * 0.85 * alpha, (0.95, 0.95, 1.0))
    tr_lay(sub, m["body"] * alpha, (0.06, 0.04, 0.1))
    g = np.zeros(X.shape, np.float32)
    g[sl] = m["wing"] * (1 - m["border"]) * f * 0.55 * alpha * sheen
    gc = np.zeros(X.shape + (3,), np.float32)
    gc[sl] = np.clip(col * 1.2, 0, 1)
    more = g > glow.a
    glow.c[more] = gc[more]
    glow.a[more] = g[more]


NF_SUN = (84, 338)                                  # the sun, just under the horizon (design units)


def nf_cloud_bank(rgb, glow, X, Y, S, t, puffs, sun, cols, seed, noise_k=0.35, glow_k=0.35):
    """Paints a cumulus bank as puffs drawn back to front: each a ball with a rough fbm edge, lit from the sun side
    (shadow lavender, lit peach, a pink rim on the edge facing the light, cream highlight), bobbing a little by whole
    cycles. puffs: [(x, y, r)] design units, drawn in order."""
    shadow, mid, lit, rim, hi = [np.asarray(hexc(c)[:3]) for c in cols]
    nz = pnoise(128, 128, 6, seed, 4)
    rng = np.random.default_rng(seed)
    h, w = X.shape
    for (px, py, pr) in puffs:
        ph = rng.random()
        py = py + 2.4 * math.sin(math.tau * (t + ph))
        px = px + 1.6 * math.cos(math.tau * (t + ph))
        pr = pr * (1 + 0.025 * math.sin(math.tau * (t + ph * 1.7)))
        R = (pr * 1.25 + 3) * S
        y0, y1 = max(0, int(py * S - R)), min(h, int(py * S + R) + 1)
        x0, x1 = max(0, int(px * S - R)), min(w, int(px * S + R) + 1)
        if y0 >= y1 or x0 >= x1:
            continue
        sl = (slice(y0, y1), slice(x0, x1))
        dx, dy = X[sl] / S - px, Y[sl] / S - py
        d = np.sqrt(dx * dx + dy * dy) / pr
        n = nz[((Y[sl] / S + ph * 128) % 128).astype(np.int32), ((X[sl] / S + ph * 64) % 128).astype(np.int32)]
        edge = d + (n - 0.5) * noise_k * 2 * np.clip(d, 0.3, 1)
        cov = np.clip((1 - edge) * pr * S / 1.6 + 0.5, 0, 1)
        if not cov.any():
            continue
        # sphere-ish normal; light from the sun's direction (and a bit from above)
        nzv = np.sqrt(np.clip(1 - np.minimum(d, 1) ** 2, 0, 1))
        lx, ly = sun[0] - px, sun[1] - py
        ln = math.hypot(lx, ly) + 1e-3
        L = np.array([lx / ln * 0.85, ly / ln * 0.85 - 0.25, 0.45])
        L = L / np.linalg.norm(L)
        nd = (dx / pr) * L[0] + (dy / pr) * L[1] + nzv * L[2]
        lam = np.clip(nd * 0.8 + 0.25 + (n - 0.5) * 0.35, 0, 1)
        col = shadow[None, None] * (1 - lam[..., None]) + mid[None, None] * lam[..., None]
        hot = np.clip((lam - 0.55) / 0.45, 0, 1)[..., None]
        col = col * (1 - hot) + lit[None, None] * hot
        rimm = np.clip((d - 0.72) / 0.28, 0, 1) * np.clip(nd * 1.5, 0, 1)
        col = col * (1 - rimm[..., None]) + rim[None, None] * rimm[..., None]
        hil = np.clip((lam - 0.88) / 0.12, 0, 1)[..., None]
        col = col * (1 - hil) + hi[None, None] * hil
        a = cov[..., None]
        rgb[sl] = rgb[sl] * (1 - a) + col * a
        g = np.zeros(X.shape, np.float32)
        g[sl] = cov * np.clip(rimm + hil[..., 0], 0, 1) * glow_k
        glow(g, cols[3])


def nines_outer(cv):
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
    sx_, sy_ = NF_SUN
    # ---- the dusk sky: night blue at the top through violet and rose to peach and gold at the horizon
    rgb = tr_vgrad(Y, S, ["#141640", "#1e2160", "#33307a", "#55408e", "#8a4e9e", "#c4669e", "#f08c94", "#ffb482",
                          "#ffd49a"], 24, HZ)
    rs = np.sqrt((xs - sx_) ** 2 + ((ys - sy_) * 1.6) ** 2)
    tr_add(rgb, np.exp(-rs / 70) * 0.5, "#ffb070")
    tr_add(rgb, np.exp(-rs / 22) * 0.6, "#fff0c8")
    glow(np.exp(-rs / 26) * 0.8, "#ffe0a8")
    # stars fading out towards the warm horizon, some with four-point sparkles
    rng = np.random.default_rng(1911)
    for i in range(110):
        px, py = rng.random() * 320, 24 + rng.random() * 230
        fade = np.clip(1 - (py - 60) / 200, 0, 1)
        br = rng.random() ** 2
        tw = 0.6 + 0.4 * math.cos(math.tau * (int(rng.integers(1, 3)) * t + rng.random()))
        d2 = (xs - px) ** 2 + (ys - py) ** 2
        core = np.exp(-d2 / (0.35 + br)) * (0.35 + 0.65 * br) * tw * fade
        tr_add(rgb, core, "#fff6ff")
        if br > 0.5:
            sp = (np.exp(-np.abs(xs - px) * 2.5) * np.exp(-np.abs(ys - py) / (5 * br)) +
                  np.exp(-np.abs(ys - py) * 2.5) * np.exp(-np.abs(xs - px) / (5 * br))) * br * tw * fade
            tr_add(rgb, sp * 0.8, "#ffffff")
            glow(np.clip(core + sp, 0, 1), "#ffffff")
    # ---- the broken-heart constellation, upper left: a true heart curve traced in stars, split down a jagged crack
    # into two halves drifting a little apart, each joined by fine lines with a faint pink nebula inside. It beats
    # twice a loop (a soft double pulse) and a spark of light runs round each half's outline.
    hcx, hcy, hsz = 76, 94, 50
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
    # ---- the number written in cloud across the sky: three sixes turned into nines, puffed and lit from below by the
    # sun
    turn = 180
    NX, NY = 206, 150
    M = nf_digits(cv, NX * S, NY * S, 74 * S, 2 * S, [turn, turn, turn])
    cl = nf_clouds(X, Y, S, t, 1912, 9, 12)
    soft = evc_blur(M, 6 * S)
    cl3 = nf_clouds(X, Y, S, t, 1917, 16, -8)
    cov = np.clip((soft * 1.7 + (cl - 0.5) * 0.8 + (cl3 - 0.5) * 0.5 - 0.5) * 2.6, 0, 1)
    # wisps trailing off to the right, like sky-writing smoke
    wisp = np.clip((evc_blur(np.roll(M, int(8 * S), 1), 9 * S) * 1.2 + (cl - 0.5) * 0.8 - 0.45) * 2, 0, 1) * 0.45
    cov = np.maximum(cov, wisp)
    gy, gx = np.gradient(evc_blur(cov, 3 * S))
    lit = np.clip(gy * 10 / S - gx * 3 / S + 0.5 + (cl3 - 0.5) * 0.8, 0, 1)
    c_sh = np.array([0.7, 0.64, 0.92])
    c_mid = np.array([0.92, 0.84, 0.98])
    c_lit = np.array([1.0, 0.76, 0.74])
    ccol = c_sh * (1 - lit[..., None]) + c_mid * lit[..., None]
    ccol = ccol + c_lit * np.clip(lit - 0.6, 0, 1)[..., None] * 0.9
    if storm:
        ccol = ccol * (1 - storm) + (np.array([0.35, 0.08, 0.12]) + ccol * np.array([0.5, 0.1, 0.12])) * storm
    sweep = np.exp(-(((xs - (NX - 140 + 280 * t)) - (ys - NY) * 0.4) / 14) ** 2)
    ccol = ccol * (1 + flash * 0.18 + 0.12 * math.sin(T)) + sweep[..., None] * np.array([0.35, 0.22, 0.3]) * (1 - storm)
    a = cov[..., None]
    rgb = rgb * (1 - a) + np.clip(ccol, 0, 1.3) * a
    glow(cov * (0.35 + 0.4 * lit + flash * 0.4) * (1 - storm * 0.6), "#ffe2f2" if not storm else "#ff6060")
    # ---- a holographic glow round the number (mood from the futuristic, hologram side of the later era; our own
    # shapes): two thin tilted orbit rings of cyan light circling the 999 with sparks running round them, and a
    # drift of teal bokeh rising through the sky.
    holo = 0.55 + 0.45 * flash
    for ri, (rx, ry, tilt, spd, n) in enumerate([(124, 22, -0.13, 1, 6), (104, 15, 0.09, -1, 4)]):
        ct, st_ = math.cos(tilt), math.sin(tilt)
        u = (xs - NX) * ct + (ys - NY - 4) * st_
        v = -(xs - NX) * st_ + (ys - NY - 4) * ct
        rn = np.sqrt((u / rx) ** 2 + (v / ry) ** 2) + 1e-6
        gn = np.sqrt((u / rx ** 2) ** 2 + (v / ry ** 2) ** 2) / rn + 1e-6
        dist = np.abs(rn - 1) / gn
        th = np.arctan2(v / ry, u / rx)
        front = 0.45 + 0.55 * np.clip(np.sin(th), 0, 1)                 # the near half of the ring is brighter
        line = np.exp(-(dist / 0.55) ** 2) * front * holo
        tr_add(rgb, line * 0.9, "#7ff6ff")
        tr_add(rgb, np.exp(-(dist / 3.0) ** 2) * front * 0.18 * holo, "#2ad0ff")
        glow(np.clip(line * 1.2, 0, 1), "#a8faff")
        # comets of light flowing round the ring: each moves on exactly one place a loop, so the loop is seamless
        # and the step between two frames is shorter than a comet's tail (frames blend into each other in game)
        on_ring = np.exp(-(dist / 0.8) ** 2)
        for j in range(n):
            a0 = math.tau * (spd * t / n + j / n + ri * 0.3)
            back = ((a0 - th) * spd) % math.tau                         # angle behind the comet's head
            arc = np.exp(-back / 0.42) * (back < 2.4) + np.exp(-((math.tau - back) / 0.05) ** 2)
            br = (0.45 + 0.55 * max(0.0, math.sin(a0))) * holo
            com = np.clip(arc, 0, 1) * on_ring * br
            tr_add(rgb, com * 1.1, "#e8ffff")
            glow(np.clip(com * 1.5, 0, 1), "#c8ffff")
    rngb = np.random.default_rng(1931)
    for j in range(26):
        bx0, ph, sz = rngb.random() * 320, rngb.random(), 1.0 + rngb.random() * 2.2
        life = (t + ph) % 1.0
        by = 40 + rngb.random() * 290 - life * 30                      # a slow rise, fading in and out
        bx = bx0 + 3 * math.sin(math.tau * (t + ph))
        al = math.sin(math.pi * life) * (0.35 + 0.4 * rngb.random())
        d2 = (xs - bx) ** 2 + (ys - by) ** 2
        bok = np.exp(-(d2 / (sz * sz)) ** 2) * al
        tr_add(rgb, bok * 0.55, "#5ff0e8" if j % 3 else "#b8a0ff")
        glow(np.clip(bok * 0.8, 0, 1), "#8ff8f0" if j % 3 else "#c8b8ff")
    # ---- butterflies drifting across the sky, lavender and white, glowing
    rng = np.random.default_rng(1913)
    flies = [(46, 224, 13, 0), (126, 240, 10, 1), (286, 250, 14, 0), (240, 78, 9, 1), (150, 46, 8, 0),
             (300, 316, 11, 1), (20, 150, 9, 1), (176, 300, 12, 0), (96, 176, 8, 1), (262, 208, 7, 0),
             (60, 286, 7, 1), (164, 250, 9, 1)]
    show_b = 1.0
    for i, (bx0, by0, sz, kind) in enumerate(flies):
        ph = rng.random()
        rx, ry = 6 + rng.random() * 6, 3 + rng.random() * 3
        bx = bx0 + math.cos(math.tau * (t + ph)) * rx
        by = by0 + math.sin(math.tau * (t + ph) * 2) * ry
        # the big ones fan slowly; wings never close to a thin dark line
        op = 0.62 + 0.38 * math.cos(math.tau * ((2 if sz >= 10 else 3) * t + ph))
        rot_ = 0.22 * math.sin(math.tau * (t + ph))
        if show_b:
            if kind == 0:
                tr_draw_butterfly(rgb, glow, X, Y, bx * S, by * S, sz * S, op, rot_, "#c8f0ff", "#3a8aff",
                                  edge="#141040", spots="#ffffff", glow_k=1.0)
            else:
                tr_draw_butterfly(rgb, glow, X, Y, bx * S, by * S, sz * S, op, rot_,
                                  "#fff4ff", "#c8b0f0", edge="#5a4a90", spots="#ffffff", glow_k=0.9)
    # sparkles shed by the cloud 999, drifting down and fading
    for j in range(16):
        ph = rng.random()
        life = (t + ph) % 1.0
        gx0 = NX - 70 + rng.random() * 140
        gy0 = NY + 14 + rng.random() * 50 + life * 22
        al = math.sin(math.pi * life) * (1 - storm)
        d2 = (xs - gx0 - 3 * math.sin(math.tau * (t + ph))) ** 2 + (ys - gy0) ** 2
        sp_ = np.exp(-d2 / 0.7) * al
        tr_add(rgb, sp_, "#fff0fa")
        glow(np.clip(sp_, 0, 1), "#ffffff")
    # ---- far below: a great lake at dusk, a city skyline on its shore against the sunset (stepped towers, two with
    # twin masts), windows coming on and twinkling, the city and the sun reflected in the water
    curve = HZ + ((xs - 160) / 160) ** 2 * 6
    ocean = ys > curve
    ov = np.clip((ys - curve) / 120, 0, 1)
    ocol = np.array([0.4, 0.42, 0.78])[None, None] * (1 - ov[..., None]) + np.array([0.08, 0.1, 0.3])[None, None] * ov[..., None]
    glint = np.exp(-((xs - sx_) / (14 + (ys - curve) * 0.6)) ** 2) * np.exp(-(ys - curve) / 70)
    shim = 0.75 + 0.25 * np.sin(ys * 1.3 + np.sin(xs * 0.09 + T) * 2 - T * 2)
    ocol = ocol + (glint * shim)[..., None] * np.array([1.0, 0.72, 0.5]) * 0.8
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
        tr_add(rgb, bl, "#ff4a5a")
        glow(np.clip(bl, 0, 1), "#ff4a5a")
    ccol_ = np.array([0.16, 0.12, 0.3])
    rgb = rgb * (1 - city[..., None]) + ccol_ * city[..., None]
    cb = evc_blur(city, 0.8 * S)
    cgy, cgx = np.gradient(cb)
    crim = np.clip(-(cgx * -1.0 + cgy * 0.2) * 5 / S, 0, 1) * city
    tr_lay(rgb, crim * 0.8, "#ffb88a")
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
        rgb[yy] += lr[:, None] * np.array([1.0, 0.85, 0.55]) * k_
        cr = np.roll(city[sy0], sh_)
        rgb[yy] = rgb[yy] * (1 - cr[:, None] * 0.35 * (1 - d / (40 * S)))
    atm = np.exp(-np.abs(ys - curve) / 2.2) * (0.5 + 0.5 * np.exp(-np.abs(xs - sx_) / 90)) * (1 - city)
    tr_add(rgb, atm * 0.7, "#ffd8b0")
    glow(atm * 0.6, "#ffe0b8")
    # ---- the clouds: a back bank on the left by the sun, the big bank the figure sits on to the right, and a front
    # bank across the foot
    cols_back = ("#7a6ab0", "#b08ac8", "#ffc09a", "#ff9ab0", "#fff0d8")
    cols_front = ("#5a5aa0", "#9a86c8", "#ffc8a0", "#ffa8c0", "#fff2dc")
    back = [(-10, 300, 26), (20, 292, 22), (48, 304, 18), (300, 290, 24), (330, 300, 26), (270, 304, 18)]
    big = [(210, 372, 30), (246, 356, 34), (286, 360, 32), (322, 352, 30), (180, 392, 30), (232, 392, 36),
           (276, 394, 34), (318, 390, 32), (204, 420, 34), (258, 424, 36), (310, 426, 34)]
    front = [(-6, 458, 30), (36, 470, 32), (80, 476, 30), (122, 482, 30), (164, 486, 28), (206, 480, 32),
             (250, 476, 34), (296, 470, 32), (336, 462, 30), (20, 500, 30), (110, 506, 32), (200, 506, 32),
             (290, 504, 32)]
    nf_cloud_bank(rgb, glow, X, Y, S, t, back, NF_SUN, cols_back, 1914)
    nf_cloud_bank(rgb, glow, X, Y, S, t, big, NF_SUN, cols_front, 1915)
    # ---- the figure: a young man seen from behind, sitting on the edge of the big cloud, hood up, legs dangling
    nf_figure(rgb, glow, cv, X, Y, S, t)
    # the front bank over the figure's legs and the foot of the cape
    nf_cloud_bank(rgb, glow, X, Y, S, t, front, NF_SUN, cols_front, 1916)
    # two small flowers growing out of the cloud beside the figure
    for (qx, qy, qc) in ((282, 352, "#b47cf0"), (294, 356, "#d890ff")):
        stem = tr_polyline(cv, [(qx * S, (qy + 12) * S), ((qx + 1) * S, qy * S)], 0.8 * S)
        tr_lay(rgb, stem, "#4a6a5a")
        for pk in range(5):
            aa = pk / 5 * math.tau + 0.3 * math.sin(T)
            pe = np.exp(-(((xs - qx - math.cos(aa) * 2.6) ** 2 + (ys - qy - math.sin(aa) * 2.6) ** 2) / 3.2))
            tr_lay(rgb, np.clip(pe * 1.6, 0, 1), qc)
        tr_lay(rgb, np.exp(-((xs - qx) ** 2 + (ys - qy) ** 2) / 1.2), "#ffe8a0")
    # ---- a shooting star once a cycle, early in it, across the top right
    f = t * 2.0
    if f < 1 and not storm:
        hx_, hy_ = (150 + 150 * f), (30 + 40 * f)
        ux, uy = 150 / math.hypot(150, 40), 40 / math.hypot(150, 40)
        pxx, pyy = xs - hx_, ys - hy_
        along = -(pxx * ux + pyy * uy)
        across = np.abs(-pxx * uy + pyy * ux)
        tail = np.clip(1 - along / 90, 0, 1) * (along > -1.5) * np.exp(-across ** 2 / 1.0) * math.sin(math.pi * f)
        tr_add(rgb, tail * 1.6, "#fff4e0")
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


def nf_figure(rgb, glow, cv, X, Y, S, t, night=False):
    """The listener: a young man seen from behind and a little from his left, sitting on the edge of the cloud turned
    towards the sunset, his legs hanging over the drop and swinging in turn. A baggy navy hoodie with the hood up
    and our own 999 across the back, headphones over the hood with a cup on each ear, his near hand resting on his
    knee, dark jeans stacked over white sneakers. Backlit: his back is in shade, a warm rim of light down every edge
    that faces the sun. Painted in a small window round him, in his own units (the cloud under him 0, up negative;
    about 53 to the top of the hood). No face: he is only ever seen from behind."""
    T = math.tau * t
    ph0 = np.random.default_rng(1915).random()          # he rides the first puff of the big bank as it bobs
    fx = 209.0 + 1.6 * math.cos(math.tau * (t + ph0))
    gy = 344.0 + 2.4 * math.sin(math.tau * (t + ph0))
    fs = 1.45
    k = S * fs                                          # texels per unit
    x0, x1 = max(0, int((fx - 36 * fs) * S)), min(cv.w, int((fx + 26 * fs) * S) + 1)
    y0, y1 = max(0, int((gy - 62 * fs) * S)), min(cv.h, int((gy + 36 * fs) * S) + 1)
    sl = (slice(y0, y1), slice(x0, x1))
    R = rgb[sl]
    GA, GC = glow.a[sl], glow.c[sl]
    h, w = R.shape[:2]
    U, V = (X[sl] / S - fx) / fs, (Y[sl] / S - gy) / fs
    Lx, Ly, Lz = -0.9, -0.16, 0.1                       # the sun: low, to the left, in front of him
    if night:                                           # (Angel Skyline Cape: the moon, high to the left)
        Lx, Ly = -0.8, -0.42
    RIM, RIM_HI, RIM_HAND = ("#d4b4ff", "#f2e6ff", "#d8b0ff") if night else ("#ffcfa0", "#fff0dc", "#ffb080")
    breath = 0.35 * math.sin(T)
    nod = 0.45 * math.sin(2 * T + 0.6)
    body = [np.zeros((h, w), np.float32)]               # everything of him painted so far

    def C(c):
        return np.asarray(hexc(c)[:3], np.float32) if isinstance(c, str) else np.asarray(c, np.float32)

    def lay(a, col):
        a = np.clip(a, 0, 1)[..., None]
        R[...] = R * (1 - a) + C(col) * a

    def dark(a, amt):
        R[...] = R * (1 - np.clip(a, 0, 1) * amt)[..., None]

    FA, FC = np.zeros((h, w), np.float32), np.zeros((h, w, 3), np.float32)    # his own glow, kept apart

    def gl(a, col):
        a = np.clip(a, 0, 1)
        more = a > FA
        FC[more] = C(col)
        FA[more] = a[more]

    def sstep(a, b, x):
        s = np.clip((x - a) / (b - a + 1e-9), 0, 1)
        return s * s * (3 - 2 * s)

    def poly(pts, ss=4):
        im = Image.new("L", (w * ss, h * ss), 0)
        ImageDraw.Draw(im).polygon([(((fx + x * fs) * S - x0) * ss, ((gy + y * fs) * S - y0) * ss) for x, y in pts],
                                   fill=255)
        return np.asarray(im.resize((w, h), Image.BOX), np.float32) / 255.0

    def smooth(pts, n=7):
        """A closed Catmull-Rom curve through the points (a doubled point makes a corner)."""
        P_ = np.asarray(pts, np.float32)
        m, out = len(P_), []
        for i in range(m):
            p0, p1, p2, p3 = P_[(i - 1) % m], P_[i], P_[(i + 1) % m], P_[(i + 2) % m]
            for j in range(n):
                s = j / n
                out.append(0.5 * (2 * p1 + (p2 - p0) * s + (2 * p0 - 5 * p1 + 4 * p2 - p3) * s * s +
                                  (3 * p1 - p0 - 3 * p2 + p3) * s ** 3))
        return [(float(x), float(y)) for x, y in out]

    def W(pts):                                         # his upper body's width
        return [(x * 0.93, y) for x, y in pts]

    def blur(a, r):
        return evc_blur(a, r * k)

    def seg(p0, p1):
        vx, vy = p1[0] - p0[0], p1[1] - p0[1]
        u = np.clip(((U - p0[0]) * vx + (V - p0[1]) * vy) / (vx * vx + vy * vy + 1e-9), 0, 1)
        dx, dy = U - p0[0] - u * vx, V - p0[1] - u * vy
        return np.hypot(dx, dy), u, dx, dy

    def path(pts):
        """Distance to a polyline, how far along it (0..1), and the offset from it."""
        lens = [math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(pts, pts[1:])]
        total, acc = sum(lens) + 1e-9, 0.0
        dm = np.full((h, w), 1e9, np.float32)
        um, ox, oy = np.zeros((h, w), np.float32), np.zeros((h, w), np.float32), np.zeros((h, w), np.float32)
        for q in range(len(pts) - 1):
            d, u, dx, dy = seg(pts[q], pts[q + 1])
            b = d < dm
            dm = np.where(b, d, dm)
            um = np.where(b, (acc + u * lens[q]) / total, um)
            ox, oy = np.where(b, dx, ox), np.where(b, dy, oy)
            acc += lens[q]
        return dm, um, ox, oy, total

    def stroke(pts, width):
        dm, um, _, _, _ = path(pts)
        return np.clip((width / 2 - dm) * k + 0.5, 0, 1), um

    def crease(pts, width, amt, m, hi=None):
        """A fold: a soft dark line fading out at both ends, and a faint lit ridge beside it on the sun side."""
        a, um = stroke(pts, width)
        fade = np.clip(np.sin(np.pi * np.clip(um, 0, 1)), 0, 1) ** 0.7
        dark(blur(a, 0.25) * fade * m, amt)
        if hi is not None:
            a2, um2 = stroke([(x - 0.8, y - 0.15) for x, y in pts], width * 0.8)
            lay(blur(a2, 0.3) * np.sin(np.pi * um2) * m * 0.22, hi)

    def cast(m, dx, dy, r, amt):
        """The shadow of m on what is already painted of him, falling away from the sun."""
        s = blur(np.roll(np.roll(m, int(round(dx * k)), 1), int(round(dy * k)), 0), r)
        dark(s * body[0], amt)

    def part(m, base, shadow, lit, round_=2.2, rim=1.0, rim_col=None):
        """Fills m as a soft rounded form in shade: darker towards the far side, lighter towards the sun, and a warm
        rim of sunlight on the edge that faces it, where nothing of him stands in the way."""
        b = blur(m, round_)
        g_y, g_x = np.gradient(b)
        sc = round_ * k * 2.5
        nx, ny = np.clip(-g_x * sc, -1, 1), np.clip(-g_y * sc, -1, 1)
        nz = np.sqrt(np.clip(1 - nx * nx - ny * ny, 0.04, 1))
        v = np.clip(0.5 + 0.5 * (nx * Lx + ny * Ly + nz * Lz), 0, 1)
        lo, hi_ = np.clip(v / 0.5, 0, 1)[..., None], np.clip((v - 0.5) / 0.5, 0, 1)[..., None]
        col = (C(shadow) * (1 - lo) + C(base) * lo) * (1 - hi_) + C(lit) * hi_
        a = m[..., None]
        R[...] = R * (1 - a) + col * a
        if rim:
            solid = np.maximum(m, body[0])                 # sunlight catches an edge with open sky to its left
            left = 1 - np.roll(solid, int(round(1.25 * k)), 1)
            top = 1 - np.roll(solid, int(round(0.8 * k)), 0)
            rv = np.clip(left + 0.3 * top, 0, 1) * m * rim
            rim_col = rim_col or RIM
            lay(rv * 0.92, rim_col)
            lay((1 - np.roll(solid, int(round(0.6 * k)), 1)) * m * rim * 0.75, RIM_HI)
            gl(rv * 0.45, rim_col)
        body[0] = np.maximum(body[0], m)
        return v

    # ---- his shadow on the cloud, falling towards us and away from the sun
    shd = np.exp(-(((U - 5.0) / 17.0) ** 2 + ((V - 1.8) / 2.8) ** 2))
    lay(shd * 0.38, "#4a3a7a")
    bg = R.copy()
    by = breath

    def rot(pts, pv, ang):
        ca, sa = math.cos(ang), math.sin(ang)
        return [(pv[0] + (x - pv[0]) * ca - (y - pv[1]) * sa, pv[1] + (x - pv[0]) * sa + (y - pv[1]) * ca)
                for x, y in pts]

    # ---- he sits on the edge of the cloud, turned towards the sunset, his legs hanging over the drop and swinging
    # in turn. The far leg first, a little behind and darker, then the near one.
    shin0 = [(-26.3, -6.0), (-26.3, 2), (-25.3, 12), (-24.5, 20.8), (-24.5, 20.8), (-17.7, 20.8), (-17.7, 20.8),
             (-17.5, 12), (-17.3, 3), (-18.2, -2.6)]
    shoe0 = [(-17.5, 19.2), (-17.1, 24.8), (-18.3, 26.8), (-27.8, 27.2), (-29.9, 26.3), (-29.7, 23.8), (-26.6, 21.2),
             (-24.3, 18.8)]
    for far in (True, False):
        ox, oy, sc = (6.2, -1.6, 0.93) if far else (0.0, 0.0, 1.0)
        pv = (-22.0 + ox, -5.5 + oy)
        ang = 0.17 * math.sin(T + (math.pi if far else 0.0)) - 0.03
        tf = lambda pts: rot([(pv[0] + (x + 22.0) * sc, pv[1] + (y + 5.5) * sc) for x, y in pts], pv, ang)
        sm_ = poly(smooth(tf(shoe0), 6))
        part(sm_, "#cfcce4" if not far else "#a9a6c6", "#8a87ab" if not far else "#6f6c92", "#fbf6f0", 1.4,
             1.0 if not far else 0.5)
        # the sole and the heel tab, in the shoe's own turned frame
        ca, sa = math.cos(-ang), math.sin(-ang)
        Us = pv[0] + (U - pv[0]) * ca - (V - pv[1]) * sa
        Vs = pv[1] + (U - pv[0]) * sa + (V - pv[1]) * ca
        Us, Vs = -22.0 + (Us - pv[0]) / sc, -5.5 + (Vs - pv[1]) / sc
        lay(sm_ * sstep(25.2, 25.6, Vs) * 0.8, "#9c98b8" if not far else "#7c7a9c")
        lay(sm_ * np.exp(-((Vs - 25.3) / 0.25) ** 2) * 0.7, "#5d5980")
        lay(sm_ * sstep(-19.0, -18.5, Us) * sstep(23.4, 22.8, Vs) * 0.85, "#8f62d6")
        lay(sm_ * np.exp(-(((Us + 24.2) / 2.6) ** 2 + ((Vs - 22.6) / 0.5) ** 2)) * 0.5, "#8a87ab")       # laces
        sh_m = poly(smooth(tf(shin0), 6))
        cast(sh_m, 0.3, 1.0, 0.7, 0.4)
        part(sh_m, "#566ca8" if not far else "#36477e", "#232e62" if not far else "#161d48", "#9aaee2", 2.2,
             1.0 if not far else 0.5)
        for j, ky in enumerate((12.6, 15.6, 18.4)):                                            # stacking at the cuff
            xo = -21.0 + (0.5 if j % 2 else -0.4)
            crease(tf([(xo - 3.2, ky - 0.3), (xo - 0.4, ky + 0.7), (xo + 3.1, ky - 0.2)]), 0.7, 0.42, sh_m, "#9aaee2")
        crease(tf([(-24.6, -1), (-23.4, 6), (-22.6, 12)]), 0.9, 0.2, sh_m)
        lay(sh_m * sstep(19.3, 20.1, Vs) * 0.45, "#1c2452")                                     # the hem's turn-up
    th = poly(smooth([(-5, -11.6), (-13, -11.9), (-19.6, -11.3), (-23.8, -9.7), (-26.4, -6.2), (-25.7, -2.5),
                      (-18.2, -0.5), (-12, 0.6), (-4, 0.9)], 6))
    cast(th, 0.4, 1.3, 0.9, 0.45)                         # the thigh's shadow down the shin
    part(th, "#566ca8", "#232e62", "#9aaee2", 2.6)
    for pts, wd_, amt in (([(-25.6, -7.0), (-22.4, -6.2), (-19.4, -7.6)], 0.8, 0.42),          # folds at the knee
                          ([(-24.8, -3.9), (-21.6, -3.2), (-18.4, -4.4)], 0.8, 0.36),
                          ([(-22.6, -9.6), (-19.4, -9.0), (-16.6, -10.0)], 0.7, 0.3),
                          ([(-16, -1.4), (-12, -2.2), (-8.5, -1.6)], 0.9, 0.3)):
        crease(pts, wd_, amt, th, "#9aaee2")
    # ---- the hoodie: baggy navy cotton. He is turned to his left, so we see his back at an angle: the far arm a
    # sliver down the right edge, the near arm across his side and forward to rest its hand on his knee
    far_arm = [(8.6, -35 + by), (12.8, -33 + by), (15.2, -27), (16.0, -18), (15.5, -11.4), (13.4, -9.0), (11.2, -10.8),
               (11.6, -18), (11.4, -27), (10.0, -32 + by)]
    fam = poly(smooth(far_arm, 6))
    part(fam, "#1f2854", "#0a0e28", "#3f5196", 2.0, 0.0)
    crease([(15.0, -16.5), (13.6, -15.4), (12.0, -16.2)], 0.7, 0.3, fam)
    torso_pts = [(11.2, 0.9), (13.0, -5), (13.6, -14), (13.2, -24 + by * 0.5), (12.0, -30.5 + by), (9.6, -34.2 + by),
                 (4.6, -36.8 + by), (-3.4, -37.2 + by), (-9.6, -35 + by), (-13.6, -31 + by), (-15.2, -24 + by * 0.5),
                 (-15.0, -13), (-13.8, -4), (-12.0, 0.8), (-12.0, 0.8), (0, 1.6), (11.2, 0.9)]
    tm = poly(smooth(torso_pts, 6))
    cast(tm, 1.2, 1.2, 1.5, 0.45)                         # his shadow across his own thigh
    tv = part(tm, "#232c5c", "#0b0f2a", "#4658a0", 3.2)
    # the 999 across his back, in our own lettering, narrowed and tipped because his back is turned from us: printed
    # ink that takes the cloth's light and shade
    g = nf_six(cv, 7.8 * fs * S).rotate(180)
    gw, gh = g.size
    gap = int(0.7 * k * 4)
    row = Image.new("L", (3 * gw + 2 * gap, gh), 0)
    for i in range(3):
        row.paste(g, (i * (gw + gap), 0), g)
    row = row.resize((max(1, int(row.width * 0.8)), gh), Image.LANCZOS).rotate(-3.5, resample=Image.BICUBIC, expand=True)
    big = Image.new("L", (w * 4, h * 4), 0)
    pcx, pcy = ((fx + 3.4 * fs) * S - x0) * 4, ((gy + (-21.5 + by * 0.5) * fs) * S - y0) * 4
    big.paste(row, (int(pcx - row.width / 2), int(pcy - row.height / 2)), row)
    pr = np.asarray(big.resize((w, h), Image.BOX), np.float32) / 255.0 * tm
    ink = C("#8388c4") * (1 - tv[..., None]) + C("#f3f0ff") * tv[..., None]
    if night:                                           # the Angel 999's gold to violet
        ink = C("#9a62e0") * (1 - tv[..., None]) + C("#ffd98a") * tv[..., None]
    a_ = (pr * 0.92)[..., None]
    R[...] = R * (1 - a_) + ink * a_
    # folds: the drape off the far shoulder blade, his spine's line, the cloth bunching in rolls where he sits
    for pts, wd_, amt in (([(10.2, -31), (9.8, -22), (11.2, -13)], 1.3, 0.3),
                          ([(-4.6, -32), (-5.6, -24), (-6.4, -15)], 1.2, 0.26),
                          ([(4.4, -14), (4.0, -10), (4.6, -6)], 0.9, 0.2),
                          ([(-9.5, -11.0), (-3, -9.4), (3, -10.2), (9.5, -9.4)], 1.1, 0.3),
                          ([(12.0, -8.0), (6, -6.2), (-1, -6.8), (-7, -6.0)], 1.1, 0.3),
                          ([(-10.8, -4.4), (-4, -3.5), (3, -3.9), (10, -3.3)], 1.0, 0.26)):
        crease(pts, wd_, amt, tm, "#4658a0")
    rib = tm * sstep(-2.4, -1.8, V)
    dark(rib, 0.28)
    dark(rib * (np.sin(U * math.tau / 1.25) > 0.2), 0.3)
    lay(tm * np.exp(-((V + 2.1) / 0.3) ** 2) * 0.6, "#080b20")
    # the near arm: down from the shoulder, the elbow back, the forearm forward along his thigh, hand on his knee
    hand = np.clip((1 - np.hypot((U + 23.4) / 2.4, (V + 11.6) / 1.7)) * 1.8 * k * 0.5 + 0.5, 0, 1)
    cast(hand, 0.5, 0.9, 0.6, 0.35)
    part(hand, "#5a3826", "#2a180f", "#a86e48", 1.0, 0.8, RIM_HAND)
    arm = [(-7.8, -35.8 + by), (-12.6, -34.4 + by), (-16.4, -30), (-17.9, -22), (-18.3, -15.2), (-20.0, -12.9),
           (-22.0, -13.6), (-22.9, -11.8), (-21.4, -9.8), (-17.0, -9.6), (-12.8, -11.6), (-11.0, -19), (-10.2, -27),
           (-8.2, -33 + by)]
    am = poly(smooth(arm, 6))
    cast(am, 1.7, 0.7, 1.1, 0.4)
    part(am, "#2a3468", "#0b0f2a", "#5265b0", 2.4)
    crease([(-9.4, -31), (-10.4, -23), (-11.6, -15)], 0.8, 0.45, am)                 # sleeve against the body
    for ex, ey in ((-15.2, -18.6), (-14.6, -15.6), (-15.4, -12.8)):                  # folds at the elbow
        crease([(ex - 2.8, ey + 0.6), (ex - 0.6, ey), (ex + 2.4, ey + 0.8)], 0.7, 0.36, am, "#5265b0")
    crease([(-13.6, -32), (-15.0, -26), (-15.0, -20)], 1.0, 0.2, am)
    dark(am * sstep(-21.2, -20.4, -U) * 0.0 + am * sstep(20.6, 21.4, -U), 0.4)       # the ribbed cuff
    # ---- the hood, up: round over his head, gathered where it meets his shoulders, its seam down the back
    hx, hy = -0.8, -42.8 + by + nod * 0.5
    hood = [(-7.2, -34.6 + by), (-9.3, -38.6 + by), (-9.9, hy - 0.9), (-8.5, hy - 6.0), (-4.5, hy - 9.3),
            (-0.4, hy - 10.2), (3.5, hy - 9.1), (7.1, hy - 5.8), (8.3, hy - 0.9), (7.7, -38.6 + by), (5.6, -34.6 + by),
            (-0.8, -33.4 + by)]
    hdm = poly(smooth(hood, 7))
    cast(hdm, 0.8, 1.9, 1.2, 0.5)
    part(hdm, "#28326a", "#0c1030", "#5163ae", 3.2)
    crease([(0.6, hy - 10.0), (1.6, hy - 3), (1.0, -34.4 + by)], 0.8, 0.34, hdm, "#5163ae")
    crease([(-8.4, hy + 2.6), (-5.4, hy + 6.2), (-2.0, hy + 7.6)], 1.0, 0.3, hdm, "#5163ae")
    crease([(7.0, hy + 2.6), (4.2, hy + 6.0), (1.0, hy + 7.4)], 1.0, 0.3, hdm)
    crease([(-6.2, hy - 6.6), (-4.0, hy - 2.0), (-4.4, hy + 2.6)], 1.0, 0.16, hdm)
    crease([(-7.4, -34.8 + by), (-0.8, -33.8 + by), (5.8, -34.8 + by)], 0.9, 0.4, np.maximum(hdm, tm))
    # ---- headphones over the hood: the band across the top, a cup on each ear seen edge on, a violet light down
    # its outer face
    band_pts = [(hx + 9.5 * math.cos(a), hy - 0.4 - 10.9 * math.sin(a)) for a in np.linspace(0.12, math.pi - 0.12, 18)]
    bm, _ = stroke(band_pts, 1.8)
    cast(bm, 0.3, 0.9, 0.5, 0.45)
    part(bm, "#2a2638", "#0b0914", "#7a7492", 0.7, 1.0)
    for sd in (-1, 1):
        cxh, cyh = hx + sd * 9.9, hy + 0.5
        sup = np.abs((U - cxh) / 2.3) ** 2.6 + np.abs((V - cyh) / 4.9) ** 2.6
        cup = np.clip((1 - sup) * 2.0 * k * 0.5 + 0.5, 0, 1)
        cast(cup, 0.7, 0.8, 0.6, 0.4)
        part(cup, "#16141d", "#07060c", "#2e2a3c", 1.1, 0.7)
        pad = cup * sstep(0.3, -0.5, (U - cxh) * sd + 0.9)                      # the cushion against his head
        lay(pad * 0.55, "#14111e")
        led = np.exp(-(((U - cxh) * sd - 1.4) / 0.38) ** 2) * sstep(4.3, 3.2, np.abs(V - cyh)) * cup
        pul = 0.7 + 0.3 * math.sin(2 * T + sd)
        lay(led * 0.95 * pul, "#c48cff")
        gl(led * pul, "#b878ff")
    # ---- he sinks a little into the cloud where he sits (not his legs: they hang clear of it)
    f = sstep(-1.0, 1.0, V) * sstep(-17.0, -12.5, U) * 0.85 * body[0]
    R[...] = R * (1 - f[..., None]) + bg * f[..., None]
    # he hides the glow of whatever is behind him; his own rim light and the headphones' lights glow
    GA[...] = GA * (1 - body[0] * (1 - f))
    more = FA > GA
    GC[more] = FC[more]
    GA[more] = FA[more]


def nines_lining(cv):
    lining_hd("#2a0f5e", "#0a0522", "#7a3ad0")(cv)
    X, Y, S = tr_setup(cv)
    M = nf_digits(cv, cv.w / 2, cv.h * 0.5, 70 * S, -3 * S, [180, 180, 180]) > 0.5
    stitch = ((X + Y * 0.55) % (5 * S)) < 3.2 * S
    put(cv, grow(M, int(3 * S)) & ~M, "#0a0522")
    put(cv, M, "#8a3ae0")
    put(cv, M & stitch, "#b060ff")
    put(cv, lit_rim(M, max(1, int(1.5 * S))), "#e0b0ff")
    put(cv, shade_rim(M, max(1, int(1.5 * S))), "#4a1490")
    lab = (np.abs(cv.arr[..., :3] - hexc("#efe6d2")[:3]).sum(-1) < 0.35)
    if lab.any():
        ys_, xs_ = np.nonzero(lab)
        y0, y1, x0, x1 = ys_.min(), ys_.max(), xs_.min(), xs_.max()
        box = (Y >= y0) & (Y <= y1 + 1) & (X >= x0) & (X <= x1 + 1)
        put(cv, box, "#0a0522")
        put(cv, box & ~(nshift(box, 1, 0) & nshift(box, -1, 0) & nshift(box, 0, 1) & nshift(box, 0, -1)), "#8a3ae0")
        l, r = tr_heart_halves(cv, (x0 + x1) / 2 + 0.5, (y0 + y1) / 2 - (y1 - y0) * 0.18, (y1 - y0) * 0.42,
                               gap=0.6 * S, tilt=0.1)
        for half in (l, r):
            put(cv, half > 0.5, "#ff6aa8")


# the 200 colours every frame is snapped to (picked from the painted frames), so the strip stays under the
# client's 2 MiB file limit as an indexed PNG
NF_SS = 3               # supersampling: painted at 3x and averaged down, so edges, stars and fine lines come out smooth
NF_CRISP = [True]       # off for raw previews


def _nf_painter(cv):
    hi = Canvas(np.zeros((cv.h * NF_SS, cv.w * NF_SS, 4), np.float32), np.zeros((cv.h * NF_SS, cv.w * NF_SS, 4),
                np.float32), cv.face, cv.cube, cv.flip, cv.s * NF_SS)
    hi.phase = cv.phase
    hi.arr[..., 3] = 1
    nines_outer(hi)

    def down(a):
        return a.reshape(cv.h, NF_SS, cv.w, NF_SS, 4).mean((1, 3))
    cv.arr[...] = down(hi.arr)
    em = hi.em.copy()
    em[..., :3] *= em[..., 3:]                       # average the glow premultiplied, so its colour doesn't fringe
    em = down(em)
    em[..., :3] /= np.maximum(em[..., 3:], 1e-6)
    cv.em[...] = em
    cv.arr[..., 3] = 1
    if NF_CRISP[0]:
        # 262,144 colours (6 bits a channel) instead of a 255-colour palette, with a faint ordered dither (half a
        # step) so the smooth sky shows no rings round the sun: about as smooth as 7 bits a channel, and the file
        # still fits the client's 2 MiB limit with room to spare
        lv = 63.0
        by4 = np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]], np.float32) / 16 + 1 / 32
        hh, ww = cv.arr.shape[:2]
        th4 = 0.5 + (np.tile(by4, (hh // 4 + 1, ww // 4 + 1))[:hh, :ww, None] - 0.5) * 0.5
        cv.arr[..., :3] = np.floor(np.clip(cv.arr[..., :3], 0, 1) * lv + th4) / lv
    mc_cape_trim(cv, "#120830", "#6a2ab0", stitch="#ff8ad8")


_NF_ORDER = list(range(NF_CYCLE))

tr_item("tribute_nines_cape", "Nines Forever Cape",
        "A big 999 written in glowing cloud across a dusk sky, hologram rings circling it, a broken-heart constellation, "
        "butterflies and shooting stars, and a hooded listener in headphones sitting on a cloud above a city by the lake.",
        _nf_painter, nines_lining, _NF_ORDER, frames=NF_FRAMES, scale=NF_SCALE,
        # a calm 3 second loop; the game blends each frame into the next, so nothing steps
        frametime=5, interpolate=True)
ITEMS[-1]["exclusive"] = True            # the owner's own cape: granted by hand, hidden from everyone else
ITEMS[-1]["full_colour"] = True          # stored as an RGBA PNG instead of a 256-colour one
