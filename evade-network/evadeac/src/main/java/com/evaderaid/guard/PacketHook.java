package com.evaderaid.guard;

import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.bukkit.entity.Player;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.ProtocolPacketEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.bukkit.Bukkit;

import java.util.Locale;
import java.util.UUID;

/**
 * Only loaded when packetevents is installed. Times packets as they arrive from the network (the main thread only
 * sees them in 50 ms tick batches), for two checks: click spacing (auto clickers) and movement packet rate (timer).
 * It only reads packets; the one thing it adds is a ping right after a knockback packet, so we know the exact
 * moment the client had it (1.1.0), and it drops the answers to those pings only.
 */
final class PacketHook extends PacketListenerAbstract {
    private final EvadeGuard g;

    private PacketHook(EvadeGuard g) {
        super(PacketListenerPriority.LOW); // LOW so our own ping answers can be dropped before other plugins see them
        this.g = g;
    }

    static PacketHook register(EvadeGuard g) {
        PacketHook h = new PacketHook(g);
        PacketEvents.getAPI().getEventManager().registerListener(h);
        return h;
    }

    void unregister() {
        PacketEvents.getAPI().getEventManager().unregisterListener(this);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent e) {
        boolean clean = e.getLastUsedWrapper() == null;
        int at = clean ? ByteBufHelper.readerIndex(e.getByteBuf()) : 0;
        try {
            look(e);
        } finally {
            if (clean) unread(e, at);
        }
    }

    /**
     * 3.4.4: we only read packets, never change one. packetevents writes every packet that was read back out again by default, so in a
     * fight each movement sent to each player was encoded twice. This gives the packet back the way it came. A plugin that
     * did change it before us keeps its change.
     */
    private static void unread(ProtocolPacketEvent e, int at) {
        if (e.getLastUsedWrapper() != null) e.setLastUsedWrapper(null);
        ByteBufHelper.readerIndex(e.getByteBuf(), at);
    }

