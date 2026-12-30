package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replays, green screen: no sky and no clouds, so the frame keeps the fog colour it was cleared to (see ReplayFogMixin). */
@Mixin(LevelRenderer.class)
public abstract class ReplaySkyMixin {
    /** 26.4 draws the sky in the main pass, or in one of its own with Improved Fog; both ask this first. */
    @ModifyReturnValue(method = "shouldRenderSky", at = @At("RETURN"))
    private boolean evade$noSky(boolean draw) { return draw && !ReplayOverrides.greenScreen(); }

    /** Clouds are drawn in several passes; every check of the cloud setting reads Off on a green screen. */
    @ModifyExpressionValue(method = "*", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/state/OptionsRenderState;cloudStatus:Lnet/minecraft/client/CloudStatus;"))
    private CloudStatus evade$noClouds(CloudStatus status) { return ReplayOverrides.greenScreen() ? CloudStatus.OFF : status; }
}
