package net.evadeclient.util;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.evadeclient.EvadeClient;
import net.evadeclient.addon.AddonHudElement;
import net.evadeclient.mixin.DrawContextStateAccessor;
import net.evadeclient.mixin.GameRendererFogAccessor;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.TextHudModule;
import net.evadeclient.module.hud.CompassHud;
import net.evadeclient.module.hud.FrameTimeHud;
import net.evadeclient.module.hud.KeystrokesHud;
import net.evadeclient.module.hud.MinimapHud;
import net.evadeclient.module.hud.PaperDollHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.BlitRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Matrix3x2f;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * HUD Refresh (Performance): Evade's corner widgets are drawn into an off-screen texture 60 or 30 times a second (and
 * at once when one changes), and every frame in between shows that texture as a single quad. At hundreds of FPS
 * the HUD then costs almost nothing.
 *
 * <p>Why a texture: in 1.21.11 every widget adds dozens of small render states (quads, text, items) to the frame's
 * GUI state, and the game sorts each one into layers and builds its vertices again every frame; with 20 to 40 widgets
 * that is most of the HUD's cost, whatever the widgets themselves do. Here the widgets are drawn into a GUI state of
 * Evade's own and rendered by a second GUI renderer into a window-sized framebuffer (through the same
 * {@code getFramebuffer} hook Render Scale uses), then composited with premultiplied alpha, so the picture is the
 * same pixel for pixel.
 *
 * <p>The texture is redrawn when it is older than the refresh period, when a widget moves, is resized, turns on or off,
 * or (text widgets, checked once a tick) its text changes, and when the window or HUD scale changes. Widgets that move
 * every frame (minimap, compass, keystrokes while a key animates, the frame-time graph, the paper doll, Chroma text
 * and other mods' widgets) are drawn live on top as usual. While a screen other than chat is open everything is drawn
 * live (settings may be changing). If anything fails, the cache turns itself off for the session and the HUD is drawn as before.
 * Render thread only.
 */
public final class HudCache {
    private HudCache() {}

    /**
     * Auto: cache only while the game runs faster than this. Between this and {@link #AUTO_FULL_FPS} the cache is
     * redrawn 30 times a second (the "30 Hz" choice), above it 60 times. At 45 FPS a 30 Hz HUD would still be redrawn
     * on most frames, so the cache only starts where it saves at least a third of the HUD's draws.
     */
    private static final double AUTO_MIN_FPS = 60, AUTO_FULL_FPS = 90;

    private static String mode = "Every Frame";
    private static long periodNanos;
    private static boolean auto;
    /** Test hook: draw every widget every frame regardless of the setting. */
    public static boolean forceOff;
    /** Something failed: drawn live for the rest of the session. */
    private static boolean broken;
    /** Whether this Minecraft version has the second GUI renderer the cache draws with (not yet on 26.x). */
    //#if MC26
    //$$ public static final boolean SUPPORTED = false;
    //#else
    public static final boolean SUPPORTED = true;
    //#endif

    /** Follows HUD Refresh ("Auto", "Every Frame", "60 Hz", "30 Hz"); every client tick. */
    public static void configure(String refresh) {
        if (refresh == null) refresh = "Every Frame";
        if (refresh.equals(mode)) return;
        mode = refresh;
        auto = refresh.equals("Auto");
        periodNanos = switch (refresh) {
            case "30 Hz" -> 1_000_000_000L / 30;
            case "60 Hz", "Auto" -> 1_000_000_000L / 60;
            default -> 0;
        };
        lastSignature = 0;
        if (periodNanos <= 0) release();
    }

    /** Whether the cache is used on this frame (Auto checks the frame rate). */
    public static boolean active() {
        if (periodNanos <= 0 || forceOff || broken || !SUPPORTED) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return false; // a resource reload replaces textures and fonts
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) return false;
        return !auto || mc.getFps() > AUTO_MIN_FPS;
    }

    /** Widgets that move every frame: always drawn live. */
    private static final Set<Class<?>> ANIMATED = Set.of(MinimapHud.class, CompassHud.class,
            FrameTimeHud.class, PaperDollHud.class);

    public static boolean animated(HudElementModule el) {
        // Keystrokes only moves while a key animates: settled, it is cached like the text widgets.
        if (el instanceof KeystrokesHud k) return k.animatingNow();
        if (ANIMATED.contains(el.getClass()) || el instanceof AddonHudElement) return true;
        return el instanceof TextHudModule t && t.chroma.get();
    }

    // ------------------------------------------------------------------ the texture

    private static TextureTarget fb;
    private static GuiRenderer renderer;
    private static GuiRenderState state;
    /** While set, the game's getFramebuffer() returns the HUD texture (the second GUI renderer draws into it). */
    private static RenderTarget redirect;
    private static long lastSignature, drawnAt;
    private static long hits, redraws, live;
    private static int lastWidgets;

    /** {@code MinecraftClient.getFramebuffer()} while the cached HUD is rendered (see {@link RenderScale#redirect}). */
    static RenderTarget redirect() { return redirect; }

    private static final Map<HudElementModule, Long> elementSigs = new IdentityHashMap<>();
    private static String lastChanged = "";

    /** The widget whose change caused the latest redraw (tests and tuning). */
    public static String lastChanged() { return lastChanged; }

    /**
     * What a widget shows, as a hash: text widgets' text (read once a tick and shared with their drawing, so it is
     * worked out once per tick, not twice), Keystrokes' keys and CPS; 0 for other widgets.
     */
    private static long content(HudElementModule el) {
        if (el instanceof TextHudModule t) return java.util.Objects.hashCode(t.contentKey());
        if (el instanceof KeystrokesHud k) return k.cacheKey();
        return 0;
    }

    /**
     * Draws {@code widgets} (the cacheable ones on screen this frame) through the texture: redrawn into it when stale,
     * then shown as one quad. {@code draw} renders one widget into a context (with the HUD's scale already applied).
     * Falls back to drawing them live when the cache can't be used.
     */
    public static void draw(GuiGraphics ctx, List<HudElementModule> widgets, int sw, int sh, float k,
                            java.util.function.BiConsumer<GuiGraphics, HudElementModule> draw) {
        Minecraft mc = Minecraft.getInstance();
        if (widgets.isEmpty()) return;
        if (!active() || !(ctx instanceof DrawContextStateAccessor acc)) {
            for (HudElementModule el : widgets) { live++; draw.accept(ctx, el); }
            return;
        }
        var win = mc.getWindow();
        int fw = win.getWidth(), fh = win.getHeight();
        long sig = 17;
        sig = sig * 31 + fw; sig = sig * 31 + fh; sig = sig * 31 + sw; sig = sig * 31 + sh;
        sig = sig * 31 + Float.floatToIntBits(k); sig = sig * 31 + win.getGuiScale();
        for (HudElementModule el : widgets) {
            long e = System.identityHashCode(el);
            e = e * 31 + el.resolveX(sw); e = e * 31 + el.resolveY(sh);
            e = e * 31 + Float.floatToIntBits(el.scale.getFloat());
            e = e * 31 + el.getWidth() * 7919L + el.getHeight();
            e = e * 31 + el.lightStep();
            e = e * 31 + content(el);
            Long before = elementSigs.put(el, e);
            if (before != null && before != e) lastChanged = el.getName();
            sig = sig * 31 + e;
        }
        long now = System.nanoTime();
        try {
            long period = auto && mc.getFps() <= AUTO_FULL_FPS ? 1_000_000_000L / 30 : periodNanos;
            if (fb == null || sig != lastSignature || now - drawnAt >= period) {
                redraw(mc, widgets, fw, fh, k, draw);
                lastSignature = sig;
                drawnAt = now;
                redraws++;
            } else {
                hits++;
            }
            lastWidgets = widgets.size();
            // The texture covers the window: GUI coordinates 0..fw/scale, which can be a fraction past the last whole one.
            double gs = win.getGuiScale();
            int gw = ctx.guiWidth(), gh = ctx.guiHeight();
            float u2 = (float) Math.min(1.0, gw * gs / fw), v2 = (float) Math.min(1.0, gh * gs / fh);
            acc.evade$state().submitGuiElement(new BlitRenderState(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                    TextureSetup.singleTexture(fb.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)),
                    new Matrix3x2f(), 0, 0, gw, gh, 0f, u2, 1f, 1f - v2, 0xFFFFFFFF, null));
        } catch (RuntimeException e) {
            broken = true;
            redirect = null;
            EvadeClient.LOG.error("HUD cache: failed, drawing the HUD every frame from now on", e);
            release();
            for (HudElementModule el : widgets) { live++; draw.accept(ctx, el); }
        }
    }

    private static void redraw(Minecraft mc, List<HudElementModule> widgets, int fw, int fh, float k,
                               java.util.function.BiConsumer<GuiGraphics, HudElementModule> draw) {
        //#if MC26
        //$$ throw new UnsupportedOperationException("HUD cache isn't on 26.x yet");
        //#else
        if (fb == null) fb = new TextureTarget("Evade HUD cache", fw, fh, true);
        else if (fb.width != fw || fb.height != fh) fb.resize(fw, fh);
        if (renderer == null) {
            state = new GuiRenderState();
            // Special elements (3D models in the GUI) have no renderer here: widgets that draw them are kept live.
            renderer = new GuiRenderer(state, mc.renderBuffers().bufferSource(),
                    mc.gameRenderer.getSubmitNodeStorage(), mc.gameRenderer.getFeatureRenderDispatcher(), List.of());
        }
        GuiGraphics hctx = new GuiGraphics(mc, state, -1, -1);
        hctx.pose().pushMatrix();
        hctx.pose().scale(k, k);
        try {
            for (HudElementModule el : widgets) draw.accept(hctx, el);
        } finally {
            hctx.pose().popMatrix();
        }
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorAndDepthTextures(fb.getColorTexture(), 0, fb.getDepthTexture(), 1.0);
        FogRenderer fog = ((GameRendererFogAccessor) mc.gameRenderer).evade$fogRenderer();
        redirect = fb;
        try {
            renderer.render(fog.getBuffer(FogRenderer.FogMode.NONE));
            renderer.incrementFrameNumber();
        } finally {
            redirect = null;
        }
        //#endif
    }

    /** Frees the texture and the second GUI renderer (HUD Refresh set to Every Frame, or a failure). */
    public static void release() {
        lastSignature = 0;
        elementSigs.clear();
        if (fb != null) { fb.destroyBuffers(); fb = null; }
        if (renderer != null) {
            try { renderer.close(); } catch (RuntimeException ignored) {}
            renderer = null;
            state = null;
        }
    }

    // ------------------------------------------------------------------ status and tests

    /** {frames shown from the texture, redraws of it, widget draws done live} since the last call (resets). */
    public static long[] takeCounts() {
        long[] c = {hits, redraws, live};
        hits = redraws = live = 0;
        return c;
    }

    /** Widgets in the texture at the last frame (tests). */
    public static int lastWidgets() { return lastWidgets; }

    public static boolean broken() { return broken; }

    private static long statusHits, statusRedraws, statusAt;
    private static String statusText = "";

    /** "Redrawn 31 times a second, reused 270 times" for Performance, refreshed once a second. */
    public static String status() {
        if (periodNanos <= 0) return "Off: every widget is drawn every frame";
        if (!SUPPORTED) return "Not on this Minecraft version yet: drawing every frame";
        if (broken) return "Unavailable: drawing every frame";
        if (auto && Minecraft.getInstance().getFps() <= AUTO_MIN_FPS) return "Waiting: the game runs under " + (int) AUTO_MIN_FPS + " FPS";
        long now = System.currentTimeMillis();
        if (now - statusAt >= 1000) {
            long h = hits - statusHits, r = redraws - statusRedraws;
            double secs = statusAt == 0 ? 1 : (now - statusAt) / 1000.0;
            statusHits = hits;
            statusRedraws = redraws;
            statusAt = now;
            if (h < 0 || r < 0) { h = 0; r = 0; } // counters were taken by a test meanwhile
            statusText = h + r == 0 ? "Nothing cached yet (in a world)"
                    : String.format(Locale.ROOT, "Redrawn %.0f times a second, reused %.0f", r / secs, h / secs);
        }
        return statusText;
    }
}
