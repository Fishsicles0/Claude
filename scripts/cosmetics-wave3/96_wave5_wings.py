# ---------------------------------------------------------------------------------------------- wave 5: wings (Evade 3.9)
# Twenty of the wings shared one feathered outline and only differed in colour. These have outlines of their own: a real
# luna moth, glassy fae wings, a machine, koi fins, a fan of floating swords and stained glass. Each is a few lobes drawn in
# wing units (u out from the shoulder, y the model's own) on flat planes standing clear of the head; the lower lobes ride
# the upper ones and trail the beat. 8 frames at 8 texels per unit, like the other animated wings.

W5_WING_ANIM = dict(W3_WING_ANIM, frames=8, frametime=3.6)


def w5_spline(pts, n=10):
    """A smooth closed outline through pts (Catmull-Rom)."""
    out, k = [], len(pts)
    for i in range(k):
        p0, p1, p2, p3 = (np.array(pts[(i + d) % k], np.float64) for d in (-1, 0, 1, 2))
        for j in range(n):
            t = j / n
            q = 0.5 * (2 * p1 + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (3 * p1 - p0 - 3 * p2 + p3) * t ** 3)
            out.append((float(q[0]), float(q[1])))
    return out


def w5_plane(z, polys, painter, pad=0.6):
    """A wing plane just big enough for polys (lists of (u, y)); painter(F) draws on a GwFace."""
    pts = [p for poly in polys for p in poly]
    u0, y0 = math.floor(min(p[0] for p in pts) - pad), math.floor(min(p[1] for p in pts) - pad)
    w = math.ceil(max(p[0] for p in pts) + pad) - u0
    h = math.ceil(max(p[1] for p in pts) + pad) - y0
    return Cube((AW_PIVOT[0] - u0 - w, y0, z), (w, h, 0), gw_plane(y0, u0, painter))


def w5_wing(id, name, desc, bones, extra=(), view=None):
    item(id, name, "WINGS", "SPECIAL", 0, desc, aw_pair(bones) + list(extra), view=view or GW_VIEW, animation=W5_WING_ANIM)


def w5_u(pivot):
    """A bone pivot from wing units (u, y, z)."""
    return (AW_PIVOT[0] - pivot[0], pivot[1], pivot[2])


def w5_cells(F, seeds, stretch=1.0):
    """Voronoi cells over the plane in wing units: (cell index, distance to the nearest border)."""
    P2 = np.stack([(F.U - s[0]) ** 2 + ((F.Y - s[1]) * stretch) ** 2 for s in seeds], -1)
    o = np.argsort(P2, -1)[..., :2]
    d = np.sqrt(np.take_along_axis(P2, o, -1))
    return o[..., 0], (d[..., 1] - d[..., 0]) / 2


def w5_scatter(poly, step, seed, jitter=0.32):
    """Seeds on a jittered hex grid over a polygon's box (steady cell sizes, no slivers)."""
    rng = np.random.default_rng(seed)
    us, ys = [p[0] for p in poly], [p[1] for p in poly]
    out, row, y = [], 0, min(ys) - step
    while y < max(ys) + step:
        u = min(us) - step + (row % 2) * step / 2
        while u < max(us) + step:
            out.append((u + rng.uniform(-1, 1) * jitter * step, y + rng.uniform(-1, 1) * jitter * step))
            u += step
        y += step * 0.86
        row += 1
    return out


def w5_line_dist(F, pts):
    """Distance in wing units from every texel to a polyline (and how far along it the nearest point is, 0..1)."""
    d = np.full(F.U.shape, 1e9, np.float32)
    al = np.zeros_like(d)
    seg = [math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(pts, pts[1:])]
    run, tot = 0.0, sum(seg)
    for (x0, y0), (x1, y1), L in zip(pts, pts[1:], seg):
        k = np.clip(((F.U - x0) * (x1 - x0) + (F.Y - y0) * (y1 - y0)) / max(L * L, 1e-6), 0, 1)
        e = np.hypot(F.U - (x0 + k * (x1 - x0)), F.Y - (y0 + k * (y1 - y0)))
        near = e < d
        al[near] = ((run + k * L) / tot)[near]
        d = np.minimum(d, e)
        run += L
    return d, al


