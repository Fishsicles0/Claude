# ---------------------------------------------------------------------------------------------- wave 3: trails, kill and win effects
# Particle items (no model): the client draws the shape named by fx "pattern" (trails) or "type" (kill and win effects),
# see CosmeticFx. Each gets a picture of its own shape, drawn like the shipped effect pictures (shapes on a 4x canvas,
# a soft glow, the badge).

W3_THUMB = {}           # kind -> fn(r) -> [(x, y, size, colour index, alpha 0..1, style)] in 0..1 picture coordinates


def w3_thumb(kind):
    def reg(fn):
        W3_THUMB[kind] = fn
        return fn
    return reg


w3_thumb_shipped = thumb_particles


def w3_thumb_particles(kind, colors, size=THUMB):
    if kind not in W3_THUMB:
        return w3_thumb_shipped(kind, colors, size)
    S = THUMB * 4
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    cols = [tuple(int(v * 255) for v in hexc(c)[:3]) for c in colors]
    r = np.random.default_rng(sum(map(ord, kind)) * 13 + 7)
    for x, y, s, ci, a, style in W3_THUMB[kind](r):
        x, y, s = x * S, y * S, s * S
        col = cols[int(ci) % len(cols)] if ci >= 0 else (255, 255, 255)
        al = int(255 * max(0.0, min(1.0, a)))
        if style == "spark":
            d.ellipse((x - s, y - s, x + s, y + s), fill=col + (al,))
            w = max(1, int(s / 2))
            d.line((x - s * 2.6, y, x + s * 2.6, y), fill=col + (int(al * 0.7),), width=w)
            d.line((x, y - s * 2.6, x, y + s * 2.6), fill=col + (int(al * 0.7),), width=w)
        elif style == "heart":
            d.polygon(heart_poly(x, y, s), fill=col + (al,))
        elif style == "print":
            d.ellipse((x - s * 0.6, y - s, x + s * 0.6, y + s * 0.6), fill=col + (al,))
            for k in range(3):
                d.ellipse((x - s * 0.7 + k * s * 0.6 - s * 0.22, y - s * 1.6, x - s * 0.7 + k * s * 0.6 + s * 0.22, y - s * 1.15), fill=col + (al,))
        else:
            d.ellipse((x - s, y - s, x + s, y + s), fill=col + (al,))
    arr = np.asarray(im, np.float32) / 255
    pre = arr[..., :3] * arr[..., 3:4]
    glow = blur(pre, 10) * 0.9 + blur(pre, 28) * 0.7
    pre = pre + glow
    a = np.clip(arr[..., 3] + lum(glow) * (1 - arr[..., 3]), 0, 1)
    rgb = np.where(a[..., None] > 1e-4, pre / np.maximum(a[..., None], 1e-4), 0)
    out = to_image(np.concatenate([np.clip(rgb, 0, 1), a[..., None]], -1), dither=False)
    out = out.convert("RGBa").resize((size, size), Image.LANCZOS).convert("RGBA")
    return badge(out, colors[0], 0.3)


thumb_particles = w3_thumb_particles


# ---- trail pictures: the path runs from the bottom left to the right, the newest end brightest

def _path(t):
    return 0.1 + t * 0.8, 0.78 - math.sin(t * math.pi) * 0.3


@w3_thumb("t_helix")
def _(r):
    out = []
    for arm in range(2):
        for i in range(70):
            t = i / 70
            x, y = _path(t)
            out.append((x, y + math.sin(t * math.tau * 3 + arm * math.pi) * 0.08, 0.008 + t * 0.02, arm, 0.3 + 0.7 * t, "spark"))
    return out


