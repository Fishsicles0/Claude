package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * X25: portal trap guard. Outside your own claim nobody can place blocks or pour liquid within 2 blocks of a Nether
 * portal. Anyone who still arrives in a boxed-in portal is moved to the nearest open spot after 5 seconds.
 * X28: End arrival grace. For 5 seconds after arriving in the End you can't be hit; hitting someone ends it.
 */
final class PortalGuard implements Listener {
    private final EvadeHCF hcf;
    private final Map<UUID, Long> grace = new HashMap<>();

    PortalGuard(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    static boolean nearPortal(Block b) {
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++)
                    if (b.getRelative(dx, dy, dz).getType() == Material.NETHER_PORTAL) return true;
        return false;
    }

    private boolean blocked(Player p, Block b) {
        if (!hcf.inMap(b.getLocation()) || EvadeHCF.staff(p) && p.getGameMode() == org.bukkit.GameMode.CREATIVE) return false;
        Team own = hcf.claimAt(b.getLocation());
        if (own != null && own == hcf.team(p)) return false;
        return nearPortal(b);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (e.getBlockPlaced().getType() == Material.OBSIDIAN || e.getBlockPlaced().getType() == Material.NETHER_PORTAL) return; // repairing a frame is fine
        if (!blocked(e.getPlayer(), e.getBlockPlaced())) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "No building within 2 blocks of a portal outside your own claim.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (!blocked(e.getPlayer(), e.getBlock())) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "No liquids within 2 blocks of a portal outside your own claim.");
    }

    /** Arrival by Nether portal: if the portal is boxed in, move the player out after 5 seconds. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPortal(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL || e.getTo() == null || !hcf.inMap(e.getTo())) return;
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline() || p.isDead()) return;
            Location at = p.getLocation();
            if (open(at.getBlock())) return;
            EvadeHCF.msg(p, "&7This portal looks boxed in. You'll be moved to open ground in &f5 seconds &7unless you move.");
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (!p.isOnline() || p.isDead() || p.getWorld() != at.getWorld() || p.getLocation().distanceSquared(at) > 4) return;
                Location free = nearestOpen(at);
                if (free == null) {
                    EvadeHCF.bad(p, "No open ground near this portal. Use the portal to go back, or dig out.");
                    return;
                }
                p.teleport(free, PlayerTeleportEvent.TeleportCause.PLUGIN);
                EvadeHCF.msg(p, "&aMoved you out of a boxed-in portal.");
            }, 100L);
        }, 10L);
    }

    private static boolean passable(Block b) {
        return b.isPassable() && !b.isLiquid() && b.getType() != Material.NETHER_PORTAL && b.getType() != Material.FIRE;
    }

    private static boolean standable(Block feet) {
        Block below = feet.getRelative(0, -1, 0);
        return passable(feet) && passable(feet.getRelative(0, 1, 0)) && below.getType().isSolid() && below.getType() != Material.MAGMA_BLOCK;
    }

    /** True when the player can walk out: a standable spot right next to the portal column. */
    private static boolean open(Block feet) {
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}})
            for (int dy = -1; dy <= 1; dy++) {
                Block b = feet.getRelative(o[0], dy, o[1]);
                if (b.getType() != Material.NETHER_PORTAL && standable(b)) return true;
            }
        return false;
    }

    static Location nearestOpen(Location at) {
        World w = at.getWorld();
        Block c = at.getBlock();
        for (int r = 2; r <= 10; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy = -3; dy <= 3; dy++) {
                        Block b = c.getRelative(dx, dy, dz);
                        if (b.getY() <= w.getMinHeight() + 1 || b.getY() >= w.getMaxHeight() - 2) continue;
                        if (standable(b) && !nearPortal(b)) return b.getLocation().add(0.5, 0, 0.5).setDirection(at.getDirection());
                    }
                }
        return null;
    }

    // ---------- X28 ----------

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld().getEnvironment() == World.Environment.THE_END && hcf.inMap(p.getLocation())) {
            grace.put(p.getUniqueId(), System.currentTimeMillis() + 5000L);
            p.sendActionBar(EvadeHCF.c("&5Arrival grace: &f5 s &7(hitting someone ends it)"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player a = e.getDamager() instanceof Player pa ? pa
                : e.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player ps ? ps : null;
        if (a != null) grace.remove(a.getUniqueId());
        if (!(e.getEntity() instanceof Player v)) return;
        Long until = grace.get(v.getUniqueId());
        if (until == null) return;
        if (System.currentTimeMillis() > until) {
            grace.remove(v.getUniqueId());
            return;
        }
        if (a != null && a != v) {
            e.setCancelled(true);
            a.sendActionBar(EvadeHCF.c("&7" + v.getName() + " just arrived in the End (5 s grace)."));
        }
    }
}
