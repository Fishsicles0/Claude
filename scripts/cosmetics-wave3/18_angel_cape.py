# ---------------------------------------------------------------------------------------------- wave 3: angel 999 cape
# Run inside build-cosmetics.py (after 14_tribute_capes.py: tr_item, tr_setup, lining_hd are in scope).
#
# The owner's own design, kept exactly as he drew it: a starry violet night, a crescent moon, white-to-blue angel wings
# behind a gold-to-violet 999, a gold halo, three purple butterflies and pink roses on green vines. The painting is
# art/angel-999-plate.png (the cape's front, 640 x 1024 = 2 px a design unit) with the halo and the butterflies cut out
# into their own sprites (art/angel-999-*.png), so they can move.
#
# What moves (one calm 3 second loop, 12 frames the game blends into each other):
#   the wings beat once, bending from the shoulders (tips move most, the 999 and the moon stay put);
#   the halo floats up and down and a glint runs round it; a light sweep runs across the 999 and its glow breathes;
#   the butterflies flap twice and drift; the stars twinkle; glowing motes rise out of the roses.
# Anything that moves is averaged over its own frame's slice of time, so the game's frame blend reads as one motion
# instead of two copies.

AG_FRAMES = 12
AG_SCALE = 32                       # 320 x 512 face
AG_W, AG_H = 640, 1024              # the painting, painted at 2x the face and averaged down
_AG = {}

AG_ROOT_L = (262.0, 455.0)          # where each wing meets the 999 (painting px)
AG_ROOT_R = (402.0, 448.0)
AG_FLAP = math.radians(5.0)         # how far the wings beat each way
AG_SPRITES = {                      # sprite: top-left in the painting, body tilt (deg, top to the right +)
    "b1": ((364, 92), -22.0, 0.10),
    "b2": ((35, 565), 30.0, 0.55),
    "b3": ((305, 725), 0.0, 0.30),
}


def ag_img(name):
    if name not in _AG:
        im = Image.open(ROOT / "scripts/cosmetics-wave3/art" / f"angel-999-{name}.png")
        im = im.convert("RGBA" if name != "plate" else "RGB")
        _AG[name] = np.asarray(im, np.float32) / 255.0
    return _AG[name]


def ag_frame_t(cv):
    return (int(round(cv.phase * AG_FRAMES)) % AG_FRAMES) / AG_FRAMES


def ag_blur(a, r):
    """Three box blurs of radius r (close to a Gaussian), edges clamped."""
    r = int(r)
    if r < 1:
        return a
    out = a.astype(np.float32)
    for axis in (0, 1):
        for _ in range(3):
            pad = [(0, 0)] * out.ndim
            pad[axis] = (r + 1, r)
            p = np.pad(out, pad, mode="edge")
            c = np.cumsum(p, axis=axis)
            n = out.shape[axis]
            hi = np.take(c, np.arange(2 * r + 1, 2 * r + 1 + n), axis=axis)
            lo = np.take(c, np.arange(0, n), axis=axis)
            out = (hi - lo) / (2 * r + 1)
    return out


def ag_sample(img, sx, sy, outside=None):
    """Bilinear lookup of img at float pixel coords (sx, sy). Outside the image: clamp, or `outside` (e.g. 0 alpha)."""
    h, w = img.shape[:2]
    x0 = np.floor(sx).astype(np.int32)
    y0 = np.floor(sy).astype(np.int32)
    fx = (sx - x0)[..., None]
    fy = (sy - y0)[..., None]
    xa, xb = np.clip(x0, 0, w - 1), np.clip(x0 + 1, 0, w - 1)
    ya, yb = np.clip(y0, 0, h - 1), np.clip(y0 + 1, 0, h - 1)
    out = ((img[ya, xa] * (1 - fx) + img[ya, xb] * fx) * (1 - fy) + (img[yb, xa] * (1 - fx) + img[yb, xb] * fx) * fy)
    if outside is not None:
        bad = (sx < -0.5) | (sy < -0.5) | (sx > w - 0.5) | (sy > h - 0.5)
        out[bad] = outside
    return out


