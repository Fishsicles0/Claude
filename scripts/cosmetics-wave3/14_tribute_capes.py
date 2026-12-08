# ---------------------------------------------------------------------------------------------- wave 3: poster capes
# Run inside build-cosmetics.py (exec'd into its globals: every helper there, and the Evade cloak's evc_* helpers, are in
# scope).
#
# Shared helpers for the painted poster capes (15_nines_cape.py): gradients, soft glow, clouds, butterflies and the
# item wrapper. Every shape is original art drawn in code: no names, faces, logos, album art or lyrics.
#
# Painters are written in "design units" of a 320 x 512 face (S = texels per design unit).

TR_SCALE = 20
TR_FRAMES = 20
TR_CYCLE = 18


def tr_ramp(stops, n):
    """n colours evenly along a gradient through the hex `stops`."""
    c = np.stack([hexc(s)[:3] for s in stops])
    out = []
    for i in range(n):
        f = i / max(n - 1, 1) * (len(stops) - 1)
        k = min(int(f), len(stops) - 2)
        out.append(c[k] * (1 - (f - k)) + c[k + 1] * (f - k))
    return out


def tr_frame(cv, cycle=TR_CYCLE, frames=TR_FRAMES):
    """(t: 0..1 through the cycle, k: the event frame (0 none, 1, 2, ...)) for this frame."""
    k = int(round(cv.phase * frames)) % frames
    if k < cycle:
        return k / cycle, 0
    return (k - cycle) / cycle, k - cycle + 1


def tr_setup(cv):
    y, x = cv.grid()
    X, Y = x + 0.5, y + 0.5
    S = cv.w / 320.0
    return X, Y, S


class TrGlow:
    """The glow layer (emissive.png) built up while painting: the brightest wins."""

    def __init__(self, cv):
        self.a = np.zeros((cv.h, cv.w), np.float32)
        self.c = np.zeros((cv.h, cv.w, 3), np.float32)

    def __call__(self, a, col):
        a = np.clip(a, 0, 1)
        c = hexc(col)[:3] if isinstance(col, str) else np.asarray(col, np.float32)[:3]
        more = a > self.a
        self.c[more] = c
        self.a[more] = a[more]

    def out(self, cv):
        cv.em[..., :3] = self.c
        cv.em[..., 3] = self.a


def tr_lay(rgb, a, col):
    evc_lay(rgb, a, col)


def tr_add(rgb, a, col):
    """Adds light: colour `col` times a."""
    c = hexc(col)[:3] if isinstance(col, str) else np.asarray(col, np.float32)[:3]
    rgb += np.clip(a, 0, None)[..., None] * c


def tr_vgrad(Y, S, stops, y0, y1):
    """A vertical gradient through `stops` from design row y0 to y1, as an rgb array (smooth: mc_crisp bands it)."""
    v = np.clip((Y / S - y0) / (y1 - y0), 0, 1)
    c = np.stack([hexc(s)[:3] for s in stops])
    f = v * (len(stops) - 1)
    k = np.minimum(f.astype(np.int32), len(stops) - 2)
    w = (f - k)[..., None]
    return c[k] * (1 - w) + c[k + 1] * w


def tr_stars(cv, X, Y, S, t, rgb, glow, seed, n, y0, y1, cols, keep=None, big=0.12):
    """Twinkling stars: pixel dots, the big ones with a little cross; each twinkles 1-3 times a cycle."""
    rng = np.random.default_rng(seed)
    for _ in range(n):
        sx, sy = rng.random() * 320, y0 + rng.random() * (y1 - y0)
        ph, m = rng.random(), int(rng.integers(1, 4))
        b = 0.5 + 0.5 * math.cos(math.tau * (m * t + ph))
        isbig = rng.random() < big
        col = cols[int(rng.integers(len(cols)))]
        px, py = sx * S, sy * S
        r = (1.2 if isbig else 0.7) * max(S, 0.75)
        d = np.maximum(np.abs(X - px), np.abs(Y - py))
        dot = (d < r) * (0.35 + 0.65 * b)
        if keep is not None:
            dot = dot * keep[min(int(py), cv.h - 1), min(int(px), cv.w - 1)]
        tr_lay(rgb, dot, col)
        glow(dot * 0.9, col)
        if isbig and b > 0.55:
            arm = (((np.abs(X - px) < 0.6) & (np.abs(Y - py) < 4.5 * S * b)) |
                   ((np.abs(Y - py) < 0.6) & (np.abs(X - px) < 4.5 * S * b))) * (b - 0.4)
            if keep is not None:
                arm = arm * keep[min(int(py), cv.h - 1), min(int(px), cv.w - 1)]
            tr_lay(rgb, arm, col)
            glow(arm * 0.8, col)


