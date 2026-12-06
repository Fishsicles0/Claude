# ---------------------------------------------------------------------------------------------- outfits (Evade 3.3)
# Full-body sets (slot OUTFIT): a helm, a breastplate and belt, layered pauldrons, vambraces, greaves and sabatons worn
# over the skin, each set with its own crest, shoulder pieces and orbiting shards, and energy (lava, frost, lightning,
# runes...) moving through its plates. Client 3.3 draws them (leg attach points, the higher part limits) and hides them
# under real chest armour. One painter does every plate: theme colours, a panel layout with trim, rivets and bevels,
# then the theme's pattern with its glow.

OUTFIT_ANIM = {"frames": 8, "frametime": 2.4, "interpolate": False, "scale": 8}
OUTFIT_VIEW = {"yaw": 28, "pitch": 6, "frame": [(-16, -23), (16, 25)], "margin": 1.0}

OUTFIT_THEMES = {
    "magma": dict(plate=["#5a4a52", "#3a2e36", "#2a2026", "#1c1418", "#120c10"], trim=["#ffd27a", "#e0902a", "#a85414", "#5a2a0a"],
                  line="#0a0608", glow=["#7a1404", "#d0380a", "#ff7a1a", "#ffc24a", "#fff4c0"], pattern="cracks"),
    "frost": dict(plate=["#f4fbff", "#c8e6f8", "#8cc4ea", "#4f8cc4", "#2a5688"], trim=["#ffffff", "#d8eefc", "#9ac8e8", "#5a88b8"],
                  line="#14284a", glow=["#1a5aa8", "#3a9ae8", "#7ad4ff", "#c8f4ff", "#ffffff"], pattern="frost"),
    "neon": dict(plate=["#3a3e4a", "#262a34", "#1a1d25", "#121419", "#0a0b0f"], trim=["#9aa2b4", "#5a6274", "#363c4a", "#1e222a"],
                 line="#050608", glow=["#4a0a5a", "#a01aa8", "#ff3df2", "#7af4ff", "#ffffff"], pattern="circuit"),
    "cosmic": dict(plate=["#3a2a6a", "#261a52", "#1a1040", "#100a2a", "#08061a"], trim=["#e8d8ff", "#b49aff", "#7a5ad8", "#3a2a8a"],
                   line="#04020c", glow=["#2a1a6a", "#6a3ad0", "#b07aff", "#ffb0f0", "#ffffff"], pattern="stars"),
    "sakura": dict(plate=["#fff0f4", "#f8c8d8", "#e88aa8", "#b84a72", "#6a1a3a"], trim=["#2a1a20", "#4a2a34", "#1a0c12", "#0c0608"],
                   line="#2a0a18", glow=["#a83a6a", "#ff7aa8", "#ffb0cc", "#ffe0ec", "#ffffff"], pattern="lacquer"),
    "ocean": dict(plate=["#3ad8c8", "#1aa8a0", "#0e7a7a", "#0a4a58", "#06283a"], trim=["#f4e6c8", "#d8b884", "#a8844a", "#6a4a22"],
                  line="#021418", glow=["#0a4a6a", "#1a9ad0", "#4af0ff", "#b0fff8", "#ffffff"], pattern="scales"),
    "storm": dict(plate=["#7a8aa8", "#566684", "#3a4864", "#26304a", "#161c30"], trim=["#fff4b0", "#ffd84a", "#c89a1a", "#7a5a0a"],
                  line="#080a14", glow=["#3a3a8a", "#6a7aff", "#b0c8ff", "#fff8b0", "#ffffff"], pattern="storm"),
    "royal": dict(plate=["#ffffff", "#e8e8f0", "#c4c6d4", "#8a8ea4", "#5a5e74"], trim=["#fff6c0", "#ffd24a", "#d09a1a", "#8a5e0a"],
                  line="#2a1e08", glow=["#a8740a", "#ffc23d", "#ffe48a", "#fff8d8", "#ffffff"], pattern="filigree"),
    "toxic": dict(plate=["#5a6a4a", "#424e36", "#2e3826", "#1e2618", "#12180e"], trim=["#e8e04a", "#b8a81a", "#7a6a0a", "#3a320a"],
                  line="#060a04", glow=["#1a5a0a", "#3ab41a", "#7dff3a", "#d0ff9a", "#ffffff"], pattern="hazard"),
    "dragon": dict(plate=["#c83a3a", "#a02626", "#741a1e", "#4a1016", "#2a080c"], trim=["#ffe0a0", "#e0a84a", "#a8702a", "#5a3a14"],
                   line="#140406", glow=["#7a1404", "#ff5a1a", "#ffb43a", "#fff0a0", "#ffffff"], pattern="dragonscale"),
}


