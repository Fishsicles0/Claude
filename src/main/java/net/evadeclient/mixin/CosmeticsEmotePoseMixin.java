package net.evadeclient.mixin;

import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.Emotes;
import net.evadeclient.cosmetics.RenderData;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmetics: an emote poses the player model on top of vanilla's angles (only while one plays). */
@Mixin(PlayerModel.class)
public abstract class CosmeticsEmotePoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void evade$emote(AvatarRenderState state, CallbackInfo ci) {
        RenderData d = CosmeticsEngine.data(state);
        if (d != null && d.emote != null) Emotes.apply((PlayerModel) (Object) this, d.emote);
    }
}
