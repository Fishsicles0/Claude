package net.evadeclient.render.ui;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.Motion;
import net.evadeclient.util.GpuInfo;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.util.Identifier;

import java.util.OptionalInt;

/**
 * Evade Glass: the backdrop source and the material's settings.
 *
 * <p><b>Backdrop.</b> Glass shapes (Full) are drawn by the {@code ui_shape_glass_N} pipelines, which read two textures:
 * the scene behind them, lightly blurred at 1/2 resolution (what the lip refracts) and heavily blurred at 1/4 (the
 * frost). The GUI renderer is split right before the first draw that uses slot N's pipeline
 * ({@code mixin/GuiRendererGlassMixin}): the open render pass ends, {@link #capture} downsamples the main framebuffer
 * as it is at that moment (world or panorama, vanilla's menu blur if it ran, and every GUI layer drawn so far) through
 * a dual-Kawase chain (1/2, 1/4, 1/8, 1/16 and back up to 1/4: six tiny full-screen passes, no readback), and the GUI
 * pass resumes. So the glass always shows exactly what is behind it, it never calls {@code applyBlur} (the once-per-frame
 * rule is untouched), and nothing runs on frames without Full glass. Slot 0 is for surfaces on the scene (title cards,
 * dock, wardrobe stage); slot 1 is captured again later in the frame for surfaces over other Evade UI (dialogs, menu
 * toasts), so they refract the window under them and not a hole through it. Never in the HUD.
 *
 * <p><b>Levels.</b> Full: refraction, dispersion, frost, adaptive tint, specular and morph. Lite: the tint over what is
 * already drawn (vanilla's menu blur has frosted it) with the same lip lighting and morph, no backdrop reads at all.
 * Off: the solid surfaces. Auto (the default) is Full on a real GPU and Lite on a software renderer; Reduce
 * Transparency, High Contrast, the Classic theme and a failed shader always win (Off, or Lite for a failed glass
 * shader). An Iris shader pack also drops Full to Lite (packs may replace the framebuffer the copy reads).
 */
public final class Glass {
    private Glass() {}

    /** Backdrop slots: 0 = over the scene, 1 = over other Evade UI. */
    public static final int SLOTS = 2;

    public enum Mode { FULL, LITE, OFF }

    // ------------------------------------------------------------------ mode

    /** Tests: force a level (null = the setting). */
    public static Mode forced;
    private static boolean broken;

    /** The Client Settings value: "Auto", "Full", "Lite" or "Off". */
    public static String setting() {
        try {
            var cs = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
            return cs == null ? "Auto" : cs.glass.get();
        } catch (Throwable t) {
            return "Auto";
        }
    }

    /** What Auto picks on this machine: Lite on a software renderer, Full on a real GPU. */
    public static Mode auto() {
        String r = GpuInfo.renderer();
        if (!r.equals(autoFor)) { autoFor = r; autoMode = GpuInfo.classify(r) == GpuInfo.Kind.SOFTWARE ? Mode.LITE : Mode.FULL; }
        return autoMode;
    }

    private static String autoFor;
    private static Mode autoMode = Mode.FULL;

    /** The level in effect right now (Off in the HUD, the Classic theme, Reduce Transparency and High Contrast). */
    public static Mode mode() {
        if (UiShape.inLegacyScope() || !UiShape.available() || Theme.square) return Mode.OFF;
        if (Tokens.reduceTransparency || Tokens.highContrast) return Mode.OFF;
        long now = System.nanoTime();
        if (cachedFor == forced && now - cachedAt < 100_000_000L && cached != null) return cached;
        Mode m = forced;
        if (m == null) m = switch (setting()) {
            case "Full" -> Mode.FULL;
            case "Lite" -> Mode.LITE;
            case "Off" -> Mode.OFF;
            default -> auto();
        };
        if (m == Mode.FULL && (broken || !UiShape.glassCompiled() || irisPack())) m = Mode.LITE;
        cached = m; cachedAt = now; cachedFor = forced;
        return m;
    }

    // The setting-derived level, re-read ten times a second (mode() is asked per surface).
    private static Mode cached, cachedFor;
    private static long cachedAt;

    /** Whether glass draws at all (Full or Lite). */
    public static boolean on() { return mode() != Mode.OFF; }

    /** Whether indicators may stretch and merge while they move (glass on and Animations at Full). */
    public static boolean morph() { return mode() != Mode.OFF && Motion.level() == Motion.Level.FULL; }

    private static Boolean irisLoaded;
    private static long irisCheckedAt;
    private static boolean irisInUse;

