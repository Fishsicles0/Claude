package net.evadeclient.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replays, green screen: the frame is cleared to the fog colour, so that becomes pure green. */
@Mixin(FogRenderer.class)
public abstract class ReplayFogMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupColor", at = @At("RETURN"))
    private static void evade$green(CallbackInfo ci) {
        if (!ReplayOverrides.greenScreen()) return;
        fogRed = fogBlue = 0f;
        fogGreen = 1f;
        RenderSystem.clearColor(0f, 1f, 0f, 1f);
    }
}
