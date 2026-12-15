package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;

import java.util.*;
import java.util.function.IntBinaryOperator;

/** Road finishing: bedrock off the surface, lamp posts, clean event floors, and a look at where the roads meet spawn. */
final class RoadWork {
    private final EvadeHCF hcf;

    RoadWork(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    /** Road r (0 north, 1 east, 2 south, 3 west): lateral offset o and distance d from the centre to world x,z. */
    static int[] at(int r, int o, int d) {
        return switch (r) {
            case 0 -> new int[]{o, -d};
            case 1 -> new int[]{d, o};
            case 2 -> new int[]{-o - 1, d};
            default -> new int[]{-d, -o - 1};
        };
    }

    private int top(World w, int x, int z) {
        return w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
    }

    private static char code(Material m) {
        String n = m.name();
        return n.equals("GRASS_BLOCK") ? 'g' : n.equals("BEDROCK") ? 'B' : n.endsWith("_STAIRS") ? 'S' : n.endsWith("_SLAB") ? '_' : n.endsWith("_WALL") ? 'W'
                : n.contains("STONE_BRICK") ? 'b' : n.contains("ANDESITE") ? 'a' : n.contains("COBBLE") ? 'c' : n.equals("CLAY") ? 'y' : n.contains("GRAVEL") ? 'v'
                : n.contains("DIRT") ? 'd' : n.endsWith("_LOG") || n.contains("PLANKS") ? 'w' : n.contains("STONE") ? 's' : 'x';
    }

    /** Logs height and block along each road from d 50 to 112 at a few offsets, to see how the roads climb into spawn. */
    void profile(CommandSender s) {
        World w = hcf.world();
        int f = hcf.shaper.floor();
        String[] names = {"N", "E", "S", "W"};
        for (int r = 0; r < 4; r++)
            for (int o : new int[]{-16, -12, -8, -5, 0, 4, 7, 11, 15}) {
                StringBuilder h = new StringBuilder(), m = new StringBuilder();
                for (int d = 50; d <= 112; d++) {
                    int[] c = at(r, o, d);
                    int y = top(w, c[0], c[1]);
                    int dh = y - f;
                    h.append(dh < 0 ? '-' : Character.forDigit(Math.min(35, dh), 36));
                    m.append(code(w.getBlockAt(c[0], y, c[1]).getType()));
                }
                hcf.getLogger().info("PROFILE " + names[r] + " o" + o + " d50.. " + h + " " + m);
            }
        EvadeHCF.msg(s, "Road profiles written to the console.");
    }

    private static final Set<Material> ROUGH = EnumSet.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.DIRT_PATH, Material.GRAVEL,
            Material.ANDESITE, Material.POLISHED_ANDESITE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE, Material.STONE, Material.BEDROCK,
            Material.CRACKED_STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.TUFF, Material.CLAY);

    /**
     * Where each road meets the spawn plaza: the strip between the road's two brick lines (offsets -10..9), from the last
     * road tile into the plaza ring (d = spawn radius - 5 .. spawn radius - 1), is laid as one clean stone-brick apron at
     * floor level. Holes are filled, rough patches and stray blocks replaced, plants on it removed. Raised plaza steps are kept.
     */
    void roadJoin(CommandSender s) {
        World w = hcf.world();
        int f = hcf.shaper.floor(), n = 0, R = hcf.spawnRadius;
        for (int r = 0; r < 4; r++)
            for (int d = R - 5; d <= R - 1; d++)
                for (int o = -10; o <= 9; o++) {
                    int[] c = at(r, o, d);
                    w.getChunkAt(c[0] >> 4, c[1] >> 4);
                    int y = top(w, c[0], c[1]);
                    if (y > f) {
                        Block up = w.getBlockAt(c[0], f + 1, c[1]);
                        if (PLANT.contains(up.getType())) up.setType(Material.AIR, false);
                        else continue; // a step of the plaza
                    }
                    for (int yy = Math.max(y, f - 4); yy < f; yy++) w.getBlockAt(c[0], yy, c[1]).setType(Material.STONE_BRICKS, false);
                    Block b = w.getBlockAt(c[0], f, c[1]);
                    if (b.getType() != Material.STONE_BRICKS && (ROUGH.contains(b.getType()) || b.getType().isAir())) {
                        b.setType(Material.STONE_BRICKS, false);
                        n++;
                    }
                    Block above = b.getRelative(0, 1, 0);
                    if (PLANT.contains(above.getType())) above.setType(Material.AIR, false);
                }
        hcf.getLogger().info("ROADJOIN " + n + " blocks laid at the four spawn entrances");
        EvadeHCF.msg(s, "Road joins tidied: " + n + " blocks.");
    }

