package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.io.File;
import java.util.Locale;
import java.util.Set;

/**
 * The HCF End and Nether as real places to fight (O82-O86):
 * End: no dragon, an arrival plaza with enderman and creeper spawners and a bridge to the main island,
 * an End KOTH by the exit fountain, and a fixed exit that drops you on the south road (never at spawn).
 * Inside the End /f home and /spawn are blocked, so the exit portal is the only way out.
 * Nether: a Nether KOTH chamber. Both KOTHs join the normal KOTH rotation.
 */
final class DimensionSites implements Listener {
    static final int V = 1;
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration data;

    DimensionSites(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "dimsites.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getScheduler().runTaskLater(hcf, this::boot, 260L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::noDragon, 400L, 200L);
    }

    World end() {
        return Bukkit.getWorld(hcf.worldName + "_the_end");
    }

    World nether() {
        return Bukkit.getWorld(hcf.worldName + "_nether");
    }

    private void save() {
        try {
            data.save(file);
        } catch (Exception ignored) {
        }
    }

    private void boot() {
        StringBuilder log = new StringBuilder("Dimensions:");
        try {
            World en = end();
            if (en != null) {
                noDragon();
                var b = en.getEnderDragonBattle();
                if (b != null) {
                    b.setPreviouslyKilled(true);
                    if (!data.getBoolean("end.exit-made", false)) {
                        b.generateEndPortal(true); // the vanilla exit fountain, lit
                        data.set("end.exit-made", true);
                    }
                }
                if (data.getInt("end.v", 0) < V) {
                    buildEnd(en);
                    data.set("end.v", V);
                    save();
                }
                Location ex = exit();
                log.append(" End: no dragon, exit fountain lit -> south road ").append(ex == null ? "?" : ex.getBlockX() + " " + ex.getBlockY() + " " + ex.getBlockZ())
                        .append(", spawners ").append(data.getString("end.spawners", "?")).append(", KOTH End ").append(hcf.koth.has("End") ? "ok" : "missing").append(".");
                Bukkit.getScheduler().runTaskLater(hcf, () -> hcf.getLogger().info("End check: " + en.getEntitiesByClass(org.bukkit.entity.Enderman.class).size()
                        + " endermen loaded after 2 minutes (natural spawning " + (hcf.endMobs(en) ? "on" : "off") + ")."), 2400L);
            } else log.append(" no End world.");
            World ne = nether();
            if (ne != null) {
                if (data.getInt("nether.v", 0) < V) {
                    buildNether(ne);
                    data.set("nether.v", V);
                    save();
                }
                log.append(" Nether KOTH ").append(hcf.koth.has("Nether") ? "ok at " + data.getString("nether.koth", "?") : "missing").append(".");
            }
        } catch (Throwable t) {
            log.append(" failed: ").append(t);
        }
        hcf.getLogger().info(log.toString());
    }

    /** O84: no Ender Dragon (and no healing crystals) in the HCF End. */
    private void noDragon() {
        World en = end();
        if (en == null) return;
        for (EnderDragon d : en.getEntitiesByClass(EnderDragon.class)) d.remove();
        for (EnderCrystal c : en.getEntitiesByClass(EnderCrystal.class)) c.remove();
        var b = en.getEnderDragonBattle();
        if (b != null && b.getBossBar() != null) b.getBossBar().removeAll();
    }

    private void set(World w, int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(m, false);
    }

