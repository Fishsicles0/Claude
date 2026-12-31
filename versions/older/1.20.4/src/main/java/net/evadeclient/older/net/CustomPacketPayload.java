package net.evadeclient.older.net;

import net.minecraft.resources.ResourceLocation;

/** A plugin message with a type of its own, as later versions have them; here it travels as a plain channel message. */
public interface CustomPacketPayload {
    Type<? extends CustomPacketPayload> type();

    record Type<T extends CustomPacketPayload>(ResourceLocation id) {}
}
