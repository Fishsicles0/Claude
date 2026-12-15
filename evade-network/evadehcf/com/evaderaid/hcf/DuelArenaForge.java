package com.evaderaid.hcf;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Lantern;

import java.util.Random;
import java.util.Set;

/**
 * Evade-built duel arenas: five themed 49x49 courts built in code (no schematic), each a flat, fair floor with a
 * walled edge, lit pillars and its own look. They sit on the second arena wing (y 200) under the schematic grid.
 * Melee and pot kits only: nothing here is rebuilt between rounds, so building kits use the schematic maps.
 */
final class DuelArenaForge {
    private DuelArenaForge() {
    }

    static final int HALF = 24, SPAWN = 18;
    /** id, display name in chat comes from the id (Arena.pretty), so ids read well: sun_colosseum, glacier_hall ... */
    static final String[] DESIGNS = {"sun_colosseum", "glacier_hall", "deepcore_mine", "sakura_shrine", "evade_citadel"};
    static final Set<String> MODES = Set.of("nodebuff", "debuff", "soup", "gapple", "combo", "diamond", "classic", "op", "archer", "boxing", "hcf");

    static KpDuels.Arena arena(int id, String name, int cx, int cy, int cz) {
        return new KpDuels.Arena(id, name, MODES, cx, cy, cz, new double[][]{{-SPAWN, 0, 0, -90}, {SPAWN, 0, 0, 90}}, -4, HALF, HALF, 6, new int[8][]);
    }

