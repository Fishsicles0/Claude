# ---------------------------------------------------------------------------------------------- wave 3: the Evade cloak
# Run inside build-cosmetics.py (exec'd into its globals: every helper there is in scope).
#
# Evade Redline Cloak: the house cloak, drawn as a film poster at 32 texels per unit (twice the other HD capes; the
# client and the website size UVs by model.json "texture", so any whole scale works). A hooded figure stands in front of
# a blood moon, eyes and the Evade mark on its chest pulsing, embers drifting up through red smoke and brand motion
# streaks racing past; once a loop a red lightning strike splits the sky. Under it the EVADE wordmark with a light sweep.
# The lining is quilted black satin with the Evade mark embroidered in red.
#
# 12 frames (1024 x 320 each, 3840 px strip): frames 0-9 are one seamless drift cycle, 10-11 are frames 0-1 with the
# strike; the "order" plays the cycle three times and slips the strike in once, so the loop is 6 s long.

EVC_FRAMES = 12
EVC_SCALE = 32
EVC_CYCLE = 10

EVC_PAL = ["#000000", "#060203", "#0d0405", "#150608", "#1e080b", "#2a0a0e", "#3a0c12", "#4e0e16", "#661019",
           "#80121d", "#9c1420", "#b81725", "#d01b2b", "#e11d2e", "#f2343f", "#ff5b69", "#ff8a8f", "#ffb8b8",
           "#ffe2e0", "#ffffff", "#ff7a3a", "#ffb46a", "#d8cfcf", "#a89a9c", "#6e5e60", "#3e3234", "#241c1e"]
EVC_EM = ["#e11d2e", "#ff5b69", "#ff8a8f", "#ffe2e0", "#ffffff", "#ff7a3a", "#b81725"]

EVC_FONT = ROOT / "installer/src/main/resources/evade/chakra-bolditalic.ttf"
EVC_WORD = ROOT / "site/assets/logo-word.png"


def evc_frame(cv):
    """(t: 0..1 through the drift cycle, strike: 0 none, 1 full, 0.45 fading) for this frame."""
    k = int(round(cv.phase * EVC_FRAMES)) % EVC_FRAMES
    if k < EVC_CYCLE:
        return k / EVC_CYCLE, 0.0
    return (k - EVC_CYCLE) / EVC_CYCLE, 1.0 if k == EVC_CYCLE else 0.45


def evc_mark_polys(cx, cy, size):
    """The Evade mark (site/assets/logo-mark.svg: an italic E with motion streaks), as polygons in texels."""
    sk = math.tan(math.radians(-16))
    k = size / 64.0

    def tr(pts):
        return [((x + sk * y + 9 - 32) * k + cx, (y - 32) * k + cy) for x, y in pts]
    body = [tr([(14, 10), (23, 10), (23, 54), (14, 54)]),
            tr([(25, 10), (54, 10), (50, 19), (25, 19)]),
            tr([(25, 45), (50, 45), (46, 54), (25, 54)]),
            tr([(29, 27.5), (50, 27.5), (46.5, 36.5), (29, 36.5)])]
    streaks = [tr([(1, 28.5), (11, 28.5), (11, 31), (1, 31)]), tr([(-5, 33), (9, 33), (9, 35.5), (-5, 35.5)])]
    return body, streaks


def evc_poly_mask(cv, polys, ss=4):
    """An anti-aliased mask (0..1) of polygons in texels, drawn at ss times and box-filtered down."""
    im = Image.new("L", (cv.w * ss, cv.h * ss), 0)
    d = ImageDraw.Draw(im)
    for p in polys:
        d.polygon([(x * ss, y * ss) for x, y in p], fill=255)
    return np.asarray(im.resize((cv.w, cv.h), Image.BOX), np.float32) / 255.0


_EVC_WORD = {}


def evc_wordmark(cv, x0, y0, width):
    """The EVADE wordmark's coverage (0..1), `width` texels wide with its top left at (x0, y0)."""
    key = (cv.w, cv.h, x0, y0, width)
    if key not in _EVC_WORD:
        src = Image.open(EVC_WORD).convert("RGBA").split()[3]
        bb = src.getbbox()
        src = src.crop(bb)
        hgt = max(1, round(src.height * width / src.width))
        a = np.asarray(src.resize((int(width), hgt), Image.LANCZOS), np.float32) / 255.0
        m = np.zeros((cv.h, cv.w), np.float32)
        m[y0:y0 + hgt, x0:x0 + int(width)] = a[:cv.h - y0, :cv.w - x0]
        _EVC_WORD[key] = m
    return _EVC_WORD[key]


