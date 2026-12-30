package net.evadeclient.mixin;

import net.evadeclient.module.client.HudToggle;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** End of every frame (world, HUD and screens drawn): HUD Toggle takes a held screenshot from it. */
@Mixin(GameRenderer.class)
public abstract class PerfFrameEndMixin {
    //#if MC26
    //$$ @Inject(method = "render()V", at = @At("RETURN"))
    //$$ private void evade$perfFrameEnd(CallbackInfo ci) {
    //#else
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("RETURN"))
    private void evade$perfFrameEnd(DeltaTracker counter, boolean tick, CallbackInfo ci) {
    //#endif
        net.evadeclient.cosmetics.CosmeticsEngine.frameEnd();
        HudToggle.onFrameEnd(Minecraft.getInstance().getMainRenderTarget());
    }
}
