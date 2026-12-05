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
}
