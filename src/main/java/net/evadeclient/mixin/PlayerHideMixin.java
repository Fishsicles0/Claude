package net.evadeclient.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Player cards' "Hide this player": a player you hid isn't drawn on your screen for the rest of the session. Only
 * takes things away from your own view; nothing is sent anywhere.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class PlayerHideMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void evade$hidePlayer(E entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player p && net.evadeclient.social.PlayerCards.isHidden(p.getUUID())) cir.setReturnValue(false);
    }
}
