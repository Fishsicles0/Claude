package net.evadeclient.mixin;

import net.evadeclient.module.hud.PickupFeedHud;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pickup Feed: reads the pickup-animation packet on the client thread, before vanilla shrinks or removes the item
 * entity (the first read of the item id comes after the hop to the client thread).
 */
@Mixin(ClientPacketListener.class)
public abstract class PickupFeedMixin {
    @Inject(method = "handleTakeItemEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundTakeItemEntityPacket;getItemId()I", ordinal = 0))
    private void evade$pickupFeed(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
        Guard.run(PickupFeedHud.class, "pickup", () -> {
            var level = Minecraft.getInstance().level;
            if (level == null || PickupFeedHud.active() == null) return;
            PickupFeedHud.onPickup(level.getEntity(packet.getItemId()), level.getEntity(packet.getPlayerId()), packet.getAmount());
        });
    }
}
