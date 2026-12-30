package net.evadeclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Evade's interface font (Inter) for 1.8.9. Every glyph is rasterised at the exact pixel size it is shown at, in four
 * horizontal sub-pixel positions, so text is as sharp as the screen allows at any GUI scale and keeps its spacing.
 */
public final class Type {
    public static final Type BODY = new Type("inter-medium"), STRONG = new Type("inter-semibold"), DISPLAY = new Type("inter-display-bold");

    private static final int ATLAS = 1024;
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private final String file;
    private Font font;
    private final Map<Integer, Atlas> atlases = new HashMap<Integer, Atlas>();

    private Type(String file) { this.file = file; }

    private static final class Glyph { float u1, v1, u2, v2; int w, h, left, top; }

    private static final class Atlas {
        Font font, fallback;
        int texture, x = 1, y = 1, row;
        final Map<Integer, Glyph> glyphs = new HashMap<Integer, Glyph>();
        final Map<Character, Float> advance = new HashMap<Character, Float>();

        Font fontFor(char c) { return font.canDisplay(c) ? font : fallback; }

        float advance(char c) {
            Float a = advance.get(c);
            if (a == null) advance.put(c, a = fontFor(c).createGlyphVector(FRC, new char[] {c}).getGlyphMetrics(0).getAdvance());
            return a;
        }

        Glyph glyph(char c, int sub) {
            int key = c << 2 | sub;
            Glyph g = glyphs.get(key);
            if (g != null) return g;
            GlyphVector gv = fontFor(c).createGlyphVector(FRC, new char[] {c});
            java.awt.Rectangle b = gv.getPixelBounds(FRC, sub / 4f, 0);
            g = new Glyph();
            if (b.width <= 0 || b.height <= 0) { glyphs.put(key, g); return g; }
            int w = b.width + 2, h = b.height + 2;
            if (x + w + 1 > ATLAS) { x = 1; y += row + 1; row = 0; }
            if (y + h + 1 > ATLAS) { // full: start over, what is still needed is drawn again
                glyphs.clear();
                x = y = 1;
                row = 0;
            }
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D gr = img.createGraphics();
            gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            gr.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            gr.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            gr.setColor(Color.WHITE);
            gr.drawGlyphVector(gv, 1 - b.x + sub / 4f, 1 - b.y);
            gr.dispose();
            GlStateManager.bindTexture(texture);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, Images.white(img));
            g.u1 = x / (float) ATLAS; g.v1 = y / (float) ATLAS;
            g.u2 = (x + w) / (float) ATLAS; g.v2 = (y + h) / (float) ATLAS;
            g.w = w; g.h = h; g.left = b.x - 1; g.top = b.y - 1;
            x += w + 1;
            row = Math.max(row, h);
            glyphs.put(key, g);
            return g;
        }
    }

    private Atlas atlas(int px) {
        Atlas a = atlases.get(px);
        if (a != null) return a;
        if (font == null) {
            try (InputStream in = Type.class.getResourceAsStream("/assets/evade/font/" + file + ".ttf")) {
                font = Font.createFont(Font.TRUETYPE_FONT, in);
            } catch (Exception e) {
                font = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
            }
        }
        a = new Atlas();
        a.font = font.deriveFont((float) px);
        a.fallback = new Font(Font.SANS_SERIF, Font.PLAIN, px);
        a.texture = GL11.glGenTextures();
        GlStateManager.bindTexture(a.texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        ByteBuffer clear = BufferUtils.createByteBuffer(ATLAS * ATLAS * 4);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, ATLAS, ATLAS, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, clear);
        atlases.put(px, a);
        return a;
    }

    private static int px(float size) { return Math.max(5, Math.round(size * Gfx.density())); }

    /** Width in units at {@code size}. */
    public float width(String s, float size) {
        Atlas a = atlas(px(size));
        float w = 0;
        for (int i = 0; i < s.length(); i++) w += a.advance(s.charAt(i));
        return w / Gfx.density();
    }

    /** Draw with the text's cap height centred on {@code cy}. */
    public void draw(String s, float x, float cy, float size, int color) { draw(s, x, cy, size, color, 0); }

    /** {@code tracking}: extra units between letters (small capital labels). */
    public void draw(String s, float x, float cy, float size, int color, float tracking) {
        if (s.isEmpty() || (color >>> 24) == 0) return;
        int px = px(size);
        Atlas a = atlas(px);
        float base = Gfx.basePixels(), pen = Gfx.gx(x) * base, step = tracking * Gfx.density();
        int baseline = Math.round(Gfx.gy(cy) * base + px * 0.727f / 2); // Inter's cap height is 0.727 em
        Tessellator t = Tessellator.getInstance();
        BufferBuilder b = t.getBuffer();
        GlStateManager.enableTexture();
        GlStateManager.enableBlend();
        GlStateManager.color(1, 1, 1, 1);
        b.begin(7, VertexFormats.POSITION_TEXTURE_COLOR);
        int al = Math.round((color >>> 24) * Gfx.fade), r = color >> 16 & 255, g = color >> 8 & 255, bl = color & 255;
        for (int i = 0; i < s.length(); i++) {
            float at = pen + step * i;
            pen += a.advance(s.charAt(i));
            Glyph q = a.glyph(s.charAt(i), sub(at));
            if (q.w == 0) continue;
            float x1 = (whole(at) + q.left) / base, y1 = (baseline + q.top) / base, x2 = x1 + q.w / base, y2 = y1 + q.h / base;
            b.vertex(x1, y2, 0).texture(q.u1, q.v2).color(r, g, bl, al).next();
            b.vertex(x2, y2, 0).texture(q.u2, q.v2).color(r, g, bl, al).next();
            b.vertex(x2, y1, 0).texture(q.u2, q.v1).color(r, g, bl, al).next();
            b.vertex(x1, y1, 0).texture(q.u1, q.v1).color(r, g, bl, al).next();
        }
        GlStateManager.bindTexture(a.texture); // last: drawing a new glyph for the first time uploads it
        t.draw();
    }

    private static int whole(float at) { return (int) Math.floor(at + 0.125f); }
    private static int sub(float at) { return Math.max(0, Math.min(3, (int) ((at + 0.125f - whole(at)) * 4))); }

    public void centered(String s, float cx, float cy, float size, int color) { draw(s, cx - width(s, size) / 2, cy, size, color); }
    public void right(String s, float x, float cy, float size, int color) { draw(s, x - width(s, size), cy, size, color); }

    /** {@code s} cut with an ellipsis to fit {@code max} units. */
    public String fit(String s, float max, float size) {
        if (width(s, size) <= max) return s;
        while (s.length() > 1 && width(s + "\u2026", size) > max) s = s.substring(0, s.length() - 1);
        return s + "\u2026";
    }
}
