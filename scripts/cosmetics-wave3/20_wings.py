# ---------------------------------------------------------------------------------------------- wave 3: animated wings
# All on the arched-wing skeleton (aw_wing) as one plane (an animation's strip has no room for a second): the flight
# feathers with a row of coverts over them, the arm drawn in, 16 frames at 8 texels per unit. Each style is a colour
# function of the feather (which one, how far along, which vane) and the loop phase, plus where it glows.

W3_WING_ANIM = {"frames": 16, "frametime": 1.8, "interpolate": False, "scale": 8}


def w3_wing_painter(st):
    """st: line, cols(a, along, side, ph, cov) -> RGBA field, glow(a, along, side, ph, cov) -> 0..1 field, shape,
    alpha, shaft (colour or None), hi (rim colour or None), arm (light, mid, dark), n, rows."""
    def paint(F):
        cv, ph = F.cv, F.cv.phase
        flight, covs = aw_layout(st.get("n", 15), rows=st.get("rows", ((0.42, 12),)))
        glow_total = np.zeros((cv.h, cv.w), np.float32)
        layers = [(flight[::-1], st.get("shape", "feather"), False)]
        layers += [(row[::-1], {"shard": "shard", "blade": "blade"}.get(st.get("shape"), "scale"), True) for row in covs]
        for row, shape, cov in layers:
            n = len(row)
            for i, (b, t, w) in enumerate(row):
                m = F.mask(aw_poly(b, t, w, shape))
                if not m.any():
                    continue
                ring = grow(m, 1) & ~m
                put(cv, ring, st["line"])
                cv.arr[ring, 3] = max(st.get("alpha", 1.0), 0.92)
                along, side = F.frame(b, t)
                along = np.clip(along, 0, 1)
                a = 1 - i / max(1, n - 1)
                col = st["cols"](a, along, side, ph, cov).copy()
                dark = side < -0.05
                col[dark, :3] *= st.get("vane", 0.84)
                cv.arr[m] = col[m]
                cv.arr[m, 3] = st.get("alpha", 1.0)
                g = st["glow"](a, along, side, ph, cov) if st.get("glow") else np.zeros_like(along)
                glow_total = np.where(m, g, np.where(ring, 0, glow_total))
                if st.get("shaft") is not None:
                    sm = m & (np.abs(side) < 0.75 / F.s) & (along < 0.88) & (along > 0.04) & ~np.bool_(cov)
                    put(cv, sm, st["shaft"])
                    cv.arr[sm, 3] = max(st.get("alpha", 1.0), 0.9)
                    glow_total = np.where(sm, np.maximum(glow_total, st.get("shaft_glow", 0.0)), glow_total)
                if st.get("hi") is not None:
                    rim = lit_rim(m, 1) & (along > 0.08)
                    put(cv, rim, st["hi"])
                    cv.arr[rim, 3] = max(st.get("alpha", 1.0), 0.92)
        arm = F.line(AW_ARM, 1.1)
        put(cv, grow(arm, 1) & ~arm, st["line"])
        put(cv, arm, st["arm"][1])
        put(cv, lit_rim(arm, 1), st["arm"][0])
        put(cv, shade_rim(arm, 1), st["arm"][2])
        glow_total = np.where(arm, st.get("arm_glow", 0.0), glow_total)
        em_rgb(cv, cv.arr, np.clip(glow_total, 0, 1))
    return paint


# ---- the grand skeleton (2026-12): every wave-3 wing is a third bigger and bends like a real one. The inner wing
# (secondaries and two rows of coverts, on two planes) beats from the shoulder; the outer wing (the primaries and their
# coverts, on two more planes) is a child panel hinged at the wrist that follows the beat a moment behind, so the wing
# flexes instead of flapping as a board. The arm is three rods, the hand one riding the outer panel. Styles with a
# `chain` hang two jewelled chains from the elbow and wrist that swing as you move.

GW_K = 1.3
GW_ARM = [(u * GW_K, 2.0 + (y - 2.0) * GW_K) for u, y in AW_ARM]
GW_TRAIL = [(u * GW_K, 2.0 + (y - 2.0) * GW_K) for u, y in AW_TRAIL]
GW_Z = AW_Z                     # inner flight plane; outer flight 0.25 nearer the back (under the secondaries)
GW_VIEW = {"yaw": 200, "pitch": 10, "wing_open": -14, "margin": 1.02}


def gw_split():
    """The arm's length fraction at the wrist (feathers rooted beyond it ride the outer panel)."""
    seg = [math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(GW_ARM, GW_ARM[1:])]
    return (seg[0] + seg[1]) / sum(seg)