def ag_box(X, Y, x0, y0, x1, y1, soft):
    """1 inside the box, fading to 0 over `soft` px outside it."""
    dx = np.maximum(np.maximum(x0 - X, X - x1), 0)
    dy = np.maximum(np.maximum(y0 - Y, Y - y1), 0)
    return np.clip(1 - np.hypot(dx, dy) / soft, 0, 1)


def ag_static():
    """Everything that doesn't change from frame to frame: grids, the wing bend weights, masks."""
    if "static" in _AG:
        return _AG["static"]
    Y, X = np.mgrid[0:AG_H, 0:AG_W].astype(np.float32)
    X += 0.5
    Y += 0.5
    plate = ag_img("plate")
    lum = plate.mean(2)
    keep = np.maximum(ag_box(X, Y, 258, 336, 492, 694, 14),                # the 999
                      ag_box(X, Y, 222, 245, 422, 330, 14))                # the halo
    low = np.clip((585 - Y) / 45, 0, 1)                                    # nothing below the wings bends
    wl = np.clip((np.hypot(X - AG_ROOT_L[0], Y - AG_ROOT_L[1]) - 30) / 190, 0, 1)
    wl = wl * wl * (3 - 2 * wl) * np.clip((AG_ROOT_L[0] + 14 - X) / 28, 0, 1)
    wr = np.clip((np.hypot(X - AG_ROOT_R[0], Y - AG_ROOT_R[1]) - 30) / 190, 0, 1)
    wr = wr * wr * (3 - 2 * wr) * np.clip((X - AG_ROOT_R[0] + 14) / 28, 0, 1)
    wl *= (1 - keep) * low * ag_box(X, Y, 0, 170, 276, 570, 22)          # only the wings themselves bend
    wr *= (1 - keep) * low * ag_box(X, Y, 390, 155, 640, 570, 20)
    # the 999's strokes: bright texels in the two boxes the digits sit in
    dig = np.maximum(ag_box(X, Y, 262, 340, 398, 528, 4), ag_box(X, Y, 188, 498, 482, 690, 4))
    glyph = dig * np.clip((lum - 0.42) / 0.2, 0, 1)
    moon = np.zeros((AG_H, AG_W, 4), np.float32)            # the moon is its own sprite, so the wings never drag it
    ms = ag_img("moon")
    moon[78:78 + ms.shape[0], 85:85 + ms.shape[1]] = ms
    wings = np.clip((wl + wr) * 3, 0, 1) * np.clip((lum - 0.45) / 0.2, 0, 1)
    # stars: little bright points well above the sky round them, out in the open sky
    ex = lum - ag_blur(lum, 7)
    sky = (1 - np.clip((wl + wr) * 4, 0, 1)) * (1 - keep) * (1 - ag_box(X, Y, 0, 720, 640, 1024, 1))
    for (x0, y0), _, _ in AG_SPRITES.values():
        sky *= 1 - ag_box(X, Y, x0, y0, x0 + 170, y0 + 160, 4)
    star = np.clip((ex - 0.05) / 0.08, 0, 1) * sky
    star = np.clip(ag_blur(star, 1) * 2.0, 0, 1)
    cell = (np.floor(X / 30) * 17.0 + np.floor(Y / 30) * 131.0)
    sph = np.modf(np.abs(np.sin(cell * 12.9898) * 43758.5453))[0]        # each star's own twinkle time
    s = dict(X=X, Y=Y, plate=plate, lum=lum, wl=wl, wr=wr, glyph=glyph, moon=moon, wings=wings,
             star=star, sph=sph, ex=np.clip(ex, 0, None))
    _AG["static"] = s
    return s


def ag_wings(s, t, img=None):
    """The painting (or `img`, the same size) with both wings turned by the beat at time t (the tips most, the roots
    not at all)."""
    th = AG_FLAP * math.sin(math.tau * t)
    X, Y = s["X"], s["Y"]
    phi = th * s["wl"] - th * s["wr"]
    rx = np.where(s["wl"] > 0, AG_ROOT_L[0], AG_ROOT_R[0]).astype(np.float32)
    ry = np.where(s["wl"] > 0, AG_ROOT_L[1], AG_ROOT_R[1]).astype(np.float32)
    c, sn = np.cos(-phi), np.sin(-phi)
    dx, dy = X - rx, Y - ry
    sx = rx + dx * c - dy * sn - 0.5
    sy = ry + dx * sn + dy * c - 0.5
    return ag_sample(s["plate"] if img is None else img, sx, sy)


