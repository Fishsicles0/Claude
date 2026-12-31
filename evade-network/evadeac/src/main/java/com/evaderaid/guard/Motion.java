package com.evaderaid.guard;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerInput;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 2.0.0: movement prediction. EvadeAC replays the game's own walking, sprinting, jumping and falling maths for every
 * movement packet and compares where the player really went with where the game could have taken them (the method
 * Grim made famous; our own code). Two checks come out of it:
 * <ul>
 *   <li><b>motion</b>: sideways movement the game can't make with any key combination (speed, strafe, bunny hop,
 *   omni-sprint, no-slow, air control).</li>
 *   <li><b>gravity</b>: up/down movement that doesn't follow the game's gravity (fly, glide, high jump, air jump,
 *   spider, fast fall, step).</li>
 * </ul>
 * The packets are queued on the network thread in the order they came and replayed on the main thread each tick,
 * where blocks can be read safely. Anything the maths can't know exactly (water, ladders, webs, slime, ice
 * edges, knockback we haven't confirmed, being pushed by others, walls, teleports, effects changing...) is not
 * judged at all; that tick is skipped, never guessed. 1.21.2+ clients tell the server which keys they hold, so
 * their prediction is exact; older clients get every key combination tried.
 */
final class Motion implements org.bukkit.event.Listener  {
    private final EvadeGuard g;
    private final Map<UUID, S> all = new ConcurrentHashMap<>();

    // --------------------------------------------------------------- the game's own sine table
    private static final float[] SIN = new float[65536];

    static {
        for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(i * Math.PI * 2.0 / 65536.0);
    }

    static float sin(double d) {
        return SIN[(int) ((long) (d * 10430.378350470453) & 65535L)];
    }

    static float cos(double d) {
        return SIN[(int) ((long) (d * 10430.378350470453 + 16384.0) & 65535L)];
    }

    // --------------------------------------------------------------- events from the network thread
    static final int FLY = 0, INPUT = 1, SPRINT_ON = 2, SPRINT_OFF = 3, SNEAK_ON = 4, SNEAK_OFF = 5, KB = 6, TP_SENT = 7,
            TP_CONFIRM = 8, ATTACK = 9, TICK_END = 10, USE = 11, RELEASE = 12, BLAST = 13, SLOT = 14, ELYTRA = 15, KB_SENT = 16;

    record Ev(int type, double x, double y, double z, float yaw, float pitch, int bits) {
    }

    /** Per player. Only the queue is touched by the network thread; everything else belongs to the main thread. */
    static final class S {
        final ConcurrentLinkedQueue<Ev> q = new ConcurrentLinkedQueue<>();
        volatile int kind = -1; // 0 = 1.21.2+, 1 = 1.18.2-1.21.1, 2 = 1.9-1.18.1, 3 = 1.8 or older
        // last two movement packets with a position
        boolean has, hasDelta;
        double x, y, z, dx, dy, dz;
        float yaw, pitch;
        boolean ground, prevGround; // client ground flag after the last move, and after the one before it
        double prevX, prevY, prevZ; // the position before the last move (where friction was read for it)
        int ticksSincePos = 0; // TICK_END count since the last position (1.21.2+)
        boolean flyNoPos; // a movement packet without a position came in between (older clients)
        long lastPosNs;
        // keys (1.21.2+), sprint and sneak state as the client said
        int waited, sneakWall; // 3.4.0
        int waterKind = 1, gripKind = 1; // 3.4.0
        boolean fits; // 3.3.0: the last judged move was exactly right
        boolean noPing; // 3.3.0: older than 1.17, ViaBackwards answers our pings itself, so an answer says nothing
        boolean proven; // 3.2.0: this client version was checked with the real game
        int keys = -1, prevKeys = -1, keysChangedAgo = 99;
        boolean sprint, sneak;
        int sprintChangedAgo = 99, sneakChangedAgo = 99;
        boolean attacked, using;
        int useAgo = 999, releaseAgo = 99, slotAgo = 99;
        final java.util.ArrayDeque<double[]> pending = new java.util.ArrayDeque<>(); // sent, not answered yet
        double[] kb; // confirmed knockback, used by the next movement
        int kbAgo = 99;
        UUID world;
        long inBlockAt;
        int skipTicks = 40; // ticks to sit out (join, teleport, explosion, effect change...)
        boolean tpPending;
        // 3.4.2: this version forgets sprint and sneak on a respawn; one was sent; can't tell if they sprint or sneak until they say so again
        boolean freshBody, newBody, sprintUnsure, sneakUnsure;
        final java.util.concurrent.ConcurrentLinkedDeque<Boolean> answers = new java.util.concurrent.ConcurrentLinkedDeque<>(); // one per teleport on its way: is it a new player's first?
        long bodyAt;
        boolean tallSneak; // 3.4.2
        // what the server knew a tick ago, to see changes
        double lastSpeedAttr = -1, lastJump = -1, lastGrav = -1;
        // buffers
        double hBuf, vBuf;
        long hAlertAt, vAlertAt;
        // stats for /guard motion and the player page
        long judged, skipped, hBad, vBad;
        double worstH, worstV;
        String lastWhy = "";
        boolean prevOk, lastWall = true, lastVert = true, lastVertSaved;
        // 3.0.0
        int wet; // 0 dry, 1 in still water, -1 can't say (flowing water, lava, bubbles), at the start of the last move
        final java.util.ArrayDeque<double[]> trail = new java.util.ArrayDeque<>(); // {ms, x, y, z}: where they were lately, for what others still see
        boolean wallHit; // the last move ran into a wall
        int push; // living things close enough to push them this tick
        boolean fullHit, slowSure;
        boolean posSeen, flySeen, nextGround;
        int kept;
        long glideEnd;
        int lastFloats;
        int glideTicks, climbBad, fakeGround;
        double eBuf;
        long tick, jumpTick = -100;
        boolean jumpHeld; // the jump key has been down since that jump
        int omniTicks, invTicks; // 2.0.0 key rules (1.21.2+)
        String skipWhy = "";
        long heldTick;
        boolean held; // 3.3.0: sneaking kept them from stepping off an edge in the last move; that speed isn't lost
        int sneakOff; // 3.3.0: ticks in a row that only fit with sneaking the other way round
        long sneakOffAt; // 3.4.1: when the first of them came
        long elytraTick = -1000; // 3.1.0
        int elytraTries;
    }

    Motion(EvadeGuard g) {
        this.g = g;
    }

    S state(UUID id) {
        return all.computeIfAbsent(id, k -> new S());
    }

    /** 3.1.0: a packet still on its way when somebody leaves makes their entry again; those are cleared now and then. */
    void prune(java.util.function.Predicate<UUID> gone) {
        all.keySet().removeIf(gone);
        sentAttrs.keySet().removeIf(gone);
    }

    /** When each chunk was last sent to a player, for the few seconds in which their game may not have it yet. */
    private final Map<UUID, Map<Long, Long>> newChunks = new ConcurrentHashMap<>();

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onChunk(io.papermc.paper.event.packet.PlayerChunkLoadEvent e) {
        long now = System.currentTimeMillis();
        Map<Long, Long> m = newChunks.computeIfAbsent(e.getPlayer().getUniqueId(), k -> new ConcurrentHashMap<>());
        if (m.size() > 1500) m.values().removeIf(t -> now - t > 10_000);
        m.put(e.getChunk().getChunkKey(), now);
    }