def gw_arm_y(u):
    for (u0, y0), (u1, y1) in zip(GW_ARM, GW_ARM[1:]):
        if u0 <= u <= u1:
            return y0 + (y1 - y0) * (u - u0) / (u1 - u0)
    return GW_ARM[-1][1]


def gw_layout(st):
    n = st.get("n", 15)
    flight, covs = aw_layout(n + 6, rows=st.get("rows", ((0.5, 15), (0.32, 13), (0.17, 11))), arm=GW_ARM, trail=GW_TRAIL)
    cut = gw_split()

    def part(row, outer):
        k = len(row)
        return [f for i, f in enumerate(row) if (((i + 0.5) / k) > cut) == outer]
    return ({"flight": part(flight, False), "covs": [part(r, False) for r in covs]},
            {"flight": part(flight, True), "covs": [part(r, True) for r in covs]})


def gw_bbox(feathers, shape):
    pts = [p for b, t, w in feathers for p in aw_poly(b, t, w * 1.1, shape)]
    u0, u1 = min(p[0] for p in pts) - 0.6, max(p[0] for p in pts) + 0.6
    y0, y1 = min(p[1] for p in pts) - 0.6, max(p[1] for p in pts) + 0.6
    u0, y0 = math.floor(u0), math.floor(y0)
    return u0, y0, max(1, math.ceil(u1 - u0)), max(1, math.ceil(y1 - y0))


class GwFace(AwFace):
    """AwFace for a plane covering u0..u0+w (the arched-wing planes all start at the root, u = 0)."""

    def __init__(self, cv, top, u0):
        super().__init__(cv, top)
        self.u0 = u0
        self.U = self.U + u0

    def P(self, u, y):
        return super().P(u - self.u0, y)


def gw_plane(top, u0, painter):
    def p(face, cv):
        cv.hand = True
        cv.arr[:] = 0
        if face in ("north", "south"):
            painter(GwFace(cv, top, u0))
    return p


def gw_painter(st, rows, shape, cov, arm_band=None):
    """Paints feather rows (back to front) in style `st`, as the old single-plane painter did per feather."""
    def paint(F):
        cv, ph = F.cv, F.cv.phase
        glow_total = np.zeros((cv.h, cv.w), np.float32)
        for row in rows:
            n = len(row)
            for i, (b, t, w) in enumerate(row[::-1]):
                m = F.mask(aw_poly(b, t, w, shape))
                if not m.any():
                    continue
                ring = grow(m, 1) & ~m
                put(cv, ring, st["line"])
                cv.arr[ring, 3] = max(st.get("alpha", 1.0), 0.92)
                along, side = F.frame(b, t)
                along = np.clip(along, 0, 1)
                a = 1 - (b[0] / (GW_ARM[-1][0] + 0.01))
                col = st["cols"](a, along, side, ph, cov).copy()
                col[side < -0.05, :3] *= st.get("vane", 0.84)
                cv.arr[m] = col[m]
                cv.arr[m, 3] = st.get("alpha", 1.0)
                g = st["glow"](a, along, side, ph, cov) if st.get("glow") else np.zeros_like(along)
                glow_total = np.where(m, g, np.where(ring, 0, glow_total))
                if st.get("shaft") is not None and not cov:
                    sm = m & (np.abs(side) < 0.75 / F.s) & (along < 0.88) & (along > 0.04)
                    put(cv, sm, st["shaft"])
                    cv.arr[sm, 3] = max(st.get("alpha", 1.0), 0.9)
                    glow_total = np.where(sm, np.maximum(glow_total, st.get("shaft_glow", 0.0)), glow_total)
                if st.get("hi") is not None:
                    rim = lit_rim(m, 1) & (along > 0.08)
                    put(cv, rim, st["hi"])
                    cv.arr[rim, 3] = max(st.get("alpha", 1.0), 0.92)
        if arm_band is not None:
            arm = F.line(arm_band, 1.2)
            put(cv, grow(arm, 1) & ~arm, st["line"])
            put(cv, arm, st["arm"][1])
            put(cv, lit_rim(arm, 1), st["arm"][0])
            put(cv, shade_rim(arm, 1), st["arm"][2])
            glow_total = np.where(arm, st.get("arm_glow", 0.0), glow_total)
        em_rgb(cv, cv.arr, np.clip(glow_total, 0, 1))
    return paint