def ag_sprite_layer(name, pos, dx, dy, tilt, open_):
    """The sprite moved by (dx, dy) and squeezed across its body to `open_` of its width, as a full-size RGBA layer."""
    spr = ag_img(name)
    sh, sw = spr.shape[:2]
    (x0, y0) = pos
    a = spr[..., 3]
    ys_, xs_ = np.mgrid[0:sh, 0:sw]
    cx = x0 + (a * (xs_ + 0.5)).sum() / a.sum()
    cy = y0 + (a * (ys_ + 0.5)).sum() / a.sum()
    pad = 20
    bx0, by0 = int(max(0, x0 + dx - pad)), int(max(0, y0 + dy - pad))
    bx1, by1 = int(min(AG_W, x0 + dx + sw + pad)), int(min(AG_H, y0 + dy + sh + pad))
    Y, X = np.mgrid[by0:by1, bx0:bx1].astype(np.float32)
    X += 0.5
    Y += 0.5
    tr_ = math.radians(tilt)
    ux, uy = math.cos(tr_), math.sin(tr_)                  # across the body
    px, py = X - cx - dx, Y - cy - dy
    u = px * ux + py * uy
    v = -px * uy + py * ux
    u = u / max(open_, 0.05)
    sx = cx + u * ux - v * uy - x0 - 0.5
    sy = cy + u * uy + v * ux - y0 - 0.5
    lay = np.zeros((AG_H, AG_W, 4), np.float32)
    lay[by0:by1, bx0:bx1] = ag_sample(spr, sx, sy, outside=0)
    lay[..., :3] *= 0.82 + 0.18 * open_                    # a wing turning edge-on catches less light
    return lay


def ag_over(rgb, lay):
    a = lay[..., 3:]
    return rgb * (1 - a) + lay[..., :3] * a


