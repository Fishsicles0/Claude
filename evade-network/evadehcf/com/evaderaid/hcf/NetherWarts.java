package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.block.BlockBreakEvent;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * John: "dedicated nether wart farms very far out in the Nether. Nether wart is the only block that can be broken there,
 * and when it's broken it replants itself automatically."
 * <ul>
 * <li>/hcf warts build|undo|status: one walled wart farm beside each Nether road, nether-warts.distance blocks out
 *     (default 850), 15x15 of soul sand and wart under a nether brick roof with an opening onto the road.</li>
 * <li>Breaking ripe wart anywhere in the Nether drops it as normal and puts a fresh sprout back on the next tick.
 *     Unripe wart can't be broken (no sprout farming). Farm wart grows back to ripe after nether-warts.regrow-seconds (120).</li>
 * </ul>
 * The rest of the Nether is no-mine: EvadeHCF.onBreak cancels everything else there.
 */
final class NetherWarts {
    private final EvadeHCF hcf;
    final WorldBuilds.Log log;
    /** "x y z" of every wart block the farms planted, kept in wartfarms-spots.yml so regrowth survives restarts. */
    private final Set<String> spots = new HashSet<>();
    private final File spotFile;
    private final List<String> farmsAt = new ArrayList<>();

    NetherWarts(EvadeHCF hcf) {
        this.hcf = hcf;
        log = hcf.builds.new Log(new File(hcf.getDataFolder(), "wartfarms.yml"));
        spotFile = new File(hcf.getDataFolder(), "wartfarms-spots.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(spotFile);
        spots.addAll(y.getStringList("spots"));
        farmsAt.addAll(y.getStringList("farms"));
        // after a restart, every farm plot is ripe again
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            World w = nether();
            if (w == null || spots.isEmpty()) return;
            int n = 0;
            for (String s : spots) if (ripen(w, s)) n++;
            hcf.getLogger().info("Nether wart farms: " + farmsAt.size() + " farms, " + spots.size() + " plots (" + n + " regrown)" + (farmsAt.isEmpty() ? "" : " at " + String.join(", ", farmsAt)) + ".");
        }, 340L);
    }

    private World nether() {
        return Bukkit.getWorld(hcf.worldName + "_nether");
    }

    private static String key(Block b) {
        return b.getX() + " " + b.getY() + " " + b.getZ();
    }

    private boolean ripen(World w, String s) {
        String[] p = s.split(" ");
        int x = Integer.parseInt(p[0]), y = Integer.parseInt(p[1]), z = Integer.parseInt(p[2]);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return false;
        Block b = w.getBlockAt(x, y, z);
        if (b.getRelative(0, -1, 0).getType() != Material.SOUL_SAND) return false;
        Ageable a = (Ageable) Material.NETHER_WART.createBlockData();
        a.setAge(a.getMaximumAge());
        b.setBlockData(a, false);
        return true;
    }

    /** Called by EvadeHCF.onBreak for every non-staff break in the Nether. True lets the break go ahead. */
    boolean onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getType() != Material.NETHER_WART || !(b.getBlockData() instanceof Ageable a)) return false;
        if (a.getAge() < a.getMaximumAge()) {
            EvadeHCF.bad(e.getPlayer(), "That nether wart isn't ripe yet.");
            e.setCancelled(true);
            return true; // handled: cancelled with its own message
        }
        World w = b.getWorld();
        int x = b.getX(), y = b.getY(), z = b.getZ();
        Bukkit.getScheduler().runTask(hcf, () -> {
            Block nb = w.getBlockAt(x, y, z);
            if (nb.getType().isAir() && nb.getRelative(0, -1, 0).getType() == Material.SOUL_SAND)
                nb.setType(Material.NETHER_WART, false); // a fresh sprout, age 0
        });
        String k = key(b);
        if (spots.contains(k)) {
            long regrow = Math.max(1, hcf.getConfig().getLong("nether-warts.regrow-seconds", 120)) * 20L;
            Bukkit.getScheduler().runTaskLater(hcf, () -> ripen(w, k), regrow);
        }
        return true;
    }

    // ---------------------------------------------------------------- building

    void command(CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "build" -> build(s);
            case "undo" -> {
                int n = log.undo();
                spots.clear();
                farmsAt.clear();
                save();
                say(s, "Nether wart farms removed: " + n + " blocks put back.");
            }
            case "regrow" -> {
                World w = nether();
                int n = 0;
                if (w != null) for (String k : spots) if (ripen(w, k)) n++;
                say(s, "Nether wart farms regrown: " + n + " plots.");
            }
            default -> EvadeHCF.msg(s, "Nether wart farms: " + (farmsAt.isEmpty() ? "not in" : farmsAt.size() + " at " + String.join(", ", farmsAt) + ", " + spots.size() + " plots")
                    + " &8(/hcf warts build | undo | regrow)");
        }
    }

    private void say(CommandSender s, String m) {
        hcf.getLogger().info(EvadeHCF.strip(m));
        if (s != null) EvadeHCF.msg(s, m);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("spots", new ArrayList<>(spots));
        y.set("farms", farmsAt);
        try {
            y.save(spotFile);
        } catch (Exception ex) {
            hcf.getLogger().warning("wartfarms-spots.yml: " + ex);
        }
    }

    /** Floor height near road level: first solid block below air scanning down from y 100, or MIN. */
    private static int floor(World w, int x, int z) {
        boolean air = false;
        for (int y = 100; y > 32; y--) {
            Material m = w.getBlockAt(x, y, z).getType();
            if (m.isAir()) air = true;
            else if (air) return m.isSolid() ? y : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    private void build(CommandSender s) {
        if (!log.before.isEmpty()) {
            EvadeHCF.bad(s, "The wart farms are already in. /hcf warts undo first.");
            return;
        }
        World w = nether();
        if (w == null) {
            EvadeHCF.bad(s, "No Nether world is loaded.");
            return;
        }
        int dist = hcf.getConfig().getInt("nether-warts.distance", 850);
        int road = hcf.getConfig().getInt("nether-zones.road-half-width", 11);
        int R = 8; // 17x17 outside, 15x15 of soil inside
        int off = road + 2 + R; // centre this far from the road's middle line
        List<String> roads = hcf.getConfig().getStringList("nether-warts.roads");
        if (roads.isEmpty()) roads = List.of("north", "south", "east", "west");
        int side = 1;
        for (String dir : roads) {
            int ax, az;
            switch (dir.toLowerCase(Locale.ROOT)) {
                case "north" -> { ax = 0; az = -1; }
                case "south" -> { ax = 0; az = 1; }
                case "east" -> { ax = 1; az = 0; }
                case "west" -> { ax = -1; az = 0; }
                default -> { say(s, "nether-warts.roads: '" + dir + "' is not north, south, east or west."); continue; }
            }
            int cx = ax * dist + (ax == 0 ? side * off : 0), cz = az * dist + (az == 0 ? side * off : 0);
            int y = floor(w, ax * dist, az * dist); // the road's own height here
            if (y == Integer.MIN_VALUE || Math.abs(y - 60) > 15) y = 60;
            // the side of the farm that faces the road
            int fx = ax == 0 ? -side : 0, fz = az == 0 ? -side : 0;
            for (int dx = -R; dx <= R; dx++)
                for (int dz = -R; dz <= R; dz++) {
                    boolean wall = Math.abs(dx) == R || Math.abs(dz) == R;
                    boolean door = wall && (fx != 0 ? dx == fx * R && Math.abs(dz) <= 2 : dz == fz * R && Math.abs(dx) <= 2);
                    Block base = w.getBlockAt(cx + dx, y, cz + dz);
                    log.put(base.getRelative(0, -1, 0), Material.NETHER_BRICKS);
                    for (int h = 1; h <= 5; h++) {
                        Block b = base.getRelative(0, h, 0);
                        if (wall && !door) log.put(b, h == 3 && (dx + dz) % 4 == 0 ? Material.SHROOMLIGHT : Material.NETHER_BRICKS);
                        else log.put(b, Material.AIR);
                    }
                    log.put(base.getRelative(0, 6, 0), (dx % 4 == 0 && dz % 4 == 0) ? Material.SHROOMLIGHT : Material.NETHER_BRICKS); // roof
                    if (wall) {
                        log.put(base, Material.NETHER_BRICKS);
                        continue;
                    }
                    // soil rows with a walkway every third row so every plot can be reached
                    boolean path = (ax == 0 ? dz : dx) % 3 == 0;
                    if (path) log.put(base, Material.RED_NETHER_BRICKS);
                    else {
                        log.put(base, Material.SOUL_SAND);
                        Block wart = base.getRelative(0, 1, 0);
                        Ageable a = (Ageable) Material.NETHER_WART.createBlockData();
                        a.setAge(a.getMaximumAge());
                        log.put(wart, a);
                        spots.add(key(wart));
                    }
                }
            // a nether brick floor from the road edge to the door
            for (int t = road + 1; t <= road + 2; t++)
                for (int wv = -2; wv <= 2; wv++) {
                    int px = ax == 0 ? side * t : cx + wv, pz = ax == 0 ? cz + wv : side * t;
                    log.put(w.getBlockAt(px, y, pz), Material.NETHER_BRICKS);
                    for (int h = 1; h <= 4; h++) log.put(w.getBlockAt(px, y + h, pz), Material.AIR);
                }
            farmsAt.add(dir + " " + cx + "," + y + "," + cz);
            side = -side;
        }
        log.save();
        save();
        say(s, "Nether wart farms in: " + String.join("; ", farmsAt) + " (" + spots.size() + " plots, " + log.before.size() + " blocks logged; /hcf warts undo).");
    }
}
