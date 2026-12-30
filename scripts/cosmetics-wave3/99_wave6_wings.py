# ---------------------------------------------------------------------------------------------- wave 6: wings (Evade 3.9)
# Seven of the wings that still shared the same feathered outline, redrawn as the thing they are named after: lollipops,
# a circuit board, dripping slime, a wireframe, bolts of lightning, a breaking wave and torn shadow.

def w6_pair(id, name, desc, up, lo, body=None, amp=(24, 12, 1.0), lo_pivot=(1.0, 5.0, W5_Z), lo_amp=7):
    """A wing from two painted lobes: up/lo = (outlines, painter)."""
    bones = [Bone("wing_r", "body", w5_u(W5_HINGE), cubes=[w5_plane(W5_Z, *up)], anim=wing_anim(*amp))]
    if lo:
        bones.append(Bone("low_r", "body", w5_u(lo_pivot), cubes=[w5_plane(W5_Z - 0.3, *lo)],
                          anim={"type": "wing_tip", "side": 1, "base": 3, "amp": lo_amp, "speed": amp[2]}, parent="wing_r"))
    w5_wing(id, name, desc, bones, [body] if body else [])


def w6_glow(cv, g, m):
    em_rgb(cv, cv.arr, np.clip(np.where(m, g, 0), 0, 1).astype(np.float32))


# ---- Candy Wings: a fan of swirl lollipops and candy canes

LOLLIES = [((11.6, -6.4), 5.2, ("#ff4f8b", "#ffffff"), 1), ((17.8, 0.6), 3.5, ("#5ad8c8", "#ffffff"), -1), ((9.6, 3.8), 3.2, ("#ffb02a", "#fff6d8"), 1)]
LOLLIES_LO = [((13.2, 9.2), 3.4, ("#a06af0", "#ffffff"), -1), ((6.4, 12.2), 3.0, ("#ff4f8b", "#fff0c8"), 1)]


def candy_lobe(lollies, cane=None):
    root = (0.4, 4.2)
    outs = [[root, (0.6, 3.2)]] + [[(c[0] + math.cos(a) * r, c[1] + math.sin(a) * r) for a in np.linspace(0, math.tau, 16)] for c, r, _, _ in lollies]
    if cane:
        outs.append(cane)

    def paint(F):
        cv, ph = F.cv, F.cv.phase
        allm = np.zeros(F.U.shape, bool)
        g = np.zeros(F.U.shape, np.float32)
        for c, r, _, _ in lollies:                                         # the sticks
            d, al = w5_line_dist(F, [root, c])
            m = d < 0.36
            put(cv, grow(m) & ~m, "#9a7a86")
            put(cv, m, "#fffaf2")
            put(cv, m & (d > 0.18), "#e6d4d2")
        if cane:
            d, al = w5_line_dist(F, cane)
            m = d < 0.62
            put(cv, grow(m) & ~m, "#7a0f26")
            stripe = ((al * 9 - ph) % 1) < 0.5
            put(cv, m & stripe, "#e8203f")
            put(cv, m & ~stripe, "#ffffff")
            put(cv, m & (d < 0.16), mix(hexc("#ffb0bc"), hexc("#ffffff"), 0.5))
        for c, r, (c1, c2), way in lollies:
            du, dy = F.U - c[0], F.Y - c[1]
            q, a = np.hypot(du, dy), np.arctan2(dy, du)
            m = q < r
            arm = ((a / math.tau * 5 + way * (q / r) * 1.25 - way * ph) % 1)
            k = arm < 0.5
            put(cv, grow(m) & ~m, mix(hexc(c1), hexc("#200818"), 0.6))
            shade = np.clip(0.94 + (-du - dy) / r * 0.13, 0.7, 1.08)
            col = np.where(k[..., None], hexc(c1), hexc(c2))
            cv.arr[m, :3] = np.clip(col[..., :3] * shade[..., None], 0, 1)[m]
            cv.arr[m, 3] = 1
            rim = m & (q > r - 0.28)
            cv.arr[rim, :3] *= 0.8
            shine = m & (np.abs(q - r * 0.72) < 0.24) & (np.abs(((a + 2.4 + math.pi) % math.tau) - math.pi) < 0.42)
            put(cv, shine, "#ffffff")
            g = np.where(m, 0.1, g)
            g = np.where(shine, 0.7, g)
            allm |= m
        w6_glow(cv, g, allm)
    return outs, paint


