package net.evadeclient.older.net;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.PlayChannelHandler;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Fabric's client plugin messages in the shape later versions have, on top of the plain channels this one has. */
public final class ClientPlayNetworking {
    private ClientPlayNetworking() {}

    public record Context(Minecraft client, LocalPlayer player) {}

    @FunctionalInterface
    public interface PlayPayloadHandler<T> { void receive(T payload, Context context); }

    public static boolean canSend(CustomPacketPayload.Type<?> type) { return canSend(type.id()); }

    public static boolean canSend(ResourceLocation channel) {
        return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(channel);
    }

    public static void send(CustomPacketPayload payload) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        PayloadTypeRegistry.playC2S().codec(payload.type().id()).encode(buf, payload);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(payload.type().id(), buf);
    }

    public static <T extends CustomPacketPayload> boolean registerGlobalReceiver(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler) {
        return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(type.id(), reader(type, handler));
    }

    /** Only for the current connection. */
    public static <T extends CustomPacketPayload> boolean registerReceiver(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler) {
        return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerReceiver(type.id(), reader(type, handler));
    }

    public static boolean unregisterReceiver(ResourceLocation channel) {
        return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.unregisterReceiver(channel) != null;
    }

    private static <T extends CustomPacketPayload> PlayChannelHandler reader(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler) {
        StreamCodec<FriendlyByteBuf, T> codec = PayloadTypeRegistry.playS2C().codec(type.id());
        // read here: the buffer is gone once this returns
        return (client, listener, buf, sender) -> {
            T payload = codec.decode(buf);
            client.execute(() -> handler.receive(payload, new Context(client, client.player)));
        };
    }
}
