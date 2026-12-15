package com.evaderaid.hcf;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** /hcf spawnmap: writes a top-down text map of the safezone so the layout can be planned without flying around. */
final class SpawnMap {
    private SpawnMap() {
    }

    static void scan(EvadeHCF hcf, CommandSender s) {
        Location c = hcf.hcfSpawn();
        World w = c.getWorld();
        int R = hcf.spawnRadius, fy = c.getBlockY();
        StringBuilder kind = new StringBuilder(), high = new StringBuilder(), top = new StringBuilder();
        char[][] ents = new char[2 * R + 1][2 * R + 1];
        for (Entity e : w.getNearbyEntities(c, R + 1, 40, R + 1)) {
            int x = e.getLocation().getBlockX() + R, z = e.getLocation().getBlockZ() + R;
            if (x < 0 || z < 0 || x > 2 * R || z > 2 * R) continue;
            for (String t : e.getScoreboardTags()) if (t.startsWith("hcf_")) ents[x][z] = 'N';
        }
        int open = 0, indoor = 0;
        for (int z = -R; z <= R; z++) {
            for (int x = -R; x <= R; x++) {
                int y = hcf.standY(w, x, z, fy - 1);
                char k, h = ' ', t = ' ';
                if (y == Integer.MIN_VALUE) {
                    Block b = w.getHighestBlockAt(x, z);
                    k = b.isLiquid() ? '~' : '#';
                } else {
                    boolean roof = false;
                    for (int dy = 2; dy <= 14 && !roof; dy++) if (w.getBlockAt(x, y + dy, z).getType().isSolid()) roof = true;
                    k = roof ? 'i' : 'o';
                    if (roof) indoor++;
                    else open++;
                    int d = Math.max(-12, Math.min(12, y - fy));
                    h = (char) ('m' + d);
                    t = code(w.getBlockAt(x, y - 1, z).getType());
                }
                if (ents[x + R][z + R] == 'N') k = 'N';
                kind.append(k);
                high.append(h);
                top.append(t);
            }
            kind.append('\n');
            high.append('\n');
            top.append('\n');
        }
        String out = "spawn foot y " + fy + " at " + c.getBlockX() + "," + c.getBlockZ() + "  radius " + R + "  rows z " + (-R) + ".." + R + ", cols x " + (-R) + ".." + R
                + "\nKIND o open walkable, i walkable under a roof, # wall or no floor, ~ water, N our entity\n" + kind
                + "\nHEIGHT m spawn level, n +1, l -1 ...\n" + high + "\nFLOOR q quartz/smooth, b bricks/stone, g grass, d dirt/path, w wood, s sand/gravel, k blackstone, r red, x other\n" + top;
        try {
            File f = new File(hcf.getDataFolder(), "spawnmap.txt");
            Files.writeString(f.toPath(), out, StandardCharsets.UTF_8);
            EvadeHCF.msg(s, "Wrote " + f.getName() + ": " + open + " open and " + indoor + " roofed walkable columns.");
            hcf.getLogger().info("SPAWNMAP written: " + open + " open, " + indoor + " indoor");
        } catch (Exception ex) {
            EvadeHCF.bad(s, "Couldn't write the map: " + ex);
        }
    }

    private static char code(Material m) {
        String n = m.name();
        if (n.contains("QUARTZ") || n.startsWith("SMOOTH") || n.contains("CALCITE")) return 'q';
        if (n.contains("BLACKSTONE") || n.contains("DEEPSLATE") || n.contains("BASALT")) return 'k';
        if (n.contains("RED") || n.contains("NETHER") || n.contains("TERRACOTTA")) return 'r';
        if (n.contains("BRICK") || n.contains("STONE") || n.contains("COBBLE") || n.contains("ANDESITE") || n.contains("TUFF")) return 'b';
        if (n.equals("GRASS_BLOCK") || n.contains("MOSS")) return 'g';
        if (n.contains("DIRT") || n.contains("PATH") || n.contains("MUD") || n.contains("PODZOL")) return 'd';
        if (Tag.PLANKS.isTagged(m) || Tag.LOGS.isTagged(m) || n.contains("WOOD") || n.contains("SLAB") || n.contains("STAIRS")) return 'w';
        if (n.contains("SAND") || n.contains("GRAVEL")) return 's';
        return 'x';
    }
}
