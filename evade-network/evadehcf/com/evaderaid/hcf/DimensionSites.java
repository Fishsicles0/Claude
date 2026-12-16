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
    /** Nether site version: 2 = the downloaded HCF Nether map (KOTH moved off the south road to nether-koth x/y/z). */
    static final int NV = 2;
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration data;

    DimensionSites(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "dimsites.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        addNewSections();
        Bukkit.getScheduler().runTaskLater(hcf, this::boot, 260L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::noDragon, 400L, 200L);
    }

    /** 1.60.0: a live config.yml from before has no end-map or koth.zones.end; copy them in once from the jar's config. */
    private void addNewSections() {
        var c = hcf.getConfig();
        var d = c.getDefaults();
        if (d == null) return;
        boolean add = false;
        // 1.60.5: the bigger End KOTH build moves the cap square onto its raised 9x9 platform
        if ("128 55 73 134 62 79".equals(c.getString("end-map.koth", "").trim())) {
            c.set("end-map.koth", d.getString("end-map.koth"));
            add = true;
        }
        for (String path : new String[]{"end-map", "koth.zones.end", "koth.zones.nether", "end-outpost", "nether-outpost"})
            if (!c.contains(path, true) && d.isConfigurationSection(path)) {
                for (String k : d.getConfigurationSection(path).getKeys(true))
                    if (!d.isConfigurationSection(path + "." + k)) c.set(path + "." + k, d.get(path + "." + k));
                add = true;
            }
        if (add) {
            hcf.saveConfig();
            hcf.getLogger().info("config.yml: added missing End map, outpost and End/Nether KOTH settings (end-map, end-outpost, nether-outpost, koth.zones.end, koth.zones.nether).");
        }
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
            if (en != null && endMapOn()) {
                noDragon();
                var b = en.getEnderDragonBattle();
                if (b != null) b.setPreviouslyKilled(true);
                setupEndMap(en);
                Location ar = arrival();
                log.append(" End map: arrival ").append(ar == null ? "?" : ar.getBlockX() + " " + ar.getBlockY() + " " + ar.getBlockZ())
                        .append(", exit pool ").append(data.getInt("endmap.exit-blocks", 0)).append(" portal blocks, ")
                        .append(hcf.getConfig().getBoolean("end-outpost.enabled") ? "End Outpost on (not a KOTH)" : "KOTH End " + (hcf.koth.has("End") ? "ok" : "missing")).append(", ").append(spawnerCount(en)).append(" spawners loaded.");
            } else if (en != null) {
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
                if (data.getInt("nether.v", 0) < NV) {
                    buildNether(ne);
                    data.set("nether.v", NV);
                    save();
                }
                if (hcf.getConfig().getBoolean("nether-outpost.enabled")) { // 1.60.7: the Nether KOTH is the Nether Outpost (HoldOutpost), not in the rotation
                    if (hcf.koth.has("Nether")) {
                        hcf.koth.removeZone("Nether");
                        hcf.save();
                    }
                    log.append(" Nether Outpost on (not a KOTH) at ").append(hcf.getConfig().getString("nether-outpost.zone", "?")).append(".");
                } else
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
        for (EnderDragon d : en.getEntitiesByClass(EnderDragon.class))
            if (!d.getScoreboardTags().contains("hcf_dragon_event")) d.remove(); // 1.61.0: the weekly Dragon Fight's dragon stays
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

    // ================================================================ 1.60.0 the End map (John's uploaded End, Dec 16)
    // end-map.enabled: the End world is a ready-made map. Nothing is built by code: players arrive on its round
    // platform (a small safezone), the whole End is no-build warzone, the End KOTH is the ring on the east island,
    // and the 3x3 pool at the south tip is filled with End portal blocks = the way out (drops you on a random road).

    boolean endMapOn() {
        return hcf.getConfig().getBoolean("end-map.enabled", false);
    }

    boolean endMapWorld(Location l) {
        return l != null && l.getWorld() != null && endMapOn() && l.getWorld().getName().equals(hcf.worldName + "_the_end");
    }

    private int[] ints(String path, int n) {
        String v = hcf.getConfig().getString(path, "");
        String[] a = v.trim().split("[\\s,]+");
        if (a.length < n) return null;
        int[] o = new int[n];
        try {
            for (int i = 0; i < n; i++) o[i] = Integer.parseInt(a[i]);
        } catch (NumberFormatException ex) {
            return null;
        }
        return o;
    }

    /** Inside the End map's arrival safezone (end-map.safezone "x1 z1 x2 z2"). */
    boolean endSpawn(Location l) {
        if (!endMapWorld(l)) return false;
        int[] b = ints("end-map.safezone", 4);
        return b != null && l.getBlockX() >= Math.min(b[0], b[2]) && l.getBlockX() <= Math.max(b[0], b[2])
                && l.getBlockZ() >= Math.min(b[1], b[3]) && l.getBlockZ() <= Math.max(b[1], b[3]);
    }

    /** Where you land in the End map (end-map.arrival "x y z [yaw]"). */
    Location arrival() {
        World en = end();
        int[] a = ints("end-map.arrival", 3);
        if (en == null || a == null) return null;
        int[] y4 = ints("end-map.arrival", 4);
        return new Location(en, a[0] + 0.5, a[1], a[2] + 0.5, y4 == null ? 0f : y4[3], 0f);
    }

    private void setupEndMap(World w) {
        Location ar = arrival();
        if (ar != null) w.setSpawnLocation(ar);
        // the exit pool: its water becomes End portal blocks (the exit handler below sends you to a road)
        int[] e = ints("end-map.exit", 6);
        int n = 0;
        if (e != null)
            for (int x = Math.min(e[0], e[3]); x <= Math.max(e[0], e[3]); x++)
                for (int y = Math.min(e[1], e[4]); y <= Math.max(e[1], e[4]); y++)
                    for (int z = Math.min(e[2], e[5]); z <= Math.max(e[2], e[5]); z++) {
                        Block b = w.getBlockAt(x, y, z);
                        if (b.getType() == Material.WATER || b.getType().isAir()) b.setType(Material.END_PORTAL, false);
                        if (b.getType() == Material.END_PORTAL) n++;
                    }
        data.set("endmap.exit-blocks", n);
        // the End KOTH: the red ring on the east island (end-map.koth "x1 y1 z1 x2 y2 z2"); replaces the old built pad's zone
        int[] k = ints("end-map.koth", 6);
        if (k != null) {
            Koth.Zone z = new Koth.Zone("End", w.getName(), Math.min(k[0], k[3]), Math.min(k[1], k[4]), Math.min(k[2], k[5]),
                    Math.max(k[0], k[3]), Math.max(k[1], k[4]), Math.max(k[2], k[5]));
            hcf.koth.removeZone("End");
            // 1.60.5: with end-outpost on, the square is the End Outpost (HoldOutpost.java), not a KOTH in the rotation
            if (!hcf.getConfig().getBoolean("end-outpost.enabled")) hcf.koth.addZone(z);
            hcf.save();
        }
        save();
    }

    /** John (Dec 16): the map's own enderman and creeper spawners run at the server's grinder speed (config grinder.*), like every other grinder. */
    @EventHandler
    public void onChunk(org.bukkit.event.world.ChunkLoadEvent e) {
        if (!endMapOn() || e.getWorld() != end()) return;
        Chunk c = e.getChunk();
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (c.isLoaded()) speedUp(c);
        });
    }

    int speedUp(Chunk c) {
        int n = 0;
        for (var t : c.getTileEntities())
            if (t instanceof org.bukkit.block.CreatureSpawner cs && cs.getSpawnedType() != null && cs.getMinSpawnDelay() != WorldBuilds.spMin) {
                WorldBuilds.fast(t.getBlock(), cs.getSpawnedType());
                n++;
            }
        return n;
    }

    int spawnerCount(World w) {
        int n = 0;
        for (Chunk c : w.getLoadedChunks()) for (var t : c.getTileEntities()) if (t instanceof org.bukkit.block.CreatureSpawner) n++;
        return n;
    }

    /** Into the End map: land on its platform, not the vanilla obsidian square at 100, 49, 0. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnter(PlayerPortalEvent e) {
        World en = end();
        if (en == null || !endMapOn() || e.getTo() == null || e.getTo().getWorld() != en || e.getFrom().getWorld() == en) return;
        Location ar = arrival();
        if (ar == null) return;
        e.setTo(ar);
        e.setCanCreatePortal(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityEnter(org.bukkit.event.entity.EntityPortalEvent e) {
        World en = end();
        if (en == null || !endMapOn() || e.getTo() == null || e.getTo().getWorld() != en || e.getFrom().getWorld() == en) return;
        Location ar = arrival();
        if (ar != null) e.setTo(ar);
    }

    /** No vanilla obsidian arrival platform inside the End map. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlatform(org.bukkit.event.world.PortalCreateEvent e) {
        if (endMapOn() && e.getWorld() == end() && e.getReason() == org.bukkit.event.world.PortalCreateEvent.CreateReason.END_PLATFORM) e.setCancelled(true);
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
            // 1.60.0: the first trip out shows the end credits, and the game waits for the player to close them; the
            // portal events don't fire on that path, so touching the exit portal (below) counts for 10 minutes
            if (ex != null && System.currentTimeMillis() - lastPortal(p) < 600_000L) {
                portalAt.remove(p.getUniqueId());
                p.teleport(ex);
            }
        }
        if (p.getWorld() == en && endMapOn()) {
            Location ar = arrival();
            // fallback if something put the player on the vanilla arrival spot
            if (ar != null && p.getLocation().distanceSquared(new Location(en, 100, 50, 0)) < 400) p.teleport(ar);
            EvadeHCF.msg(p, "&5&lTHE END &8» &7You're on the safe End Spawn. Cross the bridge south: enderman and creeper spawners all over the island, "
                    + "the &9End KOTH &7on the east island, and the &fexit portal &7at the south tip (drops you at the end of a random road). &c/f home and /spawn don't work here.");
        } else if (p.getWorld() == en)
            EvadeHCF.msg(p, "&5&lTHE END &8» &7Enderman and creeper spawners round this plaza. Cross the bridge west; the exit fountain drops you at the end of &fa random road&7. &c/f home and /spawn don't work here.");
    }

    private final java.util.Map<java.util.UUID, Long> portalAt = new java.util.HashMap<>();

    private long lastPortal(Player p) {
        return portalAt.getOrDefault(p.getUniqueId(), 0L);
    }

    /** Touching an End portal block inside the End (the exit) is remembered, so the credits path still drops you on a road. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPortalTouch(org.bukkit.event.entity.EntityPortalEnterEvent e) {
        if (e.getEntity() instanceof Player p && p.getWorld() == end() && e.getLocation().getBlock().getType() == Material.END_PORTAL)
            portalAt.put(p.getUniqueId(), System.currentTimeMillis());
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
        EvadeHCF.bad(p, endMapOn() ? "You can't use that in the End. Leave through the exit portal at the south tip of the island (it drops you on a road)." : "You can't use that in the End. Leave through the exit fountain (it drops you on the south road).");
    }
}
