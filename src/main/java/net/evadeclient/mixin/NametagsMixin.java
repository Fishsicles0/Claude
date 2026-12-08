package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Nametags;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nametags: your own name tag in third person (vanilla never draws the camera entity's tag). */
@Mixin(LivingEntityRenderer.class)
public abstract class NametagsMixin {
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("RETURN"), cancellable = true)
    private void evade$showOwn(LivingEntity entity, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && Nametags.showOwnTag(entity)) cir.setReturnValue(true);
    }
}