CANDY_CANE = [(0.8, 2.4), (4.0, -4.6), (6.4, -10.6), (5.4, -12.8), (3.2, -12.4), (2.6, -10.4)]


def candy_bow_fn(cv, face, ph):
    k = ((cv.yy() * 8 + cv.xx() * 1.0) % 2) < 1
    cv.arr[:] = np.where(k[..., None], hexc("#ff4f8b"), hexc("#ffffff"))
    return None


w6_pair("candy_wings", "Candy Wings", "A sugar rush in the shape of wings: big swirl lollipops turning on their sticks and a striped candy cane.",
        candy_lobe(LOLLIES, CANDY_CANE), candy_lobe(LOLLIES_LO),
        Bone("thorax", "body", (0, 3, 2.5), cubes=[Cube((-1, 0, 2), (2, 8, 3), w3_anim_box(candy_bow_fn, "#a01a4a"))]))


# ---- Circuit Wings: two cut circuit boards, pulses of light running along the traces into chips

PCB_UP = [(0.4, 2.4), (4.4, -1.6), (4.4, -4.6), (8.4, -8.6), (13.4, -8.6), (15.4, -10.6), (20.4, -10.6), (20.4, -6.6), (17.4, -3.6), (17.4, -0.6),
          (13.4, 3.4), (6.4, 3.4), (4.4, 5.4), (0.4, 5.4)]
PCB_LO = [(0.6, 4.6), (12.6, 4.6), (15.6, 7.6), (15.6, 10.6), (11.6, 14.6), (11.6, 17.6), (8.6, 20.6), (6.6, 18.6), (6.6, 13.6), (0.6, 7.6)]
PCB_T_UP = [[(0.6, 3.4), (4.6, 0.4), (9.4, 0.4), (12.4, -2.6), (16.2, -2.6)], [(0.6, 4.2), (5.4, 2.2), (12.4, 2.2)],
            [(4.6, 0.4), (6.0, -3.4), (9.0, -6.4), (12.4, -6.4)], [(12.4, -6.4), (15.8, -9.2), (19.0, -9.2)], [(12.4, -2.6), (15.0, -5.4), (18.8, -7.6)],
            [(6.0, -3.4), (10.0, -3.4)]]
PCB_T_LO = [[(1.0, 5.6), (6.0, 5.8), (9.6, 9.0), (9.6, 13.4), (8.6, 14.6), (8.6, 18.6)], [(6.0, 5.8), (11.8, 5.8), (14.2, 8.4)],
            [(9.6, 9.0), (13.6, 10.4)], [(2.0, 7.0), (7.8, 12.4)]]
PCB_C_UP = [(9.6, -6.4, 3.0, 2.0), (9.6, -1.6, 2.4, 1.6)]
PCB_C_LO = [(9.8, 9.4, 2.6, 2.6)]


