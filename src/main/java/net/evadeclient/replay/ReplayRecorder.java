package net.evadeclient.replay;

import net.evadeclient.util.Swing;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.evadeclient.EvadeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Records what's needed to replay a session in 3D: every packet the server sends (encoded exactly as the game
 * does, from the first configuration packet), and the local player's own movement, swings and equipment (the
 * server never sends you your own). Works the same in multiplayer and singleplayer.
 * <p>
 * The whole session since joining is captured to a temporary file while the Replay module is on; "Start
 * recording" marks where the saved replay begins and "Save" writes it, so you can start recording mid-match.
 */
public final class ReplayRecorder {
    private static final Minecraft mc = Minecraft.getInstance();
    private static volatile Session session;

    private ReplayRecorder() {}

    /** One connection's capture. */
    static final class Session {
        final Connection connection;
        final ReplayFile.StreamWriter writer;
        final long started = System.currentTimeMillis();
        volatile int tick;
        // what the player chose to keep
        volatile boolean recording;
        int startTick, pausedSince = -1;
        final List<int[]> pauses = new ArrayList<>();
        final List<ReplayFile.Marker> markers = new ArrayList<>();
        // encoder for play packets, rebuilt when the registries change (joining, reconfiguring)
        RegistryAccess boundTo;
        ProtocolInfo<ClientGamePacketListener> playState;
        // last written self state, to only write equipment changes
        final ItemStack[] lastEquip = new ItemStack[6];
        boolean lastSwinging;
        boolean failed;
        /** Done once no save is reading the capture file any more (it can be deleted then). */
        java.util.concurrent.CompletableFuture<Void> copying = java.util.concurrent.CompletableFuture.completedFuture(null);
        /** Uncompressed bytes captured so far (any thread). */
        final java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();

        Session(Connection connection, Path tmp) throws IOException {
            this.connection = connection;
            this.writer = new ReplayFile.StreamWriter(tmp);
        }
    }

    public static boolean active() { return session != null && !session.failed; }
    public static boolean recording() { Session s = session; return s != null && s.recording; }
    public static boolean paused() { Session s = session; return s != null && s.recording && s.pausedSince >= 0; }
    /** Seconds of the replay being kept so far. */
    public static int recordedTicks() {
        Session s = session;
        if (s == null || !s.recording) return 0;
        int t = s.tick - s.startTick;
        for (int[] p : s.pauses) t -= p[1] - p[0];
        if (s.pausedSince >= 0) t -= s.tick - s.pausedSince;
        return Math.max(0, t);
    }

