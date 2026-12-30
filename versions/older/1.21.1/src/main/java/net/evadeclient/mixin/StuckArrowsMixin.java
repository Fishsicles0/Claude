package net.evadeclient.mixin;

import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.layers.ArrowLayer;
import net.minecraft.client.renderer.entity.layers.BeeStingerLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pack Tweaks Hide Arrows Stuck In You: your own player is drawn without stuck arrows and bee stingers. */
@Mixin({ArrowLayer.class, BeeStingerLayer.class})
public abstract class StuckArrowsMixin {
    @Inject(method = "numStuck", at = @At("HEAD"), cancellable = true)
    private void evade$hideStuck(LivingEntity who, CallbackInfoReturnable<Integer> cir) {
        if (who instanceof AbstractClientPlayer p && PackTweaks.hidesStuckIn(p)) cir.setReturnValue(0);
    }
}
