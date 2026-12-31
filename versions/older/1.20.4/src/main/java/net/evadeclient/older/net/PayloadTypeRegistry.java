package net.evadeclient.older.net;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** How each plugin message is written and read, per direction. */
public final class PayloadTypeRegistry {
    private static final PayloadTypeRegistry C2S = new PayloadTypeRegistry(), S2C = new PayloadTypeRegistry();
    private final Map<ResourceLocation, StreamCodec<?, ?>> codecs = new ConcurrentHashMap<>();

    private PayloadTypeRegistry() {}

    public static PayloadTypeRegistry playC2S() { return C2S; }

    public static PayloadTypeRegistry playS2C() { return S2C; }

    public <T extends CustomPacketPayload> void register(CustomPacketPayload.Type<T> type, StreamCodec<? super FriendlyByteBuf, T> codec) {
        if (codecs.putIfAbsent(type.id(), codec) != null) throw new IllegalArgumentException(type.id() + " is already registered");
    }

    @SuppressWarnings("unchecked")
    <T extends CustomPacketPayload> StreamCodec<FriendlyByteBuf, T> codec(ResourceLocation id) {
        var c = (StreamCodec<FriendlyByteBuf, T>) codecs.get(id);
        if (c == null) throw new IllegalArgumentException(id + " isn't registered");
        return c;
    }
}
