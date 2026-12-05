package net.evadeclient.mixin;

import net.evadeclient.util.RenderScale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Render Scale: marks the world section of a frame. It starts right before renderWorld and ends right after the fog
 * buffer rotates, i.e. after the entity-outline blit, the vanilla post effect (spider/creeper/invert) and Motion Blur
 * (which runs just before that call), and before the HUD, screens and toasts are drawn at full resolution.
 * The panorama screenshot calls renderWorld directly, outside render(), so it is never scaled.
 */
@Mixin(GameRenderer.class)
public abstract class RenderScaleGameRendererMixin {
    @Shadow @Final private Minecraft minecraft;

    //#if MC26
    //$$ @Inject(method = "render()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"))
    //$$ private void evade$renderScaleBegin(CallbackInfo ci) {
    //$$     if (RenderScale.enabled()) RenderScale.beginWorld(minecraft);
    //$$ }
    //$$
    //$$ @Inject(method = "render()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V", shift = At.Shift.AFTER))
    //$$ private void evade$renderScaleEnd(CallbackInfo ci) {
    //$$     if (RenderScale.inScaledPass()) RenderScale.endWorld(minecraft);
    //$$ }
    //$$
    //$$ /** 26.x: the game renderer reads its own main target directly while it draws the world, hand and post effects. */
    //$$ @com.llamalad7.mixinextras.injector.ModifyExpressionValue(
    //$$         method = {"renderLevel", "render3dHud", "renderItemInHand", "integrate3DHudDepth", "applyPostEffects"},
    //$$         at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget:Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
    //$$ private com.mojang.blaze3d.pipeline.RenderTarget evade$scaledTarget(com.mojang.blaze3d.pipeline.RenderTarget main) {
    //$$     return RenderScale.redirect(main);
    //$$ }
    //#else
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"))
    private void evade$renderScaleBegin(DeltaTracker counter, boolean tick, CallbackInfo ci) {
        if (RenderScale.enabled()) RenderScale.beginWorld(minecraft);
    }

    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V", shift = At.Shift.AFTER))
    private void evade$renderScaleEnd(DeltaTracker counter, boolean tick, CallbackInfo ci) {
        if (RenderScale.inScaledPass()) RenderScale.endWorld(minecraft);
    }
    //#endif
}
