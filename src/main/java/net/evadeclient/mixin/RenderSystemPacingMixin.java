package net.evadeclient.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.FramePacer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Performance's Smooth Pacing: Evade's even-spaced frame limiter (sleep, then spin) replaces the game's. */
//#if MC26
//$$ @Mixin(net.minecraft.client.FramerateLimiter.class)
//#else
@Mixin(RenderSystem.class)
//#endif
public abstract class RenderSystemPacingMixin {
    //#if MC26
    //#else
    @Shadow private static void pollEvents() {}
    //#endif

    @Inject(method = "limitDisplayFPS", at = @At("HEAD"), cancellable = true)
    private static void evade$smoothPacing(int fps, CallbackInfo ci) {
        Performance p = Performance.active();
        if (p == null || !p.smoothPacingActive()) return;
        FramePacer.limit(fps);
        // The mouse and keyboard as they are now, not as they were before the wait (the game's own limiter reads them
        // while it waits; without this Smooth Pacing drew every frame with input up to a whole frame old).
        // 26.x reads them again by itself after the wait.
        //#if MC26
        //#else
        pollEvents();
        //#endif
        ci.cancel();
    }
}
