package net.evadeclient.mixin;

import net.evadeclient.replay.ReplayRender;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replay renders: a fixed time step per frame, and each finished frame handed to the encoder. */
@Mixin(Minecraft.class)
public abstract class ReplayClientMixin {
    @ModifyArg(method = "runTick(Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceTime(JZ)I"), index = 0)
    private long evade$renderClock(long time) {
        return ReplayRender.clock(time);
    }

    @Inject(method = "runTick(Z)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/Window;updateDisplay(Lcom/mojang/blaze3d/TracyFrameCapture;)V"))
    private void evade$frameDrawn(boolean tick, CallbackInfo ci) {
        ReplayRender.onFrameDrawn();
    }
}