    private void look(PacketReceiveEvent e) {
        UUID id = e.getUser() == null ? null : e.getUser().getUUID();
        if (id == null) return;
        PData d = g.dataAsync(id);
        if (d == null) return;
        long now = System.nanoTime();
        if (e.getPacketType() == PacketType.Play.Client.PONG) {
            int pid = new WrapperPlayClientPong(e).getId();
            if (pid >= SIGHT_BASE && pid < SIGHT_BASE + SIGHT_IDS) {
                e.setCancelled(true); // 1.9.0 client-view ping: its own id range, so the in-order check never mixes them
                if (g.sight != null) g.sight.pong(d, pid);
                return;
            }
            if (pid >= PING_BASE && pid < PING_BASE + 4000) {
                e.setCancelled(true); // ours; nobody else asked for it
                if (g.proto != null) g.proto.pong(d, pid);
                double[] v = d.kbPings.remove(pid);
                if (v != null) {
                    d.kbArmed = v;
                    if (g.motion != null) g.motion.knockback(d, v);
                }
            }
            return;
        }
        if (g.motion != null && !e.isCancelled()) g.motion.receive(e, d);
        if (g.kit != null) g.kit.receive(e, d, now);
        if (g.proto != null) g.proto.receive(e, d);
        if (e.getPacketType() == PacketType.Play.Client.UPDATE_SIGN) {
            if (g.scan != null) g.scan.answer(e, d);
            return;
        }
        if (g.rules != null) g.rules.receive(e, d);
        if (g.acts != null) g.acts.receive(e, d);
        stall(e, d, now);
        var pt = e.getPacketType();
        int atkId = Integer.MIN_VALUE; // 1.7.0: the entity hit, for the combat AI
        if (pt == PacketType.Play.Client.ATTACK) atkId = new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack(e).getEntityId();
        else if (pt == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity wi = new WrapperPlayClientInteractEntity(e);
            if (wi.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) atkId = wi.getEntityId();
        }
        if (atkId != Integer.MIN_VALUE && g.ai != null) g.ai.attack(d, atkId);
        if (atkId != Integer.MIN_VALUE) {
            // 1.6.0 aim snap: judge the rotation that arrives with the next movement packet
            if (!d.bedrock && d.hasRot) {
                d.snapBefore = d.rotDeltas[(d.rotDeltaN + d.rotDeltas.length - 1) % d.rotDeltas.length];
                d.snapArmed = true;
            }
        }
        if (pt == PacketType.Play.Client.ANIMATION) {
            clicks(d, now);
            if (g.ai != null) g.ai.swing(d);
        } else if (WrapperPlayClientPlayerFlying.isFlying(e.getPacketType())) {
            timer(d, now);
            WrapperPlayClientPlayerFlying f = new WrapperPlayClientPlayerFlying(e);
            if (g.ai != null) {
                var l = f.getLocation();
                g.ai.flying(d, f.hasPositionChanged(), f.hasRotationChanged(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
            }
            moved(d, f);
            if (f.hasRotationChanged()) rotation(d, f.getLocation().getYaw(), f.getLocation().getPitch());
            else if (d.hasRot) aimSnap(d, 0f, 0f); // a tick without turning is a 0° step (1.6.0 aim snap)
            badPackets(d, f);
        }
        // 1.0.0: every server teleport/position correction makes the client answer with one extra position packet
        // that isn't a game tick. Without this, players being pushed back (walls, claims, lag-backs) looked like Timer.
        else if (d.itemMove && d.samePos && pt == PacketType.Play.Client.USE_ITEM) {
            d.timerBalance -= 50; // 3.4.0
            if (g.rules != null) g.rules.notATick(d);
            d.samePos = false;
        } else if (e.getPacketType() == PacketType.Play.Client.TELEPORT_CONFIRM) {
            d.timerBalance -= 50;
            if (g.rules != null) g.rules.notATick(d);
            d.snapArmed = false; // a server teleport rotates them; not a snap
            d.snapDelta = 0;
            java.util.Arrays.fill(d.rotDeltas, 99f);
        }
    }

    /**
     * A steady tick stream that goes quiet for 140 ms+ means lag on their side. 1.21.2+ clients send tick-end every
     * tick and 1.8 clients a movement packet every tick. 1.6.0: 1.9-1.21.1 clients are covered too, through their
     * movement packets; those only come every tick while moving, so a gap only counts when the stream was steady
     * (the gap before it was a normal tick), not when they just started moving again.
     */
    private void stall(PacketReceiveEvent e, PData d, long now) {
        var cv = e.getUser().getClientVersion();
        if (cv == null) return;
        var t = e.getPacketType();
        boolean modern = cv.isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_21_2);
        boolean legacy = cv.isOlderThan(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_9);
        boolean tick = modern ? t == PacketType.Play.Client.CLIENT_TICK_END : WrapperPlayClientPlayerFlying.isFlying(t);
        if (!tick) return;
        long last = d.lagLastNs;
        d.lagLastNs = now;
        if (last == 0) return;
        long ms = (now - last) / 1_000_000L;
        long prev = d.lagPrevGapMs;
        d.lagPrevGapMs = ms;
        boolean steady = modern || legacy || prev <= 70;
        if (ms >= 140 && ms <= 3000 && steady) d.lagAt = System.currentTimeMillis();
    }

    /** 1.6.0: every flag from the network thread goes through the same skip rules as main-thread checks (bypass, creative, quit). */
    private void flagLater(PData d, String check, String text) {
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p != null && !g.skip(p, d, check)) g.alerts.flag(d, check, text, 1);
        });
    }

    /** Values no real client can send. */
    private void badPackets(PData d, WrapperPlayClientPlayerFlying f) {
        if (!g.packetCheck(d, "badpackets")) return;
        String why = null;
        var l = f.getLocation();
        if (f.hasRotationChanged() && (Float.isNaN(l.getPitch()) || Math.abs(l.getPitch()) > 90.01f)) why = "pitch " + l.getPitch() + " (a client clamps it to 90)";
        else if (f.hasPositionChanged() && (Double.isNaN(l.getX()) || Double.isNaN(l.getY()) || Double.isNaN(l.getZ()) || Math.abs(l.getX()) > 3.0E7 || Math.abs(l.getZ()) > 3.0E7))
            why = "position outside the world";
        if (why == null) return;
        flagLater(d, "badpackets", "sent an impossible movement packet: " + why);
    }

    static final int PING_BASE = 27000; // our ping ids (short-safe for 1.8 clients through ViaVersion)
    private final java.util.concurrent.atomic.AtomicInteger pingSeq = new java.util.concurrent.atomic.AtomicInteger();

    int nextPingId() {
        return PING_BASE + Math.floorMod(pingSeq.getAndIncrement(), 4000);
    }

    /** 1.9.0: client-view pings (one a tick) use their own ids, short-safe for 1.8 clients through ViaRewind. */
    static final int SIGHT_BASE = 31000, SIGHT_IDS = 1700;
    private final java.util.concurrent.atomic.AtomicInteger sightSeq = new java.util.concurrent.atomic.AtomicInteger();

    int nextSightPingId() {
        return SIGHT_BASE + Math.floorMod(sightSeq.getAndIncrement(), SIGHT_IDS);
    }

    @Override
    public void onPacketSend(PacketSendEvent e) {
        if (e.getUser() == null) return;
        boolean clean = e.getLastUsedWrapper() == null;
        int at = clean ? ByteBufHelper.readerIndex(e.getByteBuf()) : 0;
        try {
            look(e);
        } finally {
            if (clean) unread(e, at);
        }
    }

    private void look(PacketSendEvent e) {
        if (g.kit != null) g.kit.send(e);
        if (g.proto != null) g.proto.send(e);
        if (g.sight != null) g.sight.send(e);
        if (g.motion != null) g.motion.send(e);
        if (g.rules != null) g.rules.send(e);
        if (g.acts != null) g.acts.send(e);
        if (e.getPacketType() != PacketType.Play.Server.ENTITY_VELOCITY) return;
        boolean mo = g.motion != null && g.motion.enabled();
        if (!g.cb("checks.kbverify.enabled", true) && !mo) return;
        WrapperPlayServerEntityVelocity w = new WrapperPlayServerEntityVelocity(e);
        if (w.getEntityId() != e.getUser().getEntityId()) return; // only their own knockback
        UUID id = e.getUser().getUUID();
        PData d = id == null ? null : g.dataAsync(id);
        if (d == null || !g.packetCheck(d, "kbverify") && !mo) return;
        var v = w.getVelocity();
        int pid = nextPingId();
        if (d.kbPings.size() > 20) d.kbPings.clear(); // never answered (lag); start over
        double[] kv = {v.x, v.y, v.z};
        d.kbPings.put(pid, kv);
        if (g.motion != null) g.motion.knockbackSent(d, kv);
        var user = e.getUser();
        e.getTasksAfterSend().add(() -> user.sendPacketSilently(new WrapperPlayServerPing(pid)));
    }

    /** The first movement after the client answered our ping is the tick the knockback was applied in. */
    private void moved(PData d, WrapperPlayClientPlayerFlying f) {
        double[] kb = d.kbArmed;
        boolean pos = f.hasPositionChanged();
        double x = f.getLocation().getX(), y = f.getLocation().getY(), z = f.getLocation().getZ();
        d.samePos = d.itemMove && d.hasPos && pos && f.hasRotationChanged() && x == d.lastX && y == d.lastY && z == d.lastZ;
        if (kb != null && d.hasPos && !d.samePos) {
            d.kbArmed = null;
            double dx = pos ? x - d.lastX : 0, dy = pos ? y - d.lastY : 0, dz = pos ? z - d.lastZ : 0;
            double[] got = {kb[0], kb[1], kb[2], dx, dy, dz};
            Bukkit.getScheduler().runTask(g, () -> g.deep.knockback(d, got));
        }
        if (pos && d.hasPos && g.kit != null) g.kit.moved(d, x - d.lastX, y - d.lastY, z - d.lastZ);
        if (pos) {
            d.lastX = x;
            d.lastY = y;
            d.lastZ = z;
            d.hasPos = true;
        }
    }

    // ---------------------------------------------------------------- aim statistics (suspicion only, see Deep.lure)

    /** Smallest step a real mouse can make at 0% sensitivity: (0*0.6+0.2)^3 * 8 * 0.15. */
    private static final double MIN_MOUSE_STEP = 0.2 * 0.2 * 0.2 * 8 * 0.15;

    private static double fgcd(double a, double b) {
        if (a < b) {
            double t = a;
            a = b;
            b = t;
        }
        int guard = 0;
        while (b > 0.0008 && guard++ < 60) {
            double r = a % b;
            a = b;
            b = r;
        }
        return a;
    }

    private void rotation(PData d, float yaw, float pitch) {
        if (!d.hasRot) {
            d.lastYaw = yaw;
            d.lastPitch = pitch;
            d.hasRot = true;
            return;
        }
        double dy = yaw - d.lastYaw, dp = pitch - d.lastPitch;
        d.lastYaw = yaw;
        d.lastPitch = pitch;
        aimSnap(d, (float) Math.abs(dy), (float) Math.abs(dp));
        long ms = System.currentTimeMillis();
        if (ms > d.fightUntil || !g.packetCheck(d, "aimassist")) {
            d.turnN = 0;
            d.pitchStepN = 0;
            return;
        }
        double ady = Math.abs(dy), adp = Math.abs(dp);
        if (ady > 60) return; // teleport / respawn snap
        // 1) mouse grid: every real mouse turn is a whole number of steps of one size, set by the sensitivity
        if (adp > 0.0005 && adp < 8 && Math.abs(pitch) < 89) {
            d.pitchSteps[d.pitchStepN++] = adp;
            if (d.pitchStepN == d.pitchSteps.length) {
                d.pitchStepN = 0;
                double gc = d.pitchSteps[0];
                for (int i = 1; i < d.pitchSteps.length; i++) gc = fgcd(gc, d.pitchSteps[i]);
                if (gc < MIN_MOUSE_STEP * 0.8)
                    suspect(d, 1.0, String.format(Locale.ROOT, "pitch moves aren't on any mouse grid (step %.4f°, a mouse can't go under %.4f°)", gc, MIN_MOUSE_STEP));
            }
        }
        // 2) flat speed + 3) axis lock, measured over one continuous turn
        if (ady > 1.5) {
            d.turn[d.turnN % d.turn.length] = ady;
            d.turnN++;
            d.turnTicks++;
            d.turnYaw += ady;
            if (adp > 0) d.turnPitchMoved = true;
            if (d.turnN >= d.turn.length) {
                double mean = 0;
                for (double t : d.turn) mean += t;
                mean /= d.turn.length;
                double var = 0;
                for (double t : d.turn) var += (t - mean) * (t - mean);
                double cv = Math.sqrt(var / d.turn.length) / mean;
                if (mean > 2 && cv < 0.02) {
                    suspect(d, 1.0, String.format(Locale.ROOT, "turned at one flat speed for %d ticks (%.1f°/tick, %.1f%% variation; hands speed up and brake)", d.turn.length, mean, cv * 100));
                    d.turnN = 0;
                }
            }
        } else {
            if (d.turnYaw >= 90 && d.turnTicks >= 6 && !d.turnPitchMoved && Math.abs(pitch) < 80)
                suspect(d, 1.0, String.format(Locale.ROOT, "turned %.0f° sideways with the pitch locked dead still", d.turnYaw));
            d.turnN = 0;
            d.turnTicks = 0;
            d.turnYaw = 0;
            d.turnPitchMoved = false;
        }
    }

    /**
     * 1.6.0 aim snap: kill auras and "silent aim" turn the head straight onto the target in the tick of the hit and
     * then stop dead. A hand flicking that far speeds up over a tick or two before it and slows down after it. So a
     * hit counts when the rotation sent with it jumps more than snap-degrees while the tick before it and the tick
     * after it were almost still. Pattern check, alert only (never freezes, never cancels).
     */
    private void aimSnap(PData d, float ady, float adp) {
        float turn = (float) Math.hypot(Math.min(ady, 360 - Math.min(360, ady)), adp); // yaw wrap-around
        int n = d.rotDeltas.length;
        float b1 = d.rotDeltas[(d.rotDeltaN + n - 1) % n], b2 = d.rotDeltas[(d.rotDeltaN + n - 2) % n];
        d.rotDeltas[d.rotDeltaN] = turn;
        d.rotDeltaN = (d.rotDeltaN + 1) % n;
        double still = g.cd("checks.aimsnap.still-degrees", 1.5), snapMin = g.cd("checks.aimsnap.snap-degrees", 35);
        if (d.snapDelta > 0) { // the tick after a post-attack snap: was it a dead stop?
            float snap = d.snapDelta;
            d.snapDelta = 0;
            if (turn <= still) snapViolation(d, snap);
        }
        if (!d.snapArmed) return;
        d.snapArmed = false; // this is the rotation sent right after the attack
        if (System.currentTimeMillis() > d.fightUntil) return;
        if (turn >= snapMin && turn <= 150 && b1 <= still) d.snapDelta = turn; // still -> snap (with the hit) -> ?
        else if (b1 >= snapMin && b1 <= 150 && b2 <= still && turn <= still) snapViolation(d, b1); // still -> snap -> hit -> still
    }

    private void snapViolation(PData d, float snap) {
        if (!g.packetCheck(d, "aimsnap")) return;
        long wall = System.currentTimeMillis();
        synchronized (d.snapViol) {
            d.snapViol.addLast(wall);
            while (!d.snapViol.isEmpty() && wall - d.snapViol.peekFirst() > 30_000) d.snapViol.pollFirst();
            if (d.snapViol.size() < g.ci("checks.aimsnap.buffer", 4)) return;
            int c = d.snapViol.size();
            d.snapViol.clear();
            flagLater(d, "aimsnap", String.format(Locale.ROOT, "snapped %.0f° onto the target in the tick of a hit, from and back to a dead stop (%d times in 30 s)", snap, c));
        }
    }

    private void suspect(PData d, double add, String why) {
        long ms = System.currentTimeMillis();
        double s = d.aimSus * Math.pow(0.5, (ms - d.aimSusAt) / 10_000.0); // halves every 10 s
        d.aimSus = s + add;
        d.aimSusAt = ms;
        d.aimWhy = why;
        Bukkit.getScheduler().runTask(g, () -> g.deep.aimSuspect(d, why));
    }

    private void clicks(PData d, long now) {
        if (!g.packetCheck(d, "clicks")) return;
        long ms = System.currentTimeMillis();
        if (d.digging || ms - d.digAt < 350 || ms - d.placeAt < 150 || ms - d.interactAt < 150) {
            d.gapCount = 0;
            d.lastSwingNs = now;
            return;
        }
        long gap = d.lastSwingNs == 0 ? Long.MAX_VALUE : (now - d.lastSwingNs) / 1_000_000L;
        d.lastSwingNs = now;
        if (gap > 250) {
            d.gapCount = 0;
            return;
        }
        d.gaps[d.gapPos] = gap;
        d.gapPos = (d.gapPos + 1) % d.gaps.length;
        if (++d.gapCount < d.gaps.length) return;
        d.gapCount = 0;
        double mean = 0;
        for (long l : d.gaps) mean += l;
        mean /= d.gaps.length;
        double var = 0;
        for (long l : d.gaps) var += (l - mean) * (l - mean);
        double sd = Math.sqrt(var / d.gaps.length);
        double max = g.cd("checks.clicks.max-consistency-ms", 9);
        // 1.8.1: drag and butterfly clicking (gaps under ~45 ms, 22+ CPS) are steady by nature: the button bounces at
        // the rate the finger drags. Those players are judged by max-cps only, never by how even the gaps are.
        double minGap = g.cd("checks.clicks.consistency-min-gap-ms", 45);
        if (mean >= minGap && mean < 125 && sd < max) {
            flagLater(d, "clicks", String.format(Locale.ROOT, "40 clicks %.0f ms apart, only %.1f ms variation (people vary 20+ ms)", mean, sd));
            return;
        }
        // 1.1.0: the shape of the spread, over the last 120 clicks. Human gaps bunch up with a long tail (positive
        // kurtosis, right skew). "Randomised" clickers draw gaps evenly from a range: a flat spread, excess kurtosis
        // near -1.2 and no skew. (Butterfly clicking is two-humped and lands lower, under -1.45.)
        for (long l : d.gaps) {
            d.gapHist[d.gapHistPos] = l;
            d.gapHistPos = (d.gapHistPos + 1) % d.gapHist.length;
            if (d.gapHistN < d.gapHist.length) d.gapHistN++;
        }
        int doubles = 0;
        double restMean = 0;
        int rest = 0;
        for (long l : d.gaps) {
            if (l <= 2) doubles++;
            else {
                restMean += l;
                rest++;
            }
        }
        restMean = rest == 0 ? 0 : restMean / rest;
        if (d.gapHistN == d.gapHist.length) {
            int n = d.gapHist.length;
            double hm = 0;
            for (long l : d.gapHist) hm += l;
            hm /= n;
            double m2 = 0, m3 = 0, m4 = 0;
            for (long l : d.gapHist) {
                double z = l - hm;
                m2 += z * z;
                m3 += z * z * z;
                m4 += z * z * z * z;
            }
            m2 /= n;
            double skew = m2 == 0 ? 0 : (m3 / n) / Math.pow(m2, 1.5);
            double kurt = m2 == 0 ? 0 : (m4 / n) / (m2 * m2) - 3;
            double kMin = g.cd("checks.clicks.flat-kurtosis-min", -1.45), kMax = g.cd("checks.clicks.flat-kurtosis-max", -0.95);
            if (g.cb("checks.clicks.log-stats", false))
                g.getLogger().info(String.format(Locale.ROOT, "click stats %s: mean %.0f sd %.1f kurtosis %.2f skew %.2f doubles %d", d.name, hm, Math.sqrt(m2), kurt, skew, doubles));
            if (hm >= minGap && hm < 125 && kurt > kMin && kurt < kMax && Math.abs(skew) < 0.25) {
                d.gapHistN = 0;
                flagLater(d, "clicks", String.format(Locale.ROOT, "click gaps spread evenly like a random number generator (kurtosis %.2f, skew %.2f over 120 clicks; people are > 0)", kurt, skew));
            }
        }
        // double-click macros / debounce abuse: every click arrives as a pair in the same instant
        if (doubles >= g.ci("checks.clicks.double-min", 14) && restMean > 70) {
            flagLater(d, "clicks", String.format(Locale.ROOT, "%d of 40 clicks came as instant pairs (0-2 ms apart) while the rest were %.0f ms apart", doubles, restMean));
        }
    }

    private void timer(PData d, long now) {
        if (g.rules != null) g.rules.olderClock(d, now);
        if (d.inVehicle || !g.packetCheck(d, "timer")) {
            // 1.6.0: timer is lag-gated now. While a stall's catch-up burst arrives the check is paused, and the
            // balance it banked is dropped, so a lag spike followed by a burst of delayed packets is never "Timer".
            d.timerLast = 0;
            if (d.timerBalance > 0) d.timerBalance = 0;
            return;
        }
        if (d.timerLast == 0) {
            d.timerLast = now;
            return;
        }
        double elapsed = (now - d.timerLast) / 1_000_000.0;
        d.timerLast = now;
        if (g.kit != null) g.kit.gap(d, elapsed, now);
        double b = d.timerBalance + 50 - elapsed;
        if (b < -250) b = -250; // idle clients send nothing; don't let that bank a free burst
        double max = g.cd("checks.timer.max-balance-ms", 300);
        if (b > max) {
            b = 0;
            flagLater(d, "timer", "sent movement faster than 20 ticks a second (" + d.ping + " ms)");
        }
        d.timerBalance = b;
    }
}



