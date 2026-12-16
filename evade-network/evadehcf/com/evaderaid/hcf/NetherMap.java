package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The downloaded HCF Nether map (Dec 16): walled spawn hall at 0,0 (floor y60, vanilla portal at x -1..1 y66..69 z1),
 * four roads |x| or |z| <= 11 out to about 1050, fortresses with 23 blaze spawners, map edge at about +-1136.
 *  - On boot every map blaze spawner gets the grinder speed (WorldBuilds.fast), from config nether-map.spawners.
 *  - The spawn hall's portal goes back to the HCF plaza (in front of the Nether gate, config spawn-portals.return),
 *    never through vanilla portal search, which would build a frame in the middle of spawn.
 */
final class NetherMap implements Listener {
    /** Blaze spawners in the map as shipped (from scanning its region files). */
    static final List<String> MAP_SPAWNERS = List.of(
            "-92 69 -433", "-322 76 -293", "-316 76 -280", "-62 56 -894", "-46 56 -885", "-83 70 -1122", "-130 76 -1113",
            "-225 70 149", "-225 70 224", "-69 63 588", "-91 63 603", "-165 70 876", "-165 70 932", "-961 70 81", "-867 76 126",
            "-1104 56 -117", "243 64 -437", "73 59 -917", "107 59 -883", "158 64 727", "198 58 737", "828 56 91", "859 62 104");

    private final EvadeHCF hcf;

    NetherMap(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskLater(hcf, this::boot, 320L);
    }

    World nether() {
        return Bukkit.getWorld(hcf.worldName + "_nether");
    }

    List<String> spawners() {
        List<String> l = hcf.getConfig().getStringList("nether-map.spawners");
        return l.isEmpty() ? MAP_SPAWNERS : l;
    }

    private void boot() {
        World n = nether();
        if (n == null || !hcf.getConfig().getBoolean("nether-map.enabled", true)) return;
        List<String> sp = spawners();
        int[] done = {0, 0, sp.size()};
        List<String> missing = new ArrayList<>();
        for (String s : sp) {
            String[] p = s.trim().split("\\s+");
            int x = Integer.parseInt(p[0]), y = Integer.parseInt(p[1]), z = Integer.parseInt(p[2]);
            EntityType type = p.length > 3 ? EntityType.valueOf(p[3].toUpperCase(java.util.Locale.ROOT)) : EntityType.BLAZE;
            n.getChunkAtAsync(x >> 4, z >> 4).thenAccept(c -> {
                Block b = n.getBlockAt(x, y, z);
                if (b.getType() == Material.SPAWNER) {
                    WorldBuilds.fast(b, type);
                    done[0]++;
                } else missing.add(s + " (" + b.getType() + ")");
                if (++done[1] == done[2])
                    hcf.getLogger().info("Nether map: " + done[0] + "/" + done[2] + " map spawners set to grinder speed"
                            + (missing.isEmpty() ? "." : "; not a spawner: " + String.join(", ", missing)) + " Return portal -> " + describe(returnTo()) + ".");
            });
        }
    }

    private static String describe(Location l) {
        return l == null ? "?" : l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ();
    }

    /** True for a spot inside the Nether spawn hall (where the map's own portal is). */
    boolean atNetherSpawn(Location l) {
        World n = nether();
        if (n == null || l == null || l.getWorld() != n) return false;
        int r = hcf.getConfig().getInt("nether-zones.safezone-radius", 25) + 4;
        return Math.abs(l.getBlockX()) <= r && Math.abs(l.getBlockZ()) <= r;
    }

    /** config spawn-portals.return: "x y z [yaw]" in the HCF overworld; default = in front of the plaza's Nether gate. */
    Location returnTo() {
        World w = hcf.world();
        if (w == null) return null;
        String s = hcf.getConfig().getString("spawn-portals.return", "41 90 -43 0");
        String[] a = s.trim().split("\\s+");
        return new Location(w, Double.parseDouble(a[0]) + 0.5, Double.parseDouble(a[1]), Double.parseDouble(a[2]) + 0.5, a.length > 3 ? Float.parseFloat(a[3]) : 0f, 0f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL || !atNetherSpawn(e.getFrom())) return;
        Location to = returnTo();
        if (to == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (!p.isOnline() || p.isDead()) return;
            p.teleport(to, PlayerTeleportEvent.TeleportCause.PLUGIN);
            p.playSound(to, org.bukkit.Sound.BLOCK_PORTAL_TRAVEL, 0.3f, 1.3f);
        });
    }

    /** Items and mobs don't ride the spawn hall's portal (it would make the game search for, or build, a portal in spawn). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent e) {
        if (atNetherSpawn(e.getFrom())) e.setCancelled(true);
    }
}
