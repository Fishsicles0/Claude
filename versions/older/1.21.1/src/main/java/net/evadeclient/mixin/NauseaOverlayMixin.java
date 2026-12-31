package net.evadeclient.mixin;

import net.evadeclient.module.visuals.NoRender;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NoRender's Nausea: the green swirl over the screen (Distortion Effects below 100%). */
@Mixin(GameRenderer.class)
public abstract class NauseaOverlayMixin {
    @Inject(method = "renderConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void evade$noNausea(CallbackInfo ci) {
        if (NoRender.hide(n -> n.nausea)) ci.cancel();
    }
}