    // ================================================================ a chunk-at-a-time job over the map

    private int task = -1;

    private void job(CommandSender s, String name, List<long[]> chunks, java.util.function.BiConsumer<World, long[]> each, Runnable done) {
        if (task != -1) {
            EvadeHCF.bad(s, "Another road job is still running.");
            return;
        }
        World w = hcf.world();
        int[] i = {0};
        hcf.getLogger().info(name + " start " + chunks.size() + " chunks");
        task = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 25_000_000L;
            while (i[0] < chunks.size() && System.nanoTime() < until) {
                long[] c = chunks.get(i[0]++);
                w.getChunkAt((int) c[0], (int) c[1]);
                each.accept(w, c);
                w.unloadChunkRequest((int) c[0], (int) c[1]);
            }
            if (i[0] >= chunks.size()) {
                Bukkit.getScheduler().cancelTask(task);
                task = -1;
                done.run();
            }
        }, 1L, 1L).getTaskId();
        EvadeHCF.msg(s, name + " running over " + chunks.size() + " chunks.");
    }

    private List<long[]> allChunks() {
        int b = hcf.borderRadius;
        List<long[]> l = new ArrayList<>();
        for (int cx = Math.floorDiv(-b, 16); cx <= Math.floorDiv(b, 16); cx++)
            for (int cz = Math.floorDiv(-b, 16); cz <= Math.floorDiv(b, 16); cz++) l.add(new long[]{cx, cz});
        return l;
    }

    // ================================================================ bedrock

    /** Every bedrock block showing on the surface becomes what's around it (grass in grass, brick in brick). */
    void noBedrock(CommandSender s) {
        int f = hcf.shaper.floor();
        int[] n = {0};
        job(s, "NOBEDROCK", allChunks(), (w, c) -> {
            for (int lx = 0; lx < 16; lx++)
                for (int lz = 0; lz < 16; lz++) {
                    int x = (int) c[0] * 16 + lx, z = (int) c[1] * 16 + lz;
                    for (int y = f - 2; y <= f + 40; y++) {
                        Block b = w.getBlockAt(x, y, z);
                        if (b.getType() != Material.BEDROCK) continue;
                        Block up = b.getRelative(0, 1, 0);
                        if (up.getType().isOccluding() && up.getType() != Material.BEDROCK) continue; // buried, nobody sees it
                        b.setType(like(b), false);
                        n[0]++;
                    }
                }
        }, () -> {
            hcf.getLogger().info("NOBEDROCK done: " + n[0] + " bedrock blocks replaced");
            Bukkit.broadcast(EvadeHCF.c("&7Bedrock cleanup done: &f" + n[0] + " &7blocks."), "evadehcf.admin");
        });
    }

    /** The most common solid block beside b on its level (grass, dirt under it becomes grass on top). */
    private static Material like(Block b) {
        Map<Material, Integer> cnt = new HashMap<>();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                Material m = b.getRelative(dx, 0, dz).getType();
                if (m == Material.BEDROCK || !m.isSolid() || !m.isOccluding()) continue;
                cnt.merge(m, 1, Integer::sum);
            }
        Material best = cnt.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Material.GRASS_BLOCK);
        if (best == Material.DIRT && !b.getRelative(0, 1, 0).getType().isOccluding()) best = Material.GRASS_BLOCK;
        return best;
    }

    // ================================================================ lamp posts

    /** A lantern post on both road edges every 24 blocks, from the spawn edge to the border. Not near event sites. */
    void lamps(CommandSender s) {
        World w = hcf.world();
        int f = hcf.shaper.floor(), n = 0;
        for (int r = 0; r < 4; r++)
            for (int d = hcf.spawnRadius + 12; d <= hcf.borderRadius - 4; d += 24)
                for (int o : new int[]{-16, 15}) {
                    int[] c = at(r, o, d);
                    if (nearEvent(c[0], c[1], 40)) continue;
                    w.getChunkAt(c[0] >> 4, c[1] >> 4);
                    Block base = w.getBlockAt(c[0], f, c[1]);
                    if (!w.getBlockAt(c[0], f + 1, c[1]).getType().isAir() && w.getBlockAt(c[0], f + 1, c[1]).getType() != Material.SHORT_GRASS) continue;
                    base.setType(Material.STONE_BRICKS, false);
                    w.getBlockAt(c[0], f + 1, c[1]).setType(Material.STONE_BRICK_WALL, false);
                    w.getBlockAt(c[0], f + 2, c[1]).setType(Material.STONE_BRICK_WALL, false);
                    w.getBlockAt(c[0], f + 3, c[1]).setBlockData(Bukkit.createBlockData("minecraft:lantern[hanging=false]"), false);
                    n++;
                }
        hcf.getLogger().info("ROADLAMPS placed " + n);
        EvadeHCF.msg(s, "Placed " + n + " road lamps.");
    }

    private boolean nearEvent(int x, int z, int m) {
        for (Koth.Zone k : hcf.koth.zoneList()) if (near(k, x, z, m)) return true;
        if (hcf.community.citadel != null && near(hcf.community.citadel, x, z, m + 30)) return true;
        if (hcf.eventsPlus.summit != null && near(hcf.eventsPlus.summit, x, z, m)) return true;
        int cqx = hcf.getConfig().getInt("conquest.x", 0), cqz = hcf.getConfig().getInt("conquest.z", 232);
        if (Math.abs(x - cqx) <= 30 + m && Math.abs(z - cqz) <= 30 + m) return true;
        return false;
    }

    private static boolean near(Koth.Zone k, int x, int z, int m) {
        return x >= Math.min(k.x1(), k.x2()) - m && x <= Math.max(k.x1(), k.x2()) + m
                && z >= Math.min(k.z1(), k.z2()) - m && z <= Math.max(k.z1(), k.z2()) + m;
    }

    // ================================================================ event floors

    private static final Set<Material> GREEN = EnumSet.of(Material.GRASS_BLOCK, Material.MOSS_BLOCK, Material.DIRT, Material.COARSE_DIRT,
            Material.PODZOL, Material.DIRT_PATH, Material.ROOTED_DIRT, Material.MUD, Material.MOSSY_COBBLESTONE);
    private static final Set<Material> PLANT = EnumSet.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.LARGE_FERN,
            Material.MOSS_CARPET, Material.DANDELION, Material.POPPY, Material.OXEYE_DAISY, Material.CORNFLOWER, Material.AZURE_BLUET, Material.DEAD_BUSH);

    /**
     * Takes grass, moss and dirt out of the event floors: inside the Citadel and Conquest walls and on the KOTH, Stairway and
     * Core pads. A green block is swapped for the floor block most common beside it; plants on the floor go. Natural ground
     * with no built floor beside it is left alone.
     */
    /** Boxes (x1 z1 x2 z2) round every event site, wide enough to take in the whole arena. */
    List<int[]> eventBoxes() {
        List<int[]> boxes = new ArrayList<>();
        Koth.Zone cit = hcf.community.citadel;
        if (cit != null) {
            int cx = (cit.x1() + cit.x2()) / 2, cz = (cit.z1() + cit.z2()) / 2, h = Community.CIT_W + 6;
            boxes.add(new int[]{cx - h, cz - h, cx + h, cz + h});
        }
        int cqx = hcf.getConfig().getInt("conquest.x", 0), cqz = hcf.getConfig().getInt("conquest.z", 232);
        boxes.add(new int[]{cqx - 40, cqz - 40, cqx + 40, cqz + 40});
        for (Koth.Zone k : hcf.koth.zoneList()) boxes.add(grow(k, 28));
        for (Koth.Zone k : hcf.conquest.points()) boxes.add(grow(k, 12));
        if (hcf.eventsPlus.summit != null) boxes.add(grow(hcf.eventsPlus.summit, 35));
        List<Integer> core = hcf.getConfig().getIntegerList("dtc.site");
        if (core.size() == 3) boxes.add(new int[]{core.get(0) - 36, core.get(2) - 36, core.get(0) + 36, core.get(2) + 36});
        // the floating event islands (their tops must stay grass-free too)
        if (hcf.islands != null)
            for (EventIslands.Isle is : hcf.islands.isles) boxes.add(new int[]{is.x - EventIslands.R - 3, is.z - EventIslands.R - 3, is.x + EventIslands.R + 3, is.z + EventIslands.R + 3, is.y - 3}); // only the island, not the ground far below it
        return boxes;
    }

    private static int[] grow(Koth.Zone k, int m) {
        return new int[]{Math.min(k.x1(), k.x2()) - m, Math.min(k.z1(), k.z2()) - m, Math.max(k.x1(), k.x2()) + m, Math.max(k.z1(), k.z2()) + m};
    }

    /** The plain block a mossy one becomes, or null if it isn't mossy. */
    static Material unmossed(Material m) {
        String n = m.name();
        if (!n.startsWith("MOSSY_")) return null;
        Material p = Material.matchMaterial(n.substring(6));
        return p != null ? p : null;
    }

    /**
     * Takes every grass, moss and dirt block out of the event floors (Core, KOTH keeps, Citadel, Conquest, Stairway): a
     * green block with at least four built floor blocks round it (so a checkerboard cell, never the open meadow outside
     * the walls) becomes the floor block most common beside it, repeated until nothing changes. Mossy bricks and cobble
     * become plain, moss carpet and plants on built floors go.
     */
    void eventGrass(CommandSender s) {
        int[] r = cleanGreen(eventBoxes(), true);
        hcf.getLogger().info("EVENTGRASS " + r[0] + " green floor blocks, " + r[1] + " mossy blocks, " + r[2] + " plants");
        EvadeHCF.msg(s, "Event floors cleaned: " + r[0] + " grass, " + r[1] + " mossy, " + r[2] + " plants.");
    }

    /** Counts what eventGrass would still change, per site. */
    void greenScan(CommandSender s) {
        List<int[]> boxes = eventBoxes();
        int total = 0;
        for (int[] bx : boxes) {
            int[] r = cleanGreen(List.of(bx), false);
            total += r[0] + r[1];
            hcf.getLogger().info("GREENSCAN box " + bx[0] + "," + bx[1] + " .. " + bx[2] + "," + bx[3] + ": " + r[0] + " green floor, " + r[1] + " mossy");
        }
        hcf.getLogger().info("GREENSCAN total " + total);
        EvadeHCF.msg(s, "Green blocks left on event floors: " + total);
    }

    private int[] cleanGreen(List<int[]> boxes, boolean apply) {
        World w = hcf.world();
        int f = hcf.shaper.floor();
        int changed = 0, mossy = 0, plants = 0;
        for (int pass = 0; pass < (apply ? 12 : 1); pass++) {
            int before = changed + mossy;
            for (int[] bx : boxes)
                for (int x = bx[0]; x <= bx[2]; x++)
                    for (int z = bx[1]; z <= bx[3]; z++) {
                        w.getChunkAt(x >> 4, z >> 4);
                        int ty = top(w, x, z) + 1;
                        for (int y = bx.length > 4 ? bx[4] : f - 1; y <= ty; y++) {
                            Block b = w.getBlockAt(x, y, z);
                            Material m = b.getType();
                            if (m.isAir()) continue;
                            Material plain = unmossed(m);
                            if (plain != null) {
                                if (apply) b.setBlockData(Bukkit.createBlockData(b.getBlockData().getAsString().replace("mossy_", "")), false);
                                mossy++;
                                continue;
                            }
                            if (PLANT.contains(m)) {
                                if (!GREEN.contains(b.getRelative(0, -1, 0).getType())) {
                                    if (apply) b.setType(Material.AIR, false);
                                    plants++;
                                }
                                continue;
                            }
                            if (!GREEN.contains(m) || b.getRelative(0, 1, 0).getType().isOccluding()) continue;
                            Material fl = floorBeside(b, 4);
                            if (fl == null) continue;
                            if (apply) {
                                b.setType(fl, false);
                                Block up = b.getRelative(0, 1, 0);
                                if (PLANT.contains(up.getType())) up.setType(Material.AIR, false);
                            }
                            changed++;
                        }
                    }
            if (changed + mossy == before) break;
        }
        return new int[]{changed, mossy, plants};
    }

    /**
     * The spawn floor round the class hall: wood planks and logs laid into the stone floor, and mossy bricks, become plain
     * stone brick. Only open-sky floor at the hall's own level, so house floors and porches under a roof are left alone.
     */
    void hallFloor(CommandSender s, int radius) {
        org.bukkit.Location c = hcf.districts.center("classes");
        floorFix(s, c.getBlockX(), c.getBlockZ(), c.getBlockY() - 1, radius, Set.of());
    }

    /** Logs how many of each top block there are in a box. */
    void topHist(CommandSender s, int x1, int z1, int x2, int z2) {
        World w = hcf.world();
        Map<String, Integer> cnt = new TreeMap<>();
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                w.getChunkAt(x >> 4, z >> 4);
                int y = top(w, x, z);
                cnt.merge(w.getBlockAt(x, y, z).getType().name() + "@" + y, 1, Integer::sum);
            }
        StringBuilder sb = new StringBuilder("TOPHIST");
        cnt.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(30).forEach(e -> sb.append(" ").append(e.getKey()).append("=").append(e.getValue()));
        hcf.getLogger().info(sb.toString());
    }

    /** Paves wood (and any extra materials given) laid into an open-sky stone floor round x,z at level fy (+-2). */
    void floorFix(CommandSender s, int cx, int cz, int fy, int radius, Set<Material> extra) {
        World w = hcf.world();
        int n = 0;
        for (int pass = 0; pass < 10; pass++) {
            int before = n;
            for (int x = cx - radius; x <= cx + radius; x++)
                for (int z = cz - radius; z <= cz + radius; z++)
                    for (int y = fy - 2; y <= fy + 2; y++) {
                        Block b = w.getBlockAt(x, y, z);
                        Material m = b.getType();
                        if (w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) != y) continue; // under a roof, or not the top
                        Material plain = unmossed(m);
                        if (plain != null && plain.isOccluding()) {
                            b.setType(plain, false);
                            n++;
                            continue;
                        }
                        boolean wood = Tag.PLANKS.isTagged(m) || Tag.LOGS.isTagged(m) || GREEN.contains(m) || extra.contains(m);
                        if (!wood) continue;
                        Map<Material, Integer> cnt = new HashMap<>();
                        for (int dx = -1; dx <= 1; dx++)
                            for (int dz = -1; dz <= 1; dz++) {
                                if (dx == 0 && dz == 0) continue;
                                Material nm = b.getRelative(dx, 0, dz).getType();
                                if (!nm.name().contains("STONE") && !nm.name().contains("ANDESITE")) continue;
                                if (!nm.isOccluding() || b.getRelative(dx, 1, dz).getType().isOccluding()) continue;
                                cnt.merge(unmossed(nm) != null ? unmossed(nm) : nm, 1, Integer::sum);
                            }
                        if (cnt.values().stream().mapToInt(Integer::intValue).sum() < 3) continue;
                        b.setType(cnt.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey(), false);
                        n++;
                    }
            if (n == before) break;
        }
        hcf.getLogger().info("HALLFLOOR " + n + " blocks round " + cx + "," + fy + "," + cz + " r" + radius);
        EvadeHCF.msg(s, "Class hall floor paved: " + n + " blocks.");
    }

    /** The built floor block most common in the 8 around b, or null if fewer than min of them are built floor. */
    private static Material floorBeside(Block b, int min) {
        Map<Material, Integer> cnt = new HashMap<>();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                Material m = b.getRelative(dx, 0, dz).getType();
                if (GREEN.contains(m) || !m.isOccluding() || m == Material.BEDROCK || m.name().endsWith("_ORE")) continue;
                if (b.getRelative(dx, 1, dz).getType().isOccluding()) continue; // a wall, not floor
                Material p = unmossed(m);
                cnt.merge(p != null ? p : m, 1, Integer::sum);
            }
        int total = cnt.values().stream().mapToInt(Integer::intValue).sum();
        if (total < min) return null;
        return cnt.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    // ================================================================ road joins, take two

    /**
     * Each road widens into the spawn steps as one paved funnel: from the plaza ramp's full width at its foot, narrowing
     * evenly over 14 blocks to the road's paved centre, with a polished andesite edge. vKahls' centre pattern is kept; the
     * old square apron and grass gaps beside the ramp go.
     */
    void roadJoin2(CommandSender s) {
        World w = hcf.world();
        int f = hcf.shaper.floor(), R = hcf.spawnRadius, n = 0;
        StringBuilder log = new StringBuilder();
        for (int r = 0; r < 4; r++) {
            // the ramp foot: the outermost raised row on the centre line
            int dr = -1;
            for (int d = R + 2; d >= R - 12 && dr < 0; d--) {
                int[] c = at(r, 0, d);
                w.getChunkAt(c[0] >> 4, c[1] >> 4);
                if (top(w, c[0], c[1]) > f) dr = d;
            }
            if (dr < 0) {
                log.append(" road").append(r).append(":no ramp");
                continue;
            }
            int a = 0, b = 0;
            while (a > -22 && top(w, at(r, a - 1, dr)[0], at(r, a - 1, dr)[1]) > f) a--;
            while (b < 22 && top(w, at(r, b + 1, dr)[0], at(r, b + 1, dr)[1]) > f) b++;
            // the same width either side of the road's middle line (-0.5), at least the road's full width, at most 28 wide
            int sa = Math.min(a, -(b + 1)), sb = Math.max(b, -(a + 1));
            a = Math.max(-14, Math.min(sa, -11));
            b = Math.min(13, Math.max(sb, 10));
            log.append(" road").append(r).append(": ramp d").append(dr).append(" o").append(a).append("..").append(b);
            int len = 14;
            for (int d = dr + 1; d <= dr + len + 1; d++) {
                double t = Math.min(1, (d - dr - 1) / (double) len);
                int L = (int) Math.round(a + (-5 - a) * t), H = (int) Math.round(b + (4 - b) * t);
                for (int o = -16; o <= 15; o++) {
                    int[] c = at(r, o, d);
                    int y = top(w, c[0], c[1]);
                    if (y > f + 1) continue; // a lamp post or something standing there
                    Block blk = w.getBlockAt(c[0], f, c[1]);
                    Block up = blk.getRelative(0, 1, 0);
                    boolean inside = o >= L && o <= H;
                    boolean centre = o >= -4 && o <= 3 && d > R;
                    if (inside) {
                        if (PLANT.contains(up.getType())) up.setType(Material.AIR, false);
                        if (centre && !GREEN.contains(blk.getType()) && blk.getType() != Material.STONE_BRICKS) continue; // vKahls' pattern
                        Material want = o == L || o == H ? Material.POLISHED_ANDESITE : centre ? blk.getType() : Material.STONE_BRICKS;
                        if (GREEN.contains(want)) want = Material.STONE_BRICKS;
                        if (blk.getType() != want) {
                            blk.setType(want, false);
                            n++;
                        }
                    } else if (y == f && (d <= R + 1 || (o != -10 && o != 9)) && (blk.getType() == Material.STONE_BRICKS || blk.getType() == Material.POLISHED_ANDESITE)) {
                        blk.setType(Material.GRASS_BLOCK, false); // the old square apron outside the funnel
                        n++;
                    }
                }
            }
            // grass gaps right up against the ramp foot
            for (int d = dr - 5; d <= dr; d++)
                for (int o = a; o <= b; o++) {
                    int[] c = at(r, o, d);
                    if (top(w, c[0], c[1]) != f) continue;
                    Block blk = w.getBlockAt(c[0], f, c[1]);
                    if (GREEN.contains(blk.getType())) {
                        blk.setType(Material.STONE_BRICKS, false);
                        n++;
                    }
                }
        }
        hcf.getLogger().info("ROADJOIN2 " + n + " blocks." + log);
        EvadeHCF.msg(s, "Road joins rebuilt: " + n + " blocks." + log);
    }
}