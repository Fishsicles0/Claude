# ---------------------------------------------------------------------------------------------- wave 3: hats and masks
# Special (animated) head items: 16 frames at 8 texels per unit, painted in flat bands with an outline at every cube
# edge (the house pixel-art style), the bright parts in emissive.

W3_HEAD_ANIM = {"frames": 16, "frametime": 1.5, "interpolate": False, "scale": 8}


def w3_box(cols, line=None, face_light=True):
    """A plain shaded box face: cols (light .. dark) by face (top lightest, bottom darkest, sides by height), a
    1-texel outline in `line` round the face."""
    def p(face, cv):
        cv.hand = True
        t = cv.yy()
        k = {"top": 0.0, "bottom": 0.95}.get(face, 0.25 + t * 0.5) if face_light else 0.3 + t * 0.4
        cv.arr[:] = bands(np.clip(k * np.ones_like(t), 0, 0.999), cols, 0.3)
        cv.arr[..., 3] = 1
        if line:
            y, x = cv.grid()
            e = (y == 0) | (x == 0) | (y == cv.h - 1) | (x == cv.w - 1)
            cv.arr[e, :3] = hexc(line)[:3]
    return p


def w3_anim_box(fn, line=None):
    """A face painted by fn(cv, face, ph) -> glow (0..1 field) after it fills cv.arr; outline in `line`."""
    def p(face, cv):
        cv.hand = True
        cv.arr[..., 3] = 1
        g = fn(cv, face, cv.phase)
        if line:
            y, x = cv.grid()
            e = (y == 0) | (x == 0) | (y == cv.h - 1) | (x == cv.w - 1)
            cv.arr[e, :3] = hexc(line)[:3]
            if g is not None:
                g = np.where(e, 0, g)
        if g is not None:
            em_rgb(cv, cv.arr, np.clip(g, 0, 1).astype(np.float32))
    return p


def w3_head_item(id, name, slot, desc, bones, view=None, frametime=1.5, frames=16):
    item(id, name, slot, "SPECIAL", 0, desc, bones, view=view or HEAD_VIEW,
         animation=dict(W3_HEAD_ANIM, frametime=frametime, frames=frames))


# ---- Solar System: a little boiling sun floats over your head and three planets orbit it at their own speeds

def sun_face(cv, face, ph):
    n = np.roll(pnoise(cv.h, cv.w, 2, 601 + hash(face) % 7, 3), int(round(ph * cv.w)), 1)
    cv.arr[:] = bands(np.clip(n * 1.2 - 0.05, 0, 0.999), ["#ff6a12", "#ffa82a", "#ffd84a", "#fff4b0"], 0.3)
    return np.full((cv.h, cv.w), 1.0)


def planet(cols, band=None):
    def fn(cv, face, ph):
        t = cv.yy()
        y, x = cv.grid()
        cv.arr[:] = bands(np.clip(0.2 + t * 0.6, 0, 0.999), cols, 0.3)
        if band:
            put(cv, np.abs(t - 0.5) < 0.12, band)
        return None
    return fn


def solar_system():
    sun = Bone("sun", "head", (0, -13, 0), cubes=[Cube((-2, -15, -2), (4, 4, 4), w3_anim_box(sun_face, "#d0380a"))],
               anim={"type": "bob", "amp": 0.4, "speed": 0.6}, emissive=True)
    out = [sun]
    for k, (R, sz, cols, band, speed) in enumerate([
            (5, 2, ["#c8c0b8", "#8a8078", "#5a524c"], None, 120),
            (7.5, 3, ["#7ac8ff", "#2a7ad8", "#14408a"], "#4ad86a", 70),
            (10, 3, ["#ffd8a0", "#e0a060", "#a06a30"], "#fff0d0", 45)]):
        h = sz / 2
        out.append(Bone(f"planet{k}", "head", (0, -13, 0), (0, k * 120, 0),
                        [Cube((R - h, -13 - h, -h), (sz, sz, sz), w3_anim_box(planet(cols, band), "#1a1a2a"))],
                        anim={"type": "spin", "speed": speed}, parent="sun"))
    return out


w3_head_item("solar_system_hat", "Solar System", "HAT",
             "A little boiling sun floats over your head while three tiny planets orbit it, each at its own speed.",
             solar_system(), view=dict(HEAD_VIEW, pitch=24))


# ---- Flame Crown: a gold crown whose points are tongues of fire, flickering and licking upward

def flame_fn(seed):
    def fn(cv, face, ph):
        y, x = cv.grid()
        t, u = cv.yy(), cv.xx()
        n = np.roll(pnoise(cv.h, cv.w, 3, seed, 3, aspect=1.6), -int(round(ph * cv.h)), 0)
        edge = 0.5 - np.abs(u - 0.5)
        shape = (n * 0.55 + edge * 1.2 + t * 0.9) > 0.95
        heat = np.clip(t * 0.8 + edge * 0.6 + (n - 0.5) * 0.4, 0, 0.999)
        cv.arr[:] = bands(heat, ["#d0380a", "#ff6a12", "#ffa82a", "#ffd84a", "#fff4b0"], 0.3)
        cv.arr[..., 3] = shape
        if face in ("top", "bottom"):
            cv.arr[..., 3] = 0
        return shape * (0.5 + heat * 0.5)
    return fn