def w5_thorax(cols, line, glow=None, h=8, w=2, d=3):
    """The insect body between the lobes: soft segments, optionally lit by a pulse running down it."""
    def fn(cv, face, ph):
        t = cv.yy() if face not in ("top", "bottom") else np.zeros((cv.h, cv.w)) + 0.2
        seg = np.abs(((t * h / 1.6) % 1) - 0.5) * 2
        side = np.abs(cv.xx() - 0.5) * 2
        cv.arr[:] = bands(np.clip(0.15 + seg * 0.45 + side * 0.3, 0, 0.999), cols, 0.35)
        if glow is None:
            return None
        p = np.exp(-(((t - ph * 1.5 + 0.25) / 0.12) ** 2))
        cv.arr[..., :3] = mix(cv.arr[..., :3], hexc(glow)[:3], (p * 0.7)[..., None])
        return p * 0.8
    return Bone("thorax", "body", (0, 3, 2.5), cubes=[Cube((-w / 2, 0, 2), (w, h, d), w3_anim_box(fn, line))])


W5_Z = 4.6                     # the lobes stand on a thorax, clear of the back of the head
W5_HINGE = (0.0, 3.0, W5_Z)


# ---- Luna Moth: one broad swept lobe with a maroon leading edge and an eye-spot, one lower lobe drawn out in a long
# curling tail

LUNA_UP = w5_spline([(0.2, 2.2), (2.6, -3.2), (8.0, -7.8), (14.0, -10.0), (19.4, -10.2), (18.8, -7.2), (16.2, -3.4),
                     (14.6, 0.2), (10.4, 3.4), (5.0, 4.6), (1.0, 4.6)])
LUNA_LO = w5_spline([(0.2, 3.2), (4.6, 3.6), (9.4, 4.4), (12.0, 7.4), (11.4, 11.0), (9.0, 14.0), (8.2, 18.0), (9.4, 21.6),
                     (11.6, 24.2), (10.6, 25.8), (7.8, 24.2), (5.8, 20.2), (5.2, 15.8), (3.6, 12.0), (1.0, 8.4)])
LUNA = ["#f2ffe2", "#d3f7b4", "#aee88c", "#86d070", "#5fae5c"]


def luna_lobe(poly, root, eye, edge=None):
    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(poly)
        r = np.hypot(F.U - root[0], F.Y - root[1])
        a = np.arctan2(F.Y - root[1], F.U - root[0])
        n = pnoise(cv.h, cv.w, 5.0, 961, octaves=3)
        # a slow breath of moonlight crosses the wing once a loop
        moon = np.exp(-(((r / 20 - (ph * 1.7 - 0.35)) / 0.13) ** 2))
        col = bands(np.clip(0.16 + r / 30 + (n - 0.5) * 0.35 - moon * 0.32, 0, 0.999), LUNA, 0.4)
        put(cv, grow(m) & ~m, "#24421f")
        cv.arr[m] = col[m]
        # veins fan from the shoulder, thin and only a shade darker
        fan = np.abs((((a + 1.4) * 5.2) % 1) - 0.5) * r / 5.2
        vein = m & (fan < 0.075) & (r > 2.5)
        cv.arr[vein, :3] = mix(cv.arr[vein, :3], hexc("#4f9a52")[:3], 0.6)
        rim = m & ~grow(~m, 3)
        rim = m & ~rim
        cv.arr[rim, :3] = mix(cv.arr[rim, :3], hexc("#f7ffd9")[:3], 0.7)
        if edge is not None:
            d, al = w5_line_dist(F, edge)
            put(cv, m & (d < 0.75), "#6d2348")
            put(cv, m & (d < 0.42), "#b04a78")
        pulse = 0.5 + 0.5 * math.cos(ph * math.tau)
        g = moon * m * 0.35
        ex, ey, er = eye
        q = np.hypot((F.U - ex) * 0.86, F.Y - ey)
        for rad, c in ((1.0, "#6d2348"), (0.82, "#ffd873"), (0.58, "#3a1430"), (0.34, "#fff6cf")):
            put(cv, m & (q < er * rad), c)
        lamp = (q < er * 0.82) & (q >= er * 0.58) | (q < er * 0.34)
        g = np.where(lamp, 0.25 + 0.75 * pulse, np.where(q < er, 0, g))
        em_rgb(cv, cv.arr, np.clip(g * m, 0, 1).astype(np.float32))
    return paint


