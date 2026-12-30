package net.evadeclient.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.evadeclient.EvadeClient;
import net.evadeclient.schematic.Placement;
import net.evadeclient.schematic.Schematic;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.function.Consumer;

/**
 * "Paste on this server": hands a schematic to the Evade Server API plugin, which pastes it itself, only for players
 * the server allows (permission {@code evade.paste}, ops by default, and {@code paste.enabled} in its config). The
 * server says so with {@code {"type":"paste.allowed","allowed":true,"max":N}}; without that this is never offered.
 *
 * <p>C2S {@code evade:paste}, first byte the kind: 0 = begin (UTF-8 JSON: origin, size, palette, flags), 1 = data
 * (int paste id, int part number, bytes of the {@link PasteCodec} stream), 2 = end (int id), 3 = undo, 4 = cancel.
 * At most {@link #PARTS_PER_TICK} parts of {@link #PART} bytes go out each tick. The server answers with
 * {@code paste.status} messages ({@code text}, {@code progress} 0..1, {@code done}).
 */
public final class ApiPaste {
    public static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("evade", "paste");
    /** Bytes of block stream per message (custom payloads from the client are capped at 32 KiB). */
    static final int PART = 30_000;
    /** Messages a tick: about 2.4 MB a second, well under servers' packet limits. */
    static final int PARTS_PER_TICK = 4;

    public record PastePayload(byte[] body) implements CustomPacketPayload {
        public static final Type<PastePayload> ID = new Type<>(CHANNEL);
        public static final StreamCodec<FriendlyByteBuf, PastePayload> CODEC = StreamCodec.ofMember(
                (p, buf) -> buf.writeBytes(p.body),
                buf -> { byte[] b = new byte[Math.min(buf.readableBytes(), 32767)]; buf.readBytes(b); buf.skipBytes(buf.readableBytes()); return new PastePayload(b); });
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    private static volatile boolean allowed;
    /**
     * The connection the server's "yes" came on. The permission lasts for that whole connection: a join event that
     * lands after the answer, a server "reset" or the server's channel list arriving late doesn't take it away.
     */
    private static final net.evadeclient.util.Held<Object> allowedOn = new net.evadeclient.util.Held<>();
    /** When this client last asked the server again (a fresh hello), so pressing Paste can't spam it. */
    private static long askedAt;
    private static volatile long maxBlocks;
    private static int nextId = 1;
    /** Parts still to send (client thread). */
    private static final ArrayDeque<byte[]> outgoing = new ArrayDeque<>();
    private static int sendingId;
    private static int partsTotal;
    private static String status;
    private static double progress = -1;
    private static boolean encoding;
    /** Goes up on every cancel, server reset and new connection: a paste prepared before that is dropped, not sent. */
    private static int generation;

    private ApiPaste() {}

    static void register() {
        PayloadTypeRegistry.playC2S().register(PastePayload.ID, PastePayload.CODEC);
    }

    /** Whether the server you're on lets you paste schematics through its Evade plugin. */
    public static boolean allowed() {
        Minecraft mc = Minecraft.getInstance();
        Object conn = mc.getConnection();
        // Never in your own world: there the singleplayer paste is the one.
        return allowed && conn != null && conn == allowedOn.get() && !mc.hasSingleplayerServer();
    }

    /**
     * On a server that didn't (yet) say you may paste: asks again with a fresh hello (the Evade Server API plugin
     * answers every hello), at most every 5 seconds. True if it asked.
     */
    public static boolean askAgain() {
        long now = System.currentTimeMillis();
        if (now - askedAt < 5000) return false;
        askedAt = now;
        return ServerApi.helloAgain();
    }
    public static long maxBlocks() { return maxBlocks; }
    /** The latest line from the server about the paste, or null. */
    public static String status() { return status; }
    /** 0..1 while sending or pasting, else -1. */
    public static double progress() { return progress; }
    public static boolean busy() { return encoding || !outgoing.isEmpty() || progress >= 0; }

    static void clear() {
        // Same connection (a late join event, a server reset): keep the server's answer. A new one starts without.
        if (allowedOn.get() != Minecraft.getInstance().getConnection()) {
            allowed = false;
            allowedOn.set(null);
            maxBlocks = 0;
        }
        outgoing.clear();
        status = null;
        progress = -1;
        encoding = false;
        generation++;
    }

