# ---------------------------------------------------------------------------------------------- wave 4: models
# Evade 3.3: more animated wings, hats, masks, back items, pets, auras and swords on the wave-3 helpers (w3_wings,
# w3_anim_box, w3_aura, w3_sword, w3_pet), site-hosted like wave 3. Box-UV cube sizes are whole numbers (Cube()
# truncates), so every part here is at least 1 unit in each direction it should show.


# ======================================== wings

# ---- Sunset Wings: feathers graded from gold through coral to violet, a warm light drifting out along them

SUNSET = ["#3a1a5a", "#7a2a7a", "#c03a6a", "#ff6a4a", "#ffa84a", "#ffe08a", "#fff6d0"]


def sunset_cols(a, along, side, ph, cov):
    drift = 0.5 + 0.5 * np.sin(along * 9 - ph * math.tau * 2 + a * 3)
    v = np.clip(0.15 + along * 0.55 + drift * 0.25 - (0.12 if cov else 0), 0, 0.999)
    return bands(v, SUNSET, 0.35)


w3_wings("sunset_wings", "Sunset Wings",
         "Feathers dipped in a summer sunset, gold to coral to violet, with warm light drifting out along them.",
         {"line": "#24082e", "cols": sunset_cols, "glow": lambda a, al, s, ph, c: 0.15 + 0.5 * al * (0.5 + 0.5 * np.sin(al * 9 - ph * math.tau * 2)),
          "shaft": "#ffe08a", "shaft_glow": 0.4, "arm": ["#fff6d0", "#ffa84a", "#c03a6a"], "arm_glow": 0.4},
         (["#fff6d0", "#ffa84a", "#c03a6a"], "#24082e"), gem=w3_gem("#fff6d0", "#ff6a4a", "#ffa84a"))


# ---- Nebula Wings: scales of deep space, gas clouds rolling through them and stars blinking on and off

NEBULA = ["#06061a", "#141040", "#2a1a6a", "#5a2aa8", "#a04ad0", "#ff7ad0", "#ffd0f0"]


def nebula_cols(a, along, side, ph, cov):
    gas = 0.5 + 0.25 * np.sin(along * 7 + a * 11 - ph * math.tau) + 0.25 * np.sin(side * 5 + along * 3 + ph * math.tau * 2)
    col = bands(np.clip(gas * 0.85, 0, 0.999), NEBULA, 0.4)
    h = hash_noise(*along.shape, 811)
    tw = np.sin(h * 70 + ph * math.tau * 2) > 0.5
    col[(h > 0.965) & tw, :3] = hexc("#ffffff")[:3]
    return col


def nebula_glow(a, along, side, ph, cov):
    h = hash_noise(*along.shape, 811)
    return np.where((h > 0.965) & (np.sin(h * 70 + ph * math.tau * 2) > 0.5), 1.0, 0.2 + 0.25 * along)


w3_wings("nebula_wings", "Nebula Wings",
         "Wings cut from deep space: violet and pink gas clouds roll through them while stars blink on and off.",
         {"line": "#04040e", "cols": nebula_cols, "glow": nebula_glow, "shape": "scale", "hi": "#ffd0f0",
          "arm": ["#ffd0f0", "#a04ad0", "#2a1a6a"], "arm_glow": 0.4, "chain": (["#ffe8a0", "#c89a3a", "#6a4a12", "#2a1a04"], "#000000", None)},
         (["#ffd0f0", "#a04ad0", "#2a1a6a"], "#04040e"), gem=w3_gem("#ffffff", "#a04ad0", "#ff7ad0"))


# ---- Circuit Wings: black blades traced with circuitry, pulses of green light racing out to the tips

def circuit_cols(a, along, side, ph, cov):
    col = bands(np.clip(0.55 + np.abs(side) * 0.3, 0, 0.999), ["#2a2e38", "#1a1e26", "#0e1016"], 0.3)
    trace = (np.abs(((side * 3 + 0.5) % 1) - 0.5) < 0.08) | (np.abs(((along * 9) % 1) - 0.5) < 0.04)
    col[trace, :3] = hexc("#1a5a2a")[:3]
    pulse = np.abs(((along - ph * 2 - a * 0.3) % 0.5) - 0.25) < 0.04
    col[trace & pulse, :3] = hexc("#7aff8a")[:3]
    return col


def circuit_glow(a, along, side, ph, cov):
    trace = (np.abs(((side * 3 + 0.5) % 1) - 0.5) < 0.08) | (np.abs(((along * 9) % 1) - 0.5) < 0.04)
    pulse = np.abs(((along - ph * 2 - a * 0.3) % 0.5) - 0.25) < 0.04
    return trace * 0.15 + (trace & pulse) * 0.85


w3_wings("circuit_wings", "Circuit Wings",
         "Black blade wings etched with circuitry, pulses of green light racing along the traces to the tips.",
         {"line": "#050608", "cols": circuit_cols, "glow": circuit_glow, "shape": "blade",
          "arm": ["#5a5e68", "#2a2e38", "#14161c"], "arm_glow": 0.1},
         (["#5a5e68", "#2a2e38", "#14161c"], "#050608"), gem=w3_gem("#ccffd0", "#1a8a3a", "#7aff8a", beats=4))


# ---- Venom Wings: translucent green shards, slime glowing in their veins and dripping off the edges

def venom_cols(a, along, side, ph, cov):
    col = bands(np.clip(0.3 + along * 0.4 + 0.1 * np.sin(a * 9), 0, 0.999), ["#ccff8a", "#7aff3a", "#3ab42a", "#1a5a1a", "#0e2a0e"], 0.4)
    vein = np.abs(np.sin(side * 6 + along * 4)) < 0.12
    flow = (np.sin(along * 14 - ph * math.tau * 3) > 0.6)
    col[vein, :3] = hexc("#2a8a1a")[:3]
    col[vein & flow, :3] = hexc("#ecffb0")[:3]
    return col


w3_wings("venom_wings", "Venom Wings",
         "Translucent shards of green venom, glowing slime pumping through their veins out to the tips.",
         {"line": "#0a240a", "cols": venom_cols, "alpha": 0.8, "shape": "shard", "hi": "#ecffb0",
          "glow": lambda a, al, s, ph, c: 0.25 + 0.6 * (np.abs(np.sin(s * 6 + al * 4)) < 0.12) * (np.sin(al * 14 - ph * math.tau * 3) > 0.6),
          "arm": ["#ecffb0", "#7aff3a", "#1a5a1a"], "arm_glow": 0.4, "chain": (["#c8ffa0", "#4a5a40", "#1e2618", "#0a0e08"], "#000000", None)},
         (["#ecffb0", "#7aff3a", "#1a5a1a"], "#0a240a"), gem=w3_gem("#ecffb0", "#3ab42a", "#7aff3a"))


# ---- Rose Gold Wings: polished rose-gold feathers, a bright shine sweeping across them

def rosegold_cols(a, along, side, ph, cov):
    shine = np.exp(-(((along * 0.7 + a * 0.5) - (ph * 1.6 - 0.3)) * 5) ** 2) * math.sin(math.pi * ph)
    v = np.clip(0.55 - along * 0.25 - shine * 0.5 + (0.1 if cov else 0), 0, 0.999)
    return bands(v, ["#fff4ee", "#ffd0c0", "#f0a890", "#c87a68", "#8a4a40"], 0.35)


