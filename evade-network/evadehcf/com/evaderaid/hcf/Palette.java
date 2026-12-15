package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;

import java.util.*;

/**
 * The spawn's look for everything else in the world: stone bricks, cobblestone, andesite, smooth stone and spruce
 * instead of blackstone, deepslate and nether brick. Builders run their blocks through here, and /hcf recolor sweeps
 * the warzone and the Duel Arena so older builds match too.
 */
final class Palette {
    private static final Map<Material, Material> LIGHT = new EnumMap<>(Material.class), STRONG = new EnumMap<>(Material.class);
    /** Block id prefixes (stairs, slabs, walls...) and what they turn into. Longest first. */
    private static final String[][] PREFIX = {
            {"polished_blackstone_brick_", "stone_brick_"},
            {"polished_blackstone_", "cobblestone_"},
            {"blackstone_", "cobblestone_"},
            {"deepslate_brick_", "stone_brick_"},
            {"deepslate_tile_", "spruce_"},
            {"polished_deepslate_", "stone_brick_"},
            {"cobbled_deepslate_", "cobblestone_"},
            {"red_nether_brick_", "polished_andesite_"},
            {"nether_brick_", "stone_brick_"},
    };

    static {
        LIGHT.put(Material.POLISHED_BLACKSTONE_BRICKS, Material.STONE_BRICKS);
        LIGHT.put(Material.CRACKED_POLISHED_BLACKSTONE_BRICKS, Material.CRACKED_STONE_BRICKS);
        LIGHT.put(Material.POLISHED_BLACKSTONE, Material.COBBLESTONE);
        LIGHT.put(Material.BLACKSTONE, Material.ANDESITE);
        LIGHT.put(Material.GILDED_BLACKSTONE, Material.CHISELED_STONE_BRICKS);
        LIGHT.put(Material.CHISELED_POLISHED_BLACKSTONE, Material.CHISELED_STONE_BRICKS);
        LIGHT.put(Material.POLISHED_DEEPSLATE, Material.SMOOTH_STONE);
        LIGHT.put(Material.DEEPSLATE_TILES, Material.SPRUCE_PLANKS);
        LIGHT.put(Material.DEEPSLATE_BRICKS, Material.STONE_BRICKS);
        LIGHT.put(Material.CRACKED_DEEPSLATE_BRICKS, Material.CRACKED_STONE_BRICKS);
        LIGHT.put(Material.CHISELED_DEEPSLATE, Material.CHISELED_STONE_BRICKS);
        LIGHT.put(Material.COBBLED_DEEPSLATE, Material.COBBLESTONE);
        LIGHT.put(Material.RED_NETHER_BRICKS, Material.POLISHED_ANDESITE);
        LIGHT.put(Material.NETHER_BRICKS, Material.STONE_BRICKS);
        LIGHT.put(Material.OBSIDIAN, Material.STONE_BRICKS);
        LIGHT.put(Material.SOUL_LANTERN, Material.LANTERN);
        LIGHT.put(Material.NETHER_BRICK_FENCE, Material.SPRUCE_FENCE);
        STRONG.putAll(LIGHT);
        // only for fresh builds: the event floors' colour pads become stone too (the sweep leaves gold and red alone,
        // so the Stairway summit, the parkour and the arena's pads keep working)
        STRONG.put(Material.GOLD_BLOCK, Material.CHISELED_STONE_BRICKS);
        STRONG.put(Material.RED_CONCRETE, Material.SMOOTH_STONE);
        STRONG.put(Material.REDSTONE_BLOCK, Material.CHISELED_STONE_BRICKS);
        STRONG.put(Material.CRYING_OBSIDIAN, Material.CHISELED_STONE_BRICKS);
        STRONG.put(Material.LIGHT_GRAY_CONCRETE, Material.POLISHED_ANDESITE);
    }

    static Material map(Material m, boolean strong) {
        return (strong ? STRONG : LIGHT).getOrDefault(m, m);
    }

    /** The spawn version of a block, keeping its shape (facing, half, wall sides...), or null if it already fits. */
    static BlockData map(BlockData d, boolean strong) {
        Material m = d.getMaterial();
        Material to = (strong ? STRONG : LIGHT).get(m);
        String id = m.getKey().getKey();
        String nid = null;
        if (to != null) nid = to.getKey().getKey();
        else
            for (String[] p : PREFIX)
                if (id.startsWith(p[0])) {
                    String rest = id.substring(p[0].length());
                    nid = p[1] + rest;
                    // a few shapes don't exist in the new stone
                    if (nid.equals("spruce_wall")) nid = "cobblestone_wall";
                    if (nid.equals("polished_andesite_wall")) nid = "andesite_wall";
                    if (nid.equals("cobblestone_button")) nid = "stone_button";
                    if (nid.equals("cobblestone_pressure_plate")) nid = "stone_pressure_plate";
                    if (nid.equals("stone_brick_fence")) nid = "spruce_fence";
                    break;
                }
        if (nid == null) return null;
        try {
            return Bukkit.createBlockData(d.getAsString().replace("minecraft:" + id, "minecraft:" + nid));
        } catch (IllegalArgumentException e) {
            try {
                return Bukkit.createBlockData("minecraft:" + nid);
            } catch (IllegalArgumentException e2) {
                return null;
            }
        }
    }