def gw_link(metal, line, glow=0.0):
    """A chain link on a 1x2 plane: an oval ring, lit on one side; the crossing link is the same art turned edge-on."""
    def p(face, cv):
        cv.hand = True
        cv.arr[:] = 0
        if face in ("top", "bottom"):
            return
        y, x = cv.grid()
        cx, cy = (cv.w - 1) / 2, (cv.h - 1) / 2
        r = ((x - cx) / (cv.w / 2)) ** 2 + ((y - cy) / (cv.h / 2)) ** 2
        ring = (r < 1.0) & (r > 0.36)
        out = (r < 1.25) & ~ring & (r > 0.25)
        put(cv, out, line)
        cv.arr[ring] = bands(np.clip(((x - cx) / cv.w + 0.5) * 0.999, 0, 0.999), metal, 0.3)[ring]
        cv.arr[ring | out, 3] = 1
        if glow:
            em_rgb(cv, cv.arr, ring * glow)
    return p


def gw_chain(root, at, z, links, metal, line, gem, side_phase=0.0):
    """A chain hanging from point `at` (model x, y) on bone `root`: `links` link bones, each swinging from the one
    above (so the chain curves as it swings), with a glowing charm at the end."""
    out, parent = [], root
    x, y = at
    link = gw_link(metal, line)
    for k in range(links):
        flat = k % 2 == 0
        cube = Cube((x - 1, y, z), (2, 3, 0), link) if flat else Cube((x, y, z - 1), (0, 3, 2), link)
        cubes = [cube]
        if k == links - 1:
            cubes.append(Cube((x - 0.5, y + 2.6, z - 0.5), (1, 2, 1), gem))
        name = f"chain{int(abs(at[0]) * 10)}_{k}_r"
        out.append(Bone(name, "body", (x, y, z), cubes=cubes, parent=parent,
                        anim={"type": "dangle", "amp": 0.6 + 0.2 * k, "phase": side_phase + 0.08 * k}))
        parent, y = name, y + 2.5
    return out


def gw_swag_points(a, b, sag, n):
    """n points on a hanging curve from a to b (wing units) that sags `sag` below the straight line at its middle."""
    pts = []
    for i in range(n):
        t = i / (n - 1)
        pts.append((a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t + sag * 4 * t * (1 - t)))
    return pts


def gw_drape(swags, metal, line):
    """A plane of chain swags draped between points of the arm, drawn link by link: rings seen face-on alternating
    with links seen edge-on, metal lit from above with a dark outline."""
    def paint(F):
        cv = F.cv
        for a, b, sag in swags:
            L = math.hypot(b[0] - a[0], b[1] - a[1]) + sag
            pts = gw_swag_points(a, b, sag, max(4, int(L / 1.05)))
            for i, (p, q) in enumerate(zip(pts, pts[1:])):
                cx, cy = (p[0] + q[0]) / 2, (p[1] + q[1]) / 2
                dx, dy = q[0] - p[0], q[1] - p[1]
                d = max(1e-3, math.hypot(dx, dy))
                ux, uy, nx, ny = dx / d, dy / d, -dy / d, dx / d
                half, wide = d * 0.62, (0.5 if i % 2 == 0 else 0.2)
                poly = [(cx + ux * half * math.cos(t) + nx * wide * math.sin(t),
                         cy + uy * half * math.cos(t) + ny * wide * math.sin(t))
                        for t in np.linspace(0, math.tau, 16, endpoint=False)]
                m = F.mask(poly)
                if i % 2 == 0:
                    hole = [(cx + ux * half * 0.45 * math.cos(t) + nx * wide * 0.3 * math.sin(t),
                             cy + uy * half * 0.45 * math.cos(t) + ny * wide * 0.3 * math.sin(t))
                            for t in np.linspace(0, math.tau, 12, endpoint=False)]
                    m = m & ~F.mask(hole)
                ring = grow(m, 1) & ~m & (cv.arr[..., 3] < 0.5)
                put(cv, ring, line)
                cv.arr[ring, 3] = 1
                put(cv, m, metal[1])
                put(cv, lit_rim(m, 1), metal[0])
                put(cv, shade_rim(m, 1), metal[2])
                cv.arr[m, 3] = 1
    return paint


