# ---------------------------------------------------------------------------------------------- wave 3: SMLS cape
# Run inside build-cosmetics.py (exec'd into its globals: every helper there is in scope).
#
# SMLS Cape: an all-black cape with "SMLS" in tall, thin white high-contrast serif capitals, one fixed size, its glow
# breathing in and out: a slow pulse where the bloom round the letters swells, the letters brighten a touch, then it
# all settles back. Black twill with soft folds (the same in every frame). Black quilted lining with a small white
# SMLS label under the collar.
#
# 32 texels per unit (320 x 512 face), 12 frames of 1024 x 320 (3840 px strip): one pulse cycle that the game
# cross-fades frame to frame (interpolate), so the glow rises and falls smoothly. The word never moves, so the
# frames only differ in glow and the cross-fade is invisible. Painted in full 8-bit colour.
# Face: Bodoni Moda (SIL Open Font License, fonts/BodoniModa-OFL.txt) at its display size, squeezed narrow.

SM_SCALE = 32
SM_FRAMES = 12
SM_FONT = ROOT / "scripts/cosmetics-wave3/fonts/BodoniModa.ttf"
SM_SQUEEZE = 0.52           # horizontal squeeze: tall, narrow capitals
SM_W = 0.70                 # the word's width as a share of the cape's width
SM_CY = 0.43                # where the word's middle sits, down the cape

_SM_WORD = []


def sm_word():
    """The word's coverage (0..1) at a high resolution, cropped to its ink and squeezed (cached)."""
    if not _SM_WORD:
        from PIL import ImageFont
        font = ImageFont.truetype(str(SM_FONT), 1200)
        try:
            font.set_variation_by_axes([650, 6])              # weight, optical size (hairlines thick enough to read)
        except Exception:
            pass
        im = Image.new("L", (4400, 1800), 0)
        ImageDraw.Draw(im).text((100, 100), "SMLS", font=font, fill=255)
        im = im.crop(im.getbbox())
        im = im.resize((max(1, round(im.width * SM_SQUEEZE)), im.height), Image.LANCZOS)
        _SM_WORD.append(im)
    return _SM_WORD[0]


def sm_mask(cv, width):
    """The word `width` texels wide, centred across the cape at SM_CY, anti-aliased and placed to a quarter texel
    (so the zoom stays centred and never jitters)."""
    src = sm_word()
    hgt = src.height * width / src.width
    ss = 4
    left, top = cv.w / 2 - width / 2, cv.h * SM_CY - hgt / 2
    x0, y0 = int(math.floor(left)) - 1, int(math.floor(top)) - 1
    W, H = int(math.ceil(left + width)) + 1 - x0, int(math.ceil(top + hgt)) + 1 - y0
    big = Image.new("L", (W * ss, H * ss), 0)
    big.paste(src.resize((max(1, round(width * ss)), max(1, round(hgt * ss))), Image.LANCZOS),
              (round((left - x0) * ss), round((top - y0) * ss)))
    a = np.asarray(big.resize((W, H), Image.BOX), np.float32) / 255.0
    # hairlines thinner than a texel come out grey: lift partial coverage so every stroke reads solid at every size
    a = 1 - (1 - a) ** 1.6
    m = np.zeros((cv.h, cv.w), np.float32)
    m[y0:y0 + H, x0:x0 + W] = a
    return m


_SM_CLOTH = {}