def pcb_lobe(poly, traces, chips, off):
    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(poly)
        put(cv, grow(m) & ~m, "#04120e")
        weave = ((np.floor(F.U * 4) + np.floor(F.Y * 4)) % 2) * 0.2
        cv.arr[m] = bands(np.clip(0.3 + weave + (F.Y + 8) / 50, 0, 0.999), ["#1c7a52", "#12593c", "#0b3f2c"], 0.2)[m]
        rim = m & grow(~m, 2)
        put(cv, rim, "#d8a83a")
        put(cv, lit_rim(m, 1), "#ffe48a")
        g = np.zeros(F.U.shape, np.float32)
        for i, t in enumerate(traces):
            d, al = w5_line_dist(F, t)
            tr = m & (d < 0.2) & ~rim
            put(cv, tr, "#3fd89a")
            run = np.exp(-((((al - ph * 2 + off + i * 0.29) % 1.0) - 0.5) / 0.1) ** 2)
            cv.arr[tr, :3] = mix(cv.arr[tr, :3], hexc("#eafff4")[:3], run[tr][:, None])
            g = np.where(tr, 0.25 + 0.75 * run, g)
            for (x, y) in (t[0], t[-1]):                                    # solder pads
                q = np.hypot(F.U - x, F.Y - y)
                put(cv, m & (q < 0.52), "#ffd86a")
                put(cv, m & (q < 0.22), "#0b3f2c")
                g = np.where(q < 0.52, 0.12, g)
        for i, (x, y, w, h) in enumerate(chips):
            u, v = np.abs(F.U - x), np.abs(F.Y - y)
            pins = (u < w / 2 + 0.5) & (v < h / 2 - 0.1) & (((F.Y - y) * 2 % 1) < 0.5)
            put(cv, m & pins, "#dfe6ee")
            c = (u < w / 2) & (v < h / 2)
            put(cv, c, "#171b24")
            put(cv, c & ((v > h / 2 - 0.2) | (u > w / 2 - 0.2)), "#313848")
            led = (np.abs(F.U - x + w / 4) < 0.26) & (np.abs(F.Y - y) < 0.26)
            on = math.cos((ph * 2 + i * 0.5 + off) * math.tau) > 0
            put(cv, led, "#7affc0" if on else "#1f6a4a")
            g = np.where(pins | c, 0, g)
            g = np.where(led & on, 1.0, g)
        w6_glow(cv, g, m)
    return [poly], paint


def pcb_core_fn(cv, face, ph):
    t = cv.yy()
    cv.arr[:] = bands(np.abs(cv.xx() - 0.5) * 1.2, ["#3a4254", "#232938", "#141824"], 0.2)
    k = (np.abs(((t * 4) % 1) - 0.5) < 0.22) & (np.abs(cv.xx() - 0.5) < 0.3)
    p = 0.35 + 0.65 * np.exp(-((((t - ph) % 1) - 0.5) / 0.2) ** 2)
    cv.arr[k, :3] = mix(hexc("#1f8a5a"), hexc("#d8ffec"), p[..., None])[k][..., :3]
    return k * p


w6_pair("circuit_wings", "Circuit Wings", "A pair of cut circuit boards with gold edges, pulses of light racing down the traces into their chips.",
        pcb_lobe(PCB_UP, PCB_T_UP, PCB_C_UP, 0.0), pcb_lobe(PCB_LO, PCB_T_LO, PCB_C_LO, 0.4),
        Bone("thorax", "body", (0, 3, 2.5), cubes=[Cube((-1, 0, 2), (2, 8, 3), w3_anim_box(pcb_core_fn, "#0a0d14"))]), amp=(22, 7, 0.9))


# ---- Venom Wings: two splashes of slime caught mid-air, dripping, bubbles swelling and popping in them

def slime_outline(ph):
    top = [(0.4, 2.0), (3.0, -4.0), (4.6, -5.0), (5.4, -9.6), (6.8, -9.8), (7.6, -6.2), (10.6, -7.6), (13.0, -12.4), (14.6, -12.2), (14.6, -7.6),
           (18.6, -8.6), (20.4, -7.4), (17.0, -3.8), (18.0, -1.2)]
    out = list(top)
    for i, (u, w) in enumerate(((16.6, 1.3), (13.0, 1.5), (9.4, 1.4), (5.8, 1.5), (2.8, 1.2))):
        L = (5.0, 9.2, 13.0, 9.4, 6.4)[i] + 1.7 * math.sin(ph * math.tau + i * 2.3)
        base = (1.2, 3.0, 4.6, 5.0, 4.6)[i]
        out += [(u + w * 0.62, base), (u + w * 0.62, base + L * 0.55), (u + w * 0.8, base + L), (u, base + L + 1.1), (u - w * 0.8, base + L), (u - w * 0.6, base + L * 0.5), (u - w * 0.9, base + 0.6)]
    return w5_spline(out, 6)


