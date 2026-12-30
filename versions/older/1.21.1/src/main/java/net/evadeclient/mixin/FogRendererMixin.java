package net.evadeclient.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.module.visuals.ClearWater;
import net.evadeclient.module.visuals.NoFog;
import net.evadeclient.older.FogData;
import net.evadeclient.util.Guard;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NoFog and Clear Water. This version works out one fog at a time (the sky's, then the terrain's) as a start and an
 * end; Sodium and Iris read the same two. The terrain's is either the haze of the Nether and of boss fights or the fade at the
 * edge of the loaded world, so it is put into the matching pair of {@link FogData} and the nearer pair is used.
 * Lava, powder snow, Blindness and Darkness always stay (see {@link NoFog#apply}).
 */
@Mixin(value = FogRenderer.class, priority = 1500)
public abstract class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private static void evade$clearFog(Camera camera, FogRenderer.FogMode mode, float distance, boolean thick, float tickDelta, CallbackInfo ci) {
        Guard.run(NoFog.class, "fog", () -> {
            float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
            FogData d = new FogData();
            boolean sky = mode == FogRenderer.FogMode.FOG_SKY, water = camera.getFluidInCamera() == FogType.WATER;
            d.renderDistanceEnd = distance;
            d.renderDistanceStart = distance - Math.max(4f, Math.min(64f, distance / 10f));
            boolean haze = thick || water;
            d.environmentalStart = haze ? fogStart : 1.0E7f;
            d.environmentalEnd = haze ? fogEnd : 1.1E7f;
            d.skyEnd = d.cloudEnd = fogEnd;
            float start = fogStart, end = fogEnd;
            if (NoFog.apply(d, camera, Minecraft.getInstance().level, Math.round(distance / 16f))) {
                if (sky && !thick) {
                    end = d.skyEnd;
                } else if (d.environmentalEnd < d.renderDistanceEnd) {
                    start = d.environmentalStart;
                    end = d.environmentalEnd;
                } else {
                    start = d.renderDistanceStart;
                    end = sky ? d.skyEnd : d.renderDistanceEnd;
                }
            } else if (water && ClearWater.active() != null && !NoFog.effectFog(camera.getEntity())) {
                float[] f = ClearWater.active().fog(fogStart, fogEnd, distance);
                start = d.environmentalStart = f[0];
                end = d.environmentalEnd = f[1];
            }
            if (!sky) {
                NoFog.LAST_ENV_START = d.environmentalStart;
                NoFog.LAST_ENV_END = d.environmentalEnd;
                NoFog.LAST_RENDER_START = d.renderDistanceStart;
                NoFog.LAST_RENDER_END = d.renderDistanceEnd;
            }
            if (start != fogStart) RenderSystem.setShaderFogStart(start);
            if (end != fogEnd) RenderSystem.setShaderFogEnd(end);
        });
    }
}
