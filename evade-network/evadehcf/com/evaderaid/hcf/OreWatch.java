package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.util.*;

/**
 * C4: staff alerts when someone mines diamonds or ancient debris (one line per vein), and a per-player ratio flag:
 * hidden veins (no air or water touching the first block) per 100 stone mined, which xray pushes far above normal.
 * Veins found in caves don't count towards the ratio. Ores a player placed themselves are ignored.
 * Counts and placed ores are saved in ores.yml, so they survive restarts.
 */
final class OreWatch implements Listener {
    private static final Set<Material> STONE = EnumSet.of(Material.STONE, Material.DEEPSLATE, Material.TUFF, Material.ANDESITE, Material.DIORITE, Material.GRANITE,
            Material.NETHERRACK, Material.BASALT, Material.BLACKSTONE);
    private static final Set<Material> RARE = EnumSet.of(Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, Material.ANCIENT_DEBRIS);
    private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final EvadeHCF hcf;
    private final File file;
    private final Map<UUID, int[]> counts = new HashMap<>(); // {stone, hidden veins}
    private final Map<UUID, Long> lastVein = new HashMap<>(), lastFlag = new HashMap<>();
    private final Map<UUID, Block> veinAt = new HashMap<>();
    private final LinkedHashSet<String> placed = new LinkedHashSet<>();
    private final Map<UUID, LinkedHashSet<String>> dug = new HashMap<>(); // each player's last 300 broken blocks: their own tunnel is not a cave
    private boolean dirty;

    OreWatch(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "ores.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var sec = y.getConfigurationSection("players");
        if (sec != null) for (String k : sec.getKeys(false)) {
            try {
                counts.put(UUID.fromString(k), new int[]{sec.getInt(k + ".stone"), sec.getInt(k + ".veins")});
            } catch (IllegalArgumentException ignored) {
            }
        }
        placed.addAll(y.getStringList("placed"));
        Bukkit.getScheduler().runTaskTimer(hcf, this::save, 6000L, 6000L);
    }

    void save() {
        if (!dirty) return;
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        counts.forEach((u, c) -> {
            y.set("players." + u + ".stone", c[0]);
            y.set("players." + u + ".veins", c[1]);
        });
        y.set("placed", new ArrayList<>(placed));
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("ores.yml: " + e);
        }
    }

    private static String key(Block b) {
        return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!RARE.contains(e.getBlock().getType())) return;
        placed.add(key(e.getBlock()));
        while (placed.size() > 5000) placed.remove(placed.iterator().next());
        dirty = true;
    }

    /** True when natural air, water or lava touches the ore; air the player dug themselves doesn't count. */
    private static boolean exposed(Block b, Set<String> mine) {
        for (BlockFace f : FACES) {
            Block n = b.getRelative(f);
            Material m = n.getType();
            if (m == Material.WATER || m == Material.LAVA) return true;
            if (m.isAir() && (mine == null || !mine.contains(key(n)))) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        if (!hcf.inMap(b.getLocation()) || p.getGameMode() != org.bukkit.GameMode.SURVIVAL) return;
        UUID u = p.getUniqueId();
        Material m = b.getType();
        LinkedHashSet<String> ring = dug.computeIfAbsent(u, x -> new LinkedHashSet<>());
        ring.add(key(b));
        while (ring.size() > 300) ring.remove(ring.iterator().next());
        if (STONE.contains(m)) {
            counts.computeIfAbsent(u, x -> new int[2])[0]++;
            dirty = true;
            return;
        }
        if (!RARE.contains(m) || placed.remove(key(b))) return;
        long now = System.currentTimeMillis();
        Block last = veinAt.get(u);
        boolean sameVein = last != null && last.getWorld() == b.getWorld() && last.getLocation().distanceSquared(b.getLocation()) <= 9 && now - lastVein.getOrDefault(u, 0L) < 20_000;
        veinAt.put(u, b);
        lastVein.put(u, now);
        if (sameVein) return;
        boolean cave = exposed(b, ring);
        int[] c = counts.computeIfAbsent(u, x -> new int[2]);
        if (!cave) {
            c[1]++;
            dirty = true;
        }
        String what = m == Material.ANCIENT_DEBRIS ? "&6ancient debris" : "&bdiamonds";
        String ratio = c[0] < 50 ? "-" : String.format(Locale.ROOT, "%.1f", 100.0 * c[1] / c[0]);
        staff("&8[&bOres&8] &f" + p.getName() + " &7found " + what + " &7at &f" + b.getX() + " " + b.getY() + " " + b.getZ()
                + " &8(" + (cave ? "in a cave" : "hidden vein #" + c[1]) + ", " + c[0] + " stone, " + ratio + " per 100)");
        // the flag: 5+ hidden veins at more than 3 per 100 stone (honest strip/branch mining is usually well under 1)
        double per100 = c[0] < 50 ? 0 : 100.0 * c[1] / c[0];
        if (!cave && c[1] >= 5 && per100 > hcf.getConfig().getDouble("xray.veins-per-100-stone", 3.0) && now - lastFlag.getOrDefault(u, 0L) > 3_600_000) {
            lastFlag.put(u, now);
            staff(String.format(Locale.ROOT, "&c&l[Xray?] &f%s &7has &f%d &7hidden veins from &f%d &7stone (&c%.1f per 100&7). Watch them before acting.", p.getName(), c[1], c[0], per100));
            hcf.getLogger().warning("Xray ratio flag: " + p.getName() + " " + c[1] + " hidden veins / " + c[0] + " stone");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        veinAt.remove(e.getPlayer().getUniqueId());
        dug.remove(e.getPlayer().getUniqueId());
    }

    private void staff(String text) {
        if (!hcf.getConfig().getBoolean("xray.alerts", true)) return;
        var c = EvadeHCF.c(text);
        for (Player p : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(p)) p.sendMessage(c);
        Bukkit.getConsoleSender().sendMessage(c);
    }
}