def slime_wing():
    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(slime_outline(ph))
        n = pnoise(cv.h, cv.w, 3.0, 1201, octaves=3)
        wob = 0.5 + 0.5 * np.sin(F.U * 0.7 + F.Y * 0.35 - ph * math.tau)
        put(cv, grow(m) & ~m, "#0b2e0c")
        cv.arr[m] = bands(np.clip(0.1 + n * 0.55 + wob * 0.3, 0, 0.999), ["#d4ff6a", "#8cf03a", "#4cc424", "#23861c", "#125a18"], 0.35)[m]
        cv.arr[m, 3] = 0.9
        hi = lit_rim(m, 2) & m
        put(cv, hi, "#f0ffb8")
        lo = shade_rim(m, 2) & m
        cv.arr[lo, :3] *= 0.7
        g = np.where(m, 0.22 + 0.2 * wob, 0)
        g = np.where(hi, 0.6, g)
        for k, (u, y, r) in enumerate(((5.2, -1.4, 1.3), (10.2, -2.8, 1.7), (14.6, -4.6, 1.2), (8.2, 3.2, 1.0), (13.2, 1.4, 1.1), (3.4, 2.4, 0.8))):
            q = (ph + k * 0.37) % 1                                        # a bubble swells, then pops
            R = r * (0.35 + 0.75 * min(1, q * 1.25))
            d = np.hypot(F.U - u, F.Y - y + q * 0.8)
            if q < 0.86:
                put(cv, m & (np.abs(d - R) < 0.14), "#0f4a14")
                b = m & (d < R - 0.14)
                cv.arr[b, :3] = mix(cv.arr[b, :3], hexc("#eaffa0")[:3], 0.45)
                put(cv, m & (np.hypot(F.U - u + R * 0.36, F.Y - y + q * 0.8 + R * 0.36) < R * 0.24), "#ffffff")
            else:
                put(cv, m & (np.abs(d - R * 1.2) < 0.13) & (np.sin(np.arctan2(F.Y - y, F.U - u) * 5) > 0), "#f0ffb8")
        w6_glow(cv, g, m)
    return [slime_outline(k / 8) for k in range(8)], paint


def slime_core_fn(cv, face, ph):
    n = np.roll(pnoise(cv.h, cv.w, 2.5, 1210, octaves=2), int(ph * cv.h), 0)
    cv.arr[:] = bands(n, ["#d4ff6a", "#7ae03a", "#35a020", "#17641a"], 0.35)
    return 0.3 + 0.4 * (n < 0.4)


w6_pair("venom_wings", "Venom Wings", "Two splashes of toxic slime frozen mid-air, long drips stretching off them while bubbles swell and pop.",
        slime_wing(), None, Bone("thorax", "body", (0, 3, 2.5), cubes=[Cube((-1, 0, 2), (2, 7, 3), w3_anim_box(slime_core_fn, "#0b2e0c"))]), amp=(24, 11, 0.9))


# ---- Hologram Wings: a low-poly wireframe, scan lines rolling down it

HOLO_P = [(0.4, 2.6), (4.2, -3.8), (9.0, -7.0), (14.4, -11.0), (21.4, -13.0), (19.4, -6.6), (20.6, -1.6), (15.4, -3.4), (10.4, -1.4), (6.0, 1.6), (13.8, 2.2),
          (17.6, 5.0), (12.2, 6.8), (6.6, 6.4), (1.0, 6.2), (13.4, 11.4), (8.6, 11.6), (9.6, 17.4), (5.0, 11.0)]
