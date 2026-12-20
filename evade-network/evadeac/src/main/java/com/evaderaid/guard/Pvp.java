package com.evaderaid.guard;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;

/**
 * 1.4.0: two "legit looking" PvP helpers that ghost clients (Vape, Drip, Doomsday, Poseidon) sell.
 * <ul>
 * <li>wtap: W-Tap modules let go of W for the same 1-2 ticks right after nearly every hit. People W-tap too, but
 * not on almost every hit with the same timing. Alert only (W-tapping by hand is fair play).</li>
 * <li>autopot: Auto Pot swaps to a splash potion, snaps the view down, throws, and swaps and looks back, all inside
 * a tick or two. A fast human potter needs a few ticks for each step.</li>
 * </ul>
 * Neither cancels anything: both moves are things a person can do, only the machine-perfect pattern is flagged.
 */
final class Pvp implements Listener {
    private final EvadeGuard g;

    Pvp(EvadeGuard g) {
        this.g = g;
        Bukkit.getScheduler().runTaskTimer(g, this::tick, 1L, 1L);
    }

    private org.bukkit.configuration.ConfigurationSection c(String check) {
        return g.section("checks." + check); // 1.6.0: thread-safe copy (read on the network thread)
    }

    private void flagLater(PData d, String check, String text) {
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p != null && !g.skip(p, d, check)) g.alerts.flag(d, check, text, 1);
        });
    }

    // ================================================================ W-Tap (network thread)

    void receive(PacketReceiveEvent e, PData d, PacketTypeCommon t) {
        if (d.bedrock) return;
        ClientVersion v = e.getUser().getClientVersion();
        boolean legacy = v != null && v.isOlderThan(ClientVersion.V_1_9);
        boolean modern = v != null && v.isNewerThanOrEquals(ClientVersion.V_1_21_2);
        if (!legacy && !modern) return; // other versions have no steady tick packet to count with
        // client ticks: 1.21.2+ end every tick with tick_end, 1.8 sends a movement packet every tick
        if ((modern && t == PacketType.Play.Client.CLIENT_TICK_END) || (legacy && WrapperPlayClientPlayerFlying.isFlying(t))) {
            d.wTick++;
            if (d.wArm && d.wTick - d.wAtkTick > 2) { d.wArm = false; wSample(d, -1); }
            if (d.wStopArm && d.wTick - d.wStopTick > 6) { d.wStopArm = false; wSample(d, -1); }
            return;
        }
        if (t == PacketType.Play.Client.ATTACK || (t == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(e).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK)) {
            if (d.kSprint && !d.wArm && !d.wStopArm) { d.wArm = true; d.wAtkTick = d.wTick; }
        } else if (t == PacketType.Play.Client.ENTITY_ACTION) {
            var a = new WrapperPlayClientEntityAction(e).getAction();
            if (a == WrapperPlayClientEntityAction.Action.STOP_SPRINTING && d.wArm) {
                d.wArm = false;
                d.wStopArm = true;
                d.wStopTick = d.wTick;
                d.wStopDelay = (int) (d.wTick - d.wAtkTick);
            } else if (a == WrapperPlayClientEntityAction.Action.START_SPRINTING && d.wStopArm) {
                d.wStopArm = false;
                wSample(d, (int) (d.wTick - d.wStopTick) * 10 + d.wStopDelay);
            }
        }
    }

    /** -1 = sprint hit without a tap; else release ticks * 10 + ticks from hit to release. */
    private void wSample(PData d, int s) {
        if (c("wtap").getBoolean("log", false)) g.getLogger().info("[wtap] " + d.name + " sample " + s);
        if (!g.packetCheck(d, "wtap")) return;
        int size = c("wtap").getInt("sample", 20);
        synchronized (d.wSamples) {
            d.wSamples.addLast(s);
            while (d.wSamples.size() > size) d.wSamples.pollFirst();
            if (d.wSamples.size() < size) return;
            java.util.Map<Integer, Integer> same = new java.util.HashMap<>();
            for (int x : d.wSamples) if (x >= 0) same.merge(x, 1, Integer::sum);
            int top = 0, key = 0;
            for (var en : same.entrySet()) if (en.getValue() > top) { top = en.getValue(); key = en.getKey(); }
            // the same release timing on most sprint hits; people vary by a tick or more and skip hits
            if (top >= size * c("wtap").getDouble("ratio", 0.8)) {
                d.wSamples.clear();
                flagLater(d, "wtap", "W-tapped " + top + " of their last " + size + " sprint hits with the exact same timing ("
                        + (key % 10) + " tick after the hit, released " + (key / 10) + " tick" + (key / 10 == 1 ? "" : "s") + ")");
            }
        }
    }

    // ================================================================ Auto Pot (main thread)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        PData d = g.data(e.getPlayer());
        if (d == null) return;
        long now = System.currentTimeMillis();
        if (d.potAt != 0 && now - d.potAt <= c("autopot").getLong("step-ms", 110)) {
            d.potSwapBack = true;
            d.potSwapBackAt = now;
        }
        d.slotAt = now;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onThrow(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getItem() == null || e.getItem().getType() != Material.SPLASH_POTION) return;
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || g.skip(p, d, "autopot")) return;
        long now = System.currentTimeMillis();
        long step = c("autopot").getLong("step-ms", 110);
        d.potAt = now;
        d.potSwapIn = now - d.slotAt <= step;
        d.potSwapInAt = d.slotAt;
        float pitch = p.getLocation().getPitch();
        d.potSnapDown = pitch >= 60 && d.potPrevPitch < 25;
        d.potSnapBack = false;
        d.potSwapBack = false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLook(PlayerMoveEvent e) {
        PData d = g.data(e.getPlayer());
        if (d == null) return;
        long now = System.currentTimeMillis();
        float pitch = e.getTo().getPitch();
        if (d.potAt != 0 && now > d.potAt && now - d.potAt <= c("autopot").getLong("step-ms", 110)
                && pitch < 25 && e.getFrom().getPitch() >= 60) d.potSnapBack = true;
        d.potPrevPitch = e.getFrom().getPitch();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = g.data(p);
            if (d == null || d.potAt == 0 || now - d.potAt < 300) continue;
            int score = (d.potSwapIn ? 1 : 0) + (d.potSwapBack ? 1 : 0) + (d.potSnapDown ? 1 : 0) + (d.potSnapBack ? 1 : 0);
            String how = (d.potSwapIn ? "swap in, " : "") + (d.potSnapDown ? "look down, " : "") + (d.potSnapBack ? "look back up, " : "") + (d.potSwapBack ? "swap back, " : "");
            d.potAt = 0;
            if (c("autopot").getBoolean("log", false)) g.getLogger().info("[autopot] " + p.getName() + " score " + score + " " + how);
            if (score < c("autopot").getInt("steps", 4) || g.skip(p, d, "autopot")) continue;
            // 1.8.3: fast HCF pot spammers can make each step inside a tick now and then; Auto Pot does the whole
            // swap-in .. swap-back in about two ticks every time. Only count it when the whole thing was that quick.
            long total = d.potSwapBackAt - d.potSwapInAt;
            if (d.potSwapIn && d.potSwapBack && total > c("autopot").getLong("max-total-ms", 220)) continue;
            int b = d.buffer("autopot", now);
            if (b >= c("autopot").getInt("buffer", 2))
                g.alerts.flag(d, "autopot", "threw a splash potion with " + how.substring(0, how.length() - 2)
                        + " each inside one tick, " + b + " times in 20 s (Auto Pot)", 1);
        }
    }
}

