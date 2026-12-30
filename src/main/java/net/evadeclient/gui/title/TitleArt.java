package net.evadeclient.gui.title;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Logo;
import net.evadeclient.util.Theme;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.evadeclient.render.ui.UiShape;

/**
 * Drawing helpers for Evade's main menu: its own line icons (textures/title, a 24/48/96 px chain like the menu's nav
 * icons, which it also uses), the Evade logo with a larger mip chain than {@link Logo} for big sizes on high-DPI
 * screens, and the soft textures of the backdrop (glow, vignette, ramp, sheen). Every colour goes through
 * {@link Theme#fa}, so the group {@link Theme#fade} applies. Render thread only.
 */
public final class TitleArt {
    private TitleArt() {}

    // ------------------------------------------------------------------ textures

    static final Identifier GLOW = tex("glow"), VIGNETTE = tex("vignette"), RAMP_H = tex("ramp_h"), SHEEN = tex("sheen");
    private static final Identifier MARK_256 = tex("mark_256"), MARK_512 = tex("mark_512"), WORD_960 = tex("word_960");
    /** Icons that ship in textures/title (the rest come from the menu's nav set through {@link Icons}). */
    private static final String[] OWN = {"users", "clips", "power", "access", "play", "external"};
    private static final Identifier[][] OWN_IDS = new Identifier[OWN.length][3];

    static {
        for (int i = 0; i < OWN.length; i++) {
            OWN_IDS[i][0] = tex(OWN[i]);
            OWN_IDS[i][1] = tex(OWN[i] + "_48");
            OWN_IDS[i][2] = tex(OWN[i] + "_96");
        }
    }

    private static Identifier tex(String name) {
        return Identifier.fromNamespaceAndPath("evade", "textures/title/" + name + ".png");
    }

    // ------------------------------------------------------------------ settings read per frame

