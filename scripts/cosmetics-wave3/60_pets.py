# ---------------------------------------------------------------------------------------------- wave 3: hover pets
# Animated hover pets on the pet engine, the same footprint as the Wandering Ghost (they float just outside your left
# shoulder, check_pet_clearance() and check_pet_parts() prove they never touch you or themselves), drawn in the
# Minecraft style of the pets section (MCArt: 2 texels per unit, grain, no outlines).

W3_PET_ANIM = dict(MC_SPECIAL, frames=16, frametime=2, interpolate=True)


def w3_pet(id, name, desc, bones, glow):
    item(id, name, "PET", "SPECIAL", 0, desc, bones, view=dict(PET_VIEW, glow=glow), animation=W3_PET_ANIM)


# ---- Scout Drone: a little quadcopter with spinning rotors and a scanning eye

DR = (HOVER[0], HOVER[1] - 0.5, HOVER[2])


def drone_paint(part):
    def p(face, cv):
        A = MCArt(face, cv, mc_seed("drone", part, face, tuple(cv.cube.size)))
        if part == "body":
            A.tput(np.ones((A.h, A.w), bool), "#d8dce6")
            A.tput(A.y >= A.h - 1, "#7a808e")
            if face in ("north", "south", "east", "west"):
                A.tput(A.y == 1, "#ff3a4a")
            if face == "north":
                k = int(cv.phase * 8) % 4                      # the eye scans left and right
                ex = [1, 2, 3, 2][k] + 1
                A.dot([(x, 2) for x in range(1, A.w - 1)], "#1a1c24")
                A.dot([(ex, 2)], "#3af0ff", glow=1.0)
        elif part == "rotor":
            A.tput(np.ones((A.h, A.w), bool), "#2a2e38")
            if face in ("top", "bottom"):
                ang = cv.phase * math.tau * 4
                cx, cy = (A.w - 1) / 2, (A.h - 1) / 2
                a = np.arctan2(A.y - cy, A.x - cx)
                blade = (np.cos(2 * (a - ang)) > 0.5) | ((np.abs(A.x - cx) < 0.6) & (np.abs(A.y - cy) < 0.6))
                A.clip(blade)
                A.tput(blade, "#9aa0ae", alpha=0.85)
        elif part == "led":
            on = (int(cv.phase * 16) % 4) < 2
            A.tput(np.ones((A.h, A.w), bool), "#3aff8a" if on else "#1a5a2a", glow=1.0 if on else 0.0)
        mc_finish(A)
        A.done()
    return p


def scout_drone():
    a = DR
    body = pet_body("drone", a, [PC(a, (-1.5, -3, -1.5), (3, 2, 3), drone_paint("body")),
                                 PC(a, (-0.5, -3.5, -0.5), (1, 1, 1), drone_paint("led"))])
    body.anim = dict(PET_ANIM, amp=0.8, speed=1.2)
    arm = Bone("arm_r", "root", P(a, -1.5, -2.5, 0), cubes=[PC(a, (-2.5, -2.75, -0.5), (1, 0, 1), drone_paint("body"))],
               parent="drone")
    rotor = Bone("rotor_r", "root", P(a, -2, -3, 0), cubes=[PC(a, (-3, -3, -1), (2, 0, 2), drone_paint("rotor"))],
                 anim={"type": "spin", "speed": 1440}, parent="drone")
    return [body] + pet_pair(arm, a) + pet_pair(rotor, a)


w3_pet("scout_drone", "Scout Drone", "A little quadcopter that hovers by your shoulder, rotors whirring, its eye scanning about.",
       scout_drone(), "#3af0ff")


# ---- Moon Jelly: a glowing pink jellyfish that pulses as it floats, its tentacles trailing

JEL = (HOVER[0], HOVER[1] - 1.0, HOVER[2])


def jelly_paint(part):
    def p(face, cv):
        A = MCArt(face, cv, mc_seed("jelly", part, face, tuple(cv.cube.size)))
        pulse = 0.5 + 0.5 * math.cos(math.tau * cv.phase * 2)
        al = round((0.62 + 0.2 * pulse) * 8) / 8
        if part == "bell":
            A.tput(np.ones((A.h, A.w), bool), "#ffb0e0", alpha=al, glow=0.12 + 0.22 * pulse)
            if face == "top":
                A.tput(((A.x - (A.w - 1) / 2) ** 2 + (A.y - (A.h - 1) / 2) ** 2) < 2.2, "#ff6ac8", alpha=al, glow=0.8)
            elif face == "north":
                A.dot([(1, A.h - 2), (A.w - 2, A.h - 2)], "#3a1a4a")
            elif face == "bottom":
                A.tput(np.ones((A.h, A.w), bool), "#ff8ad0", alpha=al)
        else:
            A.tput(np.ones((A.h, A.w), bool), "#ffa8e0", alpha=0.8, glow=0.15 + 0.3 * pulse)
            k = int(cv.phase * 8 + (1 if part == "tent_b" else 0)) % 2
            A.clip((A.x + A.y + k) % 2 == 0 if A.w > 1 else np.ones((A.h, A.w), bool))
        mc_finish(A, light=False)
        A.done()
    return p


def moon_jelly():
    a = JEL
    bell = pet_body("jelly", a, [PC(a, (-1.5, -4, -1.5), (3, 2, 3), jelly_paint("bell"))])
    bell.anim = dict(PET_ANIM, amp=1.4, speed=0.7)
    out = [bell]
    for k, (x, z) in enumerate(((-1, -1), (0.5, -1), (-1, 0.5), (0.5, 0.5))):
        out.append(Bone(f"tent{k}", "root", P(a, x + 0.25, -2, z + 0.25),
                        cubes=[PC(a, (x, -2, z + 0.25), (1, 2, 0), jelly_paint("tent_a" if k % 2 else "tent_b"))],
                        anim={"type": "sway", "amp": 10, "speed": 0.7, "phase": k * 0.25}, parent="jelly"))
    return out