    private boolean chunkOnItsWay(Player p, PData d, double x, double z) {
        long key = org.bukkit.Chunk.getChunkKey((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        if (!p.isChunkSent(key)) return true;
        Map<Long, Long> m = newChunks.get(p.getUniqueId());
        Long at = m == null ? null : m.get(key);
        return at != null && System.currentTimeMillis() - at < d.pingMax + 2000;
    }

    void quit(UUID id) {
        newChunks.remove(id);
        all.remove(id);
        sentAttrs.remove(id);
    }

    /** True when movement prediction judges this player's client version. */
    boolean covers(UUID id) {
        S s = all.get(id);
        return s != null && (s.proven || g.cb("checks.motion.all-versions", false));
    }

    /** 3.4.2: the server says they sprint, but a game up to 1.15 forgot that when it changed worlds and hasn't said so again. */
    boolean sprintDoubt(UUID id) {
        S s = all.get(id);
        return enabled() && s != null && s.freshBody && (s.sprintUnsure || s.newBody || s.answers.contains(true) || !s.sprint);
    }

    S peek(UUID id) {
        return all.get(id);
    }

    /**
     * Versions whose movement was compared with the real game, on a good and a bad connection: 1.7.10 (3.4.2), 1.8.9 (3.3.0), 1.9.4, 1.10.2, 1.11,
     * 1.14.4, 1.15.2, 1.17.1 (3.4.1), 1.13.2 (3.4.2), 1.12.2, 1.16.5, 1.18.2, 1.19.4, 1.20.4, 1.20.6 (3.4.0), 1.21.1 (3.2.0) and 1.21.11. The ones
     * between them share those rules.
     */
    private static boolean provenVersion(ClientVersion cv) {
        return cv != null && cv.isNewerThanOrEquals(ClientVersion.V_1_7_10);
    }

    private static int kindOf(ClientVersion cv) {
        if (cv == null) return 3;
        if (cv.isNewerThanOrEquals(ClientVersion.V_1_21_2)) return 0;
        if (cv.isNewerThanOrEquals(ClientVersion.V_1_18_2)) return 1;
        if (cv.isNewerThanOrEquals(ClientVersion.V_1_9)) return 2;
        return 3;
    }

    /** Network thread: queue what matters, in arrival order. */
    void receive(PacketReceiveEvent e, PData d) {
        if (!enabled()) return;
        var t = e.getPacketType();
        S s = state(d.id);
        if (s.kind < 0 && e.getUser() != null) {
            var cv = e.getUser().getClientVersion();
            s.proven = provenVersion(cv);
            s.kind = kindOf(cv);
            // 3.4.0: swimming changed in 1.13, and the block whose grip counts in 1.15
            s.waterKind = cv == null || cv.isOlderThan(ClientVersion.V_1_13) ? 3 : 1;
            s.gripKind = cv == null || cv.isOlderThan(ClientVersion.V_1_13) ? 3 : cv.isOlderThan(ClientVersion.V_1_15) ? 2 : 1;
            s.noPing = cv == null || cv.isOlderThan(ClientVersion.V_1_17);
            s.tallSneak = cv == null || cv.isOlderThan(ClientVersion.V_1_14);
            s.freshBody = cv == null || cv.isOlderThan(ClientVersion.V_1_16);
        }
        if (WrapperPlayClientPlayerFlying.isFlying(t)) {
            WrapperPlayClientPlayerFlying f = new WrapperPlayClientPlayerFlying(e);
            var l = f.getLocation();
            int bits = (f.hasPositionChanged() ? 1 : 0) | (f.hasRotationChanged() ? 2 : 0) | (f.isOnGround() ? 4 : 0);
            try {
                if (f.isHorizontalCollision()) bits |= 8;
            } catch (Throwable ignored) {
                // older packetevents
            }
            s.q.add(new Ev(FLY, l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch(), bits));
        } else if (t == PacketType.Play.Client.PLAYER_INPUT) {
            WrapperPlayClientPlayerInput w = new WrapperPlayClientPlayerInput(e);
            int k = (w.isForward() ? 1 : 0) | (w.isBackward() ? 2 : 0) | (w.isLeft() ? 4 : 0) | (w.isRight() ? 8 : 0)
                    | (w.isJump() ? 16 : 0) | (w.isShift() ? 32 : 0) | (w.isSprint() ? 64 : 0);
            s.q.add(new Ev(INPUT, 0, 0, 0, 0, 0, k));
        } else if (t == PacketType.Play.Client.ENTITY_ACTION) {
            var a = new WrapperPlayClientEntityAction(e).getAction();
            int type = switch (a) {
                case START_SPRINTING -> SPRINT_ON;
                case STOP_SPRINTING -> SPRINT_OFF;
                case START_SNEAKING -> SNEAK_ON;
                case STOP_SNEAKING -> SNEAK_OFF;
                case START_FLYING_WITH_ELYTRA -> ELYTRA;
                default -> -1;
            };
            if (type >= 0) s.q.add(new Ev(type, 0, 0, 0, 0, 0, 0));
        } else if (t == PacketType.Play.Client.TELEPORT_CONFIRM) {
            s.q.add(new Ev(TP_CONFIRM, 0, 0, 0, 0, 0, 0));
        } else if (t == PacketType.Play.Client.CLIENT_TICK_END) {
            s.q.add(new Ev(TICK_END, 0, 0, 0, 0, 0, 0));
        } else if (t == PacketType.Play.Client.ATTACK) {
            s.q.add(new Ev(ATTACK, 0, 0, 0, 0, 0, full(d, new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack(e).getEntityId())));
        } else if (t == PacketType.Play.Client.INTERACT_ENTITY) {
            var w = new WrapperPlayClientInteractEntity(e);
            if (w.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK)
                s.q.add(new Ev(ATTACK, 0, 0, 0, 0, 0, full(d, w.getEntityId())));
            else s.q.add(new Ev(USE, 0, 0, 0, 0, 0, 0));
        } else if (t == PacketType.Play.Client.USE_ITEM || t == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            s.q.add(new Ev(USE, 0, 0, 0, 0, 0, t == PacketType.Play.Client.USE_ITEM ? 1 : 0));
        } else if (t == PacketType.Play.Client.PLAYER_DIGGING) {
            var a = new WrapperPlayClientPlayerDigging(e).getAction();
            if (a == com.github.retrooper.packetevents.protocol.player.DiggingAction.RELEASE_USE_ITEM
                    || a == com.github.retrooper.packetevents.protocol.player.DiggingAction.SWAP_ITEM_WITH_OFFHAND)
                s.q.add(new Ev(RELEASE, 0, 0, 0, 0, 0, 0));
        } else if (t == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            s.q.add(new Ev(SLOT, 0, 0, 0, 0, 0, 0));
        }
    }

    /** 1 when this hit is surely fully charged and lands on a player: a sprinter is always slowed to 60% by it. */
    private int full(PData d, int target) {
        return d.nativeClient && g.sight != null && g.sight.isPlayer(target) && (d.attackSpeed >= 40 || (d.mTick - d.ksResetTick - 1) * d.attackSpeed / 20.0 > 0.95) ? 1 : 0;
    }

    /** 3.4.3: after a death every game starts over with a new player; to another world the newer ones take the old one's keys along. */
    private static boolean newPlayer(PacketSendEvent e) {
        try {
            return (new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRespawn(e).getKeptData() & 2) == 0;
        } catch (Throwable t) {
            return true;
        }
    }

    /** Network thread: packets the server sends them that change how they move. */
    void send(PacketSendEvent e) {
        if (!enabled() || e.getUser() == null || e.getUser().getUUID() == null) return;
        var t = e.getPacketType();
        if (t == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK || t == PacketType.Play.Server.RESPAWN || t == PacketType.Play.Server.JOIN_GAME
                || t == PacketType.Play.Server.ENTITY_POSITION_SYNC && isSelf(e)) {
            state(e.getUser().getUUID()).q.add(new Ev(TP_SENT, 0, 0, 0, 0, 0,
                    t == PacketType.Play.Server.RESPAWN ? newPlayer(e) ? 3 : 1 : t == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK ? 2 : 0));
        } else if (t == PacketType.Play.Server.EXPLOSION || t == PacketType.Play.Server.UPDATE_ATTRIBUTES && newSpeed(e)
                || (t == PacketType.Play.Server.ENTITY_EFFECT || t == PacketType.Play.Server.REMOVE_ENTITY_EFFECT) && moves(e)
                || t == PacketType.Play.Server.PLAYER_ABILITIES || t == PacketType.Play.Server.SET_PASSENGERS
                || t == PacketType.Play.Server.ATTACH_ENTITY) {
            state(e.getUser().getUUID()).q.add(new Ev(BLAST, 0, 0, 0, 0, 0, 0));
        }
    }

    /** What the last attribute packets said about how they move, the sprint boost left out. Network thread only. */
    private final Map<UUID, Map<String, Double>> sentAttrs = new ConcurrentHashMap<>();

    /**
     * 3.0.0: the server repeats a player's own attributes on every sprint start and stop, so sitting out 20 ticks each
     * time meant fights were hardly judged. Only a real change to a movement value counts now.
     */
    private boolean newSpeed(PacketSendEvent e) {
        if (!isSelf(e)) return false;
        try {
            Map<String, Double> old = sentAttrs.computeIfAbsent(e.getUser().getUUID(), k -> new ConcurrentHashMap<>());
            boolean changed = false;
            for (var pr : new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes(e).getProperties()) {
                String k = pr.getAttribute().getName().getKey();
                if (!k.contains("speed") && !k.contains("jump") && !k.contains("gravity") && !k.contains("step") && !k.contains("efficiency") && !k.contains("scale")
                        || k.contains("attack") || k.contains("break")) continue;
                double add = 0, mb = 0, mt = 1;
                for (var m : pr.getModifiers()) {
                    if (m.getName().getKey().equals("sprinting") || m.getName().getKey().contains("662a6b8d")) continue;
                    switch (m.getOperation()) {
                        case ADDITION -> add += m.getAmount();
                        case MULTIPLY_BASE -> mb += m.getAmount();
                        case MULTIPLY_TOTAL -> mt *= 1 + m.getAmount();
                    }
                }
                double v = (pr.getValue() + add) * (1 + mb) * mt;
                Double was = old.put(k, v);
                if (was == null || Math.abs(was - v) > 1e-9) changed = true;
            }
            return changed;
        } catch (Throwable x) {
            return true;
        }
    }

    /** Effects that change movement by themselves. Speed and slowness show up as attributes; the rest don't move anyone. */
    private static boolean moves(PacketSendEvent e) {
        if (!isSelf(e)) return false;
        try {
            var type = e.getPacketType() == PacketType.Play.Server.ENTITY_EFFECT
                    ? new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEffect(e).getPotionType()
                    : new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRemoveEntityEffect(e).getPotionType();
            String k = type.getName().getKey();
            return k.contains("jump") || k.contains("levitation") || k.contains("slow_falling") || k.contains("dolphin") || k.contains("weaving") || k.contains("speed") || k.contains("slowness");
        } catch (Throwable x) {
            return true;
        }
    }

    private static boolean isSelf(PacketSendEvent e) {
        // typed wrappers only: a bare PacketWrapper would be written back empty and break the packet
        try {
            int me = e.getUser().getEntityId();
            var t = e.getPacketType();
            int id;
            if (e.getLastUsedWrapper() == null && (t == PacketType.Play.Server.UPDATE_ATTRIBUTES || t == PacketType.Play.Server.ENTITY_EFFECT
                    || t == PacketType.Play.Server.REMOVE_ENTITY_EFFECT)) {
                // 3.4.4: all three start with the entity's id. Nearly all of them are about somebody else, so the rest needn't be read.
                Object b = e.getByteBuf();
                int at = com.github.retrooper.packetevents.netty.buffer.ByteBufHelper.readerIndex(b);
                id = com.github.retrooper.packetevents.netty.buffer.ByteBufHelper.readVarInt(b);
                com.github.retrooper.packetevents.netty.buffer.ByteBufHelper.readerIndex(b, at);
                return id == me;
            }
            if (t == PacketType.Play.Server.UPDATE_ATTRIBUTES) id = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes(e).getEntityId();
            else if (t == PacketType.Play.Server.ENTITY_EFFECT) id = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEffect(e).getEntityId();
            else if (t == PacketType.Play.Server.REMOVE_ENTITY_EFFECT) id = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRemoveEntityEffect(e).getEntityId();
            else if (t == PacketType.Play.Server.ENTITY_POSITION_SYNC) id = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync(e).getId();
            else return true;
            return id == me;
        } catch (Throwable x) {
            return true; // when unsure, treat it as theirs: that only makes us skip
        }
    }

    /** Network thread: our knockback ping came back, so the very next movement uses this velocity. */
    void knockback(PData d, double[] v) {
        if (!enabled()) return;
        state(d.id).q.add(new Ev(KB, v[0], v[1], v[2], 0, 0, 0));
    }

    /** Network thread: a knockback left. The client may move with it a tick before its answer to our ping arrives. */
    void knockbackSent(PData d, double[] v) {
        if (!enabled()) return;
        state(d.id).q.add(new Ev(KB_SENT, v[0], v[1], v[2], 0, 0, 0));
    }

    boolean enabled() {
        return g.motionOn;
    }

    // --------------------------------------------------------------- main thread
    void tick(Player p, PData d) {
        S s = all.get(d.id);
        if (s == null) return;
        Ev e;
        int n = 0;
        while ((e = s.q.peek()) != null) {
            // 3.4.0: using an item, a 1.17-1.20.6 game first sends its position once more. That is no tick of its own
            if (d.itemMove && s.has && e.type() == FLY && (e.bits() & 3) == 3 && e.x() == s.x && e.y() == s.y && e.z() == s.z) {
                var it = s.q.iterator();
                it.next();
                Ev next = it.hasNext() ? it.next() : null;
                if (next == null && s.waited++ < 3) break; // what follows it will tell
                if (next != null && next.type() == USE && next.bits() == 1) {
                    s.waited = 0;
                    s.q.poll();
                    continue;
                }
            }
            s.waited = 0;
            s.q.poll();
            if (++n > 400) { // way behind (a frozen server); start over
                s.q.clear();
                reset(s, 20, "catching up");
                break;
            }
            try {
                handle(p, d, s, e);
            } catch (Throwable t) {
                reset(s, 20, "error");
                if (g.cb("checks.motion.debug", false)) g.getLogger().warning("motion: " + t);
            }
        }
    }

    private static void reset(S s, int skip, String why) {
        s.hasDelta = false;
        s.skipTicks = Math.max(s.skipTicks, skip);
        s.skipWhy = why;
    }

    private void handle(Player p, PData d, S s, Ev e) {
        // 3.4.1: moved to another world: what still arrives was walked in the old one, and its blocks can't be looked up any more
        UUID world = p.getWorld().getUID();
        if (!world.equals(s.world)) {
            if (s.world != null) {
                s.tpPending = true; // until they confirm the teleport over there
                s.has = false;
                reset(s, 3, "another world");
            }
            s.world = world;
        }
        switch (e.type()) {
            case INPUT -> {
                if (((e.bits() ^ s.keys) & 32) != 0 && settled(s, d)) s.sneakUnsure = false;
                if (e.bits() != s.keys) {
                    s.prevKeys = s.keys;
                    s.keys = e.bits();
                    s.keysChangedAgo = 0;
                }
                if ((e.bits() & 16) == 0) s.jumpHeld = false;
            }
            case SPRINT_ON, SPRINT_OFF -> {
                boolean on = e.type() == SPRINT_ON;
                // a start we already knew about proves nothing: the server told the new player that they sprint, and the game then does so
                // without the speed bonus. Only a real change puts it right.
                if (on != s.sprint) {
                    s.sprintChangedAgo = 0;
                    if (System.currentTimeMillis() - s.bodyAt > d.pingMax + 500) s.sprintUnsure = false; // the server's word may still be on its way
                    else s.sprintUnsure = true;
                }
                s.sprint = on;
            }
            case SNEAK_ON, SNEAK_OFF -> {
                boolean on = e.type() == SNEAK_ON;
                if (on != s.sneak) s.sneakChangedAgo = 0;
                if (settled(s, d)) s.sneakUnsure = false;
                s.sneak = on;
            }
            case KB_SENT -> {
                s.pending.addLast(new double[]{e.x(), e.y(), e.z(), System.currentTimeMillis(), 0, 0}); // 5th: 1 = answered, 6th: moves since that fit without it, -1 = can't tell
                if (s.pending.size() > 10) s.pending.pollFirst();
            }
            case KB -> {
                if (s.noPing) { // maybe ViaBackwards answered, not the game: it stays possible until it is seen or too old
                    for (double[] v : s.pending)
                        if (v[4] == 0) {
                            v[4] = 1;
                            if (v[0] == e.x() && v[1] == e.y() && v[2] == e.z()) break;
                        }
                    return;
                }
                while (!s.pending.isEmpty()) { // everything up to this one is done
                    double[] v = s.pending.pollFirst();
                    if (v[0] == e.x() && v[1] == e.y() && v[2] == e.z()) break;
                }
                s.kb = new double[]{e.x(), e.y(), e.z()};
                s.kbAgo = 0;
            }
            case TP_SENT -> {
                s.tpPending = true;
                if (e.bits() == 3 || e.bits() == 1 && s.freshBody) s.newBody = true;
                if (e.bits() == 2) {
                    s.answers.addLast(s.newBody); // the answer to this one is the new player's first word
                    s.newBody = false;
                    if (s.answers.size() > 20) s.answers.pollFirst();
                }
                reset(s, 2, "teleport");
            }
            case TP_CONFIRM -> {
                s.tpPending = false;
                s.has = false;
                if (!s.answers.isEmpty() && s.answers.pollFirst()) {
                    // 3.4.2: up to 1.15 a respawn or another world makes a new player who neither sprints nor sneaks, and the game never
                    // says so (ViaVersion keeps the old keys too). Until they press or let go of one, both ways are possible.
                    // 3.4.3: newer games do the same after a death. There it is sure: no key is down until they say so.
                    if (!s.freshBody) {
                        if (s.keys >= 0) {
                            s.prevKeys = s.keys;
                            s.keys = 0;
                            s.keysChangedAgo = 0;
                        }
                        s.sprint = s.sneak = s.jumpHeld = false;
                        s.sprintChangedAgo = s.sneakChangedAgo = 0;
                        reset(s, 3, "respawn");
                        return;
                    }
                    s.sprintUnsure = s.sprint;
                    s.sneakUnsure = s.sneak || s.keys >= 0 && (s.keys & 32) != 0;
                    s.bodyAt = System.currentTimeMillis();
                }
                reset(s, 3, "teleport");
            }
            case ATTACK -> {
                s.attacked = true;
                s.fullHit |= e.bits() == 1;
            }
            case USE -> s.useAgo = 0;
            case RELEASE, SLOT -> {
                s.releaseAgo = 0;
                if (e.type() == SLOT) s.slotAgo = 0;
            }
            case BLAST -> reset(s, 20, "knockback/effect from the server");
            case ELYTRA -> {
                // 3.1.0: only a start the server believes (or a few that just missed) pauses the prediction; a hack client
                // could send it every tick without wearing an elytra and never be judged
                if (p.isGliding() || s.tick - s.elytraTick > 200) s.elytraTries = 0;
                s.elytraTick = s.tick;
                if (p.isGliding() || hasGlider(p) && ++s.elytraTries <= 5) reset(s, 40, "elytra");
            }
            case TICK_END -> {
                if (s.kind == 0 && !s.posSeen) still(p, s);
                s.posSeen = s.flySeen = false;
                s.ticksSincePos++;
                s.tick++;
            }
            case FLY -> fly(p, d, s, e);
            default -> {
            }
        }
    }

    private static boolean hasGlider(Player p) {
        for (var i : p.getInventory().getArmorContents())
            if (i != null && (i.getType() == Material.ELYTRA || i.hasItemMeta() && i.getItemMeta().isGlider())) return true;
        return false;
    }

    /** For 1.8 ViaVersion answers a teleport itself, so what the old player still sent arrives for one more ping. */
    private static boolean settled(S s, PData d) {
        return s.kind != 3 || System.currentTimeMillis() - s.bodyAt > d.pingMax + 200;
    }

    private static void age(S s) {
        s.keysChangedAgo++;
        s.sprintChangedAgo++;
        s.sneakChangedAgo++;
        s.useAgo++;
        s.releaseAgo++;
        s.slotAgo++;
        s.kbAgo++;
    }

    /** 3.0.0: a 1.21.2+ tick without a position is a tick without a move, so the first step (or blink) after standing still is judged too. */
    private static void still(Player p, S s) {
        if (!s.flySeen) age(s);
        s.attacked = s.fullHit = false;
        if (!s.has || s.tpPending) return;
        if (p.isInsideVehicle()) {
            s.prevOk = s.hasDelta = false;
            return;
        }
        s.prevX = s.x;
        s.prevY = s.y;
        s.prevZ = s.z;
        s.dx = s.dy = s.dz = 0;
        s.hasDelta = true;
        s.prevGround = s.ground;
        if (s.flySeen) s.ground = s.nextGround;
        s.lastWall = s.lastVert = true;
        s.ticksSincePos = 0;
        if (s.skipTicks > 0) s.skipTicks--;
    }

    private void fly(Player p, PData d, S s, Ev e) {
        boolean hasPos = (e.bits() & 1) != 0, ground = (e.bits() & 4) != 0, hColl = (e.bits() & 8) != 0;
        float yaw = (e.bits() & 2) != 0 ? e.yaw() : s.yaw, pitch = (e.bits() & 2) != 0 ? e.pitch() : s.pitch;
        // age the per-tick timers (one movement packet = one client tick for 1.8 / moving clients)
        age(s);
        s.flySeen = true;
        boolean attacked = s.attacked;
        s.attacked = false;
        s.slowSure = s.fullHit;
        s.fullHit = false;
        double[] kb = s.kbAgo == 1 ? s.kb : null;
        if (s.noPing) while (!s.pending.isEmpty() && System.currentTimeMillis() - s.pending.peekFirst()[3] > 700 + 2L * d.pingMax) unseen(p, d, s.pending.pollFirst());
        if (!hasPos) {
            if (s.kind == 0) { // 1.21.2+: no position means they didn't move, the tick's end fills that in
                s.yaw = yaw;
                s.pitch = pitch;
                s.nextGround = ground;
                return;
            }
            // no position: this tick's movement is unknown (a standing-still tick, or older clients under 0.03)
            s.flyNoPos = true;
            s.yaw = yaw;
            s.pitch = pitch;
            s.prevGround = s.ground;
            s.ground = ground;
            s.hasDelta = false;
            if (s.noPing) without(p, s, s.kind == 3 && s.has && !s.tpPending && s.skipTicks <= 0); // 1.8 leaves out only moves under 0.03
            return;
        }
        s.posSeen = true;
        long ns = System.nanoTime();
        long gapMs = s.lastPosNs == 0 ? 999 : (ns - s.lastPosNs) / 1_000_000L;
        s.lastPosNs = ns;
        boolean chain = s.has && !s.flyNoPos && !s.tpPending;
        if (s.kind == 0) chain &= s.ticksSincePos == 1;
        s.ticksSincePos = 0;
        s.flyNoPos = false;
        double ndx = e.x() - s.x, ndy = e.y() - s.y, ndz = e.z() - s.z;
        if (chain && s.kind == 2) {
            // 1.9-1.18.1 skip sending moves under 0.03 blocks, so a skipped tick can hide; only judge steady motion
            double l1 = Math.sqrt(ndx * ndx + ndy * ndy + ndz * ndz), l0 = Math.sqrt(s.dx * s.dx + s.dy * s.dy + s.dz * s.dz);
            chain = l1 > 0.06 && l0 > 0.06 && gapMs < 80;
        }
        if (chain && s.hasDelta && kb == null) elytra(p, d, s, ndx, ndy, ndz, yaw, pitch);
        else s.glideTicks = 0;
        if (chain) jumpDelay(p, d, s, ndy, ground);
        if (chain && ground && ndy < -0.1 && s.skipTicks <= 0 && !p.isInsideVehicle() && !g.skip(p, d, "groundspoof")
                && !collides(p.getWorld(), Checks.boxAt(new Location(p.getWorld(), e.x(), e.y(), e.z()), p).shift(0, -0.1, 0).expand(0.05, 0, 0.05))) {
            // 3.0.0: falling and "standing" at once, with nothing under the feet
            if (++s.fakeGround >= g.ci("checks.groundspoof.falling-ticks", 4)) {
                s.fakeGround = 0;
                g.alerts.flag(d, "groundspoof", "said it was standing on the ground for " + g.ci("checks.groundspoof.falling-ticks", 4) + " ticks while falling through open air (no fall damage hack)", 1);
            }
        } else if (ndy < -0.1 || ground) s.fakeGround = 0;
        if (chain && s.hasDelta && kb == null && s.pending.isEmpty() && s.kbAgo > 3) climb(p, d, s, ndy);
        int wet = s.has ? water(p.getWorld(), s.x, s.y, s.z, p.getHeight(), s.waterKind) : -1;
        String why = s.has ? unsure(p, d, s, ndx, ndy, ndz, wet) : "start";
        boolean normal = why == null;
        // 1.21+ clients were proven exact with the real game (1.21.1 since 3.2.0); older clients through
        // ViaVersion/ViaRewind (1.8 Lunar etc.) haven't been, so they're only judged when the owner opts in
        boolean versionOk = s.proven || g.cb("checks.motion.all-versions", false);
        if (!versionOk && normal) why = "client version not covered";
        if (chain && s.hasDelta && s.skipTicks <= 0 && s.prevOk && normal && versionOk) {
            if (wet == 0 && s.wet == 0) judge(p, d, s, ndx, ndy, ndz, yaw, ground, hColl, attacked, kb);
            else judgeWater(p, d, s, ndx, ndy, ndz, yaw, pitch, hColl, attacked, kb, wet == 1);
        }
        else {
            s.skipped++;
            s.lastWall = s.lastVert = true;
            if (why != null) s.skipWhy = why;
        }
        if (s.noPing) without(p, s, s.fits);
        s.fits = false;
        s.prevOk = normal && chain;
        s.wet = wet;
        if (s.skipTicks > 0) s.skipTicks--;
        // move the window on
        s.wallHit = hColl;
        s.prevX = s.x;
        s.prevY = s.y;
        s.prevZ = s.z;
        s.hasDelta = chain;
        s.dx = ndx;
        s.dy = ndy;
        s.dz = ndz;
        s.x = e.x();
        s.y = e.y();
        s.z = e.z();
        trail(s);
        s.yaw = yaw;
        s.pitch = pitch;
        s.prevGround = s.ground;
        s.ground = ground;
        s.has = true;
        if (kb != null) s.kb = null;
        keyRules(p, d, s, ndx, ndz);
    }

    /**
     * 2.0.0: 1.21.2+ clients tell the server which movement keys are held. Two things the real game can't do:
     * keep sprinting after letting go of forward (omni sprint), and hold movement keys while a chest or other
     * container is open (the game lets go of every key when a screen opens; inventory walk mods don't).
     */
    private void keyRules(Player p, PData d, S s, double dx, double dz) {
        if (s.kind != 0 || s.keys < 0 || d.bedrock) return;
        boolean moving = Math.hypot(dx, dz) > 0.05;
        boolean fwd = (s.keys & 1) != 0;
        boolean plain = !p.isSwimming() && !p.isInsideVehicle() && !p.isFlying() && !p.isGliding() && !p.isRiptiding()
                && s.skipTicks <= 0 && !p.isInWater() && !p.isInLava();
        if (s.sprint && !fwd && moving && plain && s.keysChangedAgo > 3 && s.sprintChangedAgo > 3) {
            if (++s.omniTicks == 8 && !g.skip(p, d, "omnisprint"))
                g.alerts.flag(d, "omnisprint", "kept sprinting for 8 ticks without holding forward (their client sends its keys; the game stops a sprint at once)", 1);
        } else s.omniTicks = 0;
        int moveKeys = s.keys & 15;
        long open = d.containerOpenAt;
        long now = System.currentTimeMillis();
        if (open > 0 && moveKeys != 0 && now - open > 300 + 2L * Math.max(d.ping, 0) && s.keysChangedAgo > 0 && plain) {
            if (++s.invTicks == 10 && !g.skip(p, d, "inventorymove"))
                g.alerts.flag(d, "inventorymove", "held movement keys for 10 ticks with a container open (their client sends its keys; the game lets go of every key when a screen opens)", 1);
        } else s.invTicks = 0;
    }

    /** 3.0.0 ladders and vines: whatever the keys, the next tick rises at most 0.1176, or what is left of a jump. */
    private void climb(Player p, PData d, S s, double dy) {
        if (s.skipTicks > 0 || dy <= 0.12 || s.kind > 1 || p.isInsideVehicle() || p.isFlying() || p.isGliding() || g.skip(p, d, "fastladder")) return;
        World w = p.getWorld();
        Block feet = w.getBlockAt((int) Math.floor(s.x), (int) Math.floor(s.y), (int) Math.floor(s.z));
        if (!Tag.CLIMBABLE.isTagged(feet.getType()) || p.isInWater() || p.isInLava()) return;
        if (p.hasPotionEffect(PotionEffectType.LEVITATION)) return;
        double most = Math.max((0.2 - 0.08) * 0.98, (s.dy - attr(p, Attribute.GRAVITY, 0.08)) * 0.98);
        if (s.ground || s.prevGround) {
            PotionEffect jb = p.getPotionEffect(PotionEffectType.JUMP_BOOST);
            most = Math.max(most, Math.max(attr(p, Attribute.STEP_HEIGHT, 0.6), attr(p, Attribute.JUMP_STRENGTH, 0.42) + (jb == null ? 0 : 0.1 * (jb.getAmplifier() + 1))));
        }
        if (dy <= most + 0.004) return;
        s.climbBad += 1;
        if (s.climbBad < 6) return;
        s.climbBad = 0;
        g.alerts.flag(d, "fastladder", String.format(Locale.ROOT, "climbed %.2f blocks a tick where a ladder or vine gives %.2f", dy, most), 1);
    }

    /**
     * 3.0.0 no jump delay: with the jump key held, the game waits 10 ticks between jumps (LivingEntity.jumpingCooldown).
     * Two full jumps closer together with the key down the whole time can't happen. Letting go resets the wait.
     */
    private void jumpDelay(Player p, PData d, S s, double dy, boolean groundNow) {
        if (s.kind != 0 || s.keys < 0 || !s.ground || (s.keys & 16) == 0) return;
        // leaving the ground upwards is a jump, also when a low ceiling cuts it short (that's where skipping the wait pays off)
        if (groundNow || dy < 0.05 || p.isInWater() || s.kbAgo < 3 || !s.pending.isEmpty()) return;
        long since = s.tick - s.jumpTick;
        boolean held = s.jumpHeld;
        s.jumpTick = s.tick;
        s.jumpHeld = true;
        if (!held || since < 1 || since > 8 || s.skipTicks > 0 || g.skip(p, d, "nojumpdelay")) return;
        if (d.buffer("nojumpdelay", System.currentTimeMillis()) >= g.ci("checks.nojumpdelay.buffer", 3)) {
            d.resetBuffer("nojumpdelay");
            g.alerts.flag(d, "nojumpdelay", "jumped again after " + since + " ticks with the jump key held (the game waits 10)", 1);
        }
    }

    /**
     * 3.0.0 elytra flight: the game's gliding maths for this tick's look, started from the last move. Gliding has no
     * keys, so without a rocket every tick is known exactly. Walls, water, rockets and knockback are not judged.
     */
    private void elytra(Player p, PData d, S s, double dx, double dy, double dz, float yaw, float pitch) {
        if (!p.isGliding() || s.kind > 1 || s.skipTicks > 0 || s.kbAgo < 5 || p.isInWater() || p.isInLava() || p.isInsideVehicle()) {
            s.glideTicks = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (++s.glideTicks < 8 || now - d.rocketAt < 4000 + 2L * d.pingMax || now - d.riptideAt < 3000
                || p.hasPotionEffect(PotionEffectType.LEVITATION) || g.skip(p, d, "elytra")) return;
        World w = p.getWorld();
        BoundingBox b = Checks.boxAt(new Location(w, s.x, s.y, s.z), p);
        if (collides(w, b.clone().union(b.clone().shift(dx, dy, dz)).expand(0.4))) return;
        double grav = attr(p, Attribute.GRAVITY, 0.08);
        if (p.hasPotionEffect(PotionEffectType.SLOW_FALLING) && s.dy <= 0) grav = Math.min(grav, 0.01);
        double[] v = glide(s.dx, s.dy, s.dz, yaw, pitch, grav);
        double err = Math.sqrt((dx - v[0]) * (dx - v[0]) + (dy - v[1]) * (dy - v[1]) + (dz - v[2]) * (dz - v[2]));
        if (g.cb("checks.motion.debug", false)) g.getLogger().info(String.format(Locale.ROOT, "[elytra] %s err %.5f obs %.4f %.4f %.4f pred %.4f %.4f %.4f", d.name, err, dx, dy, dz, v[0], v[1], v[2]));
        double tol = g.cd("checks.elytra.tolerance", 0.01);
        if (err <= tol) {
            s.eBuf = Math.max(0, s.eBuf - 0.1);
            return;
        }
        s.eBuf += Math.min(err / tol, 4);
        if (s.eBuf < g.cd("checks.elytra.buffer", 20)) return;
        s.eBuf /= 2;
        g.alerts.flag(d, "elytra", String.format(Locale.ROOT, "glided at %.1f blocks/s, %+.2f up/down, where the game's flight gives %.1f and %+.2f (no rocket in use)",
                Math.hypot(dx, dz) * 20, dy, Math.hypot(v[0], v[2]) * 20, v[1]), 1);
    }

    /**
     * 3.0.0: does this spot touch water, the way the client decides it at the start of a tick? 0 = dry, 1 = still water,
     * -1 = something that also pushes (flowing water, lava, bubble columns), which isn't judged.
     */
    private static int water(World w, double x, double y, double z, double height, int kind) {
        boolean old = kind >= 2; // before 1.13 the feet had to be 0.4 deep, and any water block counted as full
        double minY = y + (old ? 0.401 : 0.001);
        int x0 = (int) Math.floor(x - 0.299), x1 = (int) Math.floor(x + 0.299), z0 = (int) Math.floor(z - 0.299), z1 = (int) Math.floor(z + 0.299);
        int y0 = (int) Math.floor(minY), y1 = (int) Math.floor(y + height - (old ? 0.401 : 0.001));
        if (old && Math.abs(minY - Math.round(minY)) < 1e-4) return -1;
        boolean wet = false;
        for (int bx = x0; bx <= x1; bx++) for (int bz = z0; bz <= z1; bz++) {
            if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return -1;
            for (int by = y0; by <= y1; by++) {
                int l = level(w.getBlockAt(bx, by, bz));
                if (l == NONE) continue;
                if (l != 0) return -1;
                double top = by + (old || level(w.getBlockAt(bx, by + 1, bz)) != NONE ? 1.0 : 8 / 9.0);
                if (Math.abs(top - minY) < 1e-4) return -1;
                if (top >= minY) wet = true;
            }
        }
        if (!wet) return 0;
        // a still block next to flowing water or a waterfall is pushed too
        for (int bx = x0 - 1; bx <= x1 + 1; bx++) for (int bz = z0 - 1; bz <= z1 + 1; bz++) {
            if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return -1;
            for (int by = y0 - 1; by <= y1; by++) {
                int l = level(w.getBlockAt(bx, by, bz));
                if (l != NONE && l != 0) return -1;
            }
        }
        return 1;
    }

    private static final int NONE = 99;

    /** Water level of a block: 0 = a full still block, 1+ = flowing, -1 = lava or bubbles, NONE = no fluid. */
    private static int level(Block b) {
        Material m = b.getType();
        if (m.isAir()) return NONE;
        if (m == Material.LAVA || m == Material.BUBBLE_COLUMN) return -1;
        if (m == Material.WATER) return b.getBlockData() instanceof org.bukkit.block.data.Levelled l ? l.getLevel() : -1;
        if (m == Material.KELP || m == Material.KELP_PLANT || m == Material.SEAGRASS || m == Material.TALL_SEAGRASS) return 0;
        return b.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged() ? 0 : NONE;
    }

    /**
     * 3.0.0 water: the game's swimming maths (water drag, sinking, swim up, look-steered swimming, depth strider) for a
     * tick that starts in still water, or that just left it. Catches water speed, jesus and water fly the way land moves are.
     */
    private void judgeWater(Player p, PData d, S s, double odx, double ody, double odz, float yaw, float pitch, boolean hColl,
                            boolean attacked, double[] kb, boolean inNow) {
        World w = p.getWorld();
        s.lastWall = s.lastVert = true;
        double eff = attr(p, Attribute.WATER_MOVEMENT_EFFICIENCY, 0), base = speedNoSprint(p), grav = attr(p, Attribute.GRAVITY, 0.08);
        if (p.hasPotionEffect(PotionEffectType.SLOW_FALLING) && s.dy <= 0) grav = Math.min(grav, 0.01);
        if (p.hasPotionEffect(PotionEffectType.LEVITATION)) return;
        boolean sprintSure = !s.sprintUnsure && settled(s, d) && s.sprintChangedAgo > 3 + d.pingMax / 50 && !attacked && !p.isSwimming();
        boolean[] sprints = sprintSure ? new boolean[]{s.sprint} : new boolean[]{true, false};
        List<double[]> carry = new ArrayList<>();
        if (s.wet == 1) for (boolean sp : sprints) {
            double h = eff * (s.prevGround ? 1 : 0.5), f = sp && s.waterKind < 2 ? 0.9F : 0.8F; // swimming fast came with 1.13
            f += (0.54600006F - f) * h;
            double vy = s.dy * 0.8F;
            boolean sink = !sp || s.waterKind >= 2;
            carry.add(new double[]{s.dx * f, sink ? vy - (s.waterKind >= 2 ? 0.02 : grav / 16) : vy, s.dz * f});
            if (!sp && Math.abs(vy - grav / 16) < 0.003) carry.add(new double[]{s.dx * f, -0.003, s.dz * f});
            if (s.wallHit) carry.add(new double[]{s.dx * f, 0.3F, s.dz * f}); // climbing out at an edge
            if (s.ground) carry.add(new double[]{s.dx * f, sink ? s.waterKind >= 2 ? -0.02 : -grav / 16 : 0, s.dz * f}); // on the bottom
        } else {
            double fr = s.prevGround ? friction(w, s.prevX, s.prevY, s.prevZ, s.gripKind) : 1.0;
            if (Double.isNaN(fr)) return;
            carry.add(new double[]{s.dx * fr * 0.91F, (s.dy - grav) * 0.9800000190734863, s.dz * fr * 0.91F});
            if (s.ground) carry.add(new double[]{s.dx * fr * 0.91F, -grav * 0.9800000190734863, s.dz * fr * 0.91F});
        }
        for (double[] k : kbs(s, kb)) if (k != null) carry.add(k);
        double fr1 = s.ground ? friction(w, s.x, s.y, s.z, s.gripKind) : 1.0;
        if (Double.isNaN(fr1)) return;
        boolean known = s.kind == 0 && s.keys >= 0;
        List<int[]> inputs = new ArrayList<>();
        if (known) {
            addKeys(inputs, s.keys);
            if (s.keysChangedAgo <= 2 && s.prevKeys >= 0) addKeys(inputs, s.prevKeys);
        } else for (int f = -1; f <= 1; f++) for (int st = -1; st <= 1; st++) for (int j = 0; j < 2; j++) inputs.add(new int[]{st, f, j});
        boolean shift = !known || (s.keys & 32) != 0 || s.keysChangedAgo <= 2;
        double cut = s.kind == 3 ? 0.005 : 0.003; // slower than this counts as standing still
        double sneakSpeed = attr(p, Attribute.SNEAKING_SPEED, 0.3), look = -sin(pitch * ((float) Math.PI / 180F));
        double bestH = 9, bestV = 9, bx = 0, by = 0, bz = 0, maxX = 0, maxZ = 0;
        for (double[] c : carry) for (double a : attacked ? new double[]{1, 0.6} : new double[]{1}) for (boolean sp : sprints) {
            double h = eff * (s.ground ? 1 : 0.5), cx = c[0] * a, cz = c[2] * a;
            float speed = inNow ? (float) (0.02 + (base * (sp ? 1.3 : 1) - 0.02) * h)
                    : s.ground ? (float) (base * (sp ? 1.3 : 1.0)) * (0.21600002F / (float) (fr1 * fr1 * fr1)) : sp ? 0.025999999F : 0.02F;
            for (int[] in : inputs) {
                for (int sn = 0; sn < 2; sn++) for (int use = 0; use < (usable(s) ? 2 : 1); use++) {
                    double[] acc = accel(in[0], in[1], speed, yaw, use == 1, sn == 1, sneakSpeed, s.kind);
                    for (int z = 0; z < (s.kind == 3 || cx * cx + cz * cz < 1e-4 ? 3 : 1); z++) {
                        double vx = z == 1 || z == 2 && Math.abs(cx) < cut ? 0 : cx, vz = z == 1 || z == 2 && Math.abs(cz) < cut ? 0 : cz;
                        if (z == 1 && cx * cx + cz * cz >= 9.0E-6) continue;
                        double px = vx + acc[0], pz = vz + acc[1], eh = Math.hypot(odx - px, odz - pz);
                        if (eh < bestH) { bestH = eh; bx = px; bz = pz; }
                        maxX = Math.max(maxX, Math.abs(px));
                        maxZ = Math.max(maxZ, Math.abs(pz));
                    }
                }
                double vy = Math.abs(c[1]) < cut ? 0 : c[1];
                double[] ys = !inNow ? new double[]{vy} : shift && in[2] == 1 ? new double[]{vy, vy + 0.04F, vy - 0.04F} : in[2] == 1 ? new double[]{vy + 0.04F}
                        : shift ? new double[]{vy, vy - 0.04F} : new double[]{vy};
                for (double y : ys) for (int swim = 0; swim < (inNow && (p.isSwimming() || sp) ? 2 : 1); swim++) {
                    double py = swim == 1 ? y + (look - y) * (look < -0.2 ? 0.085 : 0.06) : y;
                    if (Math.abs(ody - py) < bestV) { bestV = Math.abs(ody - py); by = py; }
                }
                if (in[2] == 1 && s.ground && Math.abs(ody - 0.42F) < bestV) { bestV = Math.abs(ody - 0.42F); by = 0.42F; }
            }
        }
        BoundingBox box = Checks.boxAt(new Location(w, s.x, s.y, s.z), p);
        boolean wall = hColl || collides(w, box.clone().union(box.clone().shift(odx, 0, odz)).expand(0.06, -0.02, 0.06))
                || collides(w, box.clone().shift(bx, 0.03, bz).expand(0.03, -0.02, 0.03));
        boolean vert = collides(w, box.clone().union(box.clone().shift(0, ody, 0)).union(box.clone().shift(0, by, 0)).expand(-1.0E-5, 0.03, -1.0E-5));
        s.lastWall = wall;
        s.lastVert = vert;
        double hErr = Math.max(0, bestH - g.cd("checks.motion.push-slack", 0.12) * s.push), vErr = vert || wall ? 0 : bestV;
        if (wall) {
            double over = Math.max(0, Math.abs(odx) - maxX) + Math.max(0, Math.abs(odz) - maxZ);
            hErr = over > H_TOL + 0.12 * s.push ? over : 0;
        }
        s.judged++;
        if (!g.skip(p, d, "motion")) score(p, d, s, true, hErr, odx, odz, bx, bz, known);
        if (!g.skip(p, d, "gravity")) score(p, d, s, false, vErr, ody, 0, by, 0, known);
        if (g.cb("checks.motion.debug", false) && (hErr > H_TOL || vErr > V_TOL))
            g.getLogger().info(String.format(Locale.ROOT, "[water] %s h %.5f v %.5f | obs %.4f %.4f %.4f pred %.4f %.4f %.4f | last %.4f %.4f %.4f | at %.2f %.3f %.2f | wet %d>%b g %b>%b keys %d/%d spr %b(%d) swim %b pitch %.1f",
                    d.name, hErr, vErr, odx, ody, odz, bx, by, bz, s.dx, s.dy, s.dz, s.x, s.y, s.z, s.wet, inNow, s.prevGround, s.ground, s.keys, s.prevKeys, s.sprint, s.sprintChangedAgo, p.isSwimming(), pitch));
    }

    /** One tick of vanilla elytra gliding. */
    static double[] glide(double vx, double vy, double vz, float yaw, float pitch, double grav) {
        float f = pitch * ((float) Math.PI / 180F), y = -yaw * ((float) Math.PI / 180F);
        float cp = cos(f), sp = sin(f);
        double lx = sin(y) * cp, lz = cos(y) * cp;
        double hl = Math.sqrt(lx * lx + lz * lz), speed = Math.hypot(vx, vz), c = Math.cos(f);
        c *= c;
        vy += grav * (-1.0 + c * 0.75);
        if (vy < 0 && hl > 0) {
            double i = vy * -0.1 * c;
            vx += lx * i / hl;
            vy += i;
            vz += lz * i / hl;
        }
        if (f < 0 && hl > 0) {
            double i = speed * -sp * 0.04;
            vx -= lx * i / hl;
            vy += i * 3.2;
            vz -= lz * i / hl;
        }
        if (hl > 0) {
            vx += (lx / hl * speed - vx) * 0.1;
            vz += (lz / hl * speed - vz) * 0.1;
        }
        return new double[]{vx * 0.99F, vy * 0.98F, vz * 0.99F};
    }

    // --------------------------------------------------------------- judging one tick
    private static final double H_TOL = 0.003, V_TOL = 0.002;

    private void judge(Player p, PData d, S s, double odx, double ody, double odz, float yaw, boolean ground, boolean hColl,
                       boolean attacked, double[] kb) {
        World w = p.getWorld();
        if (s.tick - s.heldTick > 1) s.held = false;
        s.heldTick = s.tick;
        s.lastWall = s.lastVert = true; // until this tick's collisions are known
        boolean legacy = s.kind == 3;
        // velocity carried in from the last tick: the last move, times friction (read under the spot it started from,
        // with the ground flag it started with), gravity, and the soul sand / honey slowdown of where it ended
        double fr0 = s.prevGround ? friction(w, s.prevX, s.prevY, s.prevZ, s.gripKind) : 1.0;
        if (Double.isNaN(fr0)) { s.skipped++; s.skipWhy = "mixed blocks under foot"; return; }
        double sf = speedFactor(w, s.x, s.y, s.z);
        if (Double.isNaN(sf)) { s.skipped++; s.skipWhy = "slow block"; return; }
        double gH = fr0 * 0.91F;
        double grav = attr(p, Attribute.GRAVITY, 0.08);
        boolean slowFall = p.hasPotionEffect(PotionEffectType.SLOW_FALLING);
        double vy0 = s.dy;
        double gUse = slowFall && vy0 <= 0 ? Math.min(grav, 0.01) : grav;
        double[] cvxs = s.lastWall ? new double[]{s.dx * sf * gH, 0} : new double[]{s.dx * sf * gH};
        double[] cvzs = s.lastWall ? new double[]{s.dz * sf * gH, 0} : new double[]{s.dz * sf * gH};
        double[] cvys = s.lastVert ? new double[]{(vy0 - gUse) * 0.9800000190734863, (0 - grav) * 0.9800000190734863} : new double[]{(vy0 - gUse) * 0.9800000190734863};
        PotionEffect lev = p.getPotionEffect(PotionEffectType.LEVITATION);
        if (lev != null) { // 3.0.0: levitation pulls towards a steady climb instead of gravity
            double up = 0.05 * (lev.getAmplifier() + 1);
            cvys = new double[]{(vy0 + (up - vy0) * 0.2) * 0.9800000190734863, (up * 0.2) * 0.9800000190734863};
        }
        // this tick's accel inputs
        double fr1 = s.ground ? friction(w, s.x, s.y, s.z, s.gripKind) : 1.0;
        if (Double.isNaN(fr1)) { s.skipped++; s.skipWhy = "mixed blocks under foot"; return; }
        double base = speedNoSprint(p);
        float jumpPower = (float) (attr(p, Attribute.JUMP_STRENGTH, 0.42) * jumpFactor(w, s.x, s.y, s.z));
        PotionEffect jb = p.getPotionEffect(PotionEffectType.JUMP_BOOST);
        if (jb != null) jumpPower += 0.1F * (jb.getAmplifier() + 1);
        double sneakSpeed = attr(p, Attribute.SNEAKING_SPEED, 0.3);

        // ---- candidate sets
        List<int[]> inputs = new ArrayList<>(); // {strafe(-1..1 as left=+1), forward, jump}
        boolean keysKnown = s.kind == 0 && s.keys >= 0;
        if (keysKnown) {
            addKeys(inputs, s.keys);
            if (s.keysChangedAgo <= 2 && s.prevKeys >= 0) addKeys(inputs, s.prevKeys);
        } else {
            for (int f = -1; f <= 1; f++) for (int st = -1; st <= 1; st++) {
                inputs.add(new int[]{st, f, 0});
                inputs.add(new int[]{st, f, 1});
            }
        }
        // the server's echo of a sprint change carries the sprint boost and lands a ping later: both speeds are possible until then
        // and the boost can outlive the sprint itself on both sides for a moment: the server's own copy tells
        boolean[] sprints = s.sprintUnsure || !settled(s, d) || s.sprintChangedAgo <= 3 + d.pingMax / 50 || attacked || boosted(p) != s.sprint ? new boolean[]{s.sprint, !s.sprint} : new boolean[]{s.sprint};
        boolean sneakNow = s.keys >= 0 ? (s.keys & 32) != 0 : s.sneak; // 3.2.0: ViaVersion turns an older client's sneaking into the key packet too
        boolean sneakUnsure = s.sneakUnsure || !settled(s, d) || s.sneakChangedAgo <= 2 || (s.keys >= 0 && s.keysChangedAgo <= 2 && ((s.keys ^ s.prevKeys) & 32) != 0);
        boolean edge = (sneakNow || s.sneakUnsure || !settled(s, d)) && s.ground; // the game holds a sneaking player back at an edge: only going too far counts
        boolean[] uses = usable(s) ? new boolean[]{false, true} : new boolean[]{false};
        double[] atk = attacked ? new double[]{1.0, 0.6} : new double[]{1.0};
        double[] zeroT = legacy ? new double[]{0.005, 0.003} : Math.abs(s.dx) < 0.01 || Math.abs(s.dz) < 0.01 ? new double[]{0.003, -0.003} : new double[]{0.003};

        double bestH = Double.MAX_VALUE, bestV = Double.MAX_VALUE, bestSlow = Double.MAX_VALUE;
        double[][] accs = new double[inputs.size() * 8][];
        double[] used = null; // the knockback this move fits
        double bestAny = Double.MAX_VALUE, anyX = 0, anyZ = 0, anyMaxX = 0, anyMaxZ = 0;
        boolean lagged = s.kind != 0; // 3.3.0: ViaVersion passes an older client's sneak key on a tick late
        double bpx = 0, bpz = 0, bpy = 0, maxAX = 0, maxAZ = 0, minVY = Double.MAX_VALUE, maxVY = -Double.MAX_VALUE;
        for (double cvx : cvxs) for (double cvz : cvzs) for (double cvy : cvys)
        for (double[] kv : kbs(s, kb)) {
            double[] kvNow = kv;
            double vx0 = kv != null ? kv[0] : cvx, vy00 = kv != null ? kv[1] : cvy, vz0 = kv != null ? kv[2] : cvz;
            for (double zt : zeroT) {
                // newer clients stop a player only when both sides together are under 0.003 (zt < 0), older ones each side alone
                boolean both = zt < 0 && vx0 * vx0 + vz0 * vz0 < 9.0E-6;
                double za = Math.abs(zt);
                double vx = zt < 0 ? both ? 0 : vx0 : Math.abs(vx0) < zt ? 0 : vx0, vz = zt < 0 ? both ? 0 : vz0 : Math.abs(vz0) < zt ? 0 : vz0, vyB = Math.abs(vy00) < za ? 0 : vy00;
                for (double a : atk) {
                    double ax = vx * a, az = vz * a;
                    for (boolean sp : sprints) {
                        float speed = s.ground ? (float) (base * (sp ? 1.3 : 1.0)) * (0.21600002F / (float) (fr1 * fr1 * fr1))
                                : (sp ? 0.025999999F : 0.02F);
                        for (int ii = 0; ii < inputs.size(); ii++) {
                            int[] in = inputs.get(ii);
                            boolean jump = in[2] == 1 && s.ground;
                            if (in[2] == 1 && !jump) continue; // in the air the same keys without jump are in the list too
                            double jx = ax, jz = az, vy = vyB;
                            if (jump) {
                                vy = Math.max(jumpPower, vyB);
                                if (sp) {
                                    float rad = yaw * ((float) Math.PI / 180F);
                                    jx += -sin(rad) * 0.2F;
                                    jz += cos(rad) * 0.2F;
                                }
                            }
                            for (boolean use : uses) {
                                for (int sneakV = 0; sneakV < (sneakUnsure || lagged ? 2 : 1); sneakV++) {
                                    boolean sn = sneakV == 0 ? sneakNow : !sneakNow, sure = sneakV == 0 || sneakUnsure;
                                    int ai = ((ii * 2 + (sp ? 1 : 0)) * 2 + (use ? 1 : 0)) * 2 + (sn ? 1 : 0);
                                    double[] acc = accs[ai]; // 3.3.0: worked out once a tick, not for every start speed
                                    if (acc == null) acc = accs[ai] = accel(in[0], in[1], speed, yaw, use, sn, sneakSpeed, s.kind);
                                    double px = jx + acc[0], pz = jz + acc[1];
                                    double eh = Math.hypot(odx - px, odz - pz);
                                    double ev = Math.abs(ody - vy);
                                    if (eh < bestAny) { bestAny = eh; anyX = px; anyZ = pz; used = kvNow; }
                                    anyMaxX = Math.max(anyMaxX, Math.abs(px));
                                    anyMaxZ = Math.max(anyMaxZ, Math.abs(pz));
                                    if (ev < bestV) { bestV = ev; bpy = vy; }
                                    minVY = Math.min(minVY, vy);
                                    maxVY = Math.max(maxVY, vy);
                                    if (!sure) continue;
                                    if (eh < bestH) { bestH = eh; bpx = px; bpz = pz; }
                                    if (a < 1) bestSlow = Math.min(bestSlow, eh);
                                    maxAX = Math.max(maxAX, Math.abs(px));
                                    maxAZ = Math.max(maxAZ, Math.abs(pz));
                                }
                            }
                        }
                    }
                }
            }
        }
        if (s.noPing && used != null && bestAny <= H_TOL) while (!s.pending.isEmpty() && s.pending.pollFirst() != used) d.resetBuffer("unseenkb"); // seen: this one and all before it are done
        if (lagged) {
            if (sneakUnsure || bestH <= H_TOL || bestAny > H_TOL) s.sneakOff = 0;
            else if (++s.sneakOff == 1 && (s.sneakOffAt = System.currentTimeMillis()) > 0 || s.sneakOff <= 2 || System.currentTimeMillis() - s.sneakOffAt < 150) {
                // fits if the key just changed; if the change never comes it counts from the third tick on
                // 3.4.1: after a pause in the line many moves arrive at once, and the key only a moment after all of them
                bestH = bestAny;
                bpx = anyX;
                bpz = anyZ;
                maxAX = anyMaxX;
                maxAZ = anyMaxZ;
            }
            if (bestH > H_TOL && s.ground && !edge) edge = overEdge(w, Checks.boxAt(new Location(w, s.x, s.y, s.z), p), bpx, bpz);
        }
        // ---- collisions: when something solid is in the way, the game shortens the move; only too FAR counts then
        BoundingBox box = Checks.boxAt(new Location(w, s.x, s.y, s.z), p);
        boolean wallNear = hColl || collides(w, box.clone().expand(0.06, -0.02, 0.06).shift(0, 0.03, 0))
                || collides(w, box.clone().shift(bpx, 0.03, bpz).expand(0.03, -0.02, 0.03))
                || collides(w, box.clone().shift(odx, 0.03, odz).expand(0.03, -0.02, 0.03))
                || ody < -0.03 && collides(w, box.clone().shift(odx, ody, odz).expand(0.03, -0.02, 0.03)); // 3.3.0: falls first, then hits the side of a slab
        double stepH = attr(p, Attribute.STEP_HEIGHT, 0.6);
        boolean step = (s.ground || ground) && ody > 1e-6 && ody <= stepH + 1e-4 && collides(w, new BoundingBox(Math.min(box.getMinX(), box.getMinX() + odx) - 0.1, box.getMinY() + 0.001,
                Math.min(box.getMinZ(), box.getMinZ() + odz) - 0.1, Math.max(box.getMaxX(), box.getMaxX() + odx) + 0.1, box.getMinY() + ody, Math.max(box.getMaxZ(), box.getMaxZ() + odz) + 0.1));
        // landing on a carpet/slab edge: the game steps the player up while it lands, so they fall less than gravity
        // 3.4.0: not for somebody who simply walks on level ground (that made every step there "a wall is near" and hid small speed cheats)
        // (with nothing under the feet it still counts: falling off an edge into the next block's side steps straight back up, net 0)
        boolean level = s.ground && Math.abs(ody) < 1e-6
                && collides(w, new BoundingBox(box.getMinX() + 1.0E-5, box.getMinY() - 0.03, box.getMinZ() + 1.0E-5, box.getMaxX() - 1.0E-5, box.getMinY() - 0.001, box.getMaxZ() - 1.0E-5));
        if (!step && ground && !level && ody < 0.6 && ody > minVY + V_TOL && collides(w, new BoundingBox(Math.min(box.getMinX(), box.getMinX() + odx) - 0.1,
                box.getMinY() + Math.min(minVY, ody) - 0.001, Math.min(box.getMinZ(), box.getMinZ() + odz) - 0.1, Math.max(box.getMaxX(), box.getMaxX() + odx) + 0.1,
                box.getMinY() + ody, Math.max(box.getMaxZ(), box.getMaxZ() + odz) + 0.1))) step = true;
        if (step) wallNear = true;
        // 3.4.0: a player can stand on the last millimetre of a block, so next to nothing is taken off the sides (was 0.01)
        boolean vertNear = collides(w, box.clone().shift(0, bpy, 0).expand(-1.0E-5, 0.03, -1.0E-5))
                || collides(w, box.clone().shift(0, ody, 0).expand(-1.0E-5, 0.03, -1.0E-5))
                // jumping into a tunnel two blocks high: the game slides them in under its ceiling
                || ody > 1e-6 && collides(w, box.clone().shift(odx, ody, odz).expand(-1.0E-5, 0.03, -1.0E-5));
        // 3.4.2: before 1.14 a sneaking player is 1.65 blocks tall (1.8 up to 1.8.x), not 1.5 like on the server, and meets a ceiling sooner
        if (!vertNear && s.tallSneak && ody > 0 && p.getHeight() < 1.7) for (double tall : new double[]{1.65, 1.8}) {
            BoundingBox old = new BoundingBox(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMinY() + tall, box.getMaxZ());
            vertNear |= collides(w, old.clone().shift(0, ody, 0).expand(-1.0E-5, 0.03, -1.0E-5)) || collides(w, old.shift(odx, ody, odz).expand(-1.0E-5, 0.03, -1.0E-5));
        }
        boolean held = s.held;
        s.held = edge && overEdge(w, box, bpx, bpz);
        s.lastVertSaved = s.lastVert;
        s.lastWall = wallNear;
        s.lastVert = vertNear;
        double hErr = bestH, vErr = bestV;
        // 3.4.2: in a chunk that hasn't arrived yet the game knows no blocks and sets the fall speed to 0.1 every tick
        if (vErr > 0 && Math.abs(ody + 0.1 * 0.9800000190734863) <= V_TOL && chunkOnItsWay(p, d, s.x, s.z)) vErr = 0;
        if (s.push > 0) hErr = Math.max(0, hErr - g.cd("checks.motion.push-slack", 0.12) * s.push);
        if (!(maxAX > 0 || maxAZ > 0) && edge) hErr = 0;
        if (wallNear || edge) {
            // only moving further than the best prediction allows
            // a wall shortens the move along each axis, so only going further than ANY key combination allows counts
            double over = Math.max(0, Math.abs(odx) - maxAX) + Math.max(0, Math.abs(odz) - maxAZ);
            // 3.4.0: touching walls on two sides, 1.14 to 1.18.1 keep the speed a wall takes away; it shows when they get free
            if (s.kind == 2 && over > H_TOL && over < 0.2 && collides(w, box.clone().expand(0.001, -0.001, -0.001)) && collides(w, box.clone().expand(-0.001, -0.001, 0.001))) over = 0;
            hErr = over > H_TOL + 0.12 * s.push ? over : 0;
            // 3.4.0: along a wall or an edge too the sneak key of an older client may come a tick late
            if (lagged && !sneakUnsure && hErr > 0 && Math.abs(odx) - anyMaxX <= H_TOL && Math.abs(odz) - anyMaxZ <= H_TOL) {
                if (++s.sneakWall <= 2) hErr = 0;
            } else s.sneakWall = 0;
            if (step) vErr = 0; // stepped up a slab, stair or carpet
        }
        if (held) hErr = Math.max(0, hErr - 0.04);
        // 3.4.3: stuck in a block (sand on the head, a block placed on them, a teleport into one) the game shoves the player out at 0.1 a tick
        if (hErr > 0) {
            long t = System.currentTimeMillis();
            if (inBlock(w, box)) s.inBlockAt = t;
            if (t - s.inBlockAt < 200 + d.pingMax) hErr = Math.max(0, hErr - 0.3);
        }
        // 3.4.1: held at an edge while sneaking, the game keeps the speed it had; it shows in the one tick after they fall off
        if (hErr > 0 && !s.ground && s.prevGround && s.dy < 0 && ody < 0 && Math.hypot(s.dx, s.dz) < 0.01
                && (sneakNow || sneakUnsure || lagged || s.prevKeys >= 0 && (s.prevKeys & 32) != 0)) hErr = Math.max(0, hErr - 0.13);
        if (vertNear) {
            // landing or hitting a ceiling only ever shortens the vertical move
            // landing: fell no further than the fastest fall allowed; ceiling: rose no higher than the highest
            if (ody <= 0 && ody >= Math.min(minVY, 0) - V_TOL) vErr = 0;
            if (ody >= 0 && ody <= Math.max(maxVY, 0) + V_TOL) vErr = 0;
            if (step) vErr = 0;
        }
        if (!vertNear && ground && Math.abs(ody) < 1e-9 && !s.ground) {
            // says it landed in mid-air: groundspoof judges that one; don't double count
            vErr = Math.min(vErr, 0);
        }
        s.judged++;
        s.fits = bestAny <= H_TOL && vErr <= V_TOL;
        if (attacked && g.cb("checks.motion.debug", false))
            g.getLogger().info(String.format(Locale.ROOT, "[keep] %s full %s sprint %s(%d) kb %s pend %d push %d wall %s best %.4f slow %.4f", d.name, s.slowSure, s.sprint, s.sprintChangedAgo, kb != null, s.pending.size(), s.push, wallNear, bestH, bestSlow));
        // 3.0.0 keep sprint, exact: the tick fits the maths only if the hit did not slow them, and it had to
        if (attacked && s.slowSure && s.sprint && s.sprintChangedAgo > 3 + d.pingMax / 50 && kb == null && s.pending.isEmpty()
                && bestH < 0.001 && Math.hypot(s.dx, s.dz) > 0.1 && !g.skip(p, d, "keepsprint")) {
            if (bestSlow > 0.02) {
                if (++s.kept >= g.ci("checks.keepsprint.exact-buffer", 3)) {
                    s.kept = 0;
                    g.alerts.flag(d, "keepsprint", "kept full speed through fully charged sprint hits, " + g.ci("checks.keepsprint.exact-buffer", 3) + " times (the game slows the hitter to 60%)", 1);
                }
            } else s.kept = Math.max(0, s.kept - 1);
        }
        boolean hOn = !g.skip(p, d, "motion"), vOn = !g.skip(p, d, "gravity");
        if (hOn) score(p, d, s, true, hErr, odx, odz, bpx, bpz, keysKnown);
        if (vOn) score(p, d, s, false, vErr, ody, 0, bpy, 0, keysKnown);
        if (g.cb("checks.motion.debug", false) && (hErr > H_TOL || vErr > V_TOL))
            g.getLogger().info(String.format(Locale.ROOT, "[motion] %s bst " + boosted(p) + near(p, s) + " h %.5f v %.5f | obs %.4f %.4f %.4f pred %.4f %.4f %.4f | last %.4f %.4f %.4f | at %.2f %.3f %.2f fr %.3f/%.3f | g %b>%b>%b wall %b(%b) vert %b(%b) step %b keys %d/%d spr %b(%d) kb %b atk %b use %d",
                    d.name, hErr, vErr, odx, ody, odz, bpx, bpy, bpz, s.dx, s.dy, s.dz, s.x, s.y, s.z, fr0, fr1, s.prevGround, s.ground, ground, wallNear, hColl, vertNear, s.lastVertSaved, step,
                    s.keys, s.prevKeys, s.sprint, s.sprintChangedAgo, kb != null, attacked, s.useAgo));
    }

    /** 3.3.0: would this step leave the ground? A sneaking player is held back there, and an older client's sneak key comes late. */
    private static boolean overEdge(World w, BoundingBox b, double dx, double dz) {
        return !collides(w, b.clone().shift(dx, -0.6, dz)) || !collides(w, b.clone().shift(dx, -0.6, 0)) || !collides(w, b.clone().shift(0, -0.6, dz));
    }

    /** 3.3.0: one more move by an older client while a knockback is open. fits = exactly right without any knockback. */
    private static void without(Player p, S s, boolean fits) {
        if (s.pending.isEmpty()) return;
        boolean ok = fits && !p.isDead() && !p.isInsideVehicle() && !p.isInWater() && !p.isInLava()
                && !collides(p.getWorld(), Checks.boxAt(new Location(p.getWorld(), s.x, s.y, s.z), p).expand(-0.01, 0, -0.01).shift(0, 0.45, 0)); // room to be pushed up
        for (double[] v : s.pending) {
            if (!ok) v[5] = -1;
            else if (v[4] == 1 && v[5] >= 0) v[5]++;
        }
    }

    /** 3.3.0: an older client's game had this knockback, and at least 8 moves after it all fit exactly without it. */
    private void unseen(Player p, PData d, double[] v) {
        if (v[5] < 8 || Math.hypot(v[0], v[2]) < 0.2 || v[1] < 0.15 || p.isDead() || g.skip(p, d, "kbverify")) return;
        if (d.buffer("unseenkb", System.currentTimeMillis()) < g.ci("checks.kbverify.buffer", 3)) return;
        d.resetBuffer("unseenkb");
        g.alerts.flag(d, "kbverify", "took none of the knockback from " + g.ci("checks.kbverify.buffer", 3) + " hits in a row, every move after them fits exactly without it", 1);
    }

    /** null = no knockback this tick, then the confirmed one, then the ones that may just have arrived. */
    private static List<double[]> kbs(S s, double[] kb) {
        List<double[]> l = new ArrayList<>(3);
        l.add(null);
        if (kb != null) l.add(kb);
        l.addAll(s.pending);
        return l;
    }

    private void score(Player p, PData d, S s, boolean horiz, double err, double o1, double o2, double p1, double p2, boolean exact) {
        double tol = horiz ? g.cd("checks.motion.tolerance", H_TOL) : g.cd("checks.gravity.tolerance", V_TOL);
        double need = horiz ? g.cd("checks.motion.buffer", 10) : g.cd("checks.gravity.buffer", 8);
        if (horiz) s.worstH = Math.max(s.worstH * 0.999, err);
        else s.worstV = Math.max(s.worstV * 0.999, err);
        if (err <= tol) {
            if (horiz) s.hBuf = Math.max(0, s.hBuf - 0.05);
            else s.vBuf = Math.max(0, s.vBuf - 0.05);
            return;
        }
        double add = Math.min(err / tol, horiz ? 6 : 8);
        if (horiz) {
            s.hBad++;
            s.hBuf += add;
        } else {
            s.vBad++;
            s.vBuf += add;
        }
        double buf = horiz ? s.hBuf : s.vBuf;
        if (buf < need) return;
        if (horiz) s.hBuf = need / 2;
        else s.vBuf = need / 2;
        long now = System.currentTimeMillis();
        String text;
        if (horiz) {
            double oh = Math.hypot(o1, o2) * 20, ph = Math.hypot(p1, p2) * 20;
            text = String.format(Locale.ROOT, "moved %.2f blocks/s where the game allows %.2f (off by %.3f a tick%s)", oh, ph, err, exact ? ", keys known" : "");
            s.hAlertAt = now;
        } else {
            text = String.format(Locale.ROOT, "moved %+.3f up/down where gravity gives %+.3f (off by %.3f)", o1, p1, err);
            s.vAlertAt = now;
        }
        s.lastWhy = text;
        g.alerts.flag(d, horiz ? "motion" : "gravity", text, 1);
    }

    /** Why this tick can't be predicted exactly, or null. */
    private String unsure(Player p, PData d, S s, double odx, double ody, double odz, int wet) {
        if (wet < 0) return "flowing water, lava or bubbles";
        if (Checks.outsideOldWorld(d, s.y) || Checks.outsideOldWorld(d, s.y + ody)) return "outside the world this client knows";
        if (p.isInsideVehicle()) return "riding";
        // an elytra that breaks or is taken off in the air: their game keeps gliding until it hears about it
        if (p.isGliding()) {
            s.glideEnd = System.currentTimeMillis() + 150 + 2L * d.pingMax;
            return "elytra";
        }
        if (System.currentTimeMillis() < s.glideEnd) return "elytra";
        if (p.isFlying() || p.getAllowFlight() && p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return "flying";
        if (p.isRiptiding() || System.currentTimeMillis() - d.riptideAt < 3000) return "riptide";
        if (p.isDead() || p.isSleeping()) return "dead";
        if (wet == 0 && (p.isSwimming() || p.getPose() == org.bukkit.entity.Pose.SWIMMING)) return "swimming";
        if (p.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE)) return "effect";
        if (Math.abs(odx) > 5 || Math.abs(ody) > 5 || Math.abs(odz) > 5) return "jump in position";
        double speed = attr(p, Attribute.MOVEMENT_SPEED, 0.1), jump = attr(p, Attribute.JUMP_STRENGTH, 0.42), grav = attr(p, Attribute.GRAVITY, 0.08);
        PotionEffect jb = p.getPotionEffect(PotionEffectType.JUMP_BOOST);
        double jumpAll = jump + (jb == null ? 0 : jb.getAmplifier() + 1);
        boolean changed = s.lastSpeedAttr >= 0 && (Math.abs(speedNoSprint(p) - s.lastSpeedAttr) > 1e-9 || Math.abs(jumpAll - s.lastJump) > 1e-9 || Math.abs(grav - s.lastGrav) > 1e-9);
        PotionEffect lv = p.getPotionEffect(PotionEffectType.LEVITATION);
        int floats = (lv == null ? 0 : lv.getAmplifier() + 1) * 2 + (p.hasPotionEffect(PotionEffectType.SLOW_FALLING) ? 1 : 0);
        changed |= s.lastSpeedAttr >= 0 && floats != s.lastFloats; // levitation or slow falling began, changed or ran out
        s.lastFloats = floats;
        s.lastSpeedAttr = speedNoSprint(p);
        s.lastJump = jumpAll;
        s.lastGrav = grav;
        if (changed) {
            s.skipTicks = 20 + d.pingMax / 50; // the client gets the new value a ping later
            return "speed/jump changed";
        }
        if (attr(p, Attribute.MOVEMENT_EFFICIENCY, 0) > 0) return "soul speed";
        if (speed <= 0) return "can't move";
        World w = p.getWorld();
        BoundingBox now = Checks.boxAt(new Location(w, s.x + odx, s.y + ody, s.z + odz), p);
        BoundingBox before = Checks.boxAt(new Location(w, s.x, s.y, s.z), p);
        BoundingBox area = before.clone().union(now).expand(0.35, 0.35, 0.35);
        if (!w.getWorldBorder().isInside(new Location(w, area.getMinX(), 0, area.getMinZ())) || !w.getWorldBorder().isInside(new Location(w, area.getMaxX(), 0, area.getMaxZ())))
            return "world border";
        String b = specialBlocks(w, area, s.kind);
        if (b != null) return b;
        s.push = 0;
        // the game pushes you off whoever touches you on your own screen, and there the other one stands where they were up to a ping ago
        long now0 = System.currentTimeMillis();
        double behind = 300 + Math.max(d.pingMax, g.sight == null ? 0 : g.sight.behindMs(d.id));
        double mob = Math.min(2, 0.2 + behind / 50 * 0.12);
        // 3.4.4: what never pushes is left out first; a big fight has more arrows, pearls and drops around than people
        for (Entity en : w.getNearbyEntities(area.clone().expand(5, 4, 5), x -> x != p && !weightless(x))) {
            S os = en instanceof Player o ? all.get(o.getUniqueId()) : null;
            if (os != null && !os.trail.isEmpty()) {
                if (!passed(os, en, area, now0 - (long) behind)) continue;
            } else if (!en.getBoundingBox().expand(en instanceof org.bukkit.entity.LivingEntity ? mob : 0.1).overlaps(area)) continue;
            // 3.0.0: living things push by at most a known amount, so fights are judged with that much slack
            if (en instanceof org.bukkit.entity.LivingEntity && !(en instanceof org.bukkit.entity.Shulker) && ++s.push <= 2) continue;
            return "pushed by " + en.getType().name().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    private static boolean weightless(Entity en) {
        return en instanceof org.bukkit.entity.Item || en instanceof org.bukkit.entity.ExperienceOrb || en instanceof org.bukkit.entity.Projectile
                || en instanceof org.bukkit.entity.AreaEffectCloud || en instanceof org.bukkit.entity.Display || en instanceof org.bukkit.entity.Interaction
                || en instanceof org.bukkit.entity.Marker || en instanceof org.bukkit.entity.ArmorStand as && as.isMarker();
    }

    /** The game looks at four spots a bit inside the sides of the player, over their whole height. */
    private static boolean inBlock(World w, BoundingBox box) {
        double r = box.getWidthX() * 0.35, cx = box.getCenterX(), cz = box.getCenterZ();
        for (int i = 0; i < 4; i++) {
            int x = (int) Math.floor(cx + ((i & 1) == 0 ? -r : r)), z = (int) Math.floor(cz + (i < 2 ? -r : r));
            for (int y = (int) Math.floor(box.getMinY() + 1.0E-7); y <= (int) Math.floor(box.getMaxY() - 1.0E-7); y++) {
                Block b = w.getBlockAt(x, y, z);
                if (!b.getType().isSolid()) continue;
                var shape = b.getCollisionShape().getBoundingBoxes();
                if (shape.size() == 1 && shape.iterator().next().getVolume() > 0.999) return true;
            }
        }
        return false;
    }

    private static void trail(S s) {
        long t = System.currentTimeMillis();
        s.trail.addLast(new double[]{t, s.x, s.y, s.z});
        while (s.trail.size() > 100 || s.trail.size() > 1 && t - s.trail.peekFirst()[0] > 3000) s.trail.pollFirst();
    }

    /** Debug only: who was nearest lately, and when. */
    private String near(Player p, S s) {
        StringBuilder b = new StringBuilder(" push " + s.push);
        for (Player o : p.getWorld().getPlayers()) {
            S os = o == p ? null : all.get(o.getUniqueId());
            if (os == null || o.getLocation().distanceSquared(p.getLocation()) > 100) continue;
            double[] best = null;
            double bd = 99;
            for (double[] t : os.trail) {
                double q = Math.max(Math.abs(t[1] - s.x), Math.abs(t[3] - s.z));
                if (q < bd) { bd = q; best = t; }
            }
            b.append(" [").append(o.getName()).append(' ').append(os.trail.size());
            if (best != null) b.append(String.format(Locale.ROOT, " %.2f/%.2f %dms ago", bd, best[2] - s.y, System.currentTimeMillis() - (long) best[0]));
            b.append(']');
        }
        return b + (g.ghost == null ? "" : g.ghost.where(p.getUniqueId()));
    }

    /** Was this player, at any moment since then, where they could touch the area? Between two spots counts too. */
    private static boolean passed(S o, Entity en, BoundingBox area, long since) {
        BoundingBox b = en.getBoundingBox();
        return b.clone().expand(0.1).overlaps(area) || passed(o.trail, b.getWidthX() / 2 + 0.1, b.getHeight() + 0.1, area, since);
    }

    /** 3.4.4: newest first and without building boxes: with 100 players in one spot this runs for each of them against each other, every tick. */
    static boolean passed(java.util.ArrayDeque<double[]> trail, double w, double h, BoundingBox area, long since) {
        double x0 = area.getMinX() - w, x1 = area.getMaxX() + w, y0 = area.getMinY() - h, y1 = area.getMaxY() + 0.1, z0 = area.getMinZ() - w, z1 = area.getMaxZ() + w;
        double[] at = null;
        for (var it = trail.descendingIterator(); it.hasNext(); ) {
            double[] a = it.next();
            if (at != null && touches(a, at, x0, x1, y0, y1, z0, z1)) return true;
            if (a[0] < since) return false; // the last spot before then still counted, as the start of the next one
            at = a;
        }
        return at != null && touches(at, at, x0, x1, y0, y1, z0, z1);
    }

    private static boolean touches(double[] a, double[] b, double x0, double x1, double y0, double y1, double z0, double z1) {
        return Math.min(a[1], b[1]) < x1 && Math.max(a[1], b[1]) > x0 && Math.min(a[3], b[3]) < z1 && Math.max(a[3], b[3]) > z0
                && Math.min(a[2], b[2]) < y1 && Math.max(a[2], b[2]) > y0;
    }

    private static final java.util.EnumSet<Material> SPECIAL = java.util.EnumSet.noneOf(Material.class);

    static {
        for (String n : new String[]{"LAVA", "BUBBLE_COLUMN", "COBWEB", "POWDER_SNOW", "SWEET_BERRY_BUSH", "SCAFFOLDING", "HONEY_BLOCK",
                "SLIME_BLOCK", "LADDER", "VINE", "WEEPING_VINES", "WEEPING_VINES_PLANT", "TWISTING_VINES", "TWISTING_VINES_PLANT", "CAVE_VINES",
                "CAVE_VINES_PLANT", "MOVING_PISTON", "PISTON_HEAD", "END_PORTAL", "NETHER_PORTAL", "END_GATEWAY", "BAMBOO", "POINTED_DRIPSTONE", "BIG_DRIPLEAF", "TRAPDOOR", "FIRE", "SOUL_FIRE"}) {
            try {
                SPECIAL.add(Material.valueOf(n));
            } catch (IllegalArgumentException ignored) {
                // not in this version
            }
        }
    }

    /** 3.3.0: still holding right click (a bow or a block can be held for minutes), or did so lately. */
    private static boolean usable(S s) {
        return s.useAgo < 200 || s.useAgo < s.releaseAgo;
    }

    /** 3.3.0: shapes a 1.8-1.18 client surely sees the same way; anything else that isn't a full block may look different to it. */
    private static boolean sameShape(Material m, Block b) {
        if (m.isOccluding() || b.isPassable()) return true;
        if (Tag.SLABS.isTagged(m) || Tag.STAIRS.isTagged(m) || Tag.FENCES.isTagged(m) || Tag.WALLS.isTagged(m) || Tag.WOOL_CARPETS.isTagged(m) || Tag.LEAVES.isTagged(m)
                || Tag.DOORS.isTagged(m) || Tag.FENCE_GATES.isTagged(m)) return true;
        String n = m.name();
        return n.endsWith("GLASS") || n.endsWith("GLASS_PANE") || n.endsWith("ICE") || m == Material.IRON_BARS || m == Material.SNOW || m == Material.GLOWSTONE
                || m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.ENDER_CHEST || m == Material.ENCHANTING_TABLE || m == Material.SOUL_SAND
                || m == Material.TNT || m == Material.BEACON || m == Material.SEA_LANTERN || m == Material.REDSTONE_BLOCK || m == Material.SPAWNER;
    }

    private static String specialBlocks(World w, BoundingBox a, int kind) {
        int x0 = (int) Math.floor(a.getMinX()), x1 = (int) Math.floor(a.getMaxX());
        int y0 = (int) Math.floor(a.getMinY()) - 1, y1 = (int) Math.floor(a.getMaxY());
        int z0 = (int) Math.floor(a.getMinZ()), z1 = (int) Math.floor(a.getMaxZ());
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                if (!w.isChunkLoaded(x >> 4, z >> 4)) return "chunk not loaded";
                for (int y = y0; y <= y1; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    Material m = b.getType();
                    if (m.isAir()) continue;
                    if (SPECIAL.contains(m) || Tag.CLIMBABLE.isTagged(m) || Tag.BEDS.isTagged(m) || Tag.TRAPDOORS.isTagged(m)) return m.name().toLowerCase(Locale.ROOT);
                    if (kind >= 2 && !sameShape(m, b)) return m.name().toLowerCase(Locale.ROOT) + " (older clients see it differently)";
                }
            }
        return null;
    }

    private static boolean collides(World w, BoundingBox b) {
        try {
            return w.hasCollisionsIn(b);
        } catch (Throwable t) {
            return true;
        }
    }

    /** Block friction under a spot, the way the game picks it. NaN when the blocks there disagree. */
    private static double friction(World w, double x, double y, double z, int kind) {
        double f = Double.NaN;
        double[] ys = kind >= 2 ? new double[]{y - 1.0, y - 0.500001} : new double[]{y - 0.500001};
        for (double yy : ys)
            for (double ox : new double[]{-0.3, 0.3})
                for (double oz : new double[]{-0.3, 0.3}) {
                    Block b = w.getBlockAt((int) Math.floor(x + ox), (int) Math.floor(yy), (int) Math.floor(z + oz));
                    Material m = b.getType();
                    double v = m.isAir() ? Double.NaN : slip(m);
                    if (m == Material.BLUE_ICE && kind == 3) v = 0.98F; // new in 1.13: older clients are shown packed ice there
                    if (Double.isNaN(v)) continue;
                    if (Double.isNaN(f)) f = v;
                    else if (Math.abs(f - v) > 1e-9) return Double.NaN;
                }
        return Double.isNaN(f) ? 0.6F : f;
    }

    private static double slip(Material m) {
        return switch (m) {
            case ICE, PACKED_ICE, FROSTED_ICE -> 0.98F;
            case BLUE_ICE -> 0.989F;
            case SLIME_BLOCK -> 0.8F;
            default -> 0.6F;
        };
    }

    /** Soul sand / honey slow the move down; NaN = unsure (standing half on one). */
    private static double speedFactor(World w, double x, double y, double z) {
        Block feet = w.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        Block below = w.getBlockAt((int) Math.floor(x), (int) Math.floor(y - 0.500001), (int) Math.floor(z));
        Material m = feet.getType();
        if (m == Material.SOUL_SAND || m == Material.HONEY_BLOCK) return Double.NaN;
        Material b = below.getType();
        if (b == Material.SOUL_SAND || b == Material.HONEY_BLOCK) return Double.NaN;
        return 1.0;
    }

    private static double jumpFactor(World w, double x, double y, double z) {
        return 1.0; // honey is skipped as a special block
    }

    private static void addKeys(List<int[]> l, int k) {
        int f = ((k & 1) != 0 ? 1 : 0) - ((k & 2) != 0 ? 1 : 0);
        int st = ((k & 4) != 0 ? 1 : 0) - ((k & 8) != 0 ? 1 : 0);
        l.add(new int[]{st, f, 0}); // also with the jump key down: the game waits 10 ticks between jumps, a low ceiling lands them sooner
        if ((k & 16) != 0) l.add(new int[]{st, f, 1});
    }

    /** moveRelative: the input turned into a push this tick, the way each client version does it. */
    static double[] accel(int strafe, int forward, float speed, float yaw, boolean using, boolean sneak, double sneakSpeed, int kind) {
        float x, z;
        if (kind == 0) {
            // 1.21.5+: keys normalised, x0.98, item/sneak slow, then the square-movement fix
            float lx = strafe, lz = forward;
            float len = (float) Math.sqrt(lx * lx + lz * lz);
            if (len > 0) { lx /= len; lz /= len; }
            lx *= 0.98F;
            lz *= 0.98F;
            if (using) { lx *= 0.2F; lz *= 0.2F; }
            if (sneak) { lx *= (float) sneakSpeed; lz *= (float) sneakSpeed; }
            float f = (float) Math.sqrt(lx * lx + lz * lz);
            if (f > 0) {
                float nx = lx / f, nz = lz / f;
                float ax = Math.abs(nx), az = Math.abs(nz);
                float h = az > ax ? ax / az : az / ax;
                float dist = (float) Math.sqrt(1.0F + h * h);
                float m = Math.min(f * dist, 1.0F);
                lx = nx * m;
                lz = nz * m;
            }
            x = lx;
            z = lz;
        } else {
            x = strafe;
            z = forward;
            if (using) { x *= 0.2F; z *= 0.2F; }
            if (sneak) { x *= (float) sneakSpeed; z *= (float) sneakSpeed; }
            x *= 0.98F;
            z *= 0.98F;
        }
        double l2 = (double) x * x + (double) z * z;
        if (l2 < 1.0E-7) return new double[]{0, 0};
        double vx = x, vz = z;
        if (l2 > 1.0) {
            double l = Math.sqrt(l2);
            vx /= l;
            vz /= l;
        }
        vx *= speed;
        vz *= speed;
        float rad = yaw * ((float) Math.PI / 180F);
        float sn = sin(rad), cs = cos(rad);
        return new double[]{vx * cs - vz * sn, vz * cs + vx * sn};
    }

    static double attr(Player p, Attribute a, double def) {
        try {
            AttributeInstance i = p.getAttribute(a);
            return i == null ? def : i.getValue();
        } catch (Throwable t) {
            return def;
        }
    }

    /** Walking speed without the sprint bonus (sprint is tried separately), as a float like the game. */
    /** Does the server's copy of their speed carry the sprint boost right now? */
    private static boolean boosted(Player p) {
        AttributeInstance i = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (i != null) for (AttributeModifier m : i.getModifiers()) if (m.getKey().getKey().equals("sprinting")) return true;
        return false;
    }

    static double speedNoSprint(Player p) {
        AttributeInstance i = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (i == null) return 0.1F;
        double base = i.getBaseValue();
        double add = 0, mulBase = 0, mulTotal = 1;
        for (AttributeModifier m : i.getModifiers()) {
            if (m.getKey().getKey().equals("sprinting")) continue;
            switch (m.getOperation()) {
                case ADD_NUMBER -> add += m.getAmount();
                case ADD_SCALAR -> mulBase += m.getAmount();
                case MULTIPLY_SCALAR_1 -> mulTotal *= 1 + m.getAmount();
            }
        }
        double v = (base + add);
        v = v + v * mulBase;
        v *= mulTotal;
        return (float) v;
    }

    /** Player page / status line. */
    String summary(UUID id) {
        S s = all.get(id);
        if (s == null || s.judged + s.skipped == 0) return null;
        long tot = s.judged + s.skipped;
        return String.format(Locale.ROOT, "judged %d%% of %d moves, over limit %d sideways / %d up-down, worst off %.4f / %.4f, last skip: %s",
                s.judged * 100 / tot, tot, s.hBad, s.vBad, s.worstH, s.worstV, s.skipWhy);
    }
}
