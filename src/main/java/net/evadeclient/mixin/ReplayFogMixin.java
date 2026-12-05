package net.evadeclient.mixin;

import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replays, green screen: the frame is cleared to the fog colour, so that becomes pure green. */
@Mixin(FogRenderer.class)
public abstract class ReplayFogMixin {
    //#if MC26
    //$$ @Inject(method = "setupFog", at = @At("RETURN"))
    //$$ private void evade$green(Camera camera, int viewDistance, DeltaTracker counter, float skyDarkness, ClientLevel world,
    //$$                         CallbackInfoReturnable<net.minecraft.client.renderer.fog.FogData> cir) {
    //$$     if (ReplayOverrides.greenScreen()) cir.getReturnValue().color.set(0f, 1f, 0f, 1f);
    //$$ }
    //#else
    @Inject(method = "setupFog(Lnet/minecraft/client/Camera;ILnet/minecraft/client/DeltaTracker;FLnet/minecraft/client/multiplayer/ClientLevel;)Lorg/joml/Vector4f;",
            at = @At("RETURN"), cancellable = true)
    private void evade$green(Camera camera, int viewDistance, DeltaTracker counter, float skyDarkness, ClientLevel world, CallbackInfoReturnable<Vector4f> cir) {
        if (ReplayOverrides.greenScreen()) cir.setReturnValue(new Vector4f(0f, 1f, 0f, 1f));
    }
    //#endif
}