def flame_crown():
    gold = w3_box(["#fff0a8", "#e8b83a", "#b8801a", "#7a4e10"], "#4a2e08")
    band = [Cube((-4.5, -9.5, -4.5), (9, 2, 1), gold), Cube((-4.5, -9.5, 3.5), (9, 2, 1), gold),
            Cube((-4.5, -9.5, -3.5), (1, 2, 7), gold), Cube((3.5, -9.5, -3.5), (1, 2, 7), gold)]
    gems = [Cube((-0.5, -9, -4.7), (1, 1, 0), w3_anim_box(lambda cv, f, ph: (cv.arr.__setitem__(slice(None), hexc("#ff2a4a")),
                                                                            np.full((cv.h, cv.w), 0.5 + 0.5 * math.cos(ph * math.tau)))[1]))]
    flames = []
    for k, (x0, z0) in enumerate([(-4.5, -4.6), (-0.5, -4.6), (3.0, -4.6), (-4.5, 3.6), (-0.5, 3.6), (3.0, 3.6)]):
        flames.append(Cube((x0, -13.5, z0), (1.5, 4, 1), w3_anim_box(flame_fn(610 + k))))
    for k, (x0, z0) in enumerate([(-4.6, -1.5), (3.6, -1.5)]):
        flames.append(Cube((x0, -13.5, z0), (1, 4, 3), w3_anim_box(flame_fn(620 + k))))
    return [Bone("crown", "head", cubes=band + gems), Bone("flames", "head", cubes=flames, emissive=True)]


w3_head_item("flame_crown", "Flame Crown", "HAT",
             "A gold crown whose points are tongues of living fire, flickering and licking upward.",
             flame_crown(), frametime=1.2)


# ---- Starry Wizard Hat: a tall midnight-blue hat sprinkled with twinkling stars, a crescent moon, a floppy tip

def wizard_fn(cv, face, ph):
    t = cv.yy()
    cv.arr[:] = bands(np.clip(0.3 + t * 0.4 + (face == "bottom") * 0.3, 0, 0.999), ["#3a3aa8", "#24247a", "#16164e", "#0c0c2e"], 0.3)
    h = hash_noise(cv.h, cv.w, 631 + len(face))
    tw = np.sin(h * 80 + ph * math.tau * 2) > 0.2
    star = (h > 0.965) & tw
    cv.arr[star, :3] = hexc("#fff4b0")[:3]
    cv.arr[(h > 0.95) & (h <= 0.965) & tw, :3] = hexc("#8ab4ff")[:3]
    return star * 1.0


def wizard_hat():
    f = w3_anim_box(wizard_fn, "#08081e")
    band = w3_box(["#ffe27a", "#e8b83a", "#a87a1a"], "#4a2e08")
    brim = [Cube((-6.5, -8.5, -6.5), (13, 1, 13), f)]
    body = [Cube((-4.5, -11.5, -4.5), (9, 3, 9), f), Cube((-3.5, -14.5, -3.5), (7, 3, 7), f),
            Cube((-4.6, -10, -4.6), (9.2, 1, 9.2), band)]
    def moon_fn(cv, fc, ph):
        y, x = cv.grid()
        cx, cy, R = (cv.w - 1) / 2, (cv.h - 1) / 2, cv.w / 2
        disc = (x - cx) ** 2 + (y - cy) ** 2 <= R * R
        bite = (x - cx - R * 0.55) ** 2 + (y - cy + R * 0.25) ** 2 <= (R * 0.78) ** 2
        moon = disc & ~bite if fc in ("north", "south") else np.ones((cv.h, cv.w), bool)
        glow = 0.65 + 0.35 * math.cos(ph * math.tau)
        cv.arr[:] = mix(hexc("#e8c860"), hexc("#fffbe0"), glow)
        if fc not in ("north", "south"):        # the rim: shaded gold, darker one side
            cv.arr[:] = bands(np.clip(0.2 + cv.xx() * 0.6 + cv.yy() * 0.2, 0, 0.999), ["#fff4b0", "#e8c860", "#b8902a"], 0.3)
        cv.arr[..., 3] = moon
        return moon * glow
    moon = Cube((1.5, -13.5, -4.1), (2, 2, 1), w3_anim_box(moon_fn))
    tip = [Cube((-2.5, -17.5, -2.5), (5, 3, 5), f), Cube((-1.5, -20, -1), (3, 2.5, 3), f), Cube((-1, -21.5, 0.5), (2, 1.5, 2), f),
           Cube((-0.5, -22.5, 2), (1, 1, 2), f)]
    return [Bone("wizard", "head", cubes=brim + body + [moon]),
            Bone("wizard_tip", "head", (0, -14.5, 0), cubes=tip, anim={"type": "dangle", "amp": -0.6}, parent="wizard")]


w3_head_item("starry_wizard_hat", "Starry Wizard Hat", "HAT",
             "A tall midnight-blue wizard hat sprinkled with twinkling stars, a glowing moon and a floppy tip that bounces.",
             wizard_hat(), view=dict(HEAD_VIEW, pitch=12))


