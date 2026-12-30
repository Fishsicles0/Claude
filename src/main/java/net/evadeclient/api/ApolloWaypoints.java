package net.evadeclient.api;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.visuals.Waypoints;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Waypoints from servers that run Apollo (an open, MIT-licensed server API) instead of the Evade Server API. Only its
 * waypoint messages are read; they end up in {@link ApiWaypoints} and are drawn like any other server waypoint.
 *
 * <p>A server only sends them to players whose client announced the {@code lunar:apollo} channel, so Evade announces
 * it while the Waypoints mod and its "Server Waypoints" setting are on, and takes it back when either is switched
 * off. Nothing is ever sent on the channel: no handshake, no client name or version, no mod list.
 *
 * <p>Messages are Protocol Buffers ({@code google.protobuf.Any} around one message). The few fields needed are read
 * by hand; anything unknown is skipped, and a message that is cut short or malformed is ignored as a whole.
 */
public final class ApolloWaypoints {
    public static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("lunar", "apollo");
    private static final String WAYPOINT = "lunarclient.apollo.waypoint.v1.", WORLD = "lunarclient.apollo.player.v1.UpdatePlayerWorldMessage";
    private static final int MAX_BODY = 1 << 20;

    /** S2C {@code lunar:apollo}: the raw message, no length prefix. */
    public record ApolloPayload(byte[] body) implements CustomPacketPayload {
        public static final Type<ApolloPayload> ID = new Type<>(CHANNEL);
        public static final StreamCodec<FriendlyByteBuf, ApolloPayload> CODEC = StreamCodec.ofMember(
                (p, buf) -> buf.writeBytes(p.body()),
                buf -> { byte[] b = new byte[Math.min(buf.readableBytes(), MAX_BODY)]; buf.readBytes(b); buf.skipBytes(buf.readableBytes()); return new ApolloPayload(b); });
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** False when the channel couldn't be set up (another mod already reads it): then this stays out of the way. */
    private static boolean usable;
    /** The connection the channel is announced on, or null. */
    private static final net.evadeclient.util.Held<ClientPacketListener> announcedOn = new net.evadeclient.util.Held<>();
    private static int warnings;

    private ApolloWaypoints() {}

    static void register() {
        try {
            PayloadTypeRegistry.playS2C().register(ApolloPayload.ID, ApolloPayload.CODEC);
            usable = true;
        } catch (RuntimeException e) {
            EvadeClient.LOG.info("{} is already used by another mod: Evade leaves it alone", CHANNEL);
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(ApiWaypoints::newConnection));
    }

    /** Announces the channel, or takes it back, whenever the setting and this connection don't match. */
    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener on = mc.getConnection();
        if (on == null && announcedOn.get() != null) { // left: here, because the game can drop tasks queued by the disconnect event
            announcedOn.set(null);
            ApiWaypoints.newConnection();
        }
        if (!usable || on == null || mc.player == null) return;
        boolean want = Waypoints.wantsOtherServerWaypoints(), have = announcedOn.get() == on;
        if (want == have) return;
        try {
            if (want) {
                ClientPlayNetworking.registerReceiver(ApolloPayload.ID, (payload, ctx) -> ctx.client().execute(() -> {
                    if (announcedOn.get() == on) handle(payload.body()); // not one still queued when the player left
                }));
                announcedOn.set(on);
            } else {
                announcedOn.set(null);
                ClientPlayNetworking.unregisterReceiver(CHANNEL);
                ApiWaypoints.clearApollo();
            }
        } catch (RuntimeException e) {
            usable = false;
            EvadeClient.LOG.warn("Couldn't switch {}: waypoints from it stay off", CHANNEL, e);
        }
    }

    /** Whether the channel is announced on the current connection. */
    public static boolean announced() {
        ClientPacketListener on = Minecraft.getInstance().getConnection();
        return on != null && announcedOn.get() == on;
    }

    // ------------------------------------------------------------------ messages

