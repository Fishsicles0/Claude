# ---------------------------------------------------------------------------------------------- the Evade Redline set
# Run inside build-cosmetics.py (exec'd into its globals: every helper there is in scope, the Evade cloak's too).
#
# The house set to go with the Evade Redline Cloak: armour, wings, a cap, a mask, an aura and a blade (which comes on
# every tool), all in the cloak's colours: gloss black with red trim, the Evade mark glowing on each piece, and its
# motion streaks racing across them. Original designs.

EVS_BLACK = ["#3a3a42", "#26262c", "#1a1a1f", "#111114", "#09090b"]
EVS_RED = ["#ffe2e0", "#ff5b69", "#e11d2e", "#9c1420", "#4e0e16"]
EVS_LINE = "#050506"
EVS_HOT = "#ff5b69"


def evs_mark(cv, cx, cy, size):
    """The Evade mark's coverage (0..1) and its streaks', centred on (cx, cy) texels, `size` texels tall."""
    body, streaks = evc_mark_polys(cx, cy, size)
    return evc_poly_mask(cv, body), evc_poly_mask(cv, streaks)


def evs_streaks(u, t, ph, rate=1.0, n=3.0, width=0.07, slant=0.35):
    """Motion streaks racing across a face from right to left (like the mark's own), looping with the phase: 0..1."""
    s = (u * n + t * slant + ph * rate * n) % 1.0
    head = np.clip(1 - np.abs(s - 0.5) / width, 0, 1)
    rows = np.abs(((t * 4 + 0.25) % 1) - 0.5) < 0.18          # in thin rows, not a whole wall of light
    return head * rows


# ======================================== armour: a new "evade" theme for the shared outfit skeleton

OUTFIT_THEMES["evade"] = dict(plate=EVS_BLACK, trim=["#ff8a8f", "#e11d2e", "#9c1420", "#4e0e16"], line=EVS_LINE,
                              glow=["#4e0e16", "#9c1420", "#e11d2e", "#ff5b69", "#ffe2e0"], pattern="redline")

_evs_pattern_base = _pattern


def _pattern(th, cv, face, ph, seed):
    """Adds the Redline pattern: thin red seams with streaks of light racing along them, right to left."""
    if th["pattern"] != "redline":
        return _evs_pattern_base(th, cv, face, ph, seed)
    t, u = cv.yy(), cv.xx()
    d = t + u * 0.45 + (seed % 7) * 0.13
    px = 1.0 / max(cv.h, 1)
    line = np.abs(((d * 1.1) % 1) - 0.5) > 0.5 - max(0.022, px * 0.7)
    pulse = np.clip(1 - ((u + t * 0.3 - ph) % 1.0) / 0.4, 0, 1)
    return line, 0.35 + 0.65 * pulse, 2 + 2 * pulse


def evs_chest_mark(cv, face, ph):
    """The chest core: the Evade mark glowing white-hot out of red, beating twice a loop."""
    cv.arr[:] = hexc("#0b0b0d")
    if face != "north":
        cv.arr[..., :3] = hexc("#1a1a1f")[:3]
        return None
    body, streaks = evs_mark(cv, cv.w * 0.52, cv.h * 0.5, cv.h * 0.9)
    beat = 0.5 + 0.5 * math.cos(ph * math.tau * 2)
    halo = evc_blur(np.clip(body + streaks, 0, 1), max(1.0, cv.w / 12))
    evc_lay(cv.arr, halo * (0.5 + 0.3 * beat), "#9c1420")
    evc_lay(cv.arr, streaks, "#e11d2e")
    evc_lay(cv.arr, body, mix(hexc("#ff5b69"), hexc("#ffe2e0"), beat)[:3])
    return np.clip(body + streaks * 0.8 + halo * 0.6, 0, 1)


