package net.evadeclient.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.oit.OitStage;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherRenderingMixin {
    /** Performance "Hide Rain & Snow": skip drawing precipitation (rain sounds and the sky darkening stay). */
    @Inject(method = "render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/oit/OitStage;)V",
            at = @At("HEAD"), cancellable = true)
    private void evade$hideWeather(WeatherRenderState state, RenderPass pass, OitStage stage, CallbackInfo ci) {
        Guard.run(Performance.class, "hide weather", () -> {
            Performance p = Performance.active();
            if (p != null && p.hideWeather()) ci.cancel();
        });
    }
}
