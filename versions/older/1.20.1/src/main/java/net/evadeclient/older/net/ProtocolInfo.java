package net.evadeclient.older.net;

import io.netty.buffer.ByteBuf;
import java.util.function.Function;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

/** One stage of a connection, server to client: turns its packets into bytes and back (id first, as on the wire). */
public record ProtocolInfo<T extends PacketListener>(ConnectionProtocol stage) {
    public ProtocolInfo<T> codec() { return this; }

    /** Later versions tie the play stage to a world's registries; here it stands alone. */
    public ProtocolInfo<T> bind(Function<ByteBuf, ?> buffers) { return this; }

    public void encode(ByteBuf out, Packet<?> packet) {
        int id = stage.getPacketId(PacketFlow.CLIENTBOUND, packet);
        if (id < 0) throw new IllegalArgumentException(packet.getClass() + " isn't part of " + stage);
        FriendlyByteBuf buf = new FriendlyByteBuf(out);
        buf.writeVarInt(id);
        packet.write(buf);
    }

    public Packet<?> decode(ByteBuf in) {
        FriendlyByteBuf buf = new FriendlyByteBuf(in);
        int id = buf.readVarInt();
        Packet<?> packet = stage.createPacket(PacketFlow.CLIENTBOUND, id, buf);
        if (packet == null) throw new IllegalArgumentException("Unknown packet " + id + " in " + stage);
        return packet;
    }

    /** Puts a connection in this stage with {@code listener} reading it. */
    public static void setup(Connection connection, io.netty.channel.Channel channel, ProtocolInfo<?> info, PacketListener listener) {
        connection.setProtocol(info.stage());
        connection.setListener(listener);
    }

    /** This version goes straight from signing in to playing: no packet moves the connection on. */
    public static void follow(io.netty.channel.Channel channel, Packet<?> packet) {}
}