    /** Builds the court with its centre floor block at (cx, cy - 1, cz). */
    static void build(World w, String design, int cx, int cy, int cz) {
        Random r = new Random(design.hashCode());
        int fy = cy - 1;
        // clear the box first (cheap insurance if anything drifted in)
        for (int x = -HALF - 1; x <= HALF + 1; x++)
            for (int z = -HALF - 1; z <= HALF + 1; z++)
                for (int y = fy - 2; y <= cy + 9; y++) {
                    Block b = w.getBlockAt(cx + x, y, cz + z);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
        for (int x = -HALF; x <= HALF; x++)
            for (int z = -HALF; z <= HALF; z++) {
                boolean wall = Math.abs(x) == HALF || Math.abs(z) == HALF;
                set(w, cx + x, fy - 1, cz + z, base(design));
                set(w, cx + x, fy, cz + z, wall ? wall(design, x, 0, z, r) : floor(design, x, z, r));
                if (wall) {
                    for (int y = 1; y <= 4; y++) set(w, cx + x, fy + y, cz + z, wall(design, x, y, z, r));
                    set(w, cx + x, fy + 5, cz + z, trim(design));
                    for (int y = 6; y <= 24; y++) set(w, cx + x, fy + y, cz + z, Material.BARRIER);
                }
            }
        // lit pillars along the walls (every 8 blocks, one in from the wall)
        for (int k = -16; k <= 16; k += 8)
            for (int[] p : new int[][]{{HALF - 2, k}, {-(HALF - 2), k}, {k, HALF - 2}, {k, -(HALF - 2)}}) {
                if (design.equals("sakura_shrine") && p[1] == 0) continue; // the torii gates stand there
                for (int y = 1; y <= 3; y++) set(w, cx + p[0], fy + y, cz + p[1], pillar(design));
                lantern(w, cx + p[0], fy + 4, cz + p[1], false);
            }
        decorate(w, design, cx, fy, cz, r);
    }

    private static Material base(String d) {
        return switch (d) {
            case "sun_colosseum" -> Material.SANDSTONE;
            case "glacier_hall" -> Material.PACKED_ICE;
            case "deepcore_mine" -> Material.STONE;
            case "sakura_shrine" -> Material.STONE_BRICKS;
            default -> Material.STONE_BRICKS;
        };
    }

    private static Material floor(String d, int x, int z, Random r) {
        double dist = Math.hypot(x, z);
        int ring = (int) Math.round(dist);
        switch (d) {
            case "sun_colosseum": {
                if (dist < 1.5) return Material.CHISELED_SANDSTONE;
                if (ring == 12) return Material.RED_TERRACOTTA;
                if (ring == 6 || ring == 18) return Material.CUT_SANDSTONE;
                return r.nextInt(9) == 0 ? Material.SANDSTONE : Material.SMOOTH_SANDSTONE;
            }
            case "glacier_hall": {
                if (dist < 1.5) return Material.SEA_LANTERN;
                if (ring == 12) return Material.LIGHT_BLUE_CONCRETE;
                if (ring == 6 || ring == 18) return Material.WHITE_CONCRETE;
                return r.nextInt(7) == 0 ? Material.CALCITE : Material.POLISHED_DIORITE;
            }
            case "deepcore_mine": {
                if ((x == 0 || z == 0) && Math.abs(x + z) % 6 == 3) return Material.REDSTONE_LAMP; // set lit below
                if (x == 0 || z == 0) return Material.POLISHED_ANDESITE; // the cart tracks
                int n = r.nextInt(12);
                return n == 0 ? Material.COBBLESTONE : n < 3 ? Material.TUFF_BRICKS : n < 5 ? Material.ANDESITE : Material.POLISHED_TUFF;
            }
            case "sakura_shrine": {
                if (Math.abs(z) <= 1 || Math.abs(x) <= 1) return Material.CHERRY_PLANKS; // the cross of paths
                if (ring == 10) return Material.SMOOTH_STONE;
                return r.nextInt(8) == 0 ? Material.CRACKED_STONE_BRICKS : Material.STONE_BRICKS;
            }
            default: { // evade_citadel
                if (dist < 1.5) return Material.SHROOMLIGHT;
                if (dist < 3.5) return Material.BLACK_CONCRETE;
                if (dist < 5.5) return Material.RED_CONCRETE;
                if (ring == 6) return Material.CHISELED_STONE_BRICKS;
                return (Math.abs(x) % 6 == 0 || Math.abs(z) % 6 == 0) ? Material.STONE_BRICKS : Material.POLISHED_ANDESITE;
            }
        }
    }

    private static Material wall(String d, int x, int y, int z, Random r) {
        int along = Math.abs(x) == HALF ? z : x;
        boolean window = y >= 1 && y <= 3 && Math.floorMod(along, 6) == 3 && Math.abs(along) < HALF - 2;
        switch (d) {
            case "sun_colosseum":
                if (window && y == 2) return Material.RED_STAINED_GLASS;
                return y == 3 ? Material.CUT_SANDSTONE : y == 0 ? Material.SMOOTH_SANDSTONE : Material.SANDSTONE;
            case "glacier_hall":
                if (window) return Material.LIGHT_BLUE_STAINED_GLASS;
                return y == 2 ? Material.BLUE_ICE : Material.PACKED_ICE;
            case "deepcore_mine": {
                if (y == 0) return Material.COBBLESTONE;
                int n = r.nextInt(40);
                return n == 0 ? Material.IRON_ORE : n == 1 ? Material.GOLD_ORE : n == 2 ? Material.DIAMOND_ORE : n == 3 ? Material.REDSTONE_ORE
                        : n < 9 ? Material.COAL_ORE : n < 18 ? Material.ANDESITE : Material.STONE;
            }
            case "sakura_shrine":
                if (Math.floorMod(along, 6) == 0) return Material.CHERRY_LOG;
                return y == 0 ? Material.STONE_BRICKS : y == 4 ? Material.CHERRY_PLANKS : Material.WHITE_CONCRETE;
            default:
                if (window) return Material.RED_STAINED_GLASS;
                return y == 0 ? Material.CHISELED_STONE_BRICKS : r.nextInt(10) == 0 ? Material.CRACKED_STONE_BRICKS : Material.STONE_BRICKS;
        }
    }

    private static Material trim(String d) {
        return switch (d) {
            case "sun_colosseum" -> Material.RED_TERRACOTTA;
            case "glacier_hall" -> Material.SNOW_BLOCK;
            case "deepcore_mine" -> Material.STRIPPED_SPRUCE_LOG;
            case "sakura_shrine" -> Material.RED_CONCRETE;
            default -> Material.RED_CONCRETE;
        };
    }

    private static Material pillar(String d) {
        return switch (d) {
            case "sun_colosseum" -> Material.CHISELED_SANDSTONE;
            case "glacier_hall" -> Material.PACKED_ICE;
            case "deepcore_mine" -> Material.SPRUCE_LOG;
            case "sakura_shrine" -> Material.CHERRY_LOG;
            default -> Material.STONE_BRICK_WALL;
        };
    }

    private static void decorate(World w, String d, int cx, int fy, int cz, Random r) {
        switch (d) {
            case "deepcore_mine" -> {
                // light the floor lamps (a lit lamp needs power: a redstone block under each)
                for (int x = -HALF + 1; x < HALF; x++)
                    for (int z = -HALF + 1; z < HALF; z++) {
                        Block b = w.getBlockAt(cx + x, fy, cz + z);
                        if (b.getType() != Material.REDSTONE_LAMP) continue;
                        w.getBlockAt(cx + x, fy - 1, cz + z).setType(Material.REDSTONE_BLOCK, false);
                        var lit = (org.bukkit.block.data.Lightable) Material.REDSTONE_LAMP.createBlockData();
                        lit.setLit(true);
                        b.setBlockData(lit, false);
                    }
                // mine-support frames over the two tracks, clear of head height
                for (int k : new int[]{-12, 12})
                    for (boolean alongX : new boolean[]{true, false}) {
                        for (int s = -3; s <= 3; s += 6)
                            for (int y = 1; y <= 4; y++) set(w, cx + (alongX ? k : s), fy + y, cz + (alongX ? s : k), Material.SPRUCE_LOG);
                        for (int s = -3; s <= 3; s++) set(w, cx + (alongX ? k : s), fy + 5, cz + (alongX ? s : k), Material.STRIPPED_SPRUCE_LOG);
                        lantern(w, cx + (alongX ? k : 0), fy + 4, cz + (alongX ? 0 : k), true);
                    }
            }
            case "sakura_shrine" -> {
                // red torii gates behind each spawn, and four cherry trees in the corners
                for (int sx : new int[]{-(HALF - 2), HALF - 2}) {
                    for (int y = 1; y <= 5; y++) {
                        set(w, cx + sx, fy + y, cz - 3, Material.RED_CONCRETE);
                        set(w, cx + sx, fy + y, cz + 3, Material.RED_CONCRETE);
                    }
                    for (int z = -4; z <= 4; z++) {
                        set(w, cx + sx, fy + 6, cz + z, Material.BLACK_CONCRETE);
                        if (Math.abs(z) <= 3) set(w, cx + sx, fy + 4, cz + z, Material.RED_CONCRETE);
                    }
                    lantern(w, cx + sx, fy + 3, cz, true);
                }
                for (int[] c : new int[][]{{-19, -19}, {19, -19}, {-19, 19}, {19, 19}}) {
                    for (int y = 1; y <= 4; y++) set(w, cx + c[0], fy + y, cz + c[1], Material.CHERRY_LOG);
                    for (int x = -2; x <= 2; x++)
                        for (int z = -2; z <= 2; z++)
                            for (int y = 4; y <= 6; y++) {
                                if (Math.abs(x) + Math.abs(z) + (y - 5) * (y - 5) > 3 || x == 0 && z == 0 && y == 4) continue;
                                if (Math.abs(c[0] + x) >= HALF || Math.abs(c[1] + z) >= HALF) continue;
                                var leaves = (org.bukkit.block.data.type.Leaves) Material.CHERRY_LEAVES.createBlockData();
                                leaves.setPersistent(true);
                                w.getBlockAt(cx + c[0] + x, fy + y, cz + c[1] + z).setBlockData(leaves, false);
                            }
                    set(w, cx + c[0] + 1, fy + 1, cz + c[1], Material.PINK_PETALS);
                    set(w, cx + c[0] - 1, fy + 1, cz + c[1], Material.PINK_PETALS);
                }
            }
            case "sun_colosseum" -> {
                // a sun dial in the middle: four low cut-sandstone posts with red tops, well clear of the spawns
                for (int[] p : new int[][]{{3, 3}, {-3, 3}, {3, -3}, {-3, -3}}) {
                    set(w, cx + p[0], fy + 1, cz + p[1], Material.CUT_SANDSTONE);
                    set(w, cx + p[0], fy + 2, cz + p[1], Material.RED_TERRACOTTA);
                }
            }
            case "glacier_hall" -> {
                // ice spires in the corners
                for (int[] c : new int[][]{{-20, -20}, {20, -20}, {-20, 20}, {20, 20}})
                    for (int y = 1; y <= 6; y++) {
                        set(w, cx + c[0], fy + y, cz + c[1], y >= 5 ? Material.BLUE_ICE : Material.PACKED_ICE);
                        if (y <= 2) {
                            set(w, cx + c[0] + Integer.signum(c[0]) * -1, fy + y, cz + c[1], Material.PACKED_ICE);
                            set(w, cx + c[0], fy + y, cz + c[1] + Integer.signum(c[1]) * -1, Material.PACKED_ICE);
                        }
                    }
            }
            default -> { // evade_citadel: red and black banners of stone on the long walls, corner keeps
                for (int[] c : new int[][]{{-21, -21}, {21, -21}, {-21, 21}, {21, 21}}) {
                    for (int x = -1; x <= 1; x++)
                        for (int z = -1; z <= 1; z++)
                            for (int y = 1; y <= 5; y++) set(w, cx + c[0] + x, fy + y, cz + c[1] + z, y == 5 ? Material.CHISELED_STONE_BRICKS : Material.STONE_BRICKS);
                    lantern(w, cx + c[0], fy + 6, cz + c[1], false);
                }
                for (int sz : new int[]{-(HALF - 1), HALF - 1})
                    for (int x = -2; x <= 2; x++)
                        for (int y = 1; y <= 4; y++) set(w, cx + x, fy + y, cz + sz, y == 4 || Math.abs(x) == 2 ? Material.BLACK_CONCRETE : Material.RED_CONCRETE);
            }
        }
    }

    private static void set(World w, int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(m, false);
    }

    private static void lantern(World w, int x, int y, int z, boolean hanging) {
        Lantern l = (Lantern) Material.LANTERN.createBlockData();
        l.setHanging(hanging);
        w.getBlockAt(x, y, z).setBlockData(l, false);
    }
}