def ag_paint(t):
    s = ag_static()
    X, Y = s["X"], s["Y"]
    step = 1.0 / AG_FRAMES
    subs = [(q + 0.5) / 4 - 0.5 for q in range(4)]           # a shutter as long as the frame
    # the wings beating
    rgb = sum(ag_wings(s, t + q * step) for q in subs) / len(subs)
    em_a = s["wings"] * 0.3
    # stars twinkle: each brightens and dims once or twice a loop at its own time
    tw = 0.5 + 0.5 * np.cos(math.tau * (t * np.where(s["sph"] > 0.5, 2, 1) + s["sph"] * 7))
    rgb += (s["ex"] * s["star"] * (tw * 1.6 - 0.6))[..., None] * np.array([1.0, 0.92, 1.0], np.float32)
    em_a = np.maximum(em_a, s["star"] * (0.35 + 0.55 * tw))
    # the 999: its glow breathes and a soft band of light sweeps across it once a loop
    br = 0.5 + 0.5 * math.sin(math.tau * t)
    g = s["glyph"]
    u = (X * 0.8 + Y * 0.6)                                  # along the sweep
    p = (t % 1.0) * 1.5 - 0.25
    centre = 330 + p * (870 - 330)
    band = np.exp(-((u - centre) / 55.0) ** 2)
    rgb += (g * (0.07 * br + 0.32 * band))[..., None] * np.array([1.0, 0.95, 0.9], np.float32)
    glow999 = ag_blur(g, 10)
    rgb += (glow999 * (0.04 + 0.06 * br))[..., None] * np.array([0.75, 0.45, 1.0], np.float32)
    em_a = np.maximum(em_a, g * (0.55 + 0.2 * br))
    # the moon, still, glowing a little brighter as the 999 does
    mo = s["moon"]
    rgb = ag_over(rgb, mo)
    rgb += (ag_blur(mo[..., 3], 8) * 0.05 * br)[..., None] * np.array([1.0, 0.95, 0.8], np.float32)
    em_a = np.maximum(em_a, mo[..., 3] * (0.5 + 0.15 * br))
    # the halo floats and a glint runs round it
    hl = np.zeros((AG_H, AG_W, 4), np.float32)
    for q in subs:
        tq = t + q * step
        hl += ag_sprite_layer("halo", (222, 245), 0, -4.0 * math.sin(math.tau * tq), 0.0, 1.0)
    hl /= len(subs)
    ang = math.tau * t
    gx, gy = 322 + 92 * math.cos(ang), 273 - 4.0 * math.sin(math.tau * t) + 26 * math.sin(ang)
    glint = np.exp(-((X - gx) ** 2 + (Y - gy) ** 2) / (2 * 16.0 ** 2)) * hl[..., 3]
    hl[..., :3] = np.clip(hl[..., :3] * (1.0 + 0.12 * br) + glint[..., None] * 0.55, 0, 1.4)
    rgb = ag_over(rgb, hl)
    rgb += (ag_blur(hl[..., 3], 9) * (0.05 + 0.05 * br))[..., None] * np.array([1.0, 0.75, 0.25], np.float32)
    em_a = np.maximum(em_a, hl[..., 3] * (0.75 + 0.2 * br))
    # the butterflies flap twice a loop and drift in small circles
    for name, (pos, tilt, ph) in AG_SPRITES.items():
        lay = np.zeros((AG_H, AG_W, 4), np.float32)
        for q in subs:
            tq = t + q * step
            open_ = 0.76 + 0.24 * math.cos(math.tau * (2 * tq + ph))
            dx = 5.0 * math.cos(math.tau * (tq + ph))
            dy = 4.0 * math.sin(math.tau * (tq + ph))
            lay += ag_sprite_layer(name, pos, dx, dy, tilt, open_)
        lay /= len(subs)
        prem = lay.copy()
        lay[..., :3] = prem[..., :3] / np.maximum(prem[..., 3:], 1e-4)
        rgb += (ag_blur(lay[..., 3], 9) * 0.16)[..., None] * np.array([0.7, 0.35, 1.0], np.float32)
        rgb = ag_over(rgb, lay)
        em_a = np.maximum(em_a, lay[..., 3] * 0.35)
    # glowing motes rising out of the roses, fading in and out
    mot = np.zeros((AG_H, AG_W), np.float32)
    mcol = np.zeros((AG_H, AG_W, 3), np.float32)
    for i, (mx, my, ph, col) in enumerate([(70, 900, 0.0, "#ff9ce8"), (160, 860, 0.37, "#d8a8ff"),
                                           (250, 930, 0.71, "#ffb4f0"), (330, 880, 0.18, "#c9a0ff"),
                                           (430, 910, 0.55, "#ff9ce8"), (520, 860, 0.83, "#d8a8ff"),
                                           (600, 920, 0.27, "#ffb4f0"), (115, 980, 0.62, "#c9a0ff"),
                                           (560, 990, 0.08, "#ff9ce8"), (380, 990, 0.46, "#d8a8ff")]):
        m = np.zeros((AG_H, AG_W), np.float32)
        for q in subs:
            f = (t + q * step + ph) % 1.0
            yy = my - 170 * f
            xx = mx + 8 * math.sin(math.tau * (f * 1.5 + ph))
            fade = math.sin(math.pi * f) ** 1.5
            m = np.maximum(m, 0) + fade / len(subs) * (ag_box(X, Y, xx - 4, yy - 4, xx + 4, yy + 4, 2.5))
        mcol[m > mot] = hexc(col)[:3]
        mot = np.maximum(mot, m)
    halo_m = ag_blur(mot, 6)
    rgb = rgb * (1 - mot[..., None]) + mcol * mot[..., None]
    rgb += (halo_m * 0.45)[..., None] * np.array([0.9, 0.5, 1.0], np.float32)
    em_a = np.maximum(em_a, np.clip(mot + halo_m * 0.6, 0, 1))
    return np.clip(rgb, 0, 1), np.clip(em_a, 0, 1)