# ---- butterflies: an implicit shape in local units (1 = half the wingspan), so wing colour can follow the distance from
# the body, the border and the veins; `open` squeezes the wings across (1 flat open, ~0.1 edge on) as they beat.

def _tr_ell(x, y, cx, cy, a, b, ang):
    ca, sa = math.cos(ang), math.sin(ang)
    dx, dy = x - cx, y - cy
    xr, yr = dx * ca + dy * sa, -dx * sa + dy * ca
    return (np.sqrt((xr / a) ** 2 + (yr / b) ** 2) - 1) * min(a, b)


def tr_butterfly(X, Y, cx, cy, size, open_, rot=0.0):
    """Masks of one butterfly centred on (cx, cy) texels, `size` texels to each wing tip. Returns None when it misses
    the face, else (window slices, dict of float masks: wing, fore, hind, body, border, vein, eye, rr)."""
    h, w = X.shape
    r = size * 1.25 + 2
    y0, y1 = max(0, int(cy - r)), min(h, int(cy + r) + 1)
    x0, x1 = max(0, int(cx - r)), min(w, int(cx + r) + 1)
    if y0 >= y1 or x0 >= x1:
        return None
    sl = (slice(y0, y1), slice(x0, x1))
    dx, dy = (X[sl] - cx) / size, (Y[sl] - cy) / size
    ca, sa = math.cos(rot), math.sin(rot)
    lx, ly = dx * ca + dy * sa, -dx * sa + dy * ca
    op = max(open_, 0.08)
    ax = np.abs(lx) / op
    fore = _tr_ell(ax, ly, 0.5, -0.26, 0.56, 0.33, -0.42)
    hind = _tr_ell(ax, ly, 0.36, 0.3, 0.4, 0.3, 0.55)
    wing_d = np.minimum(fore, hind)
    px = 1.0 / size                                   # one texel in local units
    aa = lambda d, k=1.0: np.clip(0.5 - d / (px * k * max(op, 0.35)), 0, 1)
    wing = aa(wing_d)
    body_d = _tr_ell(lx, ly, 0, 0.04, 0.055 + px * 0.6, 0.4, 0)
    body = np.clip(0.5 - body_d / px, 0, 1)
    border = wing * np.clip(1 - (-wing_d) / 0.07, 0, 1)
    ang = np.arctan2(ly, ax + 1e-6)
    rr = np.sqrt(ax ** 2 + ly ** 2)
    vein = wing * (np.abs(np.sin(ang * 6.0 + rr * 1.5)) < 0.09 + px * 2) * (rr > 0.18) * (1 - border)
    eye = wing * np.clip(1 - np.sqrt((ax - 0.42) ** 2 + (ly - 0.34) ** 2) / 0.1, 0, 1)
    # antennae: two short arcs off the head
    ant = np.zeros_like(wing)
    for sg in (-1, 1):
        ex = sg * (0.06 + 0.22 * np.clip(-(ly + 0.38) / 0.4, 0, 1) ** 1.3)
        on = (ly < -0.36) & (ly > -0.8)
        ant = np.maximum(ant, on * np.clip(1 - np.abs(lx - ex) / (px * 0.9), 0, 1))
    return sl, {"wing": wing, "fore": aa(fore), "hind": aa(hind), "body": np.maximum(body, ant), "border": border,
                "vein": vein, "eye": eye, "rr": rr, "open": op, "ax": ax, "ly": ly, "lx": lx, "wing_d": wing_d}


def tr_draw_butterfly(rgb, glow, X, Y, cx, cy, size, open_, rot, inner, outer, edge="#120624", alpha=1.0,
                      glow_k=0.8, spots="#ffffff"):
    """Paints a glowing butterfly: wings from `inner` (by the body) to `outer` (tips), a dark border with white dots,
    fine veins, the body dark; the wings dim a little as they turn edge on."""
    b = tr_butterfly(X, Y, cx, cy, size, open_, rot)
    if b is None:
        return
    sl, m = b
    sub = rgb[sl]
    ci, co = hexc(inner)[:3], hexc(outer)[:3]
    f = np.clip(m["rr"] / 0.95, 0, 1)[..., None]
    shade = 0.78 + 0.22 * min(1.0, m["open"] * 1.4)
    col = (ci * (1 - f) + co * f) * shade
    a = m["wing"][..., None] * alpha
    sub[...] = sub * (1 - a) + col * a
    tr_lay(sub, m["vein"] * 0.55 * alpha, edge)
    tr_lay(sub, m["border"] * alpha, edge)
    dots = m["border"] * (np.abs(np.sin(m["rr"] * 34)) > 0.82) * (m["rr"] > 0.55)
    tr_lay(sub, dots * 0.9 * alpha, spots)
    tr_lay(sub, m["body"] * alpha, edge)
    g = np.zeros(X.shape, np.float32)
    g[sl] = m["wing"] * (1 - m["border"]) * glow_k * alpha * shade
    gc = np.zeros(X.shape + (3,), np.float32)
    gc[sl] = col
    more = g > glow.a
    glow.c[more] = gc[more]
    glow.a[more] = g[more]