def evs_crest(th):
    """A swept blade crest along the helm, raked back like the mark's streaks, its edge burning red."""
    edge = energy_face(th, 1210, "gem")
    plate = armour_plate(th, 1211, trim=False, rivets=False)
    crest = [Cube((-0.5, -10.0, -4.0), (1, 2, 3), plate), Cube((-0.5, -11.0, -2.0), (1, 2, 4), plate),
             Cube((-0.5, -12.0, 0.0), (1, 2, 4), plate), Cube((-0.5, -13.0, 2.5), (1, 2, 3), plate),
             Cube((-0.5, -11.0, -4.5), (1, 1, 2), edge), Cube((-0.5, -12.0, -2.5), (1, 1, 2), edge),
             Cube((-0.5, -13.0, -0.5), (1, 1, 2), edge), Cube((-0.5, -14.0, 2.0), (1, 1, 3), edge)]
    # two streak fins behind each eye, like the mark's motion lines
    fins = [Cube((4.4, -6.0, -2.0), (1, 1, 5), edge), Cube((4.4, -4.5, -1.0), (1, 1, 4), edge)]
    f = Bone("fins_r", "head", cubes=fins, emissive=True)
    return [Bone("crest", "head", cubes=crest[:4]), Bone("crest_edge", "head", cubes=crest[4:], emissive=True),
            f, _left(f, "fins_l", "head")]


def evs_outfit():
    bones = outfit_bones("evade", crest=evs_crest, shoulder=spikes(None, 3, 3, emissive=True, crystal=True),
                         back=spine(None, 5, emissive=True), orbit=(shard, 3, 9, 6, 60))
    chest = next(b for b in bones if b.name == "chest")
    core = next(c for c in chest.cubes if c.size == [3, 3, 1])
    core.paint = w3_anim_box(evs_chest_mark)
    return bones


item("evade_redline_armour", "Evade Redline Armour", "OUTFIT", "SPECIAL", 0,
     "The house armour to match the Redline Cloak: gloss black plate traced with red seams, streaks of light racing "
     "along them, a swept blade crest on the helm and the Evade mark glowing on your chest.",
     evs_outfit(), view=OUTFIT_VIEW, animation=dict(OUTFIT_ANIM))


# ======================================== wings: black blades with red edges, streaks racing out to the tips

def evs_streak(a, along, side, ph, cov):
    s = (along * 2.5 - ph * 2 + a * 0.6) % 1.0
    return (s < 0.1) & (np.abs(side) < 0.22) & (along > 0.12) & ~np.bool_(cov)


def evs_wing_cols(a, along, side, ph, cov):
    k = np.clip(0.3 + (1 - along) * 0.3 + (side > 0) * 0.2, 0, 0.999)
    col = bands(k, EVS_BLACK, 0.3)
    col[evs_streak(a, along, side, ph, cov), :3] = hexc(EVS_HOT)[:3]
    col[along > 0.93, :3] = hexc("#e11d2e")[:3]
    return col


def evs_wing_glow(a, along, side, ph, cov):
    return np.clip(evs_streak(a, along, side, ph, cov) * 1.0 + (along > 0.93) * 0.8, 0, 1)


w3_wings("evade_redline_wings", "Evade Redline Wings",
         "Black blade-wings edged in red, streaks of light racing out along every blade to the glowing tips, with "
         "black chains and red gems swinging from them.",
         {"line": EVS_LINE, "cols": evs_wing_cols, "glow": evs_wing_glow, "shape": "blade", "hi": "#c8182a", "shaft": "#2a0a0e",
          "arm": ["#ff5b69", "#9c1420", "#2a0a0e"], "arm_glow": 0.4, "vane": 0.85,
          "chain": (["#6a6a74", "#2a2a30", "#141418", "#050506"], EVS_LINE, None)},
         (["#ff5b69", "#9c1420", "#2a0a0e"], EVS_LINE), gem=w3_gem("#ffe2e0", "#9c1420", "#e11d2e"), anim=(30, 10, 1.4))


