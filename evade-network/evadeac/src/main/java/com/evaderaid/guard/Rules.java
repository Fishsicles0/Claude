package com.evaderaid.guard;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.*;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3.0.0 rule book: things the real game's own code can never do, read from how the game works (1.21.11), not from
 * guesses about how people play. Every rule was run against the real client playing normally before it shipped.
 * <ul>
 *  <li><b>multimove</b>  more than one movement packet in one client tick (packet criticals, mace damage hack, teleport aura, regen)</li>
 *  <li><b>slotswap</b>   changed hotbar slot, acted, and changed back inside one client tick (attribute swap, silent auto pot)</li>
 *  <li><b>crash</b>      packets made to break or cheat the server (huge books, bad clicks, creative items in survival)</li>
 *  <li><b>spoof</b>      claims about the player that can't be true (flying without permission, paddling without a boat...)</li>
 *  <li><b>multibreak</b> started breaking several blocks in one tick, or finished one it never started (nuker, packet mine)</li>
 *  <li><b>elytra</b>     started gliding where the game refuses to; flight itself is judged by {@link Motion}</li>
 *  <li><b>vehicle</b>    boats and horses that fly or outrun what they can do</li>
 *  <li><b>airplace</b>   placed blocks against thin air</li>
 *  <li><b>badface</b>    clicked the side of a block that faces away from them</li>
 *  <li><b>pingspoof</b>  answers keep-alives late but everything else on time</li>
 *  <li><b>crystalaura</b> breaks end crystals the moment they appear</li>
 *  <li><b>slowtimer</b>  runs the game evenly slower than 20 ticks a second</li>
 * </ul>
 * Ideas: Grim, Vulcan, TotemGuard, CultAC and NoCheatPlus publish what they look for. The code is our own.
 */
final class Rules implements Listener {
    private final EvadeGuard g;
    private final Map<UUID, S> all = new ConcurrentHashMap<>();

    static final class S {
        // one client tick (network thread)
        int moves, extraMoves, slotChanges, digs;
        boolean acted, actedAfterSlot, tickEnds;
        long lastDigPos;
        int attackTarget = Integer.MIN_VALUE;
        // looks, newest last: {yaw, pitch}; one entry per client tick
        final float[][] looks = new float[6][2];
        final long[] lookNs = new long[6]; // when each of them came in
        int lookN, flickN = -100, sinceHit = 100; // 3.4.4: looks since their last hit
        long hitNs;
        double hitGap;
        int hitsSeen, hitsEarly;
        long tickNo, hitTick = -100, inputTick;
        long heldTick;
        long digTick, longGapNs;
        final Map<Long, Long> ghosts = new java.util.HashMap<>(); // spots where their own screen may show a block we refused -> when
        long digEnd; // their tick in which the last block was finished
        int noWait;
        final ArrayDeque<Long> airPlaces = new ArrayDeque<>();
        final Map<Integer, long[]> crystals = new ConcurrentHashMap<>(); // entity id -> {sent, client tick it was seen}
        final ArrayDeque<Boolean> crystalHits = new ArrayDeque<>();
        int pack, lastPack, packs;
        volatile int finTicks;
        volatile long finKey = Long.MIN_VALUE;
        long stealTick, stealGap;
        int stealSlot = -1, stealRun;
        boolean posted, placed;
        int placeRun;
        // long-lived (network thread)
        volatile int teleportAnswers, lookAnswers;
        volatile long teleportSentAt;
        final java.util.Set<Integer> teleports = ConcurrentHashMap.newKeySet();
        final Map<Long, Long> keepAlives = new ConcurrentHashMap<>();
        final ArrayDeque<double[]> kaOpen = new ArrayDeque<>(); // 3.4.1: answered keep-alives {sent at (ns), took ms} waiting for the pings around them
        final Map<Integer, Integer> tpAfter = new ConcurrentHashMap<>(); // 3.4.1: teleport id -> our last ping before it
        final java.util.Set<Integer> seenTeleportIds = ConcurrentHashMap.newKeySet();
        final Seen seen = new Seen(); // 3.4.3: what they can only know from us -> our last ping before it
        volatile long askNext, askSentAt; // 3.4.3: our own small question (main thread asks, network thread clears)
        volatile int askAfter = -1;
        boolean sawKeepAlive;
        int lastInput = -1;
        boolean clientGround = true;
        long digStarted = Long.MIN_VALUE;
        final ArrayDeque<double[]> pings = new ArrayDeque<>();
        long tickNs, clock, stallNs, oldClock, oldNs, oldStall;
        double slowGap; // 3.2.0
        int slowN;
        final double[] gaps = new double[200];
        int gapN;
        final Map<String, ArrayDeque<Long>> viol = new ConcurrentHashMap<>();
        // what the server knows, refreshed every tick (main thread writes, network thread reads)
        volatile long flyOkAt, sleepAt, vehicleAt, spectateAt, creativeAt, deadAt, windowAt, gliderAt, glideAt, levitateAt;
        volatile boolean operator;
        // vehicles (main thread)
        int boatAir, boatRise, horseAir, rideTicks, rideStreak;
        Location rideAt;
        double ridePath;
        long iceAt;
    }

