package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Orientable;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.*;

/**
 * PvP cover out in the warzone and the wilderness: ruined walls, boulders, broken pillar rings, fallen logs, ruined
 * corners and barricades, so open-field fights have something to pearl over, break line of sight on and fight round.
 * Placed on natural ground only: never on roads, spawn, event sites, claims (with a gap) or water.
 * Every block it changes is written down first, so /hcf wildcover undo puts the land back exactly as it was.
 */
final class WildCover {
    private final EvadeHCF hcf;
    private final File file;
    private final Random rnd = new Random();
    /** "x y z" -> the block that was there before, in placement order. */
    private final LinkedHashMap<String, String> before = new LinkedHashMap<>();
    private int task = -1, placed, tried, target, pending;
    private final List<int[]> centres = new ArrayList<>();
    private World w;

    WildCover(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "wildcover.yml");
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
        y.set("pieces", hcf.getConfig().getInt("wildcover.pieces", 0));
        try {
            y.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("wildcover save failed: " + ex);
        }
    }

    String status() {
        return task >= 0 ? "building: " + placed + "/" + target + " placed (" + tried + " spots looked at)" : before.isEmpty() ? "none built" : before.size() + " blocks placed, undo with /hcf wildcover undo";
    }

    // ---------------------------------------------------------------- where

    private boolean allowed(int x, int z, int r) {
        int ax = Math.abs(x), az = Math.abs(z);
        int lim = hcf.borderRadius - 24;
        if (ax > lim || az > lim) return false;
        if (ax <= hcf.spawnRadius + 24 && az <= hcf.spawnRadius + 24) return false;
        // roads: the 33-wide band plus room either side
        if (ax <= WorldShaper.HW + 6 + r || az <= WorldShaper.HW + 6 + r) return false;
        for (int[] b : hcf.roadWork.eventBoxes())
            if (x >= b[0] - 10 - r && x <= b[2] + 10 + r && z >= b[1] - 10 - r && z <= b[3] + 10 + r) return false;
        for (Koth.Zone k : hcf.koth.zoneList())
            if (x >= Math.min(k.x1(), k.x2()) - 30 && x <= Math.max(k.x1(), k.x2()) + 30 && z >= Math.min(k.z1(), k.z2()) - 30 && z <= Math.max(k.z1(), k.z2()) + 30) return false;
        for (Team t : hcf.teams.values())
            for (Team.Claim c : t.claims)
                if (x >= c.x1() - 12 - r && x <= c.x2() + 12 + r && z >= c.z1() - 12 - r && z <= c.z2() + 12 + r) return false;
        return true;
    }

    private static boolean ground(Material m) {
        return m == Material.GRASS_BLOCK || m == Material.DIRT || m == Material.COARSE_DIRT || m == Material.PODZOL || m == Material.STONE
                || m == Material.SAND || m == Material.GRAVEL || m == Material.ANDESITE || m == Material.DIORITE || m == Material.GRANITE
                || m == Material.SNOW_BLOCK || m == Material.MOSS_BLOCK || m == Material.ROOTED_DIRT || m == Material.MUD || m == Material.TERRACOTTA
                || m == Material.RED_SAND || m == Material.SANDSTONE || m == Material.DIRT_PATH;
    }

    /** Height of the natural ground at x,z (the block you'd stand on), or Integer.MIN_VALUE if it isn't natural ground. */
    private int groundY(int x, int z) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Material m = w.getBlockAt(x, y, z).getType();
        if (Tag.LOGS.isTagged(m)) return Integer.MIN_VALUE; // a tree trunk: leave the forest alone
        return ground(m) ? y : Integer.MIN_VALUE;
    }

    /** Flat enough (within 2 blocks) and natural over the whole footprint; returns the lowest ground height. */
    private int site(int cx, int cz, int r) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -r; dx <= r; dx += Math.max(1, r / 2))
            for (int dz = -r; dz <= r; dz += Math.max(1, r / 2)) {
                int y = groundY(cx + dx, cz + dz);
                if (y == Integer.MIN_VALUE) return Integer.MIN_VALUE;
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
            }
        return hi - lo > 2 ? Integer.MIN_VALUE : lo;
    }

    // ---------------------------------------------------------------- building

    private void put(int x, int y, int z, Material m) {
        Block b = w.getBlockAt(x, y, z);
        String k = x + " " + y + " " + z;
        before.putIfAbsent(k, b.getBlockData().getAsString());
        b.setType(m, false);
    }

    /** Fills from the ground up to (not including) y so nothing floats on a slope. */
    private void foot(int x, int y, int z, Material m) {
        for (int yy = y - 1; yy > y - 4; yy--) {
            Material t = w.getBlockAt(x, yy, z).getType();
            if (!t.isAir() && t != Material.SHORT_GRASS && t != Material.TALL_GRASS && t != Material.FERN && t != Material.SNOW && !Tag.FLOWERS.isTagged(t)) break;
            put(x, yy, z, m);
        }
    }

    // the spawn's palette: stone, brick and spruce, nothing green
    private static final Material[] RUIN = {Material.STONE_BRICKS, Material.STONE_BRICKS, Material.CRACKED_STONE_BRICKS, Material.CRACKED_STONE_BRICKS,
            Material.COBBLESTONE, Material.ANDESITE, Material.POLISHED_ANDESITE, Material.STONE_BRICKS};
    private static final Material[] ROCK = {Material.STONE, Material.STONE, Material.ANDESITE, Material.COBBLESTONE, Material.COBBLESTONE, Material.STONE};

    private Material pick(Material[] p) {
        return p[rnd.nextInt(p.length)];
    }

    /** Clears grass and flowers in the way so blocks don't sit inside plants. */
    private void clearPlants(int x, int y, int z) {
        Material t = w.getBlockAt(x, y, z).getType();
        if (t == Material.SHORT_GRASS || t == Material.TALL_GRASS || t == Material.FERN || t == Material.LARGE_FERN || t == Material.SNOW || Tag.FLOWERS.isTagged(t))
            put(x, y, z, Material.AIR);
    }

    private void wall(int cx, int y, int cz) {
        boolean ns = rnd.nextBoolean();
        int len = 5 + rnd.nextInt(5);
        for (int i = -len / 2; i <= len / 2; i++) {
            int x = ns ? cx : cx + i, z = ns ? cz + i : cz;
            int gy = groundY(x, z);
            if (gy == Integer.MIN_VALUE) continue;
            int h = 2 + rnd.nextInt(3);
            if (rnd.nextInt(7) == 0) h = 1; // a gap to jump through
            clearPlants(x, gy + 1, z);
            for (int k = 1; k <= h; k++) put(x, gy + k, z, pick(RUIN));
            if (rnd.nextInt(3) == 0) put(x, gy + h + 1, z, rnd.nextBoolean() ? Material.STONE_BRICK_SLAB : Material.COBBLESTONE_SLAB);
        }
    }

    private void boulder(int cx, int y, int cz) {
        double r = 1.6 + rnd.nextDouble() * 1.2;
        int R = (int) Math.ceil(r);
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++)
                for (int dy = 0; dy <= R; dy++) {
                    double d = Math.sqrt(dx * dx + dz * dz + dy * dy * 1.6) + rnd.nextDouble() * 0.5;
                    if (d > r) continue;
                    int gy = groundY(cx + dx, cz + dz);
                    if (gy == Integer.MIN_VALUE) continue;
                    clearPlants(cx + dx, gy + 1, cz + dz);
                    put(cx + dx, gy + 1 + dy, cz + dz, pick(ROCK));
                }
    }

    private void pillars(int cx, int y, int cz) {
        int n = 4 + rnd.nextInt(3);
        double r = 3.5 + rnd.nextDouble() * 1.5, a0 = rnd.nextDouble() * Math.PI;
        for (int i = 0; i < n; i++) {
            double a = a0 + i * 2 * Math.PI / n;
            int x = cx + (int) Math.round(Math.cos(a) * r), z = cz + (int) Math.round(Math.sin(a) * r);
            int gy = groundY(x, z);
            if (gy == Integer.MIN_VALUE) continue;
            int h = 2 + rnd.nextInt(4);
            clearPlants(x, gy + 1, z);
            for (int k = 1; k <= h; k++) put(x, gy + k, z, k == h && h >= 4 ? Material.CHISELED_STONE_BRICKS : pick(RUIN));
            if (rnd.nextInt(3) == 0) { // a fallen drum beside it
                int fx = x + (rnd.nextBoolean() ? 1 : -1), fz = z;
                int fy = groundY(fx, fz);
                if (fy != Integer.MIN_VALUE) {
                    clearPlants(fx, fy + 1, fz);
                    put(fx, fy + 1, fz, Material.CRACKED_STONE_BRICKS);
                }
            }
        }
    }

    private void log(int cx, int y, int cz) {
        Material m = Material.SPRUCE_LOG;
        boolean ns = rnd.nextBoolean();
        int len = 4 + rnd.nextInt(4);
        for (int i = 0; i < len; i++) {
            int x = ns ? cx : cx + i - len / 2, z = ns ? cz + i - len / 2 : cz;
            int gy = groundY(x, z);
            if (gy == Integer.MIN_VALUE) continue;
            clearPlants(x, gy + 1, z);
            put(x, gy + 1, z, m);
            if (w.getBlockAt(x, gy + 1, z).getBlockData() instanceof Orientable o) {
                o.setAxis(ns ? Axis.Z : Axis.X);
                w.getBlockAt(x, gy + 1, z).setBlockData(o, false);
            }
        }
        // a stump at one end
        int sx = ns ? cx : cx - len / 2 - 1, sz = ns ? cz - len / 2 - 1 : cz;
        int sy = groundY(sx, sz);
        if (sy != Integer.MIN_VALUE) {
            clearPlants(sx, sy + 1, sz);
            put(sx, sy + 1, sz, m);
        }
    }

    private void corner(int cx, int y, int cz) {
        int L = 5 + rnd.nextInt(2), sx = rnd.nextBoolean() ? 1 : -1, sz = rnd.nextBoolean() ? 1 : -1;
        for (int i = 0; i < L; i++)
            for (int[] p : new int[][]{{cx + i * sx, cz}, {cx, cz + i * sz}}) {
                int gy = groundY(p[0], p[1]);
                if (gy == Integer.MIN_VALUE) continue;
                int h = Math.max(1, 4 - i / 2 - rnd.nextInt(2)); // tallest at the corner, crumbling away
                clearPlants(p[0], gy + 1, p[1]);
                for (int k = 1; k <= h; k++) put(p[0], gy + k, p[1], i == 0 ? Material.POLISHED_ANDESITE : pick(RUIN));
                if (i == 2 && h >= 2) put(p[0], gy + 2, p[1], Material.AIR); // a window
            }
        // rubble inside
        for (int i = 0; i < 4; i++) {
            int x = cx + sx * (1 + rnd.nextInt(L - 1)), z = cz + sz * (1 + rnd.nextInt(L - 1));
            int gy = groundY(x, z);
            if (gy == Integer.MIN_VALUE) continue;
            clearPlants(x, gy + 1, z);
            put(x, gy + 1, z, rnd.nextBoolean() ? Material.COBBLESTONE_SLAB : Material.STONE_BRICK_STAIRS);
        }
    }

    private void barricade(int cx, int y, int cz) {
        Material[] stuff = {Material.SPRUCE_PLANKS, Material.SPRUCE_PLANKS, Material.STRIPPED_SPRUCE_LOG, Material.COBBLESTONE, Material.STONE_BRICKS};
        boolean ns = rnd.nextBoolean();
        for (int i = -2; i <= 2; i++) {
            int x = ns ? cx : cx + i, z = ns ? cz + i : cz;
            int gy = groundY(x, z);
            if (gy == Integer.MIN_VALUE) continue;
            clearPlants(x, gy + 1, z);
            put(x, gy + 1, z, pick(stuff));
            if (rnd.nextInt(2) == 0) put(x, gy + 2, z, Material.SPRUCE_SLAB);
        }
        // a cart of sorts behind it
        int bx = ns ? cx + 2 : cx, bz = ns ? cz : cz + 2;
        int gy = groundY(bx, bz);
        if (gy != Integer.MIN_VALUE) {
            clearPlants(bx, gy + 1, bz);
            put(bx, gy + 1, bz, Material.SPRUCE_FENCE);
            put(bx, gy + 2, bz, Material.SPRUCE_SLAB);
        }
    }

    /** Pieces at least 24 blocks apart, so they spread over the map. */
    private boolean tooClose(int x, int z) {
        for (int[] c : centres) if (Math.abs(c[0] - x) < 24 && Math.abs(c[1] - z) < 24 && Math.hypot(c[0] - x, c[1] - z) < 24) return true;
        return false;
    }

    // ---------------------------------------------------------------- jobs

    void build(CommandSender s, int count) {
        if (task >= 0) {
            EvadeHCF.bad(s, "Already building: " + status());
            return;
        }
        w = hcf.world();
        if (w == null) return;
        target = count;
        placed = 0;
        tried = 0;
        EvadeHCF.msg(s, "Placing " + count + " pieces of cover in the warzone and wilderness, a few a tick...");
        task = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            for (int n = 0; n < 3 && placed < target; n++) {
                if (++tried > target * 40) break;
                // denser in the warzone ring, thinner further out
                int lim = hcf.borderRadius - 24;
                boolean war = rnd.nextInt(100) < 45;
                int inner = hcf.spawnRadius + 30, outer = war ? Math.min(hcf.warzoneRadius, lim) : lim;
                if (!war) inner = hcf.warzoneRadius + 10;
                int x = (rnd.nextBoolean() ? 1 : -1) * (rnd.nextInt(Math.max(1, outer)));
                int z = (rnd.nextBoolean() ? 1 : -1) * (rnd.nextInt(Math.max(1, outer)));
                if (Math.max(Math.abs(x), Math.abs(z)) < inner) continue;
                int r = 5;
                if (pending >= 4 || !allowed(x, z, r) || tooClose(x, z)) continue;
                // only ground that already exists, loaded off the main thread
                boolean gen = true;
                for (int cx = (x - 7) >> 4; cx <= (x + 7) >> 4; cx++)
                    for (int cz = (z - 7) >> 4; cz <= (z + 7) >> 4; cz++) if (!w.isChunkGenerated(cx, cz)) gen = false;
                if (!gen) continue;
                pending++;
                final int fx = x, fz = z;
                List<java.util.concurrent.CompletableFuture<Chunk>> loads = new ArrayList<>();
                for (int cx = (x - 7) >> 4; cx <= (x + 7) >> 4; cx++)
                    for (int cz = (z - 7) >> 4; cz <= (z + 7) >> 4; cz++) loads.add(w.getChunkAtAsync(cx, cz));
                java.util.concurrent.CompletableFuture.allOf(loads.toArray(new java.util.concurrent.CompletableFuture[0])).thenRun(() ->
                        Bukkit.getScheduler().runTask(hcf, () -> {
                            pending--;
                            if (placed >= target || tooClose(fx, fz)) return;
                            int y = site(fx, fz, r);
                            if (y == Integer.MIN_VALUE) return;
                            switch (rnd.nextInt(10)) {
                                case 0, 1, 2 -> wall(fx, y, fz);
                                case 3, 4 -> boulder(fx, y, fz);
                                case 5, 6 -> pillars(fx, y, fz);
                                case 7 -> log(fx, y, fz);
                                case 8 -> corner(fx, y, fz);
                                default -> barricade(fx, y, fz);
                            }
                            centres.add(new int[]{fx, fz});
                            placed++;
                        }));
            }
            if ((placed >= target || tried > target * 40) && pending == 0) {
                Bukkit.getScheduler().cancelTask(task);
                task = -1;
                hcf.getConfig().set("wildcover.pieces", hcf.getConfig().getInt("wildcover.pieces", 0) + placed);
                hcf.saveConfig();
                save();
                String m = "Wild cover done: " + placed + " pieces placed (" + before.size() + " blocks recorded for undo).";
                hcf.getLogger().info(m);
                EvadeHCF.msg(s, m);
            }
        }, 1L, 2L).getTaskId();
    }

    void undo(CommandSender s) {
        if (task >= 0) {
            EvadeHCF.bad(s, "Stop the build first: /hcf wildcover stop");
            return;
        }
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
        hcf.getConfig().set("wildcover.pieces", 0);
        hcf.saveConfig();
        save();
        EvadeHCF.msg(s, "Wild cover removed: " + n + " blocks put back.");
        hcf.getLogger().info("Wild cover removed: " + n + " blocks put back.");
    }

    void stop(CommandSender s) {
        if (task >= 0) {
            Bukkit.getScheduler().cancelTask(task);
            task = -1;
            save();
        }
        EvadeHCF.msg(s, "Wild cover: " + status());
    }

    void command(CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "build" -> build(s, a.length > 2 ? Integer.parseInt(a[2]) : 240);
            case "undo" -> undo(s);
            case "stop" -> stop(s);
            default -> EvadeHCF.msg(s, "Wild cover: " + status() + " &8(/hcf wildcover build [n] | stop | undo)");
        }
    }
}
