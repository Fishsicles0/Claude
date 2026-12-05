package net.evadeclient.mixin;

import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Replay player POV: the first-person arms wear the watched player's skin (26.x: the skin texture goes to the hand). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class ReplayPovSkinMixin {
    @ModifyArg(method = "renderPlayerHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/player/AvatarRenderer;renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V"),
            index = 3)
    private Identifier evade$povSkinRight(Identifier skin) {
        return evade$pov(skin);
    }

    @ModifyArg(method = "renderPlayerHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/player/AvatarRenderer;renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V"),
            index = 3)
    private Identifier evade$povSkinLeft(Identifier skin) {
        return evade$pov(skin);
    }

    private static Identifier evade$pov(Identifier skin) {
        AbstractClientPlayer pov = ReplayOverrides.povPlayer();
        return pov != null ? pov.getSkin().body().texturePath() : skin;
    }
}