def gw_wings(st, rod, gem=None, anim=(32, 12, 1.6)):
    shape = st.get("shape", "feather")
    cov_shape = {"shard": "shard", "blade": "blade"}.get(shape, "scale")
    inner, outer = gw_layout(st)
    px, py, pz = AW_PIVOT
    root, tip = "wing_r", "wing_tip_r"
    wrist = GW_ARM[2]

    def plane(feathers, rows, shp, z, cov, band=None):
        allf = [f for r in rows for f in r]
        u0, y0, w, h = gw_bbox(allf + ([(GW_ARM[0], GW_ARM[1], 1.0)] if band else []), shp)
        return Cube((px - u0 - w, y0, z), (w, h, 0), gw_plane(y0, u0, gw_painter(st, rows, shp, cov, band)))

    inner_cubes = [plane(None, [inner["flight"]], shape, GW_Z, False),
                   plane(None, inner["covs"], cov_shape, GW_Z + 0.45, True, band=GW_ARM[:3])]
    if gem:
        inner_cubes.append(Cube((px - 2.5, -0.4, GW_Z + 0.9), (2, 2, 2), gem))
    outer_cubes = [plane(None, [outer["flight"]], shape, GW_Z - 0.25, False),
                   plane(None, outer["covs"], cov_shape, GW_Z + 0.2, True, band=GW_ARM[2:])]
    a_base, a_amp, a_speed = anim
    bones = [Bone(root, "body", AW_PIVOT, (0, 0, 0), inner_cubes, anim=wing_anim(a_base, a_amp, a_speed)),
             Bone(tip, "body", (px - wrist[0], wrist[1], GW_Z), (0, 0, 0), outer_cubes, parent=root,
                  anim={"type": "wing_tip", "side": 1, "base": 4, "amp": round(a_amp * 0.75, 1), "speed": a_speed})]
    bones += aw_arm_bones(root, GW_Z + 1.25, rod, segs=GW_ARM[:3])
    bones += aw_arm_bones(tip, GW_Z + 1.25, rod, segs=GW_ARM[2:], prefix="hand")
    if st.get("chain"):
        metal, line, charm = st["chain"]
        charm = charm or gem or gem_paint(metal[0], metal[2])
        elbow = GW_ARM[1]
        p1 = (2.0, gw_arm_y(2.0) + 0.6)
        p2 = (elbow[0] + 0.6, gw_arm_y(elbow[0] + 0.6) + 0.6)
        p3 = (wrist[0] - 1.0, gw_arm_y(wrist[0] - 1.0) + 0.8)
        swags = [(p1, p2, 3.2), (p2, p3, 6.5)]
        allp = [pt for a, b, sg in swags for pt in gw_swag_points(a, b, sg, 9)]
        u0 = math.floor(min(p[0] for p in allp) - 1.5)
        y0 = math.floor(min(p[1] for p in allp) - 1.5)
        w = math.ceil(max(p[0] for p in allp) + 1.5) - u0
        h = math.ceil(max(p[1] for p in allp) + 1.5) - y0
        bones[0].cubes.append(Cube((px - u0 - w, y0, GW_Z + 1.9), (w, h, 0), gw_plane(y0, u0, gw_drape(swags, metal, line))))
        for (a, b, sg), phase in zip(swags, (0.0, 0.35)):
            low = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2 + sg
            bones += gw_chain(root, (px - low[0], low[1] - 0.3), GW_Z + 1.9, 3 if sg < 4 else 4, metal, line, charm, phase)
    return aw_pair(bones)


def w3_wings(id, name, desc, st, rod, gem=None, anim=(32, 12, 1.6), frametime=1.8):
    item(id, name, "WINGS", "SPECIAL", 0, desc, gw_wings(st, aw_rod(*rod, glow=0.3), gem, anim),
         view=GW_VIEW, animation=dict(W3_WING_ANIM, frames=8, frametime=frametime * 2))


def w3_gem(c_hi, c_lo, glow_col, beats=2):
    def p(face, cv):
        gem_paint(c_hi, c_lo)(face, cv)
        b = 0.5 + 0.5 * math.cos(math.tau * cv.phase * beats)
        em_from(cv, np.ones((cv.h, cv.w)) * (0.35 + 0.65 * b), glow_col)
    return p


def w3_rgba(rgb):
    return rgb if rgb.shape[-1] == 4 else np.concatenate([rgb, np.ones(rgb.shape[:-1] + (1,), np.float32)], -1)


# ---- Blaze Wings: feathers of fire, flames licking out along every feather from the shoulder to the burning tips

BLAZE = ["#4a0a06", "#8a1a08", "#d0380a", "#ff6a12", "#ffa82a", "#ffd84a", "#fff4b0"]


def blaze_cols(a, along, side, ph, cov):
    lick = 0.5 + 0.5 * np.sin(along * 14 - ph * math.tau * 2 + a * 7 + side * 0.8)
    heat = np.clip(along * 0.55 + lick * 0.45 - (0.15 if cov else 0), 0, 0.999)
    return bands(heat, BLAZE, 0.35)


