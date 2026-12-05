# ---------------------------------------------------------------------------------------------- wave 3: emotes
# Keyframes [seconds, pitch, yaw, roll] per model part ("offset" is [seconds, x, y, z] in pixels, y up negative), the
# same format as the emotes above, most with their own particles (EmoteFx shapes: rise, ring, orbit, toss, puff, impact).


def w3_emote(id, name, desc, length, loop, parts, pose, glow, fx=None, fx_pic=None, root=None, offset=None, yaw=-26, pitch=6):
    view = {"gm": True, "pose": pose, "yaw": yaw, "pitch": pitch, "glow": glow}
    if root:
        view["root"] = root
    if offset:
        view["offset"] = offset
    if fx_pic:
        view["fx_pic"] = fx_pic
    item(id, name, "EMOTE", "SPECIAL", 0, desc, emote={"length": length, "loop": loop, "parts": parts}, fx=fx, view=view,
         thumb="emote")


def _alt(t0, step, n, a, b):
    """n keyframes from t0, `step` apart, alternating between a and b ([pitch, yaw, roll])."""
    return [[round(t0 + k * step, 3)] + (a if k % 2 == 0 else b) for k in range(n)]


SPARKS = lambda col: (lambda: [((-11, -14, -3), 3.2, GM_SPARK, col), ((10, -12, -3), 2.6, GM_SPARK, col),
                               ((12, -2, -2), 2.0, GM_SPARK, col)])
NOTES = lambda: [((-12, -13, -2), 3.6, GM_NOTE, "#ff6ad8"), ((10, -9, -3), 3.0, GM_NOTE, "#6ae0ff"), ((11, 3, -1), 2.6, GM_NOTE, "#ffd23a")]

w3_emote("dab", "Dab", "Drop your head into your elbow and fling the other arm out. Classic.", 1.6, False,
         {"rightArm": [[0, 0, 0, 0], [0.2, -120, 0, -60], [1.3, -120, 0, -60], [1.6, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.2, -100, 0, 80], [1.3, -100, 0, 80], [1.6, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.2, 30, -30, 20], [1.3, 30, -30, 20], [1.6, 0, 0, 0]]},
         {"rightArm": (-120, 0, -60), "leftArm": (-100, 0, 80), "head": (30, -30, 20)}, "#3ad8ff",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#FFFFFF", "#3AD8FF"], "rate": 10, "height": 1.6,
             "size": 0.4, "sizeEnd": 0.05, "life": 0.5, "from": 0.18, "to": 0.4},
         fx_pic=SPARKS("#3ad8ff"))

w3_emote("floss", "Floss", "Swing your arms back and forth past your hips while they sway the other way.", 1.0, True,
         {"rightArm": _alt(0, 0.25, 5, [20, 0, 25], [-20, 0, -15]),
          "leftArm": _alt(0, 0.25, 5, [-20, 0, 15], [20, 0, -25]),
          "body": _alt(0, 0.25, 5, [0, 0, -6], [0, 0, 6]),
          "rightLeg": _alt(0, 0.25, 5, [0, 0, 6], [0, 0, -2]),
          "leftLeg": _alt(0, 0.25, 5, [0, 0, 2], [0, 0, -6])},
         {"rightArm": (20, 0, 25), "leftArm": (-20, 0, 15), "body": (0, 0, -6)}, "#5ae07a",
         fx={"type": "aura", "shape": "rise", "particle": "note", "colors": ["#FFFFFF"], "rate": 3, "radius": 0.9, "height": 2.0},
         fx_pic=NOTES)

