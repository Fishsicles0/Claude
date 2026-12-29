package com.evaderaid.guard;

import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * 1.9.0: the StoneAC ideas EvadeAC didn't have yet (our own code; StoneAC publishes no source). Each one is built on
 * a hard limit of the real game, so a fast player can't reach it:
 * <ul>
 *   <li><b>autorespawn</b>: the death screen's Respawn button only works after 1 second (20 ticks), so a respawn
 *   that reaches the server sooner than that after the death is software.</li>
 *   <li><b>autoarmor</b>: several armour pieces put on within a few milliseconds of each other.</li>
 *   <li><b>autofish</b>: reeling in faster than the bite could even be seen (ping + a human reaction).</li>
 * </ul>
 */
final class Stone implements Listener {
    private final EvadeGuard g;
    private final Map<UUID, Long> deathAt = new HashMap<>();
    private final Map<UUID, ArrayDeque<long[]>> armour = new HashMap<>();
    private final Map<UUID, Long> biteAt = new HashMap<>();
    private final Map<UUID, ArrayDeque<Long>> fishViol = new HashMap<>();

    Stone(EvadeGuard g) {
        this.g = g;
    }

    void forget(UUID id) {
        deathAt.remove(id);
        armour.remove(id);
        biteAt.remove(id);
        fishViol.remove(id);
    }

    // ================================================================ auto respawn

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        deathAt.put(e.getEntity().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Long at = deathAt.remove(p.getUniqueId());
        if (at == null) return;
        PData d = g.data(p);
        if (d == null || g.skip(p, d, "autorespawn")) return;
        if (Boolean.TRUE.equals(p.getWorld().getGameRuleValue(GameRule.DO_IMMEDIATE_RESPAWN))) return;
        if (e.getRespawnReason() != PlayerRespawnEvent.RespawnReason.DEATH) return;
        long nowMs = System.currentTimeMillis();
        if (nowMs - d.respawnPacketAt > 1000) return; // a plugin respawned them (KitPvP auto respawn), not the client
        long gap = nowMs - at;
        long min = g.cl("checks.autorespawn.min-ms", 800);
        if (gap < min) g.alerts.flag(d, "autorespawn", "respawned " + gap + " ms after dying; the Respawn button only works after 1 second", 1);
    }

    // ================================================================ auto armour

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        boolean armourMove = e.getSlotType() == InventoryType.SlotType.ARMOR && isArmour(e.getCursor())
                || e.isShiftClick() && e.getSlotType() != InventoryType.SlotType.ARMOR && isArmour(e.getCurrentItem())
                        && e.getView().getTopInventory().getType() == InventoryType.CRAFTING; // putting on, not taking off
        if (!armourMove) return;
        PData d = g.data(p);
        if (d == null || g.skip(p, d, "autoarmor")) return;
        long now = System.currentTimeMillis();
        int part = part(e.getSlotType() == InventoryType.SlotType.ARMOR ? e.getCursor() : e.getCurrentItem());
        ArrayDeque<long[]> q = armour.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
        // 3.1.0: shift + double click moves every copy of one item at once, so the same body part counts once
        q.removeIf(x -> x[1] == part);
        q.addLast(new long[]{now, part});
        long span = g.cl("checks.autoarmor.window-ms", 150);
        while (!q.isEmpty() && now - q.peekFirst()[0] > span) q.pollFirst();
        int need = g.ci("checks.autoarmor.pieces", 3);
        if (q.size() >= need) {
            g.alerts.flag(d, "autoarmor", q.size() + " armour pieces put on within " + (now - q.peekFirst()[0]) + " ms (each one is a separate click)", 1);
            q.clear();
        }
    }

    private static int part(ItemStack i) {
        String n = i == null ? "" : i.getType().name();
        return n.endsWith("_HELMET") ? 0 : n.endsWith("_LEGGINGS") ? 2 : n.endsWith("_BOOTS") ? 3 : 1;
    }

    private static boolean isArmour(ItemStack i) {
        if (i == null) return false;
        String n = i.getType().name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS") || i.getType() == Material.ELYTRA;
    }

    // ================================================================ auto fish

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFish(PlayerFishEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (e.getState() == PlayerFishEvent.State.BITE) {
            biteAt.put(id, System.currentTimeMillis());
            return;
        }
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        Long at = biteAt.remove(id);
        if (at == null) return;
        PData d = g.data(p);
        if (d == null || g.skip(p, d, "autofish")) return;
        long gap = System.currentTimeMillis() - at;
        // the bite reaches them half a ping later and the reel comes back half a ping later
        long min = Math.max(0, d.ping) + g.cl("checks.autofish.reaction-ms", 100);
        ArrayDeque<Long> q = fishViol.computeIfAbsent(id, k -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        if (gap >= min) return;
        q.addLast(now);
        while (!q.isEmpty() && now - q.peekFirst() > 600_000) q.pollFirst();
        if (q.size() >= g.ci("checks.autofish.buffer", 3)) {
            g.alerts.flag(d, "autofish", "reeled in " + gap + " ms after the bite, " + q.size() + " times (ping " + d.ping + " ms; people need 150 ms+ on top)", 1);
            q.clear();
        }
    }
}
