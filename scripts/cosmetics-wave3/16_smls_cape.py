# ---------------------------------------------------------------------------------------------- wave 3: SMLS cape
# Run inside build-cosmetics.py (exec'd into its globals: every helper there is in scope).
#
# SMLS Cape: an all-black cape with "SMLS" in tall, thin white high-contrast serif capitals. The word fades up small
# in the middle of the black, slowly grows until it nearly fills the cape, holds, then fades back to black and starts
# again. The letters glow faintly in the dark. Black quilted lining with a small white SMLS label under the collar.
#
# 16 texels per unit (160 x 256 face), 25 frames of 512 x 160 (4000 px strip, the most that fits the 4096 limit):
# frame 0 is pure black, frames 1-24 are the word at 24 growing sizes. The game cross-fades frame to frame
# (interpolate): the fades come from blending into and out of the black frame, and each moving frame carries a little
# zoom motion blur so neighbouring sizes blend into one smooth zoom instead of a double image. More, smaller steps beat
# a higher resolution here: 24 texels per unit fits only 17 frames, and its bigger steps showed while moving.
# Painted in full 8-bit colour over a fine black twill (the same in every frame).
# Face: Bodoni Moda (SIL Open Font License, fonts/BodoniModa-OFL.txt) at its display size, squeezed narrow.

SM_SCALE = 16
SM_FRAMES = 25
SM_FONT = ROOT / "scripts/cosmetics-wave3/fonts/BodoniModa.ttf"
SM_SQUEEZE = 0.52           # horizontal squeeze: tall, narrow capitals
SM_W0, SM_W1 = 0.26, 0.86   # the word's width as a share of the cape's width, first and last size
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


def sm_frame_size(k):
    """The word's width share for frame k (1..24): grows a little faster at first and eases into the last sizes, so the final
    steps (the ones the eye rests on before the hold) are small."""
    s = (k - 1) / (SM_FRAMES - 2)
    s = s * (1.25 - 0.25 * s)
    return SM_W0 + (SM_W1 - SM_W0) * s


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


def sm_zoom_mask(cv, k):
    """Frame k's word with zoom motion blur: the average of the word over the sizes it passes through around this
    frame (half way to each neighbour). The game cross-fades frame to frame, and two crisp sizes cross-faded read as
    a double image; two neighbouring blurs cross-faded join up into one smooth zoom instead. The last size (the hold)
    is drawn sharp."""
    w = sm_frame_size(k)
    if k >= SM_FRAMES - 1:
        return sm_mask(cv, w * cv.w)
    # a film camera's half-open shutter: blurred over 60% of the way to each neighbour, enough that the cross-fade
    # joins up, little enough that the word stays readable while it moves
    lo = w - (w - sm_frame_size(k - 1) if k > 1 else sm_frame_size(2) - w) * 0.3
    hi = w + (sm_frame_size(k + 1) - w) * 0.3
    n = 10
    return sum(sm_mask(cv, (lo + (hi - lo) * (i + 0.5) / n) * cv.w) for i in range(n)) / n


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


def smls_outer(cv):
    k = int(round(cv.phase * SM_FRAMES)) % SM_FRAMES
    base = sm_cloth(cv)
    rgb = np.repeat(base[..., None], 3, -1) * np.array([1.0, 1.0, 1.04], np.float32)    # the faintest cool tint
    glow = np.zeros((cv.h, cv.w), np.float32)
    if k > 0:
        m = sm_zoom_mask(cv, k)
        r = cv.s / 24
        halo = sm_blur(m, 1.2 * r) * 0.10 + sm_blur(m, 4.0 * r) * 0.07       # a tight bloom and a wide soft one
        rgb += halo[..., None] * np.array([0.96, 0.97, 1.0], np.float32)
        a = m[..., None]
        rgb = rgb * (1 - a) + np.array([0.975, 0.975, 0.965], np.float32) * a
        glow = np.clip(m * 0.85 + sm_blur(m, 1.2 * r) * 0.12, 0, 1)
    cv.arr[..., :3] = np.clip(rgb, 0, 1)
    cv.arr[..., 3] = 1
    cv.em[..., :3] = 1.0
    cv.em[..., 3] = glow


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


def _smls_painter(cv):
    cv.arr[...] = 0
    smls_outer(cv)
    # kept in full 8-bit colour (a full-colour PNG): smooth anti-aliased letters and cloth, no palette or dither
    mc_cape_trim(cv, "#060606", "#1e1e1e", stitch="#2e2e2e")


# 0: black (blending out of it is the fade-in), 1-24 grow, the last size holds, then blends back into black
_SM_ORDER = ([{"index": 0, "time": 10}] + list(range(1, SM_FRAMES - 1))
             + [{"index": SM_FRAMES - 1, "time": 24}, {"index": SM_FRAMES - 1, "time": 14}])

item("smls_cape", "SMLS Cape", "CAPE", "SPECIAL", 0,
     "All black. SMLS in tall white serif letters fades up small, slowly grows until it fills the cape, holds, and "
     "fades back into the black. The letters glow faintly in the dark.",
     cape_bones_hd(_smls_painter, smls_lining), layout=CAPE_HD, view=CAPE_VIEW,
     animation={"frames": SM_FRAMES, "frametime": 4, "interpolate": True, "scale": SM_SCALE, "order": _SM_ORDER},
     physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
ITEMS[-1]["full_colour"] = True
W3_CAPES.append("smls_cape")
