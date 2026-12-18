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

EVC_PAL = ["#000000", "#040102", "#060203", "#0a0304", "#0d0405", "#110506", "#150608", "#1a0709", "#1e080b",
           "#240909", "#2a0a0e", "#320b10", "#3a0c12", "#440d14", "#4e0e16", "#5a0f18", "#661019", "#73111b",
           "#80121d", "#9c1420", "#b81725", "#d01b2b", "#e11d2e", "#f2343f", "#ff5b69", "#ff8a8f", "#ffb8b8",
           "#ffe2e0", "#ffffff", "#ff7a3a", "#ffb46a", "#d8cfcf"]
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


def evc_blur(a, r):
    return np.asarray(Image.fromarray(np.clip(a * 255, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r)),
                      np.float32) / 255.0


def evc_bez(p0, p1, p2, p3, n=12):
    """Points along a cubic Bezier (the end point included, the start left out)."""
    out = []
    for i in range(1, n + 1):
        s = i / n
        a, b, c, d = (1 - s) ** 3, 3 * s * (1 - s) ** 2, 3 * s * s * (1 - s), s ** 3
        out.append((a * p0[0] + b * p1[0] + c * p2[0] + d * p3[0], a * p0[1] + b * p1[1] + c * p2[1] + d * p3[1]))
    return out


def evc_figure(cv, S, t):
    """The hooded figure's coverage (anti-aliased): a peaked hood that falls in a curve to the neck, rounded shoulders,
    the cloak hanging straight down; its edges sway a little by whole cycles."""
    cx = cv.w / 2
    sw = math.sin(math.tau * t) * 2.5

    def P(x, y):
        return (cx + x * S, y * S)
    right = [P(0, 124)]
    right += evc_bez(P(0, 124), P(16, 128), P(36, 150), P(40, 186))           # the hood's crown
    right += evc_bez(P(40, 186), P(44, 214), P(42, 238), P(52, 254))          # its side, tucking in at the neck
    right += evc_bez(P(52, 254), P(78, 262), P(104, 270), P(112, 300))        # the shoulder
    right += evc_bez(P(112, 300), P(118 + sw, 330), P(122 + sw, 360), P(126 + sw * 1.6, 400))   # the cloak's side
    left = [(2 * cx - x, y) for x, y in reversed(right)]
    return evc_poly_mask(cv, [right + [P(126, 440), P(-126, 440)] + left])


