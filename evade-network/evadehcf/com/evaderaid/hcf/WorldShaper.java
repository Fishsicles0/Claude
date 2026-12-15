package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.command.CommandSender;
import org.bukkit.util.noise.SimplexNoiseGenerator;

import java.util.*;

/**
 * Staff tools that reshape the map:
 *  - roadscan: shows what the north road looks like along its length, so a stretch can be picked as the template
 *  - roadcopy: copies a stretch of the north road and tiles it along the other roads (rotated), out to the border
 *  - plains: turns the wilderness into flat plains (about 90% dead flat, gentle hills on the rest), with no water.
 * Spawn, the warzone, claims, event areas and the roads themselves are never touched by plains.
 * Both long jobs run a little each tick so the server keeps running, and can be stopped.
 */
final class WorldShaper {
    private final EvadeHCF hcf;
    static final int HW = 16; // roads are 2 chunks wide: offset -16..16 from the centre line

    WorldShaper(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    int floor() {
        return hcf.getConfig().getInt("road-floor-y", 64);
    }

    /** True inside a main road band (2 chunks wide, spawn edge to the border). */
    boolean onRoad(int x, int z) {
        int b = hcf.borderRadius;
        return (Math.abs(x) <= HW && Math.abs(z) <= b) || (Math.abs(z) <= HW && Math.abs(x) <= b);
    }

    /** Areas no job may change: spawn, event builds and their surroundings. */
    private boolean protectedArea(int x, int z) {
        if (Math.abs(x) <= hcf.spawnRadius + 2 && Math.abs(z) <= hcf.spawnRadius + 2) return true;
        for (Koth.Zone k : hcf.koth.zoneList()) if (near(k, x, z, 24)) return true;
        if (hcf.community.citadel != null && near(hcf.community.citadel, x, z, 60)) return true;
        if (hcf.eventsPlus.summit != null && near(hcf.eventsPlus.summit, x, z, 40)) return true;
        return false;
    }

    /** For the warzone pass: spawn (just the claim), KOTH pads and the Stairway. The old Citadel mountain is NOT kept. */
    private boolean protectedWarzone(int x, int z) {
        if (Math.abs(x) <= hcf.spawnRadius && Math.abs(z) <= hcf.spawnRadius) return true;
        for (Koth.Zone k : hcf.koth.zoneList()) if (near(k, x, z, 24)) return true;
        if (hcf.community.citadel != null && hcf.getConfig().getBoolean("citadel.flat") && near(hcf.community.citadel, x, z, 50)) return true;
        if (hcf.eventsPlus.summit != null && near(hcf.eventsPlus.summit, x, z, 40)) return true;
        return false;
    }

    private static boolean near(Koth.Zone k, int x, int z, int m) {
        return x >= Math.min(k.x1(), k.x2()) - m && x <= Math.max(k.x1(), k.x2()) + m
                && z >= Math.min(k.z1(), k.z2()) - m && z <= Math.max(k.z1(), k.z2()) + m;
    }

    private boolean claimedNear(int x, int z, int m) {
        for (Team t : hcf.teams.values())
            for (Team.Claim c : t.claims)
                if (x >= c.x1() - m && x <= c.x2() + m && z >= c.z1() - m && z <= c.z2() + m) return true;
        return false;
    }

    // ================================================================ road scan

    void roadScan(CommandSender s, int lateral) {
        World w = hcf.world();
        int f = floor();
        Map<Long, Integer> ids = new LinkedHashMap<>();
        List<String> runs = new ArrayList<>();
        int runStart = -1, runId = -1;
        for (int d = hcf.spawnRadius + 1; d <= hcf.borderRadius; d++) {
            int z = -d;
            long hsh = 1;
            for (int x = -lateral; x <= lateral; x++)
                for (int y = f - 3; y <= f + 12; y++) hsh = hsh * 31 + w.getBlockAt(x, y, z).getBlockData().getAsString().hashCode();
            Integer id = ids.get(hsh);
            if (id == null) {
                id = ids.size();
                ids.put(hsh, id);
                if (id < 12) {
                    StringBuilder sb = new StringBuilder("ROADSCAN profile #" + id + " (first at z" + z + "):");
                    for (int x = -lateral; x <= lateral; x++) {
                        Block top = null;
                        for (int y = f + 12; y >= f - 3; y--) {
                            Block b = w.getBlockAt(x, y, z);
                            if (!b.getType().isAir()) {
                                top = b;
                                break;
                            }
                        }
                        sb.append(' ').append(x).append('=').append(top == null ? "air" : top.getType().name().toLowerCase(Locale.ROOT)
                                .replace("polished_", "p_").replace("cobblestone", "cobble").replace("_block", "") + "@" + (top.getY() - f));
                    }
                    hcf.getLogger().info(sb.toString());
                }
            }
            if (id != runId) {
                if (runId >= 0) runs.add("z" + (-runStart) + ".." + (-(d - 1)) + "=#" + runId);
                runStart = d;
                runId = id;
            }
        }
        runs.add("z" + (-runStart) + ".." + (-hcf.borderRadius) + "=#" + runId);
        StringBuilder sb = new StringBuilder();
        for (String r : runs) {
            if (sb.length() > 900) {
                hcf.getLogger().info("ROADSCAN runs " + sb);
                sb.setLength(0);
            }
            sb.append(r).append(' ');
        }
        hcf.getLogger().info("ROADSCAN runs " + sb);
        hcf.getLogger().info("ROADSCAN " + ids.size() + " different cross-sections, " + runs.size() + " runs");
        EvadeHCF.msg(s, "Road scan written to the console (" + ids.size() + " different cross-sections).");
    }

    // ================================================================ road copy

    private int roadTask = -1;

    /**
     * Copies the north road between distances from..to (blocks from 0,0) and tiles it along the roads named,
     * from the spawn edge to the border. y range floor-6..floor+top.
     */
    void roadCopy(CommandSender s, int from, int to, List<String> roads, int top) {
        if (roadTask != -1) {
            EvadeHCF.bad(s, "A road copy is already running.");
            return;
        }
        World w = hcf.world();
        int f = floor();
        int a = Math.min(from, to), b = Math.max(from, to), len = b - a + 1;
        int y0 = f - 6, y1 = f + top;
        BlockData[][][] tpl = new BlockData[len][2 * HW + 1][y1 - y0 + 1];
        for (int i = 0; i < len; i++)
            for (int o = -HW; o <= HW; o++)
                for (int y = y0; y <= y1; y++) tpl[i][o + HW][y - y0] = w.getBlockAt(o, y, -(a + i)).getBlockData();
        Map<String, StructureRotation> rot = Map.of("north", StructureRotation.NONE, "east", StructureRotation.CLOCKWISE_90,
                "south", StructureRotation.CLOCKWISE_180, "west", StructureRotation.COUNTERCLOCKWISE_90);
        List<int[]> rows = new ArrayList<>(); // road index, distance
        List<String> names = new ArrayList<>();
        for (String r : roads) if (rot.containsKey(r)) names.add(r);
        int start = hcf.spawnRadius + 1;
        for (int ri = 0; ri < names.size(); ri++)
            for (int d = start; d <= hcf.borderRadius; d++) {
                if (names.get(ri).equals("north") && d >= a && d <= b) continue; // never over the template itself
                rows.add(new int[]{ri, d});
            }
        int[] idx = {0};
        long[] changed = {0};
        int[] skipped = {0};
        EvadeHCF.msg(s, "Copying " + len + " blocks of the north road (" + a + " to " + b + " out) onto " + names + "...");
        hcf.getLogger().info("ROADCOPY start: template " + a + ".." + b + " onto " + names + ", " + rows.size() + " rows");
        roadTask = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 25_000_000L;
            while (idx[0] < rows.size() && System.nanoTime() < until) {
                int[] row = rows.get(idx[0]++);
                String name = names.get(row[0]);
                StructureRotation r = rot.get(name);
                int d = row[1];
                int si = Math.floorMod(d - a, len);
                for (int o = -HW; o <= HW; o++) {
                    int[] xz = place(r, o, d);
                    if (protectedArea(xz[0], xz[1]) || claimedNear(xz[0], xz[1], 0)) {
                        skipped[0]++;
                        continue;
                    }
                    for (int y = y0; y <= y1; y++) {
                        BlockData bd = tpl[si][o + HW][y - y0].clone();
                        if (r != StructureRotation.NONE) bd.rotate(r);
                        Block blk = w.getBlockAt(xz[0], y, xz[1]);
                        if (!blk.getBlockData().equals(bd)) {
                            blk.setBlockData(bd, false);
                            changed[0]++;
                        }
                    }
                    // clear terrain above the copied slab so hills don't hang over the road
                    for (int y = y1 + 1; y <= y1 + 40; y++) {
                        Block blk = w.getBlockAt(xz[0], y, xz[1]);
                        if (!blk.getType().isAir()) {
                            blk.setType(Material.AIR, false);
                            changed[0]++;
                        }
                    }
                }
            }
            if (idx[0] % 2000 < 20) hcf.getLogger().info("ROADCOPY " + idx[0] + "/" + rows.size());
            if (idx[0] >= rows.size()) {
                Bukkit.getScheduler().cancelTask(roadTask);
                roadTask = -1;
                hcf.getLogger().info("ROADCOPY done: " + changed[0] + " blocks changed, " + skipped[0] + " columns skipped (spawn, events or claims)");
                Bukkit.broadcast(EvadeHCF.c("&c&lRoads &7rebuilt to the border, 2 chunks wide."), "evadehcf.admin");
            }
        }, 1L, 1L).getTaskId();
    }

    /** The road design: vKahls' stretch of the north road (distances 107..186), floor-6 .. floor+30. */
    private BlockData[][][] template() {
        World w = hcf.world();
        int f = floor(), a = hcf.getConfig().getInt("roads.template-from", 107), b = hcf.getConfig().getInt("roads.template-to", 186);
        int len = b - a + 1, y0 = f - 6, y1 = f + 30;
        BlockData[][][] tpl = new BlockData[len][2 * HW + 1][y1 - y0 + 1];
        for (int i = 0; i < len; i++)
            for (int o = -HW; o <= HW; o++)
                for (int y = y0; y <= y1; y++) tpl[i][o + HW][y - y0] = w.getBlockAt(o, y, -(a + i)).getBlockData();
        return tpl;
    }

    private static final Map<String, StructureRotation> ROT = Map.of("north", StructureRotation.NONE, "east", StructureRotation.CLOCKWISE_90,
            "south", StructureRotation.CLOCKWISE_180, "west", StructureRotation.COUNTERCLOCKWISE_90);

    /** Copies road rows dFrom..dTo onto one road right now (ignores the spawn/event margins, never touches vKahls' stretch). */
    int roadRows(String road, int dFrom, int dTo) {
        World w = hcf.world();
        StructureRotation r = ROT.get(road);
        if (w == null || r == null) return 0;
        BlockData[][][] tpl = template();
        int f = floor(), y0 = f - 6, y1 = f + 30, a = hcf.getConfig().getInt("roads.template-from", 107), len = tpl.length;
        int changed = 0;
        for (int d = dFrom; d <= dTo; d++) {
            if (road.equals("north") && d >= a && d <= 189) continue;
            int si = Math.floorMod(d - a, len);
            for (int o = -HW; o <= HW; o++) {
                int[] xz = place(r, o, d);
                w.getChunkAt(xz[0] >> 4, xz[1] >> 4);
                for (int y = y0; y <= y1; y++) {
                    BlockData bd = tpl[si][o + HW][y - y0].clone();
                    if (r != StructureRotation.NONE) bd.rotate(r);
                    Block blk = w.getBlockAt(xz[0], y, xz[1]);
                    if (!blk.getBlockData().equals(bd)) {
                        blk.setBlockData(bd, false);
                        changed++;
                    }
                }
                for (int y = y1 + 1; y <= y1 + 60; y++) {
                    Block blk = w.getBlockAt(xz[0], y, xz[1]);
                    if (!blk.getType().isAir()) {
                        blk.setType(Material.AIR, false);
                        changed++;
                    }
                }
            }
        }
        hcf.getLogger().info("ROADROWS " + road + " " + dFrom + ".." + dTo + ": " + changed + " blocks");
        return changed;
    }

    private int edgeTask = -1;

    /**
     * The strips right beside each road (3 blocks each side, spawn edge to the border) were left alone by both plains
     * passes and the road copy: flatten them to match, keeping anything built.
     */
    void roadEdges(CommandSender s) {
        if (edgeTask != -1) {
            EvadeHCF.bad(s, "Already running.");
            return;
        }
        World w = hcf.world();
        int f = floor(), sr = hcf.spawnRadius, b = hcf.borderRadius;
        List<int[]> cols = new ArrayList<>();
        for (String road : List.of("north", "east", "south", "west"))
            for (int d = sr + 1; d <= b; d++)
                for (int side : new int[]{-1, 1})
                    for (int k = HW + 1; k <= HW + 3; k++) cols.add(place(ROT.get(road), side * k, d));
        int[] idx = {0}, done = {0}, kept = {0};
        Random r = new Random();
        EvadeHCF.msg(s, "Flattening the strips beside the roads: " + cols.size() + " columns...");
        edgeTask = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 25_000_000L;
            while (idx[0] < cols.size() && System.nanoTime() < until) {
                int[] c = cols.get(idx[0]++);
                int x = c[0], z = c[1];
                if (Math.abs(x) <= sr && Math.abs(z) <= sr) continue;
                if (protectedWarzone(x, z) || claimedNear(x, z, 1)) continue;
                w.getChunkAt(x >> 4, z >> 4);
                if (!nearOldCitadel(x, z) && built(w, x, z, f)) {
                    kept[0]++;
                    continue;
                }
                column(w, x, z, f, r);
                done[0]++;
            }
            if (idx[0] >= cols.size()) {
                Bukkit.getScheduler().cancelTask(edgeTask);
                edgeTask = -1;
                hcf.getLogger().info("ROADEDGES done: " + done[0] + " columns flattened, " + kept[0] + " built columns kept");
                if (s != null) EvadeHCF.msg(s, "Road edges done: " + done[0] + " columns flattened, " + kept[0] + " kept.");
            }
        }, 1L, 1L).getTaskId();
    }

    /** Low, open ground: nothing standing on it higher than a block above the road floor. */
    private boolean lowGround(World w, int x, int z) {
        int top = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (top > floor() + 1) return false;
        Material m = w.getBlockAt(x, top, z).getType();
        return !Tag.LOGS.isTagged(m) && !m.name().contains("FENCE") && !m.name().contains("WALL") && !m.name().contains("DOOR");
    }

    /**
     * Where each road meets spawn: runs the road on, at full width and with a straight end, over the low grass and loose
     * cobble at the edge of the spawn build, and grasses over any old stripes beside it.
     */
    void roadEnds(CommandSender s) {
        World w = hcf.world();
        int sr = hcf.spawnRadius, f = floor();
        StringBuilder out = new StringBuilder();
        for (String road : List.of("north", "east", "south", "west")) {
            StructureRotation r = ROT.get(road);
            int d0 = sr + 3;
            for (int d = sr + 2; d >= sr - 24; d--) {
                boolean clear = true;
                for (int o = -HW; o <= HW && clear; o++) {
                    int[] xz = place(r, o, d);
                    w.getChunkAt(xz[0] >> 4, xz[1] >> 4);
                    clear = lowGround(w, xz[0], xz[1]);
                }
                if (!clear) break;
                d0 = d;
            }
            if (d0 <= sr + 2) roadRows(road, d0, sr + 2);
            // beside the road end: old stripes and loose stone become grass at the floor
            int greened = 0;
            for (int d = d0; d <= sr + 6; d++)
                for (int side : new int[]{-1, 1})
                    for (int k = HW + 1; k <= HW + 6; k++) {
                        int[] xz = place(r, side * k, d);
                        if (Math.max(Math.abs(xz[0]), Math.abs(xz[1])) <= sr && d < sr - 1) continue; // inside spawn: leave the build alone
                        if (!lowGround(w, xz[0], xz[1])) continue;
                        Block top = w.getBlockAt(xz[0], w.getHighestBlockYAt(xz[0], xz[1], HeightMap.MOTION_BLOCKING_NO_LEAVES), xz[1]);
                        Material m = top.getType();
                        if (m == Material.GRASS_BLOCK && top.getY() == f) continue;
                        if (m == Material.GRAVEL || m == Material.COBBLESTONE || m == Material.STONE || m == Material.ANDESITE || m == Material.DIRT_PATH
                                || m == Material.COARSE_DIRT || m == Material.DIRT || m.name().endsWith("_SLAB") || m == Material.STONE_BRICKS
                                || m == Material.MOSSY_COBBLESTONE || m == Material.GRASS_BLOCK || m == Material.POLISHED_ANDESITE || m == Material.SMOOTH_STONE) {
                            for (int y = top.getY(); y > f; y--) w.getBlockAt(xz[0], y, xz[1]).setType(Material.AIR, false);
                            w.getBlockAt(xz[0], f, xz[1]).setType(Material.GRASS_BLOCK, false);
                            for (int y = f - 1; y >= f - 3; y--) w.getBlockAt(xz[0], y, xz[1]).setType(Material.DIRT, false);
                            greened++;
                        }
                    }
            out.append(road).append(" from ").append(d0).append(" (").append(greened).append(" side blocks grassed) ");
        }
        hcf.getLogger().info("ROADENDS " + out);
        if (s != null) EvadeHCF.msg(s, "Road ends tidied: " + out);
    }

    /** /hcf colormap x1 z1 x2 z2: map colour (RRGGBB) and height of the top block of every column, one row per line, to look at the build from above. */
    void colorMap(CommandSender s, int x1, int z1, int x2, int z2) {
        colorMap(s, x1, z1, x2, z2, hcf.world(), 1, Integer.MAX_VALUE);
    }

    /** Same map for any world, every step-th block; blocks above maxY (a floating island) are looked under. */
    void colorMap(CommandSender s, int x1, int z1, int x2, int z2, World w, int step, int maxY) {
        int top = Math.min(maxY, w.getMaxHeight() - 1);
        StringBuilder sb = new StringBuilder(x1 + " " + z1 + " " + x2 + " " + z2 + " step " + step + " maxY " + top + " world " + w.getName() + " (y+64 per cell, scanned block by block)\n");
        for (int z = z1; z <= z2; z += step) {
            for (int x = x1; x <= x2; x += step) {
                // always scan down block by block: FAWE pastes don't refresh the heightmaps
                int y = top;
                // skip air and blocks with no map colour (barrier roofs, light, structure void) to show the floor under them
                while (y > w.getMinHeight() && (w.getBlockAt(x, y, z).getType().isAir()
                        || w.getBlockAt(x, y, z).getBlockData().getMapColor().asRGB() == 0)) y--;
                Block b = w.getBlockAt(x, y, z);
                int rgb = b.getBlockData().getMapColor().asRGB();
                sb.append(String.format("%06x%03d ", rgb & 0xffffff, Math.max(0, Math.min(999, y + 64))));
            }
            sb.append('\n');
        }
        try {
            java.nio.file.Files.writeString(new java.io.File(hcf.getDataFolder(), "colormap.txt").toPath(), sb.toString());
            EvadeHCF.msg(s, "Wrote colormap.txt");
        } catch (Exception e) {
            EvadeHCF.bad(s, "Couldn't write it: " + e);
        }
    }
    /** /hcf surfacemap x1 z1 x2 z2: the top block of every column (kind + height above the road floor), for planning. */
    void surfaceMap(CommandSender s, int x1, int z1, int x2, int z2) {
        World w = hcf.world();
        int f = floor();
        StringBuilder sb = new StringBuilder("surface " + x1 + "," + z1 + " .. " + x2 + "," + z2 + "  floor " + f + "\n");
        for (int z = z1; z <= z2; z++) {
            sb.append(String.format("%5d ", z));
            for (int x = x1; x <= x2; x++) {
                w.getChunkAt(x >> 4, z >> 4);
                int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                Material m = w.getBlockAt(x, y, z).getType();
                String n = m.name();
                char k = n.equals("GRASS_BLOCK") ? 'g' : n.contains("GRAVEL") ? 'v' : n.equals("COBBLESTONE") || n.equals("MOSSY_COBBLESTONE") ? 'c'
                        : n.equals("BEDROCK") ? 'B' : n.contains("BLACKSTONE") ? 'k' : n.contains("ANDESITE") ? 'a' : n.contains("STONE_BRICK") ? 'b'
                        : n.equals("STONE") || n.equals("SMOOTH_STONE") ? 's' : n.contains("SLAB") ? '_' : n.contains("DIRT") || n.contains("PATH") ? 'd'
                        : Tag.PLANKS.isTagged(m) || Tag.LOGS.isTagged(m) ? 'w' : n.contains("WATER") ? '~' : n.contains("RED") ? 'r'
                        : n.contains("WHITE") || n.contains("QUARTZ") || n.contains("DIORITE") || n.contains("CALCITE") ? 'q' : 'x';
                int h = y - f;
                sb.append(k).append(h < -9 ? "-" : h > 9 ? "+" : h < 0 ? String.valueOf((char) ('a' + (-h - 1))) : String.valueOf(h));
            }
            sb.append('\n');
        }
        try {
            java.nio.file.Files.writeString(new java.io.File(hcf.getDataFolder(), "surfacemap.txt").toPath(), sb.toString());
            EvadeHCF.msg(s, "Wrote surfacemap.txt");
        } catch (Exception e) {
            EvadeHCF.bad(s, "Couldn't write it: " + e);
        }
    }

    /** North-road local (offset, distance) to world x,z for a road rotated by r. */
    /** Logs the top block across the north road at a few rows, to find where the paving is centred. */
    void roadMid(CommandSender s) {
        World w = hcf.world();
        int f = floor();
        for (int z : new int[]{-110, -125, -140, -155, -170, -185, -200}) {
            StringBuilder sb = new StringBuilder("ROADMID z" + z + ":");
            for (int x = -HW - 2; x <= HW + 2; x++) {
                Block top = null;
                for (int y = f + 3; y >= f - 2; y--) {
                    Block b = w.getBlockAt(x, y, z);
                    if (!b.getType().isAir() && b.getType() != Material.SHORT_GRASS) { top = b; break; }
                }
                sb.append(" ").append(x).append("=").append(top == null ? "air" : top.getType().name().toLowerCase().replace("_block", "").replace("polished_", "p").replace("stone_bricks", "sb")).append(top == null ? "" : "@" + (top.getY() - f));
            }
            hcf.getLogger().info(sb.toString());
        }
    }

    private int holeTask = -1;
    private static final Set<Material> GROUND = EnumSet.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT,
            Material.PODZOL, Material.DIRT_PATH, Material.STONE, Material.GRAVEL, Material.SAND, Material.MUD, Material.FARMLAND);

    /**
     * Fills the small pits left in the flattened ground across the map: a column that sits 1 to 6 below at least three of
     * its four neighbours (whose tops are grass or dirt) is filled with dirt up to their height and grassed over. Spawn,
     * roads, claims and event sites are left alone. Runs a slice of the map each tick, twice over so 2-wide pits close too.
     */
    void fillHoles(CommandSender s) {
        if (holeTask != -1) {
            EvadeHCF.bad(s, "Already running.");
            return;
        }
        World w = hcf.world();
        int b = hcf.borderRadius, cr = (b >> 4) + 1;
        List<int[]> chunks = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++)
            for (int cx = -cr; cx <= cr; cx++)
                for (int cz = -cr; cz <= cr; cz++) chunks.add(new int[]{cx, cz});
        int[] idx = {0}, filled = {0};
        EvadeHCF.msg(s, "Filling holes over " + chunks.size() / 2 + " chunks (two passes)...");
        holeTask = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 20_000_000L;
            while (idx[0] < chunks.size() && System.nanoTime() < until) {
                int[] c = chunks.get(idx[0]++);
                if (!w.isChunkGenerated(c[0], c[1])) continue;
                w.getChunkAt(c[0], c[1]);
                for (int x = c[0] << 4; x < (c[0] << 4) + 16; x++)
                    for (int z = c[1] << 4; z < (c[1] << 4) + 16; z++) {
                        if (Math.abs(x) > b || Math.abs(z) > b) continue;
                        if (Math.abs(x) <= hcf.spawnRadius + 4 && Math.abs(z) <= hcf.spawnRadius + 4) continue;
                        if (onRoad(x, z) || protectedArea(x, z) || claimedNear(x, z, 0)) continue;
                        filled[0] += fillColumn(w, x, z);
                    }
            }
            if (idx[0] >= chunks.size()) {
                Bukkit.getScheduler().cancelTask(holeTask);
                holeTask = -1;
                hcf.getLogger().info("HOLES done: " + filled[0] + " columns filled");
                EvadeHCF.msg(s, "Holes filled: " + filled[0] + " columns.");
            }
        }, 1L, 1L).getTaskId();
    }

    private static int topY(World w, int x, int z) {
        return w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
    }

    private int fillColumn(World w, int x, int z) {
        int h = topY(w, x, z);
        Block top = w.getBlockAt(x, h, z);
        if (!GROUND.contains(top.getType()) && !top.isLiquid()) return 0;
        int[] nh = new int[4];
        int higher = 0, n = 0;
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int y = topY(w, x + o[0], z + o[1]);
            Material m = w.getBlockAt(x + o[0], y, z + o[1]).getType();
            if (y > h && y - h <= 6 && (m == Material.GRASS_BLOCK || m == Material.DIRT || m == Material.COARSE_DIRT)) nh[higher++] = y;
            n++;
        }
        if (higher < 3) return 0;
        int target = Integer.MAX_VALUE;
        for (int i = 0; i < higher; i++) target = Math.min(target, nh[i]);
        for (int y = h; y < target; y++) w.getBlockAt(x, y, z).setType(Material.DIRT, false);
        // clear whatever sits in the hole (tall grass, flowers) and grass the top
        Block above = w.getBlockAt(x, target + 1, z);
        if (!above.getType().isSolid()) above.setType(Material.AIR, false);
        w.getBlockAt(x, target, z).setType(Material.GRASS_BLOCK, false);
        return 1;
    }

    static int[] place(StructureRotation r, int o, int d) {
        return switch (r) {
            case NONE -> new int[]{o, -d};
            case CLOCKWISE_90 -> new int[]{d, o};
            case CLOCKWISE_180 -> new int[]{-o, d};
            case COUNTERCLOCKWISE_90 -> new int[]{-d, -o};
        };
    }

    // ================================================================ plains

    private int plainsTask = -1;
    private List<long[]> plainsChunks;
    private int plainsIdx;
    private double hillT;
    private SimplexNoiseGenerator noise;
    private long plainsChanged;
    private int keptCols;
    private final Set<String> keptChunks = new TreeSet<>();

    private boolean nearOldCitadel(int x, int z) {
        int cx = hcf.getConfig().getInt("citadel.x", 0), cz = hcf.getConfig().getInt("citadel.z", -240);
        return Math.abs(x - cx) <= 75 && Math.abs(z - cz) <= 75;
    }

    /** Natural blocks: terrain, water, plants, trees. Anything else in a column means someone built there. */
    private static boolean natural(Material m) {
        if (m.isAir() || wet(m) || Tag.LOGS.isTagged(m) || Tag.LEAVES.isTagged(m) || Tag.DIRT.isTagged(m) || Tag.BASE_STONE_OVERWORLD.isTagged(m)
                || Tag.SAND.isTagged(m) || Tag.ICE.isTagged(m) || Tag.REPLACEABLE.isTagged(m) || Tag.FLOWERS.isTagged(m) || Tag.SAPLINGS.isTagged(m)) return true;
        String n = m.name();
        return n.endsWith("_ORE") || n.equals("GRAVEL") || n.equals("CLAY") || n.contains("SNOW") || n.equals("BEDROCK") || n.contains("SANDSTONE")
                || (n.contains("TERRACOTTA") && !n.contains("GLAZED")) || n.contains("MUSHROOM") || n.equals("CACTUS") || n.equals("SUGAR_CANE")
                || n.equals("PUMPKIN") || n.equals("MELON") || n.equals("BEE_NEST") || n.contains("BAMBOO") || n.equals("LILY_PAD") || n.contains("AZALEA")
                || n.equals("SWEET_BERRY_BUSH") || n.equals("COCOA") || n.contains("AMETHYST") || n.equals("OBSIDIAN") || n.equals("MAGMA_BLOCK")
                || n.contains("DRIPSTONE") || n.equals("CALCITE") || n.equals("SMOOTH_BASALT") || n.contains("GLOW_LICHEN") || n.contains("VINE")
                || n.equals("COBWEB") || n.contains("ROOTS") || n.equals("MUD");
    }

    /** True when the column holds something built (kept as it is): flat cobble, gravel or andesite stripes at road level don't count. */
    private boolean built(World w, int x, int z, int f) {
        int top = w.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE);
        for (int y = f - 2; y <= top; y++) {
            Material m = w.getBlockAt(x, y, z).getType();
            if (natural(m)) continue;
            if (y <= f + 1 && (m == Material.COBBLESTONE || m == Material.MOSSY_COBBLESTONE || m == Material.ANDESITE || m == Material.POLISHED_ANDESITE
                    || m == Material.STONE_SLAB || m == Material.SMOOTH_STONE_SLAB || m == Material.COBBLESTONE_SLAB || m == Material.DIRT_PATH)) continue;
            return true;
        }
        return false;
    }
    private boolean plainsWar;

    String plainsStatus() {
        if (plainsTask == -1)
            return plainsChunks == null ? "Plains: not running." : "Plains: stopped at chunk " + plainsIdx + "/" + plainsChunks.size() + ".";
        return "Plains: " + plainsIdx + "/" + plainsChunks.size() + " chunks (" + (plainsIdx * 100 / Math.max(1, plainsChunks.size())) + "%), " + plainsChanged + " blocks changed.";
    }

    void plainsStop(CommandSender s) {
        if (plainsTask != -1) Bukkit.getScheduler().cancelTask(plainsTask);
        plainsTask = -1;
        hcf.getConfig().set(plainsWar ? "plains.warzone-progress" : "plains.progress", plainsIdx);
        hcf.saveConfig();
        EvadeHCF.msg(s, plainsStatus());
    }

    /** Height above the floor at x,z: 0 on about 90% of the map, gentle hills up to 9 blocks on the rest. */
    int hill(int x, int z) {
        double n = noise.noise(x / 120.0, z / 120.0) * 0.8 + noise.noise(x / 45.0, z / 45.0) * 0.2;
        if (n <= hillT) return 0;
        return (int) Math.round((n - hillT) / (1 - hillT) * 9);
    }

    void plainsStart(CommandSender s, boolean resume) {
        plainsStart(s, resume, false);
    }

    void plainsStart(CommandSender s, boolean resume, boolean warzone) {
        if (plainsTask != -1) {
            EvadeHCF.bad(s, "Plains is already running. " + plainsStatus());
            return;
        }
        World w = hcf.world();
        noise = new SimplexNoiseGenerator(w.getSeed() ^ 0x5EEDL);
        // pick the threshold so ~10% of the map gets hills
        List<Double> sample = new ArrayList<>();
        Random rnd = new Random(7);
        for (int i = 0; i < 20000; i++) {
            int x = rnd.nextInt(2000) - 1000, z = rnd.nextInt(2000) - 1000;
            sample.add(noise.noise(x / 120.0, z / 120.0) * 0.8 + noise.noise(x / 45.0, z / 45.0) * 0.2);
        }
        Collections.sort(sample);
        hillT = sample.get((int) (sample.size() * 0.9));
        int b = hcf.borderRadius, wz = hcf.warzoneRadius;
        plainsChunks = new ArrayList<>();
        for (int cx = Math.floorDiv(-b, 16); cx <= Math.floorDiv(b, 16); cx++)
            for (int cz = Math.floorDiv(-b, 16); cz <= Math.floorDiv(b, 16); cz++) {
                int x0 = cx * 16, z0 = cz * 16;
                boolean allIn = x0 >= -wz && x0 + 15 <= wz && z0 >= -wz && z0 + 15 <= wz;
                boolean anyIn = x0 + 15 >= -wz && x0 <= wz && z0 + 15 >= -wz && z0 <= wz;
                int sr = hcf.spawnRadius;
                boolean inSpawn = x0 >= -sr && x0 + 15 <= sr && z0 >= -sr && z0 + 15 <= sr;
                if (warzone ? (!anyIn || inSpawn) : allIn) continue;
                plainsChunks.add(new long[]{cx, cz});
            }
        plainsWar = warzone;
        keptCols = 0;
        keptChunks.clear();
        String key = warzone ? "plains.warzone-progress" : "plains.progress";
        plainsIdx = resume ? Math.min(hcf.getConfig().getInt(key, 0), plainsChunks.size()) : 0;
        plainsChanged = 0;
        int f = floor();
        Random r = new Random();
        EvadeHCF.msg(s, "Turning the wilderness into plains: " + plainsChunks.size() + " chunks" + (plainsIdx > 0 ? ", resuming at " + plainsIdx : "") + ". /hcf plains status");
        hcf.getLogger().info("PLAINS start " + plainsChunks.size() + " chunks, floor y" + f + ", hill threshold " + String.format("%.3f", hillT));
        plainsTask = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 30_000_000L;
            while (plainsIdx < plainsChunks.size() && System.nanoTime() < until) {
                long[] c = plainsChunks.get(plainsIdx++);
                int cx = (int) c[0], cz = (int) c[1];
                w.getChunkAt(cx, cz);
                List<Block> trees = new ArrayList<>();
                for (int lx = 0; lx < 16; lx++)
                    for (int lz = 0; lz < 16; lz++) {
                        int x = cx * 16 + lx, z = cz * 16 + lz;
                        if (Math.abs(x) > b || Math.abs(z) > b) continue;
                        if (warzone) {
                            // the warzone: dead flat, no trees, right up to the road edge and the spawn claim
                            if (Math.abs(x) > wz || Math.abs(z) > wz) continue;
                            if (Math.abs(x) <= HW || Math.abs(z) <= HW) continue; // roads
                            if (protectedWarzone(x, z) || claimedNear(x, z, 1)) continue;
                            if (!nearOldCitadel(x, z) && built(w, x, z, f)) {
                                keptCols++;
                                keptChunks.add(cx + "," + cz);
                                continue;
                            }
                            column(w, x, z, f, r);
                            continue;
                        }
                        if (Math.abs(x) <= wz && Math.abs(z) <= wz) continue;
                        if (Math.abs(x) <= HW + 2 || Math.abs(z) <= HW + 2) continue; // roads
                        if (protectedArea(x, z) || claimedNear(x, z, 1)) continue;
                        if (column(w, x, z, f + hill(x, z), r) && lx >= 3 && lx <= 12 && lz >= 3 && lz <= 12)
                            trees.add(w.getBlockAt(x, f + hill(x, z) + 1, z));
                    }
                for (Block t : trees) w.generateTree(t.getLocation(), TreeType.TREE);
                w.unloadChunkRequest(cx, cz);
                if (plainsIdx % 500 == 0) {
                    hcf.getLogger().info("PLAINS " + plainsStatus());
                    hcf.getConfig().set(key, plainsIdx);
                    hcf.saveConfig();
                }
            }
            if (plainsIdx >= plainsChunks.size()) {
                Bukkit.getScheduler().cancelTask(plainsTask);
                plainsTask = -1;
                hcf.getConfig().set(key, plainsIdx);
                hcf.getConfig().set(warzone ? "plains.warzone-done" : "plains.done", true);
                hcf.saveConfig();
                hcf.getLogger().info("PLAINS done: " + plainsChanged + " blocks changed" + (warzone ? " (warzone); kept " + keptCols + " built columns in chunks " + keptChunks : ""));
                Bukkit.broadcast(EvadeHCF.c(warzone ? "&a&lPlains &7the warzone is flat now. Rebuilding the Citadel..." : "&a&lPlains &7the wilderness is now flat plains."), "evadehcf.admin");
                if (warzone) {
                    // the north road through where the mountain was, then the new Citadel on top of it
                    int cz = hcf.getConfig().getInt("citadel.z", -240);
                    roadRows("north", Math.max(190, -cz - 75), -cz + 75);
                    hcf.community.buildCitadel(null);
                    roadEnds(null);
                }
            }
        }, 1L, 1L).getTaskId();
    }

    // ================================================================ dry wilderness
    private int dryTask = -1, dryIdx, dryWater, dryRocks, dryTrees;
    private List<long[]> dryChunks;

    /**
     * Drains the wilderness: every column whose top is water, ice or lava is filled to the ground around it with
     * dirt and grass, and low pits are evened up. Then a few rocks (mossy cobble and andesite boulders) are dropped on
     * open grass, about one in four chunks. Claims, roads, spawn, the warzone and event sites are left alone.
     */
    void dryStart(CommandSender s, boolean resume) {
        if (dryTask != -1) {
            EvadeHCF.msg(s, dryStatus());
            return;
        }
        World w = hcf.world();
        int b = hcf.borderRadius, wz = hcf.warzoneRadius, f = floor();
        dryChunks = new ArrayList<>();
        for (int cx = Math.floorDiv(-b, 16); cx <= Math.floorDiv(b, 16); cx++)
            for (int cz = Math.floorDiv(-b, 16); cz <= Math.floorDiv(b, 16); cz++) {
                int x0 = cx * 16, z0 = cz * 16;
                if (x0 >= -wz && x0 + 15 <= wz && z0 >= -wz && z0 + 15 <= wz) continue;
                dryChunks.add(new long[]{cx, cz});
            }
        dryIdx = resume ? Math.min(hcf.getConfig().getInt("dry.progress", 0), dryChunks.size()) : 0;
        dryWater = dryRocks = dryTrees = 0;
        Random r = new Random(0xD27L);
        EvadeHCF.msg(s, "Drying the wilderness: " + dryChunks.size() + " chunks. /hcf drywild status");
        hcf.getLogger().info("DRY start " + dryChunks.size() + " chunks at " + dryIdx);
        dryTask = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 25_000_000L;
            while (dryIdx < dryChunks.size() && System.nanoTime() < until) {
                long[] c = dryChunks.get(dryIdx++);
                int cx = (int) c[0], cz = (int) c[1];
                w.getChunkAt(cx, cz);
                int open = 0;
                for (int lx = 0; lx < 16; lx++)
                    for (int lz = 0; lz < 16; lz++) {
                        int x = cx * 16 + lx, z = cz * 16 + lz;
                        if (Math.abs(x) > b || Math.abs(z) > b) continue;
                        if (Math.abs(x) <= wz && Math.abs(z) <= wz) continue;
                        if (Math.abs(x) <= HW + 2 || Math.abs(z) <= HW + 2) continue;
                        if (protectedArea(x, z) || claimedNear(x, z, 1)) continue;
                        int top = w.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE);
                        Material tm = w.getBlockAt(x, top, z).getType();
                        if (tm.name().endsWith("_LOG") || tm.name().endsWith("_LEAVES")) dryTrees++;
                        if (wet(tm) || top < f - 1) {
                            int h = Math.max(f, f + hill(x, z));
                            for (int y = top; y > h; y--) {
                                Block bb = w.getBlockAt(x, y, z);
                                if (!bb.getType().isAir()) bb.setType(Material.AIR, false);
                            }
                            for (int y = h - 1, n = 1; y > h - 40; y--, n++) {
                                Block bb = w.getBlockAt(x, y, z);
                                Material m = bb.getType();
                                if (m.isAir() || wet(m) || !m.isSolid()) bb.setType(n <= 3 ? Material.DIRT : Material.STONE, false);
                                else if (n > 3) break;
                            }
                            w.getBlockAt(x, h, z).setType(Material.GRASS_BLOCK, false);
                            dryWater++;
                        } else if (tm == Material.GRASS_BLOCK && top <= f + 1 && lx >= 3 && lx <= 12 && lz >= 3 && lz <= 12) open++;
                    }
                // a rock now and then, on open flat grass
                if (open > 60 && r.nextInt(4) == 0) {
                    int x = cx * 16 + 4 + r.nextInt(8), z = cz * 16 + 4 + r.nextInt(8);
                    int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    if (w.getBlockAt(x, y, z).getType() == Material.GRASS_BLOCK) {
                        Material[] mix = {Material.MOSSY_COBBLESTONE, Material.COBBLESTONE, Material.ANDESITE, Material.STONE};
                        int rad = 1 + r.nextInt(2);
                        for (int dx = -rad; dx <= rad; dx++)
                            for (int dz = -rad; dz <= rad; dz++)
                                for (int dy = 0; dy <= rad; dy++) {
                                    if (dx * dx + dz * dz + dy * dy * 2 > rad * rad + 1 + r.nextInt(2)) continue;
                                    Block bb = w.getBlockAt(x + dx, y + 1 + dy, z + dz);
                                    if (bb.getType().isAir() || !bb.getType().isSolid()) bb.setType(mix[r.nextInt(mix.length)], false);
                                }
                        dryRocks++;
                    }
                }
                w.unloadChunkRequest(cx, cz);
                if (dryIdx % 500 == 0) {
                    hcf.getLogger().info("DRY " + dryStatus());
                    hcf.getConfig().set("dry.progress", dryIdx);
                    hcf.saveConfig();
                }
            }
            if (dryIdx >= dryChunks.size()) {
                Bukkit.getScheduler().cancelTask(dryTask);
                dryTask = -1;
                hcf.getConfig().set("dry.progress", dryIdx);
                hcf.getConfig().set("dry.done", true);
                hcf.saveConfig();
                hcf.getLogger().info("DRY done: " + dryStatus());
            }
        }, 1L, 1L).getTaskId();
    }

    String dryStatus() {
        if (dryChunks == null) return "Dry: not run since restart.";
        return "Dry: " + dryIdx + "/" + dryChunks.size() + " chunks, " + dryWater + " wet or sunken columns filled, " + dryRocks + " rocks, " + dryTrees + " tree columns seen" + (dryTask == -1 ? " (stopped)" : "");
    }

    void dryStop(CommandSender s) {
        if (dryTask != -1) Bukkit.getScheduler().cancelTask(dryTask);
        dryTask = -1;
        hcf.getConfig().set("dry.progress", dryIdx);
        hcf.saveConfig();
        EvadeHCF.msg(s, dryStatus());
    }

    private static boolean wet(Material m) {
        return m == Material.WATER || m == Material.LAVA || m == Material.ICE || m == Material.PACKED_ICE || m == Material.BLUE_ICE
                || m == Material.KELP || m == Material.KELP_PLANT || m == Material.SEAGRASS || m == Material.TALL_SEAGRASS
                || m == Material.BUBBLE_COLUMN || m == Material.SEA_PICKLE || m.name().endsWith("CORAL") || m.name().endsWith("CORAL_FAN")
                || m.name().endsWith("CORAL_BLOCK") || m == Material.POWDER_SNOW;
    }

    private void set(Block b, Material m) {
        if (b.getType() != m) {
            b.setType(m, false);
            plainsChanged++;
        }
    }

    private static final Material[] FLOWERS = {Material.DANDELION, Material.POPPY, Material.OXEYE_DAISY, Material.CORNFLOWER, Material.AZURE_BLUET};

    /** Reshapes one column; true when it rolled a tree (planted after the whole chunk is done). */
    private boolean column(World w, int x, int z, int h, Random r) {
        int top = w.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE);
        // everything above the new ground goes
        for (int y = Math.max(top, h + 1); y > h; y--) {
            Block b = w.getBlockAt(x, y, z);
            if (!b.getType().isAir()) set(b, Material.AIR);
        }
        set(w.getBlockAt(x, h, z), Material.GRASS_BLOCK);
        // fill below: dirt for 3, then stone, down through any air, water or lava until solid ground
        for (int y = h - 1, n = 1; y > h - 48; y--, n++) {
            Block b = w.getBlockAt(x, y, z);
            Material m = b.getType();
            boolean fill = m.isAir() || wet(m) || !m.isSolid();
            if (n <= 3) set(b, Material.DIRT);
            else if (fill) set(b, Material.STONE);
            else if (n > 8) break; // solid ground reached below the top layers
        }
        if (Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0)
            for (int y = h - 16; y <= h + 24; y += 4) w.setBiome(x, y, z, Biome.PLAINS);
        double d = r.nextDouble();
        Block above = w.getBlockAt(x, h + 1, z);
        if (d < 0.14) set(above, Material.SHORT_GRASS);
        else if (d < 0.155) set(above, FLOWERS[r.nextInt(FLOWERS.length)]);
        return d >= 0.155 && d < 0.1575;
    }
}