w3_emote("robot", "Robot", "Jerky robot dance moves: stiff arms snapping into place, head clicking round.", 2.0, True,
         {"rightArm": [[0, -90, 0, 0], [0.24, -90, 0, 0], [0.25, 0, 0, 0], [0.49, 0, 0, 0], [0.5, -90, 0, -90], [0.99, -90, 0, -90],
                       [1.0, -180, 0, 0], [1.49, -180, 0, 0], [1.5, -90, 0, 0], [2.0, -90, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.24, 0, 0, 0], [0.25, -90, 0, 0], [0.49, -90, 0, 0], [0.5, -90, 0, 90], [0.99, -90, 0, 90],
                      [1.0, 0, 0, 0], [1.49, 0, 0, 0], [1.5, -180, 0, 0], [2.0, -180, 0, 0]],
          "head": [[0, 0, 0, 0], [0.49, 0, 0, 0], [0.5, 0, 45, 0], [0.99, 0, 45, 0], [1.0, 0, -45, 0], [1.49, 0, -45, 0],
                   [1.5, 0, 0, 0], [2.0, 0, 0, 0]]},
         {"rightArm": (-90, 0, -90), "leftArm": (-90, 0, 90), "head": (0, 45, 0)}, "#9aa0ae",
         fx={"type": "aura", "shape": "puff", "particle": "spark", "colors": ["#FFFFFF"], "rate": 4, "height": 1.5},
         fx_pic=SPARKS("#9ae0ff"))

w3_emote("jumping_jacks", "Jumping Jacks", "Warm up with a quick set of jumping jacks.", 0.8, True,
         {"offset": [[0, 0, 0, 0], [0.2, 0, -4, 0], [0.4, 0, 0, 0], [0.6, 0, -4, 0], [0.8, 0, 0, 0]],
          "rightArm": [[0, 0, 0, 10], [0.4, 0, 0, 170], [0.8, 0, 0, 10]],
          "leftArm": [[0, 0, 0, -10], [0.4, 0, 0, -170], [0.8, 0, 0, -10]],
          "rightLeg": [[0, 0, 0, 2], [0.4, 0, 0, 22], [0.8, 0, 0, 2]],
          "leftLeg": [[0, 0, 0, -2], [0.4, 0, 0, -22], [0.8, 0, 0, -2]]},
         {"rightArm": (0, 0, 170), "leftArm": (0, 0, -170), "rightLeg": (0, 0, 22), "leftLeg": (0, 0, -22)}, "#ffb03a",
         offset=(0, -4, 0), fx={"type": "burst", "shape": "impact", "particle": "poof", "colors": ["#D8CCB8"], "count": 6, "at": 0.4})

w3_emote("spin_move", "Spin Move", "Throw your arms out and spin round on the spot in a blur of light.", 1.6, False,
         {"root": [[0, 0, 0, 0], [0.2, 0, 0, 0], [0.6, 0, 180, 0], [1.0, 0, 360, 0], [1.6, 0, 360, 0]],
          "rightArm": [[0, 0, 0, 0], [0.2, 0, 0, 80], [1.0, 0, 0, 80], [1.6, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.2, 0, 0, -80], [1.0, 0, 0, -80], [1.6, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.2, -10, 0, 0], [1.0, -10, 0, 0], [1.6, 0, 0, 0]]},
         {"rightArm": (0, 0, 80), "leftArm": (0, 0, -80), "head": (-10, 0, 0)}, "#b07aff", root=(0, 40, 0),
         fx={"type": "spiral", "shape": "orbit", "particle": "soft", "colors": ["#E0C0FF", "#B07AFF"], "rate": 14, "radius": 1.0,
             "height": 1.2, "size": 0.5, "sizeEnd": 0.1, "life": 0.6, "from": 0.2, "to": 1.0},
         fx_pic=lambda: [(p, 2.6, GM_SPARK, "#b07aff") for p in gm_ring(10, 12, 6, 0.1, 21)])