def luna_wings():
    lead = [(0.2, 2.2), (2.6, -3.2), (8.0, -7.8), (14.0, -10.0), (19.2, -10.2)]
    up = Bone("wing_r", "body", w5_u(W5_HINGE), cubes=[
        w5_plane(W5_Z, [LUNA_UP], luna_lobe(LUNA_UP, (0, 3), (10.6, -3.4, 1.9), w5_spline(lead + lead[::-1][1:-1])[:44]))],
        anim=wing_anim(24, 15, 1.1))
    lo = Bone("tail_r", "body", w5_u((1.0, 5.0, W5_Z)), cubes=[
        w5_plane(W5_Z - 0.3, [LUNA_LO], luna_lobe(LUNA_LO, (0, 4), (7.6, 8.4, 1.5)))],
        anim={"type": "wing_tip", "side": 1, "base": 3, "amp": 7, "speed": 1.1}, parent="wing_r")
    return [up, lo]


w5_wing("luna_moth_wings", "Luna Moth Wings",
        "A true luna moth: broad pale-green wings with long curling tails, moonlight washing over them while the gold "
        "eye-spots slowly glow and fade.",
        luna_wings(), [w5_thorax(["#ffffff", "#ece6d2", "#c9c0a2", "#9a9274"], "#5a5440")])


# ---- Fae Wings: four slim panes like a dragonfly's, clear and iridescent, a net of gold veins that light runs through

FAE_UP = w5_spline([(0.3, 2.4), (4.6, -2.2), (10.4, -7.4), (16.4, -10.8), (20.6, -11.4), (21.6, -9.2), (19.0, -5.2),
                    (13.4, -0.6), (7.0, 2.6), (2.0, 3.8)])
FAE_LO = w5_spline([(0.3, 3.6), (5.4, 3.0), (11.4, 4.4), (16.4, 7.8), (18.2, 11.0), (16.6, 12.6), (12.0, 11.8), (6.4, 9.0),
                    (2.0, 6.2)])
FAE_HUES = ["#8dfbd0", "#7ff0f2", "#9fd0ff", "#c9b6ff", "#ffc2ee", "#ffe6b0"]


def fae_pane(poly, axis, seed):
    seeds = w5_scatter(poly, 1.75, seed)

    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(poly)
        _, bd = w5_cells(F, seeds)
        d, al = w5_line_dist(F, axis)
        film = (al * 1.1 + d * 0.09 + 0.12 * np.sin(F.U * 0.9 + F.Y * 0.7) - ph) % 1.0
        k = np.clip((film * 6).astype(int), 0, 5)
        cv.arr[m] = palette(k, FAE_HUES)[m]
        cv.arr[m, 3] = 0.46
        light = np.exp(-((((al - ph * 1.4 + 0.2)) / 0.1) ** 2))
        vein = m & ((bd < 0.085) | (d < 0.2))
        put(cv, vein, "#e9c46a")
        cv.arr[vein, :3] = mix(cv.arr[vein, :3], hexc("#fffbe6")[:3], np.clip(light, 0, 1)[vein][:, None])
        edge = m & grow(~m, 1)
        put(cv, edge, "#fff1b8")
        g = np.where(edge, 0.55, np.where(vein, 0.3 + 0.7 * light, 0.12 + 0.2 * light)) * m
        em_rgb(cv, cv.arr, g.astype(np.float32))
    return paint


def fae_dragonfly():
    up = Bone("wing_r", "body", w5_u(W5_HINGE), cubes=[
        w5_plane(W5_Z + 0.2, [FAE_UP], fae_pane(FAE_UP, [(0.4, 2.8), (9.5, -4.6), (20.8, -10.4)], 41))],
        anim=wing_anim(22, 20, 3.0))
    lo = Bone("low_r", "body", w5_u((0.0, 5.0, W5_Z)), cubes=[
        w5_plane(W5_Z - 0.2, [FAE_LO], fae_pane(FAE_LO, [(0.4, 4.6), (9.0, 6.2), (17.2, 11.4)], 42))],
        anim=dict(wing_anim(22, 20, 3.0), phase=0.16))
    return [up, lo]


