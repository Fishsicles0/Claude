package com.evaderaid.guard;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.9.0: what each player's own screen shows (the "client view").
 * <p>
 * Every position the server sends a player about another player is kept, and a ping goes out once per tick after
 * those packets. When the ping comes back we know the client had them, and from then on we step the same 3-tick
 * smoothing the game uses, so we know where the enemy was drawn on that player's screen, tick by tick.
 * Packets still on their way (sent, not answered yet) count as possible too, one smoothing step in. The idea is the
 * one Grim, CultAC, Shard and Artemis use for reach; this is our own code.
 * <p>
 * Used for:
 * <ul>
 *   <li><b>reach</b>: distance from the eye to the nearest place the enemy could have been drawn. Vanilla allows
 *   3.0 blocks, so the limit can be 3.0 plus a few hundredths instead of the old ping guesswork.</li>
 *   <li><b>hitbox</b>: the look at the hit has to cross one of those boxes.</li>
 *   <li><b>aimtrack</b>: aim that reacts to the enemy's sudden moves with no human delay (aim assist, aim bots).</li>
 * </ul>
 * Everything runs on the player's own network thread, apart from the once-a-tick ping on the main thread.
 */
final class Sight implements org.bukkit.event.Listener {
    private final EvadeGuard g;
    private final Map<UUID, V> views = new ConcurrentHashMap<>();
    private final Map<Integer, UUID> playerIds = new ConcurrentHashMap<>(); // entity id -> player, for every online player

    /** 3.2.0: living mobs by entity id, with the size they had when last looked at on the main thread. */
    private static final class Mob {
        final org.bukkit.entity.LivingEntity ent;
        final String type;
        volatile float half, high;
        volatile long movedAt; // got on or off something, or changed size: the client may place or draw it differently for a moment

        Mob(org.bukkit.entity.LivingEntity ent) {
            this.ent = ent;
            type = ent.getType().getKey().getKey();
            half = (float) ent.getWidth() / 2;
            high = (float) ent.getHeight();
        }
    }

    private final Map<Integer, Mob> mobs = new ConcurrentHashMap<>();
    private volatile boolean mobsOn;

