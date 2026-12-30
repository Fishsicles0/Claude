package net.evadeclient.gametest;

import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Pixel checks for the GUI kit: a text legibility probe screen and a framebuffer grab. */
final class KitCheckScreens {
    private KitCheckScreens() {}

    /** The probe string: thin stems that drop out first when a glyph atlas is minified or misplaced. */
    static final String PROBE = "Hold Il1| tlf";

    /** One probe line: a role drawn under a matrix scale. */
    record Line(Role role, float scale, int y) {}

    /** One glyph's expected box in GUI px. */
    record Glyph(String what, float x1, float y1, float x2, float y2) {}

    /** White probe lines on black, each role under a matrix scale (1 = native, below 1 = a design-unit fit). */
    static final class Legibility extends Screen {
        final List<Line> lines = new ArrayList<>();
        final List<Glyph> glyphs = new ArrayList<>();

        /** Draw the CAPS header probe instead of the role lines. */
        final boolean caps;

        Legibility() { this(false); }

        Legibility(boolean caps) {
            super(Component.literal("Legibility probe"));
            this.caps = caps;
            Role[] roles = {Role.TINY, Role.SMALL, Role.LABEL, Role.BODY};
            float[] scales = {1f, 0.71f, 0.5f};
            int y = 6;
            for (float s : scales) for (Role r : roles) { lines.add(new Line(r, s, y)); y += Math.round(20 * s) + 3; }
        }

        /** The menu's section headers that broke up at 854 ("PINNEC", "VISLALS", "OPTICI-S"), in the CAPS role and in the
         *  Compact CAPS role, under fits 1 and 1.5. */
        static final String CAPS_PROBE = "PINNED VISUALS OPTIONS 118";

        @Override
        public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
            ctx.fill(0, 0, width, height, 0xFF000000);
            glyphs.clear();
            var tr = Minecraft.getInstance().font;
            int cy = 8;
            if (caps) for (float s : new float[]{1f, 1.5f}) for (boolean compact : new boolean[]{false, true}) {
                Role r = compact ? UiFont.CAPS_COMPACT : Role.CAPS;
                float track = compact ? UiFont.CAPS_COMPACT_TRACKING : 0.9f;
                int lx = 8;
                var m = ctx.pose();
                m.pushMatrix();
                m.translate(lx, cy);
                m.scale(s, s);
                UiFont.caps(ctx, tr, CAPS_PROBE, 0, 0, 0xFFFFFFFF, r, track, true);
                int g = UiFont.drawG(ctx);
                m.popMatrix();
                float pen = 0, base = r.baseline(), cap = r.capHeight(true);
                String drawn = UiFont.sectionText(CAPS_PROBE); // section labels are drawn in sentence case, untracked
                for (int i = 0; i < drawn.length(); i++) {
                    String ch = String.valueOf(drawn.charAt(i));
                    float adv = UiFont.widthAt(tr, ch, r, g);
                    if (!ch.equals(" "))
                        glyphs.add(new Glyph("CAPS " + r + "@" + s + " '" + ch + "'", lx + pen * s, cy + (base - cap) * s, lx + (pen + adv) * s, cy + base * s));
                    pen += adv;
                }
                cy += Math.round(16 * s);
            }
            if (caps) return;
            for (Line l : lines) {
                var m = ctx.pose();
                m.pushMatrix();
                m.translate(8, l.y());
                m.scale(l.scale(), l.scale());
                if (net.evadeclient.util.Theme.deviceScale(ctx) < 0.99f) { m.popMatrix(); continue; } // under 1 device px per px: no text can be legible
                // What a compliant screen does: below the legibility floor it renders the role one step (or more) up.
                Role r = UiFont.floorRole(l.role(), net.evadeclient.util.Theme.deviceScale(ctx));
                int g = UiFont.drawG(ctx);
                UiFont.draw(ctx, tr, PROBE, 0, 0, 0xFFFFFFFF, r, true);
                m.popMatrix();
                float base = r.baseline(), cap = r.capHeight(true);
                for (int i = 0; i < PROBE.length(); i++) {
                    char ch = PROBE.charAt(i);
                    if (ch == ' ') continue;
                    float a = UiFont.widthAt(tr, PROBE.substring(0, i), r, g), b = UiFont.widthAt(tr, PROBE.substring(0, i + 1), r, g);
                    glyphs.add(new Glyph(l.role() + "->" + r + "@" + l.scale() + " '" + ch + "'", 8 + a * l.scale(), l.y() + (base - cap) * l.scale(),
                            8 + b * l.scale(), l.y() + base * l.scale()));
                }
            }
        }

        @Override public boolean isPauseScreen() { return false; }
    }

    /**
     * Copies the current framebuffer into {@code out} as ARGB pixels, top row first ({@code [w, h, pixels...]}), once
     * the GPU copy completes. Call on the render thread; poll {@code out} from the test thread.
     */
    static void grab(AtomicReference<int[]> out) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), img -> {
            try (NativeImage im = img) {
                int w = im.getWidth(), h = im.getHeight();
                int[] px = new int[w * h + 2];
                px[0] = w;
                px[1] = h;
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[2 + y * w + x] = im.getPixel(x, y);
                out.set(px);
            }
        });
    }

    /** Glyphs (of the legibility screen) whose box has no pixel above 60% white: a dropped stem. */
    static List<String> dropped(Legibility s, int[] px, int gs) {
        List<String> bad = new ArrayList<>();
        int w = px[0], h = px[1];
        for (Glyph g : s.glyphs) {
            int x1 = (int) Math.floor(g.x1() * gs) - 1, x2 = (int) Math.ceil(g.x2() * gs) + 1;
            int y1 = (int) Math.floor(g.y1() * gs) - 2, y2 = (int) Math.ceil(g.y2() * gs) + 2;
            int best = 0;
            for (int y = Math.max(0, y1); y < Math.min(h, y2); y++)
                for (int x = Math.max(0, x1); x < Math.min(w, x2); x++) {
                    int c = px[2 + y * w + x];
                    best = Math.max(best, Math.min(c >> 16 & 255, Math.min(c >> 8 & 255, c & 255)));
                }
            if (best < 153) bad.add(g.what() + "=" + best);
        }
        return bad;
    }

    /** Share of pixels that read as red (hue 350-10 degrees, saturation above 0.5, value above 0.4). */
    static double redShare(int[] px) {
        int n = px.length - 2, red = 0;
        float[] hsv = new float[3];
        for (int i = 2; i < px.length; i++) {
            int c = px[i];
            java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, hsv);
            float hue = hsv[0] * 360f;
            if ((hue >= 350f || hue <= 10f) && hsv[1] > 0.5f && hsv[2] > 0.4f) red++;
        }
        return n == 0 ? 0 : red / (double) n;
    }
}
