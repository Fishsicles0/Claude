package net.evadeclient.mixin;

import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Replay player POV: the first-person arms wear the watched player's skin. */
@Mixin(ItemInHandRenderer.class)
public abstract class ReplayPovSkinMixin {
    private static final String ARGS = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;)V";

    @ModifyArg(method = {"renderMapHand", "renderPlayerArm"}, index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/player/PlayerRenderer;renderRightHand" + ARGS))
    private AbstractClientPlayer evade$povRight(AbstractClientPlayer player) { return evade$pov(player); }

    @ModifyArg(method = {"renderMapHand", "renderPlayerArm"}, index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/player/PlayerRenderer;renderLeftHand" + ARGS))
    private AbstractClientPlayer evade$povLeft(AbstractClientPlayer player) { return evade$pov(player); }

    private static AbstractClientPlayer evade$pov(AbstractClientPlayer player) {
        AbstractClientPlayer pov = ReplayOverrides.povPlayer();
        return pov != null ? pov : player;
    }
}
