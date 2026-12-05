package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherRenderingMixin {
    /** Performance "Hide Rain & Snow": skip drawing precipitation (rain sounds and the sky darkening stay). */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void evade$hideWeather(MultiBufferSource consumers, Vec3 pos, WeatherRenderState state, CallbackInfo ci) {
        Guard.run(Performance.class, "hide weather", () -> {
            Performance p = Performance.active();
            if (p != null && p.hideWeather()) ci.cancel();
        });
    }
}