HOLO_T = [(0, 1, 9), (1, 2, 8), (1, 8, 9), (2, 3, 7), (2, 7, 8), (3, 4, 5), (3, 5, 7), (5, 6, 7), (8, 7, 10), (7, 6, 10), (9, 8, 10), (10, 6, 11), (9, 10, 13), (10, 11, 12),
          (10, 12, 13), (0, 9, 14), (9, 13, 14), (13, 12, 16), (12, 11, 15), (12, 15, 16), (16, 15, 17), (13, 16, 18), (14, 13, 18), (18, 16, 17)]


def holo_wing():
    polys = [[HOLO_P[i] for i in t] for t in HOLO_T]

    def paint(F):
        cv, ph = F.cv, F.cv.phase
        g = np.zeros(F.U.shape, np.float32)
        scan = np.exp(-((((F.Y + 13) / 32 - ph) % 1.0) - 0.5) ** 2 / 0.006)
        line = ((F.Y * 2) % 1) < 0.5
        for k, p in enumerate(polys):
            m = F.mask(p)
            tone = (k * 5 % 7) / 7
            tw = 0.5 + 0.5 * math.cos((ph + tone) * math.tau)
            cv.arr[m, :3] = mix(hexc("#0a6fae"), hexc("#7af6ff"), 0.15 + 0.5 * tone + 0.25 * tw)[..., :3]
            cv.arr[m, 3] = np.where(line, 0.52, 0.34)[m]
            g = np.where(m, 0.3 + 0.25 * tw, g)
        for p in polys:
            d, _ = w5_line_dist(F, p + p[:1])
            e = d < 0.15
            put(cv, e, "#5af0ff")
            g = np.where(e, 0.9, g)
        for u, y in HOLO_P:
            n = np.abs(F.U - u) + np.abs(F.Y - y) < 0.52
            put(cv, n, "#ffffff")
            g = np.where(n, 1.0, g)
        on = cv.arr[..., 3] > 0
        s = on & (scan > 0.3)
        cv.arr[s, :3] = mix(cv.arr[s, :3], np.ones(3, np.float32), (scan * 0.7)[s][:, None])
        g = np.maximum(g, scan * on)
        w6_glow(cv, g, on)
    return polys, paint


def holo_core_fn(cv, face, ph):
    k = (((cv.yy() * 6 - ph) % 1) < 0.5)
    cv.arr[:] = hexc("#0c4a78")
    cv.arr[k, :3] = hexc("#5af0ff")[:3]
    return np.where(k, 0.95, 0.2)


w6_pair("hologram_wings", "Hologram Wings", "Low-poly wings projected in blue light: glowing wireframe, flickering facets and a scan line rolling through.",
        holo_wing(), None, Bone("thorax", "body", (0, 3, 2.5), cubes=[Cube((-0.5, 1, 2.5), (1, 6, 2), w3_anim_box(holo_core_fn, "#7af6ff"))]), amp=(24, 10, 1.0))


# ---- Thunderbird Wings: a painted shoulder and five feathers that are bolts of lightning

def bolt_poly(tip, root, w):
    """A zigzag bolt from root to tip."""
    r, t = np.array(root, float), np.array(tip, float)
    L = np.hypot(*(t - r))
    e = (t - r) / L
    n = np.array([-e[1], e[0]])
    at = lambda a, s: tuple(r + e * a * L + n * s * w)
    return [at(0, -0.7), at(0.34, -1.0), at(0.32, -0.25), at(0.66, -0.75), at(0.63, -0.05), at(1.0, 0.25), at(0.52, 0.95), at(0.56, 0.35), at(0.2, 1.05), at(0.23, 0.5), at(0, 0.7)]


