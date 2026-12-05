# ---------------------------------------------------------------------------------------------- wave 3: animated capes
# Run inside build-cosmetics.py (exec'd into its globals: every helper there is in scope).
#
# Every cape here is special (animated): 24 frames at 16 texels per unit on the hand-laid HD cape (CAPE_HD), painted as
# smooth fields and then snapped to the cape's own palette in crisp bands (mc_crisp), with the bright parts lit in
# emissive.png. Everything that moves does so by whole cycles per loop: tileable noise slid by whole tiles, sines with
# whole-number frequencies, particles that wrap, so the last frame runs into the first without a jump.

W3_FRAMES = 24


def w3_grid(cv):
    """Pixel rows/cols, and u (0..1 across) / v (0..1 down) at texel centres."""
    y, x = cv.grid()
    return y, x, (x + 0.5) / cv.w, (y + 0.5) / cv.h


def w3_noise(cv, cells, seed, octaves=4, dy=0.0, dx=0.0, tile_h=None, gain=0.5):
    """Tileable fbm, `tile_h` rows tall (default the face's height; tiled down the face), slid by (dy, dx) texels."""
    th = tile_h or cv.h
    n = pnoise(th, cv.w, cells, seed, octaves, gain)
    if th != cv.h:
        n = np.tile(n, (cv.h // th + 1, 1))[:cv.h]
        th = cv.h if cv.h % th else th
    return np.roll(np.roll(n, int(round(dy)) % cv.h, 0), int(round(dx)) % cv.w, 1)


def w3_fill(cv, rgb):
    cv.arr[..., :3] = rgb[..., :3] if rgb.ndim == 3 else hexc(rgb)[:3]
    cv.arr[..., 3] = 1


def w3_glow(cv, a, col=None):
    """Emissive where a (0..1) is above zero, in `col` or the albedo's own colour."""
    a = np.clip(a, 0, 1).astype(np.float32)
    if col is None:
        em_rgb(cv, cv.arr, a)
    else:
        c = hexc(col)
        cv.em[..., :3] = np.where(a[..., None] > 0, c[:3], cv.em[..., :3])
        cv.em[..., 3] = np.maximum(cv.em[..., 3], a)


def w3_paint(cv, mask, col, glow=0.0):
    put(cv, mask, col, glow)


def w3_ring(cv, cx, cy, r0, r1, ky=1.0):
    y, x, _, _ = w3_grid(cv)
    d = np.sqrt((x + 0.5 - cx) ** 2 + ((y + 0.5 - cy) * ky) ** 2)
    return (d >= r0) & (d < r1)


def w3_polar(cv, cx, cy):
    y, x, _, _ = w3_grid(cv)
    dx, dy = x + 0.5 - cx, y + 0.5 - cy
    return np.sqrt(dx * dx + dy * dy), np.arctan2(dy, dx)


W3_CAPES = []


def w3_cape(id, name, desc, outer, pal, trim, lining, phys=(0.45, 1.1, 1.1), em_pal=None, frametime=2, edge=0.12):
    """Registers one animated HD cape: `outer` paints the field (cv.arr colours, cv.em glow); then the crisp palette,
    the collar and hem binding (trim: colour, light, stitch) and the quilted lining (top, bottom, thread)."""
    def painter(cv):
        cv.arr[...] = 0
        cv.arr[..., 3] = 1
        outer(cv)
        mc_crisp(cv, pal, edge=edge, em_cols=em_pal, alpha=False)
        # the collar binding without the gold running stitch (a fine dotted line at the shoulders that read as a
        # rendering glitch on the website and in the Wardrobe): a solid thread-coloured piping instead
        mc_cape_trim(cv, trim[0], trim[1], stitch=None)
        top = cape_top(cv)
        if top >= 4:
            cv.arr[top // 2, :, :3] = mix(hexc(trim[1]), hexc(trim[2]), 0.45)[:3]
    item(id, name, "CAPE", "SPECIAL", 0, desc, cape_bones_hd(painter, lining_hd(*lining, edge_stitch=False)), layout=CAPE_HD,
         view=CAPE_VIEW, animation=dict(CAPE_HD_FX, frames=W3_FRAMES, frametime=frametime, interpolate=False),
         physics={"stiffness": phys[0], "lift": phys[1], "sway": phys[2]})
    W3_CAPES.append(id)


# ---- Lava Flow: molten rock pouring down under drifting black crust plates, white-hot where the crust splits

LAVA_PAL = ["#120606", "#2a0c08", "#4a120a", "#7a1a0a", "#b8300c", "#ec5a12", "#ff8f1f", "#ffc23a", "#ffe98a", "#fffbe0"]


def lava_flow_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    flow = w3_noise(cv, 2.5, 301, 4, dy=ph * cv.h)
    warp = w3_noise(cv, 4, 302, 3, dy=ph * cv.h / 2, tile_h=cv.h // 2)
    heat = np.clip(flow * 1.2 + (warp - 0.5) * 0.6 + v * 0.35 - 0.25, 0, 1)
    crust = w3_noise(cv, 5, 303, 3, dy=ph * cv.h) + (warp - 0.5) * 0.3
    plates = crust > 0.53
    col = palette(levels(heat, 10, 0.35), LAVA_PAL)
    col[plates] = palette(levels(np.clip((crust - 0.53) * 3, 0, 1), 3, 0.3), ["#3a1410", "#24100c", "#160a08"])[plates]
    edge = plates & ~(nshift(plates, 1, 0) & nshift(plates, -1, 0) & nshift(plates, 0, 1) & nshift(plates, 0, -1))
    col[edge, :3] = hexc("#ff7a1a")[:3]
    w3_fill(cv, col)
    w3_glow(cv, np.where(plates, edge * 0.7, 0.25 + heat * 0.75))


w3_cape("lava_flow_cape", "Lava Flow Cape",
        "Molten rock pours down the cape under drifting plates of black crust, glowing white-hot where they split.",
        lava_flow_outer, LAVA_PAL + ["#3a1410", "#24100c", "#160a08"], ("#1a0a08", "#5a2010", "#ff8f1f"),
        ("#2a0c08", "#0e0404", "#ff6a1a"), phys=(0.55, 1.0, 1.0), frametime=3)


# ---- Thunderstorm: rolling storm clouds lit from inside, and a forked bolt that strikes down the middle twice a loop

STORM_PAL = ["#06070e", "#0c1020", "#141a32", "#1e2846", "#2c3a5e", "#46587e", "#6e84aa", "#a8c0e8", "#e8f4ff", "#ffffff",
             "#7ad8ff"]


def thunder_bolt_mask(cv, seed, x0, width):
    rng = np.random.default_rng(seed)
    pts = [(x0, cape_top(cv) + 2)]
    y = pts[0][1]
    x = x0
    while y < cv.h - 6:
        y += rng.integers(10, 22)
        x = np.clip(x + rng.integers(-18, 19), 18, cv.w - 18)
        pts.append((float(x), float(min(y, cv.h - 6))))
    main = pmask(cv, lambda d: d.line(pts, fill=255, width=width, joint="curve"))
    k = rng.integers(2, len(pts) - 1)
    bx, by = pts[k]
    br = [(bx, by)]
    for _ in range(3):
        bx, by = bx + rng.integers(-24, 25), by + rng.integers(10, 20)
        br.append((float(np.clip(bx, 6, cv.w - 6)), float(min(by, cv.h - 6))))
    fork = pmask(cv, lambda d: d.line(br, fill=255, width=max(1, width - 1), joint="curve"))
    return main, fork


def thunderstorm_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    f = int(round(ph * W3_FRAMES)) % W3_FRAMES
    cloud = w3_noise(cv, 3, 311, 5, dx=ph * cv.w) * 0.7 + w3_noise(cv, 6, 312, 3, dx=-ph * cv.w) * 0.3
    flash = {0: 1.0, 1: 0.55, 2: 0.25, 12: 0.85, 13: 0.4, 14: 0.15}.get(f, 0.0)
    lit = np.clip(cloud * 1.45 - 0.3 + flash * 0.35 * (1 - v * 0.6), 0, 1)
    w3_fill(cv, palette(levels(lit, 8, 0.35), STORM_PAL[:8]))
    if flash >= 0.5:
        main, fork = thunder_bolt_mask(cv, 9000 + f // 12, cv.w * (0.42 if f < 12 else 0.6), 3)
        halo = grow(grow(main | fork, 2), 2)
        put(cv, halo & ~(main | fork), "#7ad8ff", 0.6)
        put(cv, main | fork, "#ffffff", 1.0)
    w3_glow(cv, np.where(lit > 0.62, (lit - 0.5) * flash * 1.2, 0))


w3_cape("thunderstorm_cape", "Thunderstorm Cape",
        "Storm clouds roll across the cape, lit from inside, and forked lightning cracks down it twice a loop.",
        thunderstorm_outer, STORM_PAL, ("#0a0e1a", "#2c3a5e", "#7ad8ff"), ("#141a32", "#06070e", "#46587e"),
        phys=(0.42, 1.15, 1.2))


# ---- Sakura Storm: a dusk sky, a blossoming branch across the top, and petals tumbling down and across

SAKURA_PAL = ["#1e1030", "#33184a", "#552468", "#80357e", "#b8508e", "#e47aa0", "#ffa8c0", "#ffd6e2", "#fff4f6",
              "#3a1e1a", "#5e3226", "#ffe6a0"]


def sakura_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    sky = np.clip(0.15 + v * 0.75 + (w3_noise(cv, 2, 321, 2) - 0.5) * 0.2, 0, 1)
    w3_fill(cv, palette(levels(sky, 6, 0.4), SAKURA_PAL[:6]))
    moon = disc(cv, cv.w * 0.7, cv.h * 0.3, 20)
    put(cv, moon, "#fff4f6", 0.35)
    put(cv, moon & ~disc(cv, cv.w * 0.7 - 3, cv.h * 0.3 - 3, 18), "#ffd6e2")
    # the branch: a crooked bough from the left with twigs, blossom clusters on it
    top = cape_top(cv)
    bough = [(-4, top + 34), (30, top + 26), (62, top + 38), (96, top + 30), (124, top + 46)]
    twigs = [[(30, top + 26), (40, top + 12)], [(62, top + 38), (70, top + 56)], [(96, top + 30), (108, top + 16)]]
    wood = pmask(cv, lambda d: [d.line(bough, fill=255, width=6, joint="curve")] + [d.line(t, fill=255, width=3) for t in twigs])
    sprite(cv, wood, "#5e3226", line="#2a140e", hi="#7a4430")
    rng = np.random.default_rng(322)
    for bx, by in [(8, top + 30), (26, top + 22), (40, top + 12), (52, top + 34), (70, top + 56), (84, top + 32),
                   (108, top + 16), (118, top + 42), (66, top + 30)]:
        for _ in range(3):
            cx, cy = bx + rng.normal(0, 4), by + rng.normal(0, 3)
            m = disc(cv, cx, cy, 4.2)
            sprite(cv, m, "#ffa8c0", line="#b8508e", hi="#ffd6e2")
            put(cv, disc(cv, cx, cy, 1.2), "#ffe6a0", 0.5)
    # petals: each falls a whole number of cape heights per loop while swaying, spinning (shape flips) as it goes
    for i in range(46):
        sp = 1 + (i % 3 == 0)
        y0, x0, amp = rng.random() * cv.h, rng.random() * cv.w, 6 + rng.random() * 10
        yy = (y0 + ph * sp * cv.h) % cv.h
        xx = (x0 + amp * math.sin(math.tau * (ph * 2 + i * 0.37)) + ph * cv.w * (i % 2)) % cv.w
        if yy < top + 4:
            continue
        flip = math.cos(math.tau * (ph * 3 + i * 0.21))
        m = disc(cv, xx, yy, 2.6, ky=1 / max(0.35, abs(flip)) * 0.6)
        put(cv, m, "#ffd6e2" if flip > 0 else "#e47aa0")
        put(cv, m & nshift(m, 1, 1), "#fff4f6" if flip > 0 else "#ffa8c0")


w3_cape("sakura_storm_cape", "Sakura Storm Cape",
        "A blossoming cherry branch under a dusk moon, with petals tumbling and spinning down the cape all the time.",
        sakura_outer, SAKURA_PAL + ["#2a140e", "#7a4430"], ("#33184a", "#b8508e", "#ffd6e2"), ("#552468", "#1e1030", "#ffa8c0"),
        phys=(0.38, 1.2, 1.2))


# ---- Synthwave: a striped retro sun sinking into a neon grid that rushes towards you, mountains in silhouette

SYNTH_PAL = ["#0a0418", "#1a0838", "#2e0c5a", "#4a1080", "#ff2a9a", "#ff6ab8", "#ffb03a", "#ffe24a", "#fff6b0",
             "#2af0ff", "#9af8ff", "#12062a", "#6a1aa8"]


def synthwave_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    hz = 0.55
    sky = np.clip(v / hz, 0, 1)
    w3_fill(cv, palette(levels(sky, 4, 0.4), SYNTH_PAL[:4]))
    # the sun, banded hot yellow to pink, with gaps that slide down into it
    cx, cy, R = cv.w / 2, cv.h * 0.4, cv.w * 0.32
    sun = disc(cv, cx, cy, R) & (v < hz)
    t = np.clip((y + 0.5 - (cy - R)) / (2 * R), 0, 1)
    gap = (t > 0.45) & (((y - ph * 24) % 24) < (2 + 6 * (t - 0.45) * 2))
    col = palette(levels(t, 4, 0.4), ["#fff6b0", "#ffe24a", "#ffb03a", "#ff6ab8"])
    m = sun & ~gap
    cv.arr[m, :3] = col[m, :3]
    w3_glow(cv, m * 0.7)
    # mountains
    ridge = cv.h * hz - (np.abs(np.sin(u * 7.5 + 1.2)) * 16 + np.abs(np.sin(u * 13 + 0.4)) * 7)
    mtn = (y > ridge) & (v < hz)
    put(cv, mtn, "#12062a")
    put(cv, mtn & ~nshift(mtn, 1, 0) | (mtn & ~nshift(mtn, 0, 1)), "#6a1aa8")
    # the grid: lines converge on the horizon; the cross lines slide towards you a whole spacing per loop
    g = v > hz
    put(cv, g, "#12062a")
    depth = np.where(g, 1.0 / np.maximum(v - hz, 1e-3), 0)
    z = depth * 0.12 + ph
    cross = g & ((z % 1.0) < np.clip(0.04 * depth * 0.12 + 0.04, 0.04, 0.5))
    lane = g & (np.abs((((u - 0.5) * depth * 0.09) % 0.25) - 0.125) > 0.125 - 0.012 * depth * 0.09 - 0.008)
    put(cv, cross | lane, "#ff2a9a", 0.8)
    put(cv, g & (np.abs(v - hz) < 1.5 / cv.h), "#9af8ff", 1.0)


w3_cape("synthwave_cape", "Synthwave Cape",
        "A striped retro sun sinks behind purple mountains while a neon grid rushes towards you, forever.",
        synthwave_outer, SYNTH_PAL, ("#12062a", "#6a1aa8", "#2af0ff"), ("#2e0c5a", "#0a0418", "#ff2a9a"),
        phys=(0.45, 1.1, 1.1))


# ---- Event Horizon: a black hole, its accretion disk spinning round it, bending light into a glowing ring

HOLE_PAL = ["#000000", "#06040c", "#120a1e", "#2a1030", "#5a1a2a", "#a8341a", "#ec6a1a", "#ffae3a", "#ffe08a", "#fffbe8",
            "#3a2a6a", "#8a7ad8"]


def black_hole_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    cx, cy = cv.w / 2, cv.h * 0.5
    r, a = w3_polar(cv, cx, cy)
    stars = (hash_noise(cv.h, cv.w, 331) > 0.992) & (r > 70)
    base = palette(levels(np.clip(0.25 - r / 600, 0, 1), 3, 0.4), HOLE_PAL[:3])
    w3_fill(cv, base)
    put(cv, stars, "#8a7ad8")
    # the disk: a tilted ellipse of hot gas, spiral streaks swept round a whole number of turns per loop
    ky = 2.6
    rd = np.sqrt((x + 0.5 - cx) ** 2 + ((y + 0.5 - cy) * ky) ** 2)
    ad = np.arctan2((y + 0.5 - cy) * ky, x + 0.5 - cx)
    swirl = 0.5 + 0.5 * np.sin(ad * 3 + np.log(np.maximum(rd, 1)) * 6 - math.tau * ph * 2)
    disk = (rd > 26) & (rd < 78)
    heat = np.clip(1.15 - (rd - 26) / 56, 0, 1) * (0.55 + 0.45 * swirl)
    behind = disk & (y + 0.5 < cy) & (r > 23)
    front = disk & (y + 0.5 >= cy)
    col = palette(levels(heat, 6, 0.35), HOLE_PAL[4:10])
    for m in (behind, front):
        cv.arr[m, :3] = col[m, :3]
    # light bent over the top and under: a thin ring hugging the shadow
    lens = (r > 24) & (r < 29)
    put(cv, lens, "#ffe08a", 0.9)
    put(cv, (r > 25.5) & (r < 27), "#fffbe8", 1.0)
    shadow = r <= 24
    put(cv, shadow & ~front, "#000000")
    w3_glow(cv, np.where(behind | front, heat * 0.9, 0))


w3_cape("event_horizon_cape", "Event Horizon Cape",
        "A black hole whose blazing accretion disk spins round it, bending its light into a ring that never goes out.",
        black_hole_outer, HOLE_PAL, ("#06040c", "#3a2a6a", "#ffae3a"), ("#120a1e", "#000000", "#8a7ad8"),
        phys=(0.48, 1.05, 1.05))


# ---- Neon Plasma: liquid neon plasma, sines of sines, flowing through hot pink, violet and cyan

PLASMA_PAL = ["#07031a", "#1a0640", "#3a0a78", "#6a12b8", "#b01ee0", "#ff2ab8", "#ff7ad0", "#30d8ff", "#9af6ff", "#ffffff"]


def plasma_outer(cv):
    y, x, u, v = w3_grid(cv)
    T = math.tau * cv.phase
    X, Y = u * 6.0, v * 9.6
    p = (np.sin(X + T) + np.sin(Y * 0.8 - T) + np.sin((X + Y) * 0.7 + 2 * T) +
         np.sin(np.sqrt((X - 3) ** 2 + (Y - 4.8) ** 2) * 1.6 - T))
    p = (p + 4) / 8
    q = 0.5 + 0.5 * np.sin(p * math.tau * 2.0 + T)
    w3_fill(cv, palette(levels(q, 10, 0.3), PLASMA_PAL))
    w3_glow(cv, np.clip(q - 0.55, 0, 1) * 1.6)


w3_cape("neon_plasma_cape", "Neon Plasma Cape",
        "Liquid neon plasma swirls through hot pink, violet and electric cyan and never repeats the same way twice.",
        plasma_outer, PLASMA_PAL, ("#07031a", "#6a12b8", "#30d8ff"), ("#1a0640", "#07031a", "#ff2ab8"),
        phys=(0.42, 1.1, 1.15))


# ---- Hex Shield: a honeycomb energy barrier; ripples spread from where it's struck, lighting each cell as they pass

HEX_PAL = ["#020a14", "#04182a", "#062a44", "#0a4062", "#0e5e88", "#1a88b8", "#3ab8e0", "#8ae8ff", "#e0fcff", "#ffffff"]


def hex_cells(cv, size):
    """Hex cell centre distance (0 centre .. 1 edge) for a pointy-top grid `size` texels across."""
    y, x, _, _ = w3_grid(cv)
    qx = x / size
    qy = y / (size * 0.866)
    row = np.floor(qy)
    off = (row % 2) * 0.5
    cx = np.floor(qx - off) + 0.5 + off
    cy = row + 0.5
    best = np.full(x.shape, 9.0)
    for dyc in (-1, 0, 1):
        for dxc in (-1, 0, 1):
            r2 = row + dyc
            o2 = (r2 % 2) * 0.5
            c2x = np.floor(qx - o2) + dxc + 0.5 + o2
            c2y = r2 + 0.5
            d = np.sqrt((qx - c2x) ** 2 + ((qy - c2y) * 0.866) ** 2)
            best = np.minimum(best, d)
    return np.clip(best / 0.5, 0, 1)


def hex_shield_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    d = hex_cells(cv, 22)
    edge = d > 0.82
    w3_fill(cv, palette(levels(np.clip(0.3 - d * 0.2 + v * 0.1, 0, 1), 3, 0.3), HEX_PAL[:3]))
    lit = np.zeros(x.shape, np.float32)
    for k, (cx, cy) in enumerate([(0.3, 0.35), (0.72, 0.7)]):
        r = np.sqrt((u - cx) ** 2 + ((v - cy) * 1.6) ** 2)
        front = ((ph + k * 0.5) % 1.0) * 1.4
        lit = np.maximum(lit, np.exp(-((r - front) / 0.06) ** 2) * (1 - front / 1.6))
    put(cv, edge, "#0e5e88", 0.3)
    lv = levels(np.clip(lit, 0, 1), 5, 0.2)
    cell = palette(lv, ["#062a44", "#0a4062", "#1a88b8", "#3ab8e0", "#8ae8ff"])
    m = ~edge & (lv > 0)
    cv.arr[m, :3] = cell[m, :3]
    put(cv, edge & (lv > 1), "#e0fcff", 1.0)
    w3_glow(cv, np.where(m, lv / 4 * 0.8, 0))


w3_cape("hex_shield_cape", "Hex Shield Cape",
        "A honeycomb energy shield on your back: ripples race out across it, lighting up every cell they cross.",
        hex_shield_outer, HEX_PAL, ("#020a14", "#0a4062", "#8ae8ff"), ("#04182a", "#020a14", "#3ab8e0"),
        phys=(0.6, 0.95, 0.9))


# ---- Waterfall: a ribbon of water pours over mossy rocks into a foaming pool, mist drifting up

FALL_PAL = ["#0a1a14", "#12301e", "#1e4a2a", "#3a6a34", "#5e8a40", "#0a2a4a", "#124878", "#1e6ea8", "#3aa0d8", "#7ad0f0",
            "#c8f0ff", "#ffffff", "#2a2a30", "#44444e", "#686874"]


def waterfall_outer(cv):
    y, x, u, v = w3_grid(cv)
    ph = cv.phase
    rock = w3_noise(cv, 3, 341, 4)
    ledge = (np.sin(v * 38 + rock * 6) * 0.5 + 0.5)
    w3_fill(cv, palette(levels(np.clip(rock * 0.8 + ledge * 0.4 - 0.15, 0, 1), 3, 0.4), ["#2a2a30", "#44444e", "#686874"]))
    moss = (rock > 0.5) & (ledge > 0.6)
    put(cv, moss, "#3a6a34")
    put(cv, moss & ~nshift(moss, 1, 0), "#5e8a40")
    # the fall: a band that widens downwards; streaks slide down a whole tile per loop
    half = 22 + v * 26 + np.sin(v * 9) * 3
    fall = np.abs(x + 0.5 - cv.w / 2) < half
    sn = pnoise(cv.h // 2, cv.w, 9, 342, 3, 0.45, aspect=0.12)
    streak = np.roll(np.tile(sn, (2, 1)), int(round(ph * cv.h / 2)), 0)
    s2 = np.clip((streak - 0.5) * 3 + 0.5, 0, 1)
    across = np.abs(x + 0.5 - cv.w / 2) / half
    wv = np.clip(s2 * 0.75 + (1 - across) * 0.35, 0, 1)
    col = palette(levels(wv, 6, 0.3), ["#124878", "#1e6ea8", "#3aa0d8", "#7ad0f0", "#c8f0ff", "#ffffff"])
    cv.arr[fall, :3] = col[fall, :3]
    put(cv, fall & ~nshift(fall, 0, 1) | fall & ~nshift(fall, 0, -1), "#c8f0ff")
    # the pool and foam at the bottom, churning
    pool = v > 0.84
    foam = w3_noise(cv, 8, 343, 3, dx=ph * cv.w)
    put(cv, pool, "#1e6ea8")
    put(cv, pool & (foam > 0.5), "#7ad0f0")
    put(cv, pool & (foam > 0.6) & (v < 0.9), "#ffffff")
    w3_glow(cv, np.where(fall, wv * 0.35, 0))


w3_cape("waterfall_cape", "Waterfall Cape",
        "A waterfall pours down mossy rocks into a churning, foaming pool, and it never runs dry.",
        waterfall_outer, FALL_PAL, ("#12301e", "#5e8a40", "#7ad0f0"), ("#1e4a2a", "#0a1a14", "#3aa0d8"),
        phys=(0.45, 1.05, 1.1))