# ---- hearts: a parametric heart polygon in local units (half-width ~0.95, notch at y -0.29, tip at y 1), a zig-zag crack
# down the middle, and the two halves drawn moved and turned on their own.

def tr_heart_pts(n=96):
    pts = []
    for i in range(n):
        a = math.tau * i / n
        pts.append((16 * math.sin(a) ** 3 / 17.0, -(13 * math.cos(a) - 5 * math.cos(2 * a) - 2 * math.cos(3 * a)
                                                     - math.cos(4 * a)) / 17.0 + 0.0))
    return pts


TR_CRACK = [(0.0, -1.3), (0.0, -0.4), (0.07, -0.16), (-0.06, 0.06), (0.08, 0.27), (-0.05, 0.5), (0.05, 0.72), (-0.02, 0.9),
            (0.0, 1.2)]


def tr_xf(pts, cx, cy, size, rot=0.0, dx=0.0, dy=0.0):
    ca, sa = math.cos(rot), math.sin(rot)
    return [(cx + dx + (x * ca - y * sa) * size, cy + dy + (x * sa + y * ca) * size) for x, y in pts]


def tr_heart_halves(cv, cx, cy, size, gap=0.0, tilt=0.0, lift=0.0):
    """(left, right) anti-aliased masks of a heart cracked in two, each half pushed `gap` texels out and tipped `tilt`
    radians away from the crack (their bottoms stay near)."""
    H = tr_heart_pts()
    L = TR_CRACK + [(-2, 1.2), (-2, -1.3)]
    R = TR_CRACK + [(2, 1.2), (2, -1.3)]
    out = []
    for sg, reg in ((-1, L), (1, R)):
        piv = (0.0, 0.9)
        rot = -sg * tilt
        hp = [(x - piv[0], y - piv[1]) for x, y in H]
        rp = [(x - piv[0], y - piv[1]) for x, y in reg]
        a = evc_poly_mask(cv, [tr_xf(hp, cx, cy + piv[1] * size, size, rot, sg * gap, -lift)])
        b = evc_poly_mask(cv, [tr_xf(rp, cx, cy + piv[1] * size, size, rot, sg * gap, -lift)])
        out.append(a * b)
    return out[0], out[1]


def tr_heart(cv, cx, cy, size, rot=0.0):
    return evc_poly_mask(cv, [tr_xf(tr_heart_pts(), cx, cy, size, rot)])


def tr_heart_shade(X, Y, cx, cy, size, deep, mid, hi):
    """Glassy shading inside a heart centred (cx, cy): dark at the bottom tip, lit up top left."""
    lx, ly = (X - cx) / size, (Y - cy) / size
    v = np.clip(0.5 - 0.5 * ly - 0.2 * lx, 0, 1)
    c = np.stack([hexc(s)[:3] for s in (deep, mid, hi)])
    f = v * 2
    k = np.minimum(f.astype(np.int32), 1)
    w = (f - k)[..., None]
    return c[k] * (1 - w) + c[k + 1] * w


# ---- a 5 x 7 pixel font for on-screen-display text (VHS counters and the like)