    private void buildEnd(World w) {
        // arrival plaza round the vanilla obsidian platform (100, 48, 0); the 5x5 in the middle is the game's own
        for (int x = 90; x <= 114; x++)
            for (int z = -11; z <= 11; z++) {
                if (x >= 98 && x <= 102 && z >= -2 && z <= 2) continue;
                boolean rim = x == 90 || x == 114 || Math.abs(z) == 11;
                set(w, x, 48, z, rim ? Material.PURPUR_PILLAR : (x + z) % 2 == 0 ? Material.END_STONE_BRICKS : Material.PURPUR_BLOCK);
                for (int y = 49; y <= 52; y++) set(w, x, y, z, Material.AIR);
            }
        // spawners: two enderman (pearls), one creeper (gunpowder); no lights near them, the End has none of its own
        int[][] sp = {{106, 49, 8}, {106, 49, -8}, {94, 49, 8}};
        EntityType[] ty = {EntityType.ENDERMAN, EntityType.ENDERMAN, EntityType.CREEPER};
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < sp.length; i++) {
            Block b = w.getBlockAt(sp[i][0], sp[i][1], sp[i][2]);
            b.setType(Material.SPAWNER, false);
            WorldBuilds.fast(b, ty[i]);
            s.append(s.length() > 0 ? ", " : "").append(ty[i]).append(" ").append(sp[i][0]).append(" ").append(sp[i][1]).append(" ").append(sp[i][2]);
        }
        data.set("end.spawners", s.toString());
        // a 3-wide bridge west to the main island, climbing as the island rises
        int y = 48, x = 89;
        for (; x > 0; x--) {
            int top = w.getHighestBlockYAt(x, 0);
            boolean ground = !w.getBlockAt(x, top, 0).getType().isAir() && top >= 30;
            if (ground && top < y) break;
            if (ground && top >= y) {
                if (top - y > 12) break;
                y++;
            }
            for (int z = -1; z <= 1; z++) {
                set(w, x, y, z, z == 0 ? Material.PURPUR_BLOCK : Material.END_STONE_BRICKS);
                for (int a = 1; a <= 3; a++) set(w, x, y + a, z, Material.AIR);
            }
            if (ground && top <= y) break;
        }
        data.set("end.bridge-to", x);
        // the End KOTH: a purpur pad north of the exit fountain
        int kx = 0, kz = -26, fy = Math.max(55, w.getHighestBlockYAt(kx, kz));
        for (int dx = -5; dx <= 5; dx++)
            for (int dz = -5; dz <= 5; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                set(w, kx + dx, fy, kz + dz, r == 5 ? Material.PURPUR_PILLAR : r <= 1 ? Material.OBSIDIAN : (dx + dz) % 2 == 0 ? Material.PURPUR_BLOCK : Material.END_STONE_BRICKS);
                for (int h = 1; h <= 7; h++) set(w, kx + dx, fy + h, kz + dz, Material.AIR);
                for (int h = 1; h <= 6 && fy - h > 0; h++)
                    if (w.getBlockAt(kx + dx, fy - h, kz + dz).getType().isAir()) set(w, kx + dx, fy - h, kz + dz, Material.END_STONE);
            }
        for (int[] o : new int[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}}) {
            for (int h = 1; h <= 5; h++) set(w, kx + o[0], fy + h, kz + o[1], Material.PURPUR_PILLAR);
            set(w, kx + o[0], fy + 6, kz + o[1], Material.END_ROD);
        }
        hcf.koth.addZone(new Koth.Zone("End", w.getName(), kx - 3, fy - 1, kz - 3, kx + 3, fy + 6, kz + 3));
        hcf.save();
        hcf.getLogger().info("End built: plaza and spawners at x 90-114, bridge to x " + x + ", End KOTH at " + kx + " " + fy + " " + kz + ".");
    }

    private void buildNether(World w) {
        int cx = hcf.getConfig().getInt("nether-koth.x", 0), cz = hcf.getConfig().getInt("nether-koth.z", 140), fy = hcf.getConfig().getInt("nether-koth.y", 70);
        int R = 9;
        for (int dx = -R - 1; dx <= R + 1; dx++)
            for (int dz = -R - 1; dz <= R + 1; dz++)
                for (int y = fy - 2; y <= fy + 9; y++) {
                    boolean shell = Math.abs(dx) > R || Math.abs(dz) > R || y == fy + 9 || y < fy;
                    Block b = w.getBlockAt(cx + dx, y, cz + dz);
                    if (shell) {
                        if (b.isLiquid() || y < fy) b.setType(Material.NETHER_BRICKS, false); // seal lava out, keep the openings
                    } else if (y == fy) {
                        int r = Math.max(Math.abs(dx), Math.abs(dz));
                        b.setType(r <= 3 ? Material.RED_NETHER_BRICKS : r % 3 == 0 ? Material.CHISELED_NETHER_BRICKS : Material.NETHER_BRICKS, false);
                    } else b.setType(Material.AIR, false);
                }
        for (int[] o : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) {
            for (int h = 1; h <= 4; h++) set(w, cx + o[0], fy + h, cz + o[1], Material.NETHER_BRICK_FENCE);
            set(w, cx + o[0], fy + 5, cz + o[1], Material.SHROOMLIGHT);
        }
        hcf.koth.addZone(new Koth.Zone("Nether", w.getName(), cx - 3, fy - 1, cz - 3, cx + 3, fy + 6, cz + 3));
        hcf.save();
        data.set("nether.koth", cx + " " + fy + " " + cz);
        hcf.getLogger().info("Nether KOTH built at " + cx + " " + fy + " " + cz + ".");
    }

    /** The fixed End exit: on the south road just past the warzone (config end-exit-z). */
    Location exit() {
        World w = hcf.world();
        if (w == null) return null;
        int z = hcf.getConfig().getInt("end-exit-z", hcf.warzoneRadius + 20);
        // X27: a random one of the four roads each time (facing spawn), so no single exit gets camped
        int r = hcf.getConfig().getBoolean("end-exit-random", true) ? java.util.concurrent.ThreadLocalRandom.current().nextInt(4) : 0;
        int x = r == 2 ? z : r == 3 ? -z : 0, zz = r == 0 ? z : r == 1 ? -z : 0;
        float yaw = r == 0 ? 180f : r == 1 ? 0f : r == 2 ? 90f : -90f;
        int y = w.getHighestBlockYAt(x, zz) + 1;
        return new Location(w, x + 0.5, y, zz + 0.5, yaw, 0f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExit(PlayerPortalEvent e) {
        World en = end();
        if (en == null || e.getFrom().getWorld() != en || e.getCause() != PlayerTeleportEvent.TeleportCause.END_PORTAL) return;
        Location ex = exit();
        if (ex == null) return;
        e.setTo(ex);
        e.setCanCreatePortal(false);
    }

    /** Paper can skip the portal event for the End exit (credits); catch the arrival too. */
    @EventHandler
    public void onArrive(PlayerChangedWorldEvent e) {
        World en = end();
        Player p = e.getPlayer();
        if (en == null) return;
        if (e.getFrom() == en && hcf.world() != null && p.getWorld() == hcf.world() && hcf.inSafezone(p.getLocation()) && p.getHealth() > 0) {
            Location ex = exit();
            if (ex != null && System.currentTimeMillis() - lastPortal(p) < 3000) p.teleport(ex);
        }
        if (p.getWorld() == en)
            EvadeHCF.msg(p, "&5&lTHE END &8» &7Enderman and creeper spawners round this plaza. Cross the bridge west; the exit fountain drops you at the end of &fa random road&7. &c/f home and /spawn don't work here.");
    }

    private final java.util.Map<java.util.UUID, Long> portalAt = new java.util.HashMap<>();

    private long lastPortal(Player p) {
        return portalAt.getOrDefault(p.getUniqueId(), 0L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPortalSeen(PlayerPortalEvent e) {
        if (e.getFrom().getWorld() == end()) portalAt.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPortalTp(PlayerTeleportEvent e) {
        if (e.getFrom().getWorld() == end() && e.getCause() == PlayerTeleportEvent.TeleportCause.END_PORTAL)
            portalAt.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    private static final Set<String> HOME = Set.of("spawn", "hcf:spawn", "evadehcf:spawn");

    /** O86: from inside the End the exit portal is the only way out. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        World en = end();
        if (en == null || p.getWorld() != en || EvadeHCF.staff(p)) return;
        String[] a = e.getMessage().substring(1).toLowerCase(Locale.ROOT).split("\\s+");
        if (a.length == 0) return;
        boolean team = Set.of("f", "t", "team", "faction", "fac", "hcf:f", "evadehcf:f").contains(a[0]);
        boolean blocked = HOME.contains(a[0]) || a[0].equals("hq") || team && a.length > 1 && Set.of("home", "hq", "stuck").contains(a[1]);
        if (!blocked) return;
        e.setCancelled(true);
        EvadeHCF.bad(p, "You can't use that in the End. Leave through the exit fountain (it drops you on the south road).");
    }
}
