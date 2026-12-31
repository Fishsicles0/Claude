package net.evadeclient.mixin;

import net.evadeclient.module.mods.TimeChanger;
import net.evadeclient.util.Guard;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.SkyRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Time Changer's Moon Phase and Bright Stars. Vanilla fills the sky's render state once per frame; this only adjusts
 * what it just filled in, and only for the Overworld-style sky.
 */
@Mixin(SkyRenderer.class)
public abstract class SkyRenderingMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void evade$timeChangerSky(ClientLevel world, float tickProgress, Vec3 camera, SkyRenderState state, CallbackInfo ci) {
        Guard.run(TimeChanger.class, "sky", () -> {
            if (state.skyType != DimensionSpecialEffects.SkyType.OVERWORLD) return;
            TimeChanger tc = TimeChanger.active();
            if (tc == null) return;
            Integer phase = tc.moonPhase();
            if (phase != null) state.moonPhase = phase;
            // Stars fade in at dusk (brightness 0 by day): brighten only stars vanilla already shows, never daytime ones.
            if (tc.brightStars() && state.starBrightness > 0f) state.starBrightness = Math.min(1f, state.starBrightness * 4f);
        });
    }
}