    static String map(String data, boolean strong) {
        BlockData d = Bukkit.createBlockData(data), n = map(d, strong);
        return n == null ? data : n.getAsString();
    }

    private static int task = -1;

    /** Recolours the warzone (outside spawn) and the Duel Arena under spawn, a few chunks per tick. */
    static void sweep(EvadeHCF hcf, CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        if (task != -1) {
            if (by != null) EvadeHCF.bad(by, "A recolour is already running.");
            return;
        }
        int wr = hcf.warzoneRadius, sr = hcf.spawnRadius, f = hcf.shaper.floor();
        List<int[]> boxes = new ArrayList<>(); // x1 z1 x2 z2 y1 y2 (inclusive), one per chunk
        for (int cx = (-wr) >> 4; cx <= wr >> 4; cx++)
            for (int cz = (-wr) >> 4; cz <= wr >> 4; cz++) {
                int x1 = cx << 4, z1 = cz << 4;
                boolean allSpawn = Math.max(Math.abs(x1), Math.abs(x1 + 15)) <= sr && Math.max(Math.abs(z1), Math.abs(z1 + 15)) <= sr;
                if (!allSpawn) boxes.add(new int[]{x1, z1, x1 + 15, z1 + 15, f - 6, f + 140, 1});
            }
        // the event sites reach past the warzone edge (Conquest and the Citadel sit at the road ends): their whole
        // footprint is swept too, but nothing else out there, so players' own builds are left alone
        int reach = wr + 70;
        for (int cx = (-reach) >> 4; cx <= reach >> 4; cx++)
            for (int cz = (-reach) >> 4; cz <= reach >> 4; cz++) {
                int x1 = cx << 4, z1 = cz << 4;
                boolean inside = Math.max(Math.max(Math.abs(x1), Math.abs(x1 + 15)), Math.max(Math.abs(z1), Math.abs(z1 + 15))) <= wr;
                if (inside) continue;
                for (int[] s : hcf.eventSites.footprints())
                    if (x1 + 15 >= s[0] && x1 <= s[2] && z1 + 15 >= s[1] && z1 <= s[3]) {
                        boxes.add(new int[]{Math.max(x1, s[0]), Math.max(z1, s[1]), Math.min(x1 + 15, s[2]), Math.min(z1 + 15, s[3]), f - 6, f + 140, 0});
                    }
            }
        int[] arena = hcf.districts.arenaBox();
        if (arena != null) boxes.add(arena);
        int[] i = {0};
        long[] changed = {0};
        if (by != null) EvadeHCF.msg(by, "Recolouring " + boxes.size() + " chunks to the spawn's stone...");
        task = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 20_000_000L;
            while (i[0] < boxes.size() && System.nanoTime() < until) {
                int[] b = boxes.get(i[0]++);
                boolean skipSpawn = b[6] == 1;
                for (int x = b[0]; x <= b[2]; x++)
                    for (int z = b[1]; z <= b[3]; z++) {
                        if (skipSpawn && (Math.max(Math.abs(x), Math.abs(z)) <= sr || Math.max(Math.abs(x), Math.abs(z)) > wr)) continue;
                        int top = skipSpawn ? Math.min(b[5], w.getHighestBlockYAt(x, z)) : b[5];
                        for (int y = b[4]; y <= top; y++) {
                            Block blk = w.getBlockAt(x, y, z);
                            if (blk.getType().isAir()) continue;
                            BlockData n = map(blk.getBlockData(), false);
                            if (n != null) {
                                blk.setBlockData(n, false);
                                changed[0]++;
                            }
                        }
                    }
            }
            if (i[0] >= boxes.size()) {
                Bukkit.getScheduler().cancelTask(task);
                task = -1;
                hcf.getLogger().info("RECOLOR done: " + changed[0] + " blocks");
                if (by != null) EvadeHCF.msg(by, "Recolour done: " + changed[0] + " blocks now match spawn.");
            }
        }, 1L, 1L).getTaskId();
    }
}
