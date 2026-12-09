# ---------------------------------------------------------------------------------------------- wave 3: SMLS cape
# Run inside build-cosmetics.py (exec'd into its globals: every helper there is in scope).
#
# SMLS Cape: an all-black cape with "SMLS" in tall, thin white high-contrast serif capitals. The word fades up small
# in the middle of the black, slowly grows until it nearly fills the cape, holds, then fades back to black and starts
# again. The letters glow faintly in the dark. Black quilted lining with a small white SMLS label under the collar.
#
# 24 texels per unit (240 x 384 face), 17 frames of 768 x 240 (4080 px strip, the most that fits the 4096 limit):
# frame 0 is pure black, frames 1-16 are the word at 16 growing sizes. The game blends frame to frame
# (interpolate), so the growth is smooth and the fades come from blending into and out of the black frame.
# Face: Bodoni Moda (SIL Open Font License, fonts/BodoniModa-OFL.txt) at its display size, squeezed narrow.

SM_SCALE = 24
SM_FRAMES = 17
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
    """The word's width share for frame k (1..16): steady growth, easing a little into the last sizes."""
    s = (k - 1) / (SM_FRAMES - 2)
    s = s * (1.15 - 0.15 * s)
    return SM_W0 + (SM_W1 - SM_W0) * s


def sm_mask(cv, width):
    """The word `width` texels wide, centred across the cape at SM_CY, anti-aliased."""
    src = sm_word()
    hgt = src.height * width / src.width
    # placed with sub-texel accuracy: resized into an oversized box, then pasted at whole texels
    ss = 4
    W, H = int(math.ceil(width)) + 2, int(math.ceil(hgt)) + 2
    big = Image.new("L", (W * ss, H * ss), 0)
    ox, oy = (W - width) / 2, (H - hgt) / 2
    big.paste(src.resize((max(1, round(width * ss)), max(1, round(hgt * ss))), Image.LANCZOS),
              (round(ox * ss), round(oy * ss)))
    a = np.asarray(big.resize((W, H), Image.BOX), np.float32) / 255.0
    m = np.zeros((cv.h, cv.w), np.float32)
    x0 = int(round(cv.w / 2 - W / 2))
    y0 = int(round(cv.h * SM_CY - H / 2))
    m[y0:y0 + H, x0:x0 + W] = a
    return m


def smls_outer(cv):
    k = int(round(cv.phase * SM_FRAMES)) % SM_FRAMES
    rgb = np.zeros((cv.h, cv.w, 3), np.float32)
    rgb[...] = 0.012                                  # not quite pure black, so the cape still has shape in light
    glow = np.zeros((cv.h, cv.w), np.float32)
    if k > 0:
        m = sm_mask(cv, sm_frame_size(k) * cv.w)
        halo = np.asarray(Image.fromarray((m * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2.5 * cv.s / 24)),
                          np.float32) / 255.0
        rgb += (halo * 0.10)[..., None]               # a faint soft bloom round the letters
        a = m[..., None]
        rgb = rgb * (1 - a) + np.array([0.97, 0.97, 0.96], np.float32) * a
        glow = np.clip(m * 0.85, 0, 1)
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
    # 6 bits a channel (greys only, so plenty), a full-colour PNG: smooth anti-aliased letters, no palette dither
    cv.arr[..., :3] = np.round(np.clip(cv.arr[..., :3], 0, 1) * 63) / 63
    mc_cape_trim(cv, "#060606", "#1e1e1e", stitch="#2e2e2e")


# 0: black (blending out of it is the fade-in), 1-16 grow at an even pace, 16 holds, then blends back into black
_SM_ORDER = ([{"index": 0, "time": 10}] + list(range(1, SM_FRAMES - 1))
             + [{"index": SM_FRAMES - 1, "time": 24}, {"index": SM_FRAMES - 1, "time": 14}])

item("smls_cape", "SMLS Cape", "CAPE", "SPECIAL", 0,
     "All black. SMLS in tall white serif letters fades up small, slowly grows until it fills the cape, holds, and "
     "fades back into the black. The letters glow faintly in the dark.",
     cape_bones_hd(_smls_painter, smls_lining), layout=CAPE_HD, view=CAPE_VIEW,
     animation={"frames": SM_FRAMES, "frametime": 6, "interpolate": True, "scale": SM_SCALE, "order": _SM_ORDER},
     physics={"stiffness": 0.5, "lift": 1.0, "sway": 1.0})
ITEMS[-1]["full_colour"] = True
W3_CAPES.append("smls_cape")