w5_wing("fae_wings", "Fae Wings",
        "Four slim panes of clear fairy glass that shimmer from mint to rose, light racing out through their gold veins.",
        fae_dragonfly(), [w5_thorax(["#eafff2", "#8fe6b4", "#3f9f74", "#1f5a48"], "#123528", glow="#fff1b8", w=2)])


# ---- Stained Glass Wings: a cathedral window cut in the shape of wings, jewel panes in black lead, sunlight crossing them

GLASS_UP = w5_spline([(0.3, 2.6), (2.4, -3.0), (6.6, -7.6), (12.4, -10.6), (19.6, -12.0), (18.8, -6.6), (16.8, -1.6),
                      (12.6, 2.6), (6.6, 4.6), (1.4, 4.8)], 8)
GLASS_LO = w5_spline([(0.3, 4.0), (5.4, 4.8), (11.4, 5.4), (15.4, 8.8), (15.0, 13.6), (11.6, 17.4), (9.8, 21.0), (7.8, 16.6),
                      (4.4, 12.6), (1.4, 8.4)], 8)
GLASS = [("#ff5a64", "#a3122f"), ("#ffb347", "#c4620c"), ("#ffe57a", "#c99412"), ("#59d98c", "#0f7a4c"), ("#5bc4ff", "#1660b8"),
         ("#9a86ff", "#4a2bb0"), ("#ff8fd0", "#a82a78")]


def glass_lobe(poly, root, rings, spokes, turn, seed):
    """Panes set in rings round the shoulder (like a rose window): each ring split by spokes, offset ring to ring."""
    rng = np.random.default_rng(seed)
    pick = rng.permutation(70) % len(GLASS)

    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(poly)
        r = np.hypot(F.U - root[0], F.Y - root[1])
        a = np.arctan2(F.Y - root[1], F.U - root[0]) + turn
        ring = np.searchsorted(np.array(rings), r.ravel()).reshape(r.shape)
        near_ring = np.min([np.abs(r - q) for q in rings], 0)
        n = np.maximum(3, (np.array([spokes] * (len(rings) + 1)) + np.arange(len(rings) + 1) * 2))[ring]
        cell = a / math.pi * n + ring * 0.5
        near_spoke = np.abs(cell - np.round(cell)) / n * math.pi * r
        idx = pick[(np.floor(cell).astype(int) * 3 + ring * 11) % 70]
        hi = np.array([hexc(c[0]) for c in GLASS], np.float32)[idx]
        lo = np.array([hexc(c[1]) for c in GLASS], np.float32)[idx]
        lead_d = np.minimum(near_ring, near_spoke)
        wob = pnoise(cv.h, cv.w, 6.0, 971, octaves=3)
        k = levels(np.clip(0.25 + lead_d * 0.5 + (wob - 0.5) * 0.8, 0, 0.999), 4, 0.3) / 3
        col = mix(lo, hi, k[..., None])
        beam = np.exp(-(((F.U + F.Y * 0.55 + 14) / 40 - (ph * 1.5 - 0.25)) / 0.075) ** 2)
        col[..., :3] = mix(col[..., :3], np.ones(3, np.float32), (levels(np.clip(beam, 0, 0.999), 4, 0.3) / 3 * 0.6)[..., None])
        cv.arr[m] = col[m]
        cv.arr[m, 3] = 0.86
        lead = m & ((lead_d < 0.2) | grow(~m, 3))
        put(cv, lead, "#17151d")
        put(cv, lead & lit_rim(lead, 1), "#4c4858")
        put(cv, grow(m) & ~m, "#0b0a10")
        g = np.where(lead, 0, 0.3 + 0.25 * k + 0.45 * beam) * m
        em_rgb(cv, cv.arr, np.clip(g, 0, 1).astype(np.float32))
    return paint