def sm_cloth(cv):
    """The black cloth, the same in every frame (so nothing shimmers): a fine twill weave, a few long soft folds
    hanging from the collar, and a faint sheen. Values stay between about 1% and 4%: it reads as black, but as fabric."""
    key = (cv.w, cv.h)
    if key not in _SM_CLOTH:
        y, x = cv.grid()
        X, Y = (x + 0.5) / cv.s, (y + 0.5) / cv.s             # in cape units (10 x 16)
        W, H = cv.w / cv.s, cv.h / cv.s
        # long folds: darker valleys between soft ridges, widening towards the hem
        spread = 0.55 + 0.45 * Y / H
        fold = (np.sin((X - W / 2) / spread * 1.9 + 0.6) * 0.6 + np.sin((X - W / 2) / spread * 3.7 + 1.9) * 0.4)
        fold = fold * (0.35 + 0.65 * np.clip(Y / H * 1.4, 0, 1))
        # twill: diagonal ribs two texels apart, broken every few rows like a woven cloth
        rib = ((x + y) % 4 < 2).astype(np.float32) - 0.5
        rib *= 1 - 0.5 * ((y // 3 + x // 7) % 2)
        # sheen: a broad diagonal highlight from the top left
        sd = X / W * 0.6 + Y / H * 0.4
        sheen = np.exp(-((sd - 0.33) / 0.16) ** 2)
        v = 0.016 + fold * 0.006 + rib * 0.0035 + sheen * 0.012
        v *= np.clip(1 - ((X / W - 0.5) ** 2 * 0.9 + (Y / H - 0.45) ** 2 * 0.5), 0.75, 1)   # darker towards the edges
        _SM_CLOTH[key] = np.clip(v, 0.006, 0.05).astype(np.float32)
    return _SM_CLOTH[key]


def sm_blur(a, r):
    return np.asarray(Image.fromarray(np.clip(a * 255, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r)),
                      np.float32) / 255.0


def sm_pulse(k):
    """The glow's strength for frame k: 0 (resting) .. 1 (peak). A smooth breath, a little longer at rest than at the
    peak (a raised cosine sharpened slightly), whole cycle per loop so the last frame runs into the first."""
    c = 0.5 - 0.5 * math.cos(math.tau * k / SM_FRAMES)
    return c ** 1.35


def smls_outer(cv, glow_col=None):
    k = int(round(cv.phase * SM_FRAMES)) % SM_FRAMES
    p = sm_pulse(k)
    base = sm_cloth(cv)
    rgb = np.repeat(base[..., None], 3, -1) * np.array([1.0, 1.0, 1.04], np.float32)    # the faintest cool tint
    m = sm_mask(cv, SM_W * cv.w)
    r = cv.s / 24
    near, wide, aura = sm_blur(m, 1.2 * r), sm_blur(m, 5 * r), sm_blur(m, 14 * r)
    aura = aura / max(aura.max(), 1e-6)                    # the far glow, normalised so its strength is predictable
    # the pulse is a soft white aura round the word: a faint edge glow at rest, swelling to a bright halo at the peak
    halo = near * (0.10 + 0.22 * p) + wide * (0.04 + 0.42 * p) + aura * (0.02 + 0.30 * p)
    gc = np.array([0.95, 0.96, 1.0] if glow_col is None else hexc(glow_col)[:3], np.float32)
    if glow_col is not None:
        # a coloured glow: the halo in the colour, hottest (paler) right at the letters' edges like real neon
        hot = np.clip(near * 1.6, 0, 1)[..., None]
        col = gc * (1 - hot * 0.3) + hot * 0.3
        halo_c = near * (0.20 + 0.28 * p) + wide * (0.12 + 0.55 * p) + aura * (0.05 + 0.38 * p)
        rgb += np.clip(halo_c, 0, 0.9)[..., None] * col
    else:
        rgb += np.clip(halo, 0, 0.75)[..., None] * gc
    a = m[..., None]
    letter = np.array([0.90, 0.90, 0.895], np.float32) if glow_col is None else 0.93 * (np.ones(3, np.float32) * 0.9 + gc * 0.1)
    rgb = rgb * (1 - a) + letter * (1 + 0.09 * p) * a      # letters brighten a touch
    cv.arr[..., :3] = np.clip(rgb, 0, 1)
    cv.arr[..., 3] = 1
    # the glow layer's colour: white letters, the halo in the glow colour
    cv.em[..., :3] = 1.0 if glow_col is None else (gc[None, None] * (1 - a) + a)
    # the glow layer (lit in the dark): the letters, and the halo while it pulses
    cv.em[..., 3] = np.clip(m * (0.62 + 0.33 * p) + near * (0.08 + 0.30 * p) + wide * (0.45 * p + (0.12 if glow_col else 0))
                           + aura * 0.2 * p, 0, 1)


def smls_lining(cv):
    """Black quilted satin, and a black woven label under the collar with SMLS in white."""
    lining_hd("#0c0c0c", "#030303", "#262626")(cv)
    y, x = cv.grid()
    X, Y = x + 0.5, y + 0.5
    lab = (np.abs(cv.arr[..., :3] - hexc("#efe6d2")[:3]).sum(-1) < 0.35)
    if lab.any():
        ys, xs = np.nonzero(lab)
        y0, y1, x0, x1 = ys.min(), ys.max(), xs.min(), xs.max()
        box = (Y >= y0) & (Y <= y1 + 1) & (X >= x0) & (X <= x1 + 1)
        put(cv, box, "#080808")
        put(cv, box & ~(nshift(box, 1, 0) & nshift(box, -1, 0) & nshift(box, 0, 1) & nshift(box, 0, -1)), "#3a3a3a")
        src = sm_word()
        bw, bh = x1 - x0 + 1, y1 - y0 + 1
        ww = min(bw - 2, (bh - 2) * src.width / src.height)
        if ww >= 4:
            hh = ww * src.height / src.width
            a = np.asarray(src.resize((max(1, round(ww)), max(1, round(hh))), Image.BOX), np.float32) / 255.0
            m = np.zeros((cv.h, cv.w), np.float32)
            px, py = int(x0 + (bw - a.shape[1]) / 2 + 0.5), int(y0 + (bh - a.shape[0]) / 2 + 0.5)
            m[py:py + a.shape[0], px:px + a.shape[1]] = a
            a3 = np.clip(m * 1.3, 0, 1)[..., None]
            cv.arr[..., :3] = cv.arr[..., :3] * (1 - a3) + hexc("#f2f2f2")[:3] * a3


def smls_painter(glow_col=None):
    def p(cv):
        cv.arr[...] = 0
        smls_outer(cv, glow_col)
        # kept in full 8-bit colour (a full-colour PNG): smooth anti-aliased letters and glow, no palette or dither
        mc_cape_trim(cv, "#060606", "#1e1e1e", stitch="#2e2e2e")
    return p


_smls_painter = smls_painter()


item("smls_cape", "SMLS Cape", "CAPE", "SPECIAL", 0,
     "All black, with SMLS in tall white serif letters across the back, their glow slowly pulsing in and out like a "
     "breath. Black woven cloth and a quilted black lining.",
     cape_bones_hd(_smls_painter, smls_lining), layout=CAPE_HD, view=CAPE_VIEW,
     animation={"frames": SM_FRAMES, "frametime": 7, "interpolate": True, "scale": SM_SCALE},
     physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
ITEMS[-1]["full_colour"] = True
W3_CAPES.append("smls_cape")


# concepts (Dec 9): the same cape with a purple or a blue glow pulse (smls_cape itself is the black and white one); John picks one, the other is dropped
for _id, _name, _col, _word in (("smls_cape_purple", "SMLS Cape (Purple)", "#9b4dff", "purple"),
                                ("smls_cape_blue", "SMLS Cape (Blue)", "#2f8bff", "blue")):
    item(_id, _name, "CAPE", "SPECIAL", 0,
         f"All black, with SMLS in tall white serif letters across the back, wrapped in a {_word} glow that slowly "
         "pulses in and out like a breath. Black woven cloth and a quilted black lining.",
         cape_bones_hd(smls_painter(_col), smls_lining), layout=CAPE_HD, view=CAPE_VIEW,
         animation={"frames": SM_FRAMES, "frametime": 7, "interpolate": True, "scale": SM_SCALE},
         physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
    ITEMS[-1]["full_colour"] = True
    W3_CAPES.append(_id)
