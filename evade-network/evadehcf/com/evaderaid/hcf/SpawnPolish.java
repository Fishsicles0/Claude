package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;

import java.util.*;

/**
 * Tidies the spawn town: the plain cobblestone walking floor becomes patterned stone paving (stone bricks with a
 * polished andesite grid, a few cracked and mossy bricks), cobble slabs, stairs and walls become their stone brick
 * versions, and bare dirt patches get grass. Also finds and clears leftover builds hanging in the sky over spawn.
 */
final class SpawnPolish {
    private final EvadeHCF hcf;
    private int task = -1;

    SpawnPolish(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    private static boolean open(Block above) {
        Material m = above.getType();
        return m.isAir() || (above.isPassable() && m != Material.WATER && m != Material.LAVA);
    }

    /** The paving for one floor block: bricks with a 2-wide andesite grid every 10 blocks, centred on the 2x2 middle. */
    private static Material floor(int x, int z) {
        int gx = Math.floorMod(x, 10), gz = Math.floorMod(z, 10);
        boolean line = gx == 4 || gx == 5 || gz == 4 || gz == 5;
        if (line) return (gx == 4 || gx == 5) && (gz == 4 || gz == 5) ? Material.CHISELED_STONE_BRICKS : Material.POLISHED_ANDESITE;
        int h = (x * 73856093) ^ (z * 19349663);
        int r = Math.floorMod(h, 23);
        return r == 0 ? Material.CRACKED_STONE_BRICKS : r == 1 ? Material.MOSSY_STONE_BRICKS : Material.STONE_BRICKS;
    }

    private static BlockData swap(BlockData d, String from, String to) {
        try {
            return Bukkit.createBlockData(d.getAsString().replace("minecraft:" + from, "minecraft:" + to));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    void repave(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        if (task != -1) {
            if (by != null) EvadeHCF.bad(by, "Already repaving.");
            return;
        }
        int r = hcf.spawnRadius + 8, wr = hcf.warzoneRadius, f = hcf.shaper.floor();
        List<int[]> cols = new ArrayList<>(); // x, z, 0 spawn / 1 road / 2 road lamp spot
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) cols.add(new int[]{x, z, 0});
        // the four roads out to the warzone edge, leaving the event sites and vKahls' stretch of the north road alone
        List<int[]> keep = hcf.eventSites.footprints();
        for (int dd = r + 1; dd <= wr; dd++)
            for (int lat = -WorldShaper.HW - 1; lat <= WorldShaper.HW; lat++)
                for (int[] c : new int[][]{{lat, -dd}, {lat, dd}, {dd, lat}, {-dd, lat}}) {
                    if (c[1] <= -107 && c[1] >= -189 && Math.abs(c[0]) <= WorldShaper.HW + 1) continue;
                    boolean ev = false;
                    for (int[] k : keep) ev |= c[0] >= k[0] && c[0] <= k[2] && c[1] >= k[1] && c[1] <= k[3];
                    if (ev) continue;
                    boolean ns = Math.abs(c[0]) <= WorldShaper.HW + 1 && Math.abs(c[1]) == dd;
                    int along = ns ? c[1] : c[0], side = ns ? c[0] : c[1];
                    boolean lamp = Math.floorMod(along, 20) == 0 && (side == -WorldShaper.HW || side == WorldShaper.HW - 1);
                    cols.add(new int[]{c[0], c[1], lamp ? 2 : 1});
                }
        int[] i = {0};
        long[] n = {0, 0, 0};
        if (by != null) EvadeHCF.msg(by, "Repaving spawn...");
        task = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 20_000_000L;
            while (i[0] < cols.size() && System.nanoTime() < until) {
                int[] c = cols.get(i[0]++);
                int x = c[0], z = c[1];
                if (c[2] == 2) {
                    // a lamp post on the verge beside the road
                    int gy = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    Material g = w.getBlockAt(x, gy, z).getType();
                    if (Math.abs(gy - f) <= 3 && (g == Material.GRASS_BLOCK || g == Material.DIRT || g == Material.STONE_BRICKS || g == Material.POLISHED_ANDESITE || g == Material.COBBLESTONE)
                            && w.getBlockAt(x, gy + 1, z).getType().isAir() && w.getBlockAt(x, gy + 4, z).getType().isAir()) {
                        w.getBlockAt(x, gy + 1, z).setType(Material.CHISELED_STONE_BRICKS, false);
                        w.getBlockAt(x, gy + 2, z).setType(Material.STONE_BRICK_WALL, false);
                        w.getBlockAt(x, gy + 3, z).setType(Material.STONE_BRICK_WALL, false);
                        w.getBlockAt(x, gy + 4, z).setType(Material.LANTERN, false);
                        n[2]++;
                    }
                    continue;
                }
                int top = c[2] == 1 ? f + 3 : Math.min(w.getMaxHeight() - 2, w.getHighestBlockYAt(x, z) + 1);
                for (int y = c[2] == 1 ? f - 3 : 60; y <= top; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    Material m = b.getType();
                    if (m.isAir()) continue;
                    Block up = w.getBlockAt(x, y + 1, z);
                    switch (m) {
                        case CLAY -> {
                            if (c[2] != 1 || !open(up)) continue;
                            b.setType(floor(x, z), false);
                            n[0]++;
                        }
                        case COBBLESTONE, GRAVEL -> {
                            if (!open(up)) continue;
                            b.setType(floor(x, z), false);
                            n[0]++;
                        }
                        case MOSSY_COBBLESTONE -> {
                            if (!open(up)) continue;
                            b.setType(Material.MOSSY_STONE_BRICKS, false);
                            n[0]++;
                        }
                        case COBBLESTONE_SLAB, COBBLESTONE_STAIRS, COBBLESTONE_WALL, MOSSY_COBBLESTONE_SLAB, MOSSY_COBBLESTONE_STAIRS, MOSSY_COBBLESTONE_WALL -> {
                            String id = m.getKey().getKey();
                            String to = id.replace("mossy_cobblestone", "mossy_stone_brick").replace("cobblestone", "stone_brick");
                            BlockData nd = swap(b.getBlockData(), id, to);
                            if (nd != null) {
                                b.setBlockData(nd, false);
                                n[1]++;
                            }
                        }
                        case DIRT, COARSE_DIRT, ROOTED_DIRT -> {
                            if (c[2] != 0 || !open(up)) continue;
                            b.setType(Material.GRASS_BLOCK, false);
                            n[2]++;
                        }
                        default -> {
                        }
                    }
                }
            }
            if (i[0] >= cols.size()) {
                Bukkit.getScheduler().cancelTask(task);
                task = -1;
                hcf.getLogger().info("REPAVE done: " + n[0] + " floor, " + n[1] + " slabs/stairs/walls, " + n[2] + " dirt or road lamps");
                if (by != null) EvadeHCF.msg(by, "Spawn repaved: " + n[0] + " floor blocks.");
            }
        }, 1L, 1L).getTaskId();
    }

