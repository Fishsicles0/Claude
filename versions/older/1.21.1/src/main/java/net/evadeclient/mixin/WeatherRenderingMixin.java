package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Performance "Hide Rain and Snow": skip drawing precipitation (rain sounds and the sky darkening stay). */
@Mixin(LevelRenderer.class)
public abstract class WeatherRenderingMixin {
    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void evade$hideWeather(CallbackInfo ci) {
        Guard.run(Performance.class, "hide weather", () -> {
            Performance p = Performance.active();
            if (p != null && p.hideWeather()) ci.cancel();
        });
    }
}