    static boolean handle(String type, JsonObject o) {
        if (type.equals("paste.allowed")) {
            allowed = o.has("allowed") && o.get("allowed").getAsBoolean();
            allowedOn.set(allowed ? Minecraft.getInstance().getConnection() : null);
            EvadeClient.LOG.info("Server API: this server {} schematic pastes", allowed ? "allows" : "doesn't allow");
            maxBlocks = (long) ApiJson.num(o, "max", 0);
            return true;
        }
        // paste.status
        status = ApiJson.str(o, "text", "", ApiJson.MAX_TEXT);
        boolean done = o.has("done") && o.get("done").getAsBoolean();
        progress = done ? -1 : Math.max(0, Math.min(1, ApiJson.num(o, "progress", 0)));
        if (done || o.has("notify") && o.get("notify").getAsBoolean())
            Notifications.push("Schematics", status, !(o.has("ok") && !o.get("ok").getAsBoolean()));
        return true;
    }

    /**
     * Sends the placement to the server to paste. {@code done} gets one line now (started, or why not); the server's
     * own result comes as a notification.
     */
    public static boolean paste(Placement p, boolean includeAir, Consumer<String> done) {
        if (!allowed()) { done.accept("This server doesn't allow pasting (it needs the Evade Server API plugin and your permission)."); return false; }
        if (busy()) { done.accept("A paste is still going: wait for it to finish."); return false; }
        Minecraft mc = Minecraft.getInstance();
        Schematic s = p.schematic;
        long volume = (long) p.sizeX() * p.sizeY() * p.sizeZ();
        BlockState[] pal = p.placedPalette();
        // Palette as text (index 0 = leave alone), and how many blocks would be set.
        String[] names = new String[pal.length];
        long count = 0;
        int[] perIndex = new int[pal.length];
        for (short b : s.blocks) perIndex[b]++;
        JsonArray palette = new JsonArray();
        palette.add("");
        int[] remap = new int[pal.length];
        for (int i = 1; i < pal.length; i++) {
            if (pal[i] == null || (!includeAir && pal[i].isAir())) continue;
            names[i] = BlockStateParser.serialize(pal[i]);
            remap[i] = palette.size();
            palette.add(names[i]);
            count += perIndex[i];
        }
        if (count == 0) { done.accept("There's nothing to paste."); return false; }
        long max = maxBlocks > 0 ? maxBlocks : 10_000_000L;
        if (count > max) { done.accept(String.format(java.util.Locale.ROOT, "That's too many blocks for this server (%,d; it allows %,d).", count, max)); return false; }
        BlockPos o = p.origin();
        int id = nextId++;
        JsonObject begin = new JsonObject();
        begin.addProperty("id", id);
        begin.addProperty("x", o.getX()); begin.addProperty("y", o.getY()); begin.addProperty("z", o.getZ());
        begin.addProperty("sx", p.sizeX()); begin.addProperty("sy", p.sizeY()); begin.addProperty("sz", p.sizeZ());
        begin.addProperty("blocks", count);
        begin.addProperty("name", s.name);
        begin.add("palette", palette);
        encoding = true;
        int gen = ++generation;
        progress = 0;
        status = "Getting the paste ready...";
        done.accept(String.format(java.util.Locale.ROOT, "Sending %,d blocks to the server...", count));
        // The box in placed order, then the codec: off the game thread (a big build takes a few hundred ms).
        Placement snap = new Placement(s, p.file, p.origin());
        snap.setMirror(p.mirror());
        snap.setRotation(p.rotation());
        Thread t = new Thread(() -> {
            try {
                byte[] stream = PasteCodec.encode(placed(snap, remap));
                mc.execute(() -> { if (gen == generation) queue(id, begin, stream); });
            } catch (Throwable e) {
                EvadeClient.LOG.warn("Server paste: couldn't prepare the schematic", e);
                mc.execute(() -> { if (gen != generation) return;
                    encoding = false; progress = -1; status = null;
                    Notifications.push("Schematics", "Couldn't prepare the paste: " + e.getClass().getSimpleName(), false); });
            }
        }, "Evade server paste");
        t.setDaemon(true);
        t.start();
        return true;
    }