w3_wings("blaze_wings", "Blaze Wings",
         "Wings of living fire: flames lick out along every feather from your shoulders to the white-hot tips.",
         {"line": "#2a0604", "cols": blaze_cols, "glow": lambda a, al, s, ph, c: np.clip(al * 0.9 + 0.1, 0, 1) * 0.9,
          "shaft": "#ffd84a", "shaft_glow": 0.8, "arm": ["#fff4b0", "#ffa82a", "#d0380a"], "arm_glow": 0.6,
          "chain": (["#ffb070", "#4a3e3a", "#221a18", "#0a0606"], "#000000", None)},
         (["#fff4b0", "#ffa82a", "#d0380a"], "#2a0604"), gem=w3_gem("#fff4b0", "#d0380a", "#ffa82a"))


# ---- Prism Wings: crystal shards that refract a rainbow; the colours slide across the wing and never stop

PRISM_HUES = ["#ff4a6a", "#ff9a3a", "#ffe24a", "#4ae08a", "#3ac8ff", "#6a7aff", "#c060ff"]


def prism_cols(a, along, side, ph, cov):
    h = (a * 0.9 + along * 0.35 - ph) % 1.0
    col = palette(np.clip((h * 7).astype(int), 0, 6), PRISM_HUES)
    lift = np.clip(0.18 + along * 0.2, 0, 1)
    col[..., :3] = col[..., :3] * (1 - lift[..., None]) + lift[..., None]
    return col


w3_wings("prism_wings", "Prism Wings",
         "Crystal-shard wings that split light into a rainbow, the colours sliding across them without end.",
         {"line": "#1a1030", "cols": prism_cols, "glow": lambda a, al, s, ph, c: 0.35 + al * 0.3, "shape": "shard",
          "alpha": 0.85, "hi": "#ffffff", "arm": ["#ffffff", "#d8d0ff", "#8a7ac8"], "arm_glow": 0.4, "chain": (["#ffffff", "#d8dce8", "#8a90a8", "#4a4e62"], "#1a1030", None)},
         (["#ffffff", "#d8d0ff", "#8a7ac8"], "#1a1030"), gem=w3_gem("#ffffff", "#8a7ac8", "#ffffff", 3))


# ---- Void Wings: black-violet feathers that are windows into space: stars drift through them, a nebula glows inside

VOID_COLS = ["#05020c", "#0e0620", "#1c0a3a", "#2e1060", "#4a1a8a", "#7a3ac8"]


def void_cols(a, along, side, ph, cov):
    neb = 0.5 + 0.5 * np.sin(a * 6 + along * 5 - ph * math.tau)
    col = bands(np.clip(neb * 0.7 + along * 0.25, 0, 0.999), VOID_COLS, 0.4)
    st = hash_noise(*along.shape, 541)
    st = np.roll(st, int(round(ph * along.shape[1])), 1)
    col[st > 0.985, :3] = hexc("#ffffff")[:3]
    col[(st > 0.97) & (st <= 0.985), :3] = hexc("#b8a8ff")[:3]
    return col


def void_glow(a, along, side, ph, cov):
    st = np.roll(hash_noise(*along.shape, 541), int(round(ph * along.shape[1])), 1)
    return np.where(st > 0.97, 1.0, 0.15 + 0.2 * along)


w3_wings("void_wings", "Void Wings",
         "Black-violet wings that are windows into deep space: stars drift through the feathers past a glowing nebula.",
         {"line": "#000000", "cols": void_cols, "glow": void_glow, "hi": "#7a3ac8", "arm": ["#b8a8ff", "#4a1a8a", "#1c0a3a"],
          "arm_glow": 0.3, "chain": (["#ffe8a0", "#c89a3a", "#6a4a12", "#2a1a04"], "#000000", None)},
         (["#b8a8ff", "#4a1a8a", "#1c0a3a"], "#000000"), gem=w3_gem("#e8d8ff", "#2e1060", "#b8a8ff"))


# ---- Radiant Wings: white and gold feathers; a wave of light runs from your shoulders out to the tips again and again

RAD_COLS = ["#c89a3a", "#e8c060", "#f8e4a8", "#fff8e8", "#ffffff"]


def radiant_cols(a, along, side, ph, cov):
    sweep = np.exp(-((along - ((ph * 2) % 1.0) * 1.3 + 0.15) / 0.1) ** 2)
    v = np.clip(0.35 + (1 - along) * 0.25 + sweep * 0.6 - (0.2 if not cov else 0) * along, 0, 0.999)
    return bands(v, RAD_COLS, 0.35)


