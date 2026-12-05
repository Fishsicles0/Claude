package net.evadeclient.mixin;

import io.netty.channel.ChannelHandlerContext;
import net.evadeclient.replay.ReplayRecorder;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands every packet the client receives to the replay recorder, before the game handles it. */
@Mixin(Connection.class)
public abstract class ClientConnectionReplayMixin {
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
    private void evade$recordPacket(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        ReplayRecorder.onPacket((Connection) (Object) this, packet);
    }
}
