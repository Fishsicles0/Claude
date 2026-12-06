# ---------------------------------------------------------------------------------------------- wave 4: effects and emotes
# Evade 3.3: more trails, kill and win effects on the 3.2 client's patterns and types (CosmeticFx), and more emotes.

# ======================================== trails

w3_trail("aurora_ribbon", "Aurora Ribbon", "A ribbon of northern lights streams behind you, green fading through teal to violet.",
         dict(SOFT, pattern="ribbon", colors=["#9AFF8A", "#3AD8A8", "#3A8AD8", "#B07AFF"], each=True, rate=14, life=1.6), "t_ribbon")
w3_trail("golden_helix", "Golden Helix", "Two strands of gold and white light twist round each other behind you.",
         dict(SOFT, pattern="helix", colors=["#FFE08A", "#FFFFFF"], each=True, rate=14, life=1.2), "t_helix")
w3_trail("neon_zigzag", "Neon Zigzag", "A pink and cyan neon zigzag crackles along the ground behind you.",
         dict(SOFT, pattern="zigzag", colors=["#FF3AD8", "#3AF0FF", "#FFFFFF"], rate=14, life=0.8, size=0.55), "t_zigzag")
w3_trail("ice_comet", "Ice Comet", "A comet of ice streaks along at your heels, its tail glittering pale blue.",
         dict(SOFT, pattern="comet", colors=["#FFFFFF", "#C8F0FF", "#7AC8FF"], rate=16, life=1.1, size=0.85, gravity=0.15), "t_comet")
w3_trail("heart_steps", "Heart Steps", "Every step leaves a glowing pink print that fades slowly away.",
         dict(SOFT, pattern="footsteps", colors=["#FFB0D0", "#FF5A9A"], rate=6, life=2.4, size=0.6, sizeEnd=0.5), "t_footsteps")
w3_trail("ripple_rings", "Ripple Rings", "Rings of water-blue light ripple out along the ground behind you.",
         dict(SOFT, pattern="rings", colors=["#E8FFFF", "#7AE0FF", "#1A84B4"], rate=10, life=1.2), "t_rings")

# ======================================== kill effects

w3_kill("pixel_pop", "Pixel Pop", "Your opponent pops into a sphere of bright arcade-coloured pixels.",
        dict(KF, type="nova", colors=["#FF3A4A", "#FFD23A", "#3AD86A", "#3AA8FF", "#FF7AE0"], count=80, size=0.8, each=True), "k_nova")
w3_kill("rose_burst", "Rose Burst", "A big red heart of rose petals blooms where they fell, then opens once more.",
        dict(KF, type="shape", shape="heart", colors=["#FF2A4A", "#FF8AA0", "#FFFFFF"], count=70, life=1.5), "k_heart")
w3_kill("frost_pillar", "Frost Pillar", "A column of ice-blue light shoots up where they fell and bursts into snow.",
        dict(KF, type="pillar", colors=["#FFFFFF", "#C8F0FF", "#7AC8FF"], count=44), "k_pillar")
w3_kill("acid_rain", "Acid Rain", "A little cloud pours glowing green rain on the spot where they fell.",
        dict(KF, type="rain", colors=["#ECFFB0", "#7AFF3A", "#2A8A1A"], count=32, gravity=0.4, size=0.5), "k_rain")
w3_kill("golden_ring", "Golden Ring", "Two rings of gold race out along the ground where they fell.",
        dict(KF, type="ring", colors=["#FFFFFF", "#FFE08A", "#FFB03A"], count=50), "k_ring")
w3_kill("cosmic_vortex", "Cosmic Vortex", "A swirl of pink and blue stars winds in round where they fell, then bursts.",
        dict(KF, type="vortex", colors=["#FFD0F0", "#FF7AD0", "#7A8AFF", "#3A2A9A"], count=44), "k_vortex")

# ======================================== win effects

w3_win("neon_fireworks", "Neon Fireworks", "Hot pink, cyan and lime fireworks burst one after another all round you.",
       dict(WF, type="fireworks", colors=["#FF3AD8", "#3AF0FF", "#B0FF3A", "#FFFFFF"], count=64, gravity=0.3), "w_fireworks")
w3_win("royal_rings", "Royal Rings", "Rings of violet and gold rise from your feet, one after another.",
       dict(WF, type="rings", colors=["#FFE08A", "#B07AFF", "#FFFFFF", "#7A3AD0"], count=40, life=1.6), "w_rings")
w3_win("sakura_aurora", "Sakura Aurora", "A curtain of cherry-blossom pink light ripples in a ring around you.",
       dict(WF, type="aurora", colors=["#FFFFFF", "#FFC0D8", "#FF7AA8"], count=40, life=1.8, size=1.0), "w_aurora")