def _ag_painter(cv):
    t = ag_frame_t(cv)
    rgb, em_a = ag_paint(t)

    def down(a):
        im = [Image.fromarray(a[..., k].astype(np.float32), "F").resize((cv.w, cv.h), Image.BOX)
              for k in range(a.shape[2])]
        return np.stack([np.asarray(x, np.float32) for x in im], -1)
    col = down(rgb)
    ea = down(em_a[..., None])[..., 0]
    # 6 bits a channel (keeps the 12 frames under the client's 2 MiB texture limit); the painting's own grain hides
    # the steps, so no dither pattern is added on top
    lv = 63.0
    cv.arr[..., :3] = np.floor(np.clip(col, 0, 1) * lv + 0.5) / lv
    cv.arr[..., 3] = 1
    cv.em[..., :3] = np.clip(col * 1.05, 0, 1)
    cv.em[..., 3] = ea


tr_item("angel_999_cape", "Angel 999 Cape",
        "A gold-and-violet 999 with angel wings and a halo on a starry violet night: the wings beat, the halo floats, "
        "butterflies flap among the roses and glowing motes drift up into the stars.",
        _ag_painter, lining_hd("#3a1670", "#120626", "#b07aff"), list(range(AG_FRAMES)), frames=AG_FRAMES,
        scale=AG_SCALE, frametime=5, interpolate=True)
ITEMS[-1]["full_colour"] = True


# ---------------------------------------------------------------------------------------------- the Angel look, shared
# The other 999 capes (Nines Forever, 999) are drawn in this cape's style: they use these to lift the owner's own
# wings, 999, halo, butterflies, roses and moon out of the painting and place them in their own scenes.

def ag_emblem(t, subs=4, digits=True):
    """The wings (beating), the 999 (light sweep, breathing glow) and the halo (floating, glint) on their own, at time t:
    colour (h, w, 3), coverage (h, w) and glow (h, w), painting-sized (640 x 1024 painting px). Averaged over the
    frame's slice of time like the cape itself, so the game's frame blend reads as one motion."""
    s = ag_static()
    X, Y = s["X"], s["Y"]
    if "emat" not in s:
        lum = s["lum"]
        zone = np.maximum.reduce([ag_box(X, Y, 0, 165, 300, 600, 8), ag_box(X, Y, 350, 150, 640, 600, 8),
                                  ag_box(X, Y, 180, 330, 495, 700, 6)])
        notstar = 1 - np.clip(s["star"] * 3, 0, 1) * (1 - ag_box(X, Y, 180, 330, 495, 700, 6))
        m = np.clip((lum - 0.36) / 0.14, 0, 1) * zone * notstar
        s["emat"] = np.clip(ag_blur(m, 1) * 1.15, 0, 1)
        s["eimg"] = np.concatenate([s["plate"], s["emat"][..., None]], -1)
        nd = s["emat"] * (1 - ag_box(X, Y, 262, 340, 398, 528, 3)) * (1 - ag_box(X, Y, 170, 492, 490, 704, 4))
        s["eimg_nd"] = np.concatenate([s["plate"], nd[..., None]], -1)
    step = 1.0 / AG_FRAMES
    qs = [(q + 0.5) / subs - 0.5 for q in range(subs)]
    acc = np.zeros((AG_H, AG_W, 4), np.float32)
    for q in qs:
        w = ag_wings(s, t + q * step, s["eimg"] if digits else s["eimg_nd"])
        w[..., :3] *= w[..., 3:]
        acc += w
    acc /= len(qs)
    a = acc[..., 3]
    rgb = acc[..., :3] / np.maximum(a[..., None], 1e-4)
    em = s["wings"] * 0.3 * a
    br = 0.5 + 0.5 * math.sin(math.tau * t)
    g = s["glyph"]
    u = (X * 0.8 + Y * 0.6)
    centre = 330 + ((t % 1.0) * 1.5 - 0.25) * (870 - 330)
    band = np.exp(-((u - centre) / 55.0) ** 2)
    rgb = rgb + (g * (0.07 * br + 0.32 * band))[..., None] * np.array([1.0, 0.95, 0.9], np.float32)
    if not digits:
        g = g * 0
    em = np.maximum(em, g * (0.55 + 0.2 * br) * a)
    hl = np.zeros((AG_H, AG_W, 4), np.float32)
    for q in qs:
        hl += ag_sprite_layer("halo", (222, 245), 0, -4.0 * math.sin(math.tau * (t + q * step)), 0.0, 1.0)
    hl /= len(qs)
    ha = hl[..., 3]
    ang = math.tau * t
    gx, gy = 322 + 92 * math.cos(ang), 273 - 4.0 * math.sin(math.tau * t) + 26 * math.sin(ang)
    glint = np.exp(-((X - gx) ** 2 + (Y - gy) ** 2) / (2 * 16.0 ** 2)) * ha
    hcol = np.clip(hl[..., :3] * (1.0 + 0.12 * br) + glint[..., None] * 0.55, 0, 1.4)
    rgb = rgb * (1 - ha[..., None]) + hcol * ha[..., None]
    a = a + ha * (1 - a)
    em = np.maximum(em, ha * (0.75 + 0.2 * br))
    return rgb, a, em


