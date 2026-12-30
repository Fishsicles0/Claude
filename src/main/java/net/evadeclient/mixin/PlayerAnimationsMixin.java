package net.evadeclient.mixin;

import net.evadeclient.module.visuals.PlayerAnimations;
import net.evadeclient.util.Guard;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Player Animations: eating, maps, rowing and climbing on players' bodies and the armour they wear. */
@Mixin(HumanoidModel.class)
public abstract class PlayerAnimationsMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void evade$pose(HumanoidRenderState state, CallbackInfo ci) {
        Guard.run(PlayerAnimations.class, "pose", () -> PlayerAnimations.apply((HumanoidModel<?>) (Object) this, state));
    }
}