def glass_wings():
    up = Bone("wing_r", "body", w5_u(W5_HINGE), cubes=[
        w5_plane(W5_Z, [GLASS_UP], glass_lobe(GLASS_UP, (-0.5, 4.0), (4.4, 9.2, 14.6, 19.6), 9, 0.1, 7))],
        anim=wing_anim(24, 11, 1.2))
    lo = Bone("low_r", "body", w5_u((1.0, 5.0, W5_Z)), cubes=[
        w5_plane(W5_Z - 0.3, [GLASS_LO], glass_lobe(GLASS_LO, (-0.5, 3.6), (4.0, 8.4, 13.0, 17.4), 9, 0.3, 8))],
        anim={"type": "wing_tip", "side": 1, "base": 3, "amp": 6, "speed": 1.2}, parent="wing_r")
    return [up, lo]


w5_wing("stained_glass_wings", "Stained Glass Wings",
        "A cathedral window in the shape of wings: jewel-coloured panes set in black lead, sunlight sweeping through them.",
        glass_wings(), [w5_thorax(["#5a5668", "#34313f", "#1d1b25", "#121017"], "#08070b", w=2)])


# ---- Koi Fin Wings: the long silk fins of a butterfly koi, white and orange, rippling as if you were under water

KOI_UP = [(0.3, 2.6), (3.0, -3.4), (8.0, -7.6), (14.0, -9.6), (20.2, -9.0), (18.0, -5.4), (20.6, -2.0), (17.2, 0.4), (18.4, 4.2),
          (14.0, 4.2), (12.6, 7.2), (8.4, 5.6), (3.8, 5.6)]
KOI_LO = [(0.3, 3.8), (5.0, 4.4), (10.0, 6.4), (14.2, 10.6), (12.0, 12.2), (13.6, 16.6), (10.2, 16.4), (10.4, 21.4), (6.8, 17.8),
          (4.6, 12.8), (1.4, 8.6)]


def koi_poly(pts, root, ph, seed):
    """The fin's outline at this phase: the free edge ripples, the root holds still."""
    out = []
    for i, (u, y) in enumerate(pts):
        k = np.clip((math.hypot(u - root[0], y - root[1]) - 6) / 12, 0, 1)
        w = math.sin(ph * math.tau + i * 1.9 + seed) * 0.75 * k
        out.append((u + w * 0.35, y + w))
    return w5_spline(out, 8)


def koi_fin(pts, root, seed):
    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(koi_poly(pts, root, ph, seed))
        r = np.hypot(F.U - root[0], F.Y - root[1])
        a = np.arctan2(F.Y - root[1], F.U - root[0])
        wave = np.sin(r * 0.62 - ph * math.tau + a * 2.4)
        patch = pnoise(cv.h, cv.w, 2.2, 981 + seed, octaves=3) + 0.16 * np.exp(-((r - 4) / 5) ** 2)
        base = bands(np.clip(0.34 + r / 60 - wave * 0.2, 0, 0.999), ["#ffffff", "#fff3ea", "#ffe0cf", "#f6bfa8"], 0.4)
        red = bands(np.clip(0.42 + r / 70 - wave * 0.26, 0, 0.999), ["#ffc27a", "#ff8f3d", "#f4611e", "#c73a12"], 0.4)
        col = np.where((patch > 0.545)[..., None], red, base)
        put(cv, grow(m) & ~m, "#8f2c12")
        cv.arr[m] = col[m]
        free = np.clip((r - 8) / 12, 0, 1)
        cv.arr[m, 3] = (np.round((0.96 - 0.4 * free) * 8) / 8)[m]
        bend = a + 0.05 * np.sin(r * 0.5 - ph * math.tau)
        ray = m & (np.abs(((bend * 7.6) % 1) - 0.5) * r / 7.6 < 0.07 + 0.02 * free) & (r > 2)
        cv.arr[ray, :3] = mix(cv.arr[ray, :3], hexc("#a63a1c")[:3], 0.55)
        cv.arr[ray, 3] = 0.95
        crest = m & (wave > 0.86)
        cv.arr[crest & ~ray, :3] = mix(cv.arr[crest & ~ray, :3], np.ones(3, np.float32), 0.5)
        em_rgb(cv, cv.arr, (m * (0.1 + 0.22 * np.clip(wave, 0, 1))).astype(np.float32))
    return paint