TB_ARM = w5_spline([(0.3, 2.2), (2.8, -2.8), (7.0, -6.6), (11.0, -8.4), (12.2, -6.8), (10.4, -3.6), (7.4, 0.6), (4.0, 4.6), (0.8, 5.6)])
TB_UP = [bolt_poly((22.4, -12.8), (9.4, -6.6), 1.75), bolt_poly((22.6, -5.0), (9.2, -4.4), 1.75), bolt_poly((19.6, 3.0), (7.8, -1.8), 1.7)]
TB_LO = [bolt_poly((15.0, 10.6), (5.4, 1.4), 1.65), bolt_poly((9.0, 16.4), (2.8, 3.6), 1.6)]


def tb_lobe(bolts, arm, k0):
    polys = bolts + ([arm] if arm else [])

    def paint(F):
        cv, ph = F.cv, F.cv.phase
        g = np.zeros(F.U.shape, np.float32)
        allm = np.zeros(F.U.shape, bool)
        for k, p in enumerate(bolts[::-1]):
            m = F.mask(p)
            strike = math.exp(-((((ph * 2 - (k + k0) / 5) % 1.0) - 0.3) / 0.16) ** 2)
            root = np.mean([p[0], p[-1]], 0)
            r = np.hypot(F.U - root[0], F.Y - root[1]) / 14
            put(cv, grow(m, 2) & ~m, "#1a2a6a")
            deep = m & ~grow(~m, 3)
            cv.arr[m] = bands(np.clip(0.72 - r * 0.3 - strike * 0.4, 0, 0.999), ["#ffffff", "#ffee7a", "#ffc82a", "#e88a12"], 0.35)[m]
            cv.arr[deep] = bands(np.clip(0.4 - r * 0.2 - strike * 0.4, 0, 0.999), ["#ffffff", "#fff6b0", "#ffe04a"], 0.35)[deep]
            g = np.where(m, 0.4 + 0.6 * strike, np.where(grow(m, 2), 0, g))
            allm |= m
        if arm:
            m = F.mask(arm)
            put(cv, grow(m, 2) & ~m, "#0c1230")
            d = np.hypot(F.U + 1.0, F.Y - 6.0)
            band = np.floor(d / 1.7).astype(int) % 5
            cv.arr[m] = palette(band, ["#2a4ab8", "#1c2f80", "#38b8d8", "#1c2f80", "#f4f0e0"])[m]
            tooth = m & (band == 4) & ((np.arctan2(F.Y - 6, F.U + 1) * d / 1.1 % 1) < 0.45)
            put(cv, tooth, "#e8483a")
            seam = m & (np.abs((d / 1.7) % 1 - 0.04) < 0.05)
            put(cv, seam, "#0c1230")
            put(cv, lit_rim(m, 2) & m, "#ffd84a")
            q = np.hypot(F.U - 7.6, F.Y + 3.8)
            sun = m & (q < 1.7)
            put(cv, sun, "#0c1230")
            put(cv, m & (q < 1.45), "#ffd84a")
            put(cv, m & (q < 0.8), "#ffffff")
            g = np.where(m, 0, g)
            g = np.where(m & (q < 1.45), 0.5 + 0.4 * math.cos(ph * math.tau), g)
            allm |= m
        w6_glow(cv, g, allm)
    return polys, paint


w6_pair("thunderbird_wings", "Thunderbird Wings", "A painted totem shoulder whose feathers are bolts of lightning, striking one after another down the wing.",
        tb_lobe(TB_UP, TB_ARM, 0), tb_lobe(TB_LO, None, 3),
        w5_thorax(["#fff6b0", "#ffd84a", "#2a4ab8", "#1c2f80"], "#0c1230", glow="#ffffff"), amp=(24, 11, 1.1), lo_pivot=(2.0, 3.0, W5_Z))


# ---- Tidal Wings: a breaking wave, curling over at the crest, foam running down its face