# ---- Floating Crystal: a faceted crystal hovers over your head, turning slowly, its core pulsing with light

def crystal_fn(hi, mid, lo, core):
    def fn(cv, face, ph):
        t, u = cv.yy(), cv.xx()
        facet = (u + t * 0.5) % 1.0 < 0.5
        cv.arr[:] = bands(np.clip(0.2 + t * 0.6 + facet * 0.15, 0, 0.999), [hi, mid, lo], 0.3)
        pulse = 0.5 + 0.5 * math.cos(ph * math.tau)
        glint = np.abs(((u - t) - ((ph * 2) % 1.0) * 2 + 0.5)) < 0.08
        cv.arr[glint, :3] = hexc("#ffffff")[:3]
        return 0.35 + 0.5 * pulse + glint * 0.5
    return fn


def floating_crystal(hi, mid, lo, core):
    p = w3_anim_box(crystal_fn(hi, mid, lo, core), None)
    cubes = [Cube((-1, -18, -1), (2, 1, 2), p), Cube((-1.5, -17, -1.5), (3, 2, 3), p), Cube((-2, -15, -2), (4, 2, 4), p),
             Cube((-1.5, -13, -1.5), (3, 2, 3), p), Cube((-1, -11, -1), (2, 1, 2), p), Cube((-0.5, -10, -0.5), (1, 1, 1), p)]
    return [Bone("crystal", "head", (0, -14, 0), (0, 45, 0), cubes, anim={"type": "spin", "speed": 40}, emissive=True)]


w3_head_item("floating_crystal", "Floating Crystal", "HAT",
             "A faceted violet crystal hovers over your head, turning slowly, its core pulsing with light.",
             floating_crystal("#f0d8ff", "#b07aff", "#5a2aa8", "#ffffff"), view=dict(HEAD_VIEW, pitch=10))


# ---- Bright Idea: a light bulb floats over your head and flickers into life, again and again

def bulb_fn(cv, face, ph):
    f = int(round(ph * 16)) % 16
    on = f not in (0, 1, 3, 6)
    cv.arr[:] = bands(np.clip(cv.yy() * 0.6 + 0.2, 0, 0.999), ["#fffbe0", "#ffe27a", "#f0b83a"] if on else ["#c8c4b0", "#a09c88", "#787460"], 0.3)
    y, x = cv.grid()
    fil = (np.abs(cv.xx() - 0.5) < 0.12) & (cv.yy() > 0.4) & (face in ("north", "south", "east", "west"))
    cv.arr[fil, :3] = hexc("#ffffff" if on else "#6a5a3a")[:3]
    return np.full((cv.h, cv.w), 0.9 if on else 0.0)


def bright_idea():
    glass = w3_anim_box(bulb_fn)
    metal = w3_box(["#e8eef8", "#a8b0c0", "#606878"], "#2a2e38")
    cubes = [Cube((-2, -16, -2), (4, 4, 4), glass), Cube((-1.5, -17, -1.5), (3, 1, 3), glass),
             Cube((-1, -12, -1), (2, 1, 2), glass), Cube((-1.25, -11, -1.25), (2.5, 1.5, 2.5), metal)]
    return [Bone("bulb", "head", (0, -13, 0), (0, 0, 12), cubes, anim={"type": "bob", "amp": 0.6, "speed": 0.7})]


w3_head_item("bright_idea", "Bright Idea", "HAT",
             "A light bulb floats over your head and flickers into life, again and again. You've had a thought.",
             bright_idea(), view=dict(HEAD_VIEW, pitch=10))


# ---- Propeller Cap: a beanie in rainbow panels whose colours roll round, a propeller spinning on top

def prop_cap_fn(cv, face, ph):
    u = cv.xx()
    k = {"north": 0, "east": 1, "south": 2, "west": 3}.get(face, 0)
    idx = (np.floor(u * 2) + k * 2 + int(ph * 8)) % 8
    cv.arr[:] = palette(idx.astype(int), ["#ff3a4a", "#ff8a2a", "#ffd83a", "#4ad86a", "#3aa8ff", "#7a5aff", "#c05aff", "#ff5aa0"])
    if face == "top":
        y, x = cv.grid()
        a = (np.arctan2(y - cv.h / 2, x - cv.w / 2) / math.tau * 8 + ph * 8) % 8
        cv.arr[:] = palette(a.astype(int), ["#ff3a4a", "#ff8a2a", "#ffd83a", "#4ad86a", "#3aa8ff", "#7a5aff", "#c05aff", "#ff5aa0"])
    cv.arr[..., :3] *= (1 - cv.yy() * 0.25)[..., None]
    return np.full((cv.h, cv.w), 0.15)


def propeller_cap():
    cap = w3_anim_box(prop_cap_fn, "#1a1a2a")
    blade = w3_box(["#fff0b0", "#ffd23a", "#c89a1a"], "#5a4008")
    hub = w3_box(["#ff8aa0", "#ff3a5a", "#a01a2a"], "#4a0810")
    return [Bone("cap", "head", cubes=[Cube((-4, -10, -4), (8, 2, 8), cap, inflate=0.5), Cube((-3, -11, -3), (6, 1, 6), cap, inflate=0.5)]),
            Bone("prop", "head", (0, -13, 0), cubes=[Cube((-0.5, -13, -0.5), (1, 2, 1), hub), Cube((-5, -13.5, -0.75), (10, 0.5, 1.5), blade)],
                 anim={"type": "spin", "speed": 900})]