    Sight(EvadeGuard g) {
        this.g = g;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, g);
        for (Player p : Bukkit.getOnlinePlayers()) playerIds.put(p.getEntityId(), p.getUniqueId());
        for (var w : Bukkit.getWorlds()) for (var le : w.getLivingEntities()) addMob(le);
    }

    // ================================================================ mobs (3.2.0)

    private void addMob(org.bukkit.entity.Entity e) {
        if (!(e instanceof org.bukkit.entity.LivingEntity le) || e instanceof Player) return;
        switch (e.getType()) {
            // drawn or picked in another way than "a box at the smoothed position": parts, shells, markers, swimming on the client
            case ARMOR_STAND, ENDER_DRAGON, SHULKER, SQUID, GLOW_SQUID -> { }
            default -> mobs.put(e.getEntityId(), new Mob(le));
        }
    }

    @org.bukkit.event.EventHandler
    public void onAdd(com.destroystokyo.paper.event.entity.EntityAddToWorldEvent e) {
        addMob(e.getEntity());
    }

    @org.bukkit.event.EventHandler
    public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent e) {
        mobs.remove(e.getEntity().getEntityId());
    }

    @org.bukkit.event.EventHandler
    public void onMount(org.bukkit.event.entity.EntityMountEvent e) {
        rode(e.getEntity());
        rode(e.getMount());
    }

    @org.bukkit.event.EventHandler
    public void onDismount(org.bukkit.event.entity.EntityDismountEvent e) {
        rode(e.getEntity());
        rode(e.getDismounted());
    }

    private void rode(org.bukkit.entity.Entity e) {
        Mob m = mobs.get(e.getEntityId());
        if (m != null) m.movedAt = System.currentTimeMillis();
    }

    /** Main thread: is what the network thread assumed about this mob still true? */
    private boolean fair(Mob m) {
        long now = System.currentTimeMillis();
        float half = (float) m.ent.getWidth() / 2, high = (float) m.ent.getHeight();
        if (Math.abs(half - m.half) > 0.001 || Math.abs(high - m.high) > 0.001) {
            m.half = half;
            m.high = high;
            m.movedAt = now;
        }
        return now - m.movedAt > 5000 && m.ent.getVehicle() == null && m.ent.getPassengers().isEmpty();
    }

    /** A hit on a mob that looked wrong. The mob is looked at on the main thread before it counts. */
    private void mobHit(PData d, V v, Mob m, double miss, double reach) {
        double range = d.reachRange > 0 ? d.reachRange : 3.0;
        long now = System.currentTimeMillis();
        boolean off = miss > g.cd("checks.hitbox.mob-miss", 0.04);
        boolean far = !off && reach > range + g.cd("checks.reach.mob-tolerance", 0.05) && (reach > range + 0.25 || v.peak < v.rtt + 250 || now - v.peakAt > 3000);
        if (!off && !far) return;
        String check = off ? "hitbox" : "reach";
        if (!g.packetCheck(d, check)) return;
        Bukkit.getScheduler().runTask(g, () -> {
            if (!fair(m)) return;
            ArrayDeque<Long> q = off ? v.mobMiss : v.mobReach;
            long keep = off ? 30_000 : 120_000;
            q.addLast(now);
            while (!q.isEmpty() && now - q.peekFirst() > keep) q.pollFirst();
            if (q.size() < g.ci("checks." + check + ".mob-buffer", 4)) return;
            int n = q.size();
            q.clear();
            String what = m.ent.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
            flag(d, check, off
                    ? String.format(Locale.ROOT, "%d hits on mobs in 30 s where their crosshair passed %s, on their own screen in that very tick (last: %s)", n,
                            miss > 8 ? "nowhere near" : String.format(Locale.ROOT, "%.2f blocks beside", miss), what)
                    : String.format(Locale.ROOT, "%d hits on mobs in 2 minutes from past %.1f blocks, the last from %.2f, along their look in that very tick (last: %s)", n, range, reach, what), false);
        });
    }

    /** 3.0.0: round trip of our own pings in ms (smoothed), or -1 when there is no fresh one. */
    double rttMs(UUID id) {
        V v = views.get(id);
        return v == null || System.currentTimeMillis() - v.rttAt > 5000 ? -1 : v.rtt;
    }

    boolean isPlayer(int entity) {
        return playerIds.containsKey(entity);
    }

    /** Sends this viewer a ping at the end of this tick, so we know when they saw what was sent before it. */
    void ask(UUID id) {
        V v = views.get(id);
        if (v != null) v.dirty = true;
    }

    /** How far behind this player's screen can have been in the last seconds, in ms: their slowest recent answer, or the one still open. */
    double behindMs(UUID id) {
        V v = views.get(id);
        if (v == null) return 0;
        return Math.max(unansweredMs(id), System.currentTimeMillis() - v.peakAt < 3000 ? v.peak : 0);
    }

    boolean isSelf(int entityId, UUID id) {
        return id.equals(playerIds.get(entityId));
    }

    /** 3.4.1: {fastest, slowest} answer to our pings sent within 1.5 s of that moment. Null: none on both sides; empty: too early to say. */
    double[] rttAround(UUID id, long ns) {
        V v = views.get(id);
        if (v == null) return null;
        double lo = Double.MAX_VALUE, hi = -1;
        boolean before = false, after = false, closed = false;
        synchronized (v.answered) {
            for (double[] a : v.answered) {
                double off = (a[0] - ns) / 1e6;
                if (off > 1500) { closed = true; break; }
                if (off < -1500) continue;
                if (off <= 0) before = true;
                else after = true;
                lo = Math.min(lo, a[1]);
                hi = Math.max(hi, a[1]);
            }
        }
        if (!closed) return new double[0];
        return before && after ? new double[]{lo, hi} : null;
    }

    /** 3.4.1: one ping right now, ahead of the packet that is being sent (their network thread). Its id, or -1 before the first normal one. */
    int pingAhead(UUID id) {
        V v = views.get(id);
        if (v == null || v.user == null || v.lastPid < 0 || !on() || g.packetHook() == null) return -1;
        ping(v);
        return v.lastPid;
    }

    /** 3.4.3: our newest ping to them, -1 before the first. */
    int lastPing(UUID id) {
        V v = views.get(id);
        return v == null ? -1 : v.lastPid;
    }

    /** 3.4.1: they haven't answered that ping yet. */
    boolean waitsFor(UUID id, int pid) {
        V v = views.get(id);
        return v != null && pid >= 0 && v.myPings.contains(pid);
    }

    /** Pings answered out of turn since the last call (they skipped older ones). */
    int takeSkipped(UUID id) {
        V v = views.get(id);
        if (v == null) return 0;
        int n = v.skipped;
        v.skipped = 0;
        return n;
    }

    /** Age in ms of the oldest ping they have not answered, 0 when there is none. */
    double unansweredMs(UUID id) {
        V v = views.get(id);
        if (v == null) return 0;
        long[] old = v.open.peekFirst(); // 3.4.1: kept in order; looking through all of them was the slowest part of EvadeAC's tick
        return old == null ? 0 : (System.nanoTime() - old[1]) / 1e6;
    }

    long clockNs(UUID id) {
        V v = views.get(id);
        return v == null ? 0 : v.clock;
    }

    void stop() {
        org.bukkit.event.HandlerList.unregisterAll(this);
        views.clear();
        mobs.clear();
    }

    void join(Player p) {
        playerIds.put(p.getEntityId(), p.getUniqueId());
    }

    /** 3.1.0: a packet still on its way when somebody leaves makes their entry again; those are cleared now and then. */
    void prune(java.util.function.Predicate<UUID> gone) {
        views.keySet().removeIf(gone);
    }

    void quit(Player p) {
        playerIds.remove(p.getEntityId());
        views.remove(p.getUniqueId());
    }

    boolean on() {
        return g.sightOn;
    }

    // ================================================================ state

    /** One enemy as one viewer sees it. */
    static final class E {
        double sx, sy, sz;          // newest position the server sent (relative moves add up on this)
        boolean known;
        final ArrayDeque<double[]> sent = new ArrayDeque<>(); // x, y, z, ping id (-1 = no ping after it yet)
        double tx, ty, tz;          // smoothing target the client has
        double rx, ry, rz;          // where it is drawn after the last client tick
        int steps;
        int still;                  // ticks since it last moved on screen
        boolean mob;
        String type;                // what the spawn packet called it: a disguise plugin shows another mob than the real one
        final double[][] hist = new double[6][3]; // drawn position after each of the last client ticks
        int histN;
        boolean confirmedOnce;
        long changedAt;             // wall ms of the last target change the client took
    }

    /** One viewer. */
    static final class V {
        User user;
        final Map<Integer, E> ents = new HashMap<>();
        final Set<Integer> myPings = ConcurrentHashMap.newKeySet();
        final Map<Integer, Long> pingAt = new ConcurrentHashMap<>(); // 3.0.0: when each of our pings left
        final java.util.concurrent.ConcurrentLinkedDeque<long[]> open = new java.util.concurrent.ConcurrentLinkedDeque<>(); // 3.4.1: the same {id, sent at}, oldest first
        volatile double rtt = -1;
        volatile int skipped;
        volatile int lastPid = -1; // 3.4.1: the newest ping sent
        final ArrayDeque<double[]> answered = new ArrayDeque<>(); // 3.4.1: {sent at (ns), took ms}, in order
        volatile double peak; // slowest answer of the last 3 s: a frozen line delivers everything at once afterwards
        volatile long peakAt;
        volatile long clock; // when we sent the newest ping they answered: their game can't be further behind than that
        volatile long rttAt;
        int idle;
        volatile boolean dirty;
        long ticks;
        // own positions from movement packets (eye = feet + height)
        double px, py, pz, ppx, ppy, ppz;
        boolean hasPos;
        float yaw, pitch, pyaw, ppitch;
        boolean hasRot;
        // pending exact hitbox judgement: target id, set at the attack, judged on the next rotation
        double[] start; // own position when this tick began
        boolean onIt, hitNow;
        long onSince;
        final int[] react = new int[12]; // ticks from "could hit" to "hit"
        int reactN, early, swingsAtStart;
        long reactAt;
        int exTarget = -1; // 3.0.0 exact hit test
        double[] exEye, exBox, exNext, exPrev;
        final List<double[][]> exOther = new ArrayList<>(4); // 3.1.0: every place another player near the line may have been drawn
        final ArrayDeque<Long> exThrough = new ArrayDeque<>();
        float lockYaw = Float.NaN; // look at the end of the last tick
        final boolean[] locked = new boolean[24];
        int lockN;
        int lockTarget = -1; // the player or mob they hit last
        long lockUntil;
        int moving; // 3.4.0: movement packets in a row that each moved: 1.9-1.21.1 send one every tick then, so no tick is hidden
        boolean flew, exSteady; int held; // 3.4.0: a movement packet already closed this tick; tick ends without one while walking
        int hits, hbNo; // 3.4.0: attack packets so far, only for the debug line
        int hbTarget = -1;
        double[][] hbBoxes;
        double[][] hbEyes;
        float hbYaw, hbPitch, hbYaw1, hbPitch1;
        int hbStage;
        double hbMin;
        boolean hbLegacy, hbLoose;
        // aim tracking (aimtrack)
        int fightTarget = -1;
        long fightUntil;
        double lastTheta = Double.NaN;
        final double[] alpha = new double[32]; // enemy angular speed on screen per tick, ring
        final double[] beta = new double[32];  // own yaw turn per tick, ring
        final boolean[] ok = new boolean[32];
        int ringN;
        // least squares sums for the delay regression
        final double[][] xtx = new double[K][K];
        final double[] xty = new double[K];
        double yy;
        int samples;
        long lastHitTick = -100;
        final ArrayDeque<Long> trackViol = new ArrayDeque<>();
        final ArrayDeque<Long> reachViol = new ArrayDeque<>();
        final ArrayDeque<Long> hbViol = new ArrayDeque<>();
        final List<double[]> exSoon = new ArrayList<>(4);
        final ArrayDeque<Long> exMiss = new ArrayDeque<>(), exReach = new ArrayDeque<>();
        double lastScore;
        final ArrayDeque<Long> mobMiss = new ArrayDeque<>(), mobReach = new ArrayDeque<>(); // main thread
        float exHalf, exHigh;
        Mob exMob;
    }

    V v(PData d) {
        return views.computeIfAbsent(d.id, k -> new V());
    }

    V view(UUID id) {
        return views.get(id);
    }

    // ================================================================ outgoing packets (viewer's network thread)

    void send(PacketSendEvent e) {
        if (!on()) return;
        var t = e.getPacketType();
        User u = e.getUser();
        if (u == null || u.getUUID() == null) return;
        if (t == PacketType.Play.Server.PING) {
            V v = views.get(u.getUUID());
            if (v == null) return;
            int id = new WrapperPlayServerPing(e).getId();
            if (!v.myPings.contains(id)) return;
            // every position sent before this ping is answered with it
            synchronized (v) {
                // (newest first: everything older than the first marked one is marked already)
                for (E en : v.ents.values())
                    for (var it = en.sent.descendingIterator(); it.hasNext(); ) {
                        double[] s = it.next();
                        if (s[3] >= 0) break;
                        s[3] = id;
                    }
            }
            return;
        }
        int ent;
        double x, y, z;
        boolean rel = false, spawn = false, destroy = false, mob = false;
        String type = null;
        int[] destroyed = null;
        if (t == PacketType.Play.Server.ENTITY_RELATIVE_MOVE) {
            var w = new WrapperPlayServerEntityRelativeMove(e);
            ent = w.getEntityId(); x = w.getDeltaX(); y = w.getDeltaY(); z = w.getDeltaZ(); rel = true;
        } else if (t == PacketType.Play.Server.ENTITY_RELATIVE_MOVE_AND_ROTATION) {
            var w = new WrapperPlayServerEntityRelativeMoveAndRotation(e);
            ent = w.getEntityId(); x = w.getDeltaX(); y = w.getDeltaY(); z = w.getDeltaZ(); rel = true;
        } else if (t == PacketType.Play.Server.ENTITY_TELEPORT) {
            var w = new WrapperPlayServerEntityTeleport(e);
            ent = w.getEntityId();
            var p = w.getPosition();
            RelativeFlag f = w.getRelativeFlags();
            if (f != null && (f.has(RelativeFlag.X) || f.has(RelativeFlag.Y) || f.has(RelativeFlag.Z))) {
                forget(u, ent); // rare relative teleport: don't guess, fall back to the old reach for this enemy
                return;
            }
            x = p.getX(); y = p.getY(); z = p.getZ();
        } else if (t == PacketType.Play.Server.ENTITY_POSITION_SYNC) {
            var w = new WrapperPlayServerEntityPositionSync(e);
            ent = w.getId();
            var p = w.getValues().getPosition();
            x = p.getX(); y = p.getY(); z = p.getZ();
        } else if (t == PacketType.Play.Server.SPAWN_ENTITY) {
            var w = new WrapperPlayServerSpawnEntity(e);
            if (w.getEntityType() != EntityTypes.PLAYER) {
                if (!mobsOn || !w.getEntityType().isInstanceOf(EntityTypes.LIVINGENTITY)) return;
                mob = true;
                type = w.getEntityType().getName().getKey();
            }
            ent = w.getEntityId();
            var p = w.getPosition();
            x = p.getX(); y = p.getY(); z = p.getZ(); spawn = true;
        } else if (t == PacketType.Play.Server.SPAWN_PLAYER) {
            var w = new WrapperPlayServerSpawnPlayer(e);
            ent = w.getEntityId();
            var p = w.getPosition();
            x = p.getX(); y = p.getY(); z = p.getZ(); spawn = true;
        } else if (t == PacketType.Play.Server.DESTROY_ENTITIES) {
            destroyed = new WrapperPlayServerDestroyEntities(e).getEntityIds();
            ent = 0; x = y = z = 0; destroy = true;
        } else if (t == PacketType.Play.Server.RESPAWN || t == PacketType.Play.Server.JOIN_GAME) {
            V v = views.get(u.getUUID());
            if (v != null) synchronized (v) { v.ents.clear(); }
            return;
        } else return;

        V v = views.computeIfAbsent(u.getUUID(), k -> new V());
        v.user = u;
        synchronized (v) {
            if (destroy) {
                for (int id : destroyed) v.ents.remove(id);
                return;
            }
            if (!spawn && !playerIds.containsKey(ent) && !v.ents.containsKey(ent)) return; // only players
            E en = v.ents.get(ent);
            if (en != null && en.mob && !mobsOn) { // switched off while running
                v.ents.remove(ent);
                return;
            }
            if (en == null) {
                if (rel) return; // a move for something we never saw spawn
                en = new E();
                en.mob = mob;
                en.type = type;
                v.ents.put(ent, en);
            }
            if (rel) {
                if (!en.known) return;
                en.sx += x; en.sy += y; en.sz += z;
            } else {
                en.sx = x; en.sy = y; en.sz = z;
            }
            if (spawn || !en.known) {
                // a spawn is placed at once, no smoothing; it still needs the ping to be on screen
                en.known = true;
                en.rx = en.tx = x; en.ry = en.ty = y; en.rz = en.tz = z;
                en.steps = 0;
                en.histN = 0;
                en.confirmedOnce = false;
            }
            en.sent.addLast(new double[]{en.sx, en.sy, en.sz, -1});
            while (en.sent.size() > 40) en.sent.pollFirst(); // never answered: keep it bounded
            // a mob far away can wait for the next ping: a farm at the other side of the base must not cost one every tick
            if (!en.mob || !v.hasPos || Math.abs(en.sx - v.px) < 12 && Math.abs(en.sy - v.py) < 12 && Math.abs(en.sz - v.pz) < 12) v.dirty = true;
        }
    }

    private void forget(User u, int ent) {
        V v = views.get(u.getUUID());
        if (v != null) synchronized (v) { v.ents.remove(ent); }
    }

    /**
     * Main thread, once a tick: one ping after this tick's position packets, for every viewer that got some. It goes out
     * at the very end of the tick: a scheduled task runs at the start of the next one, up to 50 ms later, and the client
     * could already have drawn the new position by then (fair hits then read as up to 3.35 blocks).
     */
    @org.bukkit.event.EventHandler
    public void onTickEnd(com.destroystokyo.paper.event.server.ServerTickEndEvent ev) {
        mobsOn = g.cb("sight.mobs", true);
        if (!on() || g.packetHook() == null) return;
        for (V v : views.values()) {
            if (v.user == null) continue;
            // 3.4.0: decided on the player's network thread, after this tick's positions went through it. Deciding here on the main
            // thread could miss a position that was still queued there, and its ping then left a whole tick late.
            try {
                Object ch = v.user.getChannel();
                if (ch == null) continue;
                com.github.retrooper.packetevents.netty.channel.ChannelHelper.runInEventLoop(ch, () -> mark(v));
            } catch (Throwable ignored) {
            }
        }
    }

    /** Network thread of the viewer: one ping behind the positions of this tick. */
    private void mark(V v) {
        // 3.0.0: also one a second when nobody is near, so the ping spoof rule always has a real ping to compare with
        if (!v.dirty && ++v.idle < 20) return;
        v.idle = 0;
        v.dirty = false;
        ping(v);
    }

    private void ping(V v) {
        int id = g.packetHook().nextSightPingId();
        v.myPings.add(id);
        v.lastPid = id;
        if (v.pingAt.size() > 400) {
            v.pingAt.clear();
            v.open.clear();
        }
        long at = System.nanoTime();
        v.pingAt.put(id, at);
        v.open.addLast(new long[]{id, at});
        if (v.myPings.size() > 400) v.myPings.clear(); // a client that stopped answering
        try {
            v.user.sendPacket(new WrapperPlayServerPing(id)); // not silent: our send listener batches on it
        } catch (Throwable ignored) {
        }
    }

    // ================================================================ incoming (viewer's network thread)

    /** @return true if this was one of our pings */
    boolean pong(PData d, int pid) {
        V v = views.get(d.id);
        if (v == null || !v.myPings.remove(pid)) return false;
        Long at = v.pingAt.remove(pid);
        if (at != null) {
            // the game answers pings strictly in order, so older ones still open were thrown away on purpose
            for (long[] o; (o = v.open.peekFirst()) != null && o[1] <= at; ) {
                v.open.pollFirst();
                if (o[0] == pid) break;
                v.pingAt.remove((int) o[0]);
                v.myPings.remove((int) o[0]);
                v.skipped++;
            }
            v.clock = at;
            double ms = (System.nanoTime() - at) / 1e6;
            v.rtt = v.rtt < 0 || System.currentTimeMillis() - v.rttAt > 10_000 ? ms : v.rtt * 0.9 + ms * 0.1;
            v.rttAt = System.currentTimeMillis();
            d.pongTook(ms);
            synchronized (v.answered) {
                v.answered.addLast(new double[]{at, ms});
                while (v.answered.size() > 200) v.answered.pollFirst();
            }
            if (ms >= v.peak || v.rttAt - v.peakAt > 3000) {
                v.peak = ms;
                v.peakAt = v.rttAt;
            }
        }
        synchronized (v) {
            long now = System.currentTimeMillis();
            for (E en : v.ents.values()) {
                double[] last = null;
                while (!en.sent.isEmpty() && en.sent.peekFirst()[3] == pid) last = en.sent.pollFirst();
                // an answer for a later ping also covers older ones that we somehow missed
                if (last == null) {
                    Iterator<double[]> it = en.sent.iterator();
                    while (it.hasNext()) {
                        double[] s = it.next();
                        if (s[3] >= 0 && s[3] != pid && older((int) s[3], pid)) { last = s; it.remove(); } else break;
                    }
                }
                if (last == null) continue;
                if (!en.confirmedOnce) {
                    en.rx = last[0]; en.ry = last[1]; en.rz = last[2];
                    en.histN = 0;
                    en.confirmedOnce = true;
                }
                en.tx = last[0]; en.ty = last[1]; en.tz = last[2];
                en.steps = 3;
                en.still = 0;
                en.changedAt = now;
            }
        }
        return true;
    }

    private static boolean older(int a, int b) {
        int diff = Math.floorMod(b - a, PacketHook.SIGHT_IDS);
        return diff > 0 && diff < PacketHook.SIGHT_IDS / 2;
    }

    /**
     * A tick-end packet. 1.21.2+ clients send it themselves. For older ones ViaVersion makes it up, somewhere around the next
     * movement packet, so 3.4.0 takes their movement packet as the end of the tick and uses this only while they stand still.
     * No movement packet from someone who was walking means lag, not a tick.
     */
    void tickPacket(PData d) {
        if (d.flyEnds) {
            V v = views.get(d.id);
            if (v == null) return;
            synchronized (v) {
                if (v.flew) { v.flew = false; return; }
                if (v.moving > 0 && ++v.held < 10) return;
            }
        }
        clientTick(d);
    }

    /** End of one client tick: step the game's 3-tick smoothing for every enemy. */
    void clientTick(PData d) {
        V v = views.get(d.id);
        if (v == null) return;
        synchronized (v) {
            v.ticks++;
            judgeExact(d, v);
            trigger(d, v);
            lock(d, v);
            v.start = v.hasPos ? new double[]{v.px, v.py, v.pz} : null;
            for (E en : v.ents.values()) {
                if (!en.confirmedOnce) continue;
                if (en.steps == 0 && ++en.still > en.hist.length && en.histN == en.hist.length) continue; // hasn't moved: every remembered place is this one
                if (en.steps > 0) {
                    en.rx += (en.tx - en.rx) / en.steps;
                    en.ry += (en.ty - en.ry) / en.steps;
                    en.rz += (en.tz - en.rz) / en.steps;
                    en.steps--;
                }
                for (int i = en.hist.length - 1; i > 0; i--) en.hist[i] = en.hist[i - 1];
                en.hist[0] = new double[]{en.rx, en.ry, en.rz};
                if (en.histN < en.hist.length) en.histN++;
            }
            aimTick(d, v);
        }
    }

    void fly(PData d, boolean pos, double x, double y, double z, boolean rot, float yaw, float pitch) {
        V v = v(d);
        synchronized (v) {
            v.moving = pos && v.hasPos && Math.hypot(x - v.px, z - v.pz) > 0.04 ? v.moving + 1 : 0;
            if (pos) {
                if (v.hasPos) { v.ppx = v.px; v.ppy = v.py; v.ppz = v.pz; } else { v.ppx = x; v.ppy = y; v.ppz = z; }
                v.px = x; v.py = y; v.pz = z;
                v.hasPos = true;
            } else if (v.hasPos) { v.ppx = v.px; v.ppy = v.py; v.ppz = v.pz; }
            if (rot) {
                if (v.hasRot) { v.pyaw = v.yaw; v.ppitch = v.pitch; } else { v.pyaw = yaw; v.ppitch = pitch; }
                v.yaw = yaw; v.pitch = pitch;
                v.hasRot = true;
            }
            if (v.hbTarget >= 0) judgeHitbox(d, v);
            if (d.flyEnds) { // 3.4.0: their movement packet is the end of the tick, with the look of the hit in it
                v.flew = true;
                v.held = 0;
                clientTick(d);
            }
        }
    }

    /** The server moved the viewer (teleport): their own old positions mean nothing now. */
    void teleported(PData d) {
        V v = views.get(d.id);
        if (v == null) return;
        synchronized (v) {
            v.hasPos = false;
            v.hbTarget = -1;
            resetAim(v);
        }
    }

    // ================================================================ geometry

    static final double W = 0.3, H = 1.8;

    /** Every box the enemy could have been drawn in at the moment of a hit (min x,y,z, max x,y,z). */
    private static List<double[]> boxes(E en, boolean loose, double grow) {
        List<double[]> pts = new ArrayList<>(8);
        int keep = loose ? en.histN : Math.min(en.histN, 2); // the frame before the hit draws between these two ticks
        for (int i = 0; i < keep; i++) pts.add(en.hist[i]);
        if (keep == 0) pts.add(new double[]{en.rx, en.ry, en.rz});
        double[] r = pts.get(0);
        // smoothing the client may already have started (target taken just now, or packets on their way)
        if (en.steps == 3 || loose) pts.add(new double[]{r[0] + (en.tx - r[0]) / 3, r[1] + (en.ty - r[1]) / 3, r[2] + (en.tz - r[2]) / 3});
        if (loose) pts.add(new double[]{en.tx, en.ty, en.tz});
        for (double[] s : en.sent)
            pts.add(loose ? new double[]{s[0], s[1], s[2]} : new double[]{r[0] + (s[0] - r[0]) / 3, r[1] + (s[1] - r[1]) / 3, r[2] + (s[2] - r[2]) / 3});
        List<double[]> out = new ArrayList<>(pts.size() * 2);
        double[] prev = null;
        for (double[] p : pts) {
            double[] b = {p[0] - W - grow, p[1] - grow, p[2] - W - grow, p[0] + W + grow, p[1] + H + grow, p[2] + W + grow};
            out.add(b);
            if (prev != null) out.add(union(prev, b)); // the drawn box slides between consecutive positions
            prev = b;
        }
        return out;
    }

    private static double[] union(double[] a, double[] b) {
        return new double[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[3], b[3]), Math.max(a[4], b[4]), Math.max(a[5], b[5])};
    }

    private static double dist(double x, double y, double z, double[] b) {
        double dx = Math.max(0, Math.max(b[0] - x, x - b[3]));
        double dy = Math.max(0, Math.max(b[1] - y, y - b[4]));
        double dz = Math.max(0, Math.max(b[2] - z, z - b[5]));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Eye points: the camera sits between the last two positions, at any of the heights the pose allows. */
    private double[][] eyes(PData d, V v) {
        double[] hs = d.legacyOrUnknown() ? new double[]{1.62, 1.54} : d.pre117 ? new double[]{1.62, 1.54, 1.27} : new double[]{1.62, 1.27}; // 1.54 = sneaking before 1.14
        boolean low = d.swimLow;
        int n = hs.length + (low ? 1 : 0);
        double[][] out = new double[n * 3][];
        int k = 0;
        for (int i = 0; i < n; i++) {
            double h = i < hs.length ? hs[i] : 0.4;
            out[k++] = new double[]{v.px, v.py + h, v.pz};
            out[k++] = new double[]{v.ppx, v.ppy + h, v.ppz};
            out[k++] = new double[]{(v.px + v.ppx) / 2, (v.py + v.ppy) / 2 + h, (v.pz + v.ppz) / 2};
        }
        return out;
    }

    // ================================================================ attack

    /** Called on the attack packet, before that tick's movement packet. */
    void attack(PData d, int target) {
        if (!on() || d.bedrock) return;
        V v = views.get(d.id);
        if (v == null) return;
        v.hits++;
        if (d.fakePong()) { // 3.1.0: we can't know what they had on screen; the check with the ping window judges it
            d.sightTarget = -1;
            return;
        }
        synchronized (v) {
            E en = v.ents.get(target);
            if (en == null || !en.confirmedOnce || !v.hasPos || !v.hasRot) return;
            if (en.mob) {
                Mob m = mobs.get(target);
                if (m == null || !m.type.equals(en.type) || !d.nativeClient || d.mTick <= 0 || en.histN < 1) return;
                v.lockTarget = target; // 3.4.2: the aim lock check follows mobs too
                v.lockUntil = System.currentTimeMillis() + 3000;
                exact(v, en, target);
                v.exMob = m;
                v.exHalf = m.half;
                v.exHigh = m.high;
                v.exOther.clear();
                return;
            }
            // 1.9-1.21.1 through ViaVersion: ticks are only known for sure while they keep moving (3.4.0)
            boolean loose = !d.nativeClient && !d.legacyClient && !(d.olderClient && v.moving >= g.ci("checks.reach.exact-moving-ticks", 4));
            boolean legacy = d.legacyOrUnknown();
            double grow = legacy ? 0.1 : 0.0; // 1.8 picks a hitbox 0.1 bigger
            List<double[]> bs = boxes(en, loose, grow);
            double[][] eyes = eyes(d, v);
            double best = Double.MAX_VALUE;
            for (double[] e : eyes) for (double[] b : bs) best = Math.min(best, dist(e[0], e[1], e[2], b));
            v.fightTarget = target;
            v.fightUntil = System.currentTimeMillis() + 3000;
            v.lockTarget = target;
            v.lockUntil = v.fightUntil;
            v.lastHitTick = v.ticks;
            v.hitNow = true;
            // 3.0.0: the tick's own look, eye and enemy box are all known when this tick closes
            if (d.nativeClient && d.mTick > 0 && !loose && !legacy && en.histN > 0) {
                exact(v, en, target);
                v.exMob = null;
                v.exHalf = (float) W;
                v.exHigh = (float) H;
                others(d, v, target);
            }
            else if (d.flyEnds && !loose && en.histN > 1) { // 3.4.0: the same for 1.9-1.21.1 while they keep moving
                exact(v, en, target);
                v.exMob = null;
                v.exHalf = (float) W;
                v.exHigh = (float) H;
                v.exOther.clear();
            }
            // exact hitbox: judged when the look for this tick arrives
            v.hbTarget = target;
            v.hbNo = v.hits;
            v.hbBoxes = bs.toArray(new double[0][]);
            v.hbEyes = eyes;
            v.hbYaw = v.yaw;
            v.hbPitch = v.pitch;
            v.hbStage = 0;
            v.hbMin = best;
            v.hbLegacy = legacy;
            v.hbLoose = loose;
            d.sightTarget = target;
            d.sightLoose = loose;
            d.sightAt = System.currentTimeMillis();
        }
    }

    /** Remembers the tick of a hit: judged when it closes and its own look is known. */
    private static void exact(V v, E en, int target) {
        v.exTarget = target;
        v.exEye = new double[]{v.px, v.py, v.pz};
        v.exBox = en.hist[0].clone();
        v.exNext = en.steps > 0 ? new double[]{en.rx + (en.tx - en.rx) / en.steps, en.ry + (en.ty - en.ry) / en.steps, en.rz + (en.tz - en.rz) / en.steps} : v.exBox;
        v.exPrev = en.histN > 1 ? en.hist[1].clone() : v.exBox;
        // on its way and not answered yet: they may have drawn the first step towards it
        double[] h0 = v.exBox;
        v.exSoon.clear();
        v.exSteady = v.moving >= 4;
        for (double[] p : en.sent) v.exSoon.add(new double[]{h0[0] + (p[0] - h0[0]) / 3, h0[1] + (p[1] - h0[1]) / 3, h0[2] + (p[2] - h0[2]) / 3});
    }

    /** 3.1.0: players standing between the two: the game always hits the nearest one, so a hit can't go through somebody. */
    private void others(PData d, V v, int target) {
        v.exOther.clear();
        for (var en : v.ents.entrySet()) {
            E o = en.getValue();
            if (en.getKey() == target || !o.confirmedOnce || o.histN < 1) continue;
            double dx = o.hist[0][0] - v.px, dy = o.hist[0][1] - v.py, dz = o.hist[0][2] - v.pz;
            if (dx * dx + dy * dy + dz * dz > 20) continue;
            PData od = playerIds.get(en.getKey()) == null ? null : g.dataAsync(playerIds.get(en.getKey()));
            if (od == null || od.swimLow || od.creativeOrSpectator || od.smaller) continue;
            List<double[]> at = new ArrayList<>(4);
            double tall = System.currentTimeMillis() - od.crouchAt > 1000 + 2L * d.pingMax ? 1.72 : 1.42; // a crouching player is 1.5 high
            double[] h = {o.hist[0][0], o.hist[0][1], o.hist[0][2], tall};
            at.add(h);
            if (o.histN > 1) at.add(o.hist[1].clone());
            if (o.steps > 0) at.add(new double[]{o.rx + (o.tx - o.rx) / o.steps, o.ry + (o.ty - o.ry) / o.steps, o.rz + (o.tz - o.rz) / o.steps});
            for (double[] p : o.sent) at.add(new double[]{h[0] + (p[0] - h[0]) / 3, h[1] + (p[1] - h[1]) / 3, h[2] + (p[2] - h[2]) / 3});
            v.exOther.add(at.toArray(new double[0][]));
        }
    }

    /** True if the look passes through the middle of somebody else first, wherever that somebody may have been drawn. */
    private static boolean through(V v, double[] hs, double dx, double dy, double dz, double reach) {
        for (double[][] at : v.exOther) {
            boolean all = true;
            for (int i = 0; i < at.length && all; i++)
                for (double h : hs) {
                    double[] c = at[i];
                    double t = ray(new double[]{v.exEye[0], v.exEye[1] + h, v.exEye[2]}, dx, dy, dz, new double[]{c[0] - W, c[1], c[2] - W, c[0] + W, c[1] + at[0][3] + 0.08, c[2] + W}, -0.08, 8);
                    if (t < 0 || t > reach - 0.4) {
                        all = false;
                        break;
                    }
                }
            if (all) return true;
        }
        return false;
    }

    private static final double[] GROW = {0, 0.005, 0.01, 0.02, 0.04, 0.07, 0.1, 0.15, 0.2, 0.3, 0.4, 0.6, 1};

    /**
     * 3.0.0: a 1.21.2+ client picks its target at the start of a tick, with the eye where it last said it was, the look it
     * sends later in that tick, and the enemy exactly where three ticks of smoothing put it. So nothing has to be guessed:
     * how far outside the enemy's box did the look pass, and how far away was the box along it?
     */
    private void judgeExact(PData d, V v) {
        int target = v.exTarget;
        if (target < 0) return;
        v.exTarget = -1;
        if (!v.hasRot || d.unstable(System.currentTimeMillis(), 3000)) return;
        double yaw = Math.toRadians(v.yaw), pitch = Math.toRadians(v.pitch);
        double dx = -Math.sin(yaw) * Math.cos(pitch), dy = -Math.sin(pitch), dz = Math.cos(yaw) * Math.cos(pitch);
        double[] hs = d.swimLow ? new double[]{1.62, 1.27, 0.4} : d.pre117 ? new double[]{1.62, 1.54, 1.27} : new double[]{1.62, 1.27};
        double miss = 9, reach = 9;
        List<double[]> spots = new ArrayList<>(v.exSoon);
        spots.add(v.exBox);
        spots.add(v.exNext);
        spots.add(v.exPrev);
        for (int k = 0; k < GROW.length && miss > 8; k++)
            for (double h : hs) for (double[] c : spots) {
                double[] b = {c[0] - v.exHalf, c[1], c[2] - v.exHalf, c[0] + v.exHalf, c[1] + v.exHigh, c[2] + v.exHalf};
                double t = ray(new double[]{v.exEye[0], v.exEye[1] + h, v.exEye[2]}, dx, dy, dz, b, GROW[k], 8);
                if (t < 0) continue;
                miss = GROW[k];
                reach = Math.min(reach, t);
            }
        // 3.4.0: the replay follows their screen to a thousandth of a block, so where the enemy was that very tick is the right one.
        // The nearest of all the places above only counts when the look missed that one.
        double sure = 9;
        for (double h : hs) {
            double[] c = v.exBox;
            double t = ray(new double[]{v.exEye[0], v.exEye[1] + h, v.exEye[2]}, dx, dy, dz, new double[]{c[0] - v.exHalf, c[1], c[2] - v.exHalf, c[0] + v.exHalf, c[1] + v.exHigh, c[2] + v.exHalf}, 0, 8);
            if (t >= 0) sure = Math.min(sure, t);
        }
        if (g.cb("checks.hitbox.exact-debug", false))
            g.getLogger().info(String.format(Locale.ROOT, "[exact] %s #%d miss %.3f reach %.3f sure %.3f ping %d", d.name, v.hits, miss, reach, sure, d.ping));
        if (v.exMob != null) {
            mobHit(d, v, v.exMob, miss, reach);
            return;
        }
        long now = System.currentTimeMillis();
        if (miss < 8 && !v.exOther.isEmpty() && through(v, hs, dx, dy, dz, reach) && g.packetCheck(d, "wallhit")) {
            v.exThrough.addLast(now);
            while (!v.exThrough.isEmpty() && now - v.exThrough.peekFirst() > 30_000) v.exThrough.pollFirst();
            if (v.exThrough.size() >= g.ci("checks.wallhit.through-buffer", 3)) {
                v.exThrough.clear();
                flag(d, "wallhit", "3 hits in 30 s straight through another player, on their own screen (the game always hits the nearest one)", false);
            }
        }
        if (miss > g.cd("checks.hitbox.exact-miss", 0.04) && g.packetCheck(d, "hitbox")) {
            v.exMiss.addLast(now);
            while (!v.exMiss.isEmpty() && now - v.exMiss.peekFirst() > 30_000) v.exMiss.pollFirst();
            if (v.exMiss.size() >= g.ci("checks.hitbox.exact-tick-buffer", 3)) {
                int n = v.exMiss.size();
                v.exMiss.clear();
                flag(d, "hitbox", String.format(Locale.ROOT, "%d hits in 30 s where their crosshair passed %s the enemy, on their own screen in that very tick", n,
                        miss > 8 ? "nowhere near" : String.format(Locale.ROOT, "%.2f blocks beside", miss)), false);
            }
        } else if (miss < 8 && (sure < 8 && (!d.flyEnds || v.exSteady) ? sure > (d.reachRange > 0 ? d.reachRange : 3.0) + (d.flyEnds ? 0.05 : 0.03)
                : reach > (d.reachRange > 0 ? d.reachRange : 3.0) + g.cd("checks.reach.exact-tick-tolerance", 0.02)) && g.packetCheck(d, "reach")
                && (reach > 3.25 || v.peak < v.rtt + 250 || now - v.peakAt > 3000)) { // right after their line froze, a few hundredths mean nothing
            v.exReach.addLast(now);
            while (!v.exReach.isEmpty() && now - v.exReach.peekFirst() > 600_000) v.exReach.pollFirst();
            if (v.exReach.size() >= g.ci("checks.reach.exact-tick-buffer", 3) + (d.flyEnds ? 1 : 0)) {
                int n = v.exReach.size();
                v.exReach.clear();
                flag(d, "reach", String.format(Locale.ROOT, "%d hits in 10 minutes from past 3 blocks, the last from %.2f, along their look in that very tick", n, sure < 8 ? sure : reach), false);
            }
        }
    }

    /**
     * 3.0.0 trigger bot, exact version: every tick we know whether the crosshair was on the enemy on their own screen and
     * whether the hit cooldown was ready. A trigger bot hits in the very first tick both are true, every time, and never
     * swings at nothing. People react 3+ ticks later, or guess early, or spam and miss.
     */
    private void trigger(PData d, V v) {
        boolean hit = v.hitNow;
        v.hitNow = false;
        if (!d.nativeClient || d.mTick <= 0 || v.start == null || !v.hasRot || v.fightTarget < 0) return;
        E en = v.ents.get(v.fightTarget);
        long now = System.currentTimeMillis();
        if (en == null || en.histN < 1 || now > v.fightUntil + 7000) {
            v.onIt = false;
            v.reactN = 0;
            return;
        }
        double yaw = Math.toRadians(v.yaw), pitch = Math.toRadians(v.pitch);
        double dx = -Math.sin(yaw) * Math.cos(pitch), dy = -Math.sin(pitch), dz = Math.cos(yaw) * Math.cos(pitch);
        double[] c = en.hist[0], b = {c[0] - W, c[1], c[2] - W, c[0] + W, c[1] + H, c[2] + W};
        double t = ray(new double[]{v.start[0], v.start[1] + 1.62, v.start[2]}, dx, dy, dz, b, 0, d.reachRange > 0 ? d.reachRange : 3.0);
        boolean on = t >= 0;
        if (on && !v.onIt) v.onSince = v.ticks;
        v.onIt = on;
        if (!hit || !on) return;
        int need = (int) Math.ceil(20 / Math.max(0.1, d.attackSpeed) - 0.5);
        int sinceOn = (int) Math.min(99, v.ticks - v.onSince), sinceReady = d.ksSince - need;
        if (need <= 2 && sinceOn > 3) return; // no hit cooldown on this server: only the first hit after the crosshair arrives says something
        if (v.reactN == 0) {
            v.reactAt = now;
            v.early = 0;
            v.swingsAtStart = d.airSwings;
        }
        if (need > 2 && sinceReady < 0) v.early++;
        else v.react[v.reactN++] = need <= 2 ? sinceOn : Math.min(sinceOn, sinceReady);
        if (g.cb("checks.triggerbot.exact-debug", false)) g.getLogger().info("[trigger] " + d.name + " on " + sinceOn + " ready " + sinceReady + " early " + v.early + " air " + (d.airSwings - v.swingsAtStart));
        if (v.early > 3) {
            v.reactN = 0;
            return;
        }
        if (v.reactN < v.react.length) return;
        v.reactN = 0;
        int quick = 0;
        for (int r : v.react) if (r <= 1) quick++;
        int air = d.airSwings - v.swingsAtStart;
        if (quick < 11 || v.early > 1 || air > 1 || now - v.reactAt > 120_000 || !g.packetCheck(d, "triggerbot")) return;
        if (d.buffer("triggerx", now) < g.ci("checks.triggerbot.exact-buffer", 2)) return;
        d.resetBuffer("triggerx");
        flag(d, "triggerbot", quick + " of " + v.react.length + " hits came in the very first moment a hit was possible (crosshair on them and hit cooldown ready), twice in a row, with " + (air == 0 ? "no" : "1") + " missed swing (people need 3+ ticks or guess early)", false);
    }

    /**
     * 3.0.0 aim lock: the aim sits on the exact middle of the enemy (within a tenth of a degree) tick after tick while it has to
     * turn to stay there. The eye and the enemy's place on their screen are both known, so this needs no guessing; a hand is
     * off by a degree or more in nearly every tick.
     */
    private void lock(PData d, V v) {
        float yaw = v.yaw, was = v.lockYaw;
        v.lockYaw = yaw;
        if (!d.nativeClient || v.start == null || !v.hasRot || v.lockTarget < 0 || Float.isNaN(was)) return;
        E en = v.ents.get(v.lockTarget);
        long now = System.currentTimeMillis();
        if (en == null || en.histN < 2 || now > v.lockUntil) {
            v.lockN = 0;
            return;
        }
        if (Math.abs(wrap(yaw - was)) < 0.6) return; // holding still is easy
        double off = 180;
        for (int i = 0; i < 2; i++) for (int k = 0; k < 2; k++) {
            double x = en.hist[k][0] - (i == 0 ? v.start[0] : v.px), z = en.hist[k][2] - (i == 0 ? v.start[2] : v.pz);
            if (x * x + z * z < 0.25) return;
            off = Math.min(off, Math.abs(wrap(yaw - Math.toDegrees(Math.atan2(-x, z)))));
        }
        if (g.cb("checks.aim.lock-debug", false)) g.getLogger().info(String.format(Locale.ROOT, "[lock] %s %.3f", d.name, off));
        v.locked[v.lockN++ % v.locked.length] = off < g.cd("checks.aim.lock-degrees", 0.1);
        if (v.lockN < v.locked.length) return;
        int n = 0;
        for (boolean b : v.locked) if (b) n++;
        if (n < g.ci("checks.aim.lock-ticks", 19) || !g.packetCheck(d, "aim")) return;
        v.lockN = 0;
        flag(d, "aim", "aim stayed on the exact middle of the " + (en.mob ? "mob" : "enemy") + ", to a tenth of a degree, in " + n + " of " + v.locked.length + " turning ticks (aim lock; a hand is off by a degree or more)", false);
    }

    private double limitFor(PData d, boolean legacy, boolean loose) {
        double range = d.reachRange > 0 ? d.reachRange : 3.0;
        return range + g.cd("checks.reach.exact-tolerance", 0.03)
                + (legacy ? g.cd("checks.reach.exact-legacy-extra", 0.09) : 0) // 1/32 block positions + 0.03 move threshold
                + (legacy || d.nativeClient ? 0 : !loose || d.midClient ? g.cd("checks.reach.exact-mid-extra", 0.05) : g.cd("checks.reach.exact-loose-extra", 0.3));
    }

    private void judgeReach(PData d, V v, int target, double best, boolean legacy, boolean loose, boolean alongLook) {
        if (!g.cb("checks.reach.exact", true) || !g.packetCheck(d, "reach")) return;
        double range = d.reachRange > 0 ? d.reachRange : 3.0;
        double limit = limitFor(d, legacy, loose);
        if (g.cb("checks.reach.exact-debug", false))
            g.getLogger().info(String.format(Locale.ROOT, "[reach] %s #%d %.3f limit %.3f%s%s ping %d", d.name, v.hbNo, best, limit, loose ? " loose" : "", alongLook ? "" : " nolook", d.ping));
        if (best <= limit) return;
        long now = System.currentTimeMillis();
        v.reachViol.addLast(now);
        while (!v.reachViol.isEmpty() && now - v.reachViol.peekFirst() > 30_000) v.reachViol.pollFirst();
        int need = g.ci("checks.reach.exact-buffer", 3);
        boolean blatant = best > range + g.cd("checks.reach.exact-blatant", 0.6) && (!loose || d.midClient);
        if (v.reachViol.size() < need && !blatant) return;
        int c = v.reachViol.size();
        v.reachViol.clear();
        UUID tid = playerIds.get(target);
        String name = tid == null ? "a player" : Optional.ofNullable(Bukkit.getOfflinePlayer(tid).getName()).orElse("a player");
        String text = String.format(Locale.ROOT, "hit %s from %.2f blocks %s, as their own screen showed it (limit %.2f, %d ms)%s",
                name, best, alongLook ? "along their look" : "(nearest point)", limit, d.ping, c > 1 ? " (" + c + " hits)" : "");
        flag(d, "reach", text, blatant);
    }

    private void judgeHitbox(PData d, V v) {
        if (v.hbStage == 0) { // wait one more movement packet: the hit can be aimed with a look sent after it
            v.hbStage = 1;
            v.hbYaw1 = v.yaw;
            v.hbPitch1 = v.pitch;
            return;
        }
        int target = v.hbTarget;
        v.hbTarget = -1;
        if (v.hbBoxes == null) return;
        // the hit was aimed somewhere along the look before it, the next one, and the one after
        float[] ys = {v.hbYaw, v.hbYaw1, v.yaw}, ps = {v.hbPitch, v.hbPitch1, v.pitch};
        double grow = g.cd("checks.hitbox.exact-grow", 0.1);
        double rayBest = Double.MAX_VALUE; // the game measures reach along the look line, to where it enters the box
        boolean grown = false;
        for (int i = 0; i <= 16; i++) {
            int seg = i < 8 ? 0 : 1;
            double f = (i - seg * 8) / 8.0;
            if (i == 16) { seg = 1; f = 1; }
            double yaw = Math.toRadians(ys[seg] + (ys[seg + 1] - ys[seg]) * f), pitch = Math.toRadians(ps[seg] + (ps[seg + 1] - ps[seg]) * f);
            double dx = -Math.sin(yaw) * Math.cos(pitch), dy = -Math.sin(pitch), dz = Math.cos(yaw) * Math.cos(pitch);
            for (double[] e : v.hbEyes)
                for (double[] b : v.hbBoxes) {
                    double t = ray(e, dx, dy, dz, b, 0, 8.0);
                    if (t >= 0) rayBest = Math.min(rayBest, t);
                    else if (!grown && ray(e, dx, dy, dz, b, grow, 8.0) >= 0) grown = true;
                }
        }
        boolean hit = rayBest < Double.MAX_VALUE;
        double reach = hit ? rayBest : v.hbMin;
        d.sightReach = reach;
        d.sightLimit = limitFor(d, v.hbLegacy, v.hbLoose);
        judgeReach(d, v, target, reach, v.hbLegacy, v.hbLoose, hit);
        if (hit || grown || !g.cb("checks.hitbox.exact", true) || !g.packetCheck(d, "hitbox")) return;
        long now = System.currentTimeMillis();
        v.hbViol.addLast(now);
        while (!v.hbViol.isEmpty() && now - v.hbViol.peekFirst() > 30_000) v.hbViol.pollFirst();
        if (v.hbViol.size() < g.ci("checks.hitbox.exact-buffer", 4)) return;
        int c = v.hbViol.size();
        v.hbViol.clear();
        UUID tid = playerIds.get(target);
        String name = tid == null ? "a player" : Optional.ofNullable(Bukkit.getOfflinePlayer(tid).getName()).orElse("a player");
        flag(d, "hitbox", "hit " + name + " " + c + " times while the crosshair was off them on their own screen", false);
    }

    /** Distance along the ray to where it enters the box, or -1 if it misses within len (0 if the eye is inside). */
    private static double ray(double[] o, double dx, double dy, double dz, double[] b, double grow, double len) {
        double tmin = 0, tmax = len;
        double[] dir = {dx, dy, dz};
        for (int a = 0; a < 3; a++) {
            double lo = b[a] - grow, hi = b[a + 3] + grow;
            if (Math.abs(dir[a]) < 1e-9) {
                if (o[a] < lo || o[a] > hi) return -1;
            } else {
                double t1 = (lo - o[a]) / dir[a], t2 = (hi - o[a]) / dir[a];
                if (t1 > t2) { double tt = t1; t1 = t2; t2 = tt; }
                tmin = Math.max(tmin, t1);
                tmax = Math.min(tmax, t2);
                if (tmin > tmax) return -1;
            }
        }
        return tmin;
    }

    // ================================================================ aim tracking

    // regression of the player's turning on the enemy's angular speed at each delay: lags -2 .. 8 ticks
    static final int LAG_MIN = -2, LAG_MAX = 8, K = LAG_MAX - LAG_MIN + 2; // + intercept

    private void resetAim(V v) {
        v.lastTheta = Double.NaN;
        v.ringN = 0;
        Arrays.fill(v.ok, false);
    }

    /**
     * Each client tick in a fight we know how fast the enemy moved across the player's screen (omega, measured from
     * the eye of the tick before so the player's own walking doesn't count) and how far the player turned.
     * People follow a moving enemy with a delay of 150-250 ms (3+ ticks): their turning is explained by the enemy's
     * motion 3-6 ticks earlier. Software that aims for you (aim assist, aim bots) turns with the motion of this
     * tick or the next, or even before it is drawn (cheats that aim at the server position). A regression of the
     * turning on the enemy's motion at every delay from -2 to 8 ticks splits the two; the sum of the weights at the
     * inhuman delays (-2..1) is what a cheat adds.
     */
    private void aimTick(PData d, V v) {
        if (!g.cb("checks.aimtrack.enabled", true) || d.fakePong() || d.legacyOrUnknown() && !g.cb("checks.aimtrack.legacy", true)) return;
        long now = System.currentTimeMillis();
        if (now > v.fightUntil || v.fightTarget < 0 || !v.hasPos || !v.hasRot) { if (v.ringN > 0) resetAim(v); return; }
        E en = v.ents.get(v.fightTarget);
        if (en == null || en.histN < 1) { resetAim(v); return; }
        double ex = v.ppx, ez = v.ppz;
        double[] r = en.hist[0];
        double dx = r[0] - ex, dz = r[2] - ez, dist = Math.hypot(dx, dz);
        float dyaw = v.yaw - v.pyaw;
        if (dist < 1.2 || dist > 6.0 || Math.abs(dyaw) > 60) { resetAim(v); return; }
        // angle of the enemy now and last tick, both from last tick's eye
        double theta = Math.toDegrees(Math.atan2(-dx, dz));
        double[] r1 = en.histN > 1 ? en.hist[1] : r;
        double theta1 = Math.toDegrees(Math.atan2(-(r1[0] - ex), r1[2] - ez));
        double omega = wrap(theta - theta1);
        int i = (int) (v.ticks % v.alpha.length);
        v.alpha[i] = omega;
        v.beta[i] = dyaw;
        v.ok[i] = v.ticks - v.lastHitTick > 3; // their own hit knocks the enemy back: they knew that was coming
        if (v.ringN < v.alpha.length) v.ringN++;
        // the row for the turning of (LAG_MAX)... we need omega from t+2 (future) down to t-8, so the sample we
        // complete now is the turning of 2 ticks ago
        int need = LAG_MAX - LAG_MIN + 1;
        if (v.ringN < need) return;
        int t0 = (int) Math.floorMod(v.ticks + LAG_MIN, (long) v.alpha.length); // turning at t - 2
        if (!v.ok[t0]) return;
        double y = v.beta[t0];
        double[] x = new double[K];
        for (int L = LAG_MIN; L <= LAG_MAX; L++) {
            int j = (int) Math.floorMod(v.ticks + LAG_MIN - L, (long) v.alpha.length);
            x[L - LAG_MIN] = v.alpha[j];
        }
        x[K - 1] = 1;
        for (int a = 0; a < K; a++) {
            v.xty[a] += x[a] * y;
            for (int b = 0; b < K; b++) v.xtx[a][b] += x[a] * x[b];
        }
        v.yy += y * y;
        v.samples++;
        if (v.samples < g.ci("checks.aimtrack.window", 160)) return;
        judgeTrack(d, v);
        for (double[] row : v.xtx) Arrays.fill(row, 0);
        Arrays.fill(v.xty, 0);
        v.yy = 0;
        v.samples = 0;
    }

    private void judgeTrack(PData d, V v) {
        int n = v.samples;
        double[][] A = new double[K][K + 1];
        double ridge = g.cd("checks.aimtrack.ridge", 0.05);
        double tr = 0;
        for (int a = 0; a < K - 1; a++) tr += v.xtx[a][a];
        double lam = ridge * tr / (K - 1);
        for (int a = 0; a < K; a++) {
            for (int b = 0; b < K; b++) A[a][b] = v.xtx[a][b] + (a == b && a < K - 1 ? lam : 0);
            A[a][K] = v.xty[a];
        }
        double[][] inv = invert(v.xtx, lam);
        double[] c = solve(A);
        if (c == null || inv == null) return;
        // residual variance
        double sse = v.yy;
        for (int a = 0; a < K; a++) sse -= 2 * c[a] * v.xty[a];
        for (int a = 0; a < K; a++) for (int b = 0; b < K; b++) sse += c[a] * c[b] * v.xtx[a][b];
        double s2 = Math.max(1e-9, sse / Math.max(1, n - K));
        double inh = 0, var = 0, hum = 0;
        for (int L = LAG_MIN; L <= 1; L++) inh += c[L - LAG_MIN];
        for (int L = 3; L <= LAG_MAX; L++) hum += c[L - LAG_MIN];
        for (int a = 0; a <= 1 - LAG_MIN; a++) for (int b = 0; b <= 1 - LAG_MIN; b++) var += inv[a][b];
        double z = inh / Math.sqrt(Math.max(1e-12, var * s2));
        double motion = v.xtx[0][0] / Math.max(1, n); // mean omega^2 (deg^2 per tick^2)
        d.aimTrackScore = inh;
        v.lastScore = inh;
        if (g.cb("checks.aimtrack.debug", false)) {
            StringBuilder sb = new StringBuilder();
            for (int L = LAG_MIN; L <= LAG_MAX; L++) sb.append(String.format(Locale.ROOT, " %d:%.2f", L, c[L - LAG_MIN]));
            g.getLogger().info(String.format(Locale.ROOT, "[aimtrack] %s inhuman %.2f z %.1f human %.2f motion %.2f n %d |%s",
                    d.name, inh, z, hum, motion, n, sb));
        }
        if (motion < g.cd("checks.aimtrack.min-enemy-motion", 0.5)) return; // the enemy barely moved: nothing to react to
        if (inh < g.cd("checks.aimtrack.min-weight", 0.2) || z < g.cd("checks.aimtrack.min-z", 4.0)) return;
        // watch only by default: in bot tests fair aim overlapped aim assist, so it needs real players first
        if (!g.cb("checks.aimtrack.alerts", false) || !g.packetCheck(d, "aimtrack")) return;
        long now = System.currentTimeMillis();
        v.trackViol.addLast(now);
        while (!v.trackViol.isEmpty() && now - v.trackViol.peekFirst() > 120_000) v.trackViol.pollFirst();
        if (v.trackViol.size() < g.ci("checks.aimtrack.buffer", 2)) return;
        int cnt = v.trackViol.size();
        v.trackViol.clear();
        flag(d, "aimtrack", String.format(Locale.ROOT, "aim followed the enemy's movement with no human delay: %.0f%% of each move copied in the same tick or before it was drawn (people react 3+ ticks later; %d fights' worth)",
                Math.min(100, inh * 100), cnt), false);
    }

    private static double[] solve(double[][] A) {
        int n = A.length;
        for (int col = 0; col < n; col++) {
            int piv = col;
            for (int r = col + 1; r < n; r++) if (Math.abs(A[r][col]) > Math.abs(A[piv][col])) piv = r;
            if (Math.abs(A[piv][col]) < 1e-12) return null;
            double[] t = A[col]; A[col] = A[piv]; A[piv] = t;
            for (int r = 0; r < n; r++) {
                if (r == col) continue;
                double f = A[r][col] / A[col][col];
                for (int k = col; k <= n; k++) A[r][k] -= f * A[col][k];
            }
        }
        double[] x = new double[n];
        for (int r = 0; r < n; r++) x[r] = A[r][n] / A[r][r];
        return x;
    }

    private static double[][] invert(double[][] m, double lam) {
        int n = m.length;
        double[][] a = new double[n][2 * n];
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) a[r][c] = m[r][c] + (r == c && r < n - 1 ? lam : 0);
            a[r][n + r] = 1;
        }
        for (int col = 0; col < n; col++) {
            int piv = col;
            for (int r = col + 1; r < n; r++) if (Math.abs(a[r][col]) > Math.abs(a[piv][col])) piv = r;
            if (Math.abs(a[piv][col]) < 1e-12) return null;
            double[] t = a[col]; a[col] = a[piv]; a[piv] = t;
            double p = a[col][col];
            for (int k = 0; k < 2 * n; k++) a[col][k] /= p;
            for (int r = 0; r < n; r++) {
                if (r == col) continue;
                double f = a[r][col];
                for (int k = 0; k < 2 * n; k++) a[r][k] -= f * a[col][k];
            }
        }
        double[][] out = new double[n][n];
        for (int r = 0; r < n; r++) System.arraycopy(a[r], n, out[r], 0, n);
        return out;
    }

    private static double wrap(double a) {
        a %= 360;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    private void flag(PData d, String check, String text, boolean proof) {
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p == null || g.skip(p, d, check)) return;
            if (proof) g.alerts.markProof(d, check);
            // the exact rules already waited for several hits, so they don't have to pile up again
            boolean exact = check.equals("triggerbot") || text.contains("in that very tick") || text.contains("(aim lock;");
            g.alerts.flag(d, check, text, exact ? Math.max(1, g.ci("checks." + check + ".alert-vl", 1)) : 1);
        });
    }

    /** Main thread: cache what the network thread can't read safely. */
    void cache(Player p, PData d) {
        AttributeInstance ai = p.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        d.reachRange = ai == null ? 3.0 : ai.getValue();
        AttributeInstance sc = p.getAttribute(Attribute.SCALE);
        d.smaller = sc != null && Math.abs(sc.getValue() - 1) > 0.01;
        d.swimLow = p.isSwimming() || p.isGliding() || p.isRiptiding();
        if (p.isSneaking() || p.getPose() != org.bukkit.entity.Pose.STANDING) d.crouchAt = System.currentTimeMillis();
    }
}