w3_wings("radiant_wings", "Radiant Wings",
         "White and gold feathers lit by waves of light that run from your shoulders out to the tips, again and again.",
         {"line": "#6a4a1a", "cols": radiant_cols,
          "glow": lambda a, al, s, ph, c: np.exp(-((al - ((ph * 2) % 1.0) * 1.3 + 0.15) / 0.1) ** 2) * 0.9 + 0.1,
          "shaft": "#fff8e8", "hi": "#ffffff", "arm": ["#fff8e8", "#e8c060", "#a07a2a"], "arm_glow": 0.2, "chain": (["#fff8e0", "#f0cc6a", "#a8802a", "#5a400a"], "#4a300a", None)},
         (["#fff8e8", "#e8c060", "#a07a2a"], "#6a4a1a"), gem=w3_gem("#ffffff", "#e8c060", "#fff2b0"))


# ---- Borealis Wings: feathers that hold the northern lights: green and violet curtains ripple across them

BOR_COLS = ["#04121a", "#0a2a3a", "#0e5a4a", "#1aa86a", "#4af09a", "#b0ffd8", "#7a4ae0", "#c08aff"]


def borealis_cols(a, along, side, ph, cov):
    curtain = 0.5 + 0.5 * np.sin(a * 9 - ph * math.tau * 2 + np.sin(along * 4 + ph * math.tau) * 1.5)
    v = np.clip(curtain * (0.4 + along * 0.6), 0, 0.999)
    col = bands(v, BOR_COLS[:6], 0.35)
    tip = along > 0.78
    vi = bands(np.clip(curtain, 0, 0.999), ["#2a1a5a", "#7a4ae0", "#c08aff"], 0.3)
    col[tip] = vi[tip]
    return col


w3_wings("borealis_wings", "Borealis Wings",
         "Wings that hold the northern lights: green curtains ripple across the feathers, violet at the tips.",
         {"line": "#02080c", "cols": borealis_cols,
          "glow": lambda a, al, s, ph, c: (0.5 + 0.5 * np.sin(a * 9 - ph * math.tau * 2 + np.sin(al * 4 + ph * math.tau) * 1.5)) * al,
          "alpha": 0.86, "arm": ["#b0ffd8", "#1aa86a", "#0a2a3a"], "arm_glow": 0.3},
         (["#b0ffd8", "#1aa86a", "#0a2a3a"], "#02080c"), gem=w3_gem("#d8fff0", "#0e5a4a", "#4af09a"))


# ---- Shadow Wings: smoky black feathers trailing violet wisps that curl off them and drift away

SHADOW_COLS = ["#1a1626", "#2a2240", "#3e3260", "#5a4a88", "#7a68b0"]


def shadow_cols(a, along, side, ph, cov):
    smoke = np.roll(pnoise(along.shape[0], along.shape[1], 5, 551, 3), int(round(ph * along.shape[1])), 1)
    col = bands(np.clip(smoke * 0.8 + (1 - along) * 0.2, 0, 0.999), SHADOW_COLS, 0.4)
    wisp = (np.abs(smoke - 0.62) < 0.025) & (along > 0.3)
    col[wisp, :3] = hexc("#a85aff")[:3]
    return col


def shadow_glow(a, along, side, ph, cov):
    smoke = np.roll(pnoise(along.shape[0], along.shape[1], 5, 551, 3), int(round(ph * along.shape[1])), 1)
    return np.where((np.abs(smoke - 0.62) < 0.025) & (along > 0.3), 0.9, 0.0)


w3_wings("shadow_wings", "Shadow Wings",
         "Smoky black feathers trailing violet wisps that curl off them and drift away as you move.",
         {"line": "#000000", "cols": shadow_cols, "glow": shadow_glow, "hi": "#3a2e58",
          "arm": ["#5a4a80", "#2e2444", "#12121c"], "arm_glow": 0.0, "chain": (["#b8a8ff", "#4a4060", "#1a1624", "#08060c"], "#000000", None)},
         (["#5a4a80", "#2e2444", "#12121c"], "#000000"), gem=w3_gem("#d0a8ff", "#2e1060", "#a85aff"))


# ---- Hologram Wings: see-through cyan light-feathers drawn by a projector: scanlines roll down, edges flicker

HOLO_COLS = ["#0a3a5a", "#126a8a", "#1aa8c8", "#4ae0f0", "#b0fcff"]


def holo_cols(a, along, side, ph, cov):
    h, w = along.shape
    yy = np.arange(h)[:, None] * np.ones((1, w))
    scan = ((yy + ph * 16) % 4) < 1.2
    v = np.clip(0.35 + along * 0.35 + scan * 0.25, 0, 0.999)
    return bands(v, HOLO_COLS, 0.3)


