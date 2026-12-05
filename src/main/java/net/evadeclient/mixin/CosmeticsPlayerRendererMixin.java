package net.evadeclient.mixin;

import net.evadeclient.cosmetics.CosmeticsEngine;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmetics: works out what each player shows this frame and carries it on their render state. */
@Mixin(AvatarRenderer.class)
public abstract class CosmeticsPlayerRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void evade$cosmetics(Avatar entity, AvatarRenderState state, float tickDelta, CallbackInfo ci) {
        CosmeticsEngine.extract(entity, state);
    }
}