    /** Handles one raw message (render thread). Returns whether it was one this client uses. */
    public static boolean handle(byte[] body) {
        try {
            String type = "";
            Reader value = new Reader(new byte[0]);
            for (Reader r = new Reader(body); r.next(); ) {
                if (r.field == 1 && r.wire == 2) type = r.string();
                else if (r.field == 2 && r.wire == 2) value = r.message();
                else r.skip();
            }
            type = type.substring(type.lastIndexOf('/') + 1);
            if (type.equals(WORLD)) {
                ApiWaypoints.apolloWorld(name(value));
                return true;
            }
            if (!type.startsWith(WAYPOINT)) return false;
            switch (type.substring(WAYPOINT.length())) {
                case "DisplayWaypointMessage" -> { return display(value); }
                case "RemoveWaypointMessage" -> ApiWaypoints.removeApollo(name(value));
                case "ShowWaypointMessage" -> ApiWaypoints.hideApollo(name(value), false);
                case "HideWaypointMessage" -> ApiWaypoints.hideApollo(name(value), true);
                case "ResetWaypointsMessage" -> ApiWaypoints.clearApollo();
                default -> { return false; }
            }
            return true;
        } catch (RuntimeException e) {
            if (warnings++ < 5) EvadeClient.LOG.warn("Ignored a {} message it couldn't read ({})", CHANNEL, e.getMessage());
            return false;
        }
    }

    /** Field 1 of a message as text: the waypoint's name, or the world's. */
    private static String name(Reader r) {
        String s = "";
        while (r.next()) {
            if (r.field == 1 && r.wire == 2) s = r.string();
            else r.skip();
        }
        return s;
    }

    private static boolean display(Reader r) {
        String name = "", world = "";
        int x = 0, y = 0, z = 0, color = 0;
        boolean placed = false, coloured = false, hidden = false, beam = false, box = false;
        while (r.next()) {
            if (r.field == 1 && r.wire == 2) name = r.string();
            else if (r.field == 2 && r.wire == 2) {
                placed = true;
                for (Reader at = r.message(); at.next(); ) {
                    if (at.field == 1 && at.wire == 2) world = at.string();
                    else if (at.field == 2 && at.wire == 0) x = at.zigzag();
                    else if (at.field == 3 && at.wire == 0) y = at.zigzag();
                    else if (at.field == 4 && at.wire == 0) z = at.zigzag();
                    else at.skip();
                }
            } else if (r.field == 3 && r.wire == 2) {
                coloured = true;
                for (Reader c = r.message(); c.next(); ) {
                    if (c.field == 1 && c.wire == 0) color = (int) c.varint();
                    else c.skip();
                }
            } else if (r.field == 5 && r.wire == 0) hidden = r.varint() != 0;
            else if (r.field == 6 && r.wire == 0) beam = r.varint() != 0;
            else if (r.field == 7 && r.wire == 0) box = r.varint() != 0;
            else r.skip();
        }
        if (name.isBlank() || !placed || Math.abs((long) x) > ApiJson.MAX_XZ || Math.abs((long) z) > ApiJson.MAX_XZ
                || Math.abs((long) y) > ApiJson.MAX_Y) return false;
        // "False" isn't sent, and older servers don't know the beam and box fields: with neither set, draw the beam.
        return ApiWaypoints.addApollo(name, world, x, y, z, (coloured ? color : Waypoints.DEFAULT_COLOR) | 0xFF000000, hidden, beam || !box);
    }

    /** Reads one Protocol Buffers message; throws when it is cut short. */
    private static final class Reader {
        private final ByteBuffer in;
        int field, wire;

        Reader(byte[] b) { this(ByteBuffer.wrap(b)); }

        private Reader(ByteBuffer b) { in = b.order(ByteOrder.LITTLE_ENDIAN); }

        /** Moves to the next field; false at the end. */
        boolean next() {
            if (!in.hasRemaining()) return false;
            long tag = varint();
            field = (int) (tag >>> 3);
            wire = (int) (tag & 7);
            if (field <= 0) throw new IllegalArgumentException("bad field");
            return true;
        }

        long varint() {
            long v = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (!in.hasRemaining()) throw new IllegalArgumentException("cut short");
                byte b = in.get();
                v |= (long) (b & 0x7F) << shift;
                if (b >= 0) return v;
            }
            throw new IllegalArgumentException("number too long");
        }

        int zigzag() {
            int n = (int) varint();
            return (n >>> 1) ^ -(n & 1);
        }

        /** The current length-delimited field as a message of its own. */
        Reader message() {
            long n = varint();
            if (n < 0 || n > in.remaining()) throw new IllegalArgumentException("cut short");
            ByteBuffer part = in.slice(in.position(), (int) n);
            in.position(in.position() + (int) n);
            return new Reader(part);
        }

        String string() { return StandardCharsets.UTF_8.decode(message().in).toString(); }

        void skip() {
            switch (wire) {
                case 0 -> varint();
                case 1 -> skip(8);
                case 2 -> message();
                case 5 -> skip(4);
                default -> throw new IllegalArgumentException("unknown wire type " + wire);
            }
        }

        private void skip(int n) {
            if (n > in.remaining()) throw new IllegalArgumentException("cut short");
            in.position(in.position() + n);
        }
    }
}