TIDE_UP = w5_spline([(0.4, 3.4), (3.6, -2.8), (8.8, -8.4), (14.6, -11.2), (19.4, -10.6), (21.8, -7.4), (21.4, -4.0), (19.0, -2.4), (17.0, -3.8), (17.6, -5.8),
                     (16.2, -7.0), (13.4, -5.4), (12.0, -1.6), (13.0, 2.4), (9.6, 5.0), (4.6, 6.6), (0.8, 6.4)], 8)
TIDE_LO = w5_spline([(0.6, 4.6), (5.6, 4.0), (10.6, 4.4), (14.6, 6.6), (15.8, 9.6), (14.2, 11.8), (12.2, 11.0), (12.4, 9.2), (10.6, 8.6), (9.0, 10.6), (9.0, 14.4),
                     (6.4, 13.4), (3.2, 10.4), (1.0, 7.6)], 8)
SEA = ["#d8fcff", "#7ae8f4", "#2ab8dc", "#1580ba", "#0f5490", "#0a3566"]


def tide_lobe(poly, eye, seed):
    def paint(F):
        cv, ph = F.cv, F.cv.phase
        m = F.mask(poly)
        r, a = np.hypot(F.U - eye[0], F.Y - eye[1]), np.arctan2(F.Y - eye[1], F.U - eye[0])
        flow = r * 0.42 + a / math.tau * 3                                          # water wound round the curl
        s = 0.5 + 0.5 * np.sin((flow - ph) * math.tau)
        n = pnoise(cv.h, cv.w, 3.0, 1230 + seed, octaves=3)
        put(cv, grow(m) & ~m, "#06264a")
        edge = np.clip(r / 16, 0, 1)
        cv.arr[m] = bands(np.clip(0.2 + 0.5 * edge + 0.22 * s + (n - 0.5) * 0.25, 0, 0.999), SEA, 0.3)[m]
        cv.arr[m, 3] = 0.93
        streak = m & (np.abs(((flow - ph) % 1) - 0.25) < 0.045) & (n > 0.4)
        put(cv, streak, "#eaffff")
        lip = m & grow(~m, 6)
        foam = lip & (((F.U + F.Y * 0.4) > 6) | (r < 7)) & (np.sin(F.U * 3.1 + ph * math.tau) + np.sin(F.Y * 3.7 - ph * math.tau) + n * 2 > 0.55)
        put(cv, foam, "#ffffff")
        put(cv, foam & ~lit_rim(foam, 1) & (n < 0.45), "#c8f0fa")
        g = np.where(m, 0.1 + 0.12 * s, 0)
        g = np.where(streak, 0.5, np.where(foam, 0.3, g))
        for k in range(4):                                                   # spray thrown off the curl
            q = (ph + k / 4) % 1
            u, y = eye[0] - 0.6 + 1.6 * k - 1.2, eye[1] + 1.0 + q * 3.4
            put(cv, ~grow(m, 1) & (np.hypot(F.U - u, F.Y - y) < 0.36 * (1 - q)), "#c8f6ff")
        w6_glow(cv, g, m)
    box = [(eye[0] - 3, eye[1]), (eye[0] + 4, eye[1] + 5)]
    return [poly, box], paint


w6_pair("tidal_wings", "Tidal Wings", "Two breaking waves that curl over at the crest, foam and spray running off them as the water rolls round.",
        tide_lobe(TIDE_UP, (16.6, -3.6), 1), tide_lobe(TIDE_LO, (12.0, 10.4), 2),
        w5_thorax(["#d8fcff", "#7ae8f4", "#1580ba", "#0a3566"], "#06264a", glow="#ffffff"), amp=(25, 12, 0.8))


# ---- Shadow Wings: torn cloth of shadow, its ends boiling away to smoke, a row of eyes opening in the dark

SHADE_UP = [(0.4, 2.4), (3.0, -4.4), (7.0, -9.4), (12.0, -12.6), (18.6, -14.0), (15.4, -10.6), (21.6, -9.2), (16.4, -6.6), (22.0, -3.2), (15.6, -2.4), (19.4, 2.6),
            (12.8, 1.2), (14.6, 6.0), (8.6, 3.6), (4.6, 5.6), (0.8, 5.6)]
