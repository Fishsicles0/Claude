package net.evadeclient.mixin;

import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pack Tweaks Hide Arrows Stuck In You: your own player is drawn without stuck arrows and bee stingers. */
@Mixin(AvatarRenderer.class)
public abstract class StuckArrowsMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void evade$hideStuck(Avatar entity, AvatarRenderState state, float tickProgress, CallbackInfo ci) {
        if (PackTweaks.hidesStuckIn(entity)) {
            state.arrowCount = 0;
            state.stingerCount = 0;
        }
    }
}
