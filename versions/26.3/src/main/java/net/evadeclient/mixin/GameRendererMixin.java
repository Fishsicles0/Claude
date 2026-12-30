package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.mods.FovChanger;
import net.evadeclient.module.mods.NoHurtCam;
import net.evadeclient.module.mods.WeatherChanger;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.module.visuals.MotionBlur;
import net.evadeclient.module.visuals.NoRender;
import net.evadeclient.util.Projection;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.x: the game renderer works in three steps per frame (update moves the camera, extract copies the game into
 * render states, render draws them). The FOV hooks live on the camera on 26 (CameraMixin), and the zoom overlay and
 * level indicator on the HUD (InGameHudMixin).
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private CrossFrameResourcePool resourcePool;
    @Shadow @Final private Camera mainCamera;
    @Shadow @Final private GameRenderState gameRenderState;

    /** Whether the world was drawn this frame (Motion Blur only runs on frames that have one). */
    @Unique private boolean evade$worldDrawn;

    // ------------------------------------------------------------------ frame

    /** Once per frame, before the camera works out this frame's FOV. */
    @Inject(method = "update", at = @At("HEAD"))
    private void evade$frameStart(DeltaTracker counter, CallbackInfo ci) {
        if (EvadeClient.modules == null) return;
        Zoom zoom = EvadeClient.modules.get(Zoom.class);
        if (zoom != null) zoom.frame();
        FovChanger fov = EvadeClient.modules.get(FovChanger.class);
        if (fov != null) fov.frame();
    }

    /** Weather Changer: the world's rain and thunder are read while the frame is extracted and drawn. */
    @Inject(method = "extract", at = @At("HEAD"))
    private void evade$extractStart(DeltaTracker counter, boolean advance, CallbackInfo ci) {
        WeatherChanger.beginVisuals();
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void evade$extractEnd(DeltaTracker counter, boolean advance, CallbackInfo ci) {
        WeatherChanger.endVisuals();
        // NoRender: skip the big totem-pop animation.
        if (NoRender.hide(n -> n.totem)) gameRenderState.levelRenderState.playerRenderState.itemActivation = null;
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void evade$worldStart(CallbackInfo ci) {
        evade$worldDrawn = true;
        WeatherChanger.beginVisuals();
        Projection.fov = mainCamera.getFov();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void evade$worldEnd(CallbackInfo ci) {
        WeatherChanger.endVisuals();
    }

    /**
     * Projection: the exact matrix the world is drawn with (FOV, view bobbing, hurt tilt, nausea), so HUD labels
     * from Waypoints and TNT Timer stay glued to their targets.
     */
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private Matrix4f evade$captureProjection(Matrix4f projection) {
        Projection.capture(projection);
        return projection;
    }

    /** Motion Blur: after the world and vanilla's own post effects, before the HUD and menus are drawn. */
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
    private void evade$motionBlur(CallbackInfo ci) {
        boolean drawn = evade$worldDrawn;
        evade$worldDrawn = false;
        boolean world = drawn && !mainCamera.isPanoramicMode();
        net.evadeclient.module.visuals.ColorGrading.afterWorld(world ? resourcePool : null);
        MotionBlur.afterWorld(world ? resourcePool : null);
        net.evadeclient.hud.SceneLight.afterWorld(world);
    }

    /** Clips: grab the finished frame (world, HUD and screens) for the instant-replay buffer. */
    @Inject(method = "render", at = @At("RETURN"))
    private void evade$clipFrame(CallbackInfo ci) {
        net.evadeclient.util.FrameStats.frameEnd();
        net.evadeclient.module.misc.Clips.onFrameEnd();
    }

    // ------------------------------------------------------------------ No Hurt Cam

    /** No Hurt Cam: the world view's share of the hurt tilt (World Shake). The call always runs (death tilt). */
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void evade$worldHurtTilt(GameRenderer self, CameraRenderState state, PoseStack matrices, Operation<Void> original) {
        evade$hurtTilt(false, self, state, matrices, original);
    }

    /** No Hurt Cam: the first-person hand's share of the hurt tilt (Hand Shake). */
    @WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void evade$handHurtTilt(GameRenderer self, CameraRenderState state, PoseStack matrices, Operation<Void> original) {
        evade$hurtTilt(true, self, state, matrices, original);
    }

    @Unique
    private static void evade$hurtTilt(boolean hand, GameRenderer self, CameraRenderState state, PoseStack matrices, Operation<Void> original) {
        NoHurtCam m = NoHurtCam.active();
        if (m == null) {
            original.call(self, state, matrices);
            return;
        }
        NoHurtCam.setScale(m.shake(hand));
        try {
            original.call(self, state, matrices);
        } finally {
            NoHurtCam.setScale(1f);
        }
    }

    /** No Hurt Cam: vanilla's Damage Tilt strength times the share of this call. */
    @ModifyExpressionValue(method = "bobHurt", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/state/OptionsRenderState;damageTiltStrength:D"))
    private double evade$hurtTiltStrength(double strength) {
        return NoHurtCam.tiltStrength(strength);
    }

    /** No Hurt Cam with Death Tilt off: no sideways tilt while dead. */
    @ModifyExpressionValue(method = "bobHurt", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/state/level/CameraEntityRenderState;isDeadOrDying:Z"))
    private boolean evade$deathTilt(boolean dead) {
        return NoHurtCam.deathTilt(dead);
    }
}
