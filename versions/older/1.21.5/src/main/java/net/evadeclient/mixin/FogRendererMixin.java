package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.module.visuals.ClearWater;
import net.evadeclient.module.visuals.NoFog;
import net.evadeclient.older.FogData;
import net.evadeclient.util.Guard;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NoFog and Clear Water. This version works out one fog at a time (the sky's, then the terrain's) as a start and an
 * end; Sodium and Iris read the same two. The terrain's is either the haze of the Nether and of boss fights or the fade at the
 * edge of the loaded world, so it is put into the matching pair of {@link FogData} and the nearer pair is used.
 * Lava, powder snow, Blindness and Darkness always stay (see {@link NoFog#apply}).
 */
@Mixin(value = FogRenderer.class, priority = 1500)
public abstract class FogRendererMixin {
    @ModifyReturnValue(method = "setupFog", at = @At("RETURN"))
    private static FogParameters evade$clearFog(FogParameters fog, Camera camera, FogRenderer.FogMode mode, Vector4f color, float distance,
                                                boolean thick, float tickDelta) {
        return Guard.get(NoFog.class, "fog", () -> {
            FogData d = new FogData();
            boolean sky = mode == FogRenderer.FogMode.FOG_SKY, water = camera.getFluidInCamera() == FogType.WATER;
            d.renderDistanceEnd = distance;
            d.renderDistanceStart = distance - Math.max(4f, Math.min(64f, distance / 10f));
            boolean haze = thick || water;
            d.environmentalStart = haze ? fog.start() : 1.0E7f;
            d.environmentalEnd = haze ? fog.end() : 1.1E7f;
            d.skyEnd = d.cloudEnd = fog.end();
            float start = fog.start(), end = fog.end();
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
                float[] f = ClearWater.active().fog(fog.start(), fog.end(), distance);
                start = d.environmentalStart = f[0];
                end = d.environmentalEnd = f[1];
            }
            if (!sky) {
                NoFog.LAST_ENV_START = d.environmentalStart;
                NoFog.LAST_ENV_END = d.environmentalEnd;
                NoFog.LAST_RENDER_START = d.renderDistanceStart;
                NoFog.LAST_RENDER_END = d.renderDistanceEnd;
            }
            if (start == fog.start() && end == fog.end()) return fog;
            return new FogParameters(start, end, fog.shape(), fog.red(), fog.green(), fog.blue(), fog.alpha());
        }, fog);
    }
}