@w3_thumb("t_ribbon")
def _(r):
    out = []
    for i in range(160):
        t = i / 160
        x, y = _path(t)
        out.append((x, y + math.sin(t * math.tau * 2) * 0.05, 0.012 + 0.012 * t, i // 20, 0.3 + 0.7 * t, "dot"))
    return out


@w3_thumb("t_footsteps")
def _(r):
    out = []
    for i in range(8):
        t = i / 7
        x, y = 0.15 + t * 0.7, 0.72 - t * 0.38 + (0.05 if i % 2 else -0.05)
        out.append((x, y, 0.035, i, 0.35 + 0.65 * t, "print"))
    return out


@w3_thumb("t_rings")
def _(r):
    out = []
    for k in range(5):
        t = k / 4
        cx, cy = _path(t)
        for i in range(24):
            a = i / 24 * math.tau
            out.append((cx + math.cos(a) * 0.08, cy + math.sin(a) * 0.035, 0.008 + t * 0.008, k, 0.35 + 0.65 * t, "spark"))
    return out


@w3_thumb("t_zigzag")
def _(r):
    out = []
    for i in range(90):
        t = i / 90
        x, y = _path(t)
        z = abs(((t * 6) % 2) - 1) * 2 - 1
        out.append((x, y + z * 0.07, 0.01 + t * 0.012, i // 15, 0.3 + 0.7 * t, "spark"))
    return out


@w3_thumb("t_comet")
def _(r):
    out = []
    for i in range(80):
        t = i / 80
        x, y = _path(t)
        out.append((x + r.normal(0, 0.02 * (1 - t)), y + r.normal(0, 0.03 * (1 - t)), 0.006 + t ** 2 * 0.05, int((1 - t) * 3), 0.2 + 0.8 * t, "dot"))
    return out


# ---- kill and win pictures

@w3_thumb("k_ring")
def _(r):
    out = []
    for rr, a0 in ((0.36, 1.0), (0.22, 0.7)):
        for i in range(48):
            a = i / 48 * math.tau
            out.append((0.5 + math.cos(a) * rr, 0.62 + math.sin(a) * rr * 0.35, 0.012, i % 3, a0, "spark"))
    return out


@w3_thumb("k_pillar")
def _(r):
    out = [(0.5 + r.normal(0, 0.03), 0.9 - r.random() * 0.62, 0.01 + r.random() * 0.012, i % 3, 0.8, "spark") for i in range(70)]
    for i in range(30):
        a = i / 30 * math.tau
        out.append((0.5 + math.cos(a) * 0.16, 0.22 + math.sin(a) * 0.16, 0.01, i % 3, 1.0, "spark"))
    return out


@w3_thumb("k_vortex")
def _(r):
    out = []
    for i in range(110):
        t = i / 110
        a = t * math.tau * 3
        rad = 0.36 * (1 - t) + 0.04
        out.append((0.5 + math.cos(a) * rad, 0.85 - t * 0.5 + math.sin(a) * rad * 0.3, 0.008 + 0.01 * t, i % 3, 0.4 + 0.6 * t, "spark"))
    return out


@w3_thumb("k_rain")
def _(r):
    out = [(0.5 + r.normal(0, 0.14), 0.16 + r.normal(0, 0.03), 0.04, 0, 0.35, "dot") for _ in range(16)]
    for i in range(60):
        x, y = 0.5 + r.normal(0, 0.15), 0.25 + r.random() * 0.62
        for k in range(3):
            out.append((x, y + k * 0.02, 0.008, 1 + i % 2, 0.9 - k * 0.25, "dot"))
    return out


@w3_thumb("k_heart")
def _(r):
    return [(0.5, 0.5, 0.3, 0, 1.0, "heart")] + [(0.5 + r.normal(0, 0.25), 0.5 + r.normal(0, 0.25), 0.008 + r.random() * 0.01,
                                                  1, 0.9, "spark") for _ in range(24)]


def _poly_pts(pts, n, s=0.011, ci=0):
    out = []
    for k in range(len(pts) - 1):
        (x0, y0), (x1, y1) = pts[k], pts[k + 1]
        for i in range(n):
            f = i / n
            out.append((x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, s, ci + k, 1.0, "spark"))
    return out


@w3_thumb("k_star")
def _(r):
    pts = []
    for k in range(11):
        a = k * math.pi / 5 - math.pi / 2
        rr = 0.36 if k % 2 == 0 else 0.15
        pts.append((0.5 + math.cos(a) * rr, 0.52 + math.sin(a) * rr))
    return _poly_pts(pts, 8)


@w3_thumb("k_diamond")
def _(r):
    return _poly_pts([(0.5, 0.14), (0.8, 0.5), (0.5, 0.88), (0.2, 0.5), (0.5, 0.14)], 16)


@w3_thumb("k_swords")
def _(r):
    out = _poly_pts([(0.2, 0.2), (0.75, 0.75)], 30, 0.012, 0) + _poly_pts([(0.8, 0.2), (0.25, 0.75)], 30, 0.012, 1)
    out += _poly_pts([(0.62, 0.78), (0.82, 0.58)], 8, 0.012, 2) + _poly_pts([(0.38, 0.78), (0.18, 0.58)], 8, 0.012, 2)
    return out


@w3_thumb("k_lightning")
def _(r):
    pts, x = [], 0.45
    for k in range(9):
        pts.append((x, 0.08 + k * 0.1))
        x += r.normal(0, 0.07)
    pts.append((0.5, 0.9))
    out = _poly_pts(pts, 8, 0.012, 0)
    out = [(a, b, s, 0, al, st) for a, b, s, ci, al, st in out]
    return out + [(0.5 + r.normal(0, 0.1), 0.88 - r.random() * 0.1, 0.01, 1, 0.9, "spark") for _ in range(20)]


@w3_thumb("k_fountain")
def _(r):
    out = []
    for i in range(110):
        vx, vy = r.normal(0, 0.18), 0.9 + r.random() * 0.3
        t = r.random() * 1.6
        out.append((0.5 + vx * t * 0.5, 0.9 - (vy * t - 0.55 * t * t) * 0.6, 0.008 + 0.008 * r.random(), i % 3, 0.9, "spark"))
    return out


@w3_thumb("k_nova")
def _(r):
    out = []
    for i in range(90):
        y = 1 - 2 * (i + 0.5) / 90
        rr = math.sqrt(1 - y * y)
        a = i * 2.39996
        out.append((0.5 + math.cos(a) * rr * 0.34, 0.5 + y * 0.34, 0.01 + 0.008 * (math.sin(a) * rr + 1), i % 3, 0.6 + 0.4 * math.sin(a) * rr, "spark"))
    return out + [(0.5, 0.5, 0.05, -1, 1.0, "spark")]


@w3_thumb("w_fireworks")
def _(r):
    out = []
    for k, (cx, cy, R) in enumerate(((0.3, 0.3, 0.17), (0.7, 0.24, 0.2), (0.55, 0.58, 0.14))):
        for i in range(40):
            a = i / 40 * math.tau
            for f in (0.5, 0.8, 1.0):
                out.append((cx + math.cos(a) * R * f, cy + math.sin(a) * R * f + f * f * 0.02, 0.004 + f * 0.007, k, 0.3 + 0.7 * f, "spark" if f == 1 else "dot"))
    return out


@w3_thumb("w_crown")
def _(r):
    out = []
    for i in range(36):
        a = i / 36 * math.tau
        up = 0.08 if i % 6 == 0 else 0
        out.append((0.5 + math.cos(a) * 0.32, 0.5 + math.sin(a) * 0.1 - up, 0.014, i % 2, 0.6 + 0.4 * (math.sin(a) > 0), "spark"))
    return out + [(0.5 + r.normal(0, 0.2), 0.35 - r.random() * 0.25, 0.008, 0, 0.8, "spark") for _ in range(18)]


@w3_thumb("w_aurora")
def _(r):
    out = []
    for i in range(240):
        x = r.random()
        wave = math.sin(x * 9) * 0.06
        y = 0.3 + wave + r.random() * 0.4
        out.append((0.06 + x * 0.88, y, 0.012, int((y - 0.24) / 0.5 * 3), 0.5, "dot"))
    return out


@w3_thumb("w_rings")
def _(r):
    out = []
    for k in range(4):
        cy = 0.85 - k * 0.2
        for i in range(30):
            a = i / 30 * math.tau
            out.append((0.5 + math.cos(a) * 0.3, cy + math.sin(a) * 0.07, 0.011, k, 1 - k * 0.15, "spark"))
    return out


@w3_thumb("w_meteor")
def _(r):
    out = []
    for k, (lx, ly) in enumerate(((0.25, 0.85), (0.6, 0.8), (0.82, 0.9))):
        for i in range(18):
            f = i / 17
            out.append((lx - 0.25 * (1 - f), ly - 0.65 * (1 - f), 0.005 + f * 0.02, 0 if f > 0.85 else k + 1, 0.3 + 0.7 * f, "dot"))
        out += [(lx + math.cos(a) * 0.06, ly - abs(math.sin(a)) * 0.05, 0.008, k, 0.9, "spark") for a in np.linspace(0, math.pi, 7)]
    return out


@w3_thumb("w_orbit")
def _(r):
    out = []
    for k in range(3):
        for i in range(60):
            t = i / 60
            a = t * math.tau * 1.5 + k * math.tau / 3
            out.append((0.5 + math.cos(a) * 0.3, 0.88 - t * 0.7 + math.sin(a) * 0.06, 0.005 + t * 0.012, k, 0.25 + 0.75 * t, "spark"))
    return out


# ---- the items

def w3_trail(id, name, desc, fx, thumb):
    item(id, name, "TRAIL", "SPECIAL", 0, desc, fx=dict({"type": "trail", "particle": "soft"}, **fx), thumb=thumb)


def w3_kill(id, name, desc, fx, thumb):
    item(id, name, "KILL_EFFECT", "SPECIAL", 0, desc, fx=dict({"particle": "soft"}, **fx), thumb=thumb)


def w3_win(id, name, desc, fx, thumb):
    item(id, name, "WIN_EFFECT", "SPECIAL", 0, desc, fx=dict({"particle": "soft"}, **fx), thumb=thumb)


SOFT = {"size": 0.7, "life": 1.1, "fade": 0.3, "sizeEnd": 0.25, "gravity": 0.0}

w3_trail("dna_trail", "Double Helix Trail", "Two strands of light, cyan and magenta, twist round each other behind you.",
         dict(SOFT, pattern="helix", colors=["#3AF0FF", "#FF3AD8"], each=True, rate=14), "t_helix")
w3_trail("rainbow_ribbon", "Rainbow Ribbon", "A long ribbon of rainbow light streams and waves behind you as you run.",
         dict(SOFT, pattern="ribbon", colors=["#FF3A4A", "#FF8A2A", "#FFD83A", "#4AD86A", "#3AA8FF", "#7A5AFF"], each=True, rate=16, life=1.4),
         "t_ribbon")
w3_trail("glowing_footprints", "Glowing Footprints", "Every step leaves a glowing cyan footprint that slowly fades.",
         dict(SOFT, pattern="footsteps", colors=["#9AF8FF", "#3AC8E0"], rate=6, life=2.4, sizeEnd=0.6, size=0.6), "t_footsteps")
w3_trail("portal_rings", "Portal Rings", "Violet rings of light hang in the air along your path like a tunnel.",
         dict(SOFT, pattern="rings", colors=["#E0C0FF", "#B07AFF", "#5A2AD0"], rate=10, life=1.3), "t_rings")
w3_trail("lightning_trail", "Lightning Trail", "A crackling yellow zigzag of electricity follows you.",
         dict(SOFT, pattern="zigzag", colors=["#FFFFFF", "#FFF08A", "#FFC83A"], rate=14, life=0.7, size=0.55), "t_zigzag")
w3_trail("comet_tail", "Comet Tail", "You leave a blazing comet tail, white hot at your feet, burning out to blue.",
         dict(SOFT, pattern="comet", colors=["#FFFFFF", "#9ADFFF", "#3A6AFF"], rate=16, life=1.0, size=0.9), "t_comet")
w3_trail("inferno_trail", "Inferno Trail", "Flames roar up from your path in a twisting helix of fire.",
         dict(SOFT, pattern="helix", colors=["#FFF4B0", "#FFA82A", "#FF4A12"], rate=14, gravity=-0.4), "t_helix")
w3_trail("sakura_ribbon", "Sakura Ribbon", "A ribbon of pink cherry-blossom light ripples behind you.",
         dict(SOFT, pattern="ribbon", colors=["#FFE0EC", "#FFB0CC", "#FF7AA8"], rate=12, life=1.5, gravity=0.05), "t_ribbon")
w3_trail("frost_steps", "Frost Steps", "Each step leaves a print of frost that glitters and melts away.",
         dict(SOFT, pattern="footsteps", colors=["#FFFFFF", "#B0E8FF"], rate=6, life=2.6, size=0.6, sizeEnd=0.5), "t_footsteps")
w3_trail("toxic_trail", "Toxic Trail", "Bubbling green ooze zigzags behind you, glowing as it drips.",
         dict(SOFT, pattern="zigzag", colors=["#CCFF8A", "#7AFF3A", "#2A8A1A"], rate=12, life=1.0, gravity=0.3), "t_zigzag")
w3_trail("starfall_trail", "Starfall Trail", "A tail of falling golden stars streams out behind you.",
         dict(SOFT, pattern="comet", colors=["#FFFFFF", "#FFE08A", "#FFA82A"], rate=14, life=1.2, gravity=0.3), "t_comet")
w3_trail("void_rings", "Void Rings", "Black-violet rings of shadow ripple out along your path.",
         dict(SOFT, pattern="rings", colors=["#C08AFF", "#5A2AA8", "#1A0A30"], rate=10, life=1.4), "t_rings")

KF = {"size": 0.8, "life": 1.2, "fade": 0.25, "sizeEnd": 0.25, "gravity": 0.0}

w3_kill("shockwave", "Shockwave", "Two rings of white-blue force blast out along the ground where they fell.",
        dict(KF, type="ring", colors=["#FFFFFF", "#9ADFFF", "#3A8AFF"], count=48), "k_ring")
w3_kill("ascension", "Ascension", "A pillar of golden light shoots into the sky where they fell, flaring at the top.",
        dict(KF, type="pillar", colors=["#FFFFFF", "#FFE08A", "#FFB03A"], count=40), "k_pillar")
w3_kill("supernova", "Supernova", "Your opponent explodes into a perfect sphere of blazing light.",
        dict(KF, type="nova", colors=["#FFFFFF", "#FFD23A", "#FF6A12"], count=80, size=0.9), "k_nova")
w3_kill("black_hole", "Black Hole", "A violet whirlpool winds in round where they fell, then bursts outwards.",
        dict(KF, type="vortex", colors=["#E0C0FF", "#9A5AFF", "#3A1A7A"], count=40), "k_vortex")
w3_kill("storm_cloud", "Storm Cloud", "A little storm cloud rains down on the spot where they fell.",
        dict(KF, type="rain", colors=["#C8E4FF", "#7AB8FF", "#3A7AD8"], count=30, gravity=0.4, size=0.5), "k_rain")
w3_kill("broken_heart", "Love Letter", "A big glowing heart appears where they fell, then beats once more.",
        dict(KF, type="shape", shape="heart", colors=["#FF4A6A", "#FFB0C0"], count=60, life=1.4), "k_heart")
w3_kill("star_strike", "Star Strike", "A five-pointed star of golden light stands where they fell.",
        dict(KF, type="shape", shape="star", colors=["#FFF4B0", "#FFD23A"], count=60, life=1.4), "k_star")
w3_kill("diamond_drop", "Diamond Drop", "A sparkling cyan diamond outline glitters where they fell.",
        dict(KF, type="shape", shape="diamond", colors=["#FFFFFF", "#7AF0FF"], count=56, life=1.4), "k_diamond")
w3_kill("crossed_blades", "Crossed Blades", "Two crossed swords of red light mark where your opponent fell.",
        dict(KF, type="shape", shape="swords", colors=["#FFB0A0", "#FF3A3A"], count=64, life=1.4), "k_swords")
w3_kill("thunderstrike", "Thunderstrike", "A bolt of lightning strikes twice where they fell, scattering sparks.",
        dict(KF, type="lightning", colors=["#FFFFFF", "#B0D8FF"], count=30, size=0.6, life=0.6), "k_lightning")
w3_kill("soul_fountain", "Soul Fountain", "A fountain of blue soul-light sprays up from where they fell and falls back.",
        dict(KF, type="fountain", colors=["#E8FFFF", "#7AE0FF", "#3A7AFF"], count=40, gravity=0.8), "k_fountain")
w3_kill("ember_nova", "Ember Nova", "A sphere of hot embers bursts out and drifts down like ash.",
        dict(KF, type="nova", colors=["#FFF0A8", "#FF7A2A", "#8A1A0A"], count=70, gravity=0.5, life=1.6), "k_nova")

WF = {"size": 0.8, "life": 1.4, "fade": 0.25, "sizeEnd": 0.25, "gravity": 0.0}

w3_win("grand_finale", "Grand Finale", "Five firework shells rocket up round you and burst in turn, red, gold and blue.",
       dict(WF, type="fireworks", colors=["#FF4A5A", "#FFD23A", "#4A8AFF", "#5AE07A", "#FF7AE0"], count=60, gravity=0.3), "w_fireworks")
w3_win("champion_crown", "Champion's Crown", "A crown of golden light turns over your head, sparks rising off it.",
       dict(WF, type="crown", colors=["#FFF4B0", "#FFD23A"], count=30, life=0.6), "w_crown")
w3_win("northern_lights", "Northern Lights", "A rippling curtain of green and violet aurora hangs in a ring around you.",
       dict(WF, type="aurora", colors=["#3AFFA8", "#3AD8FF", "#9A5AFF"], count=40, life=1.8, size=1.0), "w_aurora")
w3_win("ascending_rings", "Ascending Rings", "Ring after ring of light rises from your feet into the sky.",
       dict(WF, type="rings", colors=["#FFFFFF", "#9ADFFF", "#B07AFF", "#FF9AD8"], count=40, life=1.6), "w_rings")
w3_win("meteor_shower_win", "Meteor Storm", "Blazing meteors streak down all round you and burst where they land.",
       dict(WF, type="meteor", colors=["#FFFFFF", "#FFA82A", "#FF4A12"], count=40), "w_meteor")
w3_win("comet_orbit", "Comet Orbit", "Three comets circle you, climbing higher and higher, then burst at the top.",
       dict(WF, type="orbit", colors=["#3AF0FF", "#FF3AD8", "#FFD23A"], count=60), "w_orbit")
w3_win("heavens_pillar", "Heaven's Pillar", "A column of white light blasts up from you into the sky and flares.",
       dict(WF, type="pillar", colors=["#FFFFFF", "#E0F0FF", "#9AC8FF"], count=50), "k_pillar")
w3_win("golden_vortex", "Golden Vortex", "A whirlwind of gold winds up around you and bursts into sparks.",
       dict(WF, type="vortex", colors=["#FFF4B0", "#FFD23A", "#C8901A"], count=50), "k_vortex")
w3_win("victory_star", "Victory Star", "A giant star of light shines out above you.",
       dict(WF, type="shape", shape="star", colors=["#FFFFFF", "#FFE08A"], count=80, life=1.8), "k_star")
w3_win("rainbow_fireworks", "Rainbow Fireworks", "A show of rainbow fireworks bursts in the sky around you.",
       dict(WF, type="fireworks", colors=["#FF3A4A", "#FF8A2A", "#FFD83A", "#4AD86A", "#3AA8FF", "#B07AFF"], count=70, gravity=0.3),
       "w_fireworks")
w3_win("frost_aurora", "Frost Aurora", "An icy curtain of blue and white light shimmers around you.",
       dict(WF, type="aurora", colors=["#FFFFFF", "#B0E8FF", "#3A8AD0"], count=40, life=1.8, size=1.0), "w_aurora")
w3_win("dragon_rings", "Dragon Rings", "Rings of fire climb from your feet one after another.",
       dict(WF, type="rings", colors=["#FFF4B0", "#FFA82A", "#FF4A12"], count=40, life=1.6, gravity=-0.2), "w_rings")