    static boolean enabled() {
        var r = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.misc.Replay.class);
        return r != null && r.isEnabled();
    }

    // ------------------------------------------------------------------ packets (network thread)

    /** From the connection mixin, before a received packet is handled. */
    public static void onPacket(Connection connection, Packet<?> packet) {
        if (ReplayPlayer.isReplayConnection(connection)) return;
        var listener = connection.getPacketListener();
        boolean config = listener instanceof ClientConfigurationPacketListenerImpl;
        boolean play = listener instanceof ClientPacketListener;
        if (!config && !play) return;
        Session s = session;
        if (s == null || s.connection != connection) {
            if (!enabled()) return;
            // a session must start at the beginning (configuration), or there's no world to rebuild
            if (!config) return;
            s = begin(connection);
            if (s == null) return;
        }
        if (s.failed) return;
        try {
            if (config) {
                write(s, ReplayFile.CONFIG, encodeConfig(packet));
            } else {
                ClientPacketListener h = (ClientPacketListener) listener;
                ProtocolInfo<ClientGamePacketListener> state = playState(s, h.registryAccess());
                if (packet instanceof ClientboundBundlePacket bundle) {
                    for (Packet<? super ClientGamePacketListener> p : bundle.subPackets()) write(s, ReplayFile.PLAY, encode(state, p));
                } else write(s, ReplayFile.PLAY, encode(state, packet));
            }
        } catch (Throwable t) {
            // one odd packet (a mod's custom payload the client can't re-encode) shouldn't end the recording
            EvadeClient.LOG.debug("Replay: skipped {}: {}", packet.getClass().getSimpleName(), t.toString());
        }
    }

    private static synchronized Session begin(Connection connection) {
        Session old = session;
        if (old != null && old.connection == connection) return old;
        if (old != null) end(false);
        try {
            Path tmp = ReplayFile.dir().resolve(".capture").resolve("session-" + System.currentTimeMillis() + ".bin");
            Session s = new Session(connection, tmp);
            session = s;
            var r = EvadeClient.modules.get(net.evadeclient.module.misc.Replay.class);
            if (r != null && r.autoRecord(connection.isMemoryConnection())) { s.recording = true; s.startTick = 0; }
            return s;
        } catch (IOException e) {
            EvadeClient.LOG.warn("Replay: can't capture this session: {}", e.toString());
            return null;
        }
    }

    private static ProtocolInfo<ClientGamePacketListener> playState(Session s, RegistryAccess registries) {
        if (s.boundTo != registries || s.playState == null) {
            s.playState = GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(registries));
            s.boundTo = registries;
        }
        return s.playState;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static byte[] encodeConfig(Packet<?> packet) {
        ByteBuf buf = Unpooled.buffer();
        try {
            ((ProtocolInfo) ConfigurationProtocols.CLIENTBOUND).codec().encode(buf, packet);
            return bytes(buf);
        } finally { buf.release(); }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static byte[] encode(ProtocolInfo<ClientGamePacketListener> state, Packet<?> packet) {
        ByteBuf buf = Unpooled.buffer();
        try {
            ((ProtocolInfo) state).codec().encode(buf, packet);
            return bytes(buf);
        } finally { buf.release(); }
    }

    private static byte[] bytes(ByteBuf buf) {
        byte[] b = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), b);
        return b;
    }

    /**
     * While you haven't pressed Start recording, the background capture stops past this many uncompressed bytes
     * instead of filling the disk. Recording that you started is never cut.
     */
    static final long CAPTURE_CAP_BYTES = 4L << 30;

    private static void write(Session s, byte kind, byte[] data) {
        if (!s.recording && s.bytes.addAndGet(data.length) > CAPTURE_CAP_BYTES) {
            if (s.failed) return;
            s.failed = true;
            EvadeClient.LOG.info("Replay: background capture passed {} GB without a recording; stopped until you rejoin", CAPTURE_CAP_BYTES >> 30);
            // close and delete off this thread (this is often the network thread)
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                try { s.writer.close(); } catch (IOException ignored) {}
                try { Files.deleteIfExists(s.writer.file()); } catch (IOException ignored) {}
            });
            return;
        }
        try {
            s.writer.write(kind, s.tick, data);
        } catch (IOException e) {
            s.failed = true;
            EvadeClient.LOG.warn("Replay: recording stopped: {}", e.toString());
        }
    }

    /** Voice chat audio (any thread): goes in at the current tick of the live session, if there is one. */
    static void voice(byte[] data) {
        Session s = session;
        if (s == null || s.failed || ReplayPlayer.active()) return;
        write(s, ReplayFile.VOICE, data);
    }

    /** The local player's UUID while a live session is being captured (for recording your own voice). */
    static java.util.UUID livePlayer() {
        Session s = session;
        return s == null || s.failed || mc.player == null || ReplayPlayer.active() ? null : mc.player.getUUID();
    }

    // ------------------------------------------------------------------ the local player (client thread)

    /** End of every client tick: write where you are, then move the clock on. */
    public static void tick() {
        Session s = session;
        if (s == null) return;
        LocalPlayer p = mc.player;
        if (p != null && p.connection != null && p.connection.getConnection() == s.connection && !s.failed) {
            writeSelf(s, p);
        }
        s.tick++;
    }

    private static void writeSelf(Session s, LocalPlayer p) {
        RegistryAccess reg = p.connection.registryAccess();
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(64), reg);
        try {
            buf.writeVarInt(p.getId());
            buf.writeDouble(p.getX());
            buf.writeDouble(p.getY());
            buf.writeDouble(p.getZ());
            buf.writeFloat(p.getYRot());
            buf.writeFloat(p.getXRot());
            buf.writeFloat(p.getYHeadRot());
            buf.writeFloat(p.getVisualRotationYInDegrees());
            buf.writeVarInt(p.getPose().ordinal());
            int flags = (p.isShiftKeyDown() ? 1 : 0) | (p.isSprinting() ? 2 : 0) | (p.onGround() ? 4 : 0) | (p.isUsingItem() ? 8 : 0)
                    | (p.getUsedItemHand() == InteractionHand.OFF_HAND ? 16 : 0) | (p.isFallFlying() ? 32 : 0) | (p.isSwimming() ? 64 : 0);
            buf.writeVarInt(flags);
            write(s, ReplayFile.SELF, bytes(buf));
        } finally { buf.release(); }
        // swings start the arm animation on the recorded player
        if (Swing.active(p) && !s.lastSwinging && Swing.ticks(p) <= 1) {
            RegistryFriendlyByteBuf sb = new RegistryFriendlyByteBuf(Unpooled.buffer(4), reg);
            try {
                sb.writeVarInt(p.getId());
                sb.writeBoolean(Swing.offHand(p));
                write(s, ReplayFile.SWING, bytes(sb));
            } finally { sb.release(); }
        }
        s.lastSwinging = Swing.active(p);
        // equipment, only when it changes
        EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < slots.length; i++) {
            ItemStack now = p.getItemBySlot(slots[i]);
            if (s.lastEquip[i] != null && ItemStack.matches(s.lastEquip[i], now)) continue;
            s.lastEquip[i] = now.copy();
            RegistryFriendlyByteBuf eb = new RegistryFriendlyByteBuf(Unpooled.buffer(32), reg);
            try {
                eb.writeVarInt(p.getId());
                eb.writeVarInt(i);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(eb, now);
                write(s, ReplayFile.EQUIP, bytes(eb));
            } catch (Exception e) {
                // an item the client can't re-encode: skip it
            } finally { eb.release(); }
        }
    }

    // ------------------------------------------------------------------ what the player controls

    /** Starts keeping the replay from now (the session since joining is already captured). */
    public static boolean start() {
        Session s = session;
        if (s == null || s.failed) return false;
        if (s.recording) return true;
        s.recording = true;
        s.startTick = s.tick;
        s.pauses.clear();
        s.markers.clear();
        s.pausedSince = -1;
        return true;
    }

    public static void togglePause() {
        Session s = session;
        if (s == null || !s.recording) return;
        if (s.pausedSince >= 0) { s.pauses.add(new int[]{s.pausedSince, s.tick}); s.pausedSince = -1; }
        else s.pausedSince = s.tick;
    }

    public static void marker(String label) {
        Session s = session;
        if (s == null || !s.recording) return;
        s.markers.add(new ReplayFile.Marker(s.tick, label == null || label.isBlank() ? "Marker" : label));
    }

    /** Saves the kept part as a replay file (in the background). Recording stops; the capture carries on. */
    public static Path save() {
        Session s = session;
        if (s == null || !s.recording) return null;
        s.recording = false;
        if (s.pausedSince >= 0) { s.pauses.add(new int[]{s.pausedSince, s.tick}); s.pausedSince = -1; }
        ReplayFile.Meta meta = new ReplayFile.Meta();
        meta.minecraft = net.minecraft.SharedConstants.getCurrentVersion().name();
        meta.evade = EvadeClient.VERSION;
        var entry = mc.getCurrentServer();
        meta.server = entry != null ? entry.ip : "";
        meta.world = mc.isLocalServer() && mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().getWorldData().getLevelName() : "";
        // Streamer Mode: the file (and the "Replay saved" toast) is named after the server list name, not the address.
        String shownServer = net.evadeclient.module.misc.StreamerMode.hidesServerAddress() && entry != null
                ? net.evadeclient.module.misc.StreamerMode.serverName(entry, "Multiplayer") : meta.server;
        String where = !meta.server.isBlank() ? shownServer : !meta.world.isBlank() ? meta.world : "Replay";
        meta.name = where + " " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm"));
        meta.recordedAt = System.currentTimeMillis();
        meta.durationTicks = s.tick;
        meta.startTick = s.startTick;
        meta.endTick = s.tick;
        meta.markers.addAll(s.markers);
        meta.pauses.addAll(s.pauses);
        if (mc.player != null) {
            meta.playerName = mc.player.getGameProfile().name();
            meta.playerUuid = mc.player.getStringUUID();
        }
        Path target = uniqueFile(meta.name);
        long length;
        try {
            s.writer.sync();
            length = Files.size(s.writer.file());
        } catch (IOException e) {
            EvadeClient.LOG.warn("Replay: couldn't save: {}", e.toString());
            WRITING.remove(target);
            net.evadeclient.util.Notifications.push("Replay not saved", String.valueOf(e.getMessage()), false);
            return null;
        }
        // Copy what's on disk now off the game thread (a long session is gigabytes). The file only ever grows, so its
        // first `length` bytes stay what they are; end() waits for this before deleting it.
        Path capture = s.writer.file(), snapshot = capture.resolveSibling(capture.getFileName() + ".save-" + System.nanoTime());
        var copied = new java.util.concurrent.CompletableFuture<Void>();
        s.copying = java.util.concurrent.CompletableFuture.allOf(s.copying, copied);
        Thread t = new Thread(() -> {
            try {
                try {
                    copyStart(capture, snapshot, length);
                } finally {
                    copied.complete(null);
                }
                ReplayFile.save(target, meta, snapshot);
                var rm = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.misc.Replay.class);
                int pruned = rm == null ? 0 : prune(ReplayFile.dir(), rm.keepBytes(), target);
                if (pruned > 0) EvadeClient.LOG.info("Replay: Keep Up To deleted {} old replay(s)", pruned);
                mc.execute(() -> net.evadeclient.util.Notifications.push("Replay saved", target.getFileName().toString().replace("." + ReplayFile.EXT, "")
                        + " · watch it in Replays on the title screen; render it to a video to add it to Evade Clips", true));
            } catch (IOException e) {
                mc.execute(() -> net.evadeclient.util.Notifications.push("Replay not saved", String.valueOf(e.getMessage()), false));
            } finally {
                WRITING.remove(target);
                try { Files.deleteIfExists(snapshot); } catch (IOException ignored) {}
            }
        }, "Evade replay save");
        t.setDaemon(false);
        t.start();
        lastSaved = target;
        return target;
    }

    /**
     * Replay's Keep Up To (GB): while the replays in {@code dir} add up to more than {@code limit} bytes, delete the
     * oldest one that has no editor project (camera paths and edits are never thrown away) and isn't {@code keep}.
     * Returns how many were deleted. {@code limit} 0: nothing is deleted.
     */
    public static int prune(Path dir, long limit, Path keep) {
        if (limit <= 0 || !Files.isDirectory(dir)) return 0;
        java.util.List<Path> files;
        try (var st = Files.list(dir)) {
            files = new java.util.ArrayList<>(st.filter(p -> p.getFileName().toString().endsWith("." + ReplayFile.EXT)).toList());
        } catch (IOException e) {
            return 0;
        }
        long total = 0;
        java.util.Map<Path, long[]> info = new java.util.HashMap<>(); // size, modified
        for (Path p : files) {
            try {
                long size = Files.size(p);
                info.put(p, new long[]{size, Files.getLastModifiedTime(p).toMillis()});
                total += size;
            } catch (IOException ignored) {}
        }
        files.removeIf(p -> !info.containsKey(p) || p.equals(keep) || Files.exists(ReplayPlayer.projectFile(p)));
        files.sort(java.util.Comparator.comparingLong(p -> info.get(p)[1]));
        int deleted = 0;
        for (Path p : files) {
            if (total <= limit) break;
            try {
                if (Files.deleteIfExists(p)) { total -= info.get(p)[0]; deleted++; }
            } catch (IOException ignored) {}
        }
        return deleted;
    }

    /** The last replay saved this session (tests and the "open last" button). */
    public static volatile Path lastSaved;

    /** Replays being written: their names are taken although the file isn't there yet. */
    private static final java.util.Set<Path> WRITING = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Copies the first {@code length} bytes of {@code from} to the new file {@code to}. */
    static void copyStart(Path from, Path to, long length) throws IOException {
        try (var in = java.nio.channels.FileChannel.open(from, java.nio.file.StandardOpenOption.READ);
             var out = java.nio.channels.FileChannel.open(to, java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE)) {
            long at = 0;
            while (at < length) {
                long n = in.transferTo(at, length - at, out);
                if (n <= 0) throw new IOException("the recording is shorter than expected");
                at += n;
            }
        }
    }

    private static synchronized Path uniqueFile(String name) {
        String safe = name.replaceAll("[\\\\/:*?\"<>|]+", "_").trim();
        Path p = ReplayFile.dir().resolve(safe + "." + ReplayFile.EXT);
        for (int i = 2; Files.exists(p) || !WRITING.add(p); i++) p = ReplayFile.dir().resolve(safe + " (" + i + ")." + ReplayFile.EXT);
        return p;
    }

    /** The connection closed (or a new one started): save if recording, drop the capture. */
    public static synchronized void end(boolean saveIfRecording) {
        Session s = session;
        if (s == null) return;
        if (saveIfRecording && s.recording) save();
        session = null;
        try { s.writer.close(); } catch (IOException ignored) {}
        // a save may still be copying the start of the capture file: it goes once that's done
        s.copying.whenComplete((v, e) -> { try { Files.deleteIfExists(s.writer.file()); } catch (IOException ignored) {} });
    }

    /** Leftover captures from a crash. */
    public static void cleanUp() {
        try (var st = Files.list(ReplayFile.dir().resolve(".capture"))) {
            st.forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
        } catch (IOException ignored) {}
    }
}
