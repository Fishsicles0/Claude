package com.evaderaid.guard;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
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
        UUID id = e.getUser() == null ? null : e.getUser().getUUID();
        if (id == null) return;
        PData d = g.dataAsync(id);
        if (d == null) return;
        long now = System.nanoTime();
        if (e.getPacketType() == PacketType.Play.Client.PONG) {
            int pid = new WrapperPlayClientPong(e).getId();
            if (pid >= PING_BASE && pid < PING_BASE + 4000) {
                e.setCancelled(true); // ours; nobody else asked for it
                double[] v = d.kbPings.remove(pid);
                if (v != null) d.kbArmed = v;
            }
            return;
        }
        if (g.kit != null) g.kit.receive(e, d, now);
        if (e.getPacketType() == PacketType.Play.Client.ANIMATION) clicks(d, now);
        else if (WrapperPlayClientPlayerFlying.isFlying(e.getPacketType())) {
            timer(d, now);
            WrapperPlayClientPlayerFlying f = new WrapperPlayClientPlayerFlying(e);
            moved(d, f);
            if (f.hasRotationChanged()) rotation(d, f.getLocation().getYaw(), f.getLocation().getPitch());
        }
        // 1.0.0: every server teleport/position correction makes the client answer with one extra position packet
        // that isn't a game tick. Without this, players being pushed back (walls, claims, lag-backs) looked like Timer.
        else if (e.getPacketType() == PacketType.Play.Client.TELEPORT_CONFIRM) d.timerBalance -= 50;
    }

    static final int PING_BASE = 27000; // our ping ids (short-safe for 1.8 clients through ViaVersion)
    private final java.util.concurrent.atomic.AtomicInteger pingSeq = new java.util.concurrent.atomic.AtomicInteger();

    @Override
    public void onPacketSend(PacketSendEvent e) {
        if (e.getUser() == null) return;
        if (g.kit != null) g.kit.send(e);
        if (e.getPacketType() != PacketType.Play.Server.ENTITY_VELOCITY) return;
        if (!g.getConfig().getBoolean("checks.kbverify.enabled", true)) return;
        WrapperPlayServerEntityVelocity w = new WrapperPlayServerEntityVelocity(e);
        if (w.getEntityId() != e.getUser().getEntityId()) return; // only their own knockback
        UUID id = e.getUser().getUUID();
        PData d = id == null ? null : g.dataAsync(id);
        if (d == null || !g.packetCheck(d, "kbverify")) return;
        var v = w.getVelocity();
        int pid = PING_BASE + Math.floorMod(pingSeq.getAndIncrement(), 4000);
        if (d.kbPings.size() > 20) d.kbPings.clear(); // never answered (lag); start over
        d.kbPings.put(pid, new double[]{v.x, v.y, v.z});
        var user = e.getUser();
        e.getTasksAfterSend().add(() -> user.sendPacketSilently(new WrapperPlayServerPing(pid)));
    }

    /** The first movement after the client answered our ping is the tick the knockback was applied in. */
    private void moved(PData d, WrapperPlayClientPlayerFlying f) {
        double[] kb = d.kbArmed;
        boolean pos = f.hasPositionChanged();
        double x = f.getLocation().getX(), y = f.getLocation().getY(), z = f.getLocation().getZ();
        if (kb != null && d.hasPos) {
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
        double max = g.getConfig().getDouble("checks.clicks.max-consistency-ms", 9);
        if (mean < 125 && sd < max) {
            String detail = String.format(Locale.ROOT, "40 clicks %.0f ms apart, only %.1f ms variation (people vary 20+ ms)", mean, sd);
            Bukkit.getScheduler().runTask(g, () -> g.alerts.flag(d, "clicks", detail, 1));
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
            double kMin = g.getConfig().getDouble("checks.clicks.flat-kurtosis-min", -1.45), kMax = g.getConfig().getDouble("checks.clicks.flat-kurtosis-max", -0.95);
            if (g.getConfig().getBoolean("checks.clicks.log-stats", false))
                g.getLogger().info(String.format(Locale.ROOT, "click stats %s: mean %.0f sd %.1f kurtosis %.2f skew %.2f doubles %d", d.name, hm, Math.sqrt(m2), kurt, skew, doubles));
            if (hm < 125 && kurt > kMin && kurt < kMax && Math.abs(skew) < 0.25) {
                d.gapHistN = 0;
                String detail = String.format(Locale.ROOT, "click gaps spread evenly like a random number generator (kurtosis %.2f, skew %.2f over 120 clicks; people are > 0)", kurt, skew);
                Bukkit.getScheduler().runTask(g, () -> g.alerts.flag(d, "clicks", detail, 1));
            }
        }
        // double-click macros / debounce abuse: every click arrives as a pair in the same instant
        if (doubles >= g.getConfig().getInt("checks.clicks.double-min", 14) && restMean > 70) {
            String detail = String.format(Locale.ROOT, "%d of 40 clicks came as instant pairs (0-2 ms apart) while the rest were %.0f ms apart", doubles, restMean);
            Bukkit.getScheduler().runTask(g, () -> g.alerts.flag(d, "clicks", detail, 1));
        }
    }

    private void timer(PData d, long now) {
        if (d.inVehicle || !g.packetCheck(d, "timer")) {
            d.timerLast = 0;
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
        double max = g.getConfig().getDouble("checks.timer.max-balance-ms", 300);
        if (b > max) {
            b = 0;
            int ping = d.ping;
            Bukkit.getScheduler().runTask(g, () -> g.alerts.flag(d, "timer", "sent movement faster than 20 ticks a second (" + ping + " ms)", 1));
        }
        d.timerBalance = b;
    }
}
