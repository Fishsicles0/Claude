package net.evadeclient.module.visuals;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Color Grading: saturation, contrast, brightness and warmth for the world, without a shader pack. Runs after the
 * world is drawn and before the HUD (like Motion Blur), so menus and text keep their colours. At the default values
 * it does nothing and costs nothing; otherwise it is one full-screen pass.
 *
 * <p>The values reach the post effect {@code evade:color_grading} through a 1x1 control texture this module owns,
 * since post-effect uniforms are fixed when the effect loads.
 */
public class ColorGrading extends Module {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath("evade", "color_grading");
    private static final Identifier CONTROL = Identifier.fromNamespaceAndPath("evade", "textures/effect/color_grading_control.png");

    private static ColorGrading instance;

    public final NumberSetting saturation = add(new NumberSetting("Saturation %", 120, 0, 200, 5)
            .describe("Colour strength. 100 is vanilla, 0 is black and white, higher is more vivid."));
    public final NumberSetting contrast = add(new NumberSetting("Contrast %", 105, 50, 150, 5)
            .describe("Difference between darks and lights. 100 is vanilla."));
    public final NumberSetting brightness = add(new NumberSetting("Brightness %", 100, 50, 150, 5)
            .describe("Overall brightness of the picture (light levels don't change). 100 is vanilla."));
    public final NumberSetting warmth = add(new NumberSetting("Warmth", 0, -100, 100, 10)
            .describe("Negative is cooler (bluer), positive is warmer (more orange). 0 is vanilla."));

    private DynamicTexture control;
    private int controlValue;
    private boolean ranLastFrame, failed;

    public ColorGrading() {
        super("Color Grading", "Saturation, contrast, brightness and warmth for the world, no shader pack needed.", Category.VISUALS);
        instance = this;
    }

    @Override
    protected void onEnable() { failed = false; }

    /** Whether the grade was drawn on the last frame (for tests). */
    public boolean ranLastFrame() { return ranLastFrame; }

    /** One-line state for test failure messages. */
    public String debugState() {
        return "ran=" + ranLastFrame + " failed=" + failed + " control=" + Integer.toHexString(controlValue)
                + " texture=" + (control == null ? "none" : mc.getTextureManager().getTexture(CONTROL) == control ? "registered" : "replaced")
                + " effect=" + (mc.getShaderManager().getPostChain(EFFECT, LevelTargetBundle.MAIN_TARGETS) != null);
    }

    /** Called by GameRendererMixin once per frame after the world, before the HUD; {@code null} without a world. */
    public static void afterWorld(GraphicsResourceAllocator allocator) {
        ColorGrading g = instance;
        if (g == null) return;
        if (allocator == null || !g.isEnabled() || g.failed || g.mc.level == null || g.isNeutral()) {
            g.ranLastFrame = false;
            return;
        }
        g.apply(allocator);
    }

    private boolean isNeutral() {
        return saturation.get() == 100 && contrast.get() == 100 && brightness.get() == 100 && warmth.get() == 0;
    }

    private void apply(GraphicsResourceAllocator allocator) {
        try {
            ensureControl();
            setControl(packed());
            PostChain effect = mc.getShaderManager().getPostChain(EFFECT, LevelTargetBundle.MAIN_TARGETS);
            if (effect == null) {
                ranLastFrame = false;
                return;
            }
            RenderTarget fb = mc.getMainRenderTarget();
            FrameGraphBuilder graph = new FrameGraphBuilder();
            var targets = PostChain.TargetBundle.of(PostChain.MAIN_TARGET_ID, graph.importExternal("main", fb));
            effect.addToFrame(graph, fb.width, fb.height, targets);
            graph.execute(allocator);
            ranLastFrame = true;
        } catch (RuntimeException e) {
            // Never take the game down for a cosmetic: stay off until the module is switched on again.
            failed = true;
            ranLastFrame = false;
            EvadeClient.LOG.error("Color Grading failed and was paused", e);
        }
    }

    /** ARGB of the control pixel: R saturation/2, G contrast-0.5, B brightness-0.5, A (warmth+1)/2, each 0..255. */
    int packed() {
        int r = byteOf(saturation.get() / 200.0);
        int g = byteOf((contrast.get() / 100.0) - 0.5);
        int b = byteOf((brightness.get() / 100.0) - 0.5);
        int a = byteOf((warmth.get() / 100.0 + 1) / 2);
        return a << 24 | r << 16 | g << 8 | b;
    }

    private static int byteOf(double v) { return (int) Math.round(Math.max(0, Math.min(1, v)) * 255); }

    private void ensureControl() {
        if (control != null) return;
        NativeImage image = new NativeImage(1, 1, false);
        image.setPixel(0, 0, 0x80808080);
        control = new DynamicTexture(() -> "Evade color grading control", image);
        mc.getTextureManager().register(CONTROL, control);
        controlValue = 0x80808080;
    }

    private void setControl(int value) {
        if (value == controlValue) return;
        NativeImage image = control.getPixels();
        if (image == null) return;
        image.setPixel(0, 0, value);
        control.upload();
        controlValue = value;
    }
}
