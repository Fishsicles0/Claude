package net.evadeclient.mixin;

import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replays, green screen: no sky and no clouds. */
@Mixin(LevelRenderer.class)
public abstract class ReplaySkyMixin {
    @Inject(method = "addSkyPass", at = @At("HEAD"), cancellable = true)
    private void evade$noSky(CallbackInfo ci) { if (ReplayOverrides.greenScreen()) ci.cancel(); }

    //#if MC26
    //$$ /** 26.x: clouds are drawn in several passes; every check of the cloud setting reads Off on a green screen. */
    //$$ @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "*", at = @At(value = "FIELD",
    //$$         target = "Lnet/minecraft/client/renderer/state/OptionsRenderState;cloudStatus:Lnet/minecraft/client/CloudStatus;"))
    //$$ private net.minecraft.client.CloudStatus evade$noClouds(net.minecraft.client.CloudStatus status) {
    //$$     return ReplayOverrides.greenScreen() ? net.minecraft.client.CloudStatus.OFF : status;
    //$$ }
    //#else
    @Inject(method = "addCloudsPass", at = @At("HEAD"), cancellable = true)
    private void evade$noClouds(CallbackInfo ci) { if (ReplayOverrides.greenScreen()) ci.cancel(); }
    //#endif
}
