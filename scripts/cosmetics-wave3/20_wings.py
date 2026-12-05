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


def w3_wings(id, name, desc, st, rod, gem=None, anim=(32, 12, 1.6), frametime=1.8):
    extra = [Cube((-2.5, 0.4, AW_Z + 0.6), (2, 2, 2), gem)] if gem else []
    item(id, name, "WINGS", "SPECIAL", 0, desc,
         aw_wing("wing", w3_wing_painter(st), None, aw_rod(*rod, glow=0.3), wing_anim(*anim), extra=extra),
         view=AW_VIEW, animation=dict(W3_WING_ANIM, frametime=frametime))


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
          "shaft": "#ffd84a", "shaft_glow": 0.8, "arm": ["#fff4b0", "#ffa82a", "#d0380a"], "arm_glow": 0.6},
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
          "alpha": 0.85, "hi": "#ffffff", "arm": ["#ffffff", "#d8d0ff", "#8a7ac8"], "arm_glow": 0.4},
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
          "arm_glow": 0.3},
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
          "shaft": "#fff8e8", "hi": "#ffffff", "arm": ["#fff8e8", "#e8c060", "#a07a2a"], "arm_glow": 0.2},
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
          "arm": ["#5a4a80", "#2e2444", "#12121c"], "arm_glow": 0.0},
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
          "shaft": "#9ae8f8", "arm": ["#9ae8f8", "#1a84b4", "#083a62"]},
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
          "arm": ["#fff8a0", "#4a80c8", "#14244e"], "arm_glow": 0.2},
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
          "hi": "#e8eef8", "arm": ["#d8e0ec", "#7e889c", "#3e4452"], "vane": 0.9},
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
