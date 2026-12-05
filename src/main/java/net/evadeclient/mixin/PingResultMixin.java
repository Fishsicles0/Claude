package net.evadeclient.mixin;

import net.evadeclient.util.NetStats;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ping Graph: a vanilla ping query came back; its round trip goes into NetStats (network thread). */
@Mixin(ClientPacketListener.class)
public abstract class PingResultMixin {
    @Inject(method = "handlePongResponse", at = @At("TAIL"))
    private void evade$pingResult(ClientboundPongResponsePacket packet, CallbackInfo ci) {
        NetStats.onPingResult(packet.time());
    }
}