def _seam(cv):
    """Edge distance (texels) from the face's border."""
    y, x = cv.grid()
    return np.minimum(np.minimum(y, x), np.minimum(cv.h - 1 - y, cv.w - 1 - x))


def _pattern(th, cv, face, ph, seed):
    """The theme's pattern on one plate: (mask of pattern texels, glow 0..1 for them, colour index 0..4 into glow)."""
    y, x = cv.grid()
    t, u = cv.yy(), cv.xx()
    h, w = cv.h, cv.w
    p = th["pattern"]
    tau = math.tau
    if p == "cracks":
        n = pnoise(h, w, 1.6, seed, 3)
        m = np.abs(n - 0.5) < 0.035
        flow = 0.5 + 0.5 * np.sin((t * 3 + n * 6) * tau - ph * tau)
        return m, 0.55 + 0.45 * flow, np.clip(1.5 + flow * 2.5, 0, 4)
    if p == "frost":
        a = ((x + y * 0.6) / max(cv.s, 1) * 0.9) % 1
        b = ((x - y * 0.6) / max(cv.s, 1) * 0.7 + 0.3) % 1
        m = (np.abs(a - 0.5) < 0.05) | (np.abs(b - 0.5) < 0.04)
        hn = hash_noise(h, w, seed)
        tw = (hn > 0.985) & (np.sin(hn * 90 + ph * tau * 2) > 0.3)
        return m | tw, np.where(tw, 1.0, 0.35), np.where(tw, 4, 2.5)
    if p == "circuit":
        s = max(cv.s, 1)
        tr = ((x // s) % 3 == 1) & ((y // (2 * s)) % 2 == 0) | ((y // s) % 4 == 2) & ((x // (2 * s)) % 3 != 2)
        edge = tr & ~(nshift(tr, 1, 0) & nshift(tr, -1, 0) & nshift(tr, 0, 1) & nshift(tr, 0, -1))
        pulse = np.abs(((u + t * 0.7 - ph) % 1) - 0.5) < 0.09
        return edge, np.where(pulse, 1.0, 0.25), np.where(pulse, 3.5, 2)
    if p == "stars":
        n = fshift(pnoise(h, w, 2.0, seed, 3), ph * h * 0.0, ph * w)
        gas = n > 0.6
        hn = hash_noise(h, w, seed + 3)
        star = (hn > 0.982) & (np.sin(hn * 70 + ph * tau * 2) > 0.0)
        return gas | star, np.where(star, 1.0, np.clip((n - 0.6) * 3, 0, 0.6)), np.where(star, 4, 1 + (n - 0.6) * 6)
    if p == "lacquer":
        n = pnoise(h, w, 3.0, seed, 3)
        petal = (np.abs(((u * 2.2 + t * 1.3 + n * 0.4) % 1) - 0.5) < 0.05)
        glint = np.abs(((u + t - ph * 1.0) % 1) - 0.5) < 0.04
        return petal | glint, np.where(glint, 0.8, 0.3), np.where(glint, 4, 2)
    if p == "scales":
        s = max(cv.s, 1) * 1.5
        row = np.floor(y / s)
        cx = (x / s + row * 0.5) % 1
        cy = (y / s) % 1
        arc = np.abs(np.sqrt((cx - 0.5) ** 2 + (cy * 0.9) ** 2) - 0.5) < 0.09
        lum_ = 0.5 + 0.5 * np.sin((t * 2 - u) * tau + ph * tau)
        dots = (hash_noise(h, w, seed) > 0.992)
        return arc | dots, np.where(dots, 1.0, 0.25 + 0.5 * lum_ * arc), np.where(dots, 4, 2 + lum_)
    if p == "storm":
        n = pnoise(h, w, 2.0, seed, 3)
        zz = np.abs(((u * 3 + np.abs(((t * 6) % 2) - 1) * 0.35 + n * 0.3) % 1) - 0.5) < 0.035
        flash = max(0.0, math.cos(ph * tau * 2)) ** 4
        return zz, 0.35 + 0.65 * flash * np.ones_like(t), (2 + 2 * flash) * np.ones_like(t)
    if p == "filigree":
        s = max(cv.s, 1) * 2.0
        cx, cy = (x / s) % 1 - 0.5, (y / s) % 1 - 0.5
        r = np.sqrt(cx * cx + cy * cy)
        curl = np.abs(r - 0.32 - 0.06 * np.sin(np.arctan2(cy, cx) * 3)) < 0.05
        glint = np.abs(((u + t - ph * 1.2) % 1.2) - 0.6) < 0.05
        return curl | (glint & curl), np.where(glint, 1.0, 0.25), np.where(glint, 4, 2)
    if p == "hazard":
        stripe = ((x + y) // max(2, cv.s)) % 2 == 0
        band = np.abs(t - 0.78) < 0.08
        drip = np.zeros_like(band)
        hn = hash_noise(1, w, seed)[0]
        for i in np.nonzero(hn > 0.93)[0]:
            L = int(h * (0.15 + 0.25 * ((hn[i] * 7 + ph) % 1)))
            drip[:L, i] = True
        bub = (fshift(pnoise(h, w, 3, seed, 2), -ph * h, 0) > 0.72)
        return (band & stripe) | drip | bub, np.where(drip | bub, 0.9, 0.3), np.where(band & stripe, 1.0, 2.5) * 1
    if p == "dragonscale":
        s = max(cv.s, 1) * 1.25
        row = np.floor(y / s)
        cx = (x / s + row * 0.5) % 1
        cy = (y / s) % 1
        scale = np.sqrt((cx - 0.5) ** 2 + (cy - 0.15) ** 2) < 0.55
        rim = np.abs(np.sqrt((cx - 0.5) ** 2 + (cy - 0.15) ** 2) - 0.5) < 0.07
        ember = np.abs(((t - ph) % 1) - 0.5) < 0.07
        return rim, np.where(ember, 0.9, 0.15), np.where(ember, 3, 1.5)
    return np.zeros((h, w), bool), np.zeros((h, w), np.float32), np.zeros((h, w), np.float32)


def armour_plate(th, seed, trim=True, panels=0, rivets=True, energy=1.0):
    """A metal/stone plate face: shaded body, a trim band round the edge, optional panel seams, rivets, the theme's
    pattern glowing in it, and the house outline."""
    def fn(cv, face, ph):
        if cv.h < 2 or cv.w < 2:
            cv.arr[..., :3] = hexc(th["line"])[:3]
            return None
        y, x = cv.grid()
        t, u = cv.yy(), cv.xx()
        n = pnoise(cv.h, cv.w, 3.0, seed + 11, 3)
        k = {"top": 0.08, "bottom": 0.9}.get(face, 0.18 + t * 0.55) + (n - 0.5) * 0.28
        cv.arr[:] = bands(np.clip(k, 0, 0.999), th["plate"], 0.35)
        d = _seam(cv)
        s = max(cv.s, 1)
        if trim:
            tb = (d < max(1, s * 0.3))
            tk = np.clip(0.15 + t * 0.6 + (d < 1) * 0.3, 0, 0.999)
            cv.arr[tb] = bands(tk, th["trim"], 0.3)[tb]
            inner = d == max(1, int(s * 0.3))
            cv.arr[inner, :3] = hexc(th["plate"][4])[:3]
        if panels:
            pm = np.zeros((cv.h, cv.w), bool)
            for k_ in range(1, panels + 1):
                pm |= np.abs(y - cv.h * k_ / (panels + 1)) < 0.6
            pm &= d > s
            cv.arr[pm, :3] = hexc(th["plate"][4])[:3]
            below = nshift(pm, 1, 0) & ~pm & (d > s)
            cv.arr[below, :3] = hexc(th["plate"][0])[:3]
        # pattern and its glow (inside the trim)
        m, g, ci = _pattern(th, cv, face, ph, seed)
        m = m & (d > (max(1, s * 0.3) if trim else 0))
        col = palette(np.clip(np.round(ci), 0, 4).astype(np.int32), th["glow"])
        cv.arr[m, :3] = col[m, :3]
        glow = np.where(m, g * energy, 0.0)
        if rivets and cv.w >= 3 * s and cv.h >= 3 * s:
            for (ry, rx) in ((s * 0.6, s * 0.6), (s * 0.6, cv.w - 1 - s * 0.6), (cv.h - 1 - s * 0.6, s * 0.6), (cv.h - 1 - s * 0.6, cv.w - 1 - s * 0.6)):
                rm = (np.abs(y - ry) <= max(1, s * 0.2)) & (np.abs(x - rx) <= max(1, s * 0.2))
                cv.arr[rm, :3] = hexc(th["trim"][0])[:3]
        # bevel: lit top/left edge, shaded bottom/right, then the outline
        cv.arr[(y == 1) | (x == 1), :3] = np.clip(cv.arr[(y == 1) | (x == 1), :3] * 1.25 + 0.05, 0, 1)
        cv.arr[(y == cv.h - 2) | (x == cv.w - 2), :3] *= 0.6
        e = (y == 0) | (x == 0) | (y == cv.h - 1) | (x == cv.w - 1)
        cv.arr[e, :3] = hexc(th["line"])[:3]
        cv.arr[..., 3] = 1
        return np.where(e, 0, glow)
    return w3_anim_box(fn)


def energy_face(th, seed, kind="core"):
    """A glowing part (a visor, a chest core, a gem, a crystal): bright energy swirling, all emissive."""
    def fn(cv, face, ph):
        t, u = cv.yy(), cv.xx()
        n = fshift(pnoise(max(cv.h, 2), max(cv.w, 2), 2.0, seed, 3), ph * max(cv.h, 2), 0)[:cv.h, :cv.w]
        if kind == "core":
            r = np.sqrt((u - 0.5) ** 2 + (t - 0.5) ** 2) * 2
            v = np.clip(1.1 - r * 0.8 + (n - 0.5) * 0.8 + 0.15 * math.sin(ph * math.tau * 2), 0, 0.999)
        elif kind == "visor":
            v = np.clip(0.6 + (n - 0.5) * 0.9 + 0.3 * np.sin((u * 2 - ph * 2) * math.tau), 0, 0.999)
        else:
            v = np.clip(0.35 + t * 0.3 + (n - 0.5) * 0.7, 0, 0.999)
        cv.arr[:] = bands(v, th["glow"], 0.3)
        cv.arr[..., 3] = 1
        return 0.55 + 0.45 * v
    return w3_anim_box(fn)


def _left(b, name, attach):
    m = mirrored_bone(b, name)
    m.attach = attach
    return m


def _o(origin, size, paint, inflate=0.0):
    return Cube(origin, size, paint, inflate)


def outfit_bones(key, crest=None, shoulder=None, orbit=None, back=None):
    """The shared armour: helm, breastplate, belt and tassets, two-layer pauldrons, vambraces, greaves and sabatons.
    crest(th) / shoulder(th) / back(th) add the set's own pieces (lists of Bones); orbit = (paint, count, R, y, speed)
    for shards circling the body."""
    th = OUTFIT_THEMES[key]
    P = lambda s, **k: armour_plate(th, s, **k)
    helm = Bone("helm", "head", cubes=[
        _o((-4.5, -8.5, -4.5), (9, 9, 9), P(901, panels=0)),
        _o((-3.5, -5.2, -4.8), (7, 1, 1), energy_face(th, 902, "visor")),
        _o((-0.5, -9.5, -5.0), (1, 6, 1), P(903, trim=False, rivets=False)),
        _o((-5.0, -6.5, -5.2), (10, 1, 2), P(904, trim=False, rivets=False)),
        _o((-5.0, -4.0, -5.0), (2, 4, 3), P(905, rivets=False)),
        _o((3.0, -4.0, -5.0), (2, 4, 3), P(906, rivets=False)),
        _o((-5.0, -9.0, -2.0), (10, 1, 7), P(907, trim=False, rivets=False)),
    ])
    chest = Bone("chest", "body", cubes=[
        _o((-4.5, -0.5, -2.6), (9, 8, 5), P(911, panels=1)),
        _o((-4.2, 0.0, -3.4), (4, 4, 1), P(917, rivets=False)),
        _o((0.2, 0.0, -3.4), (4, 4, 1), P(918, rivets=False)),
        _o((-1.5, 1.5, -3.9), (3, 3, 1), energy_face(th, 912, "core")),
        _o((-2.5, 4.5, -3.1), (5, 1, 1), P(919, trim=False, rivets=False)),
        _o((-2.0, 6.0, -3.1), (4, 1, 1), P(920, trim=False, rivets=False)),
        _o((-4.0, 0.0, 2.2), (8, 6, 1), P(910, rivets=False)),
        _o((-4.5, 7.5, -2.6), (9, 2, 5), P(913, trim=True, rivets=False)),
        _o((-4.0, 9.5, -2.8), (3, 3, 1), P(914, rivets=False)),
        _o((1.0, 9.5, -2.8), (3, 3, 1), P(915, rivets=False)),
        _o((-4.0, 9.5, 1.8), (8, 3, 1), P(916, rivets=False)),
        # fauld and hip plates close the gaps between the tassets, where the bare skin showed through
        _o((-1.0, 9.5, -2.8), (2, 3, 1), P(927, trim=False, rivets=False)),
        _o((-4.5, 9.5, -1.8), (1, 3, 4), P(928, trim=False, rivets=False)),
        _o((3.5, 9.5, -1.8), (1, 3, 4), P(929, trim=False, rivets=False)),
    ])
    arm = Bone("arm_r", "right_arm", cubes=[
        _o((-4.0, -3.0, -3.0), (6, 4, 6), P(921, panels=0)),
        _o((-4.5, -0.5, -3.3), (5, 2, 7), P(922, rivets=False)),
        _o((-3.5, 1.0, -2.5), (5, 4, 5), P(926, trim=False, panels=1, rivets=False)),
        _o((-3.5, 5.0, -2.5), (5, 5, 5), P(923, panels=1)),
        _o((-3.6, 6.5, -2.7), (1, 2, 1), energy_face(th, 924, "gem")),
        _o((-4.0, 3.5, -1.5), (1, 2, 3), P(925, trim=False, rivets=False)),
    ])
    leg = Bone("leg_r", "right_leg", cubes=[
        _o((-2.5, 0.0, -2.6), (5, 5, 5), P(931, panels=1)),
        _o((-2.0, 4.4, -3.4), (4, 2, 1), P(932, rivets=False)),
        _o((-1.0, 3.6, -3.9), (2, 1, 1), energy_face(th, 935, "gem")),
        _o((-2.5, 5.0, -2.6), (5, 1, 5), P(936, trim=False, rivets=False)),
        _o((-2.5, 6.0, -2.6), (5, 5, 5), P(933, panels=1)),
        _o((-2.5, 10.5, -3.6), (5, 2, 6), P(934, rivets=False), 0.1),
    ])
    bones = [helm, chest, arm, _left(arm, "arm_l", "left_arm"), leg, _left(leg, "leg_l", "left_leg")]
    for extra in (crest, shoulder, back):
        if extra:
            bones += extra(th)
    if orbit:
        paint, count, R, yy, speed = orbit
        for k in range(count):
            bones.append(Bone(f"orbit{k}", "body", (0, yy, 0), (0, k * 360 / count, 12 * (-1) ** k),
                              [Cube((R, yy - 1, -0.5), (1, 2, 1), paint(th))], anim={"type": "spin", "speed": speed},
                              emissive=True))
    return bones


def _horn(th, side, name, segs, base, step, rot0, bend, size0=2):
    """A curved horn: a chain of shrinking segments, each turned a little more than the last (parented)."""
    out = []
    parent = None
    x, y, z = base
    for i in range(segs):
        s = max(1, size0 - i // 2)
        piv = (x, y, z) if i == 0 else (0, 0, 0)
        b = Bone(f"{name}{i}", "head", piv if i == 0 else (x, y - step * i, z),
                 (rot0[0] + bend[0] * i, rot0[1], rot0[2] * side + bend[2] * i * side),
                 [Cube((x - s / 2, y - step * (i + 1), z - s / 2), (s, step, s), armour_plate(th, 950 + i, trim=False, rivets=False))],
                 parent=parent)
        out.append(b)
        parent = b.name
    return out


def horns(th):
    """Two heavy demon horns: rising from the brow, sweeping back low over the helm and hooking up at white-hot points.
    Overlapping segments (no gaps between them) taper 3 > 2 > 1; the last two burn."""
    path = [(3.6, -8.4, -2.0, 3), (4.5, -9.8, -1.6, 3), (5.4, -11.0, -0.9, 3), (6.2, -11.9, 0.2, 3),
            (6.8, -12.5, 1.5, 2), (7.2, -12.8, 2.9, 2), (7.4, -12.8, 4.3, 2), (7.5, -12.5, 5.7, 2),
            (7.5, -12.6, 7.0, 1), (7.4, -13.2, 8.0, 1), (7.2, -14.0, 8.7, 1)]
    cubes, hot = [], []
    for i, (x, y, z, sz) in enumerate(path):
        c = Cube((x - sz / 2, y - sz / 2, z - sz / 2), (sz, sz, sz),
                 energy_face(th, 970 + i, "gem") if i >= len(path) - 2 else armour_plate(th, 960 + i, trim=False, rivets=False))
        (hot if i >= len(path) - 2 else cubes).append(c)
    r = Bone("horn_r", "head", cubes=cubes)
    rt = Bone("horn_tip_r", "head", cubes=hot, emissive=True)
    return [r, _left(r, "horn_l", "head"), rt, _left(rt, "horn_tip_l", "head")]


def spikes(th, count=3, h=4, emissive=False, crystal=False):
    """A row of spikes standing up off the right pauldron (front to back), mirrored onto the left."""
    def fn(th_):
        cubes = []
        for i in range(count):
            z = -2 + i * 2 if count > 1 else 0
            hh = max(1, int(round(h - abs(i - (count - 1) / 2) * 1.2)))
            paint = energy_face(th_, 980 + i, "gem") if crystal else armour_plate(th_, 980 + i, trim=False, rivets=False)
            cubes.append(Cube((-3.0, -3.0 - hh, z - 0.5), (1, hh, 1), paint))
            cubes.append(Cube((-3.5, -3.0 - max(1, hh // 2), z - 1.0), (2, max(1, hh // 2), 2),
                              armour_plate(th_, 985 + i, trim=False, rivets=False)))
        b = Bone("spk_r", "right_arm", (-3.0, -3.0, 0), (0, 0, 18), cubes=cubes, emissive=emissive)
        return [b, _left(b, "spk_l", "left_arm")]
    return fn


def spine(th, n=5, emissive=False):
    def fn(th_):
        cubes = []
        for i in range(n):
            hh = 3 - abs(i - n // 2) // 2
            cubes.append(Cube((-0.5, 0.5 + i * 2.0, 2.4), (1, 1, hh), energy_face(th_, 990 + i, "gem") if emissive else
                              armour_plate(th_, 990 + i, trim=False, rivets=False)))
        return [Bone("spine", "body", cubes=cubes, emissive=emissive)]
    return fn


def crown_points(n=5, tall=5, emissive=True, kind="gem"):
    def fn(th):
        cubes = []
        for i in range(n):
            ang = math.pi * (i / (n - 1)) if n > 1 else 0
            x = -4 + 8 * i / max(1, n - 1)
            hh = int(round(tall - abs(i - (n - 1) / 2) * 1.0))
            cubes.append(Cube((x - 0.5, -8.5 - hh, -4.7), (1, hh, 1), energy_face(th, 1000 + i, kind)))
            cubes.append(Cube((x - 0.5, -8.5 - max(1, hh - 1), 3.7), (1, max(1, hh - 1), 1), energy_face(th, 1010 + i, kind)))
        return [Bone("crown", "head", cubes=cubes, emissive=emissive)]
    return fn


def fins(length=6, emissive=False):
    def fn(th):
        out = []
        for side, nm in ((1, "fin_r"), (-1, "fin_l")):
            x0 = 4.5 if side > 0 else -5.5
            cubes = [Cube((x0, -8.0 - k, -1.0 + k * 0.6), (1, 1, length - k), armour_plate(th, 1020 + k, trim=False, rivets=False)) for k in range(4)]
            out.append(Bone(nm, "head", cubes=cubes, emissive=emissive))
        return out
    return fn


def halo_ring(r=7, y=-6, z=6, emissive=True):
    def fn(th):
        cubes = []
        n = 28
        for i in range(n):
            a = i / n * math.tau
            cubes.append(Cube((math.cos(a) * r - 0.5, y + math.sin(a) * r - 0.5, z), (1, 1, 1), energy_face(th, 1030 + i % 6, "gem")))
            if i % 4 == 0:
                cubes.append(Cube((math.cos(a) * (r + 1.5) - 0.5, y + math.sin(a) * (r + 1.5) - 0.5, z), (1, 1, 1), energy_face(th, 1037, "gem")))
        return [Bone("halo", "head", (0, y, z), cubes=cubes, emissive=emissive, anim={"type": "spin", "speed": 0})]
    return fn


def plume(th):
    cubes = [Cube((-0.5, -11.5 - (2 - abs(k - 2)) , -3.5 + k * 1.8), (1, 3 + (2 - abs(k - 2)), 2), energy_face(th, 1040 + k, "gem")) for k in range(5)]
    return [Bone("plume", "head", cubes=cubes, emissive=True)]


def canisters(th):
    cubes = [Cube((-4, 0.5, 2.6), (3, 6, 2), armour_plate(th, 1050)), Cube((1, 0.5, 2.6), (3, 6, 2), armour_plate(th, 1051)),
             Cube((-3.5, 1.5, 4.5), (2, 4, 0), energy_face(th, 1052, "gem")), Cube((1.5, 1.5, 4.5), (2, 4, 0), energy_face(th, 1053, "gem"))]
    mask = [Cube((-2, -3.5, -5.6), (4, 3, 1), armour_plate(th, 1054, rivets=False)),
            Cube((-4.6, -4, -5.0), (2, 2, 1), energy_face(th, 1055, "gem")), Cube((2.6, -4, -5.0), (2, 2, 1), energy_face(th, 1056, "gem"))]
    return [Bone("tanks", "body", cubes=cubes), Bone("gasmask", "head", cubes=mask)]


def kabuto(th):
    cubes = [Cube((-5.5, -6.5, -5.0), (11, 1, 9), armour_plate(th, 1060, rivets=False))]
    moon = [Cube((-4.5 + i, -10.5 - (2 - abs(i - 4) // 2), -5.2), (1, 2 + (abs(i - 4) > 2), 1), energy_face(th, 1061 + i, "gem")) for i in range(9)]
    return [Bone("kabuto", "head", cubes=cubes), Bone("maedate", "head", cubes=moon, emissive=True)]


def dragon_head(th):
    snout = [Cube((-3, -4.5, -7.5), (6, 3, 3), armour_plate(th, 1070, rivets=False)),
             Cube((-2.5, -2.0, -7.0), (5, 1, 3), armour_plate(th, 1071, rivets=False)),
             Cube((-2.5, -4.0, -7.9), (1, 1, 1), energy_face(th, 1072, "gem")), Cube((1.5, -4.0, -7.9), (1, 1, 1), energy_face(th, 1073, "gem"))]
    return [Bone("snout", "head", cubes=snout)]


def coral(th):
    cubes = []
    for i, (x, h) in enumerate([(-3.5, 4), (-1.5, 6), (0.5, 5), (2.5, 3)]):
        cubes.append(Cube((x, -8.5 - h, -1 + (i % 2)), (1, h, 1), energy_face(th, 1080 + i, "gem")))
        cubes.append(Cube((x + (1 if i % 2 else -1), -8.5 - h + 2, -1 + (i % 2)), (1, 1, 1), energy_face(th, 1090 + i, "gem")))
    return [Bone("coral", "head", cubes=cubes, emissive=True)]


def antenna(th):
    cubes = [Cube((3.5, -12.5, 0), (1, 4, 1), armour_plate(th, 1100, trim=False, rivets=False)),
             Cube((3.0, -13.5, -0.5), (2, 1, 2), energy_face(th, 1101, "gem")),
             Cube((-4.5, -5.6, -4.9), (9, 1, 0), energy_face(th, 1102, "visor"))]
    return [Bone("antenna", "head", cubes=cubes, emissive=True)]


def shard(th):
    return energy_face(th, 1110, "gem")


OUTFITS = [
    ("magma_titan", "Magma Titan", "magma",
     "Armour of cooled obsidian split by rivers of lava that flow while you move, curling horns on the helm, molten "
     "spikes on the shoulders and embers circling you.",
     dict(crest=horns, shoulder=spikes(None, 3, 4), back=spine(None, 5), orbit=(shard, 4, 9, 6, 50))),
    ("frost_warden", "Frost Warden", "frost",
     "Glacier plate with frost spreading across it, a crown of ice crystals, crystal shoulders and ice shards "
     "turning round you.",
     dict(crest=crown_points(5, 6, True, "gem"), shoulder=spikes(None, 3, 4, emissive=True, crystal=True), orbit=(shard, 5, 9, 5, 36))),
    ("neon_runner", "Neon Runner", "neon",
     "Black street armour traced with circuits, pulses of pink and cyan racing through it, a light-strip visor and "
     "an antenna that blinks.",
     dict(crest=antenna, shoulder=spikes(None, 2, 3, emissive=True, crystal=True), back=spine(None, 4, emissive=True), orbit=(shard, 3, 8, 4, 70))),
    ("star_knight", "Star Knight", "cosmic",
     "Night-sky plate with gas clouds drifting across it and stars blinking on, a halo of starlight behind the helm.",
     dict(crest=halo_ring(7, -5, 5), shoulder=spikes(None, 3, 3), orbit=(shard, 6, 10, 3, 30))),
    ("blossom_samurai", "Blossom Samurai", "sakura",
     "Pink lacquered samurai armour with black lacing, a wide helm with a glowing crescent and petals of light "
     "turning round you.",
     dict(crest=kabuto, shoulder=None, orbit=(shard, 5, 9, 4, 28))),
    ("abyss_diver", "Abyss Diver", "ocean",
     "Deep-sea plate in shimmering scales with glowing coral on the helm and little lights drifting round you like "
     "plankton.",
     dict(crest=coral, shoulder=spikes(None, 2, 3), back=spine(None, 5, emissive=True), orbit=(shard, 4, 9, 5, 22))),
    ("tempest_lord", "Tempest Lord", "storm",
     "Storm-grey armour with gold trim that crackles with lightning, winged fins on the helm and sparks spinning "
     "round you.",
     dict(crest=fins(6), shoulder=spikes(None, 3, 4, emissive=True, crystal=True), orbit=(shard, 4, 9, 6, 90))),
    ("sun_paladin", "Sun Paladin", "royal",
     "White and gold paladin plate with gold filigree catching the light, a plume of light on the helm and a sun "
     "halo behind it.",
     dict(crest=lambda th: plume(th) + halo_ring(6, -6, 5)(th), shoulder=spikes(None, 2, 3), orbit=(shard, 3, 9, 6, 24))),
    ("biohazard", "Biohazard", "toxic",
     "Hazmat armour with a gas mask, glowing tanks on your back, warning stripes and toxic slime dripping down "
     "the plates.",
     dict(crest=canisters, shoulder=None, orbit=(shard, 4, 8, 8, 40))),
    ("dragon_knight", "Dragon Knight", "dragon",
     "Crimson dragon-scale armour with a dragon's snout and horns on the helm, ridged spines down your back and "
     "embers glowing between the scales.",
     dict(crest=lambda th: dragon_head(th) + horns(th), shoulder=spikes(None, 3, 3), back=spine(None, 6), orbit=(shard, 4, 9, 6, 44))),
]

for _id, _name, _key, _desc, _parts in OUTFITS:
    item(_id, _name, "OUTFIT", "SPECIAL", 0, _desc, outfit_bones(_key, **_parts), view=OUTFIT_VIEW,
         animation=dict(OUTFIT_ANIM))
