package net.evadeclient.gui.title;

import net.evadeclient.EvadeClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Identifier;

import java.io.InputStream;

/**
 * Art direction for the main menu's panorama: picks the turn at which the panorama behind the logo is calm. It reads
 * the six cube faces once (whatever resource pack supplies them), and for each candidate turn projects the logo's
 * box on screen into the cube exactly as the game's cube map renderer does (85 degree vertical field of view, the
 * pitch and turn it is drawn with, plus the parallax and idle sway the menu adds) and measures how bright and busy
 * the panorama is there. The quietest turn wins, so no bright block, moon or sky edge sits behind the letters.
 */
public final class PanoramaYaw {
    private PanoramaYaw() {}

    private static final Identifier BASE = Identifier.ofVanilla("textures/gui/title/background/panorama");
    /** GL cube map layer order (+X, -X, +Y, -Y, +Z, -Z) to the panorama file suffixes, as the game uploads them. */
    private static final String[] LAYER_FILES = {"_1.png", "_3.png", "_5.png", "_4.png", "_0.png", "_2.png"};
    private static final int S = 64;
    private static float[][] faces;
    private static boolean failed;

    /** Loads (or reloads, after a resource reload) the faces as 64x64 luminance maps. */
    public static void reload() {
        faces = null;
        failed = false;
    }

    private static boolean load() {
        if (faces != null) return true;
        if (failed) return false;
        try {
            var rm = MinecraftClient.getInstance().getResourceManager();
            float[][] out = new float[6][];
            for (int i = 0; i < 6; i++) {
                Identifier id = BASE.withSuffixedPath(LAYER_FILES[i]);
                var res = rm.getResource(id);
                if (res.isEmpty()) { failed = true; return false; }
                try (InputStream in = res.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
                    float[] lum = new float[S * S];
                    int w = img.getWidth(), h = img.getHeight();
                    for (int y = 0; y < S; y++) {
                        for (int x = 0; x < S; x++) {
                            int c = img.getColorArgb(Math.min(w - 1, (x * w + w / 2) / S), Math.min(h - 1, (y * h + h / 2) / S));
                            lum[y * S + x] = (0.2126f * (c >> 16 & 255) + 0.7152f * (c >> 8 & 255) + 0.0722f * (c & 255)) / 255f;
                        }
                    }
                    out[i] = lum;
                }
            }
            faces = out;
            return true;
        } catch (Exception e) {
            EvadeClient.LOG.warn("Title Screen: couldn’t read the panorama for its framing", e);
            failed = true;
            return false;
        }
    }

    /** The panorama's luminance in cube direction (x, y, z), as the GL cube map samples it. */
    private static float sample(float x, float y, float z) {
        float ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        int face;
        float sc, tc, ma;
        if (ax >= ay && ax >= az) { ma = ax; if (x > 0) { face = 0; sc = -z; } else { face = 1; sc = z; } tc = -y; }
        else if (ay >= az) { ma = ay; if (y > 0) { face = 2; tc = z; } else { face = 3; tc = -z; } sc = x; }
        else { ma = az; if (z > 0) { face = 4; sc = x; } else { face = 5; sc = -x; } tc = -y; }
        float s = (sc / ma + 1f) / 2f, t = (tc / ma + 1f) / 2f;
        int px = Math.max(0, Math.min(S - 1, (int) (s * S))), py = Math.max(0, Math.min(S - 1, (int) (t * S)));
        return faces[face][py * S + px];
    }

    /**
     * How bright and busy the panorama is behind the NDC box (x1, y1)-(x2, y2) (y up) when drawn with this pitch and
     * yaw (the renderer's own parameters): the share of bright samples plus the luminance spread.
     */
    private static float busy(float x1, float y1, float x2, float y2, float aspect, float pitchDeg, float yawDeg) {
        float tanH = (float) Math.tan(Math.toRadians(42.5));
        float a = (float) Math.toRadians(-pitchDeg), b = (float) Math.toRadians(-yawDeg);
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
        int nx = 16, ny = 8, bright = 0, n = 0;
        float sum = 0, sum2 = 0;
        for (int j = 0; j < ny; j++) {
            float vy0 = y1 + (y2 - y1) * (j + 0.5f) / ny;
            for (int i = 0; i < nx; i++) {
                float vx0 = x1 + (x2 - x1) * (i + 0.5f) / nx;
                // View direction, then rotX(pi), rotX(-pitch), rotY(-yaw): the inverse of the renderer's model view.
                float x = vx0 * tanH * aspect, y = -vy0 * tanH, z = 1f;
                float y2r = y * ca - z * sa, z2 = y * sa + z * ca;
                float x3 = x * cb + z2 * sb, z3 = -x * sb + z2 * cb;
                float l = sample(x3, y2r, z3);
                if (l > 0.32f) bright++;
                sum += l;
                sum2 += l * l;
                n++;
            }
        }
        float mean = sum / n, var = Math.max(0, sum2 / n - mean * mean);
        return bright / (float) n + var * 8f + mean * 0.25f;
    }

    private static float cachedFor = Float.NaN, cachedTurn = Float.NaN;

    /**
     * The panorama turn (the game's {@code turn}, degrees) with the calmest panorama behind the box: NDC
     * (x1, y1)-(x2, y2), y up, at {@code aspect} (width / height) and base pitch {@code pitchDeg}. The menu's parallax
     * (up to {@code swayDeg} either way) is included, so the whole range it moves through stays calm. NaN when the
     * panorama can't be read.
     */
    public static float best(float x1, float y1, float x2, float y2, float aspect, float pitchDeg, float swayDeg) {
        float key = x1 * 7 + y1 * 13 + x2 * 17 + y2 * 19 + aspect * 23 + pitchDeg;
        if (key == cachedFor && faces != null) return cachedTurn;
        if (!load()) return Float.NaN;
        float best = Float.NaN, bestScore = Float.MAX_VALUE;
        for (int t = 0; t < 360; t += 3) {
            float worst = 0;
            for (float off = -swayDeg; off <= swayDeg + 0.01f; off += Math.max(1f, swayDeg / 3f)) {
                worst = Math.max(worst, busy(x1, y1, x2, y2, aspect, pitchDeg, -(t + off)));
            }
            if (worst < bestScore) { bestScore = worst; best = t; }
        }
        cachedFor = key;
        cachedTurn = best;
        return best;
    }
}
