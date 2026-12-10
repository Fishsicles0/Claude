# ---------------------------------------------------------------------------------------------- wave 3: back items and auras


def w3_back_item(id, name, desc, bones, frametime=1.5, frames=16):
    item(id, name, "BACK", "SPECIAL", 0, desc, bones, view=BACK_VIEW,
         animation=dict(W3_HEAD_ANIM, frametime=frametime, frames=frames))


W3_STRAPS = lambda: [Cube((-3.5, 0, -2.3), (1, 7, 0), w3_box(["#5a4a3a", "#3a2e22", "#241a12"], "#120c08")),
                     Cube((2.5, 0, -2.3), (1, 7, 0), w3_box(["#5a4a3a", "#3a2e22", "#241a12"], "#120c08"))]


# ---- Hourglass: a brass-framed hourglass on your back, sand pouring through it, flipping over every loop

def sand_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.4 + np.abs(u - 0.5) * 0.4, 0, 0.999), ["#e8f4ff", "#b8d8f0", "#88b0d0"], 0.3)
    cv.arr[..., 3] = 0.55
    waist = np.abs(t - 0.5) * 2                          # 0 at the neck .. 1 at the ends
    inside = np.abs(u - 0.5) < 0.12 + 0.36 * waist
    top_level = 0.05 + 0.4 * ph                          # the top bulb empties
    bot_level = 1 - 0.45 * ph                            # the bottom fills
    sand = inside & (((t < 0.5) & (t > top_level)) | ((t > 0.5) & (t > bot_level)))
    stream = (np.abs(u - 0.5) < 0.05) & (t >= 0.45) & (t <= bot_level)
    m = sand | stream
    cv.arr[m, :3] = bands(np.clip(t * 0.6, 0, 0.999), ["#ffe08a", "#f0c050", "#c89a2a"], 0.3)[m, :3]
    cv.arr[m, 3] = 1
    return m * 0.35


def hourglass():
    brass = w3_box(["#fff0a8", "#e8b83a", "#b8801a", "#7a4e10"], "#3a2408")
    glass = w3_anim_box(sand_fn)
    return [Bone("hourglass", "body", (0, 5, 4), (0, 0, 20), cubes=[
        Cube((-3, -0.5, 2.5), (6, 1, 3), brass), Cube((-3, 10.5, 2.5), (6, 1, 3), brass),
        Cube((-3, 0.5, 2.5), (1, 10, 1), brass), Cube((2, 0.5, 2.5), (1, 10, 1), brass),
        Cube((-3, 0.5, 4.5), (1, 10, 1), brass), Cube((2, 0.5, 4.5), (1, 10, 1), brass),
        Cube((-2, 0.5, 3), (4, 10, 2), glass)] + W3_STRAPS())]


w3_back_item("hourglass_back", "Hourglass", "A brass hourglass slung across your back, its golden sand forever pouring through.",
             hourglass(), frametime=3)


# ---- Twin Plasma Blades: two energy swords crossed on your back, their blades pulsing and crackling

def plasma_blade_fn(c_hi, c_mid, c_lo):
    def fn(cv, face, ph):
        t, u = cv.yy(), cv.xx()
        core = np.abs(u - 0.5) < 0.22
        pulse = 0.5 + 0.5 * np.sin((t * 3 - ph * 2) * math.tau)
        cv.arr[:] = bands(np.clip(0.2 + pulse * 0.5 - core * 0.3, 0, 0.999), [c_hi, c_mid, c_lo], 0.3)
        cv.arr[core, :3] = hexc("#ffffff")[:3]
        return 0.6 + 0.4 * pulse
    return fn


def twin_blades():
    hilt = w3_box(["#a8b0c0", "#606878", "#2a2e38"], "#0e1016")
    grip = w3_box(["#3a3a48", "#24242e", "#14141c"], "#050508")
    out = []
    for k, (roll, cols) in enumerate([(35, ("#ffb0e8", "#ff3ab8", "#a0107a")), (-35, ("#b0f0ff", "#3ad8ff", "#107aa0"))]):
        blade = w3_anim_box(plasma_blade_fn(*cols))
        out.append(Bone(f"hilt{k}", "body", (0, 6, 3), (0, 0, roll), cubes=[
            Cube((-0.5, 9, 2.5), (1, 3, 1), grip), Cube((-1.5, 8, 2.5), (3, 1, 1), hilt), Cube((-0.5, 12, 2.5), (1, 1, 1), hilt)]))
        out.append(Bone(f"blade{k}", "body", (0, 6, 3), (0, 0, roll), cubes=[Cube((-0.5, -3, 2.5), (1, 11, 1), blade)],
                        emissive=True))
    out.append(Bone("straps", "body", cubes=W3_STRAPS()))
    return out


w3_back_item("twin_plasma_blades", "Twin Plasma Blades",
             "Two energy swords crossed on your back, one pink, one cyan, their blades pulsing with power.",
             twin_blades(), frametime=1.2)


# ---- Sun Disc: a golden disc of rays floating behind your shoulders, the rays turning and the core blazing