def evade_redline_outer(cv, tagline="CLIENT"):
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

    # ---- sky: black, warming to deep red round the moon; red smoke rising (one tile a cycle) and a red mist at the foot
    mx, my, mr = cx, 192 * S, 98 * S
    rm = np.sqrt((X - mx) ** 2 + (Y - my) ** 2)
    halo = np.exp(-np.maximum(rm - mr, 0) / (60 * S))
    D = int(128 * S)
    smoke = w3_noise(cv, 3, 901, 4, dy=-t * D, tile_h=D) * 0.6 + w3_noise(cv, 2, 902, 3) * 0.4
    wisp = np.clip((smoke - 0.42) * 2.4, 0, 1)
    mist = np.clip((Y - 330 * S) / (150 * S), 0, 1) * (0.55 + 0.45 * smoke)
    lit = 0.015 + 0.13 * halo + wisp * (0.08 + 0.12 * halo + 0.1 * v) + mist * 0.16 + strike * (0.06 + 0.12 * halo)
    rgb[:] = np.stack([lit * 1.3, lit * 0.2, lit * 0.25], -1)

    # ---- the blood moon: a lit limb top left, craters with lit and shaded rims, soft maria; brighter with the strike
    moon = rm < mr
    ux_, uy_ = (X - mx) / mr, (Y - my) / mr
    zz = np.sqrt(np.clip(1 - ux_ ** 2 - uy_ ** 2, 0, 1))
    light = np.clip(-0.45 * ux_ - 0.55 * uy_ + 0.7 * zz, 0, 1)
    maria = evc_blur(np.clip((pnoise(cv.h, cv.w, 4, 903, 3) - 0.48) * 4, 0, 1), 3 * S)
    mval = 0.4 + 0.6 * light - 0.16 * maria
    rng = np.random.default_rng(906)
    for _ in range(9):
        a_, r_ = rng.random() * math.tau, math.sqrt(rng.random()) * mr * 0.78
        ccx, ccy, cr = mx + r_ * math.cos(a_), my + r_ * math.sin(a_), (4 + rng.random() * 9) * S
        dd = np.sqrt((X - ccx) ** 2 + (Y - ccy) ** 2)
        bowl = dd < cr
        side = ((X - ccx) * -0.6 + (Y - ccy) * -0.8) / cr      # +: towards the light
        mval = np.where(bowl, mval - 0.12 + 0.12 * np.clip(-side, 0, 1) * 0.0 - 0.1 * np.clip(side, 0, 1), mval)
        ring = (dd >= cr) & (dd < cr + 1.6 * S)
        mval = np.where(ring, mval + 0.12 * np.clip(-side, -1, 1), mval)
    mval = np.clip(mval + strike * 0.2, 0, 1)
    mrgb = palette(levels(mval, 10, 0.18), ["#1e080b", "#2a0a0e", "#3a0c12", "#4e0e16", "#661019", "#80121d", "#9c1420",
                                             "#b81725", "#d01b2b", "#e11d2e"])
    rgb[moon] = mrgb[moon, :3]
    limb = moon & (rm > mr - 2.2 * S) & (light > 0.25)
    rgb[limb] = hexc("#ff5b69")[:3]
    emit(limb * 0.6 + moon * light * 0.18, "#e11d2e")
    evc_lay(rgb, ((rm >= mr) & (rm < mr + 1.5 * S)) * 0.45, "#e11d2e")

    # ---- the strike: a branching bolt from the top edge, its glow lighting the sky
    bolt_core = np.zeros((cv.h, cv.w), np.float32)
    if strike:
        rng = np.random.default_rng(907)

        def path(x0, y0, steps, drift, dy=(10, 20), dx=(-14, 14)):
            pts = [(x0, y0)]
            for _ in range(steps):
                x0 = float(np.clip(x0 + (rng.integers(dx[0], dx[1]) + drift) * S, 14 * S, cv.w - 14 * S))
                y0 += rng.integers(*dy) * S
                pts.append((x0, y0))
            return pts
        main = path(cx + 84 * S, 18 * S, 15, -2)
        branches = [path(*main[3], 5, 7), path(*main[6], 6, -6), path(*main[9], 4, 8), path(*main[5], 3, -9)]

        def bolt(width, taper=0.55):
            im = Image.new("L", (cv.w * 2, cv.h * 2), 0)
            d = ImageDraw.Draw(im)
            d.line([(a * 2, b * 2) for a, b in main], fill=255, width=max(1, int(width * 2)), joint="curve")
            for br in branches:
                d.line([(a * 2, b * 2) for a, b in br], fill=255, width=max(1, int(width * 2 * taper)), joint="curve")
            return np.asarray(im.resize((cv.w, cv.h), Image.BOX), np.float32) / 255.0
        wide = evc_blur(bolt(10 * S), 9 * S)
        evc_lay(rgb, np.clip(wide * 1.4, 0, 1) * 0.75 * strike, "#b81725")
        evc_lay(rgb, bolt(4.2 * S) * strike, "#ff5b69")
        bolt_core = bolt(2.0 * S, 0.7) * strike
        evc_lay(rgb, bolt_core, "#ffffff")
        emit(np.clip(wide * 1.4, 0, 1) * 0.55 * strike, "#e11d2e")
        emit(bolt(3.4 * S) * strike, "#ff8a8f")
        emit(bolt_core, "#ffffff")

    # ---- the figure: near-black cloth with soft folds, lit red along every edge that faces the moon (or the strike)
    fig = evc_figure(cv, S, t)
    melt = np.clip(1 - (Y - 340 * S) / (60 * S) + (smoke - 0.5) * 0.7, 0, 1)    # the hem melts into the mist
    fig = fig * melt
    fx = (X - cx) / S
    folds = (0.5 + 0.5 * np.sin(fx / 7.5 + np.sin(fx / 23) * 1.6 + Y / S / 90)) ** 2
    below = np.clip((Y / S - 262) / 70, 0, 1)
    cloth = 0.03 + 0.05 * folds * below + 0.025 * np.clip(1 - np.abs(fx) / 120, 0, 1)
    evc_lay(rgb, fig, np.zeros(3))
    rgb += (fig * cloth)[..., None] * np.array([1.25, 0.25, 0.3], np.float32)
    # rim light: the blurred mask's slope, against the direction to the moon's centre
    fb = evc_blur(fig, 2.2 * S)
    gy, gx = np.gradient(fb)
    gl = np.sqrt(gx * gx + gy * gy) + 1e-6
    dxm, dym = (X - mx) / np.maximum(rm, 1), (Y - my) / np.maximum(rm, 1)
    facing = np.clip(-(gx * dxm + gy * dym) / gl, 0, 1)            # edge's outward side points at the moon... away from it
    edge = np.clip(gl * 3.2 * S, 0, 1) * fig
    near = np.clip(1.35 - rm / (mr * 1.55), 0, 1)
    rim = np.clip(edge * 1.6 * (0.3 + 0.7 * facing) * (near + 0.25 + strike * 0.7), 0, 1)
    evc_lay(rgb, rim, "#e11d2e")
    evc_lay(rgb, np.clip(rim * 2 - 1.1, 0, 1), "#ff8a8f")
    emit(rim * 0.7, "#e11d2e")
    # fold highlights catching the moonlight on the shoulders
    sh = fig * np.clip(1 - np.abs(Y / S - 282) / 24, 0, 1) * folds * np.clip(np.abs(fx) / 110, 0, 1) * 0.35
    evc_lay(rgb, sh, "#4e0e16")

    # the hood's opening: a void, its lip lit faintly from the eyes
    face = disc(cv, cx, 194 * S, 25 * S, ky=0.8)
    fa = evc_blur(face.astype(np.float32), 1.2 * S)
    evc_lay(rgb, fa, "#000000")
    lip = np.clip(evc_blur(face.astype(np.float32), 3 * S) - fa, 0, 1) * (Y < 214 * S)
    evc_lay(rgb, lip * 0.8, "#2a0a0e")
    # eyes: two slanted slits that breathe, flare with the strike
    pulse = 0.65 + 0.35 * math.cos(T) + strike * 0.25
    eyes = evc_poly_mask(cv, [[(cx - 19 * S, 190 * S), (cx - 4 * S, 196 * S), (cx - 6 * S, 200.5 * S), (cx - 17 * S, 196.5 * S)],
                              [(cx + 19 * S, 190 * S), (cx + 4 * S, 196 * S), (cx + 6 * S, 200.5 * S), (cx + 17 * S, 196.5 * S)]])
    eg = np.clip(evc_blur(eyes, 5 * S) * 2.4, 0, 1)
    evc_lay(rgb, eg * min(pulse, 1) * fa, "#9c1420")
    evc_lay(rgb, np.clip(evc_blur(eyes, 1.6 * S) * 2.2, 0, 1) * fa * min(pulse, 1), "#e11d2e")
    evc_lay(rgb, eyes, "#ff8a8f")
    core = eyes * np.clip((evc_blur(eyes, 1.0 * S) - 0.55) * 3, 0, 1)
    evc_lay(rgb, core * min(pulse, 1), "#ffffff")
    emit(np.maximum(eyes, eg * fa * min(pulse, 1) * 0.8), "#ff5b69")
    emit(core * min(pulse, 1), "#ffffff")
    # energy veins: cracks spreading from the mark across the cloth, a pulse of light running out along them each cycle
    rng = np.random.default_rng(908)
    vim = [Image.new("L", (cv.w * 2, cv.h * 2), 0) for _ in range(3)]
    vd = [ImageDraw.Draw(im) for im in vim]
    for b in range(9):
        ang = math.pi / 2 + (b - 4) * 0.42 + rng.normal(0, 0.12)
        x0, y0, dist = cx - 3 * S, 296 * S, 0.0
        wd = 2.6
        for st in range(14):
            ang += rng.normal(0, 0.45)
            ln = rng.integers(7, 15) * S
            x1, y1 = x0 + math.cos(ang) * ln, y0 + math.sin(ang) * ln * 0.8 + 2 * S
            dist += ln
            ph = (dist / (150 * S) - t) % 1.0                 # the pulse passes each point once a cycle
            hot = max(0.0, 1 - min(ph, 1 - ph) * 6)
            k = 2 if hot > 0.5 else 1 if hot > 0.1 else 0
            vd[k].line([(x0 * 2, y0 * 2), (x1 * 2, y1 * 2)], fill=255, width=max(1, int(wd * S * 2)))
            if rng.random() < 0.25:
                a2 = ang + rng.choice([-1, 1]) * 0.9
                vd[k].line([(x1 * 2, y1 * 2), ((x1 + math.cos(a2) * ln * 0.7) * 2, (y1 + math.sin(a2) * ln * 0.7) * 2)],
                           fill=255, width=max(1, int(wd * 0.6 * S * 2)))
            x0, y0 = x1, y1
            wd = max(1.0, wd * 0.9)
    vm = [np.asarray(im.resize((cv.w, cv.h), Image.BOX), np.float32) / 255.0 * fig for im in vim]
    evc_lay(rgb, np.clip(evc_blur(vm[1] + vm[2], 3 * S) * 1.6, 0, 1) * 0.7, "#4e0e16")
    evc_lay(rgb, vm[0] * 0.75, "#4e0e16")
    evc_lay(rgb, vm[1], "#b81725")
    evc_lay(rgb, vm[2], "#ff5b69")
    emit(vm[1] * 0.6 + vm[2], "#e11d2e")
    # the Evade mark on the chest, glowing half a beat after the eyes, with a bevel
    body, streaks = evc_mark_polys(cx - 3 * S, 296 * S, 54 * S)
    mk = evc_poly_mask(cv, body)
    mks = evc_poly_mask(cv, streaks)
    pulse2 = 0.6 + 0.4 * math.cos(T - math.pi / 2)
    mg = np.clip(evc_blur(mk, 7 * S) * 1.8, 0, 1)
    evc_lay(rgb, mg * pulse2 * 0.85, "#661019")
    evc_lay(rgb, mk, "#d01b2b")
    mkb = mk > 0.5
    evc_lay(rgb, lit_rim(mkb, max(1, int(S * 1.5))).astype(np.float32), "#ff8a8f")
    evc_lay(rgb, shade_rim(mkb, max(1, int(S * 1.5))).astype(np.float32), "#80121d")
    evc_lay(rgb, mks * 0.85, "#ff5b69")
    emit(np.maximum(mk * (0.45 + 0.55 * pulse2), mks * 0.6), "#e11d2e")

    # ---- brand motion streaks racing left past the figure, tapered: a bright head and a fading tail
    P = cv.w / 2
    beh = 1 - np.clip(fig * 1.5, 0, 1)
    for row, (yy, ln, th, sp) in enumerate([(226, 74, 3.2, 1), (240, 46, 2.2, 2), (306, 92, 3.6, 1), (322, 54, 2.2, 2),
                                            (150, 40, 2.2, 2), (360, 64, 2.6, 1), (168, 30, 1.8, 3)]):
        ph = ((X + t * P * sp + row * 37 * S) % P) / P
        L = ln * S / P
        k = np.clip(1 - ph / L, 0, 1) * (ph < L)                  # 1 at the head, 0 at the tail's end
        wid = th * S / 2 * (0.35 + 0.65 * k)
        seg = np.clip(wid - np.abs(Y - yy * S) + 0.5, 0, 1) * (k > 0) * beh
        evc_lay(rgb, seg * (0.25 + 0.75 * k), "#e11d2e")
        evc_lay(rgb, seg * np.clip(k * 2 - 1, 0, 1), "#ffb8b8")
        emit(seg * k * 0.7, "#ff5b69")

    # ---- embers: pixel sparks with short trails, each living in one 128-texel band (fading in and out as it rises)
    rng = np.random.default_rng(905)
    for k in range(int(cv.h / D) + 1):
        for i in range(6):
            ex, ey0, ph0 = rng.random() * cv.w, rng.random(), rng.random()
            big = rng.random() < 0.3
            life = (ey0 - t) % 1.0
            a = math.sin(math.pi * life) ** 0.7
            if a < 0.1:
                continue
            ey = k * D + life * D
            exx = ex + math.sin(math.tau * (t + ph0)) * 5 * S
            sz = (2.2 if big else 1.4) * S
            for j, (fade, col) in enumerate([(1.0, "#ffb46a" if big else "#ff7a3a"), (0.55, "#e11d2e")]):
                yj = ey + j * sz * 1.4
                xj = exx - math.cos(math.tau * (t + ph0)) * j * 1.2 * S
                sq = (np.abs(X - xj) < sz * (1 - j * 0.18)) & (np.abs(Y - yj) < sz * (1 - j * 0.18))
                evc_lay(rgb, sq * a * fade, col)
                if j < 2:
                    emit(sq * a * fade, "#ff7a3a" if j else "#ffb46a")

    # ---- flames licking up from the hem behind the wordmark: tongues of tall noise rolled up one tile a cycle
    fl = pnoise(D, cv.w // 2, 6, 909, 4, 0.5, aspect=0.35)
    fl = np.tile(np.concatenate([fl, fl], 1), (cv.h // D + 1, 1))[:cv.h, :cv.w]
    fl = np.roll(fl, int(round(-t * D)) % cv.h, 0)
    hgt_f = np.clip((Y - 410 * S) / (90 * S), 0, 1)
    _ww, _wy = int(252 * S), int(392 * S)
    _wm = evc_wordmark(cv, int(cx - _ww / 2), _wy, _ww)
    _rows = _wm.sum(1).nonzero()[0]
    _tag = evc_text(cv, tagline, cx, _wy + (_rows.max() - _rows.min() + 1) + 13 * S, 12 * S, spacing=7 * S)
    keep_out = np.clip(evc_blur(np.clip(_wm + _tag, 0, 1), 7 * S) * 4, 0, 1)
    heat = np.clip(hgt_f * 1.5 + (fl - 0.5) * 1.8 - 0.55, 0, 1) * np.clip(hgt_f * 5, 0, 1)
    fcol = palette(levels(heat, 7, 0.04), ["#1e080b", "#3a0c12", "#661019", "#9c1420", "#d01b2b", "#f2343f", "#ff5b69"])
    heat = heat * (1 - keep_out)
    fa_ = (heat > 0.04).astype(np.float32)
    rgb[:] = rgb * (1 - fa_[..., None]) + fcol[..., :3] * fa_[..., None]
    emit(np.clip(heat * 1.8 - 0.7, 0, 1), "#e11d2e")

    # ---- the wordmark: chrome white into red, a black drop and a red outline, a light sweep once a cycle
    ww = int(252 * S)
    wy = int(392 * S)
    wm = evc_wordmark(cv, int(cx - ww / 2), wy, ww)
    wmb = wm > 0.5
    outline = grow(grow(wmb, int(S)), int(S)) & ~wmb
    drop = nshift(wmb, int(4 * S), int(2 * S)) & ~wmb
    evc_lay(rgb, np.clip(evc_blur(wm, 10 * S) * 1.2, 0, 1) * 0.55, "#4e0e16")        # a red glow behind the letters
    evc_lay(rgb, drop.astype(np.float32), "#000000")
    evc_lay(rgb, (outline & ~drop) * 0.95, "#80121d")
    rows = wm.sum(1).nonzero()[0]
    hgt = int(rows.max() - rows.min() + 1)
    wv = np.clip((Y - wy) / max(hgt, 1), 0, 1)
    wcol = palette(levels(wv, 8, 0.25), ["#ffffff", "#ffe2e0", "#ffb8b8", "#d8cfcf", "#ff5b69", "#e11d2e", "#b81725",
                                          "#80121d"])
    rgb[:] = rgb * (1 - wm[..., None]) + wcol[..., :3] * wm[..., None]
    horizon = np.abs(Y - (wy + hgt * 0.5)) < 0.7 * S                 # the chrome's horizon line
    evc_lay(rgb, wm * horizon * 0.9, "#ffffff")
    sweep_x = -60 * S + (cv.w + 120 * S) * t
    band = np.exp(-((X - sweep_x + (Y - wy) * 0.6) / (9 * S)) ** 2)
    evc_lay(rgb, wm * band * 0.9, "#ffffff")
    emit(wm * (0.2 + 0.75 * band), "#ff8a8f")

    # the tagline under it, letter-spaced, between two rules
    ty = wy + hgt + 13 * S
    tag = evc_text(cv, tagline, cx, ty, 12 * S, spacing=7 * S)
    evc_lay(rgb, np.clip(evc_blur(tag, 3 * S) * 2.5, 0, 1) * 0.85, "#060203")
    evc_lay(rgb, tag, "#ffe2e0")
    cols = (tag > 0.1).any(0).nonzero()[0]
    gap = max(52 * S, max(cx - cols.min(), cols.max() + 1 - cx) + 9 * S)     # the rules keep clear of a longer word
    for sgn in (-1, 1):
        rl = (np.abs(Y - ty) < 0.8 * S) & (np.abs(X - cx) > gap) & (np.abs(X - cx) < 112 * S)
        evc_lay(rgb, rl * 0.9, "#e11d2e")
        evc_lay(rgb, disc(cv, cx + sgn * 112 * S, ty, 1.8 * S) * 1.0, "#ff5b69")

    # ---- the poster frame: a thin red line inset, open at the sides' middles, studs at the corners
    ins, top, bot = 7 * S, cape_top(cv) + 4 * S, cv.h - cv.s // 3 - 6 * S
    fr = ((np.abs(X - ins) < 0.8 * S) | (np.abs(X - (cv.w - ins)) < 0.8 * S)) & (Y > top) & (Y < bot)
    fr |= ((np.abs(Y - top) < 0.8 * S) | (np.abs(Y - bot) < 0.8 * S)) & (X > ins) & (X < cv.w - ins)
    fr &= ~(np.abs(Y - cv.h * 0.5) < 26 * S)
    evc_lay(rgb, fr * 0.8, "#9c1420")
    for qx in (ins, cv.w - ins):
        for qy in (top, bot):
            evc_lay(rgb, disc(cv, qx, qy, 2.6 * S) * 1.0, "#e11d2e")

    # vignette, and the strike's flash over everything
    vg = np.clip(1 - ((u - 0.5) ** 2 * 1.4 + (v - 0.45) ** 2 * 0.9) * 1.1, 0.55, 1)
    rgb *= vg[..., None]
    rgb += strike * 0.04 * np.array([1.0, 0.15, 0.2], np.float32)

    cv.arr[..., :3] = np.clip(rgb, 0, 1)
    cv.arr[..., 3] = 1
    cv.em[..., :3] = glow_col
    cv.em[..., 3] = glow


def evade_redline_lining(cv):
    """Quilted black satin sewn with dark red thread, the Evade mark embroidered big in the middle (satin-stitch
    hatching with a bevel) and a black woven label with a red mark under the collar."""
    lining_hd("#160406", "#040102", "#80121d")(cv)
    S = cv.w / 320.0
    y, x = cv.grid()
    X, Y = x + 0.5, y + 0.5
    band = (X < cv.s) | (X > cv.w - cv.s) | (Y < cv.s) | (Y > cv.h - cv.s)       # the bound edge, deepened
    cv.arr[band, :3] *= np.array([0.62, 0.42, 0.45], np.float32)
    # the maker's label: re-woven black, with a small red mark
    lab = (np.abs(cv.arr[..., :3] - hexc("#efe6d2")[:3]).sum(-1) < 0.35)
    if lab.any():
        ys, xs = np.nonzero(lab)
        y0, y1, x0, x1 = ys.min(), ys.max(), xs.min(), xs.max()
        box = (Y >= y0) & (Y <= y1 + 1) & (X >= x0) & (X <= x1 + 1)
        put(cv, box, "#0d0405")
        put(cv, box & ~(nshift(box, 1, 0) & nshift(box, -1, 0) & nshift(box, 0, 1) & nshift(box, 0, -1)), "#661019")
        put(cv, box & (((X + Y) % 3) < 1), "#150608")
        b2, s2 = evc_mark_polys((x0 + x1) / 2 + 1, (y0 + y1) / 2, (y1 - y0) * 0.95)
        put(cv, evc_poly_mask(cv, b2 + s2) > 0.5, "#e11d2e")
    body, streaks = evc_mark_polys(cv.w / 2 - 4 * S, cv.h * 0.52, 150 * S)
    mk = evc_poly_mask(cv, body + streaks) > 0.5
    stitch = ((X + Y * 0.55) % (5 * S)) < 3.2 * S
    put(cv, grow(mk, int(3 * S)) & ~mk, "#0d0405")
    put(cv, grow(mk, int(1.5 * S)) & ~mk, "#3a0c12")
    put(cv, mk, "#b81725")
    put(cv, mk & stitch, "#d01b2b")
    put(cv, lit_rim(mk, int(1.5 * S)), "#ff5b69")
    put(cv, shade_rim(mk, int(1.5 * S)), "#661019")


def _evc_painter_for(tagline):
    def paint(cv):
        cv.arr[...] = 0
        cv.arr[..., 3] = 1
        evade_redline_outer(cv, tagline)
        mc_crisp(cv, EVC_PAL, edge=0.1, em_cols=EVC_EM, alpha=False)
        mc_cape_trim(cv, "#120406", "#4e0e16", stitch="#e11d2e")
    return paint


_evc_painter = _evc_painter_for("CLIENT")


# frames 0-9: the drift cycle; 10: the strike (on cycle frame 0), 11: it fading (on frame 1)
_EVC_ORDER = (list(range(10)) * 3 + [{"index": 10, "time": 1.5}, {"index": 0, "time": 1}, {"index": 10, "time": 2},
                                    {"index": 11, "time": 3}] + list(range(2, 10)) + list(range(10)) * 2)

item("evade_redline_cloak", "Evade Redline Cloak", "CAPE", "SPECIAL", 0,
     "The house cloak, drawn like a film poster: a hooded figure before a blood moon, eyes and the Evade mark pulsing, "
     "embers rising through red smoke, and once a loop a red lightning strike splits the sky. Quilted black lining with "
     "the mark embroidered in red.",
     cape_bones_hd(_evc_painter, evade_redline_lining), layout=CAPE_HD, view=CAPE_VIEW,
     animation={"frames": EVC_FRAMES, "frametime": 2, "interpolate": False, "scale": EVC_SCALE, "order": _EVC_ORDER},
     physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
W3_CAPES.append("evade_redline_cloak")

# Evade Network's partner cape: the same poster with NETWORK under the wordmark, for John's server play.evadenetwork.com.
item("evade_network_cloak", "Evade Network Cloak", "CAPE", "SPECIAL", 0,
     "Evade Network's partner cape, drawn like a film poster: a hooded figure before a blood moon, eyes and the Evade mark "
     "pulsing, embers rising through red smoke, EVADE NETWORK under it, and once a loop a red lightning strike splits the "
     "sky. Quilted black lining with the mark embroidered in red.",
     cape_bones_hd(_evc_painter_for("NETWORK"), evade_redline_lining), layout=CAPE_HD, view=CAPE_VIEW,
     partner={"id": "evade-network", "name": "Evade Network"},
     animation={"frames": EVC_FRAMES, "frametime": 2, "interpolate": False, "scale": EVC_SCALE, "order": _EVC_ORDER},
     physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
W3_CAPES.append("evade_network_cloak")