    static ClientSettings settings() {
        return EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class);
    }

    /** Client Settings' Smooth Font (Inter) or the game's font. */
    public static boolean smooth() {
        ClientSettings s = settings();
        return (s == null || s.smoothFont.get()) && !Theme.square;
    }

    // ------------------------------------------------------------------ Classic (vanilla homage)

    /** The Classic theme: the menu is drawn as a faithful vanilla bevel skin (no glass, no glow, square, pixel font). */
    public static boolean classic() {
        return Theme.square;
    }

    /** Vanilla's chrome greys. */
    public static final int C_CHROME = 0xFFC6C6C6, C_MID = 0xFF8B8B8B, C_SLOT = 0xFF373737, C_DARK = 0xFF555555;

    /**
     * A vanilla bevel: a 1 device px black outline, the fill, and a 2 device px light edge on the top and left with a
     * {@code #555555} one on the bottom and right ({@code pressed} swaps them). Drawn in device pixels, so it is
     * exact at every scale.
     */
    public static void bevel(GuiGraphics ctx, float x1, float y1, float x2, float y2, int fill, int light, int dark, boolean outline, boolean pressed) {
        float k = Theme.deviceScale(ctx);
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.scale(1f / k, 1f / k);
            int X1 = Math.round(x1 * k), Y1 = Math.round(y1 * k), X2 = Math.round(x2 * k), Y2 = Math.round(y2 * k);
            if (X2 - X1 < 6 || Y2 - Y1 < 6) { Theme.fill(ctx, X1, Y1, X2, Y2, fill); return; }
            if (outline) {
                Theme.fill(ctx, X1, Y1, X2, Y2, 0xFF000000);
                X1++; Y1++; X2--; Y2--;
            }
            int tl = pressed ? dark : light, br = pressed ? light : dark;
            Theme.fill(ctx, X1, Y1, X2, Y2, fill);
            Theme.fill(ctx, X1, Y1, X2 - 2, Y1 + 2, tl);
            Theme.fill(ctx, X1, Y1 + 2, X1 + 2, Y2 - 2, tl);
            Theme.fill(ctx, X1 + 2, Y2 - 2, X2, Y2, br);
            Theme.fill(ctx, X2 - 2, Y1 + 2, X2, Y2 - 2, br);
        } finally {
            m.popMatrix();
        }
    }

    /** A vanilla slot (dark well): the bevel inverted, #373737 inside. */
    public static void slot(GuiGraphics ctx, float x1, float y1, float x2, float y2) {
        bevel(ctx, x1, y1, x2, y2, C_SLOT, C_DARK, 0xFFFFFFFF, false, false);
    }

    /**
     * Text colour on a card: as given, except in Classic, where cards are vanilla's light chrome ({@code #C6C6C6}):
     * the primary text token becomes {@code #202020} and every quieter one {@code #404040} (at least 5.9:1).
     */
    public static int ink(int color) {
        if (!classic()) return color;
        int a = color & 0xFF000000;
        if (color == net.evadeclient.util.Tokens.N950 || color == net.evadeclient.util.Tokens.N900) return a | 0x202020;
        return a | 0x404040;
    }

    /**
     * Text colour straight on the backdrop (version, footer links): as given, except in Classic, whose
     * text tokens are dark (for its light chrome): there, vanilla's light greys ({@code #E0E0E0} / {@code #A8A8A8}).
     */
    public static int onDark(int color) {
        if (!classic()) return color;
        int a = color & 0xFF000000;
        if (color == net.evadeclient.util.Tokens.N950 || color == net.evadeclient.util.Tokens.N900) return a | 0xFFFFFF;
        if (color == net.evadeclient.util.Tokens.N800) return a | 0xE0E0E0;
        return a | 0xB8B8B8;
    }

    /** Client Settings' Animations, and not the Title Screen's Reduce Motion. */
    public static boolean anims() {
        ClientSettings s = settings();
        return (s == null || s.animations.full()) && !net.evadeclient.module.misc.TitleScreenModule.reduceMotion();
    }

    // ------------------------------------------------------------------ text

    /**
     * Design units: the menu is laid out in GUI px divided by this whole number and drawn under a matching matrix
     * scale, so it fills large screens at small GUI scales (1080p at GUI 1, 4K at GUI 1-2). The smooth font is then
     * picked for {@code guiScale x zoom} device pixels per unit, so glyphs are still rasterised 1:1 (never magnified).
     */
    private static int zoom = 1;

    /** Sets the design-unit zoom (see {@link #zoom}); 1 outside the title screen. */
    public static void zoom(int z) { zoom = Math.max(1, z); }

    public static int zoom() { return zoom; }

    /** Device pixels per design unit, as a font file index (1..8). */
    static int fontG() {
        return Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, Theme.gs() * zoom));
    }

    private static Component styled(String s, Role r) {
        return UiFont.laidOut(s, UiFont.style(r, fontG()));
    }

    /** {@code s} in role {@code r} with its top-left at (x, y), faded with {@link Theme#fade}. */
    public static void text(GuiGraphics ctx, String s, int x, int y, int color, Role r) {
        if (s == null || s.isEmpty()) return;
        if (!smooth()) { UiFont.draw(ctx, Minecraft.getInstance().font, s, x, y, color, r, false); return; }
        int c = Theme.fa(color);
        if (c >>> 24 == 0) return;
        ctx.drawString(Minecraft.getInstance().font, styled(s, r), x, y, c, false);
    }

    /** {@code s} with its capital letters optically centred on {@code centreY} (snapped to a device pixel). */
    public static void textMid(GuiGraphics ctx, String s, int x, float centreY, int color, Role r) {
        float y = Theme.snap(ctx, centreY + r.capHeight(smooth()) / 2f - r.baseline());
        int iy = (int) Math.floor(y);
        if (y == iy) { text(ctx, s, x, iy, color, r); return; }
        var m = ctx.pose();
        m.pushMatrix();
        try { m.translate(0, y - iy); text(ctx, s, x, iy, color, r); } finally { m.popMatrix(); }
    }

    public static int width(String s, Role r) {
        if (s == null || s.isEmpty()) return 0;
        var tr = Minecraft.getInstance().font;
        return smooth() ? tr.width(styled(s, r)) : UiFont.width(tr, s, r, false);
    }

    /** A section label: sentence case, semibold, in the menu language (see {@link UiFont#sectionText}). */
    public static void caps(GuiGraphics ctx, String s, int x, int y, int color, Role r) {
        if (s != null && !s.isEmpty()) text(ctx, UiFont.sectionText(s), x, y, color, r);
    }

    public static int capsWidth(String s, Role r) { return s == null || s.isEmpty() ? 0 : width(UiFont.sectionText(s), r); }

    /** The logo's tagline, the one line set in spaced capitals: each letter at its advance plus {@code tracking}, snapped to a device pixel. */
    public static void tagline(GuiGraphics ctx, String s, int x, int y, int color, Role r, float tracking) {
        if (s == null || s.isEmpty()) return;
        var tr = Minecraft.getInstance().font;
        if (!smooth()) { UiFont.draw(ctx, tr, s.toUpperCase(java.util.Locale.ROOT), x, y, color, r, false); return; }
        int c = Theme.fa(color);
        if (c >>> 24 == 0) return;
        String up = s.toUpperCase(java.util.Locale.ROOT);
        var m = ctx.pose();
        float pen = 0;
        for (int i = 0; i < up.length(); ) {
            int cp = up.codePointAt(i);
            i += Character.charCount(cp);
            Component ch = styled(new String(Character.toChars(cp)), r);
            if (!Character.isWhitespace(cp)) {
                m.pushMatrix();
                try {
                    m.translate(Theme.snap(ctx, x + pen), y);
                    ctx.drawString(tr, ch, 0, 0, c, false);
                } finally {
                    m.popMatrix();
                }
            }
            pen += tr.getSplitter().stringWidth(ch) + tracking;
        }
    }

    public static int taglineWidth(String s, Role r, float tracking) {
        if (s == null || s.isEmpty()) return 0;
        var tr = Minecraft.getInstance().font;
        if (!smooth()) return UiFont.width(tr, s.toUpperCase(java.util.Locale.ROOT), r, false);
        String up = s.toUpperCase(java.util.Locale.ROOT);
        float pen = 0;
        int n = 0;
        for (int i = 0; i < up.length(); ) {
            int cp = up.codePointAt(i);
            i += Character.charCount(cp);
            pen += tr.getSplitter().stringWidth(styled(new String(Character.toChars(cp)), r));
            n++;
        }
        return Math.round(pen + tracking * Math.max(0, n - 1));
    }

    /** {@code s} cut to {@code max} GUI pixels in role {@code r}, with an ellipsis when it had to be cut. */
    public static String ellipsize(String s, int max, Role r) {
        if (s == null) return "";
        if (width(s, r) <= max) return s;
        int ell = width("\u2026", r);
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (width(s.substring(0, mid), r) + ell <= max) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo).stripTrailing() + "\u2026";
    }

    // ------------------------------------------------------------------ icons

    /** Icon {@code name} at {@code size} GUI px, tinted. Title icons first, then the menu's nav icons. */
    public static void icon(GuiGraphics ctx, String name, int x, int y, int size, int color) {
        if ("evade".equals(name)) {
            mark(ctx, x, y, size, Theme.fa(Logo.markTint() & 0xFFFFFF | (color & 0xFF000000)));
            return;
        }
        for (int i = 0; i < OWN.length; i++) {
            if (!OWN[i].equals(name)) continue;
            int c = Theme.fa(color);
            if (size <= 0 || c >>> 24 == 0) return;
            float px = size * Theme.deviceScale(ctx);
            int k = px <= 24 ? 0 : px <= 48 ? 1 : 2, src = 24 << k;
            ctx.blit(RenderPipelines.GUI_TEXTURED, OWN_IDS[i][k], x, y, 0, 0, size, size, src, src, src, src, c);
            return;
        }
        Icons.draw(ctx, name, x, y, size, color);
    }

    // ------------------------------------------------------------------ logo

    /** The mark at {@code size} GUI px multiplied by {@code color} (already faded by the caller): Logo's chain up
     *  to 128 px, then this screen's 256 and 512 px renders of the same artwork. */
    public static void mark(GuiGraphics ctx, int x, int y, int size, int color) {
        if (size <= 0 || color >>> 24 == 0) return;
        float px = size * Theme.deviceScale(ctx);
        if (px <= 128) { Logo.mark(ctx, x, y, size, color); return; }
        int src = px <= 256 ? 256 : 512;
        ctx.blit(RenderPipelines.GUI_TEXTURED, src == 256 ? MARK_256 : MARK_512, x, y, 0, 0, size, size, src, src, src, src, color);
    }

    /** Height of the wordmark's letters for a lockup with a {@code markSize} mark. */
    public static int wordLetter(int markSize) {
        return Math.max(6, Math.round(markSize * 0.5f));
    }

    public static int lockupWidth(int markSize) {
        return markSize + gap(markSize) + Logo.wordWidth(wordLetter(markSize));
    }

    private static int gap(int markSize) {
        return Math.max(2, Math.round(markSize * 0.16f));
    }

    /** X of the wordmark in a lockup at x. */
    public static int wordX(int x, int markSize) {
        return x + markSize + gap(markSize);
    }

    /** Mark (in {@code markColor}) and wordmark (in {@code wordColor}), both faded with {@link Theme#fade}. */
    public static void lockup(GuiGraphics ctx, int x, int y, int markSize, int markColor, int wordColor) {
        mark(ctx, x, y, markSize, Theme.fa(markColor));
        int letter = wordLetter(markSize);
        word(ctx, wordX(x, markSize), y + (markSize - letter) / 2, letter, Theme.fa(wordColor));
    }

    /** The wordmark with letters {@code letterHeight} tall: Logo's chain, then a 960 px render of the same artwork (the loading screen's) for big sizes. */
    public static void word(GuiGraphics ctx, int x, int y, int letterHeight, int color) {
        int w = Logo.wordWidth(letterHeight);
        int h = Math.round(w * 96f / 320f);
        if (h * Theme.deviceScale(ctx) <= 96 || color >>> 24 == 0) { Logo.word(ctx, x, y, letterHeight, color); return; }
        // Same placement as Logo.word: the letters' top sits at y.
        int top = y - Math.round((h - letterHeight) * 0.42f);
        ctx.blit(RenderPipelines.GUI_TEXTURED, WORD_960, x, top, 0, 0, w, h, 960, 288, 960, 288, color);
    }

    // ------------------------------------------------------------------ soft shapes

    /** A soft round glow of diameter {@code d} centred on (cx, cy), tinted. */
    public static void glow(GuiGraphics ctx, int cx, int cy, int dw, int dh, int color) {
        int c = Theme.fa(color);
        if (c >>> 24 == 0 || dw <= 0 || dh <= 0) return;
        ctx.blit(RenderPipelines.GUI_TEXTURED, GLOW, cx - dw / 2, cy - dh / 2, 0, 0, dw, dh, 256, 256, 256, 256, c);
    }

    /** A horizontal ramp from {@code color} at x1 to clear at x2 (or mirrored when {@code flip}). */
    public static void rampH(GuiGraphics ctx, int x1, int y1, int x2, int y2, int color, boolean flip) {
        int c = Theme.fa(color);
        if (c >>> 24 == 0 || x2 <= x1 || y2 <= y1) return;
        if (flip) ctx.blit(RenderPipelines.GUI_TEXTURED, RAMP_H, x1, y1, 256, 0, x2 - x1, y2 - y1, -256, 4, 256, 4, c);
        else ctx.blit(RenderPipelines.GUI_TEXTURED, RAMP_H, x1, y1, 0, 0, x2 - x1, y2 - y1, 256, 4, 256, 4, c);
    }

    public static void vignette(GuiGraphics ctx, int w, int h, int color) {
        int c = Theme.fa(color);
        if (c >>> 24 == 0) return;
        ctx.blit(RenderPipelines.GUI_TEXTURED, VIGNETTE, 0, 0, 0, 0, w, h, 256, 256, 256, 256, c);
    }

    /** A soft vertical light band {@code w} wide over (x, y1..y2). */
    public static void sheen(GuiGraphics ctx, int x, int y1, int w, int y2, int color) {
        int c = Theme.fa(color);
        if (c >>> 24 == 0 || w <= 0 || y2 <= y1) return;
        ctx.blit(RenderPipelines.GUI_TEXTURED, SHEEN, x, y1, 0, 0, w, y2 - y1, 64, 4, 64, 4, c);
    }

    // ------------------------------------------------------------------ light (shader: dithered, no banding)

    /** Whether soft light is drawn by the shape shader (dithered, additive) this frame; else the textures above. */
    public static boolean gpu() {
        return UiShape.available();
    }

    /**
     * Emissive light: an additive, dithered elliptical glow centred on (cx, cy) fading out by (rx, ry). The colour's
     * alpha is the peak strength. Light adds to what is under it, so a red glow on dark glass reads as light, never
     * as a red smear. Without the shader: the soft glow texture (alpha blended).
     */
    public static void softGlow(GuiGraphics ctx, float cx, float cy, float rx, float ry, int color) {
        int c = Theme.fa(color);
        if (c >>> 24 == 0 || !(rx > 1) || !(ry > 1)) return;
        if (!UiShape.available()) {
            glow(ctx, Math.round(cx), Math.round(cy), Math.round(rx * 2), Math.round(ry * 2), color);
            return;
        }
        // A small core under a wide Gaussian: the shader's erf edge reaches its centre at ~0.58, so lift it by 1.7.
        // Additive light only needs colour x strength: fold the strength into the colour and send it opaque, so the
        // shader's dither runs at full amplitude across the whole falloff (it fades the dither out with alpha).
        c = emissive(c, (c >>> 24) / 255f * 1.7f);
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(cx, cy);
            if (ry != rx) m.scale(1f, ry / rx);
            float core = rx * 0.06f;
            UiShape.shape(-core, -core, core, core).radius(core).fill(c).raw().asGlow(rx * 0.31f, false).draw(ctx);
        } finally {
            m.popMatrix();
        }
    }

    private static long overlap(int ax1, int ay1, int ax2, int ay2, int bx1, int by1, int bx2, int by2) {
        long w = Math.min(ax2, bx2) - Math.max(ax1, bx1), h = Math.min(ay2, by2) - Math.max(ay1, by1);
        return w > 0 && h > 0 ? w * h : 0;
    }

    /** {@code rgb x k} as an opaque colour (additive light with its strength folded in). */
    static int emissive(int argb, float k) {
        k = Math.max(0f, Math.min(1f, k));
        int r = Math.round((argb >> 16 & 255) * k), g = Math.round((argb >> 8 & 255) * k), b = Math.round((argb & 255) * k);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * A dithered dark pool: an ellipse of radii (rx, ry) at (cx, cy), {@code color} in the middle fading to clear at
     * its edge (shader only; the logo stage that keeps the panorama from competing with the letters).
     */
    public static void pool(GuiGraphics ctx, float cx, float cy, float rx, float ry, int color) {
        if (!UiShape.available() || !(rx > 1) || !(ry > 1)) return;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(cx, cy);
            m.scale(rx / ry, 1f);
            UiShape.shape(-ry, -ry, ry, ry).radial(color, color & 0x00FFFFFF, ry, ry, ry).draw(ctx);
        } finally {
            m.popMatrix();
        }
    }

    /**
     * The stage: one full-screen, dithered radial darkening (shader only), elliptical, lightest at (cx, cy) in
     * {@code centre} and reaching {@code edge} at the screen's sides. It replaces a flat veil plus the vignette
     * texture (two full-screen passes) with one.
     */
    public static void stage(GuiGraphics ctx, int w, int h, float cx, float cy, int centre, int edge) {
        float aspect = Math.max(1f, w / (float) Math.max(1, h)) * 0.92f;
        float r = h * 0.86f;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(cx, cy);
            m.scale(aspect, 1f);
            float x1 = -cx / aspect, x2 = (w - cx) / aspect, y1 = -cy, y2 = h - cy;
            UiShape.shape(x1, y1, x2, y2).radial(centre, edge, -x1, -y1, r).draw(ctx);
        } finally {
            m.popMatrix();
        }
    }

    /**
     * The kit tooltip (e5 surface, r5, BODY text up to 220 wide) near the target box, never covering it: above it
     * with 6 px clearance by default, else below, right or left, whichever covers none of the boxes in {@code avoid}
     * (the cards and other controls; the least covered when none is clear). {@code a} is its fade (0..1).
     */
    public static void tooltip(GuiGraphics ctx, String text, int tx1, int ty1, int tx2, int ty2, int sw, int sh, float a,
                               java.util.List<int[]> avoid) {
        if (text == null || text.isEmpty() || a <= 0.01f) return;
        java.util.List<String> lines = new java.util.ArrayList<>(3);
        int maxW = 220, w = 0;
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String tr = line.isEmpty() ? word : line + " " + word;
            if (width(tr, Role.BODY) <= maxW || line.isEmpty()) { line.setLength(0); line.append(tr); continue; }
            lines.add(line.toString());
            line.setLength(0);
            line.append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        for (String l : lines) w = Math.max(w, width(l, Role.BODY));
        int padX = 8, padY = 6, lh = 11, gap = 6;
        int bw = w + padX * 2, bh = lines.size() * lh - 2 + padY * 2;
        int cx = (tx1 + tx2) / 2 - bw / 2, cy = (ty1 + ty2) / 2 - bh / 2;
        int[][] cand = {
                {cx, ty1 - gap - bh, 0}, {cx, ty2 + gap, 1}, {tx2 + gap, cy, 2}, {tx1 - gap - bw, cy, 3}};
        int x = cand[0][0], y = cand[0][1], dir = 0;
        long best = Long.MAX_VALUE;
        for (int[] c : cand) {
            int x1 = Math.max(4, Math.min(sw - 4 - bw, c[0])), y1 = Math.max(4, Math.min(sh - 4 - bh, c[1]));
            long cost = overlap(x1, y1, x1 + bw, y1 + bh, tx1, ty1, tx2, ty2) * 1000L; // never over the target
            if (avoid != null) for (int[] b : avoid) cost += overlap(x1, y1, x1 + bw, y1 + bh, b[0], b[1], b[2], b[3]) * (b.length > 4 ? b[4] : 1L);
            cost += c[2]; // ties: the preferred order
            if (cost < best) { best = cost; x = x1; y = y1; dir = c[2]; }
        }
        boolean below = dir == 1;
        float base = Theme.fade;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            Theme.fade = base * a;
            m.translate(0, Theme.snap(ctx, (1f - a) * (below ? 4f : -4f)));
            var e = net.evadeclient.util.Tokens.E5;
            if (UiShape.available()) {
                UiShape.shape(x, y, x + bw, y + bh).radius(net.evadeclient.util.Tokens.R_SM).fill(Theme.alpha(0xFF000000, 0.5f))
                        .asShadow(5f, 3f, true).draw(ctx);
                UiShape.shape(x, y, x + bw, y + bh).radius(net.evadeclient.util.Tokens.R_SM).fill(e.fill())
                        .border(Theme.alpha(0xFFFFFFFF, e.border()), 1).rim(e.rim()).draw(ctx);
            } else {
                Theme.shadow(ctx, Theme.SH_CARD, x, y + 2, x + bw, y + bh + 2, 0x80000000);
                Theme.round(ctx, x, y, x + bw, y + bh, e.fill() | 0xFF000000, 4);
                Theme.hairline(ctx, x, y, x + bw, y + bh, 0x24FFFFFF, 4);
            }
            int ly = y + padY;
            for (String l : lines) {
                textMid(ctx, l, x + padX, ly + 4f, net.evadeclient.util.Tokens.N950, Role.BODY);
                ly += lh;
            }
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
    }

    /** Players as "1.2K", "18K", "1.1M". */
    public static String compact(int n) {
        if (n < 1000) return Integer.toString(Math.max(0, n));
        if (n < 10_000) return trim1(n / 1000f) + "K";
        if (n < 1_000_000) return (n / 1000) + "K";
        return trim1(n / 1_000_000f) + "M";
    }

    private static String trim1(float v) {
        int tenths = (int) (v * 10);
        return tenths % 10 == 0 ? Integer.toString(tenths / 10) : (tenths / 10) + "." + (tenths % 10);
    }
}