# ======================================== hat: a black cap with the mark on the front and a light strip on the brim

def evs_cap_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    k = {"top": 0.1, "bottom": 0.9}.get(face, 0.25 + t * 0.5)
    cv.arr[:] = bands(np.clip(k * np.ones_like(t), 0, 0.999), EVS_BLACK, 0.3)
    cv.arr[((x + y) % 3) == 0, :3] *= 0.85                      # twill
    glow = np.zeros((cv.h, cv.w), np.float32)
    if face == "top":
        # six stitched panels meeting at the button, a red seam down the middle
        seam = (np.abs(u - 0.5) < 0.03) | (np.abs(t - 0.5) < 0.03)
        cv.arr[seam, :3] = hexc("#9c1420")[:3]
        glow += seam * 0.3
    if face == "north":
        body, streaks = evs_mark(cv, cv.w * 0.5, cv.h * 0.55, cv.h * 0.78)
        sweep = np.clip(1 - np.abs((u - ((ph * 1.6) % 1.6 - 0.3))) / 0.08, 0, 1)
        evc_lay(cv.arr, streaks, "#e11d2e")
        evc_lay(cv.arr, body, "#ff5b69")
        evc_lay(cv.arr, body * sweep, "#ffe2e0")
        glow += np.clip(body * (0.6 + 0.4 * sweep) + streaks * 0.6, 0, 1)
    return glow


def evs_brim_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    cv.arr[:] = bands(np.clip((0.15 if face == "top" else 0.75) * np.ones_like(t), 0, 0.999), EVS_BLACK, 0.3)
    glow = np.zeros((cv.h, cv.w), np.float32)
    if face in ("north", "east", "west"):
        # the light strip round the brim's edge: a red line with a bright pulse running along it
        run = np.clip(1 - np.abs(((u - ph * 2) % 1) - 0.5) / 0.1, 0, 1)
        cv.arr[..., :3] = hexc("#e11d2e")[:3]
        cv.arr[run > 0.2, :3] = hexc("#ffe2e0")[:3]
        glow[:] = 0.7 + 0.3 * run
    elif face == "top":
        rim = (t > 0.8)
        cv.arr[rim, :3] = hexc("#9c1420")[:3]
        glow += rim * 0.35
    return glow


def evs_cap():
    crown = w3_anim_box(evs_cap_fn, EVS_LINE)
    brim = w3_anim_box(evs_brim_fn, EVS_LINE)
    button = w3_box(["#ff8a8f", "#e11d2e", "#9c1420"], EVS_LINE)
    return [Bone("cap", "head", (0, -8, 0), (-4, 0, 0), cubes=[
        Cube((-4.5, -9.5, -4.5), (9, 4, 9), crown, inflate=0.1),
        Cube((-4.5, -6.0, -9.0), (9, 1, 5), brim),
        Cube((-0.5, -10.5, -0.5), (1, 1, 1), button)])]


w3_head_item("evade_redline_cap", "Evade Redline Cap", "HAT",
             "A black twill cap with the Evade mark on the front, a light sweeping across it, and a red light strip "
             "pulsing round the brim.",
             evs_cap(), view=dict(HEAD_VIEW, yaw=24), frametime=1.5)


# ======================================== mask: a black half-mask, red vents breathing and streaks racing over it