w3_wings("rose_gold_wings", "Rose Gold Wings",
         "Polished rose-gold feathers that catch the light, a bright shine sweeping across them again and again.",
         {"line": "#4a2420", "cols": rosegold_cols, "shaft": "#fff4ee", "hi": "#fff4ee",
          "glow": lambda a, al, s, ph, c: 0.08 + 0.8 * np.exp(-(((al * 0.7 + a * 0.5) - (ph * 1.6 - 0.3)) * 5) ** 2) * math.sin(math.pi * ph),
          "arm": ["#fff4ee", "#f0a890", "#8a4a40"], "arm_glow": 0.2, "chain": (["#fff4ee", "#f0b8a0", "#b07060", "#6a3a30"], "#4a2018", None)},
         (["#fff4ee", "#f0a890", "#8a4a40"], "#4a2420"), gem=w3_gem("#ffffff", "#f0a890", "#ffd0c0"))


# ---- Luna Moth Wings: pale green moth wings with eyespots that slowly glow and fade

def luna_cols(a, along, side, ph, cov):
    col = bands(np.clip(0.25 + along * 0.4 + np.abs(side) * 0.2, 0, 0.999), ["#eaffd8", "#c8f0a8", "#9ad87a", "#6aa85a"], 0.4)
    eye = (np.abs(along - 0.62) < 0.12) & (np.abs(side) < 0.35) & ~np.bool_(cov)
    ring = eye & ((np.abs(along - 0.62) > 0.07) | (np.abs(side) > 0.22))
    glow = 0.5 + 0.5 * math.cos(ph * math.tau)
    sheen = np.exp(-((along - (ph * 1.6 - 0.3)) * 5) ** 2) * math.sin(math.pi * ph)
    col[..., :3] = col[..., :3] * (1 - 0.45 * sheen[..., None]) + np.array(hexc("#ffffff")[:3], np.float32) * 0.45 * sheen[..., None]
    col[eye, :3] = mix(hexc("#5a2a0a"), hexc("#fff0a0"), glow)[:3]
    col[ring, :3] = hexc("#3a2a1a")[:3]
    edge = along > 0.92
    col[edge, :3] = hexc("#ffd0a0")[:3]
    return col


w3_wings("luna_moth_wings", "Luna Moth Wings",
         "Soft pale-green moth wings, the eyespots on them slowly glowing gold and fading like lanterns.",
         {"line": "#2a4a1a", "cols": luna_cols, "shape": "scale", "alpha": 0.92,
          "glow": lambda a, al, s, ph, c: 0.1 + 0.9 * ((np.abs(al - 0.62) < 0.07) & (np.abs(s) < 0.22) & ~np.bool_(c)) * (0.5 + 0.5 * math.cos(ph * math.tau)),
          "arm": ["#eaffd8", "#9ad87a", "#4a7a3a"], "arm_glow": 0.1},
         (["#eaffd8", "#9ad87a", "#4a7a3a"], "#2a4a1a"), anim=(26, 10, 1.1), gem=w3_gem("#fff4d0", "#9ad87a", "#ffe08a"))


# ======================================== hats

# ---- Disco Ball: a mirror ball turning over your head, its tiles flashing every colour

def disco_fn(cv, face, ph):
    y, x = cv.grid()
    tile = max(2, cv.s // 2)
    gx, gy = x // tile, y // tile
    seed = gx * 7 + gy * 13 + len(face) * 31
    f = int(round(ph * 16))
    flash = ((seed * 2654435761 + f * 40503) % 97) / 97.0
    cv.arr[:] = bands(np.clip(0.3 + flash * 0.5, 0, 0.999), ["#f0f4ff", "#c8d0e0", "#9aa4b8", "#6a7488"], 0.3)
    hue = ((seed % 7) / 7 + ph) % 1
    hot = flash > 0.82
    cv.arr[hot, :3] = hsv_rgb(hue[hot], 0.55, 1.0)
    grout = ((x % tile) == 0) | ((y % tile) == 0)
    cv.arr[grout, :3] = hexc("#3a4050")[:3]
    return hot * 1.0 + ~grout * 0.12


def disco_ball():
    ball = w3_anim_box(disco_fn)
    chain = w3_box(["#c8ccd8", "#8a90a0", "#5a6070"], "#2a2e38")
    holder = Bone("disco", "head", (0, -14, 0), cubes=[Cube((-0.5, -20, -0.5), (1, 3, 1), chain)], anim={"type": "bob", "amp": 0.5, "speed": 0.5})
    ball_b = Bone("disco_ball", "head", (0, -14, 0), cubes=[Cube((-2.5, -17, -2.5), (5, 5, 5), ball, inflate=0.2)],
                  anim={"type": "spin", "speed": 45}, parent="disco")
    return [holder, ball_b]


w3_head_item("disco_ball_hat", "Disco Ball", "HAT",
             "A little mirror ball turning over your head, every tile flashing a different colour.",
             disco_ball())


# ---- Antenna Boppers: a headband with two springy antennae, glowing balls bouncing on top

def bopper_fn(col_a, col_b):
    def fn(cv, face, ph):
        t, u = cv.yy(), cv.xx()
        glow = 0.5 + 0.5 * math.cos(ph * math.tau * 2)
        cv.arr[:] = bands(np.clip(0.2 + t * 0.5 + np.abs(u - 0.5) * 0.4 + (1 - glow) * 0.35, 0, 0.999), [col_a, col_b, "#7a1a5a"], 0.3)
        cv.arr[..., :3] = cv.arr[..., :3] * (0.55 + 0.45 * glow)
        y, x = cv.grid()
        spark = (np.abs(u - 0.3) < 0.15) & (np.abs(t - 0.3) < 0.15)
        cv.arr[spark, :3] = hexc("#ffffff")[:3]
        return np.full((cv.h, cv.w), 0.4 + 0.6 * glow)
    return fn


def boppers():
    band = w3_box(["#ff8ac0", "#ff3a8a", "#a01a5a"], "#4a0828")
    stalk = w3_box(["#e8e8f0", "#b8b8c8", "#8a8a9a"], "#3a3a48")
    out = [Bone("boppers", "head", cubes=[Cube((-4.5, -8.6, -1), (9, 1, 2), band), Cube((-4.6, -8, -1), (1, 3, 2), band),
                                          Cube((3.6, -8, -1), (1, 3, 2), band)])]
    for side, (ca, cb) in ((-1, ("#fff0a0", "#ffd23a")), (1, ("#a0f8ff", "#3ad8ff"))):
        x0 = 2.5 * side
        out.append(Bone(f"bop_{'l' if side < 0 else 'r'}", "head", (x0, -8.5, 0), (0, 0, 14 * side),
                        cubes=[Cube((x0 - 0.5, -13.5, -0.5), (1, 5, 1), stalk),
                               Cube((x0 - 1, -15.5, -1), (2, 2, 2), w3_anim_box(bopper_fn(ca, cb)))],
                        anim={"type": "dangle", "amp": -1.3, "phase": 0.3 if side > 0 else 0.0}, parent="boppers"))
    return out


w3_head_item("antenna_boppers", "Antenna Boppers", "HAT",
             "A pink headband with two springy antennae, glowing gold and cyan balls bouncing and pulsing on top.",
             boppers())


# ---- Crystal Tiara: a silver tiara set with three crystals, glints chasing across them

def tiara_gem_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    facet = ((x + y) // max(1, cv.w // 3) + int(ph * 6)) % 3
    cv.arr[:] = palette(facet.astype(int), ["#f0e0ff", "#c8a8ff", "#9a6ae0"])
    glint = np.exp(-(((u + t) * 0.5 - (ph * 1.5 - 0.25)) / 0.16) ** 2) * math.sin(math.pi * ph)
    cv.arr[glint > 0.3, :3] = mix(hexc("#e8d8ff"), hexc("#ffffff"), 0.6)[:3]
    cv.arr[glint > 0.6, :3] = hexc("#ffffff")[:3]
    return 0.35 + glint * 0.65


def tiara():
    silver = w3_box(["#ffffff", "#d8dce8", "#a8acc0"], "#4a4e5e")
    gem = w3_anim_box(tiara_gem_fn, "#3a1a6a")
    return [Bone("tiara", "head", cubes=[
        Cube((-4.5, -8.6, -4.6), (9, 1, 1), silver), Cube((-4.6, -8.6, -4.5), (1, 1, 8), silver), Cube((3.6, -8.6, -4.5), (1, 1, 8), silver),
        Cube((-1, -11.6, -4.9), (2, 3, 1), gem), Cube((-3.5, -10.6, -4.8), (1, 2, 1), gem), Cube((2.5, -10.6, -4.8), (1, 2, 1), gem),
        Cube((-2.5, -9.6, -4.7), (5, 1, 1), silver)])]


w3_head_item("crystal_tiara", "Crystal Tiara", "HAT",
             "A silver tiara set with three violet crystals, glints of light chasing across them.",
             tiara(), view=dict(HEAD_VIEW, yaw=18))


# ---- Sprout: a little seedling growing out of your head, its two leaves swaying, a dewdrop sparkling

def leaf_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.2 + u * 0.5 + (face == "bottom") * 0.3, 0, 0.999), ["#9af06a", "#5ac83a", "#3a8a2a", "#1e5a1a"], 0.3)
    light = 0.5 + 0.5 * np.sin((u * 2 - ph) * math.tau)
    cv.arr[..., :3] = cv.arr[..., :3] * (0.8 + 0.35 * light[..., None])
    vein = np.abs(t - 0.5) < 0.1
    cv.arr[vein, :3] = hexc("#c8ff9a")[:3]
    dew = (np.abs(u - (0.15 + 0.7 * (0.5 - 0.5 * math.cos(ph * math.tau)))) < 0.14) & (np.abs(t - 0.3) < 0.25) & (face in ("top", "north", "south"))
    cv.arr[dew, :3] = hexc("#e8ffff")[:3]
    return dew * 1.0