def sun_disc_fn(cv, face, ph):
    cv.arr[..., 3] = 0
    if face not in ("south", "north"):
        return None
    y, x = cv.grid()
    cx, cy = cv.w / 2, cv.h / 2
    r = np.sqrt((x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2) / (cv.w / 2)
    a = np.arctan2(y + 0.5 - cy, x + 0.5 - cx)
    ray = (np.abs(((a / math.tau * 12 + ph) % 1) - 0.5) < 0.18 * (1.15 - r)) & (r < 1.0) & (r > 0.38)
    core = r < 0.4
    ring = (r > 0.4) & (r < 0.48)
    cv.arr[ray, :3] = bands(np.clip(r, 0, 0.999), ["#fff4b0", "#ffd23a", "#ff9a1a"], 0.3)[ray, :3]
    cv.arr[core, :3] = bands(np.clip(r / 0.4 * 0.9, 0, 0.999), ["#ffffff", "#fff4b0", "#ffd84a"], 0.3)[core, :3]
    cv.arr[ring, :3] = hexc("#c8801a")[:3]
    m = ray | core | ring
    cv.arr[m, 3] = 1
    pulse = 0.75 + 0.25 * math.cos(ph * math.tau * 2)
    return np.where(core, pulse, np.where(ray, 0.6, 0.2)) * m


def sun_disc():
    return [Bone("disc", "body", (0, 3, 5), cubes=[Cube((-7, -4, 5), (14, 14, 0), w3_anim_box(sun_disc_fn))],
                 anim={"type": "bob", "amp": 0.4, "speed": 0.5}, emissive=True)]


w3_back_item("sun_disc", "Sun Disc", "A blazing golden disc of rays floats behind your shoulders, the rays slowly turning.",
             sun_disc(), frametime=2)


# ---- Spirit Lantern: an iron lantern on your back holding a ghostly blue flame that dances and flares

def ghost_flame_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    n = np.roll(pnoise(cv.h, cv.w, 2, 651, 3, aspect=1.5), -int(round(ph * cv.h)), 0)
    f = int(round(ph * 16)) % 16
    tall = [0.0, 0.18, 0.32, 0.12, 0.26, 0.05, 0.3, 0.2, 0.08, 0.34, 0.16, 0.02, 0.28, 0.22, 0.1, 0.3][f]
    lean = math.sin(ph * math.tau * 3) * 0.12
    shape = (n * 0.5 + (0.5 - np.abs(u - 0.5 - lean * (1 - t))) * 1.3 + t * 0.8 + tall * 0.6) > 1.0
    cv.arr[:] = bands(np.clip(t * 0.7 + (0.5 - np.abs(u - 0.5)) * 0.5, 0, 0.999), ["#1a4aff", "#3a9aff", "#8ae0ff", "#e8ffff"], 0.3)
    cv.arr[..., 3] = shape
    if face in ("top", "bottom"):
        cv.arr[..., 3] = 0
    return shape * 1.0


def lantern_iron_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    k = {"top": 0.1, "bottom": 0.9}.get(face, 0.25 + t * 0.5)
    cv.arr[:] = bands(np.clip(k + hash_noise(cv.h, cv.w, 653) * 0.15, 0, 0.999), ["#6a6a7a", "#5a5a68", "#3a3a46", "#22222a"], 0.3)
    rivet = ((x % 4) == 2) & ((y == 1) | (y == cv.h - 2))
    cv.arr[rivet, :3] = hexc("#a8acb8")[:3]
    if face == "top":
        vent = (np.abs(t - 0.5) < 0.25) & ((x % 3) == 1) & (np.abs(u - 0.5) < 0.3)
        cv.arr[vent, :3] = hexc("#0a0a10")[:3]
        glow = (np.abs(t - 0.5) < 0.25) & ((x % 3) == 1) & (np.abs(u - 0.5) < 0.3)
        cv.arr[glow & (hash_noise(cv.h, cv.w, 654) > 0.5), :3] = mix(hexc("#1a4aff"), hexc("#8ae0ff"), 0.5 + 0.5 * math.cos(ph * math.tau * 3))[:3]
    return None


def spirit_lantern():
    iron = w3_anim_box(lantern_iron_fn, "#0a0a10")
    glass = w3_box(["#3a5a7a", "#2a4060", "#1a2a40"], None)
    flame = w3_anim_box(ghost_flame_fn)
    return [Bone("lantern", "body", (0, 4, 4), (0, 0, -10), cubes=[
        Cube((-2.5, 2, 2.5), (5, 1, 4), iron), Cube((-2.5, 9, 2.5), (5, 1, 4), iron), Cube((-1.5, 1, 3.5), (3, 1, 2), iron),
        Cube((-2.5, 3, 2.5), (1, 6, 1), iron), Cube((1.5, 3, 2.5), (1, 6, 1), iron),
        Cube((-2.5, 3, 5.5), (1, 6, 1), iron), Cube((1.5, 3, 5.5), (1, 6, 1), iron)] + W3_STRAPS()),
            Bone("ghostflame", "body", (0, 4, 4), (0, 0, -10), cubes=[Cube((-1.5, 3.5, 3.5), (3, 5, 2), flame)], emissive=True)]


w3_back_item("spirit_lantern", "Spirit Lantern", "An iron lantern on your back holding a ghostly blue flame that dances and flares.",
             spirit_lantern(), frametime=1.2)


# ---- Arcane Tome: a spellbook floating open behind your shoulder, runes glowing up its pages one line at a time

def tome_page_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.2 + t * 0.3 + 0.12 * math.sin(ph * math.tau * 2), 0, 0.999), ["#fffbe8", "#fff4dc", "#f0e0c0", "#d8c098"], 0.3)
    y, x = cv.grid()
    if face in ("east", "west", "bottom"):     # the page block's edges: stacked leaves, gilt along the middle
        leaf = ((y if face == "bottom" else y) % 2) == 0 if face != "bottom" else (x % 2) == 0
        cv.arr[leaf, :3] = hexc("#c8b080")[:3]
        gilt = np.abs(cv.yy() - 0.5) < 0.15 if face != "bottom" else np.abs(cv.xx() - 0.5) < 0.15
        cv.arr[gilt & ~leaf, :3] = hexc("#e8c860")[:3]
        return None
    if face not in ("north", "south", "top"):
        return None
    line = ((y // 3) % 2 == 0) & (u > 0.1) & (u < 0.9) & (t > 0.08) & (t < 0.92)
    glyph = line & (hash_noise(cv.h, cv.w, 661) > 0.45)
    row = (y // 6).astype(int)
    nrows = max(1, cv.h // 6)
    lit = ((row - int(ph * nrows)) % nrows) < 2
    near = ((row - int(ph * nrows)) % nrows) == 2
    cv.arr[glyph, :3] = hexc("#6a4a8a")[:3]
    cv.arr[line & lit & ~glyph, :3] = hexc("#e8d8ff")[:3]
    cv.arr[glyph & near, :3] = hexc("#9a6ae0")[:3]
    cv.arr[glyph & lit, :3] = hexc("#d8b0ff")[:3]
    return (glyph & lit) * 1.0 + (glyph & near) * 0.45 + (line & lit & ~glyph) * 0.25


def tome_cover_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    y, x = cv.grid()
    cv.arr[:] = bands(np.clip(0.25 + t * 0.4 + hash_noise(cv.h, cv.w, 667) * 0.12, 0, 0.999), ["#9a4ae0", "#8a3ad0", "#5a1a9a", "#3a0e6a"], 0.3)
    if face not in ("top", "bottom"):
        return None
    c = 3
    corner = ((x < c) | (x >= cv.w - c)) & ((y < c) | (y >= cv.h - c))
    cv.arr[corner, :3] = hexc("#e8b83a")[:3]
    d = np.sqrt((u - 0.5) ** 2 + ((t - 0.5) * cv.h / cv.w) ** 2)
    ring = np.abs(d - 0.28) < 0.035
    ang = np.arctan2(t - 0.5, u - 0.5)
    spoke = (d < 0.26) & (np.abs(np.sin(ang * 3)) < 0.18)
    glow = 0.5 + 0.5 * math.cos(ph * math.tau * 2)
    cv.arr[ring | spoke, :3] = mix(hexc("#b07aff"), hexc("#f0e0ff"), glow)[:3]
    return (ring | spoke) * (0.3 + 0.7 * glow)


def arcane_tome():
    cover = w3_anim_box(tome_cover_fn, "#1a0430")
    page = w3_anim_box(tome_page_fn)
    gold = w3_box(["#fff0a8", "#e8b83a", "#b8801a"], "#3a2408")
    # floats behind the right shoulder, tipped up so its open pages face back and up at whoever is behind you (lying
    # flat it read as a plank stuck through the shoulder from the front)
    return [Bone("tome", "body", (4, 1, 7), (-58, 18, 8), cubes=[
        Cube((0, 0, 5), (5, 1, 7), cover), Cube((-5, 0, 5), (5, 1, 7), cover),
        Cube((0.5, -1, 5.5), (4, 1, 6), page), Cube((-4.5, -1, 5.5), (4, 1, 6), page),
        Cube((-0.5, -0.5, 5), (1, 1, 7), gold)], anim={"type": "bob", "amp": 0.6, "speed": 0.5})]


w3_back_item("arcane_tome", "Arcane Tome", "A spellbook floats open behind your shoulder, runes glowing up its pages a line at a time.",
             arcane_tome(), frametime=2)


# ---- Jet Thrusters: two compact turbines with roaring blue jets that pulse and flicker

def jet_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    f = int(round(ph * 16))
    flick = 0.8 + 0.2 * math.sin(f * 2.3)
    w = 0.5 - np.abs(u - 0.5)
    shape = (w * 2.2 + (1 - t) * 0.6 * flick) > 0.9 - t * 0.2
    shape &= t < 0.4 + 0.6 * flick
    cv.arr[:] = bands(np.clip(t * 0.8 + (0.5 - w) * 0.6, 0, 0.999), ["#ffffff", "#9ae0ff", "#3a9aff", "#1a3aff"], 0.3)
    cv.arr[..., 3] = shape
    if face in ("top", "bottom"):
        cv.arr[..., 3] = 0
    return shape * 1.0


def turbine_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    cv.arr[:] = bands(np.clip(0.2 + t * 0.5 + (u > 0.6) * 0.2, 0, 0.999), ["#e8eef8", "#a8b0c0", "#606878", "#3a3e48"], 0.3)
    if face in ("north", "south", "east", "west"):
        stripe = np.abs(t - 0.3) < 0.08
        cv.arr[stripe, :3] = hexc("#ff3a4a")[:3]
        led = (np.abs(t - 0.7) < 0.06) & (np.abs(u - 0.5) < 0.2)
        cv.arr[led, :3] = hexc("#3ad8ff")[:3]
        return led * (0.5 + 0.5 * math.cos(ph * math.tau * 4))
    return None


def jet_thrusters():
    shell = w3_anim_box(turbine_fn, "#1a1c22")
    jets = w3_anim_box(jet_fn)
    return [Bone("thrusters", "body", cubes=[Cube((-4, 1, 2.2), (3, 7, 3), shell), Cube((1, 1, 2.2), (3, 7, 3), shell),
                                             Cube((-1, 3, 2.2), (2, 3, 2), shell)] + W3_STRAPS()),
            Bone("jets", "body", cubes=[Cube((-3.5, 8, 2.7), (2, 6, 2), jets), Cube((1.5, 8, 2.7), (2, 6, 2), jets)], emissive=True)]


w3_back_item("jet_thrusters", "Jet Thrusters", "Two compact turbines strapped to your back, their blue jets roaring and flickering.",
             jet_thrusters(), frametime=1)


# ---- Neon Keytar: a white keytar slung on your back, a wave of colour running along its keys

def keytar_fn(cv, face, ph):
    t, u = cv.yy(), cv.xx()
    sheen = np.exp(-((u - t * 0.4 - 0.2) ** 2) / 0.01) * 0.25
    cv.arr[:] = bands(np.clip(0.2 + t * 0.5 - sheen, 0, 0.999), ["#ffffff", "#e0e4f0", "#a8acc0", "#7a7e90"], 0.3)
    y, x = cv.grid()
    if face != "south":
        # the rim: a strip of light chasing round the body in the keys' colours
        strip = np.abs(t - 0.5) < 0.18 if face in ("north", "top", "bottom") else np.abs(u - 0.5) < 0.25
        h = (u * 0.5 + {"north": 0, "top": 0.25, "bottom": 0.5}.get(face, 0.75) - ph) % 1.0
        col = hsv_rgb(np.floor(h * 8) / 8, 0.7, 1.0)
        cv.arr[strip, :3] = col[strip]
        if face == "north":
            knob = ((np.abs(u - 0.12) < 0.04) | (np.abs(u - 0.2) < 0.04)) & (np.abs(t - 0.25) < 0.12)
            cv.arr[knob, :3] = hexc("#2a2a34")[:3]
        return strip * 0.7
    knob = ((np.abs(u - 0.08) < 0.035) | (np.abs(u - 0.16) < 0.035)) & (np.abs(t - 0.5) < 0.12)
    cv.arr[knob, :3] = hexc("#2a2a34")[:3]
    pitch = (u > 0.03) & (u < 0.2) & (np.abs(t - 0.82) < 0.05)
    cv.arr[pitch, :3] = hexc("#3af0ff")[:3]
    key = ((x % 4) != 0) & (t > 0.3) & (t < 0.8) & (u > 0.25) & (u < 0.95)
    h = ((x // 4) / 12 - ph) % 1.0
    cv.arr[key, :3] = hsv_rgb(np.floor(h * 8)[key] / 8, 0.75, 1.0)
    cv.arr[~key & (t > 0.3) & (t < 0.8) & (u > 0.25) & (u < 0.95), :3] = hexc("#1a1a24")[:3]
    return key * 0.85 + pitch * (0.5 + 0.5 * math.cos(ph * math.tau * 2))


def keytar():
    body = w3_anim_box(keytar_fn, "#2a2a34")
    neck = w3_box(["#3a3a48", "#24242e", "#14141c"], "#050508")
    return [Bone("keytar", "body", (0, 6, 3.5), (0, 0, -30), cubes=[Cube((-6, 4, 2.5), (12, 4, 2), body),
                                                                     Cube((-9, 5, 3), (3, 2, 1), neck),
                                                                     Cube((-10, 4.5, 2.5), (1, 3, 2), neck)] + W3_STRAPS())]


w3_back_item("neon_keytar", "Neon Keytar", "A white keytar slung on your back, waves of rainbow light running along its keys.",
             keytar(), frametime=1.5)


# ======================================== auras: rune circles at your feet (sigil_bones), each its own design


def w3_aura(id, name, desc, fn, fx, R=11, spin=24, frames=16, frametime=2, waist=None):
    bones = sigil_bones(fn, R=R, spin=spin)
    if waist:
        bones += sigil_bones(waist[0], R=waist[1], spin=waist[2], y=waist[3], name="waist")
    item(id, name, "AURA", "SPECIAL", 0, desc, bones, fx=fx, view=AURA_CLOSE,
         animation={"frames": frames, "frametime": frametime, "interpolate": False, "scale": 16})


def w3_sigil_out(cv, A, C):
    A = levels(np.clip(A, 0, 1), 5, 0.2) / 4.0
    cv.arr[..., :3] = C
    cv.arr[..., 3] = A
    em_rgb(cv, C, A)


def aura_fire_fn(cv, X, Z):
    """A ring of flames: tongues of fire leaping off the circle, moving round it."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    ph = cv.phase
    lick = 0.5 + 0.5 * np.sin(ang * 16 + ph * math.tau * 2) * np.sin(ang * 7 - ph * math.tau)
    outer = 0.78 + 0.18 * lick
    flame = (r > 0.62) & (r < outer)
    heat = np.clip(1 - (r - 0.62) / np.maximum(outer - 0.62, 1e-3), 0, 1)
    C = bands(np.clip(heat, 0, 0.999), ["#d0380a", "#ff6a12", "#ffa82a", "#ffd84a", "#fff4b0"], 0.3)[..., :3]
    A = flame * (0.6 + 0.4 * heat) + ((r > 0.56) & (r < 0.62)) * 1.0 + np.clip(1 - r / 0.56, 0, 1) * 0.18 * (r < 0.56)
    ring = (r > 0.56) & (r < 0.62)
    C[ring] = hexc("#ffd84a")[:3]
    C[r < 0.56] = hexc("#ff6a12")[:3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("inferno_ring", "Inferno Ring", "A ring of fire roars round your feet, flames leaping and racing round it.",
        aura_fire_fn, {"type": "aura", "pattern": "ground", "particle": "soft", "colors": ["#FFF4B0", "#FFA82A", "#D0380A"],
                       "rate": 6, "size": 0.5, "life": 0.9, "sizeEnd": 0.2, "gravity": -0.4}, spin=30)


def aura_clock_fn(cv, X, Z):
    """A clock face of light: numerals as ticks, a sweeping hand, a gear ring round the edge."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    T = cv.phase * math.tau
    px_ = 1.0 / cv.h
    teeth = (r > 0.88) & (r < 0.96) & (np.cos(ang * 32) > 0)
    rim = (r > 0.82) & (r < 0.88)
    ticks = (r > 0.68) & (r < 0.8) & (np.abs(((ang / math.tau * 12) % 1) - 0.5) > 0.46)
    hand_a = T
    d = np.abs(np.angle(np.exp(1j * (ang - hand_a))))
    hand = (d * r < 0.02) & (r < 0.66) & (np.cos(ang - hand_a) > 0)
    trail = (np.angle(np.exp(1j * (hand_a - ang))) % math.tau < 0.9) & (r < 0.66)
    A = teeth * 0.9 + rim * 1.0 + ticks * 1.0 + hand * 1.0 + trail * 0.25 * (1 - (np.angle(np.exp(1j * (hand_a - ang))) % math.tau) / 0.9)
    C = np.ones(r.shape + (3,), np.float32) * hexc("#ffd27a")[:3]
    C[hand | ticks] = hexc("#fff8e0")[:3]
    C[teeth] = hexc("#c8801a")[:3]
    C[trail & ~hand] = hexc("#ffb03a")[:3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("chrono_dial", "Chrono Dial", "A golden clock face of light at your feet, its hand sweeping round and leaving a glowing trail.",
        aura_clock_fn, {"type": "aura", "pattern": "orbit", "particle": "soft", "colors": ["#FFF8E0", "#FFD27A", "#FFB03A"],
                        "rate": 4, "size": 0.45, "life": 0.6, "sizeEnd": 0.3, "gravity": 0.0}, spin=0)


def aura_frost_fn(cv, X, Z):
    """A six-armed snowflake of ice, glints running out along its arms, frost crystals round the edge."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    ph = cv.phase
    seg = math.tau / 6
    am = np.abs(((ang % seg) - seg / 2))
    arm = (am * r < 0.035) & (r < 0.9)
    branch = np.zeros_like(arm)
    for k in (0.35, 0.55, 0.72):
        branch |= (np.abs(r - k - am * r * 1.0) < 0.02) & (am * r < 0.16 * (1 - k * 0.6))
    ring = (r > 0.92) & (r < 0.97)
    glint = np.exp(-((r - ((ph * 2) % 1.0)) / 0.06) ** 2)
    A = (arm | branch) * (0.7 + 0.3 * glint) + ring * 0.8 + np.clip(1 - r / 0.3, 0, 1) * 0.3
    C = np.ones(r.shape + (3,), np.float32) * hexc("#7ac8f0")[:3]
    C[arm | branch] = mix(hexc("#b0e8ff"), hexc("#ffffff"), glint[arm | branch][:, None])[..., :3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("frost_star", "Frost Star", "A great snowflake of ice at your feet, glints racing out along its arms as it turns.",
        aura_frost_fn, {"type": "aura", "particle": "snow", "colors": ["#FFFFFF"], "rate": 3}, spin=18)


def aura_galaxy_fn(cv, X, Z):
    """A spiral galaxy turning under your feet: four star-filled arms (blue to cyan, pink at their inner ends) wound round
    a golden core, dark dust lanes between them, stars twinkling. Four arms because an aura is one quarter turned four
    times round you: anything that does not repeat every 90 degrees breaks at the joins."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    T = cv.phase * math.tau
    wind = ang - np.log(np.maximum(r, 0.03)) * 1.9           # a logarithmic spiral, like a real galaxy's arms
    arm = 0.5 + 0.5 * np.cos(4 * wind - T)
    arm = np.clip((arm - 0.35) / 0.65, 0, 1) ** 1.6
    fade = np.clip((1 - r) / 0.25, 0, 1)                    # arms thin out to nothing at the rim
    core = np.clip(1 - r / 0.2, 0, 1)
    halo = np.clip(1 - r / 0.42, 0, 1) ** 2
    dust = (0.5 + 0.5 * np.cos(4 * wind - T + math.pi)) * (r > 0.18) * (r < 0.85)
    n = hash_noise(cv.h, cv.w, 671)
    tw = hash_noise(cv.h, cv.w, 672)
    blink = 0.5 + 0.5 * np.cos(T * 2 + tw * math.tau)         # each star twinkles at its own moment
    star = (n > 0.965) & (blink > 0.35)
    bright = (n > 0.993)
    A = np.clip(0.28 * fade * (r < 1) + arm * fade * 0.75 + halo * 0.7 + core, 0, 1) * (1 - dust * 0.35)
    v = np.clip(r * 1.05 + (1 - arm) * 0.12, 0, 0.999)
    C = bands(v, ["#fff6d8", "#ffd27a", "#ff9ad0", "#a88cff", "#4a7aff", "#2ad0ff", "#123a8a"], 0.3)[..., :3]
    C = np.where((arm < 0.15)[..., None] & (r > 0.25)[..., None], hexc("#0e1a48")[:3], C)   # the dark sky between arms
    sm = (star & (r < 0.97))
    C[sm] = hexc("#e8f6ff")[:3]
    C[bright & (r < 0.97)] = hexc("#ffffff")[:3]
    A = np.where(sm, np.maximum(A, 0.95), A)
    A = levels(np.clip(A * (r < 1), 0, 1), 7, 0.25) / 6.0
    cv.arr[..., :3] = C
    cv.arr[..., 3] = A
    glow = np.where(arm * fade > 0.25, A, A * 0.35) + core
    glow = np.where(sm, 1.0, glow)
    em_rgb(cv, C, np.clip(glow, 0, 1) * (r < 1))


w3_aura("galaxy_swirl", "Galaxy Swirl", "A spiral galaxy turns slowly under your feet, its arms full of stars round a blazing core.",
        aura_galaxy_fn, {"type": "aura", "pattern": "helix", "particle": "soft", "colors": ["#FFE08A", "#7AC8FF"], "rate": 5,
                         "size": 0.35, "life": 1.0, "sizeEnd": 0.2, "gravity": 0.0}, spin=12)


def aura_hex_fn(cv, X, Z):
    """An electric hexagon grid in a circle, a ripple of light spreading out from the middle again and again."""
    r = np.sqrt(X * X + Z * Z)
    ph = cv.phase
    s = 0.12
    qx, qz = X / s, Z / (s * 0.866)
    row = np.floor(qz)
    cx = np.floor(qx - (row % 2) * 0.5) + 0.5 + (row % 2) * 0.5
    cz = row + 0.5
    d = np.maximum(np.abs(qx - cx), np.abs((qz - cz) * 0.866) * 1.15 + np.abs(qx - cx) * 0.5)
    edge = d > 0.42
    wave = np.exp(-((r - ((ph * 1.5) % 1.5)) / 0.08) ** 2)
    A = edge * (0.35 + 0.65 * wave) + (~edge) * wave * 0.4 + ((r > 0.94) & (r < 1)) * 1.0
    C = np.ones(r.shape + (3,), np.float32) * hexc("#3ab8e0")[:3]
    C[wave > 0.5] = hexc("#e0fcff")[:3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("hex_field", "Hex Field", "A circle of electric hexagons under your feet, ripples of light spreading out from you.",
        aura_hex_fn, {"type": "aura", "particle": "spark", "colors": ["#FFFFFF"], "rate": 3}, spin=0)


def aura_petal_fn(cv, X, Z):
    """A ring of cherry blossoms, petals drifting round it, a pink glow inside."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    T = cv.phase * math.tau
    A = np.clip(1 - r, 0, 1) * 0.2
    C = np.ones(r.shape + (3,), np.float32) * hexc("#ff7aa8")[:3]
    for k in range(10):
        a0 = k * math.tau / 10 + T / 5 * (1 if k % 2 else -1) * 0 + T * 0.1
        for j, (rr, sz) in enumerate(((0.8, 0.09), (0.55, 0.06))):
            a = a0 + j * 0.3 + T / 10
            px_, pz = rr * math.cos(a), rr * math.sin(a)
            d = np.sqrt((X - px_) ** 2 + (Z - pz) ** 2)
            for p in range(5):
                pa = a + p * math.tau / 5 + T
                qx, qz = px_ + sz * 0.6 * math.cos(pa), pz + sz * 0.6 * math.sin(pa)
                pet = np.sqrt((X - qx) ** 2 + (Z - qz) ** 2) < sz * 0.5
                A = np.where(pet, 1.0, A)
                C[pet] = hexc("#ffc0d8")[:3]
            core = d < sz * 0.3
            A = np.where(core, 1.0, A)
            C[core] = hexc("#ffe08a")[:3]
    ring = (r > 0.93) & (r < 0.97)
    A = np.where(ring, 0.8, A)
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("blossom_circle", "Blossom Circle", "A ring of cherry blossoms turns round your feet in a soft pink glow, petals drifting up.",
        aura_petal_fn, {"type": "aura", "pattern": "orbit", "particle": "soft", "colors": ["#FFC0D8", "#FF7AA8"], "rate": 4,
                        "size": 0.4, "life": 1.4, "sizeEnd": 0.3, "gravity": -0.05}, spin=10)


def aura_heart_fn(cv, X, Z):
    """Hearts round a circle, each one beating in turn, a soft red glow."""
    r = np.sqrt(X * X + Z * Z)
    ph = cv.phase
    A = np.clip(1 - r, 0, 1) * 0.2 + ((r > 0.93) & (r < 0.97)) * 0.9
    C = np.ones(r.shape + (3,), np.float32) * hexc("#ff4a6a")[:3]
    for k in range(8):
        a = k * math.tau / 8
        beat = 0.5 + 0.5 * math.cos(math.tau * (ph * 2 - k / 8))
        s = 0.11 + 0.04 * beat
        hx, hz = 0.7 * math.cos(a), 0.7 * math.sin(a)
        x, z = (X - hx) / s, -(Z - hz) / s
        heart = (x * x + z * z - 1) ** 3 - x * x * z ** 3 < 0
        A = np.where(heart, 1.0, A)
        C[heart] = mix(hexc("#ff3a5a"), hexc("#ffb0c0"), beat)[:3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("heartbeat_ring", "Heartbeat Ring", "Eight hearts circle your feet, each beating in turn in a soft red glow.",
        aura_heart_fn, {"type": "aura", "pattern": "halo", "particle": "soft", "colors": ["#FF4A6A", "#FFB0C0"], "rate": 3,
                        "size": 0.4, "life": 1.0, "sizeEnd": 0.3, "gravity": 0.0}, spin=14)


def aura_void_fn(cv, X, Z):
    """A portal into nothing: a pitch-black hole ringed by a blazing white-violet edge, with streaks of violet light
    being pulled round and down into it, faster the closer they get. No stars, no arms: just the hole and its pull.
    (Eight streaks, so the pattern repeats every 90 degrees and the four quarters join without a seam.)"""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    T = cv.phase * math.tau
    hole = r < 0.47
    edge = np.exp(-((r - 0.495) / 0.03) ** 2)                 # the bright rim right at the hole's edge
    swirl = ang * 8 + 6.0 / np.maximum(r, 0.2) + T * 2        # tight spirals that wind up as they fall in
    streak = np.clip((np.cos(swirl) - 0.2) / 0.8, 0, 1) ** 1.5
    disc = np.clip((r - 0.47) / 0.08, 0, 1) * np.clip((0.95 - r) / 0.42, 0, 1)
    outer = np.exp(-((r - 0.9) / 0.025) ** 2) * (0.6 + 0.4 * np.cos(ang * 8 - T))   # a faint dashed outer ring
    A = np.clip(streak * disc * 0.95 + disc * 0.18 + edge * 1.2 + outer * 0.8, 0, 1)
    A = np.where(hole, 1.0, A)
    heat = np.clip(1 - (r - 0.47) / 0.48, 0, 1) * (0.4 + 0.6 * streak)
    C = bands(np.clip(1 - heat, 0, 0.999), ["#ffffff", "#f0d8ff", "#c88aff", "#9a3aff", "#5a12c0", "#2a0860"], 0.3)[..., :3]
    C[edge > 0.5] = hexc("#fbf4ff")[:3]
    C[hole] = hexc("#000000")[:3]
    A = levels(np.clip(A * (r < 1), 0, 1), 7, 0.25) / 6.0
    cv.arr[..., :3] = C
    cv.arr[..., 3] = A
    em_rgb(cv, C, np.where(hole, 0, A))


w3_aura("void_portal", "Void Portal", "You stand over a portal into nothing: a black hole with violet light spiralling into it.",
        aura_void_fn, {"type": "aura", "pattern": "helix", "particle": "soft", "colors": ["#B07AFF", "#3A1A7A"], "rate": 5,
                       "size": 0.4, "life": 1.0, "sizeEnd": 0.1, "gravity": 0.2}, spin=-20)


def aura_solar_fn(cv, X, Z):
    """A sun under your feet: a blazing disc, rays that pulse out and in."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    ph = cv.phase
    reach = 0.7 + 0.25 * (0.5 + 0.5 * np.cos(ph * math.tau * 2 + ang * 0))
    ray = (np.abs(((ang / math.tau * 16) % 1) - 0.5) < 0.2 * (1 - r)) & (r > 0.36) & (r < reach)
    core = r < 0.34
    A = ray * 1.0 + core * 0.9 + ((r > 0.34) & (r < 0.38)) * 1.0
    C = bands(np.clip(r * 1.2, 0, 0.999), ["#fff4b0", "#ffd23a", "#ff9a1a", "#ff6a12"], 0.3)[..., :3]
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("solar_flare_aura", "Solar Flare", "A blazing sun under your feet, its rays pulsing out and in.",
        aura_solar_fn, {"type": "aura", "particle": "soft", "colors": ["#FFF4B0", "#FFA82A"], "rate": 5, "size": 0.45,
                        "life": 0.9, "sizeEnd": 0.2, "gravity": -0.3}, spin=16)


def aura_toxic_fn(cv, X, Z):
    """A puddle of glowing green ooze, bubbles swelling and popping on it."""
    r = np.sqrt(X * X + Z * Z)
    ang = np.arctan2(Z, X)
    ph = cv.phase
    edge = 0.78 + 0.08 * np.sin(ang * 7) + 0.04 * np.sin(ang * 13)
    pool = r < edge
    A = pool * 0.55
    C = np.ones(r.shape + (3,), np.float32) * hexc("#3ab42a")[:3]
    rng = np.random.default_rng(681)
    for i in range(12):
        bx, bz = rng.random() * 0.6, -rng.random() * 0.6
        t = (ph * 2 + i / 12) % 1.0
        R = 0.03 + 0.08 * t
        d = np.sqrt((X - bx) ** 2 + (Z - bz) ** 2)
        b = (d < R) & (t < 0.85)
        pop = (np.abs(d - R - 0.02) < 0.015) & (t >= 0.85)
        A = np.where(b | pop, 1.0, A)
        C[b] = hexc("#7aff3a")[:3]
        C[pop] = hexc("#ccff8a")[:3]
    rim = pool & (r > edge - 0.05)
    C[rim] = hexc("#7aff3a")[:3]
    A = np.where(rim, 1.0, A)
    w3_sigil_out(cv, A * (r < 1), C)


w3_aura("toxic_puddle", "Toxic Puddle", "A puddle of glowing green ooze follows you around, bubbles swelling and popping on it.",
        aura_toxic_fn, {"type": "aura", "pattern": "ground", "particle": "soft", "colors": ["#CCFF8A", "#3AB42A"], "rate": 4,
                        "size": 0.4, "life": 1.0, "sizeEnd": 0.6, "gravity": -0.1}, spin=4)


# ======================================== item skins: animated swords on the house sword skeleton

def w3_blade(style):
    """A blade face painted by style(t, x_across, ph) -> (cols RGBA, glow); t runs from the hilt (0) to the tip (1)."""
    def p(face, cv):
        cv.hand = True
        t = 1 - cv.yy()
        u = cv.xx()
        col, g = style(t, u, cv.phase, face, cv)
        cv.arr[:] = col
        cv.arr[..., 3] = 1
        y, x = cv.grid()
        e = (x == 0) | (x == cv.w - 1)
        cv.arr[e, :3] *= 0.55
        em_rgb(cv, cv.arr, np.clip(np.where(e, g * 0.5, g), 0, 1).astype(np.float32))
    return p


def w3_sword(id, name, desc, style, guard_cols, grip_cols, gem_col, frametime=1.5):
    blade = w3_blade(style)
    guard = w3_box(guard_cols, "#0e0e14")
    grip = w3_box(grip_cols, "#0e0e14")
    gem = w3_anim_box(lambda cv, f, ph: (cv.arr.__setitem__(slice(None), hexc(gem_col)),
                                         np.full((cv.h, cv.w), 0.6 + 0.4 * math.cos(ph * math.tau * 2)))[1])
    bones = sword(blade, blade, guard, grip, guard, gem)
    item(id, name, "ITEM_SKIN", "SPECIAL", 0, desc, bones, item_space=True, display=SWORD_DISPLAY, view=ITEM_VIEW,
         animation=dict(W3_HEAD_ANIM, frametime=frametime))


def lava_style(t, u, ph, face, cv):
    n = np.roll(pnoise(cv.h, cv.w, 2, 701, 3, aspect=2), -int(round(ph * cv.h)), 0)
    v = np.clip(n * 0.7 + (0.5 - np.abs(u - 0.5)) * 0.5, 0, 0.999)
    col = bands(v, ["#3a0e08", "#8a1a08", "#ff6a12", "#ffd84a", "#fff4b0"], 0.3)
    return col, np.clip(v - 0.3, 0, 1) * 1.3


def galaxy_style(t, u, ph, face, cv):
    neb = np.roll(pnoise(cv.h, cv.w, 2, 702, 3), int(round(ph * cv.h)), 0)
    col = bands(np.clip(neb, 0, 0.999), ["#0a0620", "#2a1060", "#5a2aa8", "#b05ae0", "#ff9ad8"], 0.35)
    st = np.roll(hash_noise(cv.h, cv.w, 703) > 0.97, int(round(ph * cv.h)), 0)
    col[st, :3] = hexc("#ffffff")[:3]
    return col, np.clip(neb - 0.4, 0, 1) + st * 1.0


def seg_dist(px, py, pts):
    """Distance (texels) from every texel centre to a polyline pts [(x, y), ...] in texels."""
    d = np.full(px.shape, 1e9, np.float32)
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        vx, vy = x1 - x0, y1 - y0
        L = max(vx * vx + vy * vy, 1e-6)
        k = np.clip(((px - x0) * vx + (py - y0) * vy) / L, 0, 1)
        d = np.minimum(d, np.hypot(px - (x0 + k * vx), py - (y0 + k * vy)))
    return d


def lightning_style(t, u, ph, face, cv):
    """A dark storm-blue blade, clouds rolling up it; every quarter of the loop a new jagged bolt forks from the hilt to
    the point (blinding white core, pale blue glow, one or two branches) and fades out."""
    f = int(round(ph * 16)) % 16
    strike, age = f // 4, f % 4
    cloud = np.roll(pnoise(cv.h, cv.w, 2, 709, 3, aspect=2.5), -int(round(ph * cv.h)), 0)
    col = bands(np.clip(0.25 + cloud * 0.55 + np.abs(u - 0.5) * 0.3, 0, 0.999), ["#3a5a9a", "#22386a", "#14204a", "#0a1230"], 0.3)
    if face not in ("north", "south"):
        return col, np.zeros((cv.h, cv.w), np.float32) + 0.05
    rng = np.random.default_rng(7100 + strike)
    y, x = cv.grid()
    px, py = x + 0.5, y + 0.5
    n = 11
    xs = np.clip(0.5 + np.cumsum(rng.uniform(-0.22, 0.22, n + 1)) * 0.9, 0.2, 0.8)
    main = [(xs[i] * cv.w, (1 - i / n) * cv.h) for i in range(n + 1)]
    d = seg_dist(px, py, main)
    for _ in range(2):
        j = int(rng.integers(2, n - 3))
        bx, by = main[j]
        side = -1 if xs[j] > 0.5 else 1
        br = [(bx, by)]
        for k in range(1, 4):
            br.append((np.clip(bx + side * k * cv.w * 0.11 + rng.uniform(-1, 1), 1, cv.w - 1), by - k * cv.h / n * 0.8))
        d = np.minimum(d, seg_dist(px, py, br) + 0.35)
    power = [1.0, 0.75, 0.4, 0.12][age]
    core = d < 1.25 * (0.6 + 0.4 * power)
    halo = (d < 2.6) & ~core
    col[halo, :3] = mix(col[halo, :3], hexc("#8ac8ff")[:3], 0.75 * power)
    col[core, :3] = mix(hexc("#3a5a9a")[:3], hexc("#ffffff")[:3], 0.25 + 0.75 * power)
    g = np.where(core, power, np.where(halo, power * 0.55, 0.06))
    return col, g


def rainbow_style(t, u, ph, face, cv):
    h = (t * 1.5 - ph) % 1.0
    col = palette(np.clip((h * 7).astype(int), 0, 6), ["#ff3a4a", "#ff8a2a", "#ffd83a", "#4ad86a", "#3aa8ff", "#7a5aff", "#c05aff"])
    edge = np.abs(u - 0.5) > 0.3
    col[edge, :3] = np.clip(col[edge, :3] * 0.5 + 0.5, 0, 1)
    return col, np.full(t.shape, 0.55)


def frost_style(t, u, ph, face, cv):
    y, x = cv.grid()
    facet = (((x + y // 2) // max(1, cv.w // 3)) % 3).astype(int)
    col = palette(facet, ["#e8f8ff", "#a8dcf8", "#6ab0e0"])
    col[np.abs(u - 0.5) > 0.36, :3] = hexc("#ffffff")[:3]
    head = (ph * 1.4) % 1.4 - 0.2
    glint = np.exp(-((t - head) / 0.07) ** 2)
    col[glint > 0.5, :3] = hexc("#ffffff")[:3]
    return col, 0.15 + glint * 0.9


def void_style(t, u, ph, face, cv):
    smoke = np.roll(pnoise(cv.h, cv.w, 3, 704, 3), -int(round(ph * cv.h)), 0)
    col = bands(np.clip(smoke * 0.8, 0, 0.999), ["#000000", "#0e0620", "#2a1050", "#5a2aa8"], 0.35)
    wisp = np.abs(smoke - 0.6) < 0.03
    col[wisp, :3] = hexc("#c08aff")[:3]
    edge = np.abs(u - 0.5) > 0.36
    col[edge, :3] = hexc("#7a3ad0")[:3]
    return col, wisp * 1.0 + edge * 0.6


def cyber_style(t, u, ph, face, cv):
    col = bands(np.clip(0.3 + np.abs(u - 0.5) * 0.8, 0, 0.999), ["#1a1e26", "#2a2e38", "#3e4452"], 0.3)
    y, x = cv.grid()
    scan = ((y + int(ph * 32)) % 8) < 2
    edge = np.abs(u - 0.5) > 0.3
    col[edge, :3] = hexc("#ff2a8a")[:3]
    col[scan & ~edge, :3] = hexc("#3af0ff")[:3]
    return col, edge * 0.9 + (scan & ~edge) * 0.8


def holy_style(t, u, ph, face, cv):
    col = bands(np.clip(0.2 + np.abs(u - 0.5) * 0.9, 0, 0.999), ["#ffffff", "#fff4d0", "#ffd87a", "#d0a040"], 0.3)
    sweep = np.exp(-((t - ((ph * 1.5) % 1.5) + 0.2) / 0.08) ** 2)
    col[sweep > 0.4, :3] = hexc("#ffffff")[:3]
    return col, 0.3 + sweep * 0.7


def toxic_style(t, u, ph, face, cv):
    n = np.roll(pnoise(cv.h, cv.w, 2, 705, 3, aspect=2), int(round(ph * cv.h)), 0)
    col = bands(np.clip(0.55 + np.abs(u - 0.5) * 0.6, 0, 0.999), ["#2a4a1a", "#1a2e10", "#0e1a08"], 0.3)
    vein = np.abs(n - 0.55) < 0.05
    col[vein, :3] = hexc("#7aff3a")[:3]
    y, x = cv.grid()
    drip = ((x % 3) == 1) & (((y - ph * cv.h * 2 + x * 5) % cv.h) < 3)
    col[drip, :3] = hexc("#ccff8a")[:3]
    return col, vein * 0.9 + drip * 1.0


def ocean_style(t, u, ph, face, cv):
    w = 0.5 + 0.5 * np.sin(t * 18 - ph * math.tau * 2 + u * 3)
    col = bands(np.clip(w * 0.6 + np.abs(u - 0.5) * 0.4, 0, 0.999), ["#9ae8f8", "#3ab4dc", "#1a84b4", "#0e5a8a"], 0.3)
    foam = w > 0.9
    col[foam, :3] = hexc("#ffffff")[:3]
    return col, 0.2 + foam * 0.6


w3_sword("molten_blade", "Molten Blade", "A sword of flowing magma, glowing cracks shifting up the blade.", lava_style,
         ["#5a5a68", "#3a3a46", "#22222a"], ["#4a2e1a", "#2e1a10", "#1a0e08"], "#ff6a12")
w3_sword("galaxy_blade", "Galaxy Blade", "A blade cut from the night sky: nebulae drift through it and stars glide past.", galaxy_style,
         ["#d8c8ff", "#8a7ac8", "#4a3a8a"], ["#2a1a4a", "#1a0e30", "#0e0620"], "#ff9ad8")
w3_sword("storm_blade", "Storm Blade", "A storm-blue sword with lightning forking down its blade, a new strike every moment.",
         lightning_style, ["#a8c0e8", "#5a7ab8", "#2a3a6a"], ["#2a2e38", "#1a1e26", "#0e1016"], "#fff8a0", frametime=1)
w3_sword("rainbow_blade", "Rainbow Blade", "A blade of pure colour, rainbow bands rolling up it from hilt to tip.", rainbow_style,
         ["#ffffff", "#e0e4f0", "#a8acc0"], ["#ff8ac0", "#ff3a8a", "#a01a5a"], "#ffffff")
w3_sword("glacier_fang", "Glacier Fang", "A sword of clear blue ice, glints racing up the blade.", frost_style,
         ["#e8f4ff", "#a8c8e8", "#5a7aa8"], ["#3a5a7a", "#2a4060", "#1a2a40"], "#c8f0ff")
w3_sword("void_reaver", "Void Reaver", "A black blade leaking violet smoke, its edges burning with purple light.", void_style,
         ["#3a2e58", "#24183a", "#12081e"], ["#1a1024", "#100818", "#08040c"], "#c08aff")
w3_sword("cyber_katana", "Cyber Katana", "A neon katana: pink edges and cyan scanlines racing down the steel.", cyber_style,
         ["#3e4452", "#2a2e38", "#1a1e26"], ["#ff8ac0", "#ff2a8a", "#8a0a4a"], "#3af0ff", frametime=1)
w3_sword("holy_avenger", "Dawnbringer", "A white-gold blade with waves of holy light sweeping up it.", holy_style,
         ["#fff0a8", "#e8b83a", "#b8801a"], ["#f8f0e0", "#d8c8a8", "#a89878"], "#4ab8ff")
w3_sword("venom_blade", "Venom Blade", "A sword dripping with glowing green venom.", toxic_style,
         ["#3a3a46", "#22222a", "#101014"], ["#2a4a1a", "#1a2e10", "#0e1a08"], "#7aff3a")
w3_sword("tidecaller", "Tidecaller", "A blade of seawater with waves rolling up it, crested with foam.", ocean_style,
         ["#d8c8a0", "#a89870", "#6a5a3a"], ["#1a4a6a", "#0e3048", "#081a2a"], "#9ae8f8")
