package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.renderer.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replays, green screen: the frame is cleared to the fog colour, so that becomes pure green. */
@Mixin(FogRenderer.class)
public abstract class ReplayFogMixin {
    @ModifyReturnValue(method = "computeFogColor", at = @At("RETURN"))
    private static Vector4f evade$green(Vector4f color) {
        return ReplayOverrides.greenScreen() ? new Vector4f(0f, 1f, 0f, 1f) : color;
    }
}