w3_wings("hologram_wings", "Hologram Wings",
         "See-through cyan wings drawn in light by a projector, scanlines rolling down them and the edges flickering.",
         {"line": "#b0fcff", "cols": holo_cols, "glow": lambda a, al, s, ph, c: 0.45 + 0.3 * al, "alpha": 0.62,
          "arm": ["#ffffff", "#4ae0f0", "#126a8a"], "arm_glow": 0.7},
         (["#ffffff", "#4ae0f0", "#126a8a"], "#0a3a5a"), gem=w3_gem("#ffffff", "#1aa8c8", "#b0fcff", 4), frametime=1.2)


# ---- Tidal Wings: feathers of seawater, deep blue at the shoulder, waves of white foam rolling out to the tips

TIDE_COLS = ["#04203a", "#083a62", "#0e5a8a", "#1a84b4", "#3ab4dc", "#9ae8f8", "#ffffff"]


def tidal_cols(a, along, side, ph, cov):
    wave = 0.5 + 0.5 * np.sin(along * 10 - ph * math.tau * 2 - a * 2)
    v = np.clip(along * 0.55 + wave * 0.3, 0, 0.999)
    col = bands(v, TIDE_COLS[:6], 0.35)
    foam = (wave > 0.86) & (along > 0.25)
    col[foam, :3] = hexc("#ffffff")[:3]
    return col


w3_wings("tidal_wings", "Tidal Wings",
         "Feathers of seawater, deep blue at your shoulders, with waves of white foam rolling out to the tips.",
         {"line": "#021428", "cols": tidal_cols,
          "glow": lambda a, al, s, ph, c: np.where(np.sin(al * 10 - ph * math.tau * 2 - a * 2) > 0.72, 0.6, 0.1),
          "shaft": "#9ae8f8", "arm": ["#9ae8f8", "#1a84b4", "#083a62"], "chain": (["#ffffff", "#e8f4f8", "#a8c8d8", "#5a7a8a"], "#083a62", None)},
         (["#9ae8f8", "#1a84b4", "#083a62"], "#021428"), gem=w3_gem("#e8fcff", "#0e5a8a", "#9ae8f8"))


# ---- Thunderbird Wings: storm-blue feathers; lightning forks along the shafts, a different strike every frame

THB_COLS = ["#0a1430", "#14244e", "#1e3a72", "#2a58a0", "#4a80c8", "#8ab4ec"]


def thunderbird_cols(a, along, side, ph, cov):
    col = bands(np.clip(0.25 + along * 0.45 + a * 0.2, 0, 0.999), THB_COLS, 0.4)
    f = int(round(ph * 16))
    k = np.random.default_rng(560 + f).random(40)
    j = k[int(a * 39)]
    bolt = (np.abs(side - 0.25 * np.sin(along * 30 + j * 20) * (along > 0.2)) < 0.22) & (j > 0.55) & (along > 0.1)
    col[bolt, :3] = hexc("#fff8a0")[:3]
    return col


def thunderbird_glow(a, along, side, ph, cov):
    f = int(round(ph * 16))
    j = np.random.default_rng(560 + f).random(40)[int(a * 39)]
    bolt = (np.abs(side - 0.25 * np.sin(along * 30 + j * 20) * (along > 0.2)) < 0.22) & (j > 0.55) & (along > 0.1)
    return np.where(bolt, 1.0, 0.05)


w3_wings("thunderbird_wings", "Thunderbird Wings",
         "Storm-blue wings that crackle: lightning forks out along the feathers, striking somewhere new every moment.",
         {"line": "#050a18", "cols": thunderbird_cols, "glow": thunderbird_glow, "hi": "#8ab4ec",
          "arm": ["#fff8a0", "#4a80c8", "#14244e"], "arm_glow": 0.2, "chain": (["#e8f0ff", "#8a9ab8", "#3a4660", "#141a28"], "#050a18", None)},
         (["#fff8a0", "#4a80c8", "#14244e"], "#050a18"), gem=w3_gem("#fffbd0", "#2a58a0", "#fff8a0", 4), frametime=1.2)


# ---- Fae Wings: translucent emerald wings dusted with sparkles that twinkle on and off across them

FAE_COLS = ["#0a3a2a", "#127a4a", "#1ab86a", "#4af0a0", "#b0ffd8", "#ffffff"]


def fae_cols(a, along, side, ph, cov):
    # a shimmer of light sweeps out along the wing each loop, the sparkles twinkling under it
    sweep = np.exp(-(((along - (ph * 1.6 - 0.3)) * 4) ** 2)) * math.sin(math.pi * ph)
    col = bands(np.clip(0.3 + along * 0.5 + 0.15 * np.sin(a * 8) + sweep * 0.3, 0, 0.999), FAE_COLS[:5], 0.4)
    h = hash_noise(*along.shape, 571)
    tw = np.sin(h * 90 + ph * math.tau * 2) > 0.6
    col[(h > 0.97) & tw, :3] = hexc("#ffffff")[:3]
    col[(h > 0.95) & (h <= 0.97) & tw, :3] = hexc("#ffe8a0")[:3]
    return col


