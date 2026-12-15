package com.evaderaid.guard;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.bukkit.Bukkit;

import java.util.Locale;
import java.util.UUID;

/**
 * Only loaded when packetevents is installed. Times packets as they arrive from the network (the main thread only
 * sees them in 50 ms tick batches), for two checks: click spacing (auto clickers) and movement packet rate (timer).
 * It only reads packets; it never changes or drops one.
 */
final class PacketHook extends PacketListenerAbstract {
    private final EvadeGuard g;

    private PacketHook(EvadeGuard g) {
        super(PacketListenerPriority.MONITOR);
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
        if (e.getPacketType() == PacketType.Play.Client.ANIMATION) clicks(d, now);
        else if (WrapperPlayClientPlayerFlying.isFlying(e.getPacketType())) timer(d, now);
        // 1.0.0: every server teleport/position correction makes the client answer with one extra position packet
        // that isn't a game tick. Without this, players being pushed back (walls, claims, lag-backs) looked like Timer.
        else if (e.getPacketType() == PacketType.Play.Client.TELEPORT_CONFIRM) d.timerBalance -= 50;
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