def evc_text(cv, text, cx, cy, px, spacing=0):
    """Coverage (0..1) of a line of text in Evade's display face, centred on (cx, cy)."""
    from PIL import ImageFont
    ss = 4
    font = ImageFont.truetype(str(EVC_FONT), int(px * ss))
    im = Image.new("L", (cv.w * ss, cv.h * ss), 0)
    d = ImageDraw.Draw(im)
    widths = [d.textlength(ch, font=font) for ch in text]
    total = sum(widths) + spacing * ss * (len(text) - 1)
    x = cx * ss - total / 2
    for ch, w_ in zip(text, widths):
        d.text((x, cy * ss), ch, font=font, fill=255, anchor="lm")
        x += w_ + spacing * ss
    return np.asarray(im.resize((cv.w, cv.h), Image.BOX), np.float32) / 255.0


def evc_lay(rgb, a, col):
    """Lays colour `col` over rgb with coverage a (0..1)."""
    c = hexc(col)[:3] if isinstance(col, str) else np.asarray(col, np.float32)[:3]
    a = np.clip(a, 0, 1)[..., None]
    rgb[..., :3] = rgb[..., :3] * (1 - a) + c * a


def evc_figure(cv, S, t):
    """The hooded figure's coverage (anti-aliased), its cloak's hem fluttering by whole cycles."""
    cx = cv.w / 2
    hood = [(cx, 128 * S), (cx + 22 * S, 140 * S), (cx + 36 * S, 170 * S), (cx + 42 * S, 214 * S), (cx + 46 * S, 246 * S),
            (cx + 70 * S, 262 * S), (cx + 104 * S, 286 * S), (cx + 118 * S, 330 * S)]
    # the cloak's sides flare out to a ragged, fluttering hem
    hem = []
    n = 24
    for i in range(n + 1):
        u = i / n
        x = cx + (118 - 236 * u) * S
        wav = math.sin(math.tau * (t * 2 + u * 3)) * 6 + math.sin(math.tau * (u * 7 - t)) * 3
        tooth = 10 if i % 2 else 0
        hem.append((x, (392 + wav + tooth - 26 * math.sin(math.pi * u) * 0) * S))
    right = hood
    left = [(2 * cx - x, y) for x, y in reversed(hood)]
    return evc_poly_mask(cv, [right + hem[1:-1] + left])


