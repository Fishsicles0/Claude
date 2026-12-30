package net.evadeclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/** Icons and logos, area-filtered to the exact pixel size they are shown at, so they are never blurry or jagged. */
public final class Images {
    private Images() {}

    private static final class Img { int texture, w, h; }
    private static final Map<String, Img> CACHE = new HashMap<String, Img>();
    private static final Map<String, BufferedImage> SOURCES = new HashMap<String, BufferedImage>();

    /** Draw {@code textures/gui/<name>.png}, {@code h} units tall (width follows the picture). */
    public static void draw(String name, float x, float y, float h, int tint) {
        int px = Math.max(1, Math.round(h * Gfx.density()));
        String key = name + "@" + px;
        Img img = CACHE.get(key);
        if (img == null) CACHE.put(key, img = load(name, px));
        if (img.texture != 0) Gfx.image(img.texture, x, y, img.w, img.h, tint);
    }

    /** An icon by module-icon name ("sun", or "nav/hud" for the sidebar set). */
    public static void icon(String name, float cx, float cy, float size, int tint) {
        draw((name.indexOf('/') < 0 ? "hub/" : "") + name, cx - size / 2, cy - size / 2, size, tint);
    }

    private static BufferedImage source(String name) {
        if (SOURCES.containsKey(name)) return SOURCES.get(name);
        BufferedImage src = null;
        for (String suffix : new String[] {"_96", ""}) {
            try (InputStream in = Images.class.getResourceAsStream("/assets/evade/textures/gui/" + name + suffix + ".png")) {
                if (in != null) { src = ImageIO.read(in); break; }
            } catch (Exception ignored) { }
        }
        SOURCES.put(name, src);
        return src;
    }

    public static boolean exists(String name) { return source(name) != null; }

    private static Img load(String name, int h) {
        Img img = new Img();
        BufferedImage src = source(name);
        if (src == null) return img;
        img.h = h;
        img.w = Math.max(1, Math.round(h * src.getWidth() / (float) src.getHeight()));
        ByteBuffer buf = BufferUtils.createByteBuffer(img.w * img.h * 4);
        double sx = src.getWidth() / (double) img.w, sy = src.getHeight() / (double) img.h;
        for (int y = 0; y < img.h; y++) for (int x = 0; x < img.w; x++) {
            double r = 0, g = 0, b = 0, a = 0, n = 0;
            double x1 = x * sx, x2 = x1 + sx, y1 = y * sy, y2 = y1 + sy;
            for (int j = (int) y1; j < Math.min(src.getHeight(), Math.ceil(y2)); j++) for (int i = (int) x1; i < Math.min(src.getWidth(), Math.ceil(x2)); i++) {
                double w = (Math.min(i + 1, x2) - Math.max(i, x1)) * (Math.min(j + 1, y2) - Math.max(j, y1));
                int c = src.getRGB(i, j);
                double ca = (c >>> 24) * w;
                r += (c >> 16 & 255) * ca; g += (c >> 8 & 255) * ca; b += (c & 255) * ca; a += ca; n += w;
            }
            buf.put((byte) (a > 0 ? Math.round(r / a) : 255)).put((byte) (a > 0 ? Math.round(g / a) : 255)).put((byte) (a > 0 ? Math.round(b / a) : 255)).put((byte) Math.round(a / n));
        }
        ((java.nio.Buffer) buf).flip();
        img.texture = GL11.glGenTextures();
        GlStateManager.bindTexture(img.texture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, img.w, img.h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        return img;
    }

    /** A drawn glyph as white pixels with its coverage as alpha. */
    static ByteBuffer white(BufferedImage img) {
        ByteBuffer buf = BufferUtils.createByteBuffer(img.getWidth() * img.getHeight() * 4);
        for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++)
            buf.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) (img.getRGB(x, y) >>> 24));
        ((java.nio.Buffer) buf).flip();
        return buf;
    }
}