def fae_glow(a, along, side, ph, cov):
    h = hash_noise(*along.shape, 571)
    sweep = np.exp(-(((along - (ph * 1.6 - 0.3)) * 4) ** 2)) * math.sin(math.pi * ph)
    return np.where((h > 0.95) & (np.sin(h * 90 + ph * math.tau * 2) > 0.6), 1.0, 0.25 + 0.2 * along + 0.45 * sweep)


w3_wings("fae_wings", "Fae Wings",
         "Translucent emerald wings dusted with sparkles that twinkle on and off all over them.",
         {"line": "#063a22", "cols": fae_cols, "glow": fae_glow, "alpha": 0.72, "shape": "shard", "hi": "#d8fff0",
          "arm": ["#d8fff0", "#4af0a0", "#127a4a"], "arm_glow": 0.3},
         (["#d8fff0", "#4af0a0", "#127a4a"], "#063a22"), gem=w3_gem("#ffffff", "#1ab86a", "#b0ffd8"))


# ---- Mecha Wings: armoured steel blades, each with a thruster vent at its tip that roars blue in a rolling sequence

MECHA_COLS = ["#2a2e38", "#3e4452", "#5a6274", "#7e889c", "#a8b2c4", "#d8e0ec"]


def mecha_cols(a, along, side, ph, cov):
    col = bands(np.clip(0.35 + (1 - along) * 0.3 + (side > 0) * 0.2, 0, 0.999), MECHA_COLS, 0.3)
    seam = (np.abs(((along * 5) % 1) - 0.5) > 0.46) & (along < 0.8)
    col[seam, :3] = hexc("#1a1e26")[:3]
    fire = 0.5 + 0.5 * np.cos(math.tau * (ph * 2 - a))
    vent = along > 0.84
    vc = bands(np.clip(fire * (along - 0.84) / 0.16, 0, 0.999) * np.ones_like(along), ["#1a3a6a", "#2a7aff", "#7ac8ff", "#ffffff"], 0.3)
    col[vent] = vc[vent]
    return col


w3_wings("mecha_wings", "Mecha Wings",
         "Armoured steel blade-wings, a thruster vent at every tip roaring blue in a rolling sequence.",
         {"line": "#0e1016", "cols": mecha_cols, "shape": "blade",
          "glow": lambda a, al, s, ph, c: np.where(al > 0.84, (0.5 + 0.5 * np.cos(math.tau * (ph * 2 - a))), 0.0),
          "hi": "#e8eef8", "arm": ["#d8e0ec", "#7e889c", "#3e4452"], "vane": 0.9, "chain": (["#f0f4fa", "#9aa4b8", "#4a5262", "#1e222a"], "#0e1016", None)},
         (["#d8e0ec", "#7e889c", "#3e4452"], "#0e1016"), gem=w3_gem("#bfe4ff", "#2a7aff", "#7ac8ff", 2), anim=(30, 9, 1.4))


# ---- Candy Wings: pink and white stripes swirling round every feather like a sugar twist, sprinkles on the coverts

CANDY_COLS = ["#ff5a9a", "#ffffff", "#ffb0d0", "#7ad8ff"]


def candy_cols(a, along, side, ph, cov):
    s = (along * 6 + side * 0.6 - ph * 2) % 1.0
    col = palette((s < 0.5).astype(int), ["#ffffff", "#ff5a9a"])
    if cov:
        h = hash_noise(*along.shape, 581)
        for k, c in enumerate(["#7ad8ff", "#ffe24a", "#7aff9a"]):
            col[(h > 0.95 + k * 0.015) & (h <= 0.965 + k * 0.015), :3] = hexc(c)[:3]
    return col


w3_wings("candy_wings", "Candy Wings",
         "Sugar-twist wings: pink and white stripes swirl round every feather, with sprinkles on top.",
         {"line": "#a02a5a", "cols": candy_cols, "glow": lambda a, al, s, ph, c: np.full_like(al, 0.12),
          "hi": "#fff0f6", "arm": ["#ffffff", "#ffb0d0", "#ff5a9a"]},
         (["#ffffff", "#ffb0d0", "#ff5a9a"], "#a02a5a"), gem=w3_gem("#ffffff", "#ff5a9a", "#ffb0d0"))