    Rules(EvadeGuard g) {
        this.g = g;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) fresh(s(p.getUniqueId()), now);
        Bukkit.getScheduler().runTaskTimer(g, this::tick, 1L, 1L);
    }

    S s(UUID id) {
        return all.computeIfAbsent(id, k -> {
            S s = new S();
            fresh(s, System.currentTimeMillis());
            return s;
        });
    }

    /** Joining or changing world: the client may still be acting on what it knew before. */
    private static void fresh(S s, long now) {
        s.flyOkAt = s.sleepAt = s.vehicleAt = s.spectateAt = s.creativeAt = s.deadAt = s.windowAt = s.gliderAt = s.levitateAt = now;
    }

    /** 3.1.0: a packet still on its way when somebody leaves makes their entry again; those are cleared now and then. */
    void prune(java.util.function.Predicate<UUID> gone) {
        all.keySet().removeIf(gone);
    }

    void quit(UUID id) {
        all.remove(id);
    }

    /**
     * 3.4.3: things the game only learns from the server (a new entity, an opened window, a new item list), with the last ping we sent
     * before each. Only the first time counts: a plugin menu may use the same number again while an older click is still on its way.
     */
    static final class Seen {
        static final long ENTITY = 1L << 60, WINDOW = 2L << 60, ITEMS = 3L << 60;
        private final java.util.LinkedHashMap<Long, Integer> m = new java.util.LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Integer> e) {
                return size() > 1500;
            }
        };

        synchronized boolean has(long key) {
            return m.get(key) != null;
        }

        synchronized void sent(long key, int ping) {
            if (m.get(key) == null) m.put(key, ping);
        }

        /** They used it: the ping they must have answered by now, -1 when there is nothing to say. Each thing counts once. */
        synchronized int used(long key) {
            Integer p = m.get(key);
            if (p == null || p < 0) return -1;
            m.put(key, -1);
            return p;
        }
    }

    static long items(int window, int state) {
        return Seen.ITEMS | (long) window << 32 | state & 0xFFFFFFFFL;
    }

    private static final org.bukkit.NamespacedKey ASK = new org.bukkit.NamespacedKey("evadeac", "ask");
    private boolean canAsk = true;

    /**
     * 3.4.3: now and then one small question every game since 1.20.5 answers by itself (a cookie nobody ever stored), right behind a
     * ping of ours. The game answers both in the order they came, whatever the line does, so an answer that overtakes the ping means
     * the ping's answer was held back. Before, only a teleport could show that.
     */
    private void ask(Player p, S s, long now) {
        int every = g.ci("checks.pingspoof.ask-seconds", 30);
        if (!canAsk || every <= 0 || s.askSentAt != 0 || now < s.askNext) return; // one that never got an answer is not asked again
        boolean first = s.askNext == 0;
        s.askNext = now + (long) (every * 1000L * (0.6 + 0.8 * java.util.concurrent.ThreadLocalRandom.current().nextDouble()));
        PData d = g.data(p);
        if (first || d == null || !d.nativeClient && !d.midClient || g.sight == null || !g.packetCheck(d, "pingspoof")) return;
        s.askSentAt = now;
        try {
            p.retrieveCookie(ASK);
        } catch (Throwable t) {
            canAsk = false; // a server without cookies
        }
    }

    /** 3.4.3: they used something we sent behind a ping they still haven't answered. */
    private void knew(PData d, S s, long key, String what) {
        int ping = s.seen.used(key);
        if (ping >= 0 && d.nativeClient && g.sight != null && g.sight.waitsFor(d.id, ping))
            strike(d, s, "pingspoof", "order", 2, 600_000, what + " while an older ping of ours was still open (it holds back its ping answers)");
    }

    private volatile boolean oddRate; // /tick rate: clients follow the server's speed

    private void tick() {
        long now = System.currentTimeMillis();
        oddRate = Bukkit.getServerTickManager().getTickRate() != 20f || Bukkit.getServerTickManager().isFrozen();
        for (Player p : Bukkit.getOnlinePlayers()) {
            S s = s(p.getUniqueId());
            GameMode m = p.getGameMode();
            if (p.getAllowFlight() || p.isFlying()) s.flyOkAt = now;
            if (p.isSleeping()) s.sleepAt = now;
            if (p.isInsideVehicle()) s.vehicleAt = now;
            speed(p, s, now);
            ask(p, s, now);
            if (m == GameMode.SPECTATOR) s.spectateAt = now;
            if (m == GameMode.CREATIVE) s.creativeAt = now;
            if (p.isDead() || p.getHealth() <= 0 || p.getWorld().getEnvironment() == World.Environment.THE_END) s.deadAt = now;
            if (p.isGliding()) s.glideAt = now;
            if (p.hasPotionEffect(PotionEffectType.LEVITATION)) s.levitateAt = now;
            if (now % 4 == 0 || s.gliderAt == 0) if (hasGlider(p)) s.gliderAt = now;
            s.operator = p.isOp();
        }
    }

    /** Vehicle speed over 2 whole seconds (one move event can hold several ticks, so single events say nothing), twice in a row. */
    private void speed(Player p, S s, long now) {
        Entity v = p.getVehicle();
        boolean boat = v instanceof Boat, horse = v instanceof AbstractHorse || v instanceof org.bukkit.entity.Pig;
        if (!boat && !horse) {
            s.rideAt = null;
            s.rideTicks = s.rideStreak = 0;
            return;
        }
        Location l = v.getLocation();
        if (s.rideAt == null || !s.rideAt.getWorld().equals(l.getWorld()) || s.rideAt.distanceSquared(l) > 400) {
            s.rideAt = l;
            s.ridePath = s.rideTicks = 0;
            return;
        }
        s.ridePath += Math.hypot(l.getX() - s.rideAt.getX(), l.getZ() - s.rideAt.getZ());
        s.rideAt = l;
        if (++s.rideTicks < 40) return;
        double avg = s.ridePath / s.rideTicks;
        s.ridePath = s.rideTicks = 0;
        double max = horse ? g.cd("checks.vehicle.horse-max", 1.0) : now - s.iceAt < 6000 ? 3.8 : g.cd("checks.vehicle.boat-max", 0.5);
        if (avg <= max) {
            s.rideStreak = 0;
            return;
        }
        PData d = g.data(p);
        s.rideStreak += avg > max * 1.4 ? 2 : 1; // far too fast for 2 whole seconds is enough
        if (s.rideStreak < 2 || d == null || g.skip(p, d, "vehicle")) return;
        s.rideStreak = 1;
        g.alerts.flag(d, "vehicle", v.getType().name().toLowerCase(Locale.ROOT) + " went " + f2(avg * 20) + " blocks/s for seconds (" + (horse ? "the fastest horse runs about 14.6" : max > 1 ? "ice allows about 73" : "water allows about 8") + ")", 1);
    }

    /** 3.0.0: the server itself refused the move into a block, again and again (phase, no clip). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onFail(io.papermc.paper.event.player.PlayerFailMoveEvent e) {
        if (e.isAllowed()) return;
        var why = e.getFailReason();
        if (why != io.papermc.paper.event.player.PlayerFailMoveEvent.FailReason.MOVED_WRONGLY && why != io.papermc.paper.event.player.PlayerFailMoveEvent.FailReason.CLIPPED_INTO_BLOCK) return;
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || p.isInsideVehicle() || e.getFrom().distanceSquared(e.getTo()) < 0.25) return;
        strike(d, s(d.id), "phase", "fail", g.ci("checks.phase.refused", 4), 10_000, "tried to move into or through blocks " + g.ci("checks.phase.refused", 4) + " times in 10 s (the server put them back)");
    }

    /**
     * 3.0.0 fast break, exact: the client counts the block's progress once a tick, starting in the tick it clicks. So the
     * ticks between "start" and "finish" can't be fewer than the tool needs. Lag doesn't matter, only the client's own ticks.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDug(BlockBreakEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null) return;
        S s = s(d.id);
        Block b = e.getBlock();
        if (s.finKey == Long.MIN_VALUE || s.finKey != new com.github.retrooper.packetevents.util.Vector3i(b.getX(), b.getY(), b.getZ()).getSerializedPosition()) return;
        s.finKey = Long.MIN_VALUE;
        if (p.getGameMode() != GameMode.SURVIVAL) return;
        double per = b.getBreakSpeed(p);
        // they may have stood on the ground, or been out of the water, for most of it: only the best case counts
        if (!p.isOnGround()) per *= 5;
        if (p.isInWater()) per *= 5;
        if (!(per > 0) || per >= 1) return;
        int need = (int) Math.ceil(1 / per - 0.001) - 1, took = s.finTicks;
        if (g.cb("checks.fastbreak.exact-debug", false)) g.getLogger().info("[dig] " + d.name + " " + b.getType() + " took " + took + " needs " + need);
        if (took < need) strike(d, s, "fastbreak", "exact", g.ci("checks.fastbreak.exact-buffer", 4), 30_000,
                "broke " + b.getType().name().toLowerCase(Locale.ROOT) + " in " + took + " of their game's ticks where their tool needs " + need + " (4 times in 30 s)");
    }

    private static boolean hasGlider(Player p) {
        var inv = p.getInventory();
        for (EquipmentSlot sl : new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFF_HAND}) {
            ItemStack i = inv.getItem(sl);
            if (i == null || i.isEmpty()) continue;
            if (i.getType() == Material.ELYTRA) return true;
            try {
                if (i.hasItemMeta() && i.getItemMeta().isGlider()) return true;
            } catch (Throwable ignored) {
                // older API
            }
        }
        return false;
    }

    // ================================================================ flagging

    private static String f2(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    /** Network-safe: counts strikes in a window and flags on the main thread through the usual skip rules. */
    private void strike(PData d, S s, String check, String key, int need, long windowMs, String text) {
        if (!g.packetCheck(d, check)) return;
        long now = System.currentTimeMillis();
        ArrayDeque<Long> q = s.viol.computeIfAbsent(check + key, k -> new ArrayDeque<>());
        synchronized (q) {
            q.addLast(now);
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
            if (q.size() < need) return;
            q.clear();
        }
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            // these windows are proof on their own, so a check that shares its name with a softer old rule alerts right away
            // (gone already = the server kicked them for this very packet; the network-side rules above said yes)
            if (p == null ? check.equals("crash") || check.equals("spoof") : !g.skip(p, d, check)) g.alerts.flag(d, check, text, key.equals("sharp") || check.equals("timer") || check.equals("fastplace") || check.equals("phase") || check.equals("cheststeal") || check.equals("fastbreak") || check.equals("fakelag") || check.equals("autototem") ? Math.max(1, g.ci("checks." + check + ".alert-vl", 1)) : 1);
        });
    }

    private static boolean stale(PData d, long at) {
        return System.currentTimeMillis() - at > 1500 + 3L * Math.max(0, d.pingMax);
    }

    private boolean cancel(PacketReceiveEvent e, String check) {
        if (!g.cb("checks." + check + ".cancel", false)) return false;
        e.setCancelled(true);
        return true;
    }

    // ================================================================ network thread

    void send(PacketSendEvent e) {
        var t = e.getPacketType();
        learn(e, t);
        if (t == PacketType.Play.Server.SPAWN_ENTITY) {
            var w = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity(e);
            UUID id = e.getUser().getUUID();
            if (id == null || w.getEntityType() != com.github.retrooper.packetevents.protocol.entity.type.EntityTypes.END_CRYSTAL) return;
            S s = s(id);
            if (s.crystals.size() > 100) s.crystals.clear();
            s.crystals.put(w.getEntityId(), new long[]{System.nanoTime(), -1});
            if (g.sight != null) g.sight.ask(id);
            return;
        }
        if (t != PacketType.Play.Server.KEEP_ALIVE && t != PacketType.Play.Server.PLAYER_POSITION_AND_LOOK && t != PacketType.Play.Server.PLAYER_ROTATION
                && t != PacketType.Play.Server.RESPAWN && t != PacketType.Play.Server.JOIN_GAME) return;
        UUID id = e.getUser().getUUID();
        if (id == null) return;
        S s = s(id);
        if (t == PacketType.Play.Server.KEEP_ALIVE) {
            if (s.keepAlives.size() > 40) s.keepAlives.clear();
            s.keepAlives.put(new WrapperPlayServerKeepAlive(e).getId(), System.nanoTime());
            s.sawKeepAlive = true;
        } else if (t == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK) {
            int tp = new WrapperPlayServerPlayerPositionAndLook(e).getTeleportId();
            s.seenTeleportIds.add(tp);
            PData d = g.dataAsync(id);
            if (g.sight != null && d != null && d.nativeClient) {
                if (s.tpAfter.size() > 100) s.tpAfter.clear();
                s.tpAfter.put(tp, g.sight.pingAhead(id));
            }
            if (s.seenTeleportIds.size() > 400) s.seenTeleportIds.clear();
            s.teleportSentAt = System.currentTimeMillis();
        } else if (t == PacketType.Play.Server.PLAYER_ROTATION) s.lookAnswers++;
        else {
            s.lastInput = -1;
            fresh(s, System.currentTimeMillis());
        }
    }

    /** 3.4.3: remembers what this packet tells them, and which ping went out before it. */
    private void learn(PacketSendEvent e, com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon t) {
        boolean ask = t == PacketType.Play.Server.COOKIE_REQUEST;
        if (!ask && t != PacketType.Play.Server.SPAWN_ENTITY && t != PacketType.Play.Server.OPEN_WINDOW
                && t != PacketType.Play.Server.SET_SLOT && t != PacketType.Play.Server.WINDOW_ITEMS) return;
        UUID id = e.getUser().getUUID();
        PData d = id == null || g.sight == null ? null : g.dataAsync(id);
        if (d == null || !d.nativeClient && !(ask && d.midClient)) return;
        S s = s(id);
        if (ask) {
            var k = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCookieRequest(e).getKey();
            if (k.toString().equals(ASK.toString())) s.askAfter = g.sight.pingAhead(id);
        } else if (t == PacketType.Play.Server.SPAWN_ENTITY) {
            s.seen.sent(Seen.ENTITY | new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity(e).getEntityId() & 0xFFFFFFFFL, g.sight.lastPing(id));
        } else if (t == PacketType.Play.Server.OPEN_WINDOW) {
            long key = Seen.WINDOW | new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow(e).getContainerId();
            if (!s.seen.has(key)) s.seen.sent(key, g.sight.pingAhead(id));
        } else if (t == PacketType.Play.Server.SET_SLOT) {
            var w = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot(e);
            if (w.getWindowId() >= 0) s.seen.sent(items(w.getWindowId(), w.getStateId()), g.sight.lastPing(id));
        } else {
            var w = new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems(e);
            s.seen.sent(items(w.getWindowId(), w.getStateId()), g.sight.lastPing(id));
        }
    }

    void receive(PacketReceiveEvent e, PData d) {
        if (d.bedrock) return;
        S s = s(d.id);
        var t = e.getPacketType();
        ClientVersion v = e.getUser().getClientVersion();
        boolean ticks = v != null && v.isNewerThanOrEquals(ClientVersion.V_1_21_2);
        if (WrapperPlayClientPlayerFlying.isFlying(t)) {
            WrapperPlayClientPlayerFlying f = new WrapperPlayClientPlayerFlying(e);
            s.clientGround = f.isOnGround();
            var at = f.getLocation();
            if (f.hasPositionChanged() && !(Double.isFinite(at.getX()) && Double.isFinite(at.getY()) && Double.isFinite(at.getZ()))
                    || f.hasRotationChanged() && !(Float.isFinite(at.getYaw()) && Float.isFinite(at.getPitch()))) {
                crash(e, d, s, "a position that isn't a number");
                return;
            }
            if (s.teleportAnswers > 0) { // the one extra packet that answers a server teleport
                s.teleportAnswers--;
                return;
            }
            if (s.lookAnswers > 0 && !f.hasPositionChanged()) {
                s.lookAnswers--;
                return;
            }
            s.moves++;
            if (f.hasRotationChanged()) {
                s.looks[5][0] = f.getLocation().getYaw();
                s.looks[5][1] = f.getLocation().getPitch();
            }
            if (!ticks) look(d, s); // 3.4.4: older games send one of these a tick, as long as they move or turn
            if (ticks && d.nativeClient && s.moves % 20 == 0)
                strike(d, s, "spoof", "te", 2, 30_000, "stopped telling the server when its ticks end (every game since 1.21.2 does; hiding it dodges timer and packet checks)");
            if (ticks && s.tickEnds && s.moves > 1) {
                s.extraMoves++;
                if (s.extraMoves == 1) strike(d, s, "multimove", "", g.ci("checks.multimove.buffer", 3), 20_000,
                        "sent more than one movement in one game tick, " + g.ci("checks.multimove.buffer", 3) + " times in 20 s (the game sends one; packet criticals, mace and teleport hacks send several)");
                cancel(e, "multimove");
            }
            return;
        }
        if (t == PacketType.Play.Client.CLIENT_TICK_END) {
            tickEnd(d, s, ticks);
            return;
        }
        if (t == PacketType.Play.Client.TELEPORT_CONFIRM) {
            int id = new WrapperPlayClientTeleportConfirm(e).getTeleportId();
            s.teleportAnswers = 1;
            if (!s.seenTeleportIds.isEmpty() && !s.seenTeleportIds.contains(id) && s.teleportSentAt > 0 && stale(d, d.joinAt))
                strike(d, s, "spoof", "tp", 2, 60_000, "confirmed a teleport the server never sent (id " + id + ")");
            // 3.4.1: the game answers a ping and a teleport one after the other, in the order they came. No line can turn that around.
            Integer before = s.tpAfter.remove(id);
            if (before != null && d.nativeClient && g.sight != null && g.sight.waitsFor(d.id, before))
                strike(d, s, "pingspoof", "order", 2, 600_000, "answered a teleport while an older ping of ours was still open (it holds back its ping answers)");
            return;
        }
        if (t == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            s.slotChanges++;
            int slot = new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange(e).getSlot();
            if (slot < 0 || slot > 8) crash(e, d, s, "hotbar slot " + slot + " (there are 9)");
            if (s.acted) s.actedAfterSlot |= s.slotChanges >= 2;
            return;
        }
        if (t == PacketType.Play.Client.ATTACK || t == PacketType.Play.Client.INTERACT_ENTITY) {
            int target;
            boolean attack = true;
            if (t == PacketType.Play.Client.ATTACK) target = new WrapperPlayClientAttack(e).getEntityId();
            else {
                WrapperPlayClientInteractEntity w = new WrapperPlayClientInteractEntity(e);
                target = w.getEntityId();
                attack = w.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK;
            }
            if (s.slotChanges > 0) s.acted = true;
            if (g.sight != null && g.sight.isSelf(target, d.id)) {
                crash(e, d, s, (attack ? "a hit" : "a click") + " on themselves");
                return;
            }
            if (ticks) late(e, d, s, attack ? "a hit" : "a use");
            if (attack) {
                s.hitTick = s.tickNo;
                s.sinceHit = 0;
                if (s.tickEnds && s.moves == 0) {
                    s.hitNs = System.nanoTime();
                    s.hitGap = (s.hitNs - s.tickNs) / 1e6;
                }
            }
            if (attack && ticks && !s.crystals.isEmpty()) crystal(d, s, target);
            knew(d, s, Seen.ENTITY | target & 0xFFFFFFFFL, attack ? "hit something new" : "clicked something new");
            if (attack && ticks) {
                if (s.attackTarget != Integer.MIN_VALUE && s.attackTarget != target) {
                    strike(d, s, "multiaura", "tick", 2, 30_000, "hit two different targets in one game tick, twice in 30 s (the crosshair can only be on one)");
                    cancel(e, "multiaura");
                }
                s.attackTarget = target;
            }
            return;
        }
        if (t == PacketType.Play.Client.USE_ITEM) {
            if (s.slotChanges > 0) s.acted = true;
            if (ticks) late(e, d, s, "an item use");
            if (new WrapperPlayClientUseItem(e).getSequence() < 0) crash(e, d, s, "a negative action number");
            return;
        }
        if (t == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            if (s.slotChanges > 0) s.acted = true;
            if (ticks) late(e, d, s, "a block click");
            s.placed = true;
            if (new WrapperPlayClientPlayerBlockPlacement(e).getSequence() < 0) crash(e, d, s, "a negative action number");
            return;
        }
        if (t == PacketType.Play.Client.PLAYER_DIGGING) {
            digging(e, d, s, ticks);
            return;
        }
        if (t == PacketType.Play.Client.ENTITY_ACTION) {
            action(d, s, new WrapperPlayClientEntityAction(e).getAction());
            return;
        }
        if (t == PacketType.Play.Client.KEEP_ALIVE) {
            Long at = s.keepAlives.remove(new WrapperPlayClientKeepAlive(e).getId());
            if (at == null) {
                if (s.sawKeepAlive && stale(d, d.joinAt)) strike(d, s, "spoof", "ka", 1, 120_000, "answered a keep-alive the server never sent");
            } else keepAlive(d, s, at, (System.nanoTime() - at) / 1e6);
            return;
        }
        other(e, d, s, t);
    }

    /** 3.0.0: the game handles clicks before it moves the player, so nothing can be clicked between the move and the end of the tick. */
    private void late(PacketReceiveEvent e, PData d, S s, String what) {
        if (!s.tickEnds || s.moves == 0 || s.posted) return;
        s.posted = true;
        strike(d, s, "packetorder", "", g.ci("checks.packetorder.buffer", 4), 20_000,
                "sent " + what + " after that tick's movement, again and again (the game always clicks first, then moves; auras that hit \"post\" do this)");
        cancel(e, "packetorder");
    }

    /** 3.0.0 crystal aura: how many of their own ticks passed between seeing the crystal and hitting it. Nobody reacts in 50 ms, every time. */
    private void crystal(PData d, S s, int target) {
        long[] c = s.crystals.remove(target);
        if (c == null || g.sight == null) return;
        long took = c[1] < 0 ? 0 : s.tickNo - c[1];
        if (g.cb("checks.crystalaura.debug", false)) g.getLogger().info("[crystal] " + d.name + " " + took);
        s.crystalHits.addLast(took <= 1);
        int window = g.ci("checks.crystalaura.window", 10), need = g.ci("checks.crystalaura.quick", 8);
        while (s.crystalHits.size() > window) s.crystalHits.pollFirst();
        int quick = 0;
        for (boolean q : s.crystalHits) if (q) quick++;
        if (s.crystalHits.size() < window || quick < need) return;
        s.crystalHits.clear();
        strike(d, s, "crystalaura", "", 1, 60_000, "broke " + quick + " of " + window + " end crystals within a tick of seeing them (people need at least 3)");
    }

    /**
     * 3.0.0 flick back: silent and snap auras turn onto the target in one tick, hit, and are back where they looked
     * before within a tick or two. A hand needs several ticks each way and never lands back on the same spot.
     */
    private void flick(PData d, S s) {
        float[][] l = s.looks;
        if (s.lookN < 6 || s.sinceHit > 4) return;
        if (g.cb("checks.aimsnap.debug", false)) {
            StringBuilder b = new StringBuilder();
            for (int i = 1; i < 6; i++) b.append(String.format(Locale.ROOT, " %.1f/%d", angle(l[i - 1], l[i]), (s.lookNs[i] - s.lookNs[i - 1]) / 1_000_000L));
            g.getLogger().info("[snap] " + d.name + " hit " + s.sinceHit + " ago, degrees/ms:" + b + String.format(Locale.ROOT, " off %.1f %.1f %s", angle(l[1], l[4]), angle(l[2], l[4]), sharp(l, s.lookNs, s.sinceHit)));
        }
        if (sharp(l, s.lookNs, s.sinceHit)) strike(d, s, "aimsnap", "sharp", g.ci("checks.aimsnap.sharp-buffer", 3), 60_000,
                "jumped onto a target in one single tick, hit, and jumped back the next, with a calm hand before, between and after, " + g.ci("checks.aimsnap.sharp-buffer", 3) + " times in a minute");
        if (d.legacyClient || !s.tickEnds || s.lookN - s.flickN < 6) return;
        for (int back = 2; back <= 3; back++) { // l[5] = now, l[5-back] = before the jump
            float[] a = l[5 - back], b = l[6 - back], c = l[5];
            float out = angle(a, b), in = angle(l[4], c), left = angle(a, c);
            if (out < 20 || in < 20 || left > Math.max(2, out * 0.25)) continue;
            s.flickN = s.lookN;
            strike(d, s, "aimsnap", "back", g.ci("checks.aimsnap.back-buffer", 3), 30_000,
                    String.format(Locale.ROOT, "turned %.0f° onto a target in one tick, hit, and turned back to the same look within %d ticks, 3 times in 30 s", out, back));
            return;
        }
    }

    /**
     * 3.4.4: the same with the mouse still moving underneath: a silent aura adds its jump to what the hand does, so the look
     * comes back to where the hand is by then. What gives it away is the shape: calm, one tick of jump, calm, one tick back.
     * A game that stutters shows a quick turn as a jump too, so every one of those ticks has to have come in on time.
     */
    static boolean sharp(float[][] l, long[] ns, int sinceHit) {
        for (int back = 2; back <= 3; back++) { // l[4] = back again, l[a] = before the jump, l[5] = the tick after it all
            if (sinceHit < 1 || sinceHit > back) continue; // the hit belongs between the two jumps
            int a = 4 - back;
            float out = angle(l[a], l[a + 1]), in = angle(l[3], l[4]);
            if (out < 20 || in < 20 || angle(l[a], l[4]) > out * 0.4f) continue;
            // the fastest hands need 80-100 ms for such a turn, which shows in the ticks beside it
            float calm = out * 0.12f;
            if (angle(l[a - 1], l[a]) > calm || angle(l[4], l[5]) > calm) continue;
            if (back == 2 ? angle(l[0], l[1]) > calm : angle(l[2], l[3]) > out * 0.3f) continue;
            boolean onTime = true;
            for (int i = a; i <= 5; i++) onTime &= ns[i] - ns[i - 1] > 20_000_000L && ns[i] - ns[i - 1] < 95_000_000L;
            if (onTime) return true;
        }
        return false;
    }

    private void look(PData d, S s) {
        s.lookNs[5] = System.nanoTime();
        flick(d, s);
        for (int i = 0; i < 5; i++) {
            s.looks[i][0] = s.looks[i + 1][0];
            s.looks[i][1] = s.looks[i + 1][1];
            s.lookNs[i] = s.lookNs[i + 1];
        }
        s.lookN++;
        s.sinceHit++;
    }

    private static float angle(float[] a, float[] b) {
        float y = Math.abs(a[0] - b[0]) % 360;
        if (y > 180) y = 360 - y;
        return (float) Math.hypot(y, a[1] - b[1]);
    }

    private void other(PacketReceiveEvent e, PData d, S s, com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon t) {
        if (t == PacketType.Play.Client.PLAYER_INPUT) {
            var w = new WrapperPlayClientPlayerInput(e);
            int k = (w.isForward() ? 1 : 0) | (w.isBackward() ? 2 : 0) | (w.isLeft() ? 4 : 0) | (w.isRight() ? 8 : 0)
                    | (w.isJump() ? 16 : 0) | (w.isShift() ? 32 : 0) | (w.isSprint() ? 64 : 0);
            if (k == s.lastInput && d.nativeClient) strike(d, s, "spoof", "in", 3, 30_000, "sent the same keys twice in a row (the game only sends a change)");
            if (k != s.lastInput) s.inputTick = s.tickNo;
            if ((k & 31) != 0 && (s.lastInput <= 0 || (s.lastInput & 31) == 0)) s.heldTick = s.tickNo; // every key was up, now one is down
            s.lastInput = k;
        } else if (t == PacketType.Play.Client.PLAYER_ABILITIES) {
            if (new WrapperPlayClientPlayerAbilities(e).isFlying() && stale(d, s.flyOkAt)) {
                strike(d, s, "spoof", "fly", 1, 60_000, "said it is flying, but nothing allows this player to fly (creative flight hack)");
                cancel(e, "spoof");
            }
        } else if (t == PacketType.Play.Client.STEER_BOAT) {
            var w = new WrapperPlayClientSteerBoat(e);
            if ((w.isLeftPaddleTurning() || w.isRightPaddleTurning()) && stale(d, s.vehicleAt)) strike(d, s, "spoof", "boat", 2, 60_000, "paddled a boat without sitting in one");
        } else if (t == PacketType.Play.Client.SPECTATE) {
            if (stale(d, s.spectateAt)) strike(d, s, "spoof", "spec", 1, 60_000, "tried to teleport to someone like a spectator, but isn't one");
        } else if (t == PacketType.Play.Client.CLIENT_STATUS) {
            if (new WrapperPlayClientClientStatus(e).getAction() == WrapperPlayClientClientStatus.Action.PERFORM_RESPAWN && stale(d, s.deadAt))
                strike(d, s, "spoof", "resp", 2, 60_000, "asked to respawn while alive");
        } else if (t == PacketType.Play.Client.CREATIVE_INVENTORY_ACTION) {
            if (stale(d, s.creativeAt)) crash(e, d, s, "a creative item request in survival");
        } else if (t == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow w = new WrapperPlayClientClickWindow(e);
            knew(d, s, Seen.WINDOW | w.getWindowId(), "clicked in a window that had just opened");
            int state = w.getStateId().orElse(-1);
            if (state > 0) knew(d, s, items(w.getWindowId(), state), "clicked items it had just been shown");
            // opening any screen lets go of every key, so a real player can't click items with a movement key still down
            if (w.getButton() == 40 && w.getWindowClickType() == WrapperPlayClientClickWindow.WindowClickType.SWAP
                    && s.lastInput > 0 && (s.lastInput & 31) != 0 && s.tickNo - s.heldTick > 4 && s.tickEnds && d.nativeClient)
                strike(d, s, "autototem", "keys", 2, 60_000, "swapped something into the off hand from inside the inventory while walking, twice in a minute (the game lets go of every key when a screen opens)");
            if (w.getWindowId() == 0 && w.getWindowClickType() == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE
                    && s.lastInput > 0 && (s.lastInput & 31) != 0 && s.tickNo - s.heldTick > 4 && s.tickEnds && d.nativeClient)
                strike(d, s, "autototem", "wear", 2, 300_000, "shift-clicked something in their own inventory (how armour is put on) while walking, twice in 5 minutes (the game lets go of every key when a screen opens)");
            if (s.lastInput > 0 && (s.lastInput & 31) != 0 && s.tickNo - s.heldTick > 4 && s.tickEnds && d.nativeClient)
                strike(d, s, "inventorymove", "click", 3, 15_000, "moved items in an inventory with movement keys held down, 3 times (the game lets go of every key when a screen opens)");
            if (w.getWindowId() != 0 && s.tickEnds && w.getWindowClickType() == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE) steady(d, s, w.getSlot());
            String bad = click(w);
            if (bad != null) crash(e, d, s, bad);
        } else if (t == PacketType.Play.Client.CLOSE_WINDOW) {
            knew(d, s, Seen.WINDOW | new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow(e).getWindowId(), "closed a window that had just opened");
        } else if (t == PacketType.Play.Client.COOKIE_RESPONSE) {
            var k = new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCookieResponse(e).getKey();
            if (!k.toString().equals(ASK.toString())) return;
            int before = s.askAfter;
            s.askAfter = -1;
            s.askSentAt = 0;
            if (before >= 0 && g.sight != null && g.sight.waitsFor(d.id, before))
                strike(d, s, "pingspoof", "order", 2, 600_000, "answered our question while an older ping of ours was still open (it holds back its ping answers)");
        } else if (t == PacketType.Play.Client.NAME_ITEM) {
            String n = new WrapperPlayClientNameItem(e).getItemName();
            if (n != null && n.length() > 50) crash(e, d, s, "an anvil name of " + n.length() + " letters (the game stops at 50)");
        } else if (t == PacketType.Play.Client.EDIT_BOOK) {
            var w = new WrapperPlayClientEditBook(e);
            var pages = w.getPages();
            if (pages != null) {
                int longest = 0;
                for (String x : pages) longest = Math.max(longest, x == null ? 0 : x.length());
                if (pages.size() > 100 || longest > 1024) crash(e, d, s, "a book with " + pages.size() + " pages, up to " + longest + " letters each (the game stops at 100 and 1024)");
                else {
                    long wide = 0;
                    for (String x : pages) if (x != null) wide += x.chars().filter(c -> c >= 0xE000).count();
                    if (wide > 5000) crash(e, d, s, "a book stuffed with " + wide + " oversized letters");
                }
            }
        } else if (t == PacketType.Play.Client.TAB_COMPLETE) {
            String x = new WrapperPlayClientTabComplete(e).getText();
            if (x != null && x.length() > 512 && !s.operator) crash(e, d, s, "a command to complete with " + x.length() + " letters (chat stops at 256)");
        } else if (t == PacketType.Play.Client.SELECT_BUNDLE_ITEM) {
            int i = new WrapperPlayClientSelectBundleItem(e).getSelectedItemIndex();
            if (i < -1) crash(e, d, s, "bundle item " + i);
        } else if (t == PacketType.Play.Client.CLIENT_SETTINGS) {
            int vd = new WrapperPlayClientSettings(e).getViewDistance();
            if (vd < 2) crash(e, d, s, "a view distance of " + vd + " (the lowest setting is 2)");
        }
    }

    /**
     * 3.0.0 chest stealer with a "human" delay: item after item, always the same number of ticks apart. A hand has to
     * aim at every slot, so its gaps wander; dragging with shift held runs at one speed only along a row.
     */
    private void steady(PData d, S s, int slot) {
        long gap = s.tickNo - s.stealTick;
        s.stealTick = s.tickNo;
        if (slot == s.stealSlot || gap < 2 || gap > 8) {
            s.stealRun = 0;
        } else if (gap == s.stealGap) {
            if (++s.stealRun == g.ci("checks.cheststeal.steady-run", 11)) {
                s.stealRun = 0;
                strike(d, s, "cheststeal", "steady", 1, 60_000, "took 12 items out of a container, each exactly " + gap + " ticks after the last (a hand is never that even)");
            }
        } else s.stealRun = 1;
        s.stealGap = gap;
        s.stealSlot = slot;
    }

    /** Window clicks no screen can make, or null. */
    private static String click(WrapperPlayClientClickWindow w) {
        int slot = w.getSlot(), b = w.getButton();
        if (slot < 0 && slot != -999 && slot != -1) return "a click on slot " + slot;
        var ty = w.getWindowClickType();
        if (ty == null) return null;
        boolean ok = switch (ty) {
            case PICKUP, QUICK_MOVE, THROW -> b == 0 || b == 1;
            case SWAP -> b >= 0 && b <= 8 || b == 40;
            case QUICK_CRAFT -> b >= 0 && b <= 10 && b != 3 && b != 7;
            default -> true;
        };
        return ok ? null : "a " + ty.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " click with button " + b;
    }

    /** These are dropped when checks.crash.cancel is on; Paper already refuses most of them. */
    private void crash(PacketReceiveEvent e, PData d, S s, String what) {
        strike(d, s, "crash", "", 1, 10_000, "sent " + what + ": only a hack client sends that");
        cancel(e, "crash");
    }

    private void digging(PacketReceiveEvent e, PData d, S s, boolean ticks) {
        WrapperPlayClientPlayerDigging w = new WrapperPlayClientPlayerDigging(e);
        DiggingAction a = w.getAction();
        var b = w.getBlockPosition();
        if (w.getSequence() < 0) crash(e, d, s, "a negative action number");
        if (b == null) return;
        long key = b.getSerializedPosition();
        if (a == DiggingAction.START_DIGGING) {
            if (ticks && s.digs > 0 && key != s.lastDigPos && s.digs++ >= 1 && !d.creativeOrSpectator) {
                strike(d, s, "multibreak", "tick", 2, 20_000, "started breaking more than one block in one game tick (nuker; the crosshair can only be on one)");
                cancel(e, "multibreak");
            }
            if (s.digs == 0) s.digs = 1;
            // after a block breaks, a held button waits 5 ticks before the next one; only a fresh click can start sooner
            if (ticks && s.tickEnds && d.nativeClient && !d.creativeOrSpectator && s.digEnd > 0 && key != s.digStarted) {
                s.noWait = s.tickNo - s.digEnd <= 1 ? s.noWait + 1 : 0;
                s.digEnd = 0;
                if (s.noWait >= g.ci("checks.fastbreak.no-wait", 8)) {
                    strike(d, s, "fastbreak", "wait", 1, 60_000, "started the next block within a tick of the last one, " + s.noWait + " times in a row (the game waits 5 ticks)");
                    s.noWait = 0;
                }
            }
            s.lastDigPos = key;
            s.digStarted = key;
            s.digTick = s.tickNo;
        } else if (a == DiggingAction.FINISHED_DIGGING) {
            if (ticks && s.tickEnds && d.nativeClient && key == s.digStarted) {
                s.finTicks = (int) Math.min(100_000, s.tickNo - s.digTick);
                s.finKey = key;
                s.digEnd = s.tickNo;
            }
            if (d.nativeClient && s.digStarted != Long.MIN_VALUE && key != s.digStarted && !d.creativeOrSpectator)
                strike(d, s, "multibreak", "fin", 3, 30_000, "finished breaking a block it never started on (packet mining)");
        } else if (a == DiggingAction.RELEASE_USE_ITEM) {
            if (d.nativeClient && (b.getX() != 0 || b.getY() != 0 || b.getZ() != 0 || w.getBlockFaceId() != 0))
                strike(d, s, "spoof", "rel", 2, 60_000, "let go of an item with a block position attached (the game always sends zeros)");
        }
    }

    private void action(PData d, S s, WrapperPlayClientEntityAction.Action a) {
        switch (a) {
            case LEAVE_BED -> {
                if (stale(d, s.sleepAt)) strike(d, s, "spoof", "bed", 2, 60_000, "left a bed without being in one");
            }
            case START_JUMPING_WITH_HORSE -> {
                if (stale(d, s.vehicleAt)) strike(d, s, "spoof", "horse", 2, 60_000, "jumped with a horse without riding one");
            }
            case START_FLYING_WITH_ELYTRA -> {
                String why = null;
                if (s.clientGround) why = "while standing on the ground";
                else if (stale(d, s.gliderAt)) why = "without an elytra";
                else if (System.currentTimeMillis() - s.levitateAt < 50 && d.ping < 50) why = "while levitating";
                if (why != null) strike(d, s, "elytra", "start", 3, 30_000, "started gliding " + why + " (the game refuses that)");
            }
            default -> {
            }
        }
    }

    private void tickEnd(PData d, S s, boolean ticks) {
        if (s.actedAfterSlot && d.nativeClient)
            strike(d, s, "slotswap", "", g.ci("checks.slotswap.buffer", 3), 60_000, "switched slot, used it and switched back in one game tick (attribute swap / silent pot; the game sends one switch a tick)");
        s.tickEnds = true;
        if (!s.crystals.isEmpty() && g.sight != null) {
            long seen = g.sight.clockNs(d.id);
            for (long[] c : s.crystals.values()) if (c[1] < 0 && c[0] <= seen) c[1] = s.tickNo;
        }
        if (ticks) look(d, s); // for older games ViaVersion makes these up on a clock of its own
        s.tickNo++;
        // holding the use key clicks every 4th tick, and a hand that clicks 20 times a second misses ticks and doubles others
        s.placeRun = s.placed ? s.placeRun + 1 : 0;
        s.placed = false;
        if (s.placeRun == 15) {
            s.placeRun = 0;
            strike(d, s, "fastplace", "run", g.ci("checks.fastplace.run-buffer", 2), 20_000, "clicked blocks in every single game tick, 15 ticks in a row, twice (holding the key does it every 4th tick)");
        }
        s.posted = false;
        s.moves = s.extraMoves = s.slotChanges = s.digs = 0;
        s.acted = s.actedAfterSlot = false;
        s.attackTarget = Integer.MIN_VALUE;
        // slow timer: the client's own ticks, evenly further apart than 50 ms (a slow PC is uneven, a timer isn't)
        long now = System.nanoTime();
        double gap = s.tickNs == 0 ? 0 : (now - s.tickNs) / 1e6;
        if (s.hitNs != 0) {
            // the game sends a hit right before that tick's movement; an aura that hits at the end of its tick sends it
            // right after the last tick closed and then goes quiet for almost a whole tick
            double before = (now - s.hitNs) / 1e6;
            s.hitNs = 0;
            if (gap > 25 && gap < 120) {
                s.hitsSeen++;
                if (s.hitGap < 6 && before > gap * 0.7) s.hitsEarly++;
            }
            if (s.hitsSeen >= 8) {
                if (s.hitsEarly >= 7 && d.nativeClient) strike(d, s, "packetorder", "end", 1, 60_000, s.hitsEarly + " of " + s.hitsSeen + " hits were sent at the end of a tick instead of the start (the game always hits first, then moves; \"post\" auras do this)");
                s.hitsSeen = s.hitsEarly = 0;
            }
        }
        s.tickNs = now;
        clock(d, s, now, gap);
        if (gap > 1000) s.longGapNs = now;
        if (g.sight != null && d.nativeClient && s.tickNo % 100 == 0) {
            if (now - s.longGapNs > 12_000_000_000L && g.sight.unansweredMs(d.id) > 10_000)
                strike(d, s, "pingspoof", "silent", 2, 60_000, "plays on normally but has not answered our pings for over 10 seconds (hides its lag and knockback from anti-cheats)");
            // answers arrive in order over the game's connection, so several gaps in one go are as sure as a repeat
            for (int k = Math.min(3, (g.sight.takeSkipped(d.id) + 2) / 3); k > 0; k--) strike(d, s, "pingspoof", "skip", 3, 60_000, "threw away some of our pings and answered later ones (the game answers every ping, in order)");
        }
        bursts(d, s, gap);
        if (gap <= 0 || gap > 400) {
            s.gapN = 0;
            return;
        }
        s.gaps[s.gapN++] = gap;
        if (s.gapN < s.gaps.length) return;
        double[] x = s.gaps.clone();
        s.gapN = 0;
        java.util.Arrays.sort(x);
        // a slow PC still runs 20 ticks a second (it does several per frame), so a steady shortage without one long freeze is the game itself running slow
        double sum = 0;
        for (double v : x) sum += v;
        double p50 = sum / x.length;
        if (p50 > g.cd("checks.slowtimer.min-gap-ms", 54) && x[x.length - 1] < 250 && !g.lagging() && !oddRate)
            strike(d, s, "slowtimer", "", g.ci("checks.slowtimer.buffer", 2), 90_000,
                    String.format(Locale.ROOT, "ran the game steadily at %.1f ticks a second instead of 20 (slow timer)", 1000 / p50));
    }

    /**
     * 3.0.0 fake lag: ticks held back and let go in packs of the same size, over and over. Bad internet also bunches
     * ticks up, but its packs are never all the same size with nothing arriving in between.
     */
    private void bursts(PData d, S s, double gap) {
        if (gap < 10) {
            s.pack++;
            return;
        }
        int size = s.pack + 1, last = s.lastPack;
        s.pack = 0;
        s.lastPack = size;
        if (gap < 180 || size < 5 || Math.abs(size - last) > 1) {
            s.packs = 0;
            return;
        }
        if (++s.packs < g.ci("checks.fakelag.same-packs", 10)) return;
        s.packs = 0;
        if (d.nativeClient && !g.lagging()) strike(d, s, "fakelag", "packs", 1, 60_000,
                "held back " + size + " ticks at a time and sent them at once, " + g.ci("checks.fakelag.same-packs", 10) + " times in a row (fake lag / blink; real lag is never that regular)");
    }

    /**
     * 3.0.0 timer: 1.21.2+ clients close every tick, moving or not. Add 50 ms for each and their clock may never get ahead
     * of ours. A client that froze catches up in one burst, which only brings its clock back to now.
     */
    private void clock(PData d, S s, long now, double gap) {
        if (gap > 90 || s.clock == 0) {
            // 3.2.0: a game at 10 FPS runs its ticks in pairs, every 100 ms, on and on: that is slow drawing, not a frozen line
            s.slowN = gap < 170 && Math.abs(gap - s.slowGap) < 15 ? s.slowN + 1 : 0;
            s.slowGap = gap;
            if (s.slowN < 10) s.stallNs = now;
        }
        if (s.clock == 0) s.clock = now;
        s.clock += 50_000_000L;
        if (g.sight != null && now - s.stallNs > 1_500_000_000L) s.clock = Math.max(s.clock, g.sight.clockNs(d.id) - 120_000_000L); // ticks a slow client dropped can't be saved up
        if (s.clock <= now + 25_000_000L) return;
        s.clock -= 50_000_000L;
        if (d.nativeClient && now - s.stallNs > 1_500_000_000L && !g.lagging() && !oddRate)
            strike(d, s, "timer", "clock", g.ci("checks.timer.exact-buffer", 10), 40_000, "ran their game faster than 20 ticks a second (10 ticks too many in 40 s)");
    }

    /**
     * 3.4.0: the same clock for older clients, which don't close their ticks. A movement packet is at least one tick, a player
     * standing still sends fewer, so counting them can only run late. Needs pings the game itself answers.
     */
    void olderClock(PData d, long now) {
        if (d.nativeClient || d.bedrock || d.inVehicle || d.fakePong() || g.sight == null || g.sight.clockNs(d.id) == 0) return;
        S s = s(d.id);
        double gap = s.oldNs == 0 ? 0 : (now - s.oldNs) / 1e6;
        s.oldNs = now;
        if (gap > 200) s.oldStall = now;
        if (s.oldClock == 0) s.oldClock = now;
        s.oldClock = Math.max(s.oldClock + 50_000_000L, g.sight.clockNs(d.id) - 120_000_000L);
        if (s.oldClock <= now + 30_000_000L) return;
        s.oldClock -= 50_000_000L;
        if (!g.lagging() && !oddRate && now - s.oldStall > 500_000_000L)
            strike(d, s, "timer", "old", g.ci("checks.timer.exact-buffer", 10) + 2, 40_000, "ran their game faster than 20 ticks a second (12 ticks too many in 40 s)");
    }

    /** That movement packet was an answer to the server or a copy, not a tick. */
    void notATick(PData d) {
        S s = s(d.id);
        if (s.oldClock != 0) s.oldClock -= 50_000_000L;
    }

    /**
     * Keep-alive ping against the ping of our own per-tick pings: a ping spoof usually delays only one of them.
     * 3.4.1: only against pings sent within 1.5 s of that keep-alive. Before, a slow average was used, and a line that had just
     * become faster or slower looked like a spoof for half a minute.
     */
    private void keepAlive(PData d, S s, long at, double ms) {
        if (g.sight == null || d.fakePong() || d.unstable(System.currentTimeMillis(), 10_000)) {
            s.pings.clear();
            s.kaOpen.clear();
            return;
        }
        s.kaOpen.addLast(new double[]{at, ms});
        while (s.kaOpen.size() > 60) s.kaOpen.pollFirst();
        while (!s.kaOpen.isEmpty()) {
            double[] k = s.kaOpen.peekFirst(), r = g.sight.rttAround(d.id, (long) k[0]);
            if (r != null && r.length == 0) return; // its neighbours are still on their way
            s.kaOpen.pollFirst();
            if (r == null) {
                s.pings.clear();
                continue;
            }
            s.pings.addLast(new double[]{k[1] - r[1], r[0] - k[1], k[1], r[0]});
            while (s.pings.size() > 4) s.pings.pollFirst();
            if (s.pings.size() < 3) continue;
            double slow = Double.MAX_VALUE, held = Double.MAX_VALUE;
            for (double[] x : s.pings) {
                slow = Math.min(slow, x[0]);
                held = Math.min(held, x[1]);
            }
            if (held > 300 && d.nativeClient)
                strike(d, s, "pingspoof", "held", 1, 60_000, String.format(Locale.ROOT, "answers keep-alives in %.0f ms but holds our own pings back for %.0f ms (lag abuse: old positions and late knockback)", k[1], r[0]));
            if (slow > g.cd("checks.pingspoof.min-ms", 150))
                strike(d, s, "pingspoof", "", 1, 60_000, String.format(Locale.ROOT, "shows %.0f ms of ping but answers our own pings in %.0f ms (ping spoof)", k[1], r[1]));
        }
    }

    // ================================================================ blocks (main thread)

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || !g.ownPlace(p) || p.getGameMode() == GameMode.CREATIVE || g.skip(p, d, "airplace")) return;
        Block b = e.getBlockPlaced();
        if (!b.equals(e.getBlockAgainst()) || !e.getBlockReplacedState().getType().isAir()) return;
        // a block the server refused (they still stood there, say) is on their screen until the answer is back, and they build on it
        S st = s(d.id);
        Long ghost = st.ghosts.get(b.getBlockKey());
        if (ghost != null && System.currentTimeMillis() - ghost < 1000 + 3L * d.pingMax) return;
        // clicking blocks that somebody else (or a plugin) just removed looks the same until the news arrives, so it has to
        // keep happening for longer than any news takes
        ArrayDeque<Long> q = st.airPlaces;
        long now = System.currentTimeMillis();
        q.addLast(now);
        while (now - q.peekFirst() > 20_000) q.pollFirst();
        if (q.size() >= g.ci("checks.airplace.buffer", 4) && now - q.peekFirst() > 1500 + 2L * d.pingMax) {
            q.clear();
            g.alerts.flag(d, "airplace", "placed " + b.getType().name().toLowerCase(Locale.ROOT) + " against thin air (the game needs a block to click)", 1);
        }
        if (g.cb("checks.airplace.cancel", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickBlock(PlayerInteractEvent e) {
        if (e.getClickedBlock() == null || e.getAction() == Action.PHYSICAL) return;
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d != null && e.getAction() == Action.RIGHT_CLICK_BLOCK && e.isBlockInHand()) { // where they now see a block of their own
            var gh = s(d.id).ghosts;
            long now = System.currentTimeMillis(), keep = 1000 + 3L * d.pingMax;
            Block on = e.getClickedBlock();
            Long from = gh.get(on.getBlockKey());
            if (!on.getType().isAir() || from != null && now - from < keep) {
                if (gh.size() > 60) gh.values().removeIf(t -> now - t > keep);
                gh.put(on.getRelative(e.getBlockFace()).getBlockKey(), now);
            }
        }
        if (d == null || p.getGameMode() == GameMode.CREATIVE || p.isInsideVehicle() || g.skip(p, d, "badface")) return;
        Block b = e.getClickedBlock();
        if (!b.getType().isOccluding()) return; // full cubes only: other shapes have faces inside the block
        BlockFace f = e.getBlockFace();
        Location l = p.getLocation();
        double tol = 0.12 + Math.min(0.6, d.kLastH * 2);
        double lo = l.getY() + 0.35, hi = l.getY() + p.getEyeHeight(true) + 0.12 + Math.abs(d.lastDy) * 2; // any pose
        if (p.getPose() == org.bukkit.entity.Pose.STANDING || p.getPose() == org.bukkit.entity.Pose.SNEAKING) lo = l.getY() + 1.2 - Math.abs(d.lastDy) * 2;
        double x = l.getX(), z = l.getZ();
        boolean hidden = switch (f) {
            case UP -> hi < b.getY() + 1 - 0.05;
            case DOWN -> lo > b.getY() + 0.05;
            case EAST -> x < b.getX() + 1 - tol;
            case WEST -> x > b.getX() + tol;
            case SOUTH -> z < b.getZ() + 1 - tol;
            case NORTH -> z > b.getZ() + tol;
            default -> false;
        };
        if (!hidden) return;
        String what = e.getAction() == Action.LEFT_CLICK_BLOCK ? "hit" : "used";
        if (d.buffer("badface", System.currentTimeMillis()) >= g.ci("checks.badface.buffer", 4)) {
            d.resetBuffer("badface");
            g.alerts.flag(d, "badface", what + " the " + f.name().toLowerCase(Locale.ROOT) + " side of a block that faces away from them (can't be seen or clicked from there)", 1);
        }
        if (g.cb("checks.badface.cancel", false)) e.setCancelled(true);
    }

    // ================================================================ vehicles (main thread)

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVehicle(VehicleMoveEvent e) {
        Entity v = e.getVehicle();
        if (v.getPassengers().isEmpty() || !(v.getPassengers().get(0) instanceof Player p)) return;
        ride(p, v, e.getFrom(), e.getTo());
    }

    private void ride(Player p, Entity v, Location from, Location to) {
        PData d = g.data(p);
        if (d == null || g.skip(p, d, "vehicle")) return;
        S s = s(d.id);
        long now = System.currentTimeMillis();
        double dy = to.getY() - from.getY();
        if (Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ()) > 20 || Math.abs(dy) > 10 || now - d.vehicleAt < 1000 && d.vehicleAt > 0) return;
        World w = to.getWorld();
        var box = v.getBoundingBox();
        boolean near = false, water = false;
        for (int x = (int) Math.floor(box.getMinX() - 0.1); x <= Math.floor(box.getMaxX() + 0.1); x++)
            for (int z = (int) Math.floor(box.getMinZ() - 0.1); z <= Math.floor(box.getMaxZ() + 0.1); z++)
                for (int y = (int) Math.floor(Math.min(from.getY(), to.getY()) - 1.1); y <= Math.floor(box.getMaxY()); y++) {
                    if (!w.isChunkLoaded(x >> 4, z >> 4)) return;
                    Block b = w.getBlockAt(x, y, z);
                    Material m = b.getType();
                    if (m.isAir()) continue;
                    if (m == Material.WATER || m == Material.BUBBLE_COLUMN || m == Material.LAVA || m == Material.KELP || m == Material.SEAGRASS
                            || m == Material.TALL_SEAGRASS || b.getBlockData() instanceof org.bukkit.block.data.Waterlogged wl && wl.isWaterlogged()) water = true;
                    if (m.name().endsWith("ICE")) s.iceAt = now;
                    near = true;
                }
        if (v instanceof Boat) {
            boolean air = !near && !water;
            s.boatAir = air ? s.boatAir + 1 : 0;
            // in the air a boat falls faster every tick, so after half a second it must be going down
            if (s.boatAir >= 10 && dy > -0.12) {
                if (++s.boatRise >= g.ci("checks.vehicle.ticks", 8)) {
                    s.boatRise = 0;
                    g.alerts.flag(d, "vehicle", "boat stayed up in the air for " + s.boatAir + " ticks (" + f2(dy) + " up/down; boats fall)", 1);
                }
            } else if (!air) s.boatRise = 0;
        } else if (v instanceof AbstractHorse || v instanceof org.bukkit.entity.Pig) {
            boolean air = !near && !water;
            s.horseAir = air ? s.horseAir + 1 : 0;
            if (s.horseAir >= 30 && dy > -0.1) {
                if (++s.boatRise >= g.ci("checks.vehicle.ticks", 8)) {
                    s.boatRise = 0;
                    g.alerts.flag(d, "vehicle", v.getType().name().toLowerCase(Locale.ROOT) + " stayed up in the air for " + s.horseAir + " ticks", 1);
                }
            } else if (!air) s.boatRise = 0;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHorse(io.papermc.paper.event.entity.EntityMoveEvent e) {
        if (!(e.getEntity() instanceof AbstractHorse) && !(e.getEntity() instanceof org.bukkit.entity.Pig)) return;
        if (e.getEntity().getPassengers().isEmpty() || !(e.getEntity().getPassengers().get(0) instanceof Player p)) return;
        ride(p, e.getEntity(), e.getFrom(), e.getTo());
    }
}