w3_pet("moon_jelly", "Moon Jelly", "A glowing pink jellyfish that pulses softly as it floats beside you, tentacles swaying.",
       moon_jelly(), "#ff8ad0")


# ---- Ember Sprite: a little living flame with bright eyes, flickering and waving its arms

EMB = (HOVER[0], HOVER[1] - 0.5, HOVER[2])
EMBER = ["#fff4b0", "#ffd84a", "#ffa82a", "#ff6a12", "#d0380a"]


def ember_paint(part):
    def p(face, cv):
        A = MCArt(face, cv, mc_seed("ember", part, face, tuple(cv.cube.size)))
        f = int(cv.phase * 16)
        heat = np.clip((A.y + 0.5) / A.h, 0, 1)
        if part == "body":
            for i, c in enumerate(EMBER[1:]):
                A.tput((heat >= i / 4) & (heat < (i + 1) / 4 + 1e-6), c, glow=0.9 - i * 0.15)
            if face == "north":
                A.dot([(1, 1), (A.w - 2, 1)], "#ffffff", glow=1.0)
                A.dot([(1, 2), (A.w - 2, 2)], "#3a0e08")
        elif part == "crest":                           # flickering tongues on top
            rng = np.random.default_rng(f * 7 + len(face))
            hgt = rng.integers(1, A.h + 1, A.w)
            m = A.y >= (A.h - hgt[A.x])
            A.tput(np.ones((A.h, A.w), bool), EMBER[0], glow=1.0)
            A.tput(A.y >= A.h - 1, EMBER[1], glow=1.0)
            A.clip(m)
        else:
            A.tput(np.ones((A.h, A.w), bool), EMBER[2], glow=0.8)
        mc_finish(A, light=False)
        A.done()
    return p


def ember_sprite():
    a = EMB
    body = pet_body("ember", a, [PC(a, (-1.5, -4, -1.5), (3, 4, 3), ember_paint("body"))])
    body.anim = dict(PET_ANIM, amp=1.0, speed=1.1)
    crest = Bone("crest", "root", P(a, 0, -4, 0), cubes=[PC(a, (-1.5, -6, 0), (3, 2, 0), ember_paint("crest")),
                                                         PC(a, (0, -6, -1.5), (0, 2, 3), ember_paint("crest"))],
                 parent="ember", emissive=True)
    arm = Bone("arm_r", "root", P(a, -1.5, -2.5, 0), cubes=[PC(a, (-2.5, -3, -0.5), (1, 1, 1), ember_paint("arm"))],
               anim={"type": "wing", "side": 1, "base": 0, "amp": 25, "speed": 1.2, "fold": 0}, parent="ember")
    return [body, crest] + pet_pair(arm, a)


w3_pet("ember_sprite", "Ember Sprite", "A little living flame with bright eyes that flickers by your shoulder, waving its arms.",
       ember_sprite(), "#ff8a2a")


# ---- Pocket Comet: a glowing star-rock that floats beside you trailing a sparkling tail

COM = (HOVER[0], HOVER[1] - 0.5, HOVER[2])


def comet_paint(part):
    def p(face, cv):
        A = MCArt(face, cv, mc_seed("comet", part, face, tuple(cv.cube.size)))
        if part == "core":
            A.tput(np.ones((A.h, A.w), bool), "#6a6e8a")
            rng = np.random.default_rng(len(face) * 13)
            cr = rng.random((A.h, A.w)) < 0.16
            tw = (0.5 + 0.5 * math.cos(math.tau * cv.phase * 2)) * 0.45 + 0.25
            A.tput(cr, "#9ae0ff", glow=tw)
            if face == "north":
                A.dot([(1, 2), (A.w - 2, 2)], "#ffffff", glow=1.0)
        else:
            u = np.clip((A.x + 0.5) / A.w, 0, 1) if face in ("east", "west", "top", "bottom") else np.zeros((A.h, A.w))
            A.tput(np.ones((A.h, A.w), bool), "#3a8aff", alpha=0.85, glow=0.45)
            A.tput(u < 0.4, "#9ae0ff", glow=0.7)
            rng = np.random.default_rng(int(cv.phase * 16) * 5 + len(face))
            A.dot([(int(x), int(y)) for x, y in zip(rng.integers(0, A.w, 3), rng.integers(0, A.h, 3))], "#ffffff", glow=1.0)
            if face in ("east", "west"):
                A.clip(np.abs(A.y - (A.h - 1) / 2) <= (1 - u) * A.h / 2 + 0.5)
        mc_finish(A, light=part == "core")
        A.done()
    return p


def pocket_comet():
    a = COM
    body = pet_body("comet", a, [PC(a, (-1.5, -4, -1.5), (3, 3, 3), comet_paint("core"))])
    body.anim = dict(PET_ANIM, amp=1.1, speed=0.9)
    tail = Bone("tail", "root", P(a, 0, -2.5, 1.5), cubes=[PC(a, (-1, -3.5, 1.5), (2, 2, 4), comet_paint("tail"))],
                anim={"type": "sway", "amp": 12, "speed": 0.9}, parent="comet", emissive=True)
    return [body, tail]


w3_pet("pocket_comet", "Pocket Comet", "A twinkling star-rock that floats beside you, trailing a sparkling blue tail.",
       pocket_comet(), "#3a8aff")