TR_FONT = {
    "0": ["01110", "10001", "10011", "10101", "11001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00010", "00100", "01000", "11111"],
    "9": ["01110", "10001", "10001", "01111", "00001", "00010", "01100"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    ":": ["00000", "00100", "00100", "00000", "00100", "00100", "00000"],
    "P": ["11110", "10001", "10001", "11110", "10000", "10000", "10000"],
    "L": ["10000", "10000", "10000", "10000", "10000", "10000", "11111"],
    "A": ["01110", "10001", "10001", "11111", "10001", "10001", "10001"],
    "Y": ["10001", "10001", "01010", "00100", "00100", "00100", "00100"],
    "S": ["01111", "10000", "10000", "01110", "00001", "00001", "11110"],
    "M": ["10001", "11011", "10101", "10101", "10001", "10001", "10001"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "C": ["01110", "10001", "10000", "10000", "10000", "10001", "01110"],
    "R": ["11110", "10001", "10001", "11110", "10100", "10010", "10001"],
    "D": ["11100", "10010", "10001", "10001", "10001", "10010", "11100"],
    ">": ["10000", "11000", "11100", "11110", "11100", "11000", "10000"],
    " ": ["00000"] * 7,
    "*": ["00000", "01010", "11111", "11111", "01110", "00100", "00000"],      # a little heart
}


def tr_osd(cv, text, x0, y0, px):
    """A mask of `text` in the 5 x 7 pixel font, top left at (x0, y0) texels, each font pixel px texels."""
    m = np.zeros((cv.h, cv.w), np.float32)
    x = x0
    for ch in text:
        g = TR_FONT.get(ch, TR_FONT[" "])
        for r, row in enumerate(g):
            for c, bit in enumerate(row):
                if bit == "1":
                    ya, xa = int(round(y0 + r * px)), int(round(x + c * px))
                    m[ya:ya + max(1, int(round(px))), xa:xa + max(1, int(round(px)))] = 1
        x += 6 * px
    return m


# ---- the lining every tribute cape shares (in its own colours): quilted satin with a butterfly embroidered big in the
# middle and a small cracked-heart label under the collar.

def tr_lining(top, bottom, quilt, thread, thread_hi):
    base = lining_hd(top, bottom, quilt)

    def p(cv):
        base(cv)
        X, Y, S = tr_setup(cv)
        rgb = cv.arr[..., :3]
        dummy = TrGlow(cv)
        tr_draw_butterfly(rgb, dummy, X, Y, cv.w / 2, cv.h * 0.5, 120 * S, 1.0, 0.0, thread, thread_hi, edge=bottom,
                          spots=thread_hi)
        # satin-stitch hatching over the embroidery
        b = tr_butterfly(X, Y, cv.w / 2, cv.h * 0.5, 120 * S, 1.0, 0.0)
        if b:
            sl, m = b
            st = (((X[sl] + Y[sl] * 0.6) % (4 * S + 1)) < 1.0) * m["wing"] * (1 - m["border"])
            tr_lay(rgb[sl], st * 0.35, bottom)
        cv.arr[..., :3] = rgb
        # the maker's label re-woven dark, a cracked heart sewn on it
        lab = (np.abs(cv.arr[..., :3] - hexc("#efe6d2")[:3]).sum(-1) < 0.35)
        if lab.any():
            ys_, xs_ = np.nonzero(lab)
            y0, y1, x0, x1 = ys_.min(), ys_.max(), xs_.min(), xs_.max()
            box = (Y >= y0) & (Y <= y1 + 1) & (X >= x0) & (X <= x1 + 1)
            put(cv, box, bottom)
            put(cv, box & ~(nshift(box, 1, 0) & nshift(box, -1, 0) & nshift(box, 0, 1) & nshift(box, 0, -1)), thread)
            l, r = tr_heart_halves(cv, (x0 + x1) / 2 + 0.5, (y0 + y1) / 2 - (y1 - y0) * 0.18, (y1 - y0) * 0.42,
                                   gap=0.6 * S, tilt=0.1)
            for half in (l, r):
                put(cv, half > 0.5, thread_hi)
    return p


def tr_painter(outer, pal, em_pal, trim):
    def p(cv):
        cv.arr[...] = 0
        cv.arr[..., 3] = 1
        outer(cv)
        mc_crisp(cv, pal, edge=0.12, em_cols=em_pal, alpha=False)
        mc_cape_trim(cv, *trim)
    return p


def tr_order(event_frames, spot=1):
    """Plays the cycle three times a loop, the event (frames TR_CYCLE..) slipped in once in place of cycle frames
    0..len-1 of the second pass."""
    ev = [{"index": TR_CYCLE + i, "time": 2} for i in range(event_frames)]
    return list(range(TR_CYCLE)) + ev + list(range(event_frames, TR_CYCLE)) + list(range(TR_CYCLE))


def tr_item(id_, name, desc, painter, lining, order, frametime=2, interpolate=False, frames=None, scale=None):
    item(id_, name, "CAPE", "SPECIAL", 0, desc, cape_bones_hd(painter, lining), layout=CAPE_HD, view=CAPE_VIEW,
         animation={"frames": frames or TR_FRAMES, "frametime": frametime, "interpolate": interpolate,
                    "scale": scale or TR_SCALE,
                    "order": order},
         physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
    W3_CAPES.append(id_)


def tr_polyline(cv, pts, width, ss=4):
    im = Image.new("L", (cv.w * ss, cv.h * ss), 0)
    d = ImageDraw.Draw(im)
    d.line([(x * ss, y * ss) for x, y in pts], fill=255, width=max(1, int(width * ss)), joint="curve")
    for x, y in pts:
        r = width * ss / 2
        d.ellipse((x * ss - r, y * ss - r, x * ss + r, y * ss + r), fill=255)
    return np.asarray(im.resize((cv.w, cv.h), Image.BOX), np.float32) / 255.0
