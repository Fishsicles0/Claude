package net.evadeclient.mixin;

import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.Emotes;
import net.evadeclient.cosmetics.RenderData;
import net.evadeclient.older.DrawnMob;
import net.evadeclient.older.state.PlayerRenderState;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmetics: an emote poses the player model on top of vanilla's angles (only while one plays). */
@Mixin(PlayerModel.class)
public abstract class CosmeticsEmotePoseMixin {
    @Unique private boolean evade$emoted;

    /** The game sets only some of the angles each frame, so those an emote left behind are put back first. */
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void evade$rest(LivingEntity who, float a, float b, float c, float d, float e, CallbackInfo ci) {
        if (!evade$emoted) return;
        evade$emoted = false;
        DrawnMob.rest((PlayerModel<?>) (Object) this);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void evade$emote(LivingEntity who, float a, float b, float c, float e, float f, CallbackInfo ci) {
        if (!(DrawnMob.of(who) instanceof PlayerRenderState s)) return;
        RenderData d = CosmeticsEngine.data(s);
        if (d == null || d.emote == null) return;
        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        evade$emoted = true;
        Emotes.apply(model, d.emote);
        DrawnMob.follow(model);
    }
}
