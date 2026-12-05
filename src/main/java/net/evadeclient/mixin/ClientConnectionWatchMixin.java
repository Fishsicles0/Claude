package net.evadeclient.mixin;

import io.netty.channel.ChannelHandlerContext;
import net.evadeclient.util.NetStats;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Connection Watch: notes when a packet last arrived on a connection (network thread; one volatile write). */
@Mixin(Connection.class)
public abstract class ClientConnectionWatchMixin {
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
    private void evade$packetArrived(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        NetStats.onReceive((Connection) (Object) this);
    }
}