def ag_place(rgb, glow, X, Y, S, lay_rgb, lay_a, lay_em, src_c, dst_c, k, glow_col="#c8a0ff", halo=0.0):
    """Puts a painting-sized layer (or a sprite) on a canvas: the source point src_c (painting px) lands on dst_c
    (design units), each source px k design units big. X, Y are the canvas texel grids, S texels per design unit.
    halo adds a soft violet bloom round it on the canvas."""
    h, w = lay_a.shape
    x0 = dst_c[0] - src_c[0] * k
    y0 = dst_c[1] - src_c[1] * k
    hh, ww = X.shape
    pad = 12 if halo else 1
    a_, b_ = max(0, int((y0 - pad) * S)), min(hh, int((y0 + h * k + pad) * S) + 1)
    c_, d_ = max(0, int((x0 - pad) * S)), min(ww, int((x0 + w * k + pad) * S) + 1)
    if a_ >= b_ or c_ >= d_:
        return
    sl = (slice(a_, b_), slice(c_, d_))
    sx = ((X[sl] + 0.5) / S - x0) / k - 0.5
    sy = ((Y[sl] + 0.5) / S - y0) / k - 0.5
    src = np.concatenate([lay_rgb * lay_a[..., None], lay_a[..., None], lay_em[..., None]], -1)
    o = ag_sample(src, sx, sy, outside=0)
    a = np.clip(o[..., 3], 0, 1)
    sub = rgb[sl]
    if halo:
        bl = evc_blur(a, max(1.0, 4 * S))
        sub += (bl * halo)[..., None] * np.asarray(hexc(glow_col)[:3], np.float32)
    sub[...] = sub * (1 - a[..., None]) + o[..., :3]
    if glow is not None:
        gsub = np.zeros(X.shape, np.float32)
        gsub[sl] = np.clip(o[..., 4], 0, 1)
        gc = np.zeros(X.shape + (3,), np.float32)
        gc[sl] = np.clip(o[..., :3] / np.maximum(a[..., None], 1e-4), 0, 1)
        more = gsub > glow.a
        glow.c[more] = gc[more]
        glow.a[more] = gsub[more]


