package net.evadeclient.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.util.InputDelay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Performance's Low Latency: between handing a frame over and reading input for the next (26.x paces frames itself). */
@Mixin(RenderSystem.class)
public abstract class LowLatencyMixin {
    //#if MC26
    //#else
    @Inject(method = "flipFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;pollEvents()V", ordinal = 1))
    private static void evade$noQueue(CallbackInfo ci) { InputDelay.afterSwap(); }
    //#endif
}