    /** Logs every chunk over spawn with blocks above y, so leftovers hanging in the sky can be found. */
    void skyScan(CommandSender by, int minY) {
        World w = hcf.world();
        if (w == null) return;
        int r = hcf.spawnRadius + 64;
        int found = 0;
        for (int cx = (-r) >> 4; cx <= r >> 4; cx++)
            for (int cz = (-r) >> 4; cz <= r >> 4; cz++) {
                int count = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                int x1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, z1 = Integer.MAX_VALUE, z2 = Integer.MIN_VALUE;
                Map<Material, Integer> mats = new HashMap<>();
                for (int x = cx << 4; x < (cx << 4) + 16; x++)
                    for (int z = cz << 4; z < (cz << 4) + 16; z++) {
                        int top = w.getHighestBlockYAt(x, z);
                        for (int y = minY; y <= top; y++) {
                            Material m = w.getBlockAt(x, y, z).getType();
                            if (m.isAir()) continue;
                            count++;
                            lo = Math.min(lo, y);
                            hi = Math.max(hi, y);
                            x1 = Math.min(x1, x);
                            x2 = Math.max(x2, x);
                            z1 = Math.min(z1, z);
                            z2 = Math.max(z2, z);
                            mats.merge(m, 1, Integer::sum);
                        }
                    }
                if (count == 0) continue;
                found++;
                String top3 = mats.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(4)
                        .map(e -> e.getKey().name().toLowerCase(Locale.ROOT) + "=" + e.getValue()).reduce((a, b) -> a + "," + b).orElse("");
                hcf.getLogger().info("SKY chunk " + cx + "," + cz + ": " + count + " blocks, x " + x1 + ".." + x2 + " y " + lo + ".." + hi + " z " + z1 + ".." + z2 + " [" + top3 + "]");
            }
        hcf.getLogger().info("SKY scan above y" + minY + " done: " + found + " chunks");
        if (by != null) EvadeHCF.msg(by, "Sky scan: " + found + " chunks (see console).");
    }

