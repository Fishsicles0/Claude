package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.older.DrawnMob;
import net.evadeclient.older.state.PlayerRenderState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmetics: the game's own cape is left out while an Evade cape hangs in its place. */
@Mixin(CapeLayer.class)
public abstract class CapeHideMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void evade$hide(PoseStack m, MultiBufferSource q, int light, AbstractClientPlayer who, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        if (DrawnMob.of(who) instanceof PlayerRenderState s && !s.showCape) ci.cancel();
    }
}
