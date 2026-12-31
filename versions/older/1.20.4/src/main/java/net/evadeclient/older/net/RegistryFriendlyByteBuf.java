package net.evadeclient.older.net;

import io.netty.buffer.ByteBuf;
import java.util.function.Function;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;

/** A packet buffer that knows the world's registries; nothing written here needs them yet. */
public class RegistryFriendlyByteBuf extends FriendlyByteBuf {
    public RegistryFriendlyByteBuf(ByteBuf buf, RegistryAccess registries) { super(buf); }

    public static Function<ByteBuf, RegistryFriendlyByteBuf> decorator(RegistryAccess registries) {
        return buf -> new RegistryFriendlyByteBuf(buf, registries);
    }
}
