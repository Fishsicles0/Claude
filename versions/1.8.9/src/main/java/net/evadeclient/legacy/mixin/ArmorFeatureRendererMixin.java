package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ArmorFeatureRenderer.class)
public class ArmorFeatureRendererMixin {
    @Inject(method = "combineTextures", at = @At("HEAD"), cancellable = true)
    private void evade$red(CallbackInfoReturnable<Boolean> cir) { if (Evade.on(Evade.animations) && Evade.animations.redArmor.on()) cir.setReturnValue(true); }
}