    /** Takes out a tree (trunk, leaves, and anything growing on it) within r blocks of a spot, and paves where it stood. */
    void clearTree(CommandSender by, int cx, int cy, int cz, int r) {
        World w = hcf.world();
        if (w == null) return;
        int n = 0;
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++)
                for (int y = cy - 2; y <= cy + 30; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    String id = b.getType().name();
                    boolean tree = id.endsWith("_LOG") || id.endsWith("_LEAVES") || id.endsWith("_WOOD") || id.equals("MELON") || id.equals("VINE")
                            || id.equals("COCOA") || id.equals("SNOW") || id.endsWith("AZALEA") || id.equals("MOSS_CARPET");
                    if (!tree) continue;
                    Block below = b.getRelative(org.bukkit.block.BlockFace.DOWN);
                    b.setType(Material.AIR, false);
                    n++;
                    Material bm = below.getType();
                    if (bm == Material.DIRT || bm == Material.GRASS_BLOCK || bm == Material.PODZOL || bm == Material.COARSE_DIRT || bm == Material.ROOTED_DIRT || bm == Material.MOSS_BLOCK)
                        below.setType(floor(x, z), false);
                }
        hcf.getLogger().info("TREE cleared: " + n + " blocks round " + cx + "," + cy + "," + cz);
        if (by != null) EvadeHCF.msg(by, "Tree cleared: " + n + " blocks.");
    }

    /** Fills in under every wall-walk stair step inside the event sites, so each flight is a solid staircase, not a strip on arches. */
    void solidStairs(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int f = hcf.shaper.floor(), n = 0;
        for (int[] k : hcf.eventSites.footprints())
            for (int x = k[0]; x <= k[2]; x++)
                for (int z = k[1]; z <= k[3]; z++)
                    for (int y = f + 2; y <= f + 30; y++) {
                        Block b = w.getBlockAt(x, y, z);
                        if (b.getType() != Material.STONE_BRICK_STAIRS || !(b.getBlockData() instanceof org.bukkit.block.data.type.Stairs s)
                                || s.getHalf() != org.bukkit.block.data.Bisected.Half.BOTTOM) continue;
                        // only a step that stands over air, upside-down stairs or a pier, all the way down to the floor
                        boolean ok = true;
                        for (int yy = y - 1; yy > f && ok; yy--) {
                            Material m = w.getBlockAt(x, yy, z).getType();
                            ok = m.isAir() || m == Material.STONE_BRICK_STAIRS || m == Material.STONE_BRICKS || m == Material.CHISELED_STONE_BRICKS;
                        }
                        if (!ok) continue;
                        for (int yy = y - 1; yy > f; yy--) {
                            Block u = w.getBlockAt(x, yy, z);
                            if (u.getType() != Material.STONE_BRICKS) {
                                u.setType(Material.STONE_BRICKS, false);
                                n++;
                            }
                        }
                    }
        hcf.getLogger().info("STAIRS filled: " + n + " blocks");
        if (by != null) EvadeHCF.msg(by, "Stairs made solid: " + n + " blocks.");
    }

    /** Round every event site: ponds filled to grass, and trees and snow cleared, so the ground round them is clean and flat. */
    void tidyEvents(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int f = hcf.shaper.floor(), n = 0, ring = 16;
        for (int[] k : hcf.eventSites.footprints())
            for (int x = k[0] - ring; x <= k[2] + ring; x++)
                for (int z = k[1] - ring; z <= k[3] + ring; z++) {
                    if (x >= k[0] && x <= k[2] && z >= k[1] && z <= k[3]) continue;
                    if (Math.abs(x) <= WorldShaper.HW + 1 || Math.abs(z) <= WorldShaper.HW + 1) continue; // the roads
                    for (int y = f + 1; y <= f + 40; y++) {
                        Block b = w.getBlockAt(x, y, z);
                        String id = b.getType().name();
                        if (id.endsWith("_LOG") || id.endsWith("_LEAVES") || id.equals("SNOW") || id.equals("VINE") || id.equals("WATER") || id.equals("MELON")) {
                            b.setType(Material.AIR, false);
                            n++;
                        }
                    }
                    for (int y = f - 6; y <= f; y++) {
                        Block b = w.getBlockAt(x, y, z);
                        Material m = b.getType();
                        if (m == Material.WATER || m.isAir() || m == Material.SEAGRASS || m == Material.TALL_SEAGRASS || m == Material.KELP || m == Material.KELP_PLANT
                                || (y == f && (m == Material.DIRT || m == Material.SAND || m == Material.GRAVEL || m == Material.CLAY))) {
                            b.setType(y == f ? Material.GRASS_BLOCK : Material.DIRT, false);
                            n++;
                        }
                    }
                }
        hcf.getLogger().info("TIDY round events: " + n + " blocks");
        if (by != null) EvadeHCF.msg(by, "Tidied round the events: " + n + " blocks.");
    }

    /**
     * Dresses the flat warzone with a few natural bits: trees, mossy boulders and bushes, spread out at random,
     * never on the roads, by the spawn wall or near the event sites. The ground itself stays flat.
     */
    void scatter(CommandSender by, int count) {
        World w = hcf.world();
        if (w == null) return;
        int f = hcf.shaper.floor(), lo = hcf.spawnRadius + 22, hi = hcf.warzoneRadius - 6;
        List<int[]> keep = hcf.eventSites.footprints();
        Random rnd = new Random(System.nanoTime());
        List<int[]> spots = new ArrayList<>();
        int tries = 0;
        while (spots.size() < count && tries++ < count * 40) {
            int x = rnd.nextInt(hi * 2 + 1) - hi, z = rnd.nextInt(hi * 2 + 1) - hi;
            if (Math.max(Math.abs(x), Math.abs(z)) < lo) continue;
            if (Math.abs(x) <= WorldShaper.HW + 5 || Math.abs(z) <= WorldShaper.HW + 5) continue;
            boolean near = false;
            for (int[] k : keep) near |= x >= k[0] - 16 && x <= k[2] + 16 && z >= k[1] - 16 && z <= k[3] + 16;
            for (int[] s : spots) near |= Math.abs(s[0] - x) < 11 && Math.abs(s[1] - z) < 11;
            if (!near) spots.add(new int[]{x, z, rnd.nextInt(100)});
        }
        int[] i = {0}, made = {0, 0, 0};
        int[] task = {0};
        if (by != null) EvadeHCF.msg(by, "Dressing the warzone: " + spots.size() + " spots...");
        task[0] = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 15_000_000L;
            while (i[0] < spots.size() && System.nanoTime() < until) {
                int[] s = spots.get(i[0]++);
                int x = s[0], z = s[1];
                Block g = w.getBlockAt(x, f, z);
                if (g.getType() != Material.GRASS_BLOCK || !w.getBlockAt(x, f + 1, z).isPassable()) continue;
                if (s[2] < 45) {
                    TreeType tt = s[2] < 18 ? TreeType.TREE : s[2] < 30 ? TreeType.BIRCH : s[2] < 40 ? TreeType.REDWOOD : TreeType.BIG_TREE;
                    if (w.generateTree(new Location(w, x, f + 1, z), rnd, tt)) made[0]++;
                } else if (s[2] < 75) {
                    // a boulder: a lumpy little pile of stone, mossy on top
                    int r = 1 + rnd.nextInt(2);
                    for (int dx = -r; dx <= r; dx++)
                        for (int dz = -r; dz <= r; dz++)
                            for (int dy = -1; dy <= r; dy++) {
                                double dist = Math.sqrt(dx * dx + dz * dz + dy * dy * 1.6) + rnd.nextDouble() * 0.6;
                                if (dist > r + 0.3) continue;
                                Material m = dy == r || (dy == r - 1 && rnd.nextInt(3) == 0) ? Material.MOSSY_COBBLESTONE
                                        : new Material[]{Material.STONE, Material.ANDESITE, Material.COBBLESTONE, Material.STONE, Material.TUFF}[rnd.nextInt(5)];
                                w.getBlockAt(x + dx, f + dy, z + dz).setType(m, false);
                            }
                    made[1]++;
                } else {
                    // a bush: a few leaves round a log stub, with flowers at its feet
                    w.getBlockAt(x, f + 1, z).setType(Material.OAK_LOG, false);
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dz = -1; dz <= 1; dz++)
                            for (int dy = 1; dy <= 2; dy++) {
                                if ((dx != 0 || dz != 0 || dy == 2) && (Math.abs(dx) + Math.abs(dz) < 2 || rnd.nextBoolean())
                                        && w.getBlockAt(x + dx, f + dy, z + dz).getType().isAir())
                                    w.getBlockAt(x + dx, f + dy, z + dz).setBlockData(Bukkit.createBlockData("minecraft:oak_leaves[persistent=true]"), false);
                            }
                    for (int k = 0; k < 3; k++) {
                        int fx = x + rnd.nextInt(5) - 2, fz = z + rnd.nextInt(5) - 2;
                        if (w.getBlockAt(fx, f, fz).getType() == Material.GRASS_BLOCK && w.getBlockAt(fx, f + 1, fz).getType().isAir())
                            w.getBlockAt(fx, f + 1, fz).setType(new Material[]{Material.POPPY, Material.DANDELION, Material.CORNFLOWER, Material.OXEYE_DAISY}[rnd.nextInt(4)], false);
                    }
                    made[2]++;
                }
            }
            if (i[0] >= spots.size()) {
                Bukkit.getScheduler().cancelTask(task[0]);
                hcf.getLogger().info("SCATTER done: " + made[0] + " trees, " + made[1] + " boulders, " + made[2] + " bushes");
                if (by != null) EvadeHCF.msg(by, "Warzone dressed: " + made[0] + " trees, " + made[1] + " boulders, " + made[2] + " bushes.");
            }
        }, 1L, 1L).getTaskId();
    }

    /**
     * Patchy open ground in the spawn town (grass, dirt, paths and plank patches with nothing solid over them, string
     * lights and lanterns aside) becomes stone paving, with any flowers or grass tufts on it taken off. Ground level only.
     */
    void floorFix(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int r = hcf.spawnRadius, n = 0, gy = hcf.hcfSpawn().getBlockY() - 1;
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                // top down, through air, lanterns, chains, plants and other see-through bits, to the first real block
                int y = gy + 40;
                while (y > gy - 6) {
                    Block t = w.getBlockAt(x, y, z);
                    if (t.getType().isOccluding() || t.getType().name().endsWith("_LEAVES")) break;
                    y--;
                }
                if (y < gy - 4 || y > gy + 4) continue;
                Block b = w.getBlockAt(x, y, z);
                String id = b.getType().name();
                boolean patch = id.equals("GRASS_BLOCK") || id.equals("DIRT") || id.equals("COARSE_DIRT") || id.equals("DIRT_PATH") || id.equals("PODZOL")
                        || id.equals("ROOTED_DIRT") || id.equals("MUD") || id.endsWith("_PLANKS") || id.equals("MOSS_BLOCK");
                if (!patch) continue;
                Block up = w.getBlockAt(x, y + 1, z);
                if (!up.getType().isAir() && !up.isPassable()) continue;
                // keep the soil that feeds a tree or a bush beside it
                boolean garden = false;
                for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {0, 0}}) {
                    String nb = w.getBlockAt(x + o[0], y + 1, z + o[1]).getType().name();
                    garden |= nb.endsWith("_LOG") || nb.endsWith("_SAPLING") || nb.endsWith("_LEAVES") || nb.endsWith("_WOOD");
                }
                if (garden) continue;
                if (!up.getType().isAir() && up.isPassable() && !up.getType().name().contains("LANTERN") && !up.getType().name().contains("CHAIN")
                        && !up.getType().name().endsWith("_SIGN") && !up.getType().name().contains("BANNER") && !up.getType().name().contains("TORCH"))
                    up.setType(Material.AIR, false);
                b.setType(floor(x, z), false);
                n++;
            }
        hcf.getLogger().info("FLOORFIX: " + n + " patchy floor blocks paved");
        if (by != null) EvadeHCF.msg(by, "Paved " + n + " patchy floor blocks.");
    }

    private static final Set<String> NATURAL = Set.of("GRASS_BLOCK", "DIRT", "COARSE_DIRT", "ROOTED_DIRT", "PODZOL", "DIRT_PATH", "MUD", "MOSS_BLOCK",
            "STONE", "ANDESITE", "DIORITE", "GRANITE", "TUFF", "DEEPSLATE", "GRAVEL", "SAND", "RED_SAND", "SANDSTONE", "CLAY", "COAL_ORE", "IRON_ORE", "COPPER_ORE",
            "SHORT_GRASS", "TALL_GRASS", "FERN", "LARGE_FERN", "DANDELION", "POPPY", "AZURE_BLUET", "OXEYE_DAISY", "CORNFLOWER", "ALLIUM", "BLUE_ORCHID",
            "LILY_OF_THE_VALLEY", "RED_TULIP", "ORANGE_TULIP", "WHITE_TULIP", "PINK_TULIP", "SUNFLOWER", "LILAC", "ROSE_BUSH", "PEONY", "SWEET_BERRY_BUSH",
            "BUSH", "FIREFLY_BUSH", "SHORT_DRY_GRASS", "TALL_DRY_GRASS", "LEAF_LITTER", "WILDFLOWERS", "PINK_PETALS", "SNOW", "VINE", "WATER",
            "OAK_PLANKS", "SPRUCE_PLANKS", "BIRCH_PLANKS", "DARK_OAK_PLANKS", "JUNGLE_PLANKS", "ACACIA_PLANKS");

    /**
     * Round the event sites: any bit of old terrain left standing above the flat floor (ledges, dirt and stone humps,
     * stray planks) is levelled to grass, holes below it are filled, and leaf clumps with no trunk near them are taken
     * out. A column with any built block in it is left alone, so the walls, stairs and decorations are never touched.
     */
    void levelGround(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int f = hcf.shaper.floor(), ring = 24, spawnKeep = hcf.spawnRadius + 10;
        List<int[]> cols = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int[] k : hcf.eventSites.footprints())
            for (int x = k[0] - ring; x <= k[2] + ring; x++)
                for (int z = k[1] - ring; z <= k[3] + ring; z++) {
                    if (Math.abs(x) <= WorldShaper.HW + 1 || Math.abs(z) <= WorldShaper.HW + 1) continue;
                    if (Math.max(Math.abs(x), Math.abs(z)) <= spawnKeep) continue;
                    if (seen.add(((long) x << 32) ^ (z & 0xffffffffL))) cols.add(new int[]{x, z});
                }
        int[] i = {0}, task = {0};
        long[] n = {0, 0};
        if (by != null) EvadeHCF.msg(by, "Levelling the ground round the events: " + cols.size() + " columns...");
        task[0] = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 20_000_000L;
            while (i[0] < cols.size() && System.nanoTime() < until) {
                int[] c = cols.get(i[0]++);
                int x = c[0], z = c[1];
                // anything built in this column? then leave it be
                boolean built = false;
                int lowLog = Integer.MAX_VALUE;
                for (int y = f + 1; y <= f + 40 && !built; y++) {
                    Material m = w.getBlockAt(x, y, z).getType();
                    String id = m.name();
                    if (m.isAir() || id.endsWith("_LEAVES")) continue;
                    if (id.endsWith("_LOG")) {
                        lowLog = Math.min(lowLog, y);
                        continue;
                    }
                    if (!NATURAL.contains(id)) built = true;
                }
                if (built) continue;
                boolean rootedTree = lowLog == f + 1;
                for (int y = f + 1; y <= f + 40; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    Material m = b.getType();
                    if (m.isAir()) continue;
                    String id = m.name();
                    if ((id.endsWith("_LOG") || id.endsWith("_LEAVES")) && rootedTree) continue;
                    if (id.endsWith("_LEAVES")) continue; // the leaf pass below decides
                    b.setType(Material.AIR, false);
                    n[0]++;
                }
                // the floor itself: solid all the way, grass on top
                for (int y = f - 4; y < f; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (b.getType().isAir() || b.isLiquid()) {
                        b.setType(Material.DIRT, false);
                        n[0]++;
                    }
                }
                Block top = w.getBlockAt(x, f, z);
                String tid = top.getType().name();
                if (top.getType().isAir() || top.isLiquid() || NATURAL.contains(tid) && !tid.equals("GRASS_BLOCK") || tid.endsWith("_PLANKS")) {
                    top.setType(Material.GRASS_BLOCK, false);
                    n[0]++;
                }
                // leaves with no trunk within four blocks are floating: take them out
                for (int y = f + 1; y <= f + 40; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (!b.getType().name().endsWith("_LEAVES")) continue;
                    boolean trunk = false;
                    for (int dx = -4; dx <= 4 && !trunk; dx++)
                        for (int dz = -4; dz <= 4 && !trunk; dz++)
                            for (int dy = -5; dy <= 2 && !trunk; dy++)
                                trunk = w.getBlockAt(x + dx, y + dy, z + dz).getType().name().endsWith("_LOG");
                    if (!trunk) {
                        b.setType(Material.AIR, false);
                        n[1]++;
                    }
                }
            }
            if (i[0] >= cols.size()) {
                Bukkit.getScheduler().cancelTask(task[0]);
                hcf.getLogger().info("LEVEL round events: " + n[0] + " blocks levelled, " + n[1] + " floating leaves");
                if (by != null) EvadeHCF.msg(by, "Ground levelled: " + n[0] + " blocks, " + n[1] + " floating leaves gone.");
            }
        }, 1L, 1L).getTaskId();
    }
    /** Logs a top-down map of an area: the height of the highest block over the floor, and what it is. For planning builds. */
    void blockMap(CommandSender by, int x1, int z1, int x2, int z2, int layer) {
        World w = hcf.world();
        if (w == null) return;
        int f = hcf.shaper.floor();
        hcf.getLogger().info("MAP x " + x1 + ".." + x2 + " z " + z1 + ".." + z2 + " floor " + f + " (rows are z, columns x)");
        for (int z = z1; z <= z2; z++) {
            StringBuilder h = new StringBuilder(), m = new StringBuilder();
            for (int x = x1; x <= x2; x++) {
                int top = -1;
                if (layer != Integer.MIN_VALUE) top = w.getBlockAt(x, layer, z).getType().isAir() ? -1 : layer;
                else for (int y = f + 36; y > f; y--) if (!w.getBlockAt(x, y, z).getType().isAir()) {
                    top = y;
                    break;
                }
                if (top < 0) {
                    h.append('.');
                    m.append('.');
                    continue;
                }
                h.append(Character.forDigit(Math.max(0, Math.min(35, top - f)), 36));
                String id = w.getBlockAt(x, top, z).getType().name();
                m.append(id.endsWith("_STAIRS") ? 'S' : id.endsWith("_SLAB") ? 's' : id.endsWith("_WALL") ? 'W' : id.contains("LANTERN") ? 'L'
                        : id.contains("BLACKSTONE") ? 'K' : id.contains("DEEPSLATE") ? 'D' : id.contains("STONE_BRICK") ? 'B' : id.contains("LADDER") ? 'H'
                        : id.equals("REDSTONE_BLOCK") ? 'R' : id.equals("GOLD_BLOCK") ? 'G' : id.contains("CONCRETE") || id.contains("WOOL") ? 'C' : id.contains("CARPET") ? 'c' : id.endsWith("_LOG") || id.endsWith("_LEAVES") ? 'T' : '?');
            }
            hcf.getLogger().info("MAP " + z + " " + h + " " + m);
        }
    }

    /** Empties a box (to air), a slice a tick. */
    void clearBox(CommandSender by, int x1, int y1, int z1, int x2, int y2, int z2) {
        World w = hcf.world();
        if (w == null) return;
        int ax = Math.min(x1, x2), bx = Math.max(x1, x2), ay = Math.min(y1, y2), by2 = Math.max(y1, y2), az = Math.min(z1, z2), bz = Math.max(z1, z2);
        int[] x = {ax};
        long[] n = {0};
        int[] t = {0};
        t[0] = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 20_000_000L;
            while (x[0] <= bx && System.nanoTime() < until) {
                for (int z = az; z <= bz; z++)
                    for (int y = ay; y <= by2; y++) {
                        Block b = w.getBlockAt(x[0], y, z);
                        if (!b.getType().isAir()) {
                            b.setType(Material.AIR, false);
                            n[0]++;
                        }
                    }
                x[0]++;
            }
            if (x[0] > bx) {
                Bukkit.getScheduler().cancelTask(t[0]);
                // anything that floated there (displays, item frames, armour stands) goes too
                for (org.bukkit.entity.Entity e : w.getNearbyEntities(new Location(w, (ax + bx) / 2.0, (ay + by2) / 2.0, (az + bz) / 2.0),
                        (bx - ax) / 2.0 + 1, (by2 - ay) / 2.0 + 1, (bz - az) / 2.0 + 1))
                    if (!(e instanceof org.bukkit.entity.Player)) e.remove();
                hcf.getLogger().info("CLEARBOX done: " + n[0] + " blocks at " + ax + "," + ay + "," + az + " .. " + bx + "," + by2 + "," + bz);
                if (by != null) EvadeHCF.msg(by, "Cleared " + n[0] + " blocks.");
            }
        }, 1L, 1L).getTaskId();
    }
}
