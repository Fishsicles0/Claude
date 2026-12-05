package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replay player POV: the first-person arms wear the watched player's skin. */
@Mixin(ItemInHandRenderer.class)
public abstract class ReplayPovSkinMixin {
    @WrapOperation(method = {"renderMapHand", "renderPlayerArm"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/AbstractClientPlayer;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;"))
    private PlayerSkin evade$povSkin(AbstractClientPlayer player, Operation<PlayerSkin> original) {
        AbstractClientPlayer pov = ReplayOverrides.povPlayer();
        return pov != null ? pov.getSkin() : original.call(player);
    }
}