def sprout():
    stem = w3_box(["#7ad84a", "#4a9a2a", "#2a6a1a"], "#14340a")
    leaf = w3_anim_box(leaf_fn, "#14340a")
    out = [Bone("sprout", "head", (0, -8, 0), cubes=[Cube((-0.5, -12, -0.5), (1, 4, 1), stem)],
                anim={"type": "sway", "amp": 5, "speed": 0.5})]
    out.append(Bone("leaf_r", "head", (0.5, -12, 0), (0, 0, -18), cubes=[Cube((0.5, -12.5, -1), (4, 1, 2), leaf)],
                    anim={"type": "sway", "amp": 9, "speed": 0.7}, parent="sprout"))
    out.append(Bone("leaf_l", "head", (-0.5, -11, 0), (0, 0, 18), cubes=[Cube((-4.5, -11.5, -1), (4, 1, 2), leaf)],
                    anim={"type": "sway", "amp": 9, "speed": 0.7, "phase": 0.5}, parent="sprout"))
    return out


w3_head_item("sprout_hat", "Sprout", "HAT",
             "A little seedling sprouting from your head, its two leaves swaying while a dewdrop rolls along one.",
             sprout())


# ---- Star Halo: a ring of little gold stars turning over your head, twinkling one after another

def star_fn(k):
    def fn(cv, face, ph):
        tw = 0.5 + 0.5 * math.cos(ph * math.tau * 2 + k * 1.3)
        cv.arr[:] = mix(hexc("#c8901a"), hexc("#fff6c0"), tw)
        y, x = cv.grid()
        c = (cv.w - 1) / 2
        star = (np.abs(x - c) + np.abs(y - c) * 2.2 < cv.w * 0.6) | (np.abs(x - c) * 2.2 + np.abs(y - c) < cv.w * 0.6)
        cv.arr[..., 3] = star if face in ("north", "south") else 1
        if face not in ("north", "south"):
            cv.arr[..., :3] = cv.arr[..., :3] * (0.6 + 0.4 * (x % 2 == 0))[..., None]
            cv.arr[0, :, :3] = hexc("#fffbe0")[:3]
        return star * (0.4 + 0.6 * tw)
    return fn


def star_halo():
    out = [Bone("halo", "head", (0, -11, 0), anim={"type": "spin", "speed": 40})]
    for k in range(6):
        a = k * math.tau / 6
        x, z = math.cos(a) * 4.5, math.sin(a) * 4.5
        out[0].cubes.append(Cube((x - 1, -12, z - 0.5), (2, 2, 1), w3_anim_box(star_fn(k))))
    return out


w3_head_item("star_halo", "Star Halo", "HAT",
             "A ring of little gold stars turning slowly over your head, each one twinkling in turn.",
             star_halo())


# ======================================== masks

def w4_temples(col):
    frame = w3_box([col[0], col[1], col[2]], col[3])
    return [Cube((-4.6, -5.5, -4.4), (1, 1, 8), frame), Cube((3.6, -5.5, -4.4), (1, 1, 8), frame)]


# ---- Pixel Shades: big black pixel sunglasses, a white shine sliding across the lenses

