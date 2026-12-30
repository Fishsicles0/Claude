package net.evadeclient.hud;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
//#if MC26
//$$ import com.mojang.renderpearl.api.GpuFormat;
//#else
import com.mojang.blaze3d.textures.TextureFormat;
//#endif
import net.evadeclient.EvadeClient;
import net.evadeclient.render.ScreenPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;

import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.function.Supplier;

/**
 * How bright the world is behind each part of the screen, for Adaptive Background: HUD plates get denser over a bright
 * sky or snow and lighter in a cave, so their text always reads.
 *
 * <p>Four times a second, right after the world is drawn and before the HUD, the picture is shrunk to {@value #W} x
 * {@value #H} on the graphics card (a jump to an eighth of the size, then halvings) and copied back without waiting for
 * it; the numbers arrive a frame or two later. Nothing runs while no widget asks, and if the copy ever fails the plates
 * keep their fixed opacity for the rest of the session. Render thread only; no allocation between readings.
 */
public final class SceneLight {
    private SceneLight() {}

    /** The reading's size: about one cell per 60 pixels of a 1080p screen. */
    public static final int W = 32, H = 18;
    private static final long PERIOD_NS = 250_000_000L, IDLE_NS = 2_000_000_000L;
    private static final Supplier<String> LABEL = () -> "Evade scene light";

    private static final float[] LUMA = new float[W * H];
    private static final int[] PX = new int[W * H];
    private static int version;
    private static boolean known, broken, pending;
    private static long wantedAt, readAt, sentAt;

    private static GpuTexture[] tex;
    private static GpuTextureView[] views;
    private static GpuBuffer buffer;
    private static int srcW, srcH;

    /** Test hook: a fixed brightness (0 to 1) everywhere instead of the real reading; negative for the real one. */
    public static float forced = -1f;

    /** A widget with Adaptive Background is on screen: keep reading. */
    public static void want() { wantedAt = System.nanoTime(); }

    /** Goes up with every reading; widgets compare it to skip work between readings. */
    public static int version() { return forced >= 0f ? Integer.MIN_VALUE + Math.round(forced * 1000f) : version; }

    public static boolean broken() { return broken; }

    /**
     * Brightness (0 black to 1 white, as shown on screen) behind a box given in fractions of the screen, leaning
     * towards its brightest part, or -1 while it isn't known.
     */
    public static float behind(float x1, float y1, float x2, float y2) {
        if (forced >= 0f) return forced;
        if (!known) return -1f;
        int cx1 = cell(x1, W), cx2 = Math.max(cx1, cell(x2 - 1e-4f, W)), cy1 = cell(y1, H), cy2 = Math.max(cy1, cell(y2 - 1e-4f, H));
        float sum = 0, max = 0;
        for (int y = cy1; y <= cy2; y++) {
            for (int x = cx1; x <= cx2; x++) {
                float l = LUMA[y * W + x];
                sum += l;
                if (l > max) max = l;
            }
        }
        return (sum / ((cx2 - cx1 + 1) * (cy2 - cy1 + 1)) + max) / 2f;
    }

    private static int cell(float f, int n) { return Math.max(0, Math.min(n - 1, (int) (f * n))); }

    /** After the world (and its effects) and before the HUD, every frame; {@code world}: a world was drawn. */
    public static void afterWorld(boolean world) {
        if (!world) { known = false; return; }
        long now = System.nanoTime();
        if (broken || forced >= 0f) return;
        if (now - wantedAt > IDLE_NS) {
            if (tex != null && !pending) release();
            return;
        }
        if (pending) {
            if (now - sentAt > 5_000_000_000L) fail("the copy never arrived", null);
            return;
        }
        if (now - readAt < PERIOD_NS) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        GpuTextureView src = main.getColorTextureView();
        if (src == null || main.width < W * 8 || main.height < H * 8) return;
        readAt = sentAt = now;
        try {
            prepare(main.width, main.height);
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            for (GpuTextureView dst : views) {
                ScreenPass.draw(LABEL, RenderPipelines.TRACY_BLIT, src, sampler, dst);
                src = dst;
            }
            pending = true;
            GpuBuffer b = buffer;
            RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(tex[tex.length - 1], b, 0L, () -> arrived(b), 0);
        } catch (RuntimeException e) {
            fail("shrinking the picture failed", e);
        }
    }

    private static void prepare(int w, int h) {
        if (tex != null && w == srcW && h == srcH) return;
        release();
        srcW = w;
        srcH = h;
        int n = 1;
        for (int x = w / 8, y = h / 8; x > W * 2 && y > H * 2; x /= 2, y /= 2) n++;
        tex = new GpuTexture[n + 1];
        views = new GpuTextureView[n + 1];
        var device = RenderSystem.getDevice();
        int x = w / 8, y = h / 8;
        for (int i = 0; i <= n; i++) {
            boolean last = i == n;
            int usage = GpuTexture.USAGE_RENDER_ATTACHMENT | (last ? GpuTexture.USAGE_COPY_SRC : GpuTexture.USAGE_TEXTURE_BINDING);
            //#if MC26
            //$$ tex[i] = device.createTexture("Evade scene light " + i, usage, GpuFormat.RGBA8_UNORM, last ? W : x, last ? H : y, 1, 1);
            //#else
            tex[i] = device.createTexture("Evade scene light " + i, usage, TextureFormat.RGBA8, last ? W : x, last ? H : y, 1, 1);
            //#endif
            views[i] = device.createTextureView(tex[i]);
            x = Math.max(W, x / 2);
            y = Math.max(H, y / 2);
        }
        buffer = device.createBuffer(LABEL, GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) W * H * 4);
    }

    private static void arrived(GpuBuffer b) {
        pending = false;
        if (b != buffer || b.isClosed()) return;
        try {
            //#if MC26
            //$$ try (var view = b.map(true, false)) {
            //#else
            try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(b, true, false)) {
            //#endif
                IntBuffer ints = view.data().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
                ints.get(PX, 0, W * H);
            }
        } catch (RuntimeException e) {
            fail("reading it back failed", e);
            return;
        }
        for (int y = 0; y < H; y++) {
            int row = (H - 1 - y) * W; // the texture's first row is the bottom of the screen
            for (int x = 0; x < W; x++) {
                int c = PX[row + x];
                LUMA[y * W + x] = (0.2126f * (c & 255) + 0.7152f * (c >> 8 & 255) + 0.0722f * (c >> 16 & 255)) / 255f;
            }
        }
        known = true;
        version++;
    }

    private static void fail(String what, Throwable t) {
        EvadeClient.LOG.warn("Adaptive Background: {}, using a fixed opacity from now on", what, t);
        broken = true;
        known = false;
        pending = false;
        version++;
        release();
    }

    private static void release() {
        if (views != null) for (GpuTextureView v : views) if (v != null) v.close();
        if (tex != null) for (GpuTexture t : tex) if (t != null) t.close();
        if (buffer != null) buffer.close();
        views = null;
        tex = null;
        buffer = null;
    }
}
