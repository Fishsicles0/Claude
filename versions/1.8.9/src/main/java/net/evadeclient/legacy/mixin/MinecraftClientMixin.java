package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
    @Inject(method = "initializeGame", at = @At("TAIL"))
    private void evade$start(CallbackInfo ci) { Evade.start((MinecraftClient) (Object) this); }

    @Inject(method = "tick", at = @At("TAIL"))
    private void evade$tick(CallbackInfo ci) { Evade.tick((MinecraftClient) (Object) this); }

    @Inject(method = "stop", at = @At("HEAD"))
    private void evade$save(CallbackInfo ci) { if (Evade.config != null) Evade.config.save(); }

    @Inject(method = "getMaxFramerate", at = @At("RETURN"), cancellable = true)
    private void evade$idle(CallbackInfoReturnable<Integer> cir) {
        if (Evade.on(Evade.performance) && Evade.performance.idle.on() && !Display.isActive()) cir.setReturnValue(Math.min(cir.getReturnValue(), Evade.performance.idleFps.i()));
    }

    /** The frame limiter is skipped at "Unlimited", so the idle cap has to switch it on. */
    @Inject(method = "isFramerateValid", at = @At("RETURN"), cancellable = true)
    private void evade$idleLimiter(CallbackInfoReturnable<Boolean> cir) {
        if (Evade.on(Evade.performance) && Evade.performance.idle.on() && !Display.isActive()) cir.setReturnValue(true);
    }
}