w3_win("galaxy_orbit", "Galaxy Orbit", "Three violet comets circle you, climbing higher and higher, then burst into stars.",
       dict(WF, type="orbit", colors=["#E0C0FF", "#9A5AFF", "#FF9AD8"], count=60), "w_orbit")
w3_win("solar_pillar", "Solar Pillar", "A blazing column of sunlight blasts up from you into the sky and flares.",
       dict(WF, type="pillar", colors=["#FFFFFF", "#FFE08A", "#FF8A2A"], count=50), "k_pillar")
w3_win("candy_meteors", "Candy Meteors", "Pink, mint and lemon meteors streak down all round you and pop where they land.",
       dict(WF, type="meteor", colors=["#FFFFFF", "#FF8AC0", "#8AFFD0", "#FFF08A"], count=40), "w_meteor")

# ======================================== emotes

w3_emote("jump_for_joy", "Jump for Joy", "Leap up with both fists in the air, kick your heels together and land happy.", 1.6, False,
         {"offset": [[0, 0, 0, 0], [0.2, 0, 3, 0], [0.45, 0, -9, 0], [0.75, 0, -10, 0], [1.0, 0, 0, 0], [1.6, 0, 0, 0]],
          "rightArm": [[0, 0, 0, 0], [0.2, 20, 0, 0], [0.45, -170, 0, -15], [1.1, -170, 0, -15], [1.6, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.2, 20, 0, 0], [0.45, -170, 0, 15], [1.1, -170, 0, 15], [1.6, 0, 0, 0]],
          "rightLeg": [[0, 0, 0, 0], [0.2, -30, 0, 0], [0.45, 30, 0, 18], [0.6, 30, 0, -4], [0.75, 30, 0, 18], [1.0, 0, 0, 0]],
          "leftLeg": [[0, 0, 0, 0], [0.2, -30, 0, 0], [0.45, 30, 0, -18], [0.6, 30, 0, 4], [0.75, 30, 0, -18], [1.0, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.45, -20, 0, 0], [1.1, -20, 0, 0], [1.6, 0, 0, 0]]},
         {"rightArm": (-170, 0, -15), "leftArm": (-170, 0, 15), "rightLeg": (30, 0, 18), "leftLeg": (30, 0, -18), "head": (-20, 0, 0)},
         "#ffd23a", offset=(0, -9, 0),
         fx={"type": "burst", "shape": "impact", "particle": "soft", "colors": ["#FFFFFF", "#FFD23A", "#FF7AE0"], "rate": 12,
             "size": 0.5, "sizeEnd": 0.1, "life": 0.6, "from": 0.0, "to": 0.2},
         fx_pic=SPARKS("#ffd23a"))

w3_emote("conductor", "Conductor", "Raise an invisible baton and conduct the orchestra, sweeping in time.", 2.4, True,
         {"rightArm": [[0, -100, 0, -10], [0.3, -140, 20, -20], [0.6, -90, -20, 10], [0.9, -130, 10, -25], [1.2, -100, 0, -10],
                       [1.5, -140, 20, -20], [1.8, -90, -20, 10], [2.1, -130, 10, -25], [2.4, -100, 0, -10]],
          "leftArm": [[0, -60, 0, 20], [0.6, -80, 0, 30], [1.2, -60, 0, 20], [1.8, -80, 0, 30], [2.4, -60, 0, 20]],
          "head": [[0, -5, 0, 0], [0.3, -10, 5, 0], [0.6, 0, -5, 0], [0.9, -10, 5, 0], [1.2, -5, 0, 0], [1.8, 0, -5, 0], [2.4, -5, 0, 0]],
          "body": [[0, 0, 0, 0], [0.6, 0, -6, 0], [1.2, 0, 0, 0], [1.8, 0, 6, 0], [2.4, 0, 0, 0]]},
         {"rightArm": (-140, 20, -20), "leftArm": (-80, 0, 30), "head": (-10, 5, 0)}, "#6ae0ff",
         fx={"type": "aura", "shape": "rise", "particle": "soft", "colors": ["#FFFFFF", "#6AE0FF", "#FF6AD8"], "rate": 6, "height": 2.0,
             "size": 0.4, "sizeEnd": 0.1, "life": 1.2, "from": 0.7, "to": 1.0},
         fx_pic=NOTES)