w3_emote("backflip", "Backflip", "Crouch, spring up and flip backwards, landing it clean.", 1.8, False,
         {"offset": [[0, 0, 0, 0], [0.3, 0, 4, 0], [0.55, 0, -12, 0], [0.8, 0, -16, 0], [1.05, 0, -10, 0], [1.3, 0, 3, 0], [1.8, 0, 0, 0]],
          "root": [[0, 0, 0, 0], [0.4, 0, 0, 0], [1.2, -360, 0, 0], [1.8, -360, 0, 0]],
          "rightArm": [[0, 0, 0, 0], [0.3, 40, 0, 0], [0.55, -170, 0, 10], [1.2, -60, 0, 10], [1.8, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.3, 40, 0, 0], [0.55, -170, 0, -10], [1.2, -60, 0, -10], [1.8, 0, 0, 0]],
          "rightLeg": [[0, 0, 0, 0], [0.3, -40, 0, 0], [0.8, -90, 0, 0], [1.2, -20, 0, 0], [1.8, 0, 0, 0]],
          "leftLeg": [[0, 0, 0, 0], [0.3, -40, 0, 0], [0.8, -90, 0, 0], [1.2, -20, 0, 0], [1.8, 0, 0, 0]]},
         {"rightArm": (-170, 0, 10), "leftArm": (-170, 0, -10), "rightLeg": (-30, 0, 0), "leftLeg": (-30, 0, 0)}, "#5ad8ff",
         root=(-60, 0, 0), offset=(0, -10, 0),
         fx={"type": "burst", "shape": "impact", "particle": "poof", "colors": ["#D8CCB8"], "count": 16, "at": 1.3})

w3_emote("air_guitar", "Air Guitar", "Shred an invisible guitar with a windmill strum and a head bang.", 2.0, True,
         {"rightArm": [[0, -40, -30, 0], [0.25, -10, -30, 0], [0.5, -40, -30, 0], [0.75, -10, -30, 0], [1.0, -200, 0, -10],
                       [1.25, -40, -30, 0], [1.5, -10, -30, 0], [1.75, -40, -30, 0], [2.0, -40, -30, 0]],
          "leftArm": [[0, -60, 40, 0], [2.0, -60, 40, 0]],
          "head": _alt(0, 0.25, 9, [20, 0, 0], [-10, 0, 0]),
          "rightLeg": [[0, -20, 0, 6], [2.0, -20, 0, 6]]},
         {"rightArm": (-40, -30, 0), "leftArm": (-60, 40, 0), "head": (20, 0, 0), "rightLeg": (-20, 0, 6)}, "#ff6ad8",
         fx={"type": "aura", "shape": "rise", "particle": "note", "colors": ["#FFFFFF"], "rate": 5, "radius": 0.9, "height": 2.0},
         fx_pic=NOTES)

w3_emote("shadow_boxing", "Shadow Boxing", "Bob and weave, throwing quick jabs at the air.", 1.2, True,
         {"rightArm": [[0, -80, -20, 0], [0.15, -90, 0, 0], [0.3, -80, -20, 0], [0.9, -80, -20, 0], [1.05, -90, 0, 0], [1.2, -80, -20, 0]],
          "leftArm": [[0, -80, 20, 0], [0.45, -80, 20, 0], [0.6, -90, 0, 0], [0.75, -80, 20, 0], [1.2, -80, 20, 0]],
          "body": _alt(0, 0.3, 5, [0, -10, 0], [0, 10, 0]),
          "offset": _alt(0, 0.3, 5, [0, 0, 0], [0, 1, 0]),
          "head": [[0, 8, 0, 0], [1.2, 8, 0, 0]]},
         {"rightArm": (-90, 0, 0), "leftArm": (-80, 20, 0), "body": (0, -10, 0), "head": (8, 0, 0)}, "#ff3a4a",
         fx={"type": "aura", "shape": "toss", "particle": "poof", "colors": ["#FFFFFF"], "rate": 6, "height": 1.4})

w3_emote("cheer", "Cheer", "Jump up and down with both arms in the air while confetti flies.", 1.0, True,
         {"offset": [[0, 0, 0, 0], [0.25, 0, -5, 0], [0.5, 0, 0, 0], [0.75, 0, -5, 0], [1.0, 0, 0, 0]],
          "rightArm": _alt(0, 0.25, 5, [-170, 0, -20], [-150, 0, -30]),
          "leftArm": _alt(0, 0.25, 5, [-170, 0, 20], [-150, 0, 30]),
          "head": [[0, -15, 0, 0], [1.0, -15, 0, 0]]},
         {"rightArm": (-165, 0, -25), "leftArm": (-165, 0, 25), "head": (-15, 0, 0)}, "#ffd23a", offset=(0, -5, 0),
         fx={"type": "aura", "shape": "toss", "particle": "soft", "colors": ["#FF4A8A", "#FFD23A", "#3AC8FF", "#5AE07A"], "each": True,
             "rate": 12, "height": 2.2, "size": 0.35, "sizeEnd": 0.3, "life": 1.2, "gravity": 0.6},
         fx_pic=SPARKS("#ffd23a"))

