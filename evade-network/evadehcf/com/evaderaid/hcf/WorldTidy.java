package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/**
 * C8: smart item cleanup. Vanilla's 5-minute despawn does almost all the work; this only thins out a chunk of
 * wilderness or road holding more than 150 items, far (16+ blocks) from every player, outside every claim.
 * Death drops and anything that falls out of a broken block, container or explosion is marked and never removed early,
 * so raid loot is always safe.
 * O63: a light stacker for cows from spawners only (blazes and everything else stay single), at most 2 full stacks per spawner.
 */
final class WorldTidy implements Listener {
    private final EvadeHCF hcf;
    private final NamespacedKey LOOT, STACK;
    static final int CHUNK_CAP = 150, STACK_MAX = 40, MAX_FULL = 2;

    WorldTidy(EvadeHCF hcf) {
        this.hcf = hcf;
        LOOT = new NamespacedKey(hcf, "kept_loot");
        STACK = new NamespacedKey(hcf, "stack");
        Bukkit.getScheduler().runTaskTimer(hcf, this::sweep, 1200L, 1200L);
    }

    private boolean kept(Item i) {
        return i.getPersistentDataContainer().has(LOOT, PersistentDataType.BYTE);
    }

    /** Marks the items that just fell around a spot (next tick, once they exist). */
    private void keepAround(Location at, double r) {
        if (at.getWorld() == null) return;
        Bukkit.getScheduler().runTask(hcf, () -> {
            for (Item i : at.getWorld().getNearbyEntitiesByType(Item.class, at, r))
                if (i.getTicksLived() < 40) i.getPersistentDataContainer().set(LOOT, PersistentDataType.BYTE, (byte) 1);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        if (!e.getKeepInventory() && !e.getDrops().isEmpty()) keepAround(e.getEntity().getLocation(), 3);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        keepAround(e.getBlock().getLocation().add(0.5, 0.5, 0.5), 2);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        keepBox(e.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        keepBox(e.blockList());
    }

    /** One task and one scan over the whole blast: its bounding box, plus a block of slack. */
    private void keepBox(List<Block> blocks) {
        if (blocks.isEmpty()) return;
        World w = blocks.get(0).getWorld();
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (Block b : blocks) {
            x0 = Math.min(x0, b.getX()); y0 = Math.min(y0, b.getY()); z0 = Math.min(z0, b.getZ());
            x1 = Math.max(x1, b.getX()); y1 = Math.max(y1, b.getY()); z1 = Math.max(z1, b.getZ());
        }
        var box = new org.bukkit.util.BoundingBox(x0 - 1, y0 - 1, z0 - 1, x1 + 2, y1 + 2, z1 + 2);
        Bukkit.getScheduler().runTask(hcf, () -> {
            for (Entity en : w.getNearbyEntities(box, x -> x instanceof Item))
                if (en.getTicksLived() < 40) en.getPersistentDataContainer().set(LOOT, PersistentDataType.BYTE, (byte) 1);
        });
    }

    // ---------------------------------------------------------------- cleanup

    private void sweep() {
        if (!hcf.getConfig().getBoolean("item-cleanup.enabled", true)) return;
        int cap = hcf.getConfig().getInt("item-cleanup.chunk-cap", CHUNK_CAP), removed = 0;
        for (World w : Bukkit.getWorlds()) {
            Map<Long, List<Item>> byChunk = new HashMap<>();
            for (Item i : w.getEntitiesByClass(Item.class)) {
                Location l = i.getLocation();
                byChunk.computeIfAbsent(((long) (l.getBlockX() >> 4) << 32) ^ ((l.getBlockZ() >> 4) & 0xffffffffL), x -> new ArrayList<>()).add(i);
            }
            for (List<Item> pile : byChunk.values()) {
                if (pile.size() <= cap) continue;
                Location l = pile.get(0).getLocation();
                if (hcf.inMap(l) && hcf.zone(l) == EvadeHCF.Zone.CLAIM) continue;
                if (!l.getWorld().getNearbyPlayers(l, 24).isEmpty()) continue;
                List<Item> loose = new ArrayList<>();
                for (Item i : pile) if (!kept(i) && !i.isUnlimitedLifetime() && i.customName() == null && i.getNearbyEntities(16, 16, 16).stream().noneMatch(x -> x instanceof Player)) loose.add(i);
                loose.sort(Comparator.comparingInt(Item::getTicksLived).reversed()); // oldest first
                for (int k = 0; k < Math.min(loose.size(), pile.size() - cap); k++) {
                    loose.get(k).remove();
                    removed++;
                }
            }
        }
        if (removed > 0) hcf.getLogger().info("Item cleanup: thinned " + removed + " loose items from crowded chunks (claims, loot and anything near players untouched).");
    }

    // ---------------------------------------------------------------- O63 cow stacker

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.SPAWNER || e.getEntityType() != EntityType.COW) return;
        if (!hcf.getConfig().getBoolean("mob-stacker.cows", true)) return;
        int full = 0;
        for (Cow c : e.getLocation().getNearbyEntitiesByType(Cow.class, 6)) {
            Integer n = c.getPersistentDataContainer().get(STACK, PersistentDataType.INTEGER);
            if (n == null || c.isDead()) continue;
            if (n >= STACK_MAX) {
                full++;
                continue;
            }
            e.setCancelled(true);
            label(c, n + 1);
            return;
        }
        if (full >= MAX_FULL) {
            e.setCancelled(true); // this spawner already has its 2 full stacks
            return;
        }
        if (e.getEntity() instanceof Cow c) label(c, 1);
    }

    private void label(Cow c, int n) {
        c.getPersistentDataContainer().set(STACK, PersistentDataType.INTEGER, n);
        if (n > 1) {
            c.customName(EvadeHCF.c("&e" + n + "x &fCow"));
            c.setCustomNameVisible(true);
        } else {
            c.customName(null);
            c.setCustomNameVisible(false);
        }
    }

    /** Killing a stacked cow drops one cow's loot and leaves the rest of the stack standing. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCowDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Cow c)) return;
        Integer n = c.getPersistentDataContainer().get(STACK, PersistentDataType.INTEGER);
        if (n == null || n <= 1) return;
        Location at = c.getLocation();
        Bukkit.getScheduler().runTask(hcf, () -> at.getWorld().spawn(at, Cow.class, nc -> {
            nc.setAdult();
            label(nc, n - 1);
        }));
    }
}