w3_head_item("propeller_cap", "Propeller Cap", "HAT",
             "A rainbow beanie whose colours roll round and round, with a propeller whirring on top.",
             propeller_cap())


# ---- Frost Crown: a crown of jagged ice; glints run up the spikes and frost glitters on the band

def ice_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.15 + t * 0.6 + (u > 0.5) * 0.15, 0, 0.999), ["#ffffff", "#c8f0ff", "#7ac8f0", "#3a8ad0"], 0.3)
    glint = np.abs(t - (1 - (ph * 2) % 1.0)) < 0.1
    cv.arr[glint, :3] = hexc("#ffffff")[:3]
    h = hash_noise(cv.h, cv.w, 641)
    sp = (h > 0.95) & (np.sin(h * 60 + ph * math.tau * 2) > 0.5)
    cv.arr[sp, :3] = hexc("#ffffff")[:3]
    return 0.15 + glint * 0.8 + sp * 0.8


def frost_crown():
    ice = w3_anim_box(ice_fn, "#1a4a8a")
    band = [Cube((-4.5, -9.5, -4.5), (9, 1.5, 1), ice), Cube((-4.5, -9.5, 3.5), (9, 1.5, 1), ice),
            Cube((-4.5, -9.5, -3.5), (1, 1.5, 7), ice), Cube((3.5, -9.5, -3.5), (1, 1.5, 7), ice)]
    spikes = []
    for x0, z0, h in [(-4.5, -4.5, 3), (-2, -4.5, 2), (-0.5, -4.5, 5), (1.5, -4.5, 2), (3.5, -4.5, 3),
                      (-4.5, 3.5, 2), (-0.5, 3.5, 4), (3.5, 3.5, 2), (-4.5, -1, 3), (3.5, -1, 3)]:
        spikes.append(Cube((x0, -9.5 - h, z0), (1, h, 1), ice))
    return [Bone("frost", "head", cubes=band + spikes)]


w3_head_item("frost_crown", "Frost Crown", "HAT",
             "A crown of jagged blue ice: glints run up its spikes and frost glitters all over the band.",
             frost_crown())


# ---- RGB Headset: a gaming headset with cat ears; a rainbow light runs round the ear cups and the ears

def rgb_fn(cv, face, ph):
    y, x = cv.grid()
    u, t = cv.xx(), cv.yy()
    h = (u * 0.5 + t * 0.5 + ph) % 1.0
    cv.arr[..., :3] = hsv_rgb(np.floor(h * 12) / 12, 0.8, 1.0)
    return np.full((cv.h, cv.w), 0.85)


def rgb_headset():
    shell = w3_box(["#4a4a58", "#2a2a34", "#16161c"], "#08080c")
    rgb = w3_anim_box(rgb_fn)
    band = [Cube((-4.5, -9, -1), (9, 1, 2), shell, inflate=0.2)]
    cups = [Cube((-5.5, -6, -2), (1.5, 4, 4), shell), Cube((4, -6, -2), (1.5, 4, 4), shell)]
    lights = [Cube((-5.8, -5.5, -1.5), (0, 3, 3), rgb), Cube((5.8, -5.5, -1.5), (0, 3, 3), rgb)]
    ears = [Cube((-4, -11, -0.5), (2, 2, 1), shell), Cube((2, -11, -0.5), (2, 2, 1), shell),
            Cube((-3.5, -12, -0.5), (1, 1, 1), shell), Cube((2.5, -12, -0.5), (1, 1, 1), shell),
            Cube((-3.6, -10.8, -0.7), (1.2, 1.6, 0), rgb), Cube((2.4, -10.8, -0.7), (1.2, 1.6, 0), rgb)]
    mic = [Cube((4.5, -3, -5), (1, 1, 3.5), shell), Cube((4.4, -3.1, -5.5), (1.2, 1.2, 1), rgb)]
    return [Bone("headset", "head", cubes=band + cups + ears + mic), Bone("lights", "head", cubes=lights, emissive=True)]


w3_head_item("rgb_cat_headset", "RGB Cat Headset", "HAT",
             "A gaming headset with cat ears and a mic, a rainbow of light running round the cups and the ears.",
             rgb_headset())


# ---- Glowshroom Cap: a big toadstool cap whose spots glow and pulse like a cave's mushrooms at night