def ag_butterfly(rgb, glow, X, Y, S, name, cx, cy, size, open_, tilt, alpha=1.0, halo=0.16):
    """One of the owner's purple butterflies (b1, b2, b3), `size` design units across, its middle at (cx, cy),
    flapping (open_ 1 = flat open, less = wings turning edge-on) and tilted `tilt` degrees."""
    spr = ag_img(name)
    sh, sw = spr.shape[:2]
    key = ("bf", name)
    if key not in _AG:
        a = spr[..., 3]
        ys_, xs_ = np.mgrid[0:sh, 0:sw]
        _AG[key] = ((a * (xs_ + 0.5)).sum() / a.sum(), (a * (ys_ + 0.5)).sum() / a.sum())
    scx, scy = _AG[key]
    k = size / max(sw, sh)
    r = max(sw, sh) * k * 0.75 + 2
    hh, ww = X.shape
    a_, b_ = max(0, int((cy - r) * S)), min(hh, int((cy + r) * S) + 1)
    c_, d_ = max(0, int((cx - r) * S)), min(ww, int((cx + r) * S) + 1)
    if a_ >= b_ or c_ >= d_:
        return
    sl = (slice(a_, b_), slice(c_, d_))
    own = AG_SPRITES.get(name, (None, 0.0, 0))[1]           # the body's own tilt in the painting
    tr_ = math.radians(own)
    ux, uy = math.cos(tr_), math.sin(tr_)
    ca, sa = math.cos(math.radians(-tilt)), math.sin(math.radians(-tilt))
    px = (X[sl] + 0.5) / S - cx
    py = (Y[sl] + 0.5) / S - cy
    px, py = px * ca - py * sa, px * sa + py * ca
    px, py = px / k, py / k
    u = px * ux + py * uy
    v = -px * uy + py * ux
    u = u / max(open_, 0.05)
    sx = scx + u * ux - v * uy - 0.5
    sy = scy + u * uy + v * ux - 0.5
    o = ag_sample(spr, sx, sy, outside=0)
    a = np.clip(o[..., 3], 0, 1) * alpha
    col = o[..., :3] * (0.82 + 0.18 * open_)
    sub = rgb[sl]
    if halo:
        bl = evc_blur(a, max(1.0, size * S * 0.08))
        sub += (bl * halo)[..., None] * np.array([0.7, 0.35, 1.0], np.float32)
    sub[...] = sub * (1 - a[..., None]) + col * a[..., None]
    if glow is not None:
        g = np.zeros(X.shape, np.float32)
        g[sl] = a * 0.35
        gc = np.zeros(X.shape + (3,), np.float32)
        gc[sl] = np.clip(col, 0, 1)
        more = g > glow.a
        glow.c[more] = gc[more]
        glow.a[more] = g[more]


def ag_sprite_rgba(name):
    """A sprite as (colour, coverage, glow 0) arrays for ag_place."""
    spr = ag_img(name)
    return spr[..., :3], spr[..., 3], np.zeros(spr.shape[:2], np.float32)


def ag_plus_star(rgb, glow, xs, ys, S, px, py, size, br, col="#f0d8ff"):
    """The painting's little plus-shaped stars: a soft cross `size` design units across at (px, py), brightness br."""
    r = size * 1.6 + 1
    hh_, ww_ = xs.shape
    a_, b_ = max(0, int((py - r) * S)), min(hh_, int((py + r) * S) + 1)
    c_, d_ = max(0, int((px - r) * S)), min(ww_, int((px + r) * S) + 1)
    if a_ >= b_ or c_ >= d_ or br <= 0:
        return
    sl = (slice(a_, b_), slice(c_, d_))
    hh = size / 2
    w_ = size / 6
    dx, dy = np.abs(xs[sl] - px), np.abs(ys[sl] - py)
    e = S * 0.8
    arm = np.maximum(np.clip((w_ - dx) * e + 0.5, 0, 1) * np.clip((hh - dy) * e + 0.5, 0, 1),
                     np.clip((w_ - dy) * e + 0.5, 0, 1) * np.clip((hh - dx) * e + 0.5, 0, 1))
    core = np.exp(-(dx * dx + dy * dy) / (size * size * 0.05))
    m = np.clip(arm * 0.85 + core * 0.5, 0, 1) * br
    tr_add(rgb[sl], m, col)
    tr_add(rgb[sl], np.exp(-np.hypot(dx, dy) / (size * 0.55)) * 0.16 * br, "#9a5aff")
    if glow is not None:
        g = np.zeros(xs.shape, np.float32)
        g[sl] = np.clip(m * 1.2, 0, 1)
        glow(g, col)


def ag_digits():
    """The owner's gold-to-violet 999 on its own (colour, coverage, glow), cut from the painting, and its middle."""
    s = ag_static()
    if "dig" not in s:
        X, Y = s["X"], s["Y"]
        box = np.maximum(ag_box(X, Y, 262, 340, 398, 528, 3), ag_box(X, Y, 188, 498, 482, 700, 3))
        m = np.clip((s["lum"] - 0.36) / 0.14, 0, 1) * box
        m = np.clip(ag_blur(m, 1) * 1.15, 0, 1)
        s["dig"] = (s["plate"].copy(), m, m * 0.7)
    return s["dig"], (335, 520)