def evade_redline_outer(cv):
    y, x, u, v = w3_grid(cv)
    S = cv.w / 320.0
    t, strike = evc_frame(cv)
    T = math.tau * t
    X, Y = x + 0.5, y + 0.5
    cx = cv.w / 2
    rgb = np.zeros((cv.h, cv.w, 3), np.float32)
    glow = np.zeros((cv.h, cv.w), np.float32)
    glow_col = np.zeros((cv.h, cv.w, 3), np.float32)

    def emit(a, col):
        a = np.clip(a, 0, 1)
        c = hexc(col)[:3]
        more = a > glow
        glow_col[more] = c
        glow[more] = a[more]

    # ---- sky: black, warming to deep red round the moon, red smoke rising through it (tiles slid one tile a cycle)
    mx, my, mr = cx, 196 * S, 96 * S
    rm = np.sqrt((X - mx) ** 2 + (Y - my) ** 2)
    halo = np.exp(-np.maximum(rm - mr, 0) / (70 * S))
    base = 0.02 + 0.10 * halo + 0.05 * (1 - v)
    D = int(128 * S)
    smoke = w3_noise(cv, 3, 901, 4, dy=-t * D, tile_h=D) * 0.65 + w3_noise(cv, 2, 902, 3) * 0.35
    wisp = np.clip((smoke - 0.45) * 2.6, 0, 1) * (0.35 + 0.65 * v)
    lit = base + wisp * 0.22 + strike * (0.10 + 0.10 * halo)
    rgb[:] = np.stack([lit * 1.25, lit * 0.22, lit * 0.28], -1)

    # ---- the blood moon: banded red, darker maria, a lit rim; it brightens with the strike
    moon = rm < mr
    mn = pnoise(cv.h, cv.w, 5, 903, 4)
    maria = np.clip((mn - 0.5) * 3, 0, 1)
    shade = np.clip(1 - ((X - mx + 30 * S) ** 2 + (Y - my + 34 * S) ** 2) / (mr * 1.9) ** 2, 0, 1)
    mcol = 0.32 + 0.5 * shade - 0.22 * maria + strike * 0.18
    mrgb = palette(levels(np.clip(mcol, 0, 1), 7, 0.35),
                   ["#2a0a0e", "#4e0e16", "#80121d", "#b81725", "#e11d2e", "#ff5b69", "#ff8a8f"])
    rgb[moon] = mrgb[moon, :3]
    rim = moon & (rm > mr - 3 * S)
    rgb[rim] = hexc("#ff5b69")[:3]
    emit(rim * 0.55 + moon * shade * 0.12, "#e11d2e")
    # its corona: a thin bright ring just outside
    ring = (rm >= mr) & (rm < mr + 2 * S)
    evc_lay(rgb, ring * 0.7, "#e11d2e")

    # ---- the strike: a forked red bolt from the top edge down behind the moon's side
    if strike:
        rng = np.random.default_rng(904)
        pts = [(cx + 70 * S, 0.0)]
        yy, xx = 0.0, cx + 70 * S
        while yy < 300 * S:
            yy += rng.integers(14, 26) * S
            xx = float(np.clip(xx + rng.integers(-22, 16) * S, 30 * S, cv.w - 30 * S))
            pts.append((xx, yy))
        fork = [pts[3]]
        fx_, fy_ = pts[3]
        for _ in range(5):
            fy_ += rng.integers(12, 20) * S
            fx_ += rng.integers(6, 20) * S
            fork.append((fx_, fy_))
        fork2 = [pts[6]]
        fx_, fy_ = pts[6]
        for _ in range(4):
            fy_ += rng.integers(12, 20) * S
            fx_ -= rng.integers(8, 22) * S
            fork2.append((fx_, fy_))

        def bolt(width):
            im = Image.new("L", (cv.w * 2, cv.h * 2), 0)
            d = ImageDraw.Draw(im)
            for p, wd in ((pts, width), (fork, width * 0.6), (fork2, width * 0.5)):
                d.line([(a * 2, b * 2) for a, b in p], fill=255, width=max(1, int(wd * 2)), joint="curve")
            return np.asarray(im.resize((cv.w, cv.h), Image.BOX), np.float32) / 255.0
        outer_b = np.asarray(Image.fromarray((bolt(9 * S) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(6 * S)),
                             np.float32) / 255.0
        evc_lay(rgb, outer_b * 0.8 * strike, "#e11d2e")
        evc_lay(rgb, bolt(3.2 * S) * strike, "#ff8a8f")
        evc_lay(rgb, bolt(1.4 * S) * strike, "#ffffff")
        emit(np.maximum(outer_b * 0.7, bolt(3.2 * S)) * strike, "#ff5b69")
        emit(bolt(1.4 * S) * strike, "#ffffff")

    # ---- brand motion streaks racing left behind the figure (periodic across the width, one period a cycle)
    P = cv.w / 2
    for row, (yy, ln, th, sp) in enumerate([(232, 70, 3, 1), (248, 44, 2, 2), (300, 90, 3, 1), (318, 52, 2, 2),
                                            (152, 36, 2, 2), (352, 60, 2, 1)]):
        ph = ((X + t * P * sp + row * 37 * S) % P) / P
        seg = (ph < ln * S / P) & (np.abs(Y - yy * S) < th * S / 2)
        fade = np.clip(1 - ph / (ln * S / P), 0, 1)
        evc_lay(rgb, seg * (0.35 + 0.55 * fade), "#ff5b69" if row % 2 == 0 else "#b81725")
        emit(seg * fade * 0.6, "#ff5b69")

    # ---- the figure: near-black cloth, a red rim where the moon lights it, the hood's void, eyes and chest mark
    fig = evc_figure(cv, S, t)
    folds = 0.5 + 0.5 * np.sin((X - cx) / (9 * S) + np.abs(X - cx) / (20 * S) - Y / (60 * S))
    cloth = 0.045 + 0.035 * folds * np.clip((Y - 250 * S) / (100 * S), 0, 1)
    melt = np.clip(1 - (Y - 330 * S) / (64 * S) + (smoke - 0.5) * 0.8, 0, 1)    # the cloak's hem melts into the smoke
    fig = fig * melt
    evc_lay(rgb, fig, np.zeros(3))
    rgb += (fig * cloth)[..., None] * np.array([1.2, 0.3, 0.35], np.float32)
    fm = fig > 0.5
    rim_l = fm & ~(nshift(fm, int(3 * S), 0) & nshift(fm, 0, int(3 * S)) & nshift(fm, 0, -int(3 * S)))
    near = np.clip(1.3 - rm / (mr * 1.6), 0, 1) + strike * 0.6
    evc_lay(rgb, rim_l * np.clip(near, 0, 1), "#e11d2e")
    emit(rim_l * np.clip(near, 0, 1) * 0.6, "#e11d2e")
    # the hood's opening: a void inside, a faint inner lip
    face = disc(cv, cx, 196 * S, 27 * S, ky=0.82)
    evc_lay(rgb, face.astype(np.float32), "#000000")
    lip = grow(face, int(2 * S)) & ~face
    evc_lay(rgb, lip * 0.6, "#1e080b")
    # eyes: two slanted slits that breathe (brightest at the cycle's start), flare with the strike
    pulse = 0.65 + 0.35 * math.cos(T)
    eyes = evc_poly_mask(cv, [[(cx - 20 * S, 192 * S), (cx - 5 * S, 197 * S), (cx - 6 * S, 201 * S), (cx - 18 * S, 198 * S)],
                              [(cx + 20 * S, 192 * S), (cx + 5 * S, 197 * S), (cx + 6 * S, 201 * S), (cx + 18 * S, 198 * S)]])
    eg = np.asarray(Image.fromarray((eyes * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(5 * S)), np.float32) / 255.0
    evc_lay(rgb, np.clip(eg * 2.2, 0, 1) * (pulse + strike * 0.3) * face, "#b81725")
    evc_lay(rgb, eyes, "#ff8a8f")
    core = eyes * (np.asarray(Image.fromarray((eyes * 255).astype(np.uint8)).filter(ImageFilter.MinFilter(3)), np.float32) / 255)
    evc_lay(rgb, core * pulse, "#ffffff")
    emit(np.maximum(eyes, np.clip(eg * 2.2, 0, 1) * face * pulse), "#ff5b69")
    emit(core * pulse, "#ffffff")
    # the Evade mark on the chest, its glow breathing half a beat after the eyes
    body, streaks = evc_mark_polys(cx - 4 * S, 290 * S, 56 * S)
    mk = evc_poly_mask(cv, body)
    mks = evc_poly_mask(cv, streaks)
    pulse2 = 0.6 + 0.4 * math.cos(T - math.pi / 2)
    mg = np.asarray(Image.fromarray((mk * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(6 * S)), np.float32) / 255.0
    evc_lay(rgb, np.clip(mg * 1.8, 0, 1) * pulse2 * 0.8, "#80121d")
    evc_lay(rgb, mk, "#e11d2e")
    hi = mk * np.clip(1 - (Y - 270 * S) / (40 * S), 0, 1)
    evc_lay(rgb, hi * 0.6, "#ff5b69")
    evc_lay(rgb, mks * 0.85, "#ff5b69")
    emit(np.maximum(mk * (0.5 + 0.5 * pulse2), mks * 0.6), "#e11d2e")

    # ---- embers: each lives in one 128-texel band and fades in and out as it rises, so the cycle loops seamlessly
    rng = np.random.default_rng(905)
    for k in range(int(cv.h / D) + 1):
        for i in range(9):
            ex = rng.random() * cv.w
            ey0 = rng.random()
            sz = (1.0 + rng.random() * 1.6) * S
            life = (ey0 - t) % 1.0
            ey = k * D + life * D
            ex2 = ex + math.sin(math.tau * (t + rng.random())) * 6 * S
            a = math.sin(math.pi * life)
            if a < 0.08:
                continue
            d = disc(cv, ex2, ey, sz)
            h = disc(cv, ex2, ey, sz * 2.4)
            evc_lay(rgb, h * a * 0.4, "#e11d2e")
            evc_lay(rgb, d * a, "#ffb46a" if i % 3 == 0 else "#ff7a3a" if i % 3 == 1 else "#ff5b69")
            emit(np.maximum(d * a, h * a * 0.35), "#ff7a3a")

    # ---- the wordmark: chrome white into red, a black drop and a red outline, a light sweep once a cycle
    ww = int(250 * S)
    wy = int(392 * S)
    wm = evc_wordmark(cv, int(cx - ww / 2), wy, ww)
    wmb = wm > 0.5
    outline = grow(grow(wmb, int(S)), int(S)) & ~wmb
    drop = nshift(wmb, int(4 * S), int(2 * S)) & ~wmb
    evc_lay(rgb, drop.astype(np.float32), "#000000")
    evc_lay(rgb, (outline & ~drop) * 0.95, "#80121d")
    hgt = int(wm.sum(1).nonzero()[0].max() - wm.sum(1).nonzero()[0].min() + 1)
    wv = np.clip((Y - wy) / max(hgt, 1), 0, 1)
    wcol = palette(levels(wv, 6, 0.3), ["#ffffff", "#ffe2e0", "#ffb8b8", "#ff5b69", "#e11d2e", "#9c1420"])
    rgb[:] = rgb * (1 - wm[..., None]) + wcol[..., :3] * wm[..., None]
    sweep_x = -60 * S + (cv.w + 120 * S) * ((t * 1.0) % 1.0)
    band = np.exp(-((X - sweep_x + (Y - wy) * 0.6) / (10 * S)) ** 2)
    evc_lay(rgb, wm * band * 0.85, "#ffffff")
    emit(wm * (0.18 + 0.7 * band), "#ff8a8f")

    # the tagline under it, letter-spaced
    tag = evc_text(cv, "CLIENT", cx, wy + hgt + 13 * S, 12 * S, spacing=7 * S)
    evc_lay(rgb, tag, "#d8cfcf")
    rl = (np.abs(Y - (wy + hgt + 13 * S)) < 0.8 * S) & (((X > cx - 112 * S) & (X < cx - 52 * S)) | ((X > cx + 52 * S) & (X < cx + 112 * S)))
    evc_lay(rgb, rl * 0.9, "#e11d2e")

    # ---- the poster frame: a thin red line inset, broken by notches at the corners
    ins = 7 * S
    fr = ((np.abs(X - ins) < 0.8 * S) | (np.abs(X - (cv.w - ins)) < 0.8 * S)) & (Y > cape_top(cv) + 4 * S) & (Y < cv.h - cv.s // 3 - 6 * S)
    fr |= ((np.abs(Y - (cape_top(cv) + 4 * S)) < 0.8 * S) | (np.abs(Y - (cv.h - cv.s // 3 - 6 * S)) < 0.8 * S)) & (X > ins) & (X < cv.w - ins)
    gap = (np.abs(Y - cv.h * 0.5) < 26 * S)
    evc_lay(rgb, fr * ~gap * 0.8, "#9c1420")
    for qx in (ins, cv.w - ins):
        for qy in (cape_top(cv) + 4 * S, cv.h - cv.s // 3 - 6 * S):
            evc_lay(rgb, disc(cv, qx, qy, 2.6 * S) * 1.0, "#e11d2e")

    # vignette
    vg = np.clip(1 - ((u - 0.5) ** 2 * 1.4 + (v - 0.45) ** 2 * 0.9) * 1.1, 0.55, 1)
    rgb *= vg[..., None]

    cv.arr[..., :3] = np.clip(rgb, 0, 1)
    cv.arr[..., 3] = 1
    cv.em[..., :3] = glow_col
    cv.em[..., 3] = glow


def evade_redline_lining(cv):
    """Quilted black satin with red thread, the Evade mark embroidered big in the middle (satin-stitch hatching)."""
    lining_hd("#1a0508", "#050102", "#9c1420")(cv)
    S = cv.w / 320.0
    y, x = cv.grid()
    X, Y = x + 0.5, y + 0.5
    body, streaks = evc_mark_polys(cv.w / 2 - 4 * S, cv.h * 0.52, 150 * S)
    mk = evc_poly_mask(cv, body + streaks) > 0.5
    stitch = ((X + Y * 0.55) % (5 * S)) < 3.2 * S
    put(cv, grow(mk, int(2 * S)) & ~mk, "#3a0c12")
    put(cv, mk, "#b81725")
    put(cv, mk & stitch, "#e11d2e")
    put(cv, lit_rim(mk, int(S)), "#ff5b69")
    put(cv, shade_rim(mk, int(S)), "#661019")


def _evc_painter(cv):
    cv.arr[...] = 0
    cv.arr[..., 3] = 1
    evade_redline_outer(cv)
    mc_crisp(cv, EVC_PAL, edge=0.16, em_cols=EVC_EM, alpha=False)
    mc_cape_trim(cv, "#120406", "#4e0e16", stitch="#e11d2e")


# frames 0-9: the drift cycle; 10: the strike (on cycle frame 0), 11: it fading (on frame 1)
_EVC_ORDER = (list(range(10)) * 2 + [{"index": 10, "time": 2}, {"index": 11, "time": 3}] + list(range(2, 10))
              + list(range(10)))

item("evade_redline_cloak", "Evade Redline Cloak", "CAPE", "SPECIAL", 0,
     "The house cloak, drawn like a film poster: a hooded figure before a blood moon, eyes and the Evade mark pulsing, "
     "embers rising through red smoke, and once a loop a red lightning strike splits the sky. Quilted black lining with "
     "the mark embroidered in red.",
     cape_bones_hd(_evc_painter, evade_redline_lining), layout=CAPE_HD, view=CAPE_VIEW,
     animation={"frames": EVC_FRAMES, "frametime": 3, "interpolate": False, "scale": EVC_SCALE, "order": _EVC_ORDER},
     physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
W3_CAPES.append("evade_redline_cloak")
