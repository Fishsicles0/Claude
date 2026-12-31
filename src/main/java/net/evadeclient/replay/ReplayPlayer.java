package net.evadeclient.replay;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.evadeclient.EvadeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ClientboundStoreCookiePacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ClientboundCodeOfConductPacket;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMountScreenOpenPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ClientboundTickingStatePacket;
import net.minecraft.network.protocol.game.ClientboundTickingStepPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.ServerLinks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Plays a replay back as a world you can fly through. There's no server: a stand-in connection feeds the
 * recorded packets to the game's own network handlers, tick by tick, so everything (chunks, players, mobs,
 * items, particles, sounds) behaves exactly as it did. You watch as a spectator camera; the player who recorded
 * appears as a normal player, driven by their recorded movement.
 * <p>
 * Seeking forward fast-forwards; seeking back reloads and fast-forwards from the start.
 */
public final class ReplayPlayer {
    private static final Minecraft mc = Minecraft.getInstance();
    /** The camera's entity id: never one a server hands out. */
    public static final int CAMERA_ID = -1_700_000_000;
    private static final UUID CAMERA_UUID = UUID.fromString("e0ade000-0000-4000-8000-00000000ca3e");
    private static volatile ReplayPlayer current;

    public final Path file;
    public final ReplayFile.Meta meta;
    public final ReplayProject project;
    private Connection connection;
    private EmbeddedChannel channel;
    private ReplayFile.Reader reader;
    private ReplayFile.Record next;
    /** Stream ticks applied so far (the replay's clock). */
    private int tick;
    private boolean playing;
    private double speed = 1;
    private int seekTarget = -1;
    private boolean restartPending;
    private boolean viewerTookOver;
    /** The recorded player changed dimension: the camera has nowhere to stand until they show up there. */
    private boolean recenter;
    /** Where the camera was when they respawned in the same dimension. */
    private double[] stay;
    private RegistryAccess boundTo;
    private ProtocolInfo<ClientGamePacketListener> playState;
    private RemotePlayer self;
    private final Screen exitScreen;
    /** Tick → seconds shown to the viewer (paused stretches don't count). */
    private boolean closing;
    private int applied, failures;
    public String stats() { return applied + " records applied, " + failures + " skipped"; }

    private ReplayPlayer(Path file, ReplayFile.Meta meta, Screen exitScreen) {
        this.file = file;
        this.meta = meta;
        this.exitScreen = exitScreen;
        this.project = ReplayProject.load(meta, projectFile(file));
    }

    public static ReplayPlayer current() { return current; }

    /** Camera paths and scene settings live next to the replay, so editing never rewrites the recording. */
    public static Path projectFile(Path replay) { return replay.resolveSibling(replay.getFileName() + ".project.json"); }

    public void saveProject() {
        try { java.nio.file.Files.writeString(projectFile(file), ReplayFile.GSON.toJson(project.toJson())); }
        catch (IOException e) { EvadeClient.LOG.warn("Replay: couldn't save the project: {}", e.toString()); }
    }
    public static boolean active() { return current != null; }
    public static boolean isReplayConnection(Connection c) { ReplayPlayer p = current; return p != null && p.connection == c; }

    /** Opens a replay: leaves any world, then loads the recording up to where it starts. */
    public static void open(Path file, Screen exitScreen) throws IOException {
        ReplayFile.Meta meta = ReplayFile.readMeta(file);
        if (current != null) current.close();
        if (mc.level != null) mc.disconnectWithProgressScreen();
        ReplayPlayer p = new ReplayPlayer(file, meta, exitScreen);
        current = p;
        p.connect();
        p.seekTarget = meta.startTick;
        mc.setScreen(new ReplayLoadingScreen(p));
    }