def evs_mask_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    cv.arr[:] = bands(np.clip((0.2 + t * 0.5) * np.ones_like(t), 0, 0.999), EVS_BLACK, 0.3)
    cv.arr[((x // 2 + y // 2) % 2) == 0, :3] *= 0.88            # carbon weave
    glow = np.zeros((cv.h, cv.w), np.float32)
    if face != "north":
        return glow
    breathe = 0.5 + 0.5 * math.cos(ph * math.tau)
    # three slanted vents each side, raked back like the mark's streaks
    vents = np.zeros_like(t, bool)
    for k in range(3):
        yy = 0.3 + k * 0.17
        for side in (-1, 1):
            m = (np.abs(t - yy + np.abs(u - 0.5) * 0.25) < 0.035) & (np.abs(u - 0.5 - side * 0.3) < 0.1 - k * 0.02)
            vents |= m
    cv.arr[vents, :3] = mix(hexc("#4e0e16"), hexc("#ff5b69"), breathe)[:3]
    glow += vents * (0.2 + 0.7 * breathe)
    # the mark small on the chin, streaks racing over the plate
    body, streaks = evs_mark(cv, cv.w * 0.5, cv.h * 0.78, cv.h * 0.32)
    evc_lay(cv.arr, body, "#ff5b69")
    glow += body * 0.9
    st = evs_streaks(u, t, ph, rate=1.0, n=1.5, width=0.05) * (t < 0.3)
    evc_lay(cv.arr, st, "#e11d2e")
    glow += st * 0.8
    # a red rim along the top edge, over the nose
    rim = y == 1
    cv.arr[rim, :3] = hexc("#e11d2e")[:3]
    glow += rim * 0.5
    return np.clip(glow, 0, 1)


def evs_mask():
    plate = w3_anim_box(evs_mask_fn, EVS_LINE)
    side = w3_box(EVS_BLACK, EVS_LINE)
    strap = w3_anim_box(strap_fn, EVS_LINE)
    return [Bone("mask", "head", cubes=[
        Cube((-4.5, -3.5, -5.1), (9, 4, 1), plate),
        Cube((-4.7, -3.0, -4.6), (1, 3, 3), side), Cube((3.7, -3.0, -4.6), (1, 3, 3), side),
        Cube((-4.3, -3.0, -4.3), (9, 1, 9), strap, inflate=0.1)])]


w3_head_item("evade_redline_mask", "Evade Redline Mask", "MASK",
             "A black carbon half-mask with red vents that glow as you breathe, streaks racing over it and the Evade "
             "mark on the chin.",
             evs_mask(), view=dict(HEAD_VIEW, yaw=18))


# ======================================== aura: a red ring at your feet, streaks racing round it, the mark at its heart

def evs_aura_fn(cv, X, Z):
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    ph = cv.phase
    C = np.zeros(r.shape + (3,), np.float32)
    C[:] = hexc("#e11d2e")[:3]
    A = np.zeros_like(r)
    outer = (r > 0.86) & (r < 0.92)
    A = np.where(outer, 1.0, A)
    C[outer] = hexc("#ff5b69")[:3]
    # ticks round the outside, every 15 degrees (4-fold, so the four quarters meet seamlessly)
    tick = (r > 0.93) & (r < 0.99) & (np.abs(((ang / (math.tau / 24)) % 1) - 0.5) > 0.4)
    A = np.where(tick, 0.8, A)
    # streaks racing round the middle band, each a bright head with a fading tail
    s = (ang / (math.tau / 8) - ph * 2) % 1.0
    band = (r > 0.62) & (r < 0.8)
    lane = np.abs(((r - 0.62) / 0.18 * 3) % 1 - 0.5) < 0.22
    tail = np.clip(1 - s / 0.45, 0, 1) * (s < 0.45)
    st = band & lane & (tail > 0)
    A = np.where(st, 0.35 + 0.65 * tail, A)
    C[st & (tail > 0.85)] = hexc("#ffe2e0")[:3]
    inner = (r > 0.56) & (r < 0.59)
    A = np.where(inner, 0.9, A)
    # a soft red pool inside, under the mark
    A = np.where(r < 0.56, np.maximum(A, 0.22 * (1 - r / 0.56)), A)
    C[r < 0.56] = hexc("#9c1420")[:3]
    # the mark in each quarter, between your feet and the streaks (four round the ring as it turns)
    body, streaks = evs_mark(cv, cv.w * 0.34, cv.h * 0.66, cv.h * 0.24)
    if X[0, 0] > X[0, -1]:
        # the plane's other face (u runs the other way): the same spot on the ground, so both faces draw one mark
        body, streaks = body[:, ::-1], streaks[:, ::-1]
    beat = 0.5 + 0.5 * math.cos(ph * math.tau * 2)
    A = np.maximum(A, np.clip(body + streaks * 0.85, 0, 1))
    C[streaks > 0.4] = hexc("#e11d2e")[:3]
    C[body > 0.4] = mix(hexc("#ff5b69"), hexc("#ffe2e0"), beat)[:3]
    w3_sigil_out(cv, A * (r < 1), C)


def evs_aura():
    return sigil_bones(evs_aura_fn, R=11, spin=28)


item("evade_redline_aura", "Evade Redline Aura", "AURA", "SPECIAL", 0,
     "A red ring of light turning at your feet, streaks racing round it, four Evade marks beating inside it and red "
     "sparks rising round you.",
     evs_aura(), fx={"type": "aura", "pattern": "ground", "particle": "soft", "colors": ["#FFE2E0", "#FF5B69", "#E11D2E"],
                     "rate": 5, "size": 0.4, "life": 1.0, "sizeEnd": 0.15, "gravity": -0.35},
     view=AURA_CLOSE, animation={"frames": 16, "frametime": 2, "interpolate": False, "scale": 16})


# ======================================== the blade (and every tool): gloss black, a red core, streaks racing to the tip

def evs_blade_style(t, u, ph, face, cv):
    col = bands(np.clip(0.25 + np.abs(u - 0.5) * 0.9, 0, 0.999), EVS_BLACK, 0.3)
    core = np.abs(u - 0.5) < 0.17
    col[core, :3] = hexc("#9c1420")[:3]
    run = ((t - ph * 2) % 1.0)
    streak = np.clip(1 - run / 0.25, 0, 1) * (run < 0.25)
    hot = core & (streak > 0)
    col[hot, :3] = hexc("#ff5b69")[:3]
    col[hot & (streak > 0.8), :3] = hexc("#ffe2e0")[:3]
    edge = np.abs(u - 0.5) > 0.4
    col[edge, :3] = hexc("#e11d2e")[:3]
    return col, np.clip(core * 0.45 + hot * streak + edge * 0.5, 0, 1)


w3_sword("evade_redline_blade", "Evade Redline Blade",
         "A gloss black blade with red edges and a red core, streaks of light racing up it to the tip. Comes on your "
         "pickaxe, axe, shovel, hoe, mace and spear too.",
         evs_blade_style, ["#3a3a42", "#1a1a1f", "#09090b"], ["#9c1420", "#4e0e16", "#1a0709"], "#ff5b69", frametime=1.5)


# ======================================== effects: a red streak behind you, the cloak's red lightning, rings of red light

w3_trail("evade_redline_trail", "Evade Redline Trail",
         "A streak of red light races out behind you, white-hot at your feet and burning down to deep red, like the "
         "motion lines on the Evade mark.",
         dict(SOFT, pattern="comet", colors=["#FFE2E0", "#FF5B69", "#E11D2E", "#9C1420"], rate=16, life=0.9, size=0.75),
         "t_comet")
w3_kill("evade_redline_strike", "Evade Redline Strike",
        "The Redline Cloak's red lightning strikes twice where they fell, scattering red sparks.",
        dict(KF, type="lightning", colors=["#FFE2E0", "#FF5B69", "#E11D2E"], count=34, size=0.6, life=0.7), "k_lightning")
w3_win("evade_redline_rise", "Evade Redline Rise",
       "Rings of red light climb from your feet into the sky one after another, white-hot at the top.",
       dict(WF, type="rings", colors=["#FFE2E0", "#FF5B69", "#E11D2E", "#9C1420"], count=44, life=1.6, gravity=-0.2), "w_rings")
