package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.*;

/**
 * Lamp posts with red banners along the edges of the HCF spawn's four avenues, in the spawn's own stone brick and spruce.
 * Never on the plaza. Only open, flat paving is touched. Every block is logged first, so
 * /hcf spawndecor undo puts spawn back exactly as it was.
 */
final class SpawnDecor {
    private final EvadeHCF hcf;
    private final File file;
    private final LinkedHashMap<String, String> before = new LinkedHashMap<>();
    private World w;

    SpawnDecor(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "spawndecor.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String s : y.getStringList("blocks")) {
            int i = s.indexOf('|');
            if (i > 0) before.put(s.substring(0, i), s.substring(i + 1));
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> out = new ArrayList<>(before.size());
        for (var e : before.entrySet()) out.add(e.getKey() + "|" + e.getValue());
        y.set("blocks", out);
        try {
            y.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("spawndecor save failed: " + ex);
        }
    }

    private void put(int x, int y, int z, Material m) {
        Block b = w.getBlockAt(x, y, z);
        before.putIfAbsent(x + " " + y + " " + z, b.getBlockData().getAsString());
        b.setType(m, false);
    }

    /** Full paving blocks (no slabs or stairs, so heights never change). */
    private static boolean paving(Material m) {
        String n = m.name();
        if (n.contains("SLAB") || n.contains("STAIRS") || n.contains("WALL")) return false;
        return n.contains("STONE_BRICKS") || n.contains("ANDESITE") || n.equals("COBBLESTONE") || n.equals("STONE") || n.equals("SMOOTH_STONE")
                || n.contains("TUFF_BRICKS") || n.contains("DEEPSLATE_BRICKS") || n.contains("DEEPSLATE_TILES") || n.equals("GRAVEL") || n.contains("POLISHED_DIORITE")
                || n.equals("BRICKS") || n.contains("STONE_TILES");
    }

    /** Top block at x,z if it is paving with 3 clear blocks above, else Integer.MIN_VALUE. */
    private int open(int x, int z) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE);
        if (!paving(w.getBlockAt(x, y, z).getType())) return Integer.MIN_VALUE;
        for (int k = 1; k <= 3; k++) if (!w.getBlockAt(x, y + k, z).getType().isAir()) return Integer.MIN_VALUE;
        return y;
    }

    /** Open paving all round (radius r) at the same height: room for a lamp post without blocking anything. */
    private int clear(int x, int z, int r) {
        int y = open(x, z);
        if (y == Integer.MIN_VALUE) return y;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                int yy = open(x + dx, z + dz);
                if (yy == Integer.MIN_VALUE || Math.abs(yy - y) > 0) return Integer.MIN_VALUE;
            }
        return y;
    }

    void build(CommandSender s) {
        if (!before.isEmpty()) {
            EvadeHCF.bad(s, "Spawn decor is already in (" + before.size() + " blocks). /hcf spawndecor undo first.");
            return;
        }
        w = hcf.world();
        if (w == null) return;
        int R = hcf.spawnRadius - 3, lamps = 0;
        // lamp posts only along the four avenues, on both edges, about every 16 blocks. Never on the plaza:
        // a spot only counts as avenue when the paving's edge is found within 14 blocks of the centre line.
        int[][] dirs = {{0, -1}, {0, 1}, {1, 0}, {-1, 0}};
        for (int[] d : dirs)
            for (int t = 50; t <= R; t += 16)
                for (int side : new int[]{-1, 1}) {
                    int px = -d[1] * side, pz = d[0] * side; // perpendicular
                    int edge = -1;
                    for (int k = 2; k <= 14; k++) {
                        int x = d[0] * t + px * k, z = d[1] * t + pz * k;
                        if (open(x, z) == Integer.MIN_VALUE) {
                            edge = k - 1;
                            break;
                        }
                    }
                    if (edge < 3) continue; // no avenue edge here (plaza or blocked)
                    int x = d[0] * t + px * (edge), z = d[1] * t + pz * (edge);
                    int y = clear(x, z, 0);
                    if (y == Integer.MIN_VALUE) continue;
                    lamp(x, y, z, d[0] != 0);
                    lamps++;
                }
        save();
        String m = "Spawn decor in: " + lamps + " avenue lamp posts (" + before.size() + " blocks logged for undo).";
        hcf.getLogger().info(m);
        EvadeHCF.msg(s, m);
    }

    private void lamp(int x, int y, int z, boolean eastWest) {
        put(x, y + 1, z, Material.STONE_BRICK_WALL);
        put(x, y + 2, z, Material.SPRUCE_FENCE);
        put(x, y + 3, z, Material.SPRUCE_FENCE);
        put(x, y + 4, z, Material.STONE_BRICKS);
        put(x, y + 5, z, Material.LANTERN);
        // red banners facing along the avenue
        BlockFace[] faces = eastWest ? new BlockFace[]{BlockFace.EAST, BlockFace.WEST} : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH};
        for (BlockFace f : faces) {
            int bx = x + f.getModX(), bz = z + f.getModZ();
            if (!w.getBlockAt(bx, y + 4, bz).getType().isAir()) continue;
            put(bx, y + 4, bz, Material.RED_WALL_BANNER);
            var bd = w.getBlockAt(bx, y + 4, bz).getBlockData();
            if (bd instanceof org.bukkit.block.data.Directional dir) {
                dir.setFacing(f);
                w.getBlockAt(bx, y + 4, bz).setBlockData(dir, false);
            }
        }
    }
    void undo(CommandSender s) {
        w = hcf.world();
        if (w == null) return;
        List<Map.Entry<String, String>> list = new ArrayList<>(before.entrySet());
        Collections.reverse(list);
        int n = 0;
        for (var e : list) {
            String[] p = e.getKey().split(" ");
            try {
                w.getBlockAt(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])).setBlockData(Bukkit.createBlockData(e.getValue()), false);
                n++;
            } catch (Exception ignored) {
            }
        }
        before.clear();
        save();
        EvadeHCF.msg(s, "Spawn decor removed: " + n + " blocks put back.");
        hcf.getLogger().info("Spawn decor removed: " + n + " blocks put back.");
    }

    void command(CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "build" -> build(s);
            case "undo" -> undo(s);
            default -> EvadeHCF.msg(s, "Spawn decor: " + (before.isEmpty() ? "not in" : before.size() + " blocks in") + " &8(/hcf spawndecor build | undo)");
        }
    }
}