w3_emote("sleepy", "Sleepy", "Yawn, stretch and nod off standing up.", 4.0, True,
         {"rightArm": [[0, 0, 0, 0], [0.5, -170, 0, -10], [1.2, -170, 0, -10], [1.6, 0, 0, 0], [4.0, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.5, -170, 0, 10], [1.2, -170, 0, 10], [1.6, 0, 0, 0], [4.0, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.5, -25, 0, 0], [1.2, -25, 0, 0], [1.8, 35, 0, 8], [2.8, 40, 0, 10], [3.2, 10, 0, 0],
                   [3.5, 38, 0, 8], [4.0, 0, 0, 0]]},
         {"rightArm": (0, 0, 0), "leftArm": (0, 0, 0), "head": (38, 0, 8)}, "#7a8aff",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#E0E8FF", "#9AA8FF"], "rate": 2, "height": 2.0,
             "size": 0.6, "sizeEnd": 0.9, "life": 2.0, "gravity": -0.1, "from": 1.8},
         fx_pic=lambda: [((-7, -16, -4), 3.0, GM_PUFF, "matte"), ((-10, -21, -4), 2.2, GM_PUFF, "matte")])

w3_emote("headbang", "Headbang", "Bang your head to the beat, fists pumping.", 1.0, True,
         {"head": _alt(0, 0.125, 9, [30, 0, 0], [-15, 0, 0]),
          "body": _alt(0, 0.125, 9, [8, 0, 0], [0, 0, 0]),
          "rightArm": _alt(0, 0.25, 5, [-150, 0, -10], [-110, 0, -10]),
          "leftArm": _alt(0, 0.25, 5, [-110, 0, 10], [-150, 0, 10])},
         {"head": (30, 0, 0), "rightArm": (-150, 0, -10), "leftArm": (-110, 0, 10)}, "#ff3a4a",
         fx={"type": "aura", "shape": "rise", "particle": "note", "colors": ["#FFFFFF"], "rate": 4, "radius": 0.9, "height": 2.0},
         fx_pic=NOTES)

w3_emote("spellcast", "Spellcast", "Raise your hands and channel a swirl of glowing magic.", 2.4, True,
         {"rightArm": [[0, 0, 0, 0], [0.4, -110, 0, 28], [1.4, -125, 0, 34], [2.4, -110, 0, 28]],
          "leftArm": [[0, 0, 0, 0], [0.4, -110, 0, -28], [1.4, -125, 0, -34], [2.4, -110, 0, -28]],
          "head": [[0, 0, 0, 0], [0.4, -10, 0, 0], [2.4, -10, 0, 0]],
          "offset": [[0, 0, 0, 0], [0.4, 0, -2, 0], [1.4, 0, -4, 0], [2.4, 0, -2, 0]]},
         {"rightArm": (-118, 0, 30), "leftArm": (-118, 0, -30), "head": (-10, 0, 0)}, "#b07aff", offset=(0, -3, 0),
         fx={"type": "spiral", "shape": "orbit", "particle": "enchant", "colors": ["#C08AFF"], "rate": 14, "radius": 1.0,
             "height": 1.3, "from": 0.4},
         fx_pic=lambda: [(p, 3.0, gm_rune(k, "#c08aff"), None) for k, p in enumerate(gm_ring(8, 12, 8, 0.12, 25))])

