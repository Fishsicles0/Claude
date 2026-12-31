package net.evadeclient.mixin;

import net.evadeclient.module.visuals.FirstPersonBody;
import net.evadeclient.module.visuals.PlayerAnimations;
import net.evadeclient.older.DrawnMob;
import net.evadeclient.older.state.PlayerRenderState;
import net.evadeclient.util.Guard;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Player Animations on players' bodies (armour copies them here), and First-Person Body's missing head and arms. */
@Mixin(HumanoidModel.class)
public abstract class PlayerAnimationsMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void evade$pose(LivingEntity who, float a, float b, float c, float d, float e, CallbackInfo ci) {
        if (!(DrawnMob.of(who) instanceof PlayerRenderState s)) return;
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        Guard.run(PlayerAnimations.class, "pose", () -> PlayerAnimations.apply(model, s));
        FirstPersonBody.trim(model, s, false); // the game shows every part again for the next player
    }
}
