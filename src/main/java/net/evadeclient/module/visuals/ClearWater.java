package net.evadeclient.module.visuals;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;

/**
 * Removes the underwater fog (and optionally the blue water overlay) so you can see clearly when swimming. The edge
 * of your render distance still fades as in vanilla, and Blindness and Darkness still apply. Lava, powder snow and
 * the fog above water are not touched (NoFog handles open air). The fog itself is changed in FogRendererMixin.
 */
public class ClearWater extends Module {
    public final BooleanSetting overlay = add(new BooleanSetting("Hide Water Overlay", true)
            .describe("Also removes the blue tint drawn over the screen while you’re underwater."));

    public final NumberSetting clarity = add(new NumberSetting("Clarity %", 100, 10, 100, 5)
            .describe("How much of the underwater fog goes. 100 removes it; lower keeps a little haze for depth."));

    public ClearWater() {
        super("Clear Water", "Removes underwater fog. Blindness and Darkness still apply.", Category.VISUALS);
    }

    public static ClearWater active() {
        if (EvadeClient.modules == null) return null;
        ClearWater c = EvadeClient.modules.get(ClearWater.class);
        return c != null && c.isEnabled() ? c : null;
    }

    /** True while the camera is underwater and the water fog is being removed (never under Blindness or Darkness). */
    public static boolean clearFog() {
        if (active() == null) return false;
        Camera cam = camera();
        return cam != null && cam.getFluidInCamera() == FogType.WATER && !NoFog.effectFog(cam.entity());
    }

    /**
     * True when the underwater screen overlay should be skipped: Clear Water and Hide Water Overlay are on and no
     * Blindness or Darkness is active (the overlay follows the fog). Vanilla only draws it underwater anyway.
     */
    public static boolean hideOverlay() {
        ClearWater c = active();
        if (c == null || !c.overlay.get()) return false;
        Camera cam = camera();
        return cam == null || !NoFog.effectFog(cam.entity());
    }

    /**
     * The underwater fog distances to use, from vanilla's ({@code start}, {@code end}) and the render distance's
     * fade end: Clarity 100 pushes the fog past anything you can see; lower values move it part of the way out.
     */
    public float[] fog(float start, float end, float renderEnd) {
        double p = clarity.get() / 100.0;
        if (p >= 0.999) return new float[]{1e6f, 2e6f};
        float far = Math.max(renderEnd, end);
        return new float[]{(float) (start + (far - start) * p), (float) (end + (far * 2 - end) * p)};
    }

    private static Camera camera() {
        var mc = Minecraft.getInstance();
        return mc.gameRenderer == null ? null : mc.gameRenderer.getMainCamera();
    }
}