    /** Whether an Iris shader pack is in use (checked once a second, by reflection). */
    static boolean irisPack() {
        if (irisLoaded == null) irisLoaded = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris");
        if (!irisLoaded) return false;
        long now = System.nanoTime();
        if (now - irisCheckedAt < 1_000_000_000L) return irisInUse;
        irisCheckedAt = now;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object inst = api.getMethod("getInstance").invoke(null);
            irisInUse = (Boolean) api.getMethod("isShaderPackInUse").invoke(inst);
        } catch (Throwable t) {
            irisInUse = false;
        }
        return irisInUse;
    }

    // ------------------------------------------------------------------ legibility

    /** Relative luminance (WCAG) of an ARGB colour's RGB. */
    public static double luminance(int argb) {
        return 0.2126 * lin((argb >> 16) & 255) + 0.7152 * lin((argb >> 8) & 255) + 0.0722 * lin(argb & 255);
    }

    private static double lin(int c) {
        double v = c / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    /** WCAG contrast ratio of two luminances. */
    public static double contrast(double la, double lb) {
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** The contrast secondary text keeps on glass over any backdrop (WCAG AA is 4.5; we hold 5.5 plus a margin). */
    public static final double SECONDARY_CONTRAST = 5.6;

    /** The dimmest text role allowed on glass (spec 4.4: n800). Colours below it are lifted by {@link #text}. */
    public static int textFloor() { return Tokens.N800; }

    /** {@code argb}, lifted to at least the glass text floor's luminance when glass is on (keeps its alpha). */
    public static int text(int argb) {
        if (!on() || luminance(argb) >= floorLum()) return argb;
        return (argb & 0xFF000000) | (textFloor() & 0xFFFFFF);
    }

    /** The most luminance glass behind text may have so the text floor keeps 4.5:1 (with a small safety margin). */
    public static float maxBackdropLum() {
        floorLum();
        return capLum;
    }

    // The text floor's luminance and the cap, re-derived when the theme changes the floor colour.
    private static int floorFor = 1;
    private static double floorL;
    private static float capLum;
    private static final java.util.HashMap<Integer, Float> LITE = new java.util.HashMap<>();

    private static double floorLum() {
        int f = textFloor();
        if (f != floorFor) {
            floorFor = f;
            floorL = luminance(f);
            capLum = (float) Math.max(0.004, (floorL + 0.05) / SECONDARY_CONTRAST - 0.05);
            LITE.clear();
        }
        return floorL;
    }

    /**
     * Lite: the least tint alpha that keeps the composite of {@code tint} over a pure white backdrop at or below
     * {@link #maxBackdropLum} (blending happens on sRGB values, as the GPU does).
     */
    public static float liteAlpha(int tint) {
        // 6% under the cap: the rim light and the frost grain add a little on top of the flat tint, and the
        // measured composite must still stay at or under the cap.
        double target = maxBackdropLum() * 0.94;
        Float hit = LITE.get(tint);
        if (hit != null) return hit;
        float lo = 0, hi = 1;
        for (int i = 0; i < 20; i++) {
            float a = (lo + hi) / 2;
            if (luminance(over(tint, 0xFFFFFFFF, a)) > target) lo = a; else hi = a;
        }
        LITE.put(tint, hi);
        return hi;
    }

    /** {@code top} at alpha {@code a} over {@code bottom} (RGB only). */
    public static int over(int top, int bottom, float a) {
        int r = Math.round(((top >> 16) & 255) * a + ((bottom >> 16) & 255) * (1 - a));
        int g = Math.round(((top >> 8) & 255) * a + ((bottom >> 8) & 255) * (1 - a));
        int b = Math.round((top & 255) * a + (bottom & 255) * (1 - a));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // ------------------------------------------------------------------ stats (tests, the debug line)

    private static int cur, curFull;
    /** Glass shapes in the last GUI frame, and how many of them were Full (read the backdrop). */
    public static int shapesLastFrame, fullLastFrame;
    /** Backdrop captures since launch, and in the last frame. */
    public static long captures;
    public static int capturesLastFrame;
    private static int capCur;
    private static long lastUsed = System.nanoTime();

    /** Full glass shapes recorded so far this frame (the kit caps them per screen). */
    public static int fullLastFrameSoFar() { return curFull; }

    private static int slotUsed = -1;

    /**
     * Whether a Full shape in {@code slot} may be recorded now. The backdrop is captured once per frame: the first Full
     * slot recorded this frame owns it, and glass in another slot that frame draws as Lite (a dialog over a glass
     * window is tinted over the window instead of being given a second capture).
     */
    public static boolean claimSlot(int slot) {
        if (slotUsed == -1 || slotUsed == slot) { slotUsed = slot; return true; }
        return false;
    }

    static void counted(boolean full) {
        cur++;
        if (full) curFull++;
        lastUsed = System.nanoTime();
    }

    /** End of the game's GUI frame ({@code GuiRenderer.render} of the main renderer). */
    public static void endFrame() {
        shapesLastFrame = cur;
        fullLastFrame = curFull;
        capturesLastFrame = capCur;
        cur = curFull = capCur = 0;
        slotUsed = -1;
        for (int i = 0; i < SLOTS; i++) captured[i] = false;
        if (System.nanoTime() - lastUsed > 10_000_000_000L) release();
    }

    // ------------------------------------------------------------------ backdrop

    private static RenderPipeline kawase(boolean up) {
        return RenderPipeline.builder()
                .withLocation(Identifier.of("evade", up ? "pipeline/glass_kawase_up" : "pipeline/glass_kawase_down"))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Identifier.of("evade", "core/glass_kawase"))
                .withShaderDefine(up ? "UP" : "DOWN")
                .withSampler("InSampler")
                .withDepthWrite(false)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES)
                .build();
    }

    private static final RenderPipeline DOWN = kawase(false), UP = kawase(true);

    /** One slot's chain: half (light blur, refracted by the lip), quarter (the frost), eighth and sixteenth. */
    private static final class Chain {
        SimpleFramebuffer half, quarter, eighth, sixteenth;
        int w, h;
        TextureSetup setup;

        boolean ensure(int fw, int fh) {
            if (fw < 16 || fh < 16) return false;
            if (half != null && w == fw && h == fh && setup != null) return true;
            w = fw; h = fh;
            half = fb(half, "half", fw / 2, fh / 2);
            quarter = fb(quarter, "quarter", fw / 4, fh / 4);
            eighth = fb(eighth, "eighth", fw / 8, fh / 8);
            sixteenth = fb(sixteenth, "sixteenth", fw / 16, fh / 16);
            var lin = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
            setup = TextureSetup.of(quarter.getColorAttachmentView(), lin, half.getColorAttachmentView(), lin);
            return true;
        }

        private static SimpleFramebuffer fb(SimpleFramebuffer old, String name, int w, int h) {
            w = Math.max(1, w); h = Math.max(1, h);
            if (old == null) return new SimpleFramebuffer("Evade Glass " + name, w, h, false);
            old.resize(w, h);
            return old;
        }

        void delete() {
            for (SimpleFramebuffer f : new SimpleFramebuffer[]{half, quarter, eighth, sixteenth}) if (f != null) f.delete();
            half = quarter = eighth = sixteenth = null;
            setup = null;
        }
    }

    private static final Chain[] chains = new Chain[SLOTS];
    private static final boolean[] captured = new boolean[SLOTS];

    /**
     * The textures a Full glass shape in {@code slot} binds (recorded with the shape; their contents are filled in
     * right before it draws), or null when the backdrop can't be had (it then draws as Lite).
     */
    static TextureSetup textures(int slot) {
        if (broken) return null;
        try {
            Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
            Chain c = chains[slot];
            if (c == null) c = chains[slot] = new Chain();
            return c.ensure(main.textureWidth, main.textureHeight) ? c.setup : null;
        } catch (RuntimeException e) {
            fail("couldn't create the backdrop textures", e);
            return null;
        }
    }

    /** The slot whose backdrop {@code pipeline} needs captured before it draws, or -1. */
    public static int slotNeedingCapture(RenderPipeline pipeline) {
        for (int i = 0; i < SLOTS; i++) if (pipeline == UiShape.PIPE_GLASS[i]) return captured[i] ? -1 : i;
        return -1;
    }

    /** Whether {@code pipeline} is one of the glass pipelines (any slot). */
    public static boolean isGlass(RenderPipeline pipeline) {
        for (RenderPipeline p : UiShape.PIPE_GLASS) if (p != null && pipeline == p) return true;
        return false;
    }

    /** Fills slot {@code slot}'s backdrop from {@code main} as it is now. No render pass may be open. */
    public static void capture(int slot, Framebuffer main) {
        captured[slot] = true;
        Chain c = chains[slot];
        GpuTextureView src = main.getColorAttachmentView();
        if (c == null || c.half == null || src == null || broken) return;
        try {
            GpuDevice device = RenderSystem.getDevice();
            pass(device, DOWN, src, c.half);
            pass(device, DOWN, c.half.getColorAttachmentView(), c.quarter);
            pass(device, DOWN, c.quarter.getColorAttachmentView(), c.eighth);
            pass(device, DOWN, c.eighth.getColorAttachmentView(), c.sixteenth);
            pass(device, UP, c.sixteenth.getColorAttachmentView(), c.eighth);
            pass(device, UP, c.eighth.getColorAttachmentView(), c.quarter);
            captures++;
            capCur++;
        } catch (RuntimeException e) {
            fail("the backdrop pass failed", e);
        }
    }

    private static void pass(GpuDevice device, RenderPipeline pipeline, GpuTextureView src, Framebuffer dst) {
        try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "Evade Glass backdrop", dst.getColorAttachmentView(), OptionalInt.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", src, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
    }

    /** Whether the backdrop pipelines compiled. */
    public static boolean backdropCompiled() {
        try {
            var d = RenderSystem.getDevice();
            return d.precompilePipeline(DOWN).isValid() && d.precompilePipeline(UP).isValid();
        } catch (Throwable t) {
            return false;
        }
    }

    private static void fail(String what, Throwable t) {
        if (!broken) EvadeClient.LOG.warn("Evade Glass: {}, using Lite glass from now on", what, t);
        broken = true;
        release();
    }

    /** Frees the backdrop textures (re-created on the next glass frame). */
    public static void release() {
        for (int i = 0; i < SLOTS; i++) if (chains[i] != null) { chains[i].delete(); chains[i] = null; }
    }
}