w3_emote("thinking", "Thinking", "Hand on your chin, head tilted, deep in thought.", 3.0, True,
         {"rightArm": [[0, 0, 0, 0], [0.4, -125, -40, 0], [3.0, -125, -40, 0]],
          "leftArm": [[0, 0, 0, 0], [0.4, -40, 40, 0], [3.0, -40, 40, 0]],
          "head": [[0, 0, 0, 0], [0.4, -8, 0, 12], [1.6, -8, 10, 14], [3.0, -8, 0, 12]]},
         {"rightArm": (-125, -40, 0), "leftArm": (-40, 40, 0), "head": (-8, 0, 12)}, "#ffd23a",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#FFFFFF", "#FFE08A"], "rate": 1.5, "height": 2.2,
             "size": 0.4, "sizeEnd": 0.6, "life": 1.6, "gravity": -0.1})

w3_emote("fist_pump", "Fist Pump", "Yes! Pump your fist in the air, again and again.", 1.2, False,
         {"rightArm": [[0, 0, 0, 0], [0.2, -160, 0, -10], [0.4, -110, 0, -10], [0.6, -170, 0, -10], [0.8, -110, 0, -10],
                       [1.0, -170, 0, -10], [1.2, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.2, -15, 0, 0], [1.0, -15, 0, 0], [1.2, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.2, 20, 0, -15], [1.0, 20, 0, -15], [1.2, 0, 0, 0]]},
         {"rightArm": (-170, 0, -10), "leftArm": (20, 0, -15), "head": (-15, 0, 0)}, "#ffb03a",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#FFF4B0", "#FFB03A"], "rate": 10, "height": 2.4,
             "size": 0.4, "sizeEnd": 0.05, "life": 0.5, "from": 0.15, "to": 1.0},
         fx_pic=SPARKS("#ffb03a"))

w3_emote("knights_oath", "Knight's Oath", "Kneel on one knee, fist to your heart, and bow your head.", 3.0, False,
         {"offset": [[0, 0, 0, 0], [0.5, 0, 7, 0], [2.5, 0, 7, 0], [3.0, 0, 0, 0]],
          "rightLeg": [[0, 0, 0, 0], [0.5, -78, 8, 0], [2.5, -78, 8, 0], [3.0, 0, 0, 0]],
          "leftLeg": [[0, 0, 0, 0], [0.5, 62, 0, 0], [2.5, 62, 0, 0], [3.0, 0, 0, 0]],
          "rightArm": [[0, 0, 0, 0], [0.5, -70, -45, 0], [2.5, -70, -45, 0], [3.0, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.5, -20, 0, -10], [2.5, -20, 0, -10], [3.0, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.5, 30, 0, 0], [2.5, 30, 0, 0], [3.0, 0, 0, 0]]},
         {"rightLeg": (-78, 8, 0), "leftLeg": (62, 0, 0), "rightArm": (-70, -45, 0), "leftArm": (-20, 0, -10), "head": (30, 0, 0)},
         "#ffd27a", offset=(0, 7, 0), yaw=-60, pitch=12,
         fx={"type": "aura", "shape": "ring", "particle": "soft", "colors": ["#FFF4D0", "#FFD27A"], "rate": 8, "radius": 0.9,
             "size": 0.4, "sizeEnd": 0.1, "life": 1.2, "gravity": -0.2, "from": 0.5, "to": 2.5},
         fx_pic=lambda: [(p, 2.6, GM_SPARK, "#ffd27a") for p in gm_ring(10, 11, 22.6, 0.08, 27)])

w3_emote("chicken_dance", "Flap Dance", "Tuck your hands in your armpits and flap like a bird, bobbing as you go.", 1.2, True,
         {"rightArm": _alt(0, 0.15, 9, [-30, 0, 30], [-30, 0, 70]),
          "leftArm": _alt(0, 0.15, 9, [-30, 0, -30], [-30, 0, -70]),
          "head": _alt(0, 0.3, 5, [-10, 0, 0], [15, 0, 0]),
          "offset": _alt(0, 0.3, 5, [0, 0, 0], [0, 2, 0]),
          "rightLeg": _alt(0, 0.3, 5, [0, 0, 0], [-20, 0, 0])},
         {"rightArm": (-30, 0, 70), "leftArm": (-30, 0, -70), "head": (15, 0, 0)}, "#ffe08a",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#FFFFFF", "#FFF4B0"], "rate": 4, "height": 1.3,
             "size": 0.35, "sizeEnd": 0.05, "life": 0.6})