SHADE_LO = [(0.6, 4.0), (6.2, 3.0), (10.6, 4.2), (16.6, 9.6), (11.6, 8.6), (13.6, 14.6), (9.0, 11.4), (9.0, 19.0), (6.0, 13.4), (4.6, 16.4), (3.0, 10.4), (1.0, 7.6)]


def shade_lobe(poly, eyes, seed):
    root = (0.4, 3.4)

    def paint(F):
        cv, ph = F.cv, F.cv.phase
        T = ph * math.tau
        n = pnoise(cv.h, cv.w, 3.4, 1250 + seed, octaves=3)
        r = np.hypot(F.U - root[0], F.Y - root[1])
        warp = np.clip((r - 7) / 12, 0, 1)                                   # the ends waver, the root holds still
        U, Y = F.U.copy(), F.Y.copy()
        F.U = U + warp * 0.8 * np.sin(Y * 0.8 + T + seed)
        F.Y = Y + warp * 0.8 * np.cos(U * 0.7 - T)
        m = np.zeros(U.shape, bool)
        for (xa, ya), (xb, yb) in zip(poly, poly[1:] + poly[:1]):
            if ya != yb:
                m ^= ((ya > F.Y) != (yb > F.Y)) & (F.U < (xb - xa) * (F.Y - ya) / (yb - ya) + xa)
        F.U, F.Y = U, Y
        gone = np.clip(warp * 1.35 - 0.45, 0, 1) * 0.75 + 0.10 * np.sin(n * 20 - T)
        m &= ~((n * 0.9 + 0.2 < gone * 0.82))
        cv.arr[m] = bands(np.clip(0.2 + n * 0.75, 0, 0.999), ["#4a3a72", "#2c2148", "#1a1330", "#0d091a"], 0.35)[m]
        cv.arr[m, 3] = (np.round((0.97 - 0.3 * warp) * 8) / 8)[m]
        rim = m & grow(~m, 1)
        put(cv, rim, "#8a4af0")
        cv.arr[rim, :3] = mix(cv.arr[rim, :3], hexc("#e0b8ff")[:3], (0.5 * warp)[rim][:, None])
        g = np.where(rim, 0.35 + 0.5 * warp, 0)
        for k, (u, y, w, tilt) in enumerate(eyes):
            op = np.clip(1.6 * math.sin(((ph + k * 0.23 + seed * 0.31) % 1) * math.pi) - 0.15, 0, 1)
            du, dy = U - u, Y - y - (U - u) * tilt
            e = (np.abs(du) < w) & (np.abs(dy) < 0.62 * w * op * (1 - (du / w) ** 2))
            put(cv, m & grow(e, 1) & ~e, "#05030a")
            put(cv, m & e, "#c06aff")
            put(cv, m & e & (np.abs(du) < w * 0.45), "#f4e0ff")
            put(cv, m & e & (np.abs(du) < 0.16), "#12041e")
            g = np.where(e, 1.0, g)
        w6_glow(cv, g, m)
    pad = [(p[0] * 1.03, p[1] * 1.05) for p in poly]
    return [pad], paint


w6_pair("shadow_wings", "Shadow Wings", "Torn wings of living shadow, their ends boiling away into smoke while violet eyes open and close in the dark.",
        shade_lobe(SHADE_UP, [(6.4, -4.4, 1.5, -0.5), (11.4, -6.6, 1.25, -0.35), (10.2, -1.4, 1.15, 0.1), (4.6, 1.4, 0.95, -0.2)], 0),
        shade_lobe(SHADE_LO, [(6.6, 7.0, 1.1, 0.4), (4.4, 10.4, 0.75, 0.7)], 1),
        w5_thorax(["#4a3a72", "#2c2148", "#1a1330", "#0d091a"], "#05030a", glow="#c06aff"), amp=(26, 13, 0.8))