def pixel_shades_fn(cv, face, ph):
    y, x = cv.grid()
    u, t = cv.xx(), cv.yy()
    cv.arr[:] = hexc("#0a0a0e")
    if face != "north":
        cv.arr[:, :, :3] = hexc("#3a3a46")[:3]
        cv.arr[((x // 2 + y // 2) % 2) == 0, :3] = hexc("#5a5a6a")[:3]
        return None
    px = max(1, cv.w // 18)
    gx, gy = x // px, y // px
    lens = ((gx >= 1) & (gx <= 7) | (gx >= 10) & (gx <= 16)) & (gy >= 1)
    lens &= ~((gy >= (cv.h // px) - 1) & ((gx == 1) | (gx == 7) | (gx == 10) | (gx == 16)))
    shine_x = ph * 1.6 - 0.3
    shine = lens & (np.abs((u - t * 0.3) - shine_x) < 0.05)
    cv.arr[~lens, :3] = hexc("#14141a")[:3]
    cv.arr[~lens, :3] = hexc("#2a2a34")[:3]
    cv.arr[lens, :3] = hexc("#050508")[:3]
    h2 = max(1, px // 2)
    cv.arr[lens & ((((x // h2) + (y // h2)) % 2) == 0), :3] = hexc("#14141c")[:3]
    cv.arr[~lens & ((((x // h2) + (y // h2)) % 2) == 0), :3] = hexc("#3a3a44")[:3]
    hi = lens & (gy == 1) & ((gx == 2) | (gx == 3) | (gx == 11) | (gx == 12)) | lens & (gy == 2) & ((gx == 2) | (gx == 11))
    cv.arr[hi, :3] = hexc("#e8e8f0")[:3]
    cv.arr[shine, :3] = hexc("#ffffff")[:3]
    return shine * 0.8


w3_head_item("pixel_shades", "Pixel Shades", "MASK",
             "Huge black pixel sunglasses for when you have to deal with it, a white shine sliding across the lenses.",
             [Bone("pixshades", "head", cubes=[Cube((-4.5, -7, -5.1), (9, 3, 1), w3_anim_box(pixel_shades_fn))]
                   + w4_temples(["#8a8a9a", "#5a5a6a", "#3a3a48", "#14141a"]))],
             view=dict(HEAD_VIEW, yaw=18))


# ---- Cyber Goggles: two round lenses with a turning HUD ring and a scanline rolling down them

def goggle_fn(cv, face, ph):
    y, x = cv.grid()
    cv.arr[:] = bands(np.clip(0.3 + cv.yy() * 0.5, 0, 0.999), ["#5a5e6a", "#3a3e48", "#22242c"], 0.3)
    if face != "north":
        dot = np.abs(((cv.xx() - ph * 2) % 1.0) - 0.5) < 0.12
        cv.arr[dot & (np.abs(cv.yy() - 0.5) < 0.3), :3] = hexc("#3ad8ff")[:3]
        return dot * (np.abs(cv.yy() - 0.5) < 0.3) * 0.9
    cx, cy = (cv.w - 1) / 2, (cv.h - 1) / 2
    dx, dy = x - cx, y - cy
    r = np.sqrt(dx * dx + dy * dy) / (cv.w / 2)
    lens = r < 0.82
    ang = np.arctan2(dy, dx)
    hud = (np.abs(r - 0.6) < 0.08) & (np.cos(ang * 3 - ph * math.tau * 2) > 0.2)
    scan = np.abs((y / cv.h) - ph) < 0.14
    cv.arr[lens, :3] = mix(hexc("#0a2a3a"), hexc("#1a5a7a"), 0.5 + 0.5 * math.sin(ph * math.tau * 2))[:3]
    cv.arr[lens & scan, :3] = hexc("#3ad8ff")[:3]
    cv.arr[lens & hud, :3] = hexc("#9af8ff")[:3]
    cv.arr[lens & (r < 0.16), :3] = hexc("#ff3a6a")[:3]
    cv.arr[(r >= 0.82) & (r < 1.0), :3] = hexc("#8a8e9a")[:3]
    return lens * 0.25 + (lens & (scan | hud)) * 0.75 + (r < 0.16) * 0.8


def cyber_goggles():
    g = w3_anim_box(goggle_fn, "#14161c")
    strap = w3_anim_box(strap_fn, "#050508")
    return [Bone("goggles", "head", cubes=[Cube((-4, -7, -5.3), (3, 3, 1), g), Cube((1, -7, -5.3), (3, 3, 1), g),
                                           Cube((-1, -6, -4.8), (2, 1, 1), w3_box(["#5a5e6a", "#3a3e48", "#22242c"], "#14161c")),
                                           Cube((-4.3, -6.5, -4.3), (8.6, 1, 8.6), strap, inflate=0.1)])]


w3_head_item("cyber_goggles", "Cyber Goggles", "MASK",
             "Round tech goggles with a HUD ring turning in each lens and a cyan scanline rolling down them.",
             cyber_goggles(), view=dict(HEAD_VIEW, yaw=18))


# ---- Glitch Visor: a black visor whose display tears and jumps with RGB glitches

def glitch_fn(cv, face, ph):
    y, x = cv.grid()
    cv.arr[:] = hexc("#0a0a10")
    if face != "north":
        cv.arr[(y % 2) == 0, :3] = hexc("#14141c")[:3]
        return None
    f = int(round(ph * 16)) % 16
    rng = np.random.default_rng(900 + f)
    base = (np.abs(cv.yy() - 0.5) < 0.18)
    cv.arr[base, :3] = hexc("#1a3a6a")[:3]
    g = np.zeros((cv.h, cv.w), bool)
    for _ in range(3 + f % 3):
        y0 = rng.integers(0, cv.h)
        hgt = rng.integers(1, max(2, cv.h // 5))
        off = rng.integers(-cv.w // 4, cv.w // 4)
        band = (y >= y0) & (y < y0 + hgt) & (((x + off) % cv.w) < cv.w * rng.uniform(0.3, 0.8))
        g |= band
        cv.arr[band, :3] = [hexc("#ff2a6a"), hexc("#2affd8"), hexc("#ffffff")][rng.integers(0, 3)][:3]
    eyes = ((np.abs(cv.xx() - 0.3) < 0.08) | (np.abs(cv.xx() - 0.7) < 0.08)) & base
    cv.arr[eyes & ~g, :3] = hexc("#9af8ff")[:3]
    return g * 1.0 + (eyes & ~g) * 0.9


w3_head_item("glitch_visor", "Glitch Visor", "MASK",
             "A black visor whose display keeps tearing: bars of pink, cyan and white glitch jump across it.",
             [Bone("glitch", "head", cubes=[Cube((-4.5, -7, -5.1), (9, 3, 1), w3_anim_box(glitch_fn))]
                   + w4_temples(["#8a8a9a", "#5a5a6a", "#3a3a48", "#14141a"]))],
             view=dict(HEAD_VIEW, yaw=18), frametime=1)


# ---- Heart Glasses: pink glasses with heart-shaped lenses that beat

def heart_lens_fn(cv, face, ph):
    y, x = cv.grid()
    cv.arr[:] = hexc("#ff5a9a")
    if face != "north":
        cv.arr[:] = bands(np.clip(0.3 + cv.yy() * 0.5, 0, 0.999), ["#ffb0d0", "#ff5a9a", "#c0286a"], 0.3)
        return None
    beat = [1.0, 0.7, 0.9, 0.55, 0.5, 0.5, 0.5, 0.5][int(ph * 16) % 8]
    out = np.zeros((cv.h, cv.w), bool)
    for cx in (0.27, 0.73):
        X = (cv.xx() - cx) / 0.2
        Y = -(cv.yy() - 0.55) / 0.42
        out |= (X * X + Y * Y - 1) ** 3 - X * X * Y ** 3 < 0
    frame = ~out
    cv.arr[frame, :3] = hexc("#ff8ac0")[:3]
    cv.arr[out, :3] = mix(hexc("#8a0a3a"), hexc("#ff4a7a"), beat)[:3]
    hi = out & (cv.yy() < 0.45) & (np.abs(((cv.xx() * 2) % 1) - 0.35) < 0.06)
    cv.arr[hi, :3] = hexc("#ffd0e0")[:3]
    return out * (0.3 + 0.7 * beat)


w3_head_item("heart_glasses", "Heart Glasses", "MASK",
             "Pink glasses with heart-shaped lenses that beat and glow like a crush.",
             [Bone("hearts", "head", cubes=[Cube((-4.5, -7.5, -5.1), (9, 4, 1), w3_anim_box(heart_lens_fn, "#a01a5a"))]
                   + w4_temples(["#ffb0d0", "#ff5a9a", "#c0286a", "#4a0828"]))],
             view=dict(HEAD_VIEW, yaw=18))


# ======================================== back items

# ---- Wind-Up Key: a big brass wind-up key in your back, turning round and round

def brass_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    sheen = np.exp(-((u + t - ph * 2.4 + 0.2) % 2.4 - 0.7) ** 2 / 0.02) * 0.3
    cv.arr[:] = bands(np.clip(0.3 + t * 0.4 - sheen, 0, 0.999), ["#fff6c0", "#ffd84a", "#d8a02a", "#a0701a", "#6a4a10"], 0.3)
    return np.full((cv.h, cv.w), 0.05) + sheen


def windup_key():
    b = w3_anim_box(brass_fn, "#3a2408")
    # the axis bone turns the key's own frame so its spin (about y) turns it about the body's z (out of your back):
    # before the turn, y is how far out of the back and z is up and down
    axis = Bone("key_axis", "body", (0, 5, 2), (90, 0, 0))
    key = Bone("key", "body", (0, 5, 2), cubes=[
        Cube((-0.5, 5, 1.5), (1, 4, 1), b),                       # the shaft, out of your back
        Cube((-5, 9, 0), (4, 1, 4), b), Cube((1, 9, 0), (4, 1, 4), b), Cube((-1, 9, 1), (2, 1, 2), b)],
        anim={"type": "spin", "speed": 90}, parent="key_axis")
    return [axis, key]


w3_back_item("windup_key", "Wind-Up Key", "A big brass wind-up key in your back, turning round and round like a clockwork toy.",
             windup_key(), frametime=1.5)


# ---- Aquarium Pack: a little glass tank on your back, fish swimming through it and bubbles rising

def tank_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    cv.arr[:] = bands(np.clip(0.2 + t * 0.6, 0, 0.999), ["#9ae8f8", "#4ab8e0", "#1a84b4", "#0e5a8a"], 0.3)
    sand = t > 0.85
    cv.arr[sand, :3] = hexc("#e8d090")[:3]
    weed = (np.abs(((u * 3) % 1) - 0.5 + 0.08 * np.sin(t * 10 + ph * math.tau)) < 0.06) & (t > 0.45)
    cv.arr[weed, :3] = hexc("#3ab45a")[:3]
    g = np.zeros((cv.h, cv.w), np.float32)
    if face in ("south", "north", "east", "west"):
        for k, (col, yy, sp) in enumerate((("#ff8a2a", 0.3, 1), ("#ffd23a", 0.55, -1), ("#ff5aa8", 0.7, 1))):
            fx_ = (ph * sp + k * 0.37) % 1.0
            fx_ = fx_ * 1.3 - 0.15
            body = ((u - fx_) / 0.12) ** 2 + ((t - yy) / 0.07) ** 2 < 1
            tail = (np.abs(t - yy) < 0.06 * (1 - np.abs(u - fx_ + 0.15 * sp) / 0.06)) & (np.abs(u - fx_ + 0.15 * sp) < 0.06)
            cv.arr[body | tail, :3] = hexc(col)[:3]
            eye = (np.abs(u - fx_ - 0.06 * sp) < 0.025) & (np.abs(t - yy + 0.01) < 0.025)
            cv.arr[eye, :3] = hexc("#0a0a10")[:3]
        bub = np.zeros((cv.h, cv.w), bool)
        for k in range(4):
            bx, by = 0.15 + k * 0.22, (1 - (ph * 2 + k * 0.3) % 1)
            bub |= ((u - bx) / 0.04) ** 2 + ((t - by) / 0.04) ** 2 < 1
        cv.arr[bub, :3] = hexc("#e8ffff")[:3]
        g = bub * 0.6
    return g


def tank_rim_fn(cv, face, ph):
    y, x = cv.grid()
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.3 + t * 0.4 + 0.08 * np.sin(x * 1.7), 0, 0.999), ["#7a7e8a", "#5a5e6a", "#3a3e48", "#22242c"], 0.3)
    cv.arr[(y == 0) | (y == cv.h - 1) | (x == 0) | (x == cv.w - 1), :3] = hexc("#14161c")[:3]
    rivet = ((x % max(3, cv.w // 6)) == 2) & (np.abs(t - 0.5) < 0.3)
    cv.arr[rivet, :3] = hexc("#c8ccd8")[:3]
    lamp = (face == "top") & (np.abs(u - 0.5) < 0.12) & (np.abs(t - 0.5) < 0.3)
    pulse = 0.5 + 0.5 * math.cos(ph * math.tau)
    cv.arr[lamp, :3] = mix(hexc("#3a8ab4"), hexc("#c8f8ff"), pulse)[:3]
    return lamp * (0.4 + 0.6 * pulse)


def aquarium():
    water = w3_anim_box(tank_fn, "#c8e8f0")
    rim = w3_anim_box(tank_rim_fn, "#0e1016")
    return [Bone("tank", "body", cubes=[Cube((-4, 0, 2.2), (8, 9, 3), water), Cube((-4.5, -1, 2), (9, 1, 4), rim),
                                        Cube((-4.5, 9, 2), (9, 1, 4), rim)] + W3_STRAPS())]


w3_back_item("aquarium_pack", "Aquarium Pack", "A little glass tank on your back: fish swim back and forth, weed sways and bubbles rise.",
             aquarium(), frametime=2)


# ---- Crystal Cluster: three crystals floating behind your back, bobbing on their own and glinting

def crystal_shard_fn(hi, mid, lo):
    def fn(cv, face, ph):
        t, u = cv.yy(), cv.xx()
        y, x = cv.grid()
        facet = ((x // max(1, cv.w // 2)) + (y // max(1, cv.h // 3))) % 3
        cv.arr[:] = palette(facet.astype(int), [hi, mid, lo])
        g = np.exp(-((t - ((ph * 1.4) % 1.4 - 0.2)) / 0.1) ** 2)
        cv.arr[g > 0.5, :3] = hexc("#ffffff")[:3]
        return 0.3 + g * 0.7
    return fn


def crystal_cluster():
    out = []
    for k, (x, y, h, cols) in enumerate(((-3, 1, 5, ("#d0f8ff", "#7ad8f0", "#3a9ac8")), (0, -2, 7, ("#f0d8ff", "#b07aff", "#6a3ad0")),
                                          (3, 1, 5, ("#d8ffe8", "#7af0b0", "#2aa86a")))):
        out.append(Bone(f"crystal{k}", "body", (x, y + h / 2, 5), (0, 0, (k - 1) * 12),
                        cubes=[Cube((x - 1, y, 4), (2, h, 2), w3_anim_box(crystal_shard_fn(*cols), "#1a1a30")),
                               Cube((x - 0.5, y - 1, 4.5), (1, 1, 1), w3_anim_box(crystal_shard_fn(*cols)))],
                        anim={"type": "bob", "amp": 0.8, "speed": 0.4 + k * 0.1, "phase": k * 0.33}, emissive=False))
    return out


w3_back_item("crystal_cluster", "Crystal Cluster", "Three crystals of ice, amethyst and jade float behind your back, bobbing and glinting.",
             crystal_cluster(), frametime=1.5)


# ---- Boombox: a chunky boombox slung on your back, speakers thumping and EQ bars bouncing

def boombox_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    cv.arr[:] = bands(np.clip(0.3 + t * 0.4, 0, 0.999), ["#5a5e6a", "#3a3e48", "#22242c", "#14161c"], 0.3)
    if face != "south":
        stripe = np.abs(t - 0.5) < 0.1
        cv.arr[stripe, :3] = hexc("#ff3a6a")[:3]
        return None
    f = int(round(ph * 16)) % 16
    beat = [1.0, 0.4, 0.7, 0.3][f % 4]
    g = np.zeros((cv.h, cv.w), np.float32)
    for cx in (0.2, 0.8):
        d = np.sqrt(((u - cx) / 0.17) ** 2 + ((t - 0.55) / 0.36) ** 2)
        cone = d < 0.95
        cv.arr[cone, :3] = hexc("#0e1016")[:3]
        ring = np.abs(d - (0.45 + 0.35 * beat)) < 0.1
        cv.arr[cone & ring, :3] = hexc("#3a3e48")[:3]
        cv.arr[d < 0.22, :3] = hexc("#8a8e9a")[:3]
    eq_x = (u > 0.36) & (u < 0.64)
    bars = ((x // 2) % 2 == 0)
    rng = np.random.default_rng(300 + f)
    lvl = rng.uniform(0.2, 1.0, cv.w)
    col_h = lvl[x.astype(int)]
    eq = eq_x & bars & (t > 0.85 - col_h * 0.6) & (t < 0.85)
    cv.arr[eq_x & (t > 0.2) & (t < 0.88), :3] = hexc("#0a0a10")[:3]
    cv.arr[eq, :3] = hsv_rgb(np.clip((1 - (0.85 - t) / 0.6) * 0.35, 0, 0.35)[eq], 0.85, 1.0)
    g = eq * 0.9
    return g


def boombox():
    b = w3_anim_box(boombox_fn, "#0a0a10")
    handle = w3_box(["#8a8e9a", "#5a5e6a", "#3a3e48"], "#14161c")
    return [Bone("boombox", "body", (0, 6, 3.5), (0, 0, 8), cubes=[Cube((-5, 2, 2.2), (10, 6, 3), b),
                                                                  Cube((-3, 0, 3), (1, 2, 1), handle), Cube((2, 0, 3), (1, 2, 1), handle),
                                                                  Cube((-3, -1, 3), (6, 1, 1), handle)] + W3_STRAPS())]


w3_back_item("boombox", "Boombox", "A chunky boombox slung on your back, its speakers thumping and EQ bars bouncing to the beat.",
             boombox(), frametime=1)


# ======================================== auras

def aura_vinyl_fn(cv, X, Z):
    """A spinning vinyl record: grooves catching the light, a label in the middle, a sheen turning round."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    T = cv.phase * math.tau
    groove = (np.abs(((r * 40) % 1) - 0.5) < 0.2) & (r > 0.32) & (r < 0.95)
    sheen = np.exp(-(np.angle(np.exp(1j * (ang - T))) / 0.25) ** 2) + np.exp(-(np.angle(np.exp(1j * (ang - T - math.pi))) / 0.25) ** 2)
    A = (r < 0.97) * (0.55 + 0.25 * groove + 0.2 * sheen * (r > 0.32))
    C = np.ones(r.shape + (3,), np.float32) * hexc("#1a1a24")[:3]
    C[groove] = hexc("#2a2a38")[:3]
    sh = (sheen > 0.5) & (r > 0.32) & (r < 0.95)
    C[sh] = hexc("#8a8aa8")[:3]
    label = r < 0.3
    C[label] = hexc("#ff3a6a")[:3]
    C[(r < 0.3) & (np.abs(np.angle(np.exp(1j * (ang - T)))) < 0.3) & (r > 0.12)] = hexc("#ffd23a")[:3]
    C[r < 0.05] = hexc("#0a0a10")[:3]
    A = np.where(label, 1.0, A)
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("vinyl_record", "Vinyl Record", "A vinyl record spins under your feet, light sliding round its grooves, music notes drifting up.",
        aura_vinyl_fn, {"type": "aura", "pattern": "orbit", "particle": "soft", "colors": ["#FF6AD8", "#6AE0FF", "#FFD23A"], "rate": 4,
                        "size": 0.4, "life": 1.0, "sizeEnd": 0.3, "gravity": -0.1}, spin=0)


def aura_ripple_fn(cv, X, Z):
    """A pool of water: ripples spread out from your feet again and again, caustic light shimmering in it."""
    r = np.sqrt(X * X + Z * Z)
    ph = cv.phase
    ripple = np.zeros_like(r)
    for k in range(3):
        rr = ((ph + k / 3) % 1.0) * 0.95
        ripple = np.maximum(ripple, np.exp(-((r - rr) / 0.03) ** 2) * (1 - rr))
    caus = 0.5 + 0.5 * np.sin(X * 23 + np.sin(Z * 17 + ph * math.tau) * 2) * np.sin(Z * 19 - ph * math.tau)
    A = (r < 0.95) * (0.3 + 0.15 * caus) + ripple * 0.7
    C = np.ones(r.shape + (3,), np.float32) * hexc("#1a84b4")[:3]
    C[caus > 0.8] = hexc("#4ab8e0")[:3]
    C[ripple > 0.3] = hexc("#e8ffff")[:3]
    C[(r > 0.9) & (r < 0.95)] = hexc("#9ae8f8")[:3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("ripple_pool", "Ripple Pool", "A pool of clear water follows your feet, ripples spreading out and light shimmering through it.",
        aura_ripple_fn, {"type": "aura", "pattern": "ground", "particle": "soft", "colors": ["#E8FFFF", "#7AE0FF"], "rate": 3,
                         "size": 0.35, "life": 0.9, "sizeEnd": 0.6, "gravity": -0.05}, spin=0)


def aura_plasma_fn(cv, X, Z):
    """A ring of plasma: arcs of pink and cyan electricity crawling round a glowing band."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    T = cv.phase * math.tau
    band = np.abs(r - 0.78) < 0.05
    arcs = np.zeros_like(r, dtype=bool)
    for k in range(5):
        wob = 0.78 + 0.1 * np.sin(ang * 9 + k * 2.1 + T * (2 + k % 2)) * np.sin(ang * 4 - T + k)
        arcs |= (np.abs(r - wob) < 0.018) & (np.cos(ang - T * (1 if k % 2 else -1) - k * 1.3) > 0.2)
    inner = np.clip(1 - np.abs(r - 0.78) / 0.25, 0, 1) * 0.25
    A = band * 0.9 + arcs * 1.0 + inner
    C = np.ones(r.shape + (3,), np.float32) * hexc("#b04aff")[:3]
    C[band] = hexc("#ff8ae0")[:3]
    C[arcs] = hexc("#e0ffff")[:3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("plasma_ring", "Plasma Ring", "A ring of plasma hums round your feet, arcs of electricity crawling all the way round it.",
        aura_plasma_fn, {"type": "aura", "pattern": "orbit", "particle": "soft", "colors": ["#E0FFFF", "#FF8AE0"], "rate": 4,
                         "size": 0.35, "life": 0.5, "sizeEnd": 0.2, "gravity": 0.0}, spin=0, frames=16, frametime=1.5)


def aura_compass_fn(cv, X, Z):
    """A golden compass rose: eight points, the north needle swinging and settling, a ring of degree ticks."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    ph = cv.phase
    swing = math.sin(ph * math.tau) * 0.5 * math.exp(-((ph % 0.5) * 3))
    pts = np.zeros_like(r, dtype=bool)
    for k in range(8):
        a = k * math.tau / 8 + (swing if k == 6 else 0)
        L = 0.85 if k % 2 == 0 else 0.55
        d = np.abs(np.angle(np.exp(1j * (ang - a))))
        pts |= (d * r < 0.09 * (1 - r / L)) & (r < L)
    ticks = (r > 0.88) & (r < 0.95) & (np.abs(((ang / math.tau * 36) % 1) - 0.5) > 0.42)
    rim = (r > 0.95) & (r < 0.98)
    north = (np.abs(np.angle(np.exp(1j * (ang - (-math.pi / 2 + swing))))) * r < 0.09 * (1 - r / 0.85)) & (r < 0.85)
    shine = 0.5 + 0.5 * math.cos(ph * math.tau * 2)
    A = pts * 0.9 + ticks * 0.8 + rim * 1.0 + north * 0.1
    C = np.ones(r.shape + (3,), np.float32) * hexc("#e8b83a")[:3]
    C[pts] = hexc("#ffd84a")[:3]
    C[north] = mix(hexc("#ff3a3a"), hexc("#ffb0a0"), shine)[:3]
    C[ticks | rim] = hexc("#fff4c0")[:3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("star_compass", "Star Compass", "A golden compass rose at your feet, its red needle swinging round and settling as you move.",
        aura_compass_fn, {"type": "aura", "pattern": "halo", "particle": "soft", "colors": ["#FFF4C0", "#FFD84A"], "rate": 3,
                          "size": 0.35, "life": 0.8, "sizeEnd": 0.2, "gravity": 0.0}, spin=0)


# ======================================== swords

def sakura_style(t, u, ph, face, cv):
    col = bands(np.clip(0.2 + np.abs(u - 0.5) * 0.9, 0, 0.999), ["#fff0f6", "#ffc0d8", "#ff8ab8", "#c84a7a"], 0.3)
    y, x = cv.grid()
    h = hash_noise(cv.h, cv.w, 721)
    petal = np.roll(h > 0.93, int(round(ph * cv.h * 2)), 0)
    col[petal, :3] = hexc("#ffffff")[:3]
    return col, 0.15 + petal * 0.7


def matrix_style(t, u, ph, face, cv):
    y, x = cv.grid()
    col = np.zeros((cv.h, cv.w, 4), np.float32)
    col[..., :3] = hexc("#03100a")[:3]
    col[..., 3] = 1
    g = np.zeros((cv.h, cv.w), np.float32)
    digits = hash_noise(cv.h, cv.w, 731 + int(ph * 16)) > 0.35
    for c in range(cv.w):
        sp = 1 + (c * 7 % 3)
        head = ((ph * sp + c * 0.37) % 1.0) * cv.h * 1.4
        d = head - y[:, c]
        tail = (d >= 0) & (d < cv.h * 0.5)
        k = np.clip(1 - d / (cv.h * 0.5), 0, 1)
        digit = digits[:, c]
        on = tail & digit
        col[on, c, :3] = mix(hexc("#0a5a2a")[None, :], hexc("#9affb0")[None, :], k[on][:, None])[:, :3]
        col[(d >= 0) & (d < 1), c, :3] = hexc("#e8ffe8")[:3]
        g[on, c] = k[on]
    return col, g


def heartbeat_style(t, u, ph, face, cv):
    """Dark crimson steel with a heart-monitor trace etched the whole length of the blade; a bright pulse runs up it
    from the hilt to the point twice a loop, lighting the trace as it goes."""
    col = bands(np.clip(0.3 + np.abs(u - 0.5) * 0.8, 0, 0.999), ["#6a1a2a", "#4a0e1a", "#300810", "#1e0408"], 0.3)
    if face not in ("north", "south"):
        return col, np.zeros((cv.h, cv.w), np.float32) + 0.05
    y, x = cv.grid()
    px, py = x + 0.5, y + 0.5
    pts = []
    beats = 3                                                  # three heartbeats along the blade
    for i in range(beats):
        t0 = 0.06 + i / beats * 0.9
        L = 0.9 / beats
        for dt, dx in ((0, 0), (0.30, 0), (0.36, -0.22), (0.42, 0.34), (0.48, -0.30), (0.54, 0), (0.75, 0.08), (0.86, 0)):
            pts.append((t0 + dt * L, 0.5 + dx))
    pts.append((0.98, 0.5))
    poly = [(uu * cv.w, (1 - tt) * cv.h) for tt, uu in pts]
    d = seg_dist(px, py, poly)
    head = (ph * 2) % 1.0 * 1.2 - 0.1
    behind = np.clip(1 - (head - t) / 0.35, 0, 1) * (t <= head + 0.02)
    trace = d < max(0.8, cv.s * 0.11)
    glow = (d < max(2.0, cv.s * 0.28)) & ~trace
    col[trace, :3] = mix(hexc("#e0284a")[:3], hexc("#ffffff")[:3], behind[trace][:, None] ** 2)
    col[glow, :3] = mix(col[glow, :3], hexc("#ff3a5a")[:3], 0.15 + 0.6 * behind[glow][:, None])
    g = np.where(trace, 0.35 + 0.65 * behind, np.where(glow, 0.5 * behind, 0.04))
    return col, g


def amethyst_style(t, u, ph, face, cv):
    y, x = cv.grid()
    facet = (((x * 2 + y) // max(1, cv.w // 2)) % 3).astype(int)
    col = palette(facet, ["#e8d0ff", "#b07aff", "#6a3ad0"])
    pulse = 0.5 + 0.5 * np.sin(t * 8 - ph * math.tau * 2)
    core = np.abs(u - 0.5) < 0.18
    col[core, :3] = mix(hexc("#8a4ae0")[None, None, :], hexc("#ffffff")[None, None, :], pulse[..., None])[core][:, :3]
    return col, core * pulse * 0.9 + 0.1


def aurora_style(t, u, ph, face, cv):
    w = np.sin(t * 6 + u * 3 - ph * math.tau) * 0.5 + 0.5
    col = bands(np.clip(w * 0.9, 0, 0.999), ["#0a1a3a", "#1a6a8a", "#3ad8a8", "#9aff8a", "#d08aff"], 0.4)
    return col, 0.25 + w * 0.6


def shadowflame_style(t, u, ph, face, cv):
    n = np.roll(pnoise(cv.h, cv.w, 2, 741, 3, aspect=2), -int(round(ph * cv.h)), 0)
    v = np.clip(n * 0.8 + (0.5 - np.abs(u - 0.5)) * 0.6, 0, 0.999)
    col = bands(v, ["#0a0612", "#1a0a2e", "#3a1a6a", "#7a3aff", "#c8a8ff"], 0.3)
    return col, np.clip(v - 0.35, 0, 1) * 1.4


w3_sword("sakura_blade", "Sakura Blade", "A pale pink blade with cherry-blossom petals drifting up through it.", sakura_style,
         ["#ffffff", "#ffd0e0", "#c88aa8"], ["#3a1a2a", "#2a0e1a", "#1a080e"], "#ff8ab8")
w3_sword("matrix_blade", "Code Blade", "A black blade with green code raining down it, column after column.", matrix_style,
         ["#3a3e48", "#22242c", "#14161c"], ["#1a2a1e", "#0e1a12", "#080e0a"], "#7aff8a", frametime=1)
w3_sword("heartbeat_blade", "Heartbeat Blade", "A dark blade with a red heartbeat line racing up it from hilt to tip.",
         heartbeat_style, ["#c8c8d0", "#8a8a98", "#4a4a58"], ["#3a0e14", "#2a080c", "#1a0406"], "#ff4a6a")
w3_sword("amethyst_blade", "Amethyst Blade", "A faceted violet crystal blade, light pulsing up through its core.", amethyst_style,
         ["#e8e8f0", "#a8a8c0", "#6a6a88"], ["#2a1a4a", "#1a0e30", "#0e0620"], "#e0c0ff")
w3_sword("aurora_blade", "Aurora Blade", "A blade full of northern lights, green, teal and violet rolling through it.", aurora_style,
         ["#d8fff0", "#7ad8c0", "#3a8a7a"], ["#14243a", "#0e1828", "#080e1a"], "#9aff8a")
w3_sword("shadowflame_blade", "Shadowflame Blade", "A blade of black and violet fire, flames licking up it from the hilt.",
         shadowflame_style, ["#5a4a7a", "#3a2a5a", "#1a1030"], ["#1a1024", "#0e0818", "#08040e"], "#c8a8ff")


# ======================================== pets

# ---- Saucer Buddy: a tiny flying saucer by your shoulder, its rim lights chasing round, a little alien in the dome

SAU = (HOVER[0], HOVER[1] - 0.5, HOVER[2])


def saucer_paint(part):
    def p(face, cv):
        A = MCArt(face, cv, mc_seed("saucer", part, face, tuple(cv.cube.size)))
        f = int(cv.phase * 16)
        if part == "disc":
            A.tput(np.ones((A.h, A.w), bool), "#c8ccd8")
            A.tput(A.y >= A.h - 1, "#7a808e")
            if face in ("north", "south", "east", "west"):
                k = {"north": 0, "east": 1, "south": 2, "west": 3}[face]
                on = ((A.x + k * A.w + f) % 4) == 0
                A.tput(on & (A.y == 0), "#ffd23a", glow=1.0)
                A.tput(~on & (A.y == 0), "#5a4a1a")
        elif part == "dome":
            A.tput(np.ones((A.h, A.w), bool), "#9af8ff", alpha=0.75, glow=0.35)
            if face == "north":
                A.dot([(A.w // 2, A.h - 1)], "#5aff6a", glow=0.6)
                if f % 8 != 0:
                    A.dot([(A.w // 2, A.h - 1)], "#0a2a0a")
        else:
            on = (f % 4) < 2
            A.tput(np.ones((A.h, A.w), bool), "#ff3a6a" if on else "#5a0a1a", glow=1.0 if on else 0.0)
        mc_finish(A, light=part != "dome")
        A.done()
    return p


def saucer_buddy():
    a = SAU
    body = pet_body("saucer", a, [PC(a, (-2, -3, -2), (4, 1, 4), saucer_paint("disc")),
                                  PC(a, (-1, -4, -1), (2, 1, 2), saucer_paint("dome")),
                                  PC(a, (-0.5, -2, -0.5), (1, 1, 1), saucer_paint("beacon"))])
    body.anim = dict(PET_ANIM, amp=0.9, speed=1.0)
    return [body]


w3_pet("saucer_buddy", "Saucer Buddy", "A tiny flying saucer hovers by your shoulder, rim lights chasing round and a little alien peeking out.",
       saucer_buddy(), "#9af8ff")


# ---- Lucky Cat: a little golden beckoning cat that floats by your shoulder, waving its paw

LCK = (HOVER[0], HOVER[1] - 0.5, HOVER[2])


def lucky_paint(part):
    def p(face, cv):
        A = MCArt(face, cv, mc_seed("lucky", part, face, tuple(cv.cube.size)))
        shine = 0.5 + 0.5 * math.cos(math.tau * cv.phase)
        if part in ("body", "paw"):
            A.tput(np.ones((A.h, A.w), bool), "#fff4e0")
            band = np.abs(((A.x + A.y) / max(1, A.w + A.h) - cv.phase * 1.4 + 0.2)) < 0.18
            A.tput(band, "#fffef8" if part == "body" else "#ffe08a", glow=0.3 if part == "paw" else 0.0)
            if part == "body" and face == "north":
                A.dot([(1, 1), (A.w - 2, 1)], "#1a1a24")
                A.tput((A.y == A.h - 2) & (np.abs(A.x - (A.w - 1) / 2) < 1), mix(hexc("#a8700a"), hexc("#fff6c0"), shine), glow=0.4 + 0.6 * shine)
                A.tput(A.y == A.h - 3, "#e03a3a")
        elif part == "ear":
            A.tput(np.ones((A.h, A.w), bool), "#fff4e0")
            if face == "north":
                A.tput(np.ones((A.h, A.w), bool), "#ff9ab0")
        mc_finish(A)
        A.done()
    return p


def lucky_cat():
    a = LCK
    body = pet_body("lucky", a, [PC(a, (-1.5, -4, -1), (3, 3, 2), lucky_paint("body"))])
    body.anim = dict(PET_ANIM, amp=0.8, speed=0.9)
    ear = Bone("ear_r", "root", P(a, -1, -4, 0), cubes=[PC(a, (-1.5, -5, -0.5), (1, 1, 1), lucky_paint("ear"))], parent="lucky")
    paw = Bone("paw", "root", P(a, -1.5, -3, 0), cubes=[PC(a, (-2.5, -3.5, -0.5), (1, 2, 1), lucky_paint("paw"))],
               anim={"type": "sway", "amp": 25, "speed": 1.4}, parent="lucky")
    return [body, paw] + pet_pair(ear, a)


w3_pet("lucky_cat", "Lucky Cat", "A little white beckoning cat that floats by your shoulder, waving its paw, its gold bell shining.",
       lucky_cat(), "#ffd23a")
