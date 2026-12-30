package net.evadeclient.older;

import com.mojang.blaze3d.platform.NativeImage;

/** Pixels as ARGB; this version's NativeImage keeps red and blue the other way round. */
public final class Pixels {
    private Pixels() {}

    /** ARGB to ABGR and back. */
    public static int swap(int c) { return c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF; }

    public static int get(NativeImage img, int x, int y) { return swap(img.getPixelRGBA(x, y)); }
    public static void set(NativeImage img, int x, int y, int argb) { img.setPixelRGBA(x, y, swap(argb)); }
    public static void fill(NativeImage img, int x, int y, int w, int h, int argb) { img.fillRect(x, y, w, h, swap(argb)); }

    public static int[] all(NativeImage img) {
        int[] px = img.getPixelsRGBA();
        for (int i = 0; i < px.length; i++) px[i] = swap(px[i]);
        return px;
    }

    /** White as see-through as {@code alpha} (0 to 1) says. */
    public static int white(float alpha) { return Math.round(alpha * 255) << 24 | 0xFFFFFF; }
}
