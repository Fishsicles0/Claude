package net.evadeclient.older.gpu;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/** An OpenGL texture: one of Evade's own, or a view of one the game made ({@link #of}, {@link #color}, {@link #depth}). */
public final class GpuTexture implements AutoCloseable {
    private final int id;
    private final int width, height;
    private final TextureFormat format;
    private final boolean own;
    /** The framebuffer that draws into this texture (0 = none yet; only Evade's own textures make one). */
    private int fbo;
    private boolean closed;

    private GpuTexture(int id, int width, int height, TextureFormat format, boolean own, int fbo) {
        this.id = id;
        this.width = width;
        this.height = height;
        this.format = format;
        this.own = own;
        this.fbo = fbo;
    }

    static GpuTexture create(int width, int height, TextureFormat format) {
        int id = GlStateManager._genTexture();
        GpuTexture t = new GpuTexture(id, width, height, format, true, 0);
        int before = bind(id);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        if (format == TextureFormat.DEPTH32)
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, width, height, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, null);
        else
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
        GlStateManager._bindTexture(before);
        return t;
    }

    /** The game's views, one object per texture for as long as it lives (callers compare them). */
    private static final Map<Object, GpuTexture> COLOR = new WeakHashMap<>(), DEPTH = new WeakHashMap<>(), TEXTURES = new WeakHashMap<>();

    /** A texture of the texture manager, or null for none. */
    public static GpuTexture of(AbstractTexture t) {
        if (t == null) return null;
        int id = t.getId();
        GpuTexture g = TEXTURES.get(t);
        if (g != null && g.id == id && !g.closed) return g;
        int before = bind(id);
        int w = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int h = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        GlStateManager._bindTexture(before);
        g = new GpuTexture(id, w, h, TextureFormat.RGBA8, false, 0);
        if (w > 0 && h > 0) TEXTURES.put(t, g); // not uploaded yet: asked again next time
        return g;
    }

    public static GpuTexture color(RenderTarget t) {
        int id = t.getColorTextureId();
        if (id <= 0) return null;
        GpuTexture g = COLOR.get(t);
        if (g != null && g.id == id && g.width == t.width && g.height == t.height && g.fbo == t.frameBufferId) return g;
        g = new GpuTexture(id, t.width, t.height, TextureFormat.RGBA8, false, t.frameBufferId);
        COLOR.put(t, g);
        return g;
    }

    public static GpuTexture depth(RenderTarget t) {
        int id = t.getDepthTextureId();
        if (id <= 0) return null;
        GpuTexture g = DEPTH.get(t);
        if (g != null && g.id == id && g.width == t.width && g.height == t.height) return g;
        g = new GpuTexture(id, t.width, t.height, TextureFormat.DEPTH32, false, 0);
        DEPTH.put(t, g);
        return g;
    }

    public int glId() { return id; }
    public int getWidth(int level) { return width >> level; }
    public int getHeight(int level) { return height >> level; }
    public TextureFormat getFormat() { return format; }
    public boolean isClosed() { return closed; }

    int framebuffer() {
        if (fbo != 0) return fbo;
        if (!own) throw new IllegalStateException("not a texture to draw into");
        int before = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        fbo = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, id, 0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, before);
        return fbo;
    }

    /** Binds {@code id} on the active unit and returns what was bound there. */
    static int bind(int id) {
        int before = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(id);
        return before;
    }

    public void setAddressMode(AddressMode u, AddressMode v) {
        int before = bind(id);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, u == AddressMode.REPEAT ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, v == AddressMode.REPEAT ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(before);
    }

    public void setTextureFilter(FilterMode min, FilterMode mag, boolean mipmaps) {
        int before = bind(id);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, min == FilterMode.LINEAR
                ? mipmaps ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_LINEAR
                : mipmaps ? GL11.GL_NEAREST_MIPMAP_LINEAR : GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, mag == FilterMode.LINEAR ? GL11.GL_LINEAR : GL11.GL_NEAREST);
        GlStateManager._bindTexture(before);
    }

    public void setTextureFilter(FilterMode filter, boolean mipmaps) { setTextureFilter(filter, filter, mipmaps); }

    /** The settings {@link #setParameters} puts back. */
    public int[] parameters() {
        int before = bind(id);
        int[] p = {GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S), GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T),
                GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER), GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER)};
        GlStateManager._bindTexture(before);
        return p;
    }

    public void setParameters(int[] p) {
        int before = bind(id);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, p[0]);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, p[1]);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, p[2]);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, p[3]);
        GlStateManager._bindTexture(before);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        if (!own) return;
        GlStateManager._deleteTexture(id);
        if (fbo != 0) GlStateManager._glDeleteFramebuffers(fbo);
    }
}