def koi_wings():
    grown = lambda pts, root, s: [koi_poly(pts, root, k / 8, s) for k in range(8)]
    up = Bone("wing_r", "body", w5_u(W5_HINGE), cubes=[
        w5_plane(W5_Z, grown(KOI_UP, (-0.5, 3.4), 1), koi_fin(KOI_UP, (-0.5, 3.4), 1))], anim=wing_anim(26, 13, 0.8))
    lo = Bone("low_r", "body", w5_u((1.0, 5.0, W5_Z)), cubes=[
        w5_plane(W5_Z - 0.3, grown(KOI_LO, (-0.5, 3.4), 4), koi_fin(KOI_LO, (-0.5, 3.4), 4))],
        anim={"type": "wing_tip", "side": 1, "base": 4, "amp": 9, "speed": 0.8}, parent="wing_r")
    return [up, lo]


def koi_body_fn(cv, face, ph):
    y, x = cv.grid()
    sc = ((x // 4 + (y // 4) % 2 * 0.5) % 1 > 0.4)
    n = pnoise(cv.h, cv.w, 2.0, 985 + len(face), octaves=2)
    cv.arr[:] = np.where((n > 0.5)[..., None], bands(cv.yy() * 0.9, ["#ff8f3d", "#f4611e", "#c73a12"], 0.3),
                         bands(cv.yy() * 0.9, ["#ffffff", "#ffeee4", "#f6cbb8"], 0.3))
    arc = ((y % 4) == 3) & (((x + (y // 4) % 2 * 2) % 4) != 1)
    cv.arr[arc, :3] *= 0.84
    return None


w5_wing("koi_fin_wings", "Koi Fins",
        "The long silk fins of a butterfly koi, white splashed with orange, rippling as though you were always under water.",
        koi_wings(), [Bone("thorax", "body", (0, 3, 2.5), cubes=[Cube((-1, 0, 2), (2, 8, 3), w3_anim_box(koi_body_fn, "#7a2410"))])])


# ---- Mecha Wings: a real machine: a jointed spar, four armoured blades that sit apart from each other, two turbine pods
# with blue exhaust

MECH = ["#f3f7fc", "#cfd8e4", "#98a5b8", "#66738a", "#3d4758", "#232a37"]
MECH_BLADES = [
    [(9.2, -8.4), (12.4, -10.6), (22.0, -7.6), (22.6, -5.8), (14.0, -5.4), (9.6, -5.6)],
    [(8.0, -5.0), (13.6, -4.6), (21.6, -3.2), (21.4, -1.0), (13.0, -1.0), (7.0, -2.2)],
    [(5.6, -1.6), (12.4, -0.2), (18.8, 2.4), (17.8, 4.6), (10.4, 3.0), (4.4, 1.0)],
    [(3.2, 1.6), (9.4, 3.8), (13.8, 7.8), (12.4, 9.8), (6.6, 7.0), (2.0, 4.4)]]


def mech_blade(k):
    pts = MECH_BLADES[k]
    a, b = np.mean([pts[0], pts[-1]], 0), np.mean([pts[2], pts[3]], 0)

    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(pts)
        al, side = F.frame(a, b)
        put(cv, grow(m) & ~m, "#0c0f16")
        cv.arr[m] = bands(np.clip(0.42 + side * 0.13 + (al - 0.5) * 0.12, 0, 0.999), MECH, 0.25)[m]
        put(cv, lit_rim(m, 1), "#ffffff")
        put(cv, shade_rim(m, 1), "#2a3242")
        # panel lines, a hazard-red flash at the root, rivets
        for q in (0.3, 0.62):
            put(cv, m & (np.abs(al - q - side * 0.018) < 0.011), "#2a3242")
        put(cv, m & (al > 0.17) & (al < 0.23), "#e5383b")
        riv = m & (np.abs(side - 0.8) < 0.13) & (np.abs(((al * 14) % 1) - 0.5) < 0.11)
        put(cv, riv, "#2a3242")
        # a light strip under the blade; the four fire one after another
        beat = math.exp(-((((ph * 2 - k / 4) % 1.0) - 0.35) / 0.22) ** 2)
        strip = m & (np.abs(side + 0.55) < 0.17) & (al > 0.34) & (al < 0.93)
        put(cv, strip, mix(hexc("#1b5fae"), hexc("#d4f4ff"), beat))
        em_rgb(cv, cv.arr, (strip * (0.35 + 0.65 * beat)).astype(np.float32))
    return paint


def mech_pod_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.2 + np.abs(u - 0.4) * 0.9 + (face == "bottom") * 0.3, 0, 0.999), MECH, 0.25)
    if face == "bottom":
        q = np.hypot(u - 0.5, t - 0.5)
        cv.arr[q < 0.42, :3] = hexc("#7fe0ff")[:3]
        cv.arr[q < 0.22, :3] = hexc("#ffffff")[:3]
        return (q < 0.42) * 1.0
    if face == "top":
        q = np.hypot(u - 0.5, t - 0.5)
        fan = (np.cos(np.arctan2(t - 0.5, u - 0.5) * 4 + ph * math.tau * 4) > 0) & (q < 0.42)
        cv.arr[q < 0.42, :3] = hexc("#151a24")[:3]
        cv.arr[fan, :3] = hexc("#66738a")[:3]
        return None
    cv.arr[np.abs(t - 0.3) < 0.07, :3] = hexc("#e5383b")[:3]
    cv.arr[t > 0.86, :3] = hexc("#232a37")[:3]
    vent = (np.abs(t - 0.62) < 0.13) & (np.abs(((u * 5) % 1) - 0.5) < 0.26)
    cv.arr[vent, :3] = hexc("#151a24")[:3]
    return None


def mech_flame_fn(cv, face, ph):
    cv.arr[..., 3] = 0
    if face in ("top", "bottom"):
        return None
    t, u = cv.yy(), cv.xx()
    n = np.roll(pnoise(cv.h, cv.w, 2.5, 991, 3, aspect=1.4), int(round(ph * cv.h)), 0)
    tall = 0.78 + 0.14 * math.sin(ph * math.tau * 2)
    w = 0.46 * np.sqrt(np.clip(1 - t / tall, 0, 1)) + (n - 0.5) * 0.18
    d = np.abs(u - 0.5)
    m = (d < w) & (t < tall)
    heat = np.clip(d / np.maximum(w, 0.02) * 0.55 + t * 0.6, 0, 0.999)
    cv.arr[..., :3] = bands(heat, ["#ffffff", "#c9f4ff", "#62cfff", "#2b7dff", "#2a3fd0"], 0.3)[..., :3]
    cv.arr[..., 3] = m
    return m * 1.0


def mecha_wings():
    pod, flame = w3_anim_box(mech_pod_fn, "#0c0f16"), w3_anim_box(mech_flame_fn)
    rod = aw_rod(["#f3f7fc", "#98a5b8", "#3d4758"], "#0c0f16")
    out = [Bone("wing_r", "body", AW_PIVOT, cubes=[
        w5_plane(3.4 + (k % 2) * 0.35, [MECH_BLADES[k]], mech_blade(k)) for k in (3, 2)], anim=wing_anim(26, 8, 1.0))]
    out.append(Bone("hand_r", "body", w5_u((7.0, -3.6, 3.6)), cubes=[
        w5_plane(3.4 + (k % 2) * 0.35, [MECH_BLADES[k]], mech_blade(k)) for k in (1, 0)],
        anim={"type": "wing_tip", "side": 1, "base": 4, "amp": 7, "speed": 1.0}, parent="wing_r"))
    out += aw_arm_bones("wing_r", 4.4, rod, segs=[(1.2, 2.2), (4.4, -0.6), (9.8, -8.0)], thick=2)
    x = AW_PIVOT[0]
    out.append(Bone("pod_r", "body", w5_u((3.4, 1.0, 5.6)), (0, 0, 8), [
        Cube((x - 4.9, -0.6, 4.6), (3, 6, 3), pod), Cube((x - 4.9, 5.4, 6.1), (3, 6, 0), flame),
        Cube((x - 3.4, 5.4, 4.6), (0, 6, 3), flame)], parent="wing_r"))
    return out


w5_wing("mecha_wings", "Mecha Wings",
        "White armour blades on a jointed steel arm, light strips firing one after another over a pair of roaring turbines.",
        mecha_wings())


# ---- Sword Saint Fan: five blades a side hang in the air behind your shoulders, fanned like wings, light running up them

SWS = ["#ffffff", "#dfe8f5", "#aab9d0", "#74839f", "#465068"]


def saint_blade(k):
    """One sword on a 5 x 18 plane, point up: a tapering blade with a fuller, a swept gold guard, a wrapped grip."""
    def p(face, cv):
        cv.hand = True
        cv.arr[:] = 0
        if face not in ("north", "south"):
            return
        ph = cv.phase
        y, x = cv.grid()
        X, Y = (x + 0.5) / cv.s - 2.5, (y + 0.5) / cv.s
        ax = np.abs(X)
        hw = np.where(Y < 3.2, 1.25 * np.clip(Y / 3.2, 0, 1) ** 0.75, 1.25 - 0.22 * np.exp(-((Y - 8) / 2.2) ** 2))
        blade = (ax < hw) & (Y < 13.4)
        guard = (np.abs(Y - 13.6 + 0.10 * ax * ax) < 0.42) & (ax < 2.35)
        grip = (ax < 0.42) & (Y >= 13.9) & (Y < 16.6)
        pom = (X * X + (Y - 17.0) ** 2) < 0.52
        allm = blade | guard | grip | pom
        put(cv, grow(allm) & ~allm, "#141a2a")
        cv.arr[blade] = bands(np.clip(np.where(X < 0, 0.12, 0.46) + ax / 1.25 * 0.18, 0, 0.999), SWS, 0.25)[blade]
        put(cv, blade & (ax > hw - 0.16), "#ffffff")
        rune = blade & (ax < 0.2) & (Y > 3.6) & (Y < 12.6)
        run = np.exp(-((((1 - Y / 14) - ((ph * 2 - k / 5) % 1.0) * 1.5 + 0.25) / 0.14) ** 2))
        put(cv, rune, "#3e6fd6")
        cv.arr[rune, :3] = mix(cv.arr[rune, :3], hexc("#e6fbff")[:3], run[rune][:, None])
        cv.arr[guard] = bands(np.clip(0.2 + (Y - 13) * 0.6, 0, 0.999), ["#fff3bd", "#f0bf48", "#a86f16"], 0.3)[guard]
        put(cv, grip, "#24386e")
        put(cv, grip & (((Y * 2.2 + X * 1.2) % 1) < 0.4), "#d9b65c")
        put(cv, pom, "#f0bf48")
        put(cv, (X * X + (Y - 13.5) ** 2) < 0.2, "#8fd8ff")
        gem = (X * X + (Y - 13.5) ** 2) < 0.2
        em_rgb(cv, cv.arr, np.clip(rune * (0.35 + 0.65 * run) + blade * run * 0.35 + gem * 0.8, 0, 1).astype(np.float32))
    return p


def saint_fan():
    out = [Bone("wing_r", "body", AW_PIVOT, cubes=[], anim=wing_anim(20, 6, 0.7))]
    for k, (roll, reach) in enumerate([(-28, 4.6), (-54, 5.0), (-80, 5.2), (-106, 4.8), (-132, 4.2)]):
        hub = (AW_PIVOT[0] - 1.2, 1.6, 3.2 + k * 0.32)
        # the sword stands above the hub (point up), then the whole bone rolls out to its place in the fan
        out.append(Bone(f"sword{k}_r", "body", hub, (0, 0, roll), [
            Cube((hub[0] - 2.5, hub[1] - reach - 18, hub[2]), (5, 18, 0), saint_blade(k))],
            anim={"type": "bob", "amp": 0.45, "speed": 0.45, "phase": k * 0.17}, parent="wing_r"))
    return out


w5_wing("sword_saint_wings", "Sword Saint Fan",
        "Ten silver swords hang in the air behind you, fanned out like wings, blue light running up one blade after another.",
        saint_fan())
