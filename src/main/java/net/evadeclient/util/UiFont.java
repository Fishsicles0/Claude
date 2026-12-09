package net.evadeclient.util;

import org.joml.Matrix3x2fStack;

import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Evade's UI typography: a fixed set of text {@link Role roles}, each drawn either in Inter (Smooth Font) or in
 * Minecraft's own font scaled the way the menu always scaled it.
 *
 * <p>Smooth text is never matrix-scaled. Each role has its own font definition per GUI scale
 * ({@code assets/evade/font/ui_<role>_<g>.json}, g = 1..6) whose point size is the role's size and whose
 * oversample is the GUI scale, so glyphs are rasterised exactly 1:1 with device pixels and stay sharp at every
 * size. The definitions' vertical shifts line each role's baseline up with where the scaled pixel font sat, so a
 * caller can switch roles without moving its x and y.
 *
 * <p>With Smooth Font off every role falls back to the vanilla font under a matrix scale of {@link Role#scale},
 * which is exactly how the menu drew small text before roles existed.
 *
 * <p>All drawing goes through {@link Theme#fa} once, so text honours the group {@link Theme#fade} like shapes do.
 * Render thread only.
 */
public final class UiFont {
    /** The text roles, largest first: the font file key and the vanilla-font scale each one stands in for. */
    public enum Role {
        /** Hero text: the title, benchmark numbers, wizard step titles (Inter Display Bold 28). */
        DISPLAY("display", 3.1f, 28),
        /** Window and modal titles (Inter Display Bold 18). */
        HEADLINE("headline", 2.0f, 18),
        /** Page titles (SemiBold 13). */
        TITLE("title", 1.45f, 13),
        /** Module names and primary buttons (SemiBold 9). */
        STRONG("strong", 1f, 9),
        /** Regular UI text: nav labels, setting rows, control values (Medium 9). */
        BODY("body", 1f, 9),
        /** Secondary lines: counts, descriptions under a title, small buttons (Medium 8). */
        LABEL("label", 0.87f, 8),
        /** Row descriptions, hints and footnotes (Medium 7). */
        SMALL("small", 0.78f, 7),
        /** The smallest readable text: card descriptions and key chips (Medium 6; 7 at GUI scale 1). */
        TINY("tiny", 0.68f, 6),
        /** Tracked small-caps headers (SemiBold 7). */
        CAPS("caps", 0.78f, 7),
        /** Tracked tiny caps: the logo tagline and card categories (SemiBold 6; 7 at GUI scale 1). */
        CAPS_SM("caps_sm", 0.65f, 6);

        /** The {@code ui_<key>_<g>} font file stem. */
        public final String key;
        /** Matrix scale of the vanilla font when Smooth Font is off. */
        public final float scale;
        /** The em size in GUI pixels (Smooth Font). */
        public final float size;

        Role(String key, float scale, float size) {
            this.key = key;
            this.scale = scale;
            this.size = size;
        }

        /** Where the baseline sits below the y a caller draws at, in GUI pixels (both fonts: 7.5 x scale). */
        public float baseline() { return 7.5f * scale; }

        /** The height of capital letters in GUI pixels (Inter: 0.727 em; the pixel font: 7 px x scale). */
        public float capHeight(boolean smooth) { return smooth ? 0.727f * size : 7f * scale; }
    }

    /** Lowest and highest GUI scale with a font definition per role (8 covers 8K at GUI scale 8). */
    public static final int MIN_G = 1, MAX_G = 8;

    private static final Style[][] STYLES = new Style[Role.values().length][MAX_G + 1];

    private UiFont() {}

    /**
     * Device px per GUI px the smooth fonts are picked for while a screen draws in design units at another scale
     * (the Evade menu at GUI 3 draws 2 device px per design px): 0 = the GUI scale. Set around the screen's drawing
     * and put back to 0 after it.
     */
    public static int designG;

    private static int g() { return designG > 0 ? designG : Theme.gs(); }

    private static final org.joml.Vector2f SNAP = new org.joml.Vector2f();

    /**
     * The atlas scale to rasterise text at for the current matrix: never above the device pixels per GUI pixel it
     * will be shown at. Glyph atlases are sampled nearest, so a minified atlas drops thin stems ("Ho d", " sland");
     * a slightly magnified one keeps every stem. Inside a scaled group (a design-unit screen, the HUD scale, the kit
     * gallery's fit) this is floor(device scale), at least 1.
     */
    public static int drawG(GuiGraphics ctx) {
        float k = Theme.deviceScale(ctx);
        int floor = Math.max(1, (int) Math.floor(k + 0.02f));
        return clampG(Math.min(g(), floor));
    }

    /**
     * The atlas scale in quarters (4 = 1x) to rasterise text at for the current matrix. A design-unit screen drawn at
     * a quarter step (the Evade menu at 1280x720 draws 1.25 device px per design px) gets the font made for exactly
     * that oversample ({@code ui_<role>_q<n>}), one texel per device pixel; anything else is {@link #drawG} x 4.
     */
    public static int drawQ(GuiGraphics ctx) {
        int g = drawG(ctx);
        if (designG <= 0 && !quarterAnywhere) return g * 4;
        float k = Theme.deviceScale(ctx);
        int q = Math.round(k * 4f);
        if (q % 4 == 0 || q < 5 || q > 15 || Math.abs(k * 4f - q) > 0.08f) return g * 4;
        // Never above what the screen asked for (designG caps the atlas, as it does for whole scales; outside a
        // design-unit screen, the GUI scale does: toasts and HUD groups drawn at a quarter step get their atlas too).
        return q <= (designG > 0 ? designG : g()) * 4 ? q : g * 4;
    }

    /** Set while toasts draw (they snap to whole / quarter device scales): quarter atlases outside design screens. */
    public static boolean quarterAnywhere;

    private static final Style[][] QSTYLES = new Style[Role.values().length][16];

    /** {@code r}'s style rasterised at {@code quarters}/4 device px per GUI px (whole scales use {@link #style}). */
    public static Style styleQ(Role r, int quarters) {
        if (quarters % 4 == 0 || quarters < 5 || quarters > 15) return style(r, Math.max(1, quarters / 4));
        Style[] row = QSTYLES[r.ordinal()];
        Style s = row[quarters];
        if (s == null) {
            s = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("evade", "ui_" + r.key + "_q" + quarters)));
            row[quarters] = s;
        }
        return s;
    }

    /** The style {@link #draw} uses for {@code r} under {@code ctx}'s current matrix. */
    public static Style drawStyle(GuiGraphics ctx, Role r) {
        int q = drawQ(ctx);
        lastDrawQ = q;
        return styleQ(r, q);
    }

    /** The atlas scale (quarters) of the last smooth text drawn: tests check the menu at 1280x720 draws at 5. */
    public static int lastDrawQ;

    /** CAPS headers in a Compact layout: LABEL size with +0.4 tracking (7 px with +0.9 breaks up at 1 device px). */
    public static final Role CAPS_COMPACT = Role.LABEL;
    public static final float CAPS_COMPACT_TRACKING = 0.4f;

    /** Below this many device px per design px a design-unit screen should switch to its Compact layout (descriptions
     *  into tooltips, every role one step up, an icon rail): text under it can't meet the legibility floor. */
    public static final float COMPACT_FIT = 1.5f;

    /** Whether a design-unit screen drawn at {@code devicePerDesign} device px per design px should be Compact. */
    public static boolean compact(float devicePerDesign) { return devicePerDesign < COMPACT_FIT; }

    /** Minimum cap height in device pixels: 9 for SMALL / LABEL and the small roles, 11 for BODY and STRONG. */
    public static float minCapDevicePx(Role r) {
        return switch (r) {
            case BODY, STRONG -> 11f;
            case DISPLAY, HEADLINE, TITLE -> 0f;
            default -> 9f;
        };
    }

    /**
     * The smallest role at or above {@code r} whose capitals are at least {@link #minCapDevicePx} tall at
     * {@code devicePx} device px per GUI px (the legibility floor). Compact layouts render with this role.
     */
    public static Role floorRole(Role r, float devicePx) {
        Role[] up = {Role.TINY, Role.SMALL, Role.LABEL, Role.BODY, Role.TITLE};
        Role cur = r;
        int i = java.util.Arrays.asList(up).indexOf(r);
        if (r == Role.CAPS_SM) { cur = Role.CAPS; }
        while (cur.capHeight(true) * devicePx < minCapDevicePx(r) && i >= 0 && i + 1 < up.length) cur = up[++i];
        return cur;
    }

    private static int clampG(int g) {
        return Math.max(MIN_G, Math.min(MAX_G, g));
    }

    /** The style selecting {@code r}'s Inter font rasterised for {@code g} device pixels per GUI pixel (clamped to 1..8). */
    public static Style style(Role r, int g) {
        int k = clampG(g);
        Style[] row = STYLES[r.ordinal()];
        Style s = row[k];
        if (s == null) {
            s = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("evade", "ui_" + r.key + "_" + k)));
            row[k] = s;
        }
        return s;
    }

    /** The body style for HUD text drawn under an element scale: oversampled for the scale it will appear at, so a
     *  scaled Smooth Font element is still rasterised 1:1. */
    public static Style hudBody(float elementScale) {
        float s = Float.isFinite(elementScale) && elementScale > 0 ? elementScale : 1f;
        return style(Role.BODY, clampG(Math.round(Theme.gs() * s)));
    }

    /** {@code s} as a Text in {@code r}'s Inter font for the current GUI scale, or plain (vanilla font) when not smooth. */
    public static MutableComponent text(String s, Role r, boolean smooth) {
        MutableComponent t = Component.literal(s);
        return smooth ? t.setStyle(style(r, g())) : t;
    }

    /**
     * Draw {@code s} in role {@code r} with its top-left at (x, y), without a shadow. Smooth: Inter at native size.
     * Otherwise: the vanilla font scaled by {@link Role#scale} about (x, y).
     */
    /**
     * Set while a kit screen draws (between {@code Kit.begin} and {@code Kit.end}): text then goes through
     * {@link Tokens#readable} so it meets the 4.5:1 contrast floor. Off for the HUD and HUD previews, whose colours
     * are the player's own.
     */
    public static boolean menuText;

    public static void draw(GuiGraphics ctx, Font tr, String s, int x, int y, int color, Role r, boolean smooth) {
        if (s == null || s.isEmpty()) return;
        int c = Theme.fa(menuText ? Tokens.readable(color) : color);
        if (c >>> 24 == 0) return;
        smooth &= !Theme.square; // the Classic theme is the pixel font throughout
        if (smooth) {
            Matrix3x2fStack m = ctx.pose();
            Style st = drawStyle(ctx, r);
            // Snap the text's origin to a whole device pixel after the transform (a half-pixel origin smears 1 px stems).
            m.transformPosition(x, y, SNAP);
            int gs = Theme.gs();
            float dx = (Math.round(SNAP.x * gs) - SNAP.x * gs) / gs, dy = (Math.round(SNAP.y * gs) - SNAP.y * gs) / gs;
            if (Math.abs(dx) < 1e-3f && Math.abs(dy) < 1e-3f) {
                ctx.drawString(tr, Component.literal(s).setStyle(st), x, y, c, false);
                return;
            }
            m.pushMatrix();
            try {
                m.translateLocal(dx, dy);
                ctx.drawString(tr, Component.literal(s).setStyle(st), x, y, c, false);
            } finally {
                m.popMatrix();
            }
            return;
        }
        if (r.scale == 1f) {
            ctx.drawString(tr, Component.literal(s), x, y, c, false);
            return;
        }
        Matrix3x2fStack m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(x, y);
            m.scale(r.scale, r.scale);
            ctx.drawString(tr, Component.literal(s), 0, 0, c, false);
        } finally {
            m.popMatrix();
        }
    }

    /** The width of smooth {@code s} rasterised at atlas scale {@code g} (what {@link #draw} uses inside a scaled
     *  group: {@link #drawG}), in GUI pixels. */
    public static float widthAt(Font tr, String s, Role r, int g) {
        if (s == null || s.isEmpty()) return 0;
        return tr.getSplitter().stringWidth(Component.literal(s).setStyle(style(r, g)));
    }

    /** The width {@link #draw} takes for {@code s}, in GUI pixels (the vanilla width is rounded after scaling). */
    /**
     * {@code s}'s width as {@link #draw} will lay it out under {@code ctx}'s current matrix: inside a scaled group the
     * text is rasterised at {@link #drawG}, whose whole-pixel advances can be wider than the GUI-scale font's, so
     * wrapping and ellipsizing must measure with the same font (CRITIQUE5: dialog text ran past its frame).
     */
    public static int width(GuiGraphics ctx, Font tr, String s, Role r, boolean smooth) {
        if (s == null || s.isEmpty()) return 0;
        // The wider of the two fonts' widths: whichever one a later frame draws with (a transient scale can change
        // drawG between measuring and drawing), the text never runs past the space it was measured into.
        if (ctx != null && smooth && !Theme.square)
            return Math.max(tr.width(Component.literal(s).setStyle(drawStyle(ctx, r))), width(tr, s, r, true));
        return width(tr, s, r, smooth);
    }

    public static int width(Font tr, String s, Role r, boolean smooth) {
        if (s == null || s.isEmpty()) return 0;
        if (smooth && !Theme.square) return tr.width(text(s, r, true));
        return r.scale == 1f ? tr.width(s) : Math.round(tr.width(s) * r.scale);
    }

    /**
     * Draw {@code s} upper-cased with {@code tracking} extra GUI pixels between letters: a small-caps header.
     * Smooth: each letter is placed on its own, at its true advance plus the tracking, snapped to a device pixel.
     * Otherwise: the letters joined by spaces in the scaled vanilla font, as the menu always spaced its headers.
     */
    public static void caps(GuiGraphics ctx, Font tr, String s, int x, int y, int color, Role r,
                            float tracking, boolean smooth) {
        if (s == null || s.isEmpty()) return;
        String up = capsText(s);
        smooth &= !Theme.square;
        if (!smooth) {
            draw(ctx, tr, spaced(up), x, y, color, r, false);
            return;
        }
        int c = Theme.fa(color);
        if (c >>> 24 == 0) return;
        Style st = drawStyle(ctx, r);
        Matrix3x2fStack m = ctx.pose();
        float pen = 0;
        for (int i = 0; i < up.length(); ) {
            int cp = up.codePointAt(i);
            i += Character.charCount(cp);
            Component ch = Component.literal(new String(Character.toChars(cp))).setStyle(st);
            if (!Character.isWhitespace(cp)) {
                // Each glyph's origin lands on a whole device pixel after the full transform (tracking makes the pen
                // fractional; a half-pixel origin breaks 1 px stems: "PINNEC", "VISLALS").
                m.pushMatrix();
                try {
                    m.translate(x + pen, y);
                    m.transformPosition(0, 0, SNAP);
                    int gs = Theme.gs();
                    m.translateLocal((Math.round(SNAP.x * gs) - SNAP.x * gs) / gs, (Math.round(SNAP.y * gs) - SNAP.y * gs) / gs);
                    ctx.drawString(tr, ch, 0, 0, c, false);
                } finally {
                    m.popMatrix();
                }
            }
            pen += tr.getSplitter().stringWidth(ch) + tracking;
        }
    }

    /** A caps header in the menu language ("KEYS" or "Keys" both look up "Keys"), upper-cased. */
    private static String capsText(String s) {
        String t = Lang.tr(s);
        if (t.equals(s) && s.length() > 1 && s.equals(s.toUpperCase(Locale.ROOT)) && Lang.translating()) {
            String title = s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT);
            t = Lang.tr(title);
            if (t.equals(title)) t = s;
        }
        return t.toUpperCase(Locale.ROOT);
    }

    /** The width {@link #caps} takes for {@code s}, in GUI pixels (no tracking after the last letter). */
    public static int capsWidth(Font tr, String s, Role r, float tracking, boolean smooth) {
        if (s == null || s.isEmpty()) return 0;
        String up = capsText(s);
        smooth &= !Theme.square;
        if (!smooth) return width(tr, spaced(up), r, false);
        Style st = style(r, g());
        float pen = 0;
        int n = 0;
        for (int i = 0; i < up.length(); ) {
            int cp = up.codePointAt(i);
            i += Character.charCount(cp);
            pen += tr.getSplitter().stringWidth(Component.literal(new String(Character.toChars(cp))).setStyle(st));
            n++;
        }
        return Math.round(pen + tracking * Math.max(0, n - 1));
    }

    /**
     * The y to draw at so that {@code r}'s capital letters are optically centred on {@code centreY} (kit components
     * centre on cap height, not on the line box), snapped to a device pixel.
     */
    public static float centredY(Role r, float centreY, boolean smooth) {
        return Theme.snap(centreY + r.capHeight(smooth) / 2f - r.baseline());
    }

    /**
     * Draw {@code s} with tabular digits: every digit sits centred in a cell as wide as the widest digit ("0"), so a
     * changing number (FPS, counters, coordinates, timers, table columns) never jitters. Other characters keep their
     * own advance. Returns the width drawn.
     */
    public static int drawTabular(GuiGraphics ctx, Font tr, String s, int x, int y, int color, Role r, boolean smooth) {
        if (s == null || s.isEmpty()) return 0;
        int c = Theme.fa(menuText ? Tokens.readable(color) : color);
        float cell = digitCell(tr, r, smooth);
        float pen = 0;
        int start = 0;
        Matrix3x2fStack m = ctx.pose();
        for (int i = 0; i <= s.length(); i++) {
            boolean digit = i < s.length() && Character.isDigit(s.charAt(i));
            if (i == s.length() || digit) {
                if (i > start) { // the run of non-digits before this digit
                    String run = s.substring(start, i);
                    if (c >>> 24 != 0) drawAt(ctx, tr, run, x + pen, y, color, r, smooth, m);
                    pen += width(tr, run, r, smooth);
                }
                if (digit) {
                    String d = String.valueOf(s.charAt(i));
                    float w = width(tr, d, r, smooth);
                    if (c >>> 24 != 0) drawAt(ctx, tr, d, x + pen + (cell - w) / 2f, y, color, r, smooth, m);
                    pen += cell;
                }
                start = i + 1;
            }
        }
        return Math.round(pen);
    }

    /** The width {@link #drawTabular} takes for {@code s}. */
    public static int tabularWidth(Font tr, String s, Role r, boolean smooth) {
        if (s == null || s.isEmpty()) return 0;
        float cell = digitCell(tr, r, smooth), pen = 0;
        int start = 0;
        for (int i = 0; i <= s.length(); i++) {
            boolean digit = i < s.length() && Character.isDigit(s.charAt(i));
            if (i == s.length() || digit) {
                if (i > start) pen += width(tr, s.substring(start, i), r, smooth);
                if (digit) pen += cell;
                start = i + 1;
            }
        }
        return Math.round(pen);
    }

    private static float digitCell(Font tr, Role r, boolean smooth) {
        float w = 0;
        for (char ch = '0'; ch <= '9'; ch++) w = Math.max(w, width(tr, String.valueOf(ch), r, smooth));
        return w;
    }

    private static void drawAt(GuiGraphics ctx, Font tr, String s, float x, int y, int color, Role r, boolean smooth,
                               Matrix3x2fStack m) {
        float sx = Theme.snap(x);
        int ix = (int) Math.floor(sx);
        float frac = sx - ix;
        if (frac == 0f) { draw(ctx, tr, s, ix, y, color, r, smooth); return; }
        m.pushMatrix();
        try {
            m.translate(frac, 0);
            draw(ctx, tr, s, ix, y, color, r, smooth);
        } finally {
            m.popMatrix();
        }
    }

    /** The letters of {@code s} separated by single spaces: the vanilla-font stand-in for letter tracking. */
    public static String spaced(String s) {
        StringBuilder b = new StringBuilder(s.length() * 2);
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (i > 0) b.append(' ');
            b.appendCodePoint(cp);
            i += Character.charCount(cp);
        }
        return b.toString();
    }
}
