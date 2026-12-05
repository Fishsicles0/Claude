package net.evadeclient.mixin;

import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replays: the camera path moves the camera each frame and sets the field of view. */
@Mixin(GameRenderer.class)
public abstract class ReplayGameRendererMixin {
    //#if MC26
    //$$ /** 26.x: once per frame, before the camera moves (the replay FOV is applied in CameraMixin). */
    //$$ @Inject(method = "update", at = @At("HEAD"))
    //$$ private void evade$replayFrame(DeltaTracker tickCounter, CallbackInfo ci) {
    //$$     ReplayOverrides.onFrame(tickCounter);
    //$$ }
    //#else
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void evade$replayFrame(DeltaTracker tickCounter, boolean tick, CallbackInfo ci) {
        ReplayOverrides.onFrame(tickCounter);
    }

    @Inject(method = "getFov(Lnet/minecraft/client/Camera;FZ)F", at = @At("RETURN"), cancellable = true)
    private void evade$replayFov(Camera camera, float tickProgress, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        float fov = ReplayOverrides.fov();
        if (fov > 0) cir.setReturnValue(fov);
    }
    //#endif
}