    /** The placed box's palette indices (x, then z, then y), each schematic block mapped through {@code remap}. */
    static short[] placed(Placement snap, int[] remap) {
        Schematic s = snap.schematic;
        int psx = snap.sizeX(), psz = snap.sizeZ(), sx = s.sizeX, sz = s.sizeZ;
        short[] blocks = s.blocks;
        short[] placed = new short[psx * snap.sizeY() * psz];
        int[] xz = new int[2];
        for (int i = 0; i < blocks.length; i++) {
            int b = blocks[i];
            if (b == 0 || remap[b] == 0) continue;
            int lx = i % sx, rest = i / sx, lz = rest % sz, ly = rest / sz;
            snap.placedXZ(lx, lz, xz);
            placed[xz[0] + psx * (xz[1] + psz * ly)] = (short) remap[b];
        }
        return placed;
    }

    /**
     * For tests: what a paste of {@code p} would send, decoded back the way the server plugin decodes it: the block
     * text at each spot of the placed box (null = left alone), x then z then y.
     */
    public static String[] roundTripForTest(Placement p, boolean includeAir) {
        BlockState[] pal = p.placedPalette();
        java.util.List<String> names = new java.util.ArrayList<>();
        names.add(null);
        int[] remap = new int[pal.length];
        for (int i = 1; i < pal.length; i++) {
            if (pal[i] == null || (!includeAir && pal[i].isAir())) continue;
            remap[i] = names.size();
            names.add(BlockStateParser.serialize(pal[i]));
        }
        byte[] stream = PasteCodec.encode(placed(p, remap));
        short[] back = PasteCodec.decode(stream, p.sizeX() * p.sizeY() * p.sizeZ(), names.size());
        String[] out = new String[back.length];
        for (int i = 0; i < back.length; i++) out[i] = names.get(back[i]);
        return out;
    }

    private static void queue(int id, JsonObject begin, byte[] stream) {
        encoding = false;
        if (!allowed()) { progress = -1; status = null; return; }
        begin.addProperty("bytes", stream.length);
        outgoing.add(kind(0, begin.toString().getBytes(StandardCharsets.UTF_8)));
        int parts = (stream.length + PART - 1) / PART;
        for (int k = 0; k < parts; k++) {
            int from = k * PART, len = Math.min(PART, stream.length - from);
            ByteBuffer b = ByteBuffer.allocate(1 + 8 + len);
            b.put((byte) 1).putInt(id).putInt(k).put(stream, from, len);
            outgoing.add(b.array());
        }
        outgoing.add(ByteBuffer.allocate(5).put((byte) 2).putInt(id).array());
        sendingId = id;
        partsTotal = outgoing.size();
        status = "Sending the schematic...";
    }

    /** Asks the server to put back what your last paste there changed. */
    public static boolean undo(Consumer<String> done) {
        if (!allowed()) { done.accept("This server doesn't allow pasting."); return false; }
        ClientPlayNetworking.send(new PastePayload(new byte[]{3}));
        done.accept("Asked the server to undo your last paste.");
        return true;
    }

    /** Stops sending and tells the server to drop or stop the paste. */
    public static void cancel() {
        outgoing.clear();
        encoding = false;
        generation++;
        if (allowed()) ClientPlayNetworking.send(new PastePayload(new byte[]{4}));
        progress = -1;
        status = "Paste cancelled.";
    }

    static void tick() {
        if (outgoing.isEmpty()) return;
        if (!allowed()) { outgoing.clear(); progress = -1; return; }
        for (int i = 0; i < PARTS_PER_TICK && !outgoing.isEmpty(); i++) ClientPlayNetworking.send(new PastePayload(outgoing.poll()));
        // Sending counts as the first half of the progress; the server's pasting the second.
        progress = 0.5 * (partsTotal - outgoing.size()) / Math.max(1, partsTotal);
        if (outgoing.isEmpty()) status = "Sent: the server is pasting...";
    }

    private static byte[] kind(int k, byte[] body) {
        byte[] out = new byte[body.length + 1];
        out[0] = (byte) k;
        System.arraycopy(body, 0, out, 1, body.length);
        return out;
    }
}