    private void connect() throws IOException {
        connection = new Connection(PacketFlow.CLIENTBOUND);
        channel = new EmbeddedChannel(connection);
        GameProfile camera = new GameProfile(CAMERA_UUID, "Camera");
        CommonListenerCookie state = new CommonListenerCookie(new LevelLoadTracker(), camera,
                mc.getTelemetryManager().createWorldSessionManager(false, null, null
                        //#if MC26
                        //$$ , java.util.UUID.randomUUID()
                        //#endif
                        ),
                ClientRegistryLayer.createRegistryAccess().compositeAccess(),
                FeatureFlags.DEFAULT_FLAGS, null, null, exitScreen, new HashMap<>(), null, Map.of(), ServerLinks.EMPTY,
                new HashMap<>(), false);
        connection.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, new ClientConfigurationPacketListenerImpl(mc, connection, state));
        if (reader != null) try { reader.close(); } catch (IOException ignored) {} // seeking back: don't keep the file open twice
        reader = new ReplayFile.Reader(file);
        next = reader.next();
        tick = 0;
        viewerTookOver = false;
        recenter = false;
        stay = null;
        self = null;
        boundTo = null;
    }

    // ------------------------------------------------------------------ clock

    /** Start of every client tick. */
    public static void clientTick() {
        ReplayPlayer p = current;
        if (p == null || p.closing) return;
        try { p.tickInternal(); } catch (Exception e) {
            EvadeClient.LOG.error("Replay playback failed", e);
            net.evadeclient.util.Notifications.push("Replay", "Playback stopped: " + e.getMessage(), false);
            p.close();
        }
    }

    private void tickInternal() throws IOException {
        if (channel != null) channel.releaseOutbound(); // what the game "sends" goes nowhere
        if (restartPending) {
            restartPending = false;
            if (mc.level != null) mc.disconnect(new ReplayLoadingScreen(this), false);
            connect();
            mc.setScreen(new ReplayLoadingScreen(this));
        }
        PacketListener listener = connection.getPacketListener();
        // before the world exists, nothing else ticks the stand-in connection
        if (!(listener instanceof ClientPacketListener) || mc.level == null) connection.tick();
        if (seekTarget >= 0) {
            fastForward();
            return;
        }
        if (mc.level == null) return;
        var tm = mc.level.tickRateManager();
        tm.setTickRate((float) (20 * speed));
        tm.setFrozen(!playing);
        if (!playing) return;
        int end = endTick();
        if (tick >= end) { playing = false; return; }
        applyThrough(tick);
        tick++;
        // skip paused stretches
        for (int[] pz : meta.pauses) if (tick >= pz[0] && tick < pz[1]) { seekTarget = pz[1]; break; }
    }

    /** Applies records up to the seek target as fast as it can (a time budget per tick keeps the window alive). */
    private void fastForward() throws IOException {
        long until = System.nanoTime() + 40_000_000L;
        while (tick < seekTarget && System.nanoTime() < until) {
            applyThrough(tick);
            tick++;
            if (next == null) break;
        }
        if (tick >= seekTarget || next == null) {
            seekTarget = -1;
            if (mc.screen instanceof ReplayLoadingScreen) mc.setScreen(null);
            // Skipping a paused stretch leaves the camera where the viewer put it.
            if (!viewerTookOver || recenter) placeCameraNearSelf();
            recenter = false;
            viewerTookOver = true;
        }
    }

    private void applyThrough(int t) throws IOException {
        while (next != null && next.tick() <= t) {
            ReplayFile.Record r = next;
            next = reader.next();
            try { apply(r); applied++; } catch (Exception e) {
                if (failures++ < 25) EvadeClient.LOG.warn("Replay: skipped a record (kind {}) at tick {}: {}", r.kind(), r.tick(), e.toString());
            }
        }
    }

    // ------------------------------------------------------------------ applying records

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void apply(ReplayFile.Record r) {
        PacketListener listener = connection.getPacketListener();
        switch (r.kind()) {
            case ReplayFile.CONFIG -> {
                if (!(listener instanceof ClientConfigurationPacketListener)) return;
                Packet<?> packet = (Packet<?>) ((ProtocolInfo) ConfigurationProtocols.CLIENTBOUND).codec().decode(new FriendlyByteBuf(Unpooled.wrappedBuffer(r.data())));
                if (skipConfig(packet)) return;
                ((Packet) packet).handle(listener);
            }
            case ReplayFile.PLAY -> {
                if (!(listener instanceof ClientPacketListener h)) return;
                Packet<?> packet = (Packet<?>) ((ProtocolInfo) playState(h)).codec().decode(Unpooled.wrappedBuffer(r.data()));
                packet = rewrite(packet);
                if (packet == null) return;
                ((Packet) packet).handle(h);
                after(packet);
            }
            case ReplayFile.SELF -> self(r.data());
            case ReplayFile.SWING -> swing(r.data());
            case ReplayFile.EQUIP -> equip(r.data());
            // voices only while actually playing: fast-forwarding through a seek would queue them all at once
            case ReplayFile.VOICE -> { if (seekTarget < 0) ReplayVoice.play(r.data()); }
            default -> {}
        }
    }

    private ProtocolInfo<ClientGamePacketListener> playState(ClientPacketListener h) {
        RegistryAccess reg = h.registryAccess();
        if (boundTo != reg || playState == null) {
            playState = GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(reg));
            boundTo = reg;
        }
        return playState;
    }

    private static boolean skipConfig(Packet<?> p) {
        return p instanceof ClientboundKeepAlivePacket || p instanceof ClientboundPingPacket || p instanceof ClientboundDisconnectPacket
                || p instanceof ClientboundResourcePackPushPacket || p instanceof ClientboundResourcePackPopPacket || p instanceof ClientboundStoreCookiePacket
                || p instanceof ClientboundCookieRequestPacket || p instanceof ClientboundTransferPacket || p instanceof ClientboundShowDialogPacket
                || p instanceof ClientboundCodeOfConductPacket;
    }

    /** Drops what only made sense for the live player (screens, inventory, teleports, death screen...), adapts the rest. */
    private Packet<?> rewrite(Packet<?> p) {
        if (skipConfig(p)) return null;
        if (p instanceof ClientboundLoginPacket j) {
            return new ClientboundLoginPacket(CAMERA_ID, j.hardcore(), j.levels(), j.maxPlayers(), j.chunkRadius(), j.simulationDistance(),
                    j.reducedDebugInfo(), false, j.doLimitedCrafting(), j.commonPlayerSpawnInfo(), false
                    //#if MC26
                    //$$ , j.enforcesSecureChat()
                    //#endif
                    );
        }
        if (p instanceof ClientboundRespawnPacket r) {
            // The game makes a new player at 0, 0: put the camera back, or by the recorded player in a new dimension.
            boolean same = mc.player != null && mc.level != null && mc.level.dimension().equals(r.commonPlayerSpawnInfo().dimension());
            stay = same && viewerTookOver ? new double[]{mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot(), mc.player.getXRot()} : null;
            if (!same) recenter = true;
            return p;
        }
        if (p instanceof ClientboundPlayerPositionPacket) return viewerTookOver ? null : p; // only to find the world at the start
        if (p instanceof ClientboundGameEventPacket g) {
            var reason = g.getEvent();
            if (reason == ClientboundGameEventPacket.CHANGE_GAME_MODE || reason == ClientboundGameEventPacket.WIN_GAME
                    || reason == ClientboundGameEventPacket.DEMO_EVENT) return null;
            return p;
        }
        if (p instanceof ClientboundSetHealthPacket || p instanceof ClientboundSetExperiencePacket || p instanceof ClientboundSetHeldSlotPacket
                || p instanceof ClientboundPlayerAbilitiesPacket || p instanceof ClientboundPlayerLookAtPacket || p instanceof ClientboundSetCameraPacket
                || p instanceof ClientboundPlayerCombatKillPacket || p instanceof ClientboundOpenScreenPacket || p instanceof ClientboundMountScreenOpenPacket
                || p instanceof ClientboundOpenBookPacket || p instanceof ClientboundOpenSignEditorPacket || p instanceof ClientboundContainerSetContentPacket
                || p instanceof ClientboundContainerSetSlotPacket || p instanceof ClientboundSetPlayerInventoryPacket || p instanceof ClientboundSetCursorItemPacket
                || p instanceof ClientboundTickingStatePacket || p instanceof ClientboundTickingStepPacket || p instanceof ClientboundContainerClosePacket
                || p instanceof ClientboundCooldownPacket || p instanceof ClientboundContainerSetDataPacket
                // a server's menu (evade:core) belongs to whoever was playing: it must not open over the replay
                || p instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket c
                        && c.payload() instanceof net.evadeclient.serverui.ServerUi.CorePayload) return null;
        return p;
    }

    /** After joining or respawning, the camera is a spectator that flies through walls. */
    private void after(Packet<?> p) {
        if (p instanceof ClientboundLoginPacket || p instanceof ClientboundRespawnPacket) {
            if (mc.gameMode != null) mc.gameMode.setLocalMode(GameType.SPECTATOR);
            if (mc.player != null) { mc.player.getAbilities().flying = true; mc.player.setShowDeathScreen(false); }
            if (stay != null && mc.player != null) {
                mc.player.snapTo(stay[0], stay[1], stay[2], (float) stay[3], (float) stay[4]);
                mc.player.xo = stay[0]; mc.player.yo = stay[1]; mc.player.zo = stay[2];
            }
            stay = null;
            self = null;
        }
    }

    // ------------------------------------------------------------------ the player who recorded

    private GameProfile selfProfile() {
        UUID id;
        try { id = UUID.fromString(meta.playerUuid); } catch (Exception e) { id = UUID.nameUUIDFromBytes(meta.playerName.getBytes()); }
        return new GameProfile(id, meta.playerName.isBlank() ? "Player" : meta.playerName);
    }

    private RemotePlayer ensureSelf(int id, double x, double y, double z, float yaw, float pitch) {
        if (mc.level == null) return null;
        if (self != null && !self.isRemoved() && self.getId() == id && self.level() == mc.level) return self;
        if (self != null && !self.isRemoved()) self.discard();
        RemotePlayer e = new RemotePlayer(mc.level, selfProfile());
        e.setId(id);
        e.snapTo(x, y, z, yaw, pitch);
        e.xo = x; e.yo = y; e.zo = z;
        mc.level.addEntity(e);
        self = e;
        return e;
    }

    public RemotePlayer self() { return self; }

    private void self(byte[] data) {
        ClientPacketListener h = mc.getConnection();
        if (h == null) return;
        var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        int id = buf.readVarInt();
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
        float yaw = buf.readFloat(), pitch = buf.readFloat(), headYaw = buf.readFloat();
        buf.readFloat(); // body yaw follows from movement
        buf.readVarInt(); // pose comes with the entity data the server sent
        int flags = buf.readVarInt();
        RemotePlayer e = ensureSelf(id, x, y, z, yaw, pitch);
        if (e == null) return;
        if (recenter && viewerTookOver && seekTarget < 0) { recenter = false; placeCameraNearSelf(); }
        e.moveOrInterpolateTo(new Vec3(x, y, z), yaw, pitch);
        e.lerpHeadTo(headYaw, 3);
        e.setShiftKeyDown((flags & 1) != 0);
        e.setSprinting((flags & 2) != 0);
        e.setOnGround((flags & 4) != 0);
    }

    private void swing(byte[] data) {
        var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        int id = buf.readVarInt();
        boolean off = buf.readBoolean();
        if (self != null && self.getId() == id) net.evadeclient.util.Swing.start(self, off ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
    }

    private void equip(byte[] data) {
        ClientPacketListener h = mc.getConnection();
        if (h == null) return;
        var buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(data), h.registryAccess());
        int id = buf.readVarInt();
        int slot = buf.readVarInt();
        ItemStack stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        if (self != null && self.getId() == id && slot >= 0 && slot < slots.length) self.setItemSlot(slots[slot], stack);
    }

    /** After loading or seeking: the camera just behind the recorded player, looking at them. */
    private void placeCameraNearSelf() {
        if (mc.player == null) return;
        if (self != null && !self.isRemoved()) {
            Vec3 look = Vec3.directionFromRotation(0, self.getYRot());
            Vec3 at = self.position().subtract(look.scale(3)).add(0, 1.4, 0);
            mc.player.snapTo(at.x, at.y, at.z, self.getYRot(), 15);
            mc.player.xo = at.x; mc.player.yo = at.y; mc.player.zo = at.z;
        }
        if (mc.gameMode != null) mc.gameMode.setLocalMode(GameType.SPECTATOR);
        mc.player.getAbilities().flying = true;
    }

    // ------------------------------------------------------------------ controls

    public int tick() { return tick; }
    public int startTick() { return meta.startTick; }
    public int endTick() { return meta.endTick > 0 ? meta.endTick : meta.durationTicks; }
    public boolean playing() { return playing; }
    public double speed() { return speed; }
    public boolean seeking() { return seekTarget >= 0 || restartPending; }
    public int seekTarget() { return seekTarget; }

    public void setPlaying(boolean play) {
        if (play && tick >= endTick()) seek(startTick());
        playing = play;
    }

    public void togglePlay() { setPlaying(!playing); }

    public void setSpeed(double s) { speed = Math.max(0.05, Math.min(16, s)); }

    /** Jumps to a stream tick: forward by fast-forwarding, back by reloading. */
    public void seek(int target) {
        target = Math.max(startTick(), Math.min(endTick(), target));
        if (target == tick) return;
        if (target < tick) restartPending = true;
        seekTarget = target;
        ReplayVoice.clear();
        viewerTookOver = false;
    }

    /** Seconds into the kept part (paused stretches don't count). */
    public double seconds(int streamTick) {
        int t = streamTick - startTick();
        for (int[] pz : meta.pauses) t -= Math.max(0, Math.min(pz[1], streamTick) - Math.max(pz[0], startTick()));
        return Math.max(0, t) / 20.0;
    }

    /** Leaves the replay (from the pause menu or when it fails). */
    public void close() {
        if (closing) return;
        closing = true;
        current = null;
        try { if (reader != null) reader.close(); } catch (IOException ignored) {}
        if (mc.level != null && mc.getConnection() != null && mc.getConnection().getConnection() == connection) {
            mc.disconnect(exitScreen != null ? exitScreen : new TitleScreen(), false);
        }
        if (channel != null) channel.close();
        ReplayOverrides.reset();
        ReplayVoice.clear();
    }

    /** The game left the world itself (pause menu "Disconnect"). */
    public static void onDisconnect(Connection c) {
        ReplayPlayer p = current;
        if (p != null && p.connection == c && !p.restartPending && !p.closing) {
            p.closing = true;
            current = null;
            try { if (p.reader != null) p.reader.close(); } catch (IOException ignored) {}
            ReplayOverrides.reset();
            ReplayVoice.clear();
        }
    }
}