w3_emote("big_stretch", "Big Stretch", "Reach both arms high over your head, lean side to side and let out a big stretch.", 2.6, False,
         {"rightArm": [[0, 0, 0, 0], [0.4, -175, 0, -10], [2.2, -175, 0, -10], [2.6, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.4, -175, 0, 10], [2.2, -175, 0, 10], [2.6, 0, 0, 0]],
          "body": [[0, 0, 0, 0], [0.4, 0, 0, 0], [0.9, 0, 0, 12], [1.4, 0, 0, 0], [1.9, 0, 0, -12], [2.2, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.4, -25, 0, 0], [0.9, -25, 0, 12], [1.4, -25, 0, 0], [1.9, -25, 0, -12], [2.2, -25, 0, 0], [2.6, 0, 0, 0]]},
         {"rightArm": (-175, 0, -10), "leftArm": (-175, 0, 10), "body": (0, 0, 12), "head": (-25, 0, 12)}, "#ffb08a",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#FFFFFF", "#FFE0C8"], "rate": 4, "height": 2.0,
             "size": 0.5, "sizeEnd": 0.1, "life": 0.8, "from": 0.9, "to": 1.1},
         fx_pic=SPARKS("#ffb08a"))

w3_emote("peace_sign", "Peace Out", "Throw up a peace sign by your face with a wink and a little head tilt.", 1.8, False,
         {"rightArm": [[0, 0, 0, 0], [0.25, -150, -20, -40], [1.5, -150, -20, -40], [1.8, 0, 0, 0]],
          "leftArm": [[0, 0, 0, 0], [0.25, 0, 0, 10], [1.5, 0, 0, 10], [1.8, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.25, 5, 0, 15], [1.5, 5, 0, 15], [1.8, 0, 0, 0]],
          "body": [[0, 0, 0, 0], [0.25, 0, 0, -4], [1.5, 0, 0, -4], [1.8, 0, 0, 0]]},
         {"rightArm": (-150, -20, -40), "leftArm": (0, 0, 10), "head": (5, 0, 15)}, "#9aff8a",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#FFFFFF", "#9AFF8A"], "rate": 8, "height": 1.8,
             "size": 0.4, "sizeEnd": 0.05, "life": 0.5, "from": 0.85, "to": 1.05},
         fx_pic=SPARKS("#9aff8a"))

w3_emote("raise_the_roof", "Raise the Roof", "Push the roof up with both hands, again and again, bouncing to the beat.", 1.6, True,
         {"rightArm": _alt(0, 0.2, 9, [-160, 0, -25], [-120, 0, -45]),
          "leftArm": _alt(0, 0.2, 9, [-160, 0, 25], [-120, 0, 45]),
          "offset": _alt(0, 0.2, 9, [0, 0, 0], [0, 1.5, 0]),
          "head": _alt(0, 0.2, 9, [-15, 0, 0], [5, 0, 0])},
         {"rightArm": (-160, 0, -25), "leftArm": (-160, 0, 25), "head": (-15, 0, 0)}, "#ff6ad8",
         fx={"type": "aura", "shape": "rise", "particle": "soft", "colors": ["#FF6AD8", "#6AE0FF", "#FFD23A"], "rate": 8, "height": 2.2,
             "size": 0.45, "sizeEnd": 0.1, "life": 1.0, "from": 0.8, "to": 1.1},
         fx_pic=NOTES)

w3_emote("moonwalk", "Moonwalk", "Glide backwards on the spot, one heel up then the other, smooth as anything.", 2.0, True,
         {"rightLeg": [[0, 0, 0, 0], [0.25, -20, 0, 0], [0.5, 10, 0, 0], [0.75, 0, 0, 0], [1.0, 0, 0, 0], [1.25, 0, 0, 0],
                       [1.5, 10, 0, 0], [1.75, -20, 0, 0], [2.0, 0, 0, 0]],
          "leftLeg": [[0, 0, 0, 0], [0.25, 10, 0, 0], [0.5, -20, 0, 0], [0.75, 0, 0, 0], [1.0, 0, 0, 0], [1.25, -20, 0, 0],
                      [1.5, 0, 0, 0], [1.75, 10, 0, 0], [2.0, 0, 0, 0]],
          "rightArm": _alt(0, 0.25, 9, [-15, 0, 5], [15, 0, 5]),
          "leftArm": _alt(0, 0.25, 9, [15, 0, -5], [-15, 0, -5]),
          "offset": [[0, 0, 0, 0], [1.0, 0, 0, 4], [2.0, 0, 0, 0]],
          "head": [[0, 0, 0, 0], [0.5, 0, 0, 0], [1.0, 5, 10, 0], [1.5, 0, 0, 0], [2.0, 0, 0, 0]]},
         {"rightLeg": (-20, 0, 0), "leftLeg": (10, 0, 0), "rightArm": (-15, 0, 5), "leftArm": (15, 0, -5)}, "#b07aff",
         fx={"type": "aura", "shape": "puff", "particle": "soft", "colors": ["#FFFFFF", "#B07AFF"], "rate": 6, "height": 0.4,
             "size": 0.35, "sizeEnd": 0.05, "life": 0.6, "from": 0.0, "to": 0.1},
         fx_pic=SPARKS("#b07aff"))
