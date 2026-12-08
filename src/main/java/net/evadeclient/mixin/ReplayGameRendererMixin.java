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
    //$$
    //$$ /** Replay depth maps: the world is drawn, the hand and HUD (which clear the depth) not yet. */
    //$$ @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"))
    //$$ private void evade$worldDrawn(CallbackInfo ci) {
    //$$     net.evadeclient.replay.ReplayRender.onWorldDrawn();
    //$$ }
    //#else
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void evade$replayFrame(DeltaTracker tickCounter, boolean tick, CallbackInfo ci) {
        ReplayOverrides.onFrame(tickCounter);
    }

    /** Replay depth maps: the world is drawn, the hand and HUD (which clear the depth) not yet. */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
            shift = At.Shift.AFTER))
    private void evade$worldDrawn(DeltaTracker tickCounter, CallbackInfo ci) {
        net.evadeclient.replay.ReplayRender.onWorldDrawn();
    }

    @Inject(method = "getFov(Lnet/minecraft/client/Camera;FZ)F", at = @At("RETURN"), cancellable = true)
    private void evade$replayFov(Camera camera, float tickProgress, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        float fov = ReplayOverrides.fov();
        if (fov > 0) cir.setReturnValue(fov);
    }
    //#endif
}