def shroom_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.2 + t * 0.5 + (face == "bottom") * 0.4, 0, 0.999), ["#4ad8d0", "#1a8a9a", "#0e4a6a", "#0a2a40"], 0.3)
    y, x = cv.grid()
    s = cv.s
    spots = ((((x // (s * 1.5)) + (y // (s * 1.5))) % 2) == 0) & (((x % (s * 1.5)) - s * 0.75) ** 2 + ((y % (s * 1.5)) - s * 0.75) ** 2 < (s * 0.45) ** 2)
    if face == "bottom":
        gill = (x % 3) == 0
        cv.arr[gill, :3] = hexc("#0a2a40")[:3]
        spots &= False
    cell = (x // (s * 1.5)) * 7 + (y // (s * 1.5)) * 13
    pulse = 0.5 + 0.5 * np.cos(ph * math.tau * 2 + cell * 2.1)
    lo, hi = hexc("#5ab8c8"), hexc("#f0fffc")
    col = mix(lo[None, None, :], hi[None, None, :], pulse[..., None])
    cv.arr[spots, :3] = col[spots, :3]
    # a soft halo of light round each spot, breathing with it
    halo = ~spots & nshift(spots, 1, 0) | ~spots & nshift(spots, -1, 0) | ~spots & nshift(spots, 0, 1) | ~spots & nshift(spots, 0, -1)
    cv.arr[halo, :3] = mix(cv.arr[halo], hexc("#7af0e8")[None, :], (0.25 + 0.5 * pulse[halo])[:, None])[:, :3]
    return spots * (0.4 + 0.6 * pulse) + halo * 0.35 * pulse


def glowshroom():
    cap = w3_anim_box(shroom_fn, "#062030")
    return [Bone("shroom", "head", cubes=[Cube((-6, -10, -6), (12, 2, 12), cap), Cube((-5, -12, -5), (10, 2, 10), cap),
                                          Cube((-3.5, -13, -3.5), (7, 1, 7), cap), Cube((-2, -14, -2), (4, 1, 4), cap)])]


w3_head_item("glowshroom_cap", "Glowshroom Cap", "HAT",
             "A big teal toadstool cap whose spots glow and pulse softly, like mushrooms deep in a cave.",
             glowshroom())


# ---- Spirit Headband: a red headband with glowing runes that light in turn, its long tails streaming behind you

def headband_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    weave = (((x // 2) + (y // 2)) % 2) * 0.08
    k = {"north": 0, "east": 1, "south": 2, "west": 3}.get(face, -1)
    pos0 = ((k if k >= 0 else 0) + u) / 4
    sheen = np.exp(-((((pos0 - ph * 2) + 0.5) % 1 - 0.5) ** 2) / 0.006) * 0.35
    cv.arr[:] = bands(np.clip(0.2 + t * 0.6 + weave - sheen, 0, 0.999), ["#ff8a7a", "#ff5a5a", "#d02a2a", "#8a1414"], 0.3)
    if k >= 0:
        y, x = cv.grid()
        pos = (k + u) / 4
        lit = np.exp(-(((pos - ph) + 0.5) % 1 - 0.5) ** 2 / 0.004)
        rune = (np.abs(u * 8 % 1 - 0.5) < 0.22) & (np.abs(t - 0.5) < 0.34)
        col = mix(hexc("#8a5a10")[None, None, :], hexc("#fff8d0")[None, None, :], np.clip(lit * 1.3, 0, 1)[..., None])
        cv.arr[rune, :3] = col[rune, :3]
        return rune * (0.2 + 0.8 * lit)
    return None


def spirit_headband():
    band = w3_anim_box(headband_fn, "#4a0808")
    cloth = w3_box(["#ff5a5a", "#d02a2a", "#8a1414"], "#4a0808")
    tails = Bone("tails", "head", (0, -6.5, 4.6), cubes=[Cube((-1.5, -6.5, 4.6), (1, 1, 5), cloth), Cube((0.5, -6.2, 4.6), (1, 1, 6), cloth)],
                 rotation=(-25, 0, 0), anim={"type": "dangle", "amp": 0.9})
    return [Bone("headband", "head", cubes=[Cube((-4, -7, -4), (8, 1.5, 8), band, inflate=0.35)]), tails]


w3_head_item("spirit_headband", "Spirit Headband", "HAT",
             "A red headband whose golden runes light up one after another, its long tails streaming behind you.",
             spirit_headband())


# ---- Neon Top Hat: a black top hat with a band of chasing marquee lights

def neon_band_fn(cv, face, ph):
    u = cv.xx()
    k = {"north": 0, "east": 1, "south": 2, "west": 3}.get(face, 0)
    cv.arr[:] = hexc("#14141c")
    y, x = cv.grid()
    bulb = ((x % 6) >= 2) & ((x % 6) < 5) & (np.abs(cv.yy() - 0.5) < 0.3)
    idx = ((x // 6) + k * 3 + int(ph * 12)) % 3
    on = bulb & (idx == 0)
    cv.arr[bulb, :3] = hexc("#5a2a5a")[:3]
    cv.arr[on, :3] = hexc("#ff4ad8")[:3]
    return on * 1.0


def neon_felt_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    nap = hash_noise(cv.h, cv.w, 671 + len(face)) * 0.12
    sheen = np.exp(-((u - 0.3) ** 2) / 0.02) * 0.25 if face in ("north", "south", "east", "west") else 0
    k = {"top": 0.15, "bottom": 0.9}.get(face, 0.25 + t * 0.5)
    cv.arr[:] = bands(np.clip(k - sheen + nap, 0, 0.999), ["#4a4a5c", "#2c2c38", "#1a1a24", "#0c0c12"], 0.3)
    y, x = cv.grid()
    edge = (y == 0) | (x == 0) | (y == cv.h - 1) | (x == cv.w - 1)
    glow = 0.5 + 0.5 * math.cos(ph * math.tau * 2)
    cv.arr[edge, :3] = mix(hexc("#5a1a5a"), hexc("#ff6ae0"), glow)[:3]
    return edge * (0.3 + 0.7 * glow)


def neon_top_hat():
    felt = w3_anim_box(neon_felt_fn)
    band = w3_anim_box(neon_band_fn, "#050508")
    return [Bone("tophat", "head", (0, -8, 0), (0, 0, -6), cubes=[
        Cube((-5, -9, -5), (10, 1, 10), felt), Cube((-3.5, -16, -3.5), (7, 7, 7), felt),
        Cube((-3.5, -11, -3.5), (7, 1.5, 7), band, inflate=0.15)])]


w3_head_item("neon_top_hat", "Neon Top Hat", "HAT",
             "A black top hat ringed with marquee lights that chase round and round in hot pink.",
             neon_top_hat())


# ======================================== masks

# ---- LED Face: a black LED panel over your face that pulls expressions: blinks, grins, heart eyes, a wink

LED_FACES = [
    # 16 x 8 pixel faces (eyes and mouth); one per pair of frames
    ["................", "..11........11..", "..11........11..", "................", "................", "...1........1...", "....11111111....", "................"],
    ["................", "................", ".1111......1111.", "................", "................", "...1........1...", "....11111111....", "................"],
    ["................", ".1.1......1.1...", ".111......111...", "..1........1....", "................", "....11111111....", "...1........1...", "................"],
    ["................", "..11........1...", "..11.......1.1..", "................", "................", "....1......1....", ".....111111.....", "................"],
]


def led_fn(cv, face, ph):
    cv.arr[:] = hexc("#0a0a10")
    if face != "north":
        cv.arr[:] = hexc("#1a1a24")
        return None
    f = int(round(ph * 16)) % 16
    pat = LED_FACES[[0, 0, 0, 1, 0, 0, 2, 2, 2, 2, 0, 0, 3, 3, 0, 1][f]]
    y, x = cv.grid()
    gx = (x * 16 // cv.w).astype(int)
    gy = (y * 8 // cv.h).astype(int)
    bm = np.array([[c == "1" for c in row] for row in pat])
    on = bm[np.clip(gy, 0, 7), np.clip(gx, 0, 15)]
    cell = ((x * 16 % cv.w) / cv.w * 16 > 0.15) & ((y * 8 % cv.h) / cv.h * 8 > 0.15)
    col = "#ff4a8a" if f in (6, 7, 8, 9) else "#3af0ff"
    roll = np.abs(((y / cv.h - ph * 2) % 1) - 0.5) < 0.12
    cv.arr[on & cell, :3] = hexc(col)[:3]
    cv.arr[~on & cell, :3] = hexc("#14141e")[:3]
    cv.arr[~on & cell & roll, :3] = hexc("#24425a")[:3]
    cv.arr[on & cell & roll, :3] = hexc("#ffffff")[:3]
    return (on & cell) * 1.0 + (~on & cell & roll) * 0.3


def strap_fn(cv, face, ph):
    """Black webbing: a twill weave, a stitched seam along each edge and (behind) a buckle."""
    y, x = cv.grid()
    cv.arr[:] = hexc("#24242e")
    cv.arr[((x + y) % 4) < 2, :3] = hexc("#2e2e3a")[:3]
    cv.arr[((x % 4) == 0) & ((y == 1) | (y == cv.h - 2)), :3] = hexc("#6a6a7c")[:3]
    if face == "south":
        buckle = (np.abs(cv.xx() - 0.5) < 0.08)
        cv.arr[buckle, :3] = hexc("#a8acb8")[:3]
    return None


def led_mask():
    p = w3_anim_box(led_fn, "#2a2a34")
    strap = w3_anim_box(strap_fn, "#050508")
    return [Bone("led", "head", cubes=[Cube((-4, -7, -4.8), (8, 4, 0.8), p), Cube((-4.3, -6, -4.3), (8.6, 1, 8.6), strap, inflate=0.1)])]


w3_head_item("led_face_mask", "LED Face Mask", "MASK",
             "A black LED panel over your face that pulls expressions: a grin, a blink, heart eyes and a cheeky wink.",
             led_mask(), view=dict(HEAD_VIEW, yaw=18))


# ---- Marquee Shades: LED shutter shades with a message scrolling across them: GG, a heart, a star

MARQ = {"G": ["0110", "1000", "1011", "1001", "0110"], "!": ["1", "1", "1", "0", "1"], " ": ["0", "0", "0", "0", "0"],
        "H": ["01010", "11111", "11111", "01110", "00100"], "S": ["00100", "01110", "11111", "01110", "00100"]}


def marquee_fn(cv, face, ph):
    cv.arr[:] = hexc("#0a0a10")
    if face != "north":
        y, x = cv.grid()
        cv.arr[:] = hexc("#2a1a2e")
        cv.arr[((x + y) % 3) == 0, :3] = hexc("#3a2440")[:3]
        rim = (y <= 1) | (y >= cv.h - 2) | (x <= 1) | (x >= cv.w - 2)
        cv.arr[rim, :3] = hexc("#ff3a8a")[:3]
        if face == "south":
            bridge = np.abs(cv.xx() - 0.5) < 0.04
            cv.arr[bridge, :3] = hexc("#ff3a8a")[:3]
        return None
    text = "GG H S GG! "
    cols = []
    for ch in text:
        g = MARQ[ch]
        for c in range(len(g[0])):
            cols.append([row[c] == "1" for row in g])
        cols.append([False] * 5)
    cols = np.array(cols).T                                    # 5 x N
    N = cols.shape[1]
    y, x = cv.grid()
    gx = (x * 24 // cv.w).astype(int)
    gy = (y * 5 // cv.h).astype(int)
    off = int(round(ph * N))
    on = cols[np.clip(gy, 0, 4), (gx + off) % N]
    cv.arr[on, :3] = hexc("#ffd23a")[:3]
    cv.arr[~on & (((x + y) % 2) == 0), :3] = hexc("#1a1a24")[:3]
    return on * 1.0


def marquee_shades():
    lens = w3_anim_box(marquee_fn, "#ff3a8a")
    frame = w3_box(["#ff8ac0", "#ff3a8a", "#a01a5a"], "#4a0828")
    # whole-number sizes (box UV): the lens a plate 1 deep in front of the eyes, the temples 1 x 1 along each side
    return [Bone("shades", "head", cubes=[Cube((-4.5, -6.5, -5.2), (9, 3, 1), lens), Cube((-4.6, -5.5, -4.4), (1, 1, 8), frame),
                                          Cube((3.6, -5.5, -4.4), (1, 1, 8), frame)])]


w3_head_item("marquee_shades", "Marquee Shades", "MASK",
             "Pink LED shades with a message scrolling across the lenses: GG, a heart, a star.",
             marquee_shades(), view=dict(HEAD_VIEW, yaw=18), frametime=2, frames=32)


# ---- Oni Mask: a red demon mask with gold horns and fangs, its eyes burning brighter and dimmer

def oni_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.2 + t * 0.5, 0, 0.999), ["#ff5a4a", "#d0281e", "#8a1410", "#4a0a08"], 0.3)
    if face != "north":
        return None
    y, x = cv.grid()
    eye = ((np.abs(u - 0.28) < 0.12) | (np.abs(u - 0.72) < 0.12)) & (np.abs(t - 0.3) < 0.08)
    brow = ((np.abs(u - 0.28) < 0.16) | (np.abs(u - 0.72) < 0.16)) & (np.abs(t - 0.18) < 0.05)
    mouth = (np.abs(u - 0.5) < 0.3) & (np.abs(t - 0.75) < 0.07)
    fang = ((np.abs(u - 0.3) < 0.05) | (np.abs(u - 0.7) < 0.05)) & (t > 0.68) & (t < 0.88)
    cv.arr[brow, :3] = hexc("#1a0404")[:3]
    cv.arr[mouth, :3] = hexc("#1a0404")[:3]
    cv.arr[fang, :3] = hexc("#fff4e0")[:3]
    burn = 0.5 + 0.5 * math.cos(ph * math.tau * 2)
    cv.arr[eye, :3] = mix(hexc("#b8200a"), hexc("#fff4b0"), burn)[:3]
    ring = ~eye & ~brow & (nshift(eye, 1, 0) | nshift(eye, -1, 0) | nshift(eye, 0, 1) | nshift(eye, 0, -1))
    cv.arr[ring, :3] = mix(cv.arr[ring], hexc("#ff8a1a")[None, :], 0.15 + 0.6 * burn)[:, :3]
    return eye * (0.35 + 0.65 * burn) + ring * 0.4 * burn


def oni_mask():
    face = w3_anim_box(oni_fn, "#2a0404")
    gold = w3_box(["#fff0a8", "#e8b83a", "#b8801a"], "#4a2e08")
    return [Bone("oni", "head", cubes=[Cube((-4, -8, -4.8), (8, 7, 0.8), face), Cube((-3.5, -10, -4.6), (1, 2, 1), gold),
                                       Cube((2.5, -10, -4.6), (1, 2, 1), gold), Cube((-3, -11, -4.6), (1, 1, 1), gold),
                                       Cube((2, -11, -4.6), (1, 1, 1), gold)])]


w3_head_item("oni_mask", "Oni Mask", "MASK",
             "A red demon mask with gold horns and fangs, its eyes burning brighter and dimmer like coals.",
             oni_mask(), view=dict(HEAD_VIEW, yaw=18))


# ---- Jack-o'-Lantern: a carved pumpkin head, candlelight flickering behind its grin

def jack_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    f = int(round(ph * 16))
    flick = [0.55, 0.8, 1.0, 0.7, 0.9, 0.45, 0.85, 1.0, 0.6, 0.95, 0.75, 0.5, 0.9, 1.0, 0.65, 0.8][f % 16]
    rib = np.abs(((u * 4) % 1) - 0.5) > 0.42
    lit = (flick - 0.75) * 0.22 * np.exp(-((t - 0.55) ** 2) / 0.08)       # candlelight through the rind, middle out
    cv.arr[:] = bands(np.clip(0.15 + t * 0.55 + rib * 0.2 + (face == "top") * -0.1 - lit, 0, 0.999), ["#ffc86a", "#ffb04a", "#ff8a1a", "#d0600a", "#8a3a08"], 0.3)
    if face != "north":
        return None
    eyes = pmask(cv, lambda d: [d.polygon([(cv.w * a, cv.h * 0.42), (cv.w * (a + 0.12), cv.h * 0.2), (cv.w * (a + 0.24), cv.h * 0.42)], fill=255)
                                for a in (0.12, 0.64)])
    nose = pmask(cv, lambda d: d.polygon([(cv.w * 0.45, cv.h * 0.56), (cv.w * 0.5, cv.h * 0.46), (cv.w * 0.55, cv.h * 0.56)], fill=255))
    mouth = pmask(cv, lambda d: d.polygon([(cv.w * 0.15, cv.h * 0.64), (cv.w * 0.3, cv.h * 0.72), (cv.w * 0.38, cv.h * 0.66),
                                           (cv.w * 0.5, cv.h * 0.74), (cv.w * 0.62, cv.h * 0.66), (cv.w * 0.7, cv.h * 0.72),
                                           (cv.w * 0.85, cv.h * 0.64), (cv.w * 0.7, cv.h * 0.88), (cv.w * 0.3, cv.h * 0.88)], fill=255))
    cut = eyes | nose | mouth
    cv.arr[cut, :3] = mix(hexc("#ff7a0a"), hexc("#fffbe0"), flick)[:3]
    # candlelight on the rind round the cuts, brighter as the flame flares
    rim = ~cut & (nshift(cut, 1, 0) | nshift(cut, -1, 0) | nshift(cut, 0, 1) | nshift(cut, 0, -1)
                  | nshift(cut, 2, 0) | nshift(cut, -2, 0) | nshift(cut, 0, 2) | nshift(cut, 0, -2))
    cv.arr[rim, :3] = mix(cv.arr[rim], hexc("#ffc23a")[None, :], 0.2 + 0.45 * flick)[:, :3]
    return cut * flick + rim * 0.3 * flick


def jack_lantern():
    pump = w3_anim_box(jack_fn, "#4a1e04")
    stem = w3_box(["#7aa83a", "#4a7a1a", "#2a4a0e"], "#14240a")
    return [Bone("jack", "head", cubes=[Cube((-4, -8, -4), (8, 8, 8), pump, inflate=0.6), Cube((-1, -10, -1), (2, 2, 2), stem)])]


w3_head_item("jack_o_lantern", "Jack-o'-Lantern", "MASK",
             "A carved pumpkin head with a wicked grin, the candle inside flickering through every cut.",
             jack_lantern(), view=dict(HEAD_VIEW, yaw=18))


# ---- Scanner Visor: a wraparound black visor with a red light that sweeps side to side

def scanner_fn(cv, face, ph):
    cv.arr[:] = bands(np.clip(cv.yy() * 0.6 + 0.2, 0, 0.999), ["#3a3a48", "#1a1a24", "#0a0a10"], 0.3)
    y, x = cv.grid()
    if face in ("top", "bottom"):
        fin = (x % 3) == 0
        cv.arr[fin, :3] = hexc("#4a4a5c")[:3]
        seam = (x % max(4, cv.w // 4)) == 0
        cv.arr[seam, :3] = hexc("#0a0a10")[:3]
        vent = (np.abs(cv.yy() - 0.5) < 0.2) & ((x % 3) == 1) & (cv.xx() > 0.3) & (cv.xx() < 0.7)
        cv.arr[vent, :3] = hexc("#5a5a6c")[:3]
    k = {"west": 0, "north": 1, "east": 2}.get(face, -1)
    if k < 0:
        return None
    track = np.abs(cv.yy() - 0.5) < 0.12
    cv.arr[track, :3] = hexc("#2a0a0e")[:3]
    u = cv.xx()
    pos = (k + u) / 3
    sweep = 0.5 - 0.5 * math.cos(ph * math.tau)
    d = np.abs(pos - (0.1 + 0.8 * sweep))
    lit = np.clip(1 - d / 0.12, 0, 1) * (np.abs(cv.yy() - 0.5) < 0.3)
    cv.arr[lit > 0.05, :3] = mix(hexc("#5a0a0a"), hexc("#ff3a2a"), lit[lit > 0.05][:, None])[..., :3]
    cv.arr[lit > 0.7, :3] = hexc("#ffd0c0")[:3]
    return lit


def scanner_visor():
    v = w3_anim_box(scanner_fn, "#050508")
    return [Bone("visor", "head", cubes=[Cube((-4.5, -6.5, -4.6), (9, 2, 4), v, inflate=0.1), Cube((-4.5, -6.3, -0.6), (9, 1.4, 5), w3_anim_box(strap_fn, "#050508"))])]


w3_head_item("scanner_visor", "Scanner Visor", "MASK",
             "A wraparound black visor with a red light that sweeps from side to side, scanning everything.",
             scanner_visor(), view=dict(HEAD_VIEW, yaw=18), frametime=1.2)
