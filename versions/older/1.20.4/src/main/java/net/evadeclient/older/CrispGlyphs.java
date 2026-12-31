package net.evadeclient.older;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Later versions fit small letters to the pixels (hinting); this version's font library can't, so a thin stem that falls
 * between two pixels came out as two grey ones. Every letter of an Evade font is moved by up to half a pixel to where it
 * is sharpest, and a font whose stems are thinner than a pixel is drawn a little stronger.
 */
public final class CrispGlyphs {
    /** Letters larger than this have stems of several pixels: nothing to gain. */
    private static final int MAX_SIZE = 40;
    private static final int STEPS = 8;
    private static final float MAX_BOOST = 1.7f;
    private static final Map<Long, CrispGlyphs> FONTS = new ConcurrentHashMap<>();

    /** Set on a thread that only checks which letters exist (FontFinishMixin). */
    public static final ThreadLocal<Boolean> ASKING = new ThreadLocal<>();

    private final float scale;
    private final float boost;
    private final Int2FloatOpenHashMap shifts = new Int2FloatOpenHashMap();

    private CrispGlyphs(STBTTFontinfo font, float scale) {
        this.scale = scale;
        int peak = 0;
        for (char stem : new char[]{'l', 'I', '1'}) {
            int glyph = STBTruetype.stbtt_FindGlyphIndex(font, stem);
            if (glyph != 0) peak = Math.max(peak, (int) (measure(font, glyph, shift(font, glyph)) & 0xFF));
        }
        boost = peak == 0 ? 1f : Math.min(MAX_BOOST, 255f / peak);
    }

    public static void add(STBTTFontinfo font, float scale, int pixels) {
        if (pixels <= MAX_SIZE) FONTS.put(font.address(), new CrispGlyphs(font, scale));
    }

    public static void remove(STBTTFontinfo font) {
        if (font != null) FONTS.remove(font.address());
    }

    /** How far to move the letter to the right, or {@code otherwise} for a font that isn't Evade's. */
    public static float shift(STBTTFontinfo font, int glyph, float otherwise) {
        CrispGlyphs f = FONTS.get(font.address());
        return f == null || ASKING.get() != null ? otherwise : f.shift(font, glyph);
    }

    /** Draws the letter's box ({@code w} x {@code h} in a picture {@code row} wide) stronger if its font asks for it. */
    public static void strengthen(STBTTFontinfo font, long pixels, int row, int w, int h) {
        CrispGlyphs f = FONTS.get(font.address());
        if (f == null || f.boost <= 1.01f) return;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                long p = pixels + (long) y * row + x;
                int v = MemoryUtil.memGetByte(p) & 0xFF;
                if (v != 0) MemoryUtil.memPutByte(p, (byte) Math.min(255, Math.round(v * f.boost)));
            }
    }

    private synchronized float shift(STBTTFontinfo font, int glyph) {
        if (shifts.containsKey(glyph)) return shifts.get(glyph);
        long most = -1;
        float best = 0;
        for (int i = 0; i <= STEPS; i++) { // 0, 1/8, -1/8, 2/8 ...: an equal result keeps the smaller move
            float s = (i + 1) / 2 * (i % 2 == 0 ? -1f : 1f) / STEPS;
            long sharp = measure(font, glyph, s) >> 8;
            if (sharp > most + most / 50) { most = sharp; best = s; }
        }
        shifts.put(glyph, best);
        return best;
    }

    /** The letter drawn with this move: its brightest pixel in the low 8 bits, above them how much it stands out (the squares' sum). */
    private long measure(STBTTFontinfo font, int glyph, float shift) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer x0 = stack.mallocInt(1), y0 = stack.mallocInt(1), x1 = stack.mallocInt(1), y1 = stack.mallocInt(1);
            STBTruetype.stbtt_GetGlyphBitmapBoxSubpixel(font, glyph, scale, scale, shift, 0, x0, y0, x1, y1);
            int w = x1.get(0) - x0.get(0), h = y1.get(0) - y0.get(0);
            if (w <= 0 || h <= 0) return 0;
            ByteBuffer out = MemoryUtil.memCalloc(w * h);
            try {
                STBTruetype.stbtt_MakeGlyphBitmapSubpixel(font, out, w, h, w, scale, scale, shift, 0, glyph);
                long squares = 0;
                int peak = 0;
                for (int i = 0; i < w * h; i++) {
                    int v = out.get(i) & 0xFF;
                    squares += (long) v * v;
                    peak = Math.max(peak, v);
                }
                return squares << 8 | peak;
            } finally {
                MemoryUtil.memFree(out);
            }
        }
    }
}
