package net.evadeclient.mixin;

import net.evadeclient.module.hud.JumpTimingHud;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells Jump Timing that your own player jumped. Read-only: the jump itself is untouched. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityJumpMixin {
    @Inject(method = "jumpFromGround", at = @At("HEAD"))
    private void evade$jumped(CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player) JumpTimingHud.onJump();
    }
}
