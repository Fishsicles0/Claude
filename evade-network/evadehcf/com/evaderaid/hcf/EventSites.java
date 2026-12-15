package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;

import java.util.*;

/**
 * The warzone event layout:
 *   - two KOTH keeps in opposite corners (north-east and south-west),
 *   - the Core Sanctum (Destroy the Core) north-west and the Stairway to Heaven south-east, the other two corners,
 *   - the Citadel on the north road and the Conquest Grounds across from it on the south road,
 *   - nothing on the east and west roads (John's layout). Everything is built in the spawn's stone (see Palette).
 */
final class EventSites {
    private final EvadeHCF hcf;

    static final String[][] KEEPS = {{"Ember", "1", "-1"}, {"Obsidian", "-1", "1"}};
    static final String[] OLD_PADS = {"Ember", "Ash", "Obsidian", "Crimson"};
    static final int KEEP_W = 14, KEEP_H = 9, CQ_W = 24, CQ_H = 11, SANCTUM_R = 14;
    /** Sizes are picked so the keeps and the Sanctum fill the 33-wide road exactly; the Conquest Grounds spans it. */
    static final int SANCTUM_Z = 150;
    static final String[][] CQ_POINTS = {{"Ember", "1", "-1", "RED_CONCRETE"}, {"Ash", "1", "1", "LIGHT_GRAY_CONCRETE"},
            {"Obsidian", "-1", "1", "CRYING_OBSIDIAN"}, {"Crimson", "-1", "-1", "REDSTONE_BLOCK"}};

    EventSites(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    /** Sideways shift of the road's paving from x 0, so Conquest sits on the middle of it (/hcf roadoffset). */
    int roadOffset() {
        return hcf.getConfig().getInt("events.road-offset", 0);
    }

    private int dist() {
        return hcf.getConfig().getInt("event-pads.distance", 200);
    }

    // ================================================================ the whole layout, one step per second

    void rebuildAll(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int d = dist(), y = hcf.shaper.floor();
        List<Runnable> steps = new ArrayList<>();
        // 1. the old road sites (keeps east and west, Sanctum south) go back to plain road
        steps.add(() -> {
            for (int sx : new int[]{-1, 1}) {
                clearSite(w, sx * d, 0, 26, y, 45);
                hcf.shaper.roadRows(sx > 0 ? "east" : "west", d - 27, d + 27);
            }
            clearSite(w, 0, SANCTUM_Z, 24, y, 45);
            hcf.shaper.roadRows("south", SANCTUM_Z - 25, SANCTUM_Z + 25);
        });
        // ...and the corners the keeps and the Sanctum go into are cleared
        for (String[] p : new String[][]{{"1", "-1"}, {"-1", "1"}, {"-1", "-1"}}) {
            int cx = d * Integer.parseInt(p[0]), cz = d * Integer.parseInt(p[1]);
            steps.add(() -> clearSite(w, cx, cz, 32, y, 140));
        }
        // 2. the old Stairway (and the ground round it) on the south road
        steps.add(() -> {
            EventsPlus ep = hcf.eventsPlus;
            if (ep.summit != null) {
                int sx = (ep.summit.x1() + ep.summit.x2()) / 2, sz = (ep.summit.z1() + ep.summit.z2()) / 2;
                clearSite(w, sx, sz, 15, y, Math.max(60, ep.summit.y2() + 12 - y));
            }
        });
        // 3. the KOTH keeps
        steps.add(() -> {
            hcf.koth.removeZone("Ash");
            hcf.koth.removeZone("Crimson");
            for (String[] k : KEEPS) buildKeep(w, k[0], d * Integer.parseInt(k[1]), d * Integer.parseInt(k[2]), y);
            hcf.save();
        });
        // 4. the Stairway, in the south-east corner
        steps.add(() -> moveStair(null, d, d));
        // 5. the Core Sanctum in the north-west corner
        steps.add(() -> buildSanctum(w, -d, -d, y));
        // 6. the Conquest Grounds on the south road, across from the Citadel
        steps.add(() -> {
            clearSite(w, 0, hcf.getConfig().getInt("conquest.z", 232), 0, y, 1);
            buildConquest(w, roadOffset(), hcf.getConfig().getInt("conquest.z", 232), y);
        });
        // 7. the Citadel's wall stairs, then everything left in the old dark stone turns to the spawn's stone
        steps.add(() -> {
            hcf.community.fixCitadelStairs();
            hcf.community.centreCitadelGates();
            evenRoadEvents(null);
        });
        steps.add(() -> {
            hcf.save();
            hcf.getLogger().info("EVENTSITES done: keeps Ember " + d + "," + (-d) + " Obsidian " + (-d) + "," + d + ", stairway " + d + "," + d
                    + ", sanctum " + (-d) + "," + (-d) + ", conquest " + roadOffset() + "," + hcf.getConfig().getInt("conquest.z", 232));
            if (by != null) EvadeHCF.msg(by, "Event sites rebuilt: KOTH keeps north-east and south-west, Core Sanctum north-west, Stairway south-east, Conquest on the south road.");
            Palette.sweep(hcf, by);
        });
        for (int i = 0; i < steps.size(); i++) {
            Runnable r = steps.get(i);
            int n = i + 1, total = steps.size();
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                try {
                    r.run();
                    hcf.getLogger().info("EVENTSITES step " + n + "/" + total + " done");
                } catch (Exception e) {
                    hcf.getLogger().warning("EVENTSITES step " + n + " failed: " + e);
                    e.printStackTrace();
                }
            }, 20L + i * 30L);
        }
        if (by != null) EvadeHCF.msg(by, "Rebuilding the event sites over the next " + (steps.size() * 3 / 2 + 1) + " seconds...");
    }

    // ================================================================ helpers

    private static void set(World w, int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(Palette.map(m, true), false);
    }

    private static void data(World w, int x, int y, int z, String d) {
        w.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData(Palette.map(d, true)), false);
    }

    /** Flat grass on solid ground, nothing standing on it. */
    void clearSite(World w, int cx, int cz, int r, int y, int up) {
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++) {
                for (int yy = y + 1; yy <= y + up; yy++) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                for (int yy = y - 1; yy >= y - 6; yy--) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isSolid() || b.isLiquid()) b.setType(yy >= y - 3 ? Material.DIRT : Material.STONE, false);
                }
                set(w, x, y, z, Material.GRASS_BLOCK);
            }
    }

    /** Wall material with the odd cracked brick. */
    private static Material brick(Random r) {
        return r.nextInt(8) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS;
    }

    /** Face 0 = north, 1 = east, 2 = south, 3 = west. a runs along the face, k is the distance out from the middle. */
    private static int[] at(int cx, int cz, int face, int a, int k) {
        return switch (face) {
            case 0 -> new int[]{cx + a, cz - k};
            case 1 -> new int[]{cx + k, cz + a};
            case 2 -> new int[]{cx + a, cz + k};
            default -> new int[]{cx - k, cz + a};
        };
    }

    private static final String[] DIR = {"north", "east", "south", "west"};

    /**
     * A walled fortress in the Citadel's style: a 2-thick curtain wall W out from the middle and H high with red bands,
     * a walk and merlons, a tower on each corner (climbable, lantern spire), a gatehouse on each face in gates, and stairs
     * up to the walk inside each face in stairs.
     */
    private void fortress(World w, int cx, int cz, int y, int W, int H, int[] gates, int[] stairs, Random rnd) {
        fortress(w, cx, cz, y, W, H, gates, stairs, rnd, false);
    }

    /**
     * road: the gates sit on a road whose paving runs 4 blocks one side of the middle line and 3 the other (it is 8 wide,
     * centred half a block west of x 0), so the passage is cut 8 wide to match it exactly and the gatehouse round it
     * is shifted to stay even on both sides.
     */
    private void fortress(World w, int cx, int cz, int y, int W, int H, int[] gates, int[] stairs, Random rnd, boolean road) {
        int lo = road ? -4 : -2, hi = road ? 3 : 2, aMin = road ? -7 : -6, aMax = 6;
        // the curtain wall
        for (int dx = -W; dx <= W; dx++)
            for (int dz = -W; dz <= W; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                if (r < W - 1) continue;
                boolean outer = r == W;
                int along = Math.abs(dx) >= Math.abs(dz) ? dz : dx;
                for (int yy = 0; yy <= H + 2; yy++) {
                    Material m = null;
                    if (yy == 0) m = Material.POLISHED_BLACKSTONE;
                    else if (yy < H) m = (yy == 4 || yy == H - 1) ? Material.RED_NETHER_BRICKS : yy == 1 ? Material.POLISHED_BLACKSTONE : brick(rnd);
                    else if (yy == H) m = outer ? Material.POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_DEEPSLATE;
                    else if (yy == H + 1 && outer) m = Math.floorMod(along, 2) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : null;
                    else if (yy == H + 2 && outer && Math.floorMod(along, 6) == 0) m = Material.LANTERN;
                    if (m != null) set(w, cx + dx, y + yy, cz + dz, m);
                }
            }
        // corner towers, 7x7, hollow above the walk, doors onto the walk, ladder to the roof, lantern spire
        int T = H + 6;
        for (int sx : new int[]{-1, 1})
            for (int sz : new int[]{-1, 1}) {
                int tx = cx + sx * (W - 1), tz = cz + sz * (W - 1);
                for (int a = -3; a <= 3; a++)
                    for (int b = -3; b <= 3; b++) {
                        boolean shell = Math.abs(a) == 3 || Math.abs(b) == 3;
                        for (int yy = 0; yy <= T + 1; yy++) {
                            Material m;
                            if (yy == 0) m = Material.POLISHED_BLACKSTONE;
                            else if (yy <= H) m = shell && (yy == 4 || yy == H - 1) ? Material.RED_NETHER_BRICKS : yy == H && !shell ? Material.POLISHED_DEEPSLATE : brick(rnd);
                            else if (yy < T) m = shell ? (yy == T - 2 ? Material.RED_NETHER_BRICKS : brick(rnd)) : Material.AIR;
                            else if (yy == T) m = shell ? Material.RED_NETHER_BRICKS : Material.POLISHED_DEEPSLATE;
                            else m = shell && Math.floorMod(a + b, 2) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.AIR;
                            set(w, tx + a, y + yy, tz + b, m);
                        }
                        if (shell && (a == 0 || b == 0) && !(Math.abs(a) == 3 && Math.abs(b) == 3))
                            for (int yy = H + 3; yy <= H + 4; yy++) set(w, tx + a, y + yy, tz + b, Material.IRON_BARS);
                    }
                for (int yy = H + 1; yy <= H + 2; yy++) {
                    set(w, tx - sx * 3, y + yy, tz, Material.AIR);
                    set(w, tx, y + yy, tz - sz * 3, Material.AIR);
                }
                int lx = tx + sx * 2, lz = tz + sz * 2;
                for (int yy = H + 1; yy <= T; yy++) data(w, lx, y + yy, lz, "minecraft:ladder[facing=" + (sx > 0 ? "west" : "east") + "]");
                set(w, lx, y + T + 1, lz, Material.AIR);
                set(w, tx, y + T - 1, tz, Material.IRON_CHAIN);
                data(w, tx, y + T - 2, tz, "minecraft:lantern[hanging=true]");
                set(w, tx, y + T + 1, tz, Material.POLISHED_BLACKSTONE_BRICK_WALL);
                set(w, tx, y + T + 2, tz, Material.LANTERN);
            }
        // gatehouses
        int G = H + 4;
        for (int f : gates) {
            for (int a = aMin; a <= aMax; a++)
                for (int k = W - 3; k <= W + 2; k++) {
                    int[] p = at(cx, cz, f, a, k);
                    int aa = Math.abs(a);
                    boolean face = k == W + 2 || k == W - 3, turret = a <= aMin + 1 || a >= aMax - 1;
                    boolean pass = a >= lo && a <= hi, inner = a >= lo + 1 && a <= hi - 1, mid = road ? (a == -1 || a == 0) : a == 0, edge = a == aMin || a == aMax;
                    int top = turret ? G + 2 : G;
                    for (int yy = 0; yy <= top + 1; yy++) {
                        Material m;
                        if (yy == 0) m = pass ? (mid ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS) : Material.POLISHED_BLACKSTONE;
                        else if (pass && yy <= 5) m = Material.AIR;
                        else if (inner && yy == 6) m = Material.AIR;
                        else if (yy == top + 1) m = (face || edge || turret) && Math.floorMod(a + k, 2) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.AIR;
                        else if (yy == top) m = Material.POLISHED_DEEPSLATE;
                        else if (yy == 7 && inner) m = a == 0 && Math.floorMod(k, 3) == 0 ? Material.SHROOMLIGHT : Material.DEEPSLATE_TILES;
                        else if ((yy == 7 || yy == G - 2) && (face || edge)) m = Material.RED_NETHER_BRICKS;
                        else if (yy == 8 && a == 0 && face) m = Material.CHISELED_POLISHED_BLACKSTONE;
                        else m = brick(rnd);
                        set(w, p[0], y + yy, p[1], m);
                    }
                }
            // raised portcullis, banners and lanterns on both faces, a paved apron out of the gate
            for (int a = lo; a <= hi; a++) {
                int[] p = at(cx, cz, f, a, W + 2);
                set(w, p[0], y + 6, p[1], Material.IRON_BARS);
            }
            for (int k : new int[]{W + 3, W - 4}) {
                String facing = k > W ? DIR[f] : DIR[(f + 2) % 4];
                for (int a : road ? new int[]{-5, 4} : new int[]{-4, 4}) {
                    int[] p = at(cx, cz, f, a, k);
                    data(w, p[0], y + 9, p[1], "minecraft:red_wall_banner[facing=" + facing + "]");
                }
                for (int a : road ? new int[]{-6, 5} : new int[]{-3, 3}) {
                    int[] p = at(cx, cz, f, a, k);
                    set(w, p[0], y + 1, p[1], Material.POLISHED_BLACKSTONE_BRICK_WALL);
                    set(w, p[0], y + 2, p[1], Material.LANTERN);
                }
            }
            for (int k = W + 3; k <= W + 5; k++)
                for (int a = lo; a <= hi; a++) {
                    int[] p = at(cx, cz, f, a, k);
                    set(w, p[0], y, p[1], (road ? (a == -1 || a == 0) : a == 0) ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS);
                }
        }
        // stairs up to the walk, against the inside of the wall, climbing toward the middle of the face
        for (int f : stairs) {
            String climb = (f == 0 || f == 2) ? "west" : "north";
            for (int i = 0; i < H; i++) {
                int a = (H - 1) - i;
                for (int k : new int[]{W - 2, W - 3}) {
                    int[] p = at(cx, cz, f, a, k);
                    // a clean sloped flight: each step has an upside-down stair under it and open air below
                    // with a stone pier under every third step, so it reads as arches rather than a floating ribbon
                    // a solid flight: stone bricks all the way under every step
                    for (int yy = 1; yy <= i; yy++) set(w, p[0], y + yy, p[1], Material.STONE_BRICKS);
                    data(w, p[0], y + i + 1, p[1], "minecraft:stone_brick_stairs[facing=" + climb + "]");
                }
            }
        }
    }

    /**
     * Conquest's wall stairs, done properly: the old narrow flights squeezed along the inside of the wall are taken out,
     * and each face that had one gets a 5-wide straight staircase from the courtyard up to the middle of the wall walk,
     * built in the wall's own stone, solid underneath, with a low rail on both sides. It reads the wall from the world
     * (where its inside face is, how high the walk is), so it fits whatever is standing there.
     */
    void rebuildStairs(org.bukkit.command.CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int f = hcf.shaper.floor();
        int cx = hcf.getConfig().getInt("conquest.x", 0), cz = hcf.getConfig().getInt("conquest.z", 232);
        int removed = 0, built = 0, flights = 0;
        for (int face = 0; face < 4; face++) {
            // the inside face of the wall, and the walk on top of it, found beside the old flight
            int kWall = -1;
            for (int k = 8; k <= CQ_W + 6 && kWall < 0; k++) {
                int[] p = at(cx, cz, face, -14, k);
                if (w.getBlockAt(p[0], f + 3, p[1]).getType().isOccluding() && w.getBlockAt(p[0], f + 6, p[1]).getType().isOccluding()) kWall = k;
            }
            if (kWall < 0) continue;
            int[] wp = at(cx, cz, face, -14, kWall);
            int walk = -1;
            for (int y = f + 30; y > f + 3 && walk < 0; y--) if (w.getBlockAt(wp[0], y, wp[1]).getType().isOccluding()) walk = y;
            if (walk < 0) continue;
            int n = walk - f; // steps
            Material wall = w.getBlockAt(wp[0], f + 2, wp[1]).getType();
            Material solid = wall.name().contains("BLACKSTONE") ? Material.POLISHED_BLACKSTONE_BRICKS : Material.STONE_BRICKS;
            Material stair = solid == Material.STONE_BRICKS ? Material.STONE_BRICK_STAIRS : Material.POLISHED_BLACKSTONE_BRICK_STAIRS;
            Material rail = solid == Material.STONE_BRICKS ? Material.STONE_BRICK_WALL : Material.POLISHED_BLACKSTONE_BRICK_WALL;
            // the old flight: any column in the strip along the inside of the wall with stairs in it is cleared to the floor
            boolean had = false;
            for (int a = -(CQ_W - 6); a <= CQ_W - 6; a++)
                for (int k = kWall - 4; k <= kWall - 1; k++) {
                    int[] p = at(cx, cz, face, a, k);
                    boolean steps = false;
                    for (int y = f + 1; y <= walk + 1 && !steps; y++) steps = w.getBlockAt(p[0], y, p[1]).getType().name().endsWith("_STAIRS");
                    if (!steps) continue;
                    had = true;
                    for (int y = f + 1; y <= walk + 1; y++) {
                        Block b = w.getBlockAt(p[0], y, p[1]);
                        if (!b.getType().isAir()) {
                            b.setType(Material.AIR, false);
                            removed++;
                        }
                    }
                }
            if (!had) continue;
            flights++;
            String up = DIR[face];
            // clear the run (lamp posts and all), then lay the flight
            for (int a = -3; a <= 3; a++)
                for (int i = 0; i < n + 1; i++) {
                    int[] p = at(cx, cz, face, a, kWall - 1 - i);
                    for (int y = f + 1; y <= walk + 3; y++) w.getBlockAt(p[0], y, p[1]).setType(Material.AIR, false);
                }
            for (int i = 0; i < n; i++) {
                int k = kWall - n + i; // i = 0 is the bottom step, the top one sits against the wall
                int top = f + 1 + i;
                for (int a = -3; a <= 3; a++) {
                    int[] p = at(cx, cz, face, a, k);
                    for (int y = f + 1; y < top; y++) set(w, p[0], y, p[1], solid);
                    if (Math.abs(a) == 3) {
                        set(w, p[0], top, p[1], solid);
                        set(w, p[0], top + 1, p[1], rail);
                    } else data(w, p[0], top, p[1], "minecraft:" + stair.name().toLowerCase(Locale.ROOT) + "[facing=" + up + "]");
                    built++;
                }
            }
            // an opening onto the walk at the top
            for (int a = -2; a <= 2; a++) {
                int[] p = at(cx, cz, face, a, kWall);
                for (int y = walk + 1; y <= walk + 2; y++) w.getBlockAt(p[0], y, p[1]).setType(Material.AIR, false);
            }
            hcf.getLogger().info("CONQUEST STAIRS face " + DIR[face] + ": wall at " + kWall + ", walk y" + walk + ", " + n + " steps in " + solid);
        }
        hcf.getLogger().info("CONQUEST STAIRS rebuilt: " + flights + " flights, " + removed + " old blocks out, " + built + " placed");
        if (by != null) EvadeHCF.msg(by, "Conquest stairs: " + flights + " new flights.");
    }

    /** Clears the inside of a fortress down to a flat floor (the road outside is left alone). */
    private void site(World w, int cx, int cz, int y, int W, boolean road) {
        for (int x = cx - W - 6; x <= cx + W + 6; x++)
            for (int z = cz - W - 6; z <= cz + W + 6; z++) {
                boolean outside = Math.abs(x - cx) > W || Math.abs(z - cz) > W;
                if (outside && road && Math.abs(x) <= WorldShaper.HW && Math.abs(x - cx) > 6) continue;
                for (int yy = y + 1; yy <= y + 40; yy++) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                for (int yy = y - 1; yy >= y - 5; yy--) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isSolid() || b.isLiquid()) b.setType(yy >= y - 3 ? Material.DIRT : Material.STONE, false);
                }
                if (outside && !(road && Math.abs(x) <= WorldShaper.HW)) set(w, x, y, z, Material.GRASS_BLOCK);
            }
    }

    /** Takes the Stairway down where it stands (putting the road back if it was on one) and builds it at x,z. */
    /** Rebuilds just the two KOTH keeps where they stand. */
    void rebuildKeeps(org.bukkit.command.CommandSender by) {
        World w = hcf.world();
        int d = dist(), y = hcf.shaper.floor();
        for (String[] k : KEEPS) {
            int cx = d * Integer.parseInt(k[1]), cz = d * Integer.parseInt(k[2]);
            clearSite(w, cx, cz, KEEP_W + 11, y, 45);
            buildKeep(w, k[0], cx, cz, y);
        }
        hcf.save();
        Palette.sweep(hcf, by);
        if (by != null) EvadeHCF.msg(by, "KOTH keeps rebuilt.");
    }

    void moveStair(org.bukkit.command.CommandSender by, int x, int z) {
        World w = hcf.world();
        if (w == null) return;
        int y = hcf.shaper.floor();
        EventsPlus ep = hcf.eventsPlus;
        int ox = hcf.getConfig().getInt("stairway.x", x), oz = hcf.getConfig().getInt("stairway.z", z);
        if (ep.summit != null && (ox != x || oz != z)) {
            int top = Math.max(ep.summit.y2() + 12, y + 140);
            for (int xx = ox - 12; xx <= ox + 12; xx++)
                for (int zz = oz - 12; zz <= oz + 12; zz++)
                    for (int yy = y + 1; yy <= top; yy++) {
                        Block b = w.getBlockAt(xx, yy, zz);
                        if (!b.getType().isAir()) b.setType(Material.AIR, false);
                    }
            boolean onEw = Math.abs(oz) <= WorldShaper.HW, onNs = Math.abs(ox) <= WorldShaper.HW;
            if (onEw) hcf.shaper.roadRows(ox > 0 ? "east" : "west", Math.abs(ox) - 14, Math.abs(ox) + 14);
            else if (onNs) hcf.shaper.roadRows(oz > 0 ? "south" : "north", Math.abs(oz) - 14, Math.abs(oz) + 14);
            else clearSite(w, ox, oz, 13, y, 4);
        }
        clearSite(w, x, z, 32, y, 140);
        hcf.getConfig().set("stairway.x", x);
        hcf.getConfig().set("stairway.z", z);
        hcf.saveConfig();
        ep.buildStair(by);
    }

    /**
     * Clears a site centred on a road: the road rows round it are laid fresh, the footprint is cleared above the floor,
     * and the ground beside the road is flattened to grass. ns: the road runs north-south.
     */
    private void roadSite(World w, int cx, int cz, int y, int half, boolean ns) {
        String road = ns ? (cz < 0 ? "north" : "south") : (cx > 0 ? "east" : "west");
        int d = ns ? Math.abs(cz) : Math.abs(cx);
        hcf.shaper.roadRows(road, d - half - 6, d + half + 6);
        for (int x = cx - half - 6; x <= cx + half + 6; x++)
            for (int z = cz - half - 6; z <= cz + half + 6; z++) {
                boolean onRoad = ns ? Math.abs(x) <= WorldShaper.HW : Math.abs(z) <= WorldShaper.HW;
                boolean inside = Math.abs(x - cx) <= half && Math.abs(z - cz) <= half;
                if (onRoad && !inside) continue;
                for (int yy = y + 1; yy <= y + 40; yy++) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                for (int yy = y - 1; yy >= y - 5; yy--) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isSolid() || b.isLiquid()) b.setType(yy >= y - 3 ? Material.DIRT : Material.STONE, false);
                }
                if (!onRoad) w.getBlockAt(x, y, z).setType(Material.GRASS_BLOCK, false);
            }
    }

    /** A road site if x,z is on a road, otherwise the ground round it is cleared flat. */
    private void prepSite(World w, int cx, int cz, int y, int half) {
        if (Math.abs(cx) <= WorldShaper.HW) roadSite(w, cx, cz, y, half, true);
        else if (Math.abs(cz) <= WorldShaper.HW) roadSite(w, cx, cz, y, half, false);
        else clearSite(w, cx, cz, half + 6, y, 45);
    }

    private static void lampPost(World w, int x, int y, int z) {
        for (int yy = 1; yy <= 3; yy++) set(w, x, y + yy, z, Material.POLISHED_BLACKSTONE_BRICK_WALL);
        set(w, x, y + 4, z, Material.LANTERN);
    }

    // ================================================================ KOTH keeps

    /** A mini citadel astride an east-west road: walls, 4 towers, a gatehouse at each end the road runs through, a pavilion over the cap. */
    void buildKeep(World w, String name, int cx, int cz, int y) {
        Random rnd = new Random(cx * 31L + cz);
        int W = KEEP_W;
        prepSite(w, cx, cz, y, W + 5);
        // the floor
        for (int dx = -(W - 2); dx <= W - 2; dx++)
            for (int dz = -(W - 2); dz <= W - 2; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                Material m;
                if (r <= 3) m = dx == 0 && dz == 0 ? Material.REDSTONE_BLOCK : Material.RED_CONCRETE;
                else if (r == 4) m = Material.GOLD_BLOCK;
                else if (dz == 0 || dx == 0) m = Material.RED_NETHER_BRICKS;
                else if (r == W - 2) m = Material.POLISHED_BLACKSTONE_BRICKS;
                else m = rnd.nextInt(9) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : ((dx + dz) & 1) == 0 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE;
                set(w, cx + dx, y, cz + dz, m);
            }
        // the road runs in through the west gate and out through the east one; stairs inside the north wall
        // four gates, one in every wall; the walk is reached by a ladder on the inside of each wall, beside its gate
        fortress(w, cx, cz, y, W, KEEP_H, new int[]{0, 1, 2, 3}, new int[]{}, rnd);
        for (int f = 0; f < 4; f++) {
            int[] p = at(cx, cz, f, 8, W - 2);
            for (int yy = 1; yy <= KEEP_H; yy++) data(w, p[0], y + yy, p[1], "minecraft:ladder[facing=" + DIR[(f + 2) % 4] + "]");
        }
        // the pavilion over the cap
        for (int[] o : new int[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}}) {
            for (int yy = 1; yy <= 6; yy++)
                set(w, cx + o[0], y + yy, cz + o[1], yy == 1 || yy == 6 ? Material.CHISELED_POLISHED_BLACKSTONE : Material.POLISHED_BLACKSTONE_BRICKS);
        }
        for (int dx = -6; dx <= 6; dx++)
            for (int dz = -6; dz <= 6; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                set(w, cx + dx, y + 7, cz + dz, r == 6 ? Material.RED_NETHER_BRICKS : (dx % 3 == 0 && dz % 3 == 0) ? Material.SHROOMLIGHT : Material.DEEPSLATE_TILES);
                if (r == 6 && Math.floorMod(dx + dz, 2) == 0) set(w, cx + dx, y + 8, cz + dz, Material.POLISHED_BLACKSTONE_BRICK_WALL);
                if (r <= 2) set(w, cx + dx, y + 8, cz + dz, r == 2 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.RED_NETHER_BRICKS);
            }
        set(w, cx, y + 9, cz, Material.POLISHED_BLACKSTONE_BRICKS);
        set(w, cx, y + 10, cz, Material.REDSTONE_BLOCK);
        set(w, cx, y + 11, cz, Material.RED_STAINED_GLASS);
        for (int[] o : new int[][]{{-3, 0}, {3, 0}, {0, -3}, {0, 3}}) {
            set(w, cx + o[0], y + 6, cz + o[1], Material.IRON_CHAIN);
            data(w, cx + o[0], y + 5, cz + o[1], "minecraft:lantern[hanging=true]");
        }
        for (int[] o : new int[][]{{9, 9}, {-9, 9}, {9, -9}, {-9, -9}}) lampPost(w, cx + o[0], y, cz + o[1]);
        hcf.koth.addZone(new Koth.Zone(name, w.getName(), cx - 3, y - 1, cz - 3, cx + 3, y + 6, cz + 3));
        hcf.getLogger().info("KEEP " + name + " built at " + cx + " " + y + " " + cz);
    }

    // ================================================================ Core Sanctum

    /** A round arena with a ring wall, obsidian spires and a raised dais; the core wakes on top of the dais. */
    void buildSanctum(World w, int cx, int cz, int y) {
        Random rnd = new Random(cx * 17L + cz);
        int R = SANCTUM_R;
        prepSite(w, cx, cz, y, R + 3);
        for (int dx = -R - 3; dx <= R + 3; dx++)
            for (int dz = -R - 3; dz <= R + 3; dz++) {
                double d = Math.hypot(dx, dz);
                int x = cx + dx, z = cz + dz;
                if (d <= R + 0.5) {
                    Material m = d <= 5.5 ? Material.POLISHED_BLACKSTONE_BRICKS
                            : d <= 6.5 ? Material.GOLD_BLOCK
                            : Math.abs(d - (R - 5)) < 0.5 ? Material.CRYING_OBSIDIAN
                            : (dx == 0 || dz == 0) ? Material.RED_NETHER_BRICKS
                            : rnd.nextInt(7) == 0 ? Material.OBSIDIAN : ((dx + dz) & 1) == 0 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE;
                    set(w, x, y, z, m);
                } else if (d <= R + 2.5) {
                    // ring wall, 5 high, with four ways in on the compass points
                    boolean gap = Math.abs(dx) <= 2 || Math.abs(dz) <= 2;
                    set(w, x, y, z, Material.POLISHED_BLACKSTONE);
                    if (gap) {
                        set(w, x, y, z, Math.abs(dx) == 0 || Math.abs(dz) == 0 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS);
                        continue;
                    }
                    for (int yy = 1; yy <= 5; yy++)
                        set(w, x, y + yy, z, yy == 3 ? Material.RED_NETHER_BRICKS : yy == 5 ? Material.POLISHED_BLACKSTONE_BRICK_SLAB : brick(rnd));
                }
            }
        // gate posts with lanterns either side of each way in
        for (int f = 0; f < 4; f++)
            for (int a : new int[]{-3, 3}) {
                int[] p = at(cx, cz, f, a, R + 2);
                for (int yy = 1; yy <= 7; yy++) set(w, p[0], y + yy, p[1], yy == 7 ? Material.CHISELED_POLISHED_BLACKSTONE : Material.POLISHED_BLACKSTONE_BRICKS);
                set(w, p[0], y + 8, p[1], Material.LANTERN);
            }
        // eight obsidian spires round the floor, each with a soul lantern hanging off a crying obsidian cap
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4 + Math.PI / 8;
            int x = cx + (int) Math.round(Math.cos(ang) * (R - 3)), z = cz + (int) Math.round(Math.sin(ang) * (R - 3));
            for (int yy = 1; yy <= 8; yy++) set(w, x, y + yy, z, yy == 8 ? Material.CRYING_OBSIDIAN : yy == 4 ? Material.RED_NETHER_BRICKS : Material.OBSIDIAN);
            set(w, x, y + 9, z, Material.SOUL_LANTERN);
        }
        // the dais: three steps up to the core
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                for (int yy = 1; yy <= 4 - Math.max(1, r) + 0 && yy <= 3; yy++)
                    set(w, cx + dx, y + yy, cz + dz, yy == 3 ? Material.POLISHED_BLACKSTONE_BRICKS : r == 4 - yy ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE);
            }
        for (int[] o : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            set(w, cx + o[0], y + 4, cz + o[1], Material.POLISHED_BLACKSTONE_BRICK_WALL);
            set(w, cx + o[0], y + 5, cz + o[1], Material.SOUL_LANTERN);
        }
        // the dormant core (not run through the palette: the event looks for crying obsidian)
        w.getBlockAt(cx, y + 4, cz).setType(Material.CRYING_OBSIDIAN, false);
        hcf.getConfig().set("dtc.site", List.of(cx, y + 4, cz));
        hcf.saveConfig();
        hcf.getLogger().info("SANCTUM built at " + cx + " " + y + " " + cz + ", core " + cx + " " + (y + 4) + " " + cz);
    }

    // ================================================================ Conquest Grounds

    /** A big walled ground on the south road with four capture shrines, one in each quarter, and gates the road runs through. */
    void buildConquest(World w, int cx, int cz, int y) {
        Random rnd = new Random(cx * 13L + cz);
        int W = CQ_W;
        roadSite(w, cx, cz, y, W + 5, true);
        for (int dx = -(W - 2); dx <= W - 2; dx++)
            for (int dz = -(W - 2); dz <= W - 2; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                double d = Math.hypot(dx, dz);
                Material m;
                if (dx >= -4 && dx <= 3) m = dx == 0 || dx == -1 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS;
                else if (d <= 5.5) m = d <= 4.5 ? Material.RED_CONCRETE : Material.GOLD_BLOCK;
                else if (r == W - 2) m = Material.POLISHED_BLACKSTONE_BRICKS;
                else if (dz == 0) m = Material.RED_NETHER_BRICKS;
                else m = rnd.nextInt(9) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : ((dx + dz) & 1) == 0 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE;
                set(w, cx + dx, y, cz + dz, m);
            }
        fortress(w, cx, cz, y, W, CQ_H, new int[]{0, 2}, new int[]{1, 3}, rnd, Math.abs(cx) <= WorldShaper.HW);
        // the middle: a gold and red rose with four braziers
        for (int[] o : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) {
            for (int yy = 1; yy <= 3; yy++) set(w, cx + o[0], y + yy, cz + o[1], yy == 3 ? Material.CHISELED_POLISHED_BLACKSTONE : Material.POLISHED_BLACKSTONE_BRICKS);
            set(w, cx + o[0], y + 4, cz + o[1], Material.CAMPFIRE);
        }
        // the four shrines
        List<Koth.Zone> pts = new ArrayList<>();
        int off = 12;
        for (String[] p : CQ_POINTS) {
            int px = cx + off * Integer.parseInt(p[1]), pz = cz + off * Integer.parseInt(p[2]);
            Material core = Material.valueOf(p[3]);
            for (int dx = -4; dx <= 4; dx++)
                for (int dz = -4; dz <= 4; dz++) {
                    int r = Math.max(Math.abs(dx), Math.abs(dz));
                    set(w, px + dx, y, pz + dz, r == 4 ? Material.POLISHED_BLACKSTONE_BRICKS : r == 3 ? Material.GOLD_BLOCK : r == 0 ? Material.SHROOMLIGHT : core);
                }
            for (int[] o : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) {
                for (int yy = 1; yy <= 5; yy++) set(w, px + o[0], y + yy, pz + o[1], yy == 5 ? Material.CHISELED_POLISHED_BLACKSTONE : yy == 3 ? core : Material.POLISHED_BLACKSTONE_BRICKS);
                set(w, px + o[0], y + 6, pz + o[1], Material.LANTERN);
            }
            // a banner on each post, facing out of the shrine
            data(w, px - 4, y + 4, pz - 5, "minecraft:red_wall_banner[facing=north]");
            data(w, px + 4, y + 4, pz + 5, "minecraft:red_wall_banner[facing=south]");
            pts.add(new Koth.Zone(p[0], w.getName(), px - 2, y - 1, pz - 2, px + 2, y + 6, pz + 2));
        }
        for (int[] o : new int[][]{{18, 0}, {-18, 0}, {8, 18}, {-8, 18}, {8, -18}, {-8, -18}}) lampPost(w, cx + o[0], y, cz + o[1]);
        hcf.conquest.setPoints(pts);
        hcf.getConfig().set("conquest.x", cx);
        hcf.getConfig().set("conquest.z", cz);
        hcf.saveConfig();
        hcf.getLogger().info("CONQUEST grounds built at " + cx + " " + y + " " + cz);
    }

    /**
     * Spawn and the roads are centred on a 2x2 middle (half a block west of x 0), but Conquest and the Citadel were built
     * round a single middle block, so they sat half a block off. This makes each one a block wider with a 2x2 middle: the
     * east half (x 0 and up) stays as it is and the west half is rebuilt as its exact mirror, so both sides match the road.
     * Running it again changes nothing.
     */
    void evenRoadEvents(org.bukkit.command.CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int y = hcf.shaper.floor();
        List<int[]> jobs = new ArrayList<>(); // cz, half-depth, reach east
        int qz = hcf.getConfig().getInt("conquest.z", 232);
        if (Math.abs(hcf.getConfig().getInt("conquest.x", 0)) <= WorldShaper.HW) jobs.add(new int[]{qz, CQ_W + 8, CQ_W + 10});
        Koth.Zone c = hcf.community == null ? null : hcf.community.citadel;
        int citZ = c == null ? 0 : (c.z1() + c.z2()) / 2;
        if (c != null) jobs.add(new int[]{citZ, Community.CIT_W + 8, Community.CIT_W + 11});
        List<int[]> rows = new ArrayList<>(); // z, reach
        for (int[] j : jobs) for (int z = j[0] - j[1]; z <= j[0] + j[1]; z++) rows.add(new int[]{z, j[2]});
        int[] i = {0};
        int[] task = {0};
        task[0] = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long until = System.nanoTime() + 25_000_000L;
            while (i[0] < rows.size() && System.nanoTime() < until) {
                int[] r = rows.get(i[0]++);
                int z = r[0];
                for (int x = 0; x <= r[1]; x++)
                    for (int yy = y; yy <= y + 46; yy++) {
                        org.bukkit.block.data.BlockData bd = w.getBlockAt(x, yy, z).getBlockData().clone();
                        try {
                            bd.mirror(org.bukkit.block.structure.Mirror.FRONT_BACK);
                        } catch (Throwable ignored) {
                        }
                        Block to = w.getBlockAt(-1 - x, yy, z);
                        // the Citadel's secret trapdoors are only on the east side: no fake copies on the west
                        if (bd.getMaterial().name().endsWith("_TRAPDOOR") && yy <= y + 1) bd = w.getBlockAt(-1 - x - 1, yy, z).getBlockData();
                        if (!to.getBlockData().equals(bd)) to.setBlockData(bd, false);
                    }
            }
            if (i[0] >= rows.size()) {
                Bukkit.getScheduler().cancelTask(task[0]);
                // the capture zones move with the west half
                List<Koth.Zone> pts = new ArrayList<>();
                List<Koth.Zone> old = hcf.conquest.points();
                for (Koth.Zone z : old) pts.add(widened(z, old));
                if (!pts.isEmpty()) hcf.conquest.setPoints(pts);
                if (hcf.community != null && hcf.community.citadel != null) hcf.community.citadel = widened(hcf.community.citadel, List.of());
                hcf.save();
                hcf.getLogger().info("EVEN Conquest and Citadel now have a 2x2 middle (" + rows.size() + " rows)");
                if (by != null) EvadeHCF.msg(by, "Conquest and the Citadel are centred on the road.");
            }
        }, 1L, 1L).getTaskId();
    }

    /** A zone after the west half moved out one block: wholly west, it moves; across the middle, it grows west. */
    private static Koth.Zone widened(Koth.Zone z, List<Koth.Zone> all) {
        if (z.x1() == -1 - z.x2()) return z; // already even about the middle
        if (z.x2() < 0) for (Koth.Zone o : all) if (o.x1() == -1 - z.x2() && o.z1() == z.z1()) return z; // already mirrors its east twin
        int x1 = z.x1() < 0 ? z.x1() - 1 : z.x1(), x2 = z.x2() < 0 ? z.x2() - 1 : z.x2();
        return new Koth.Zone(z.name(), z.world(), x1, z.y1(), z.z1(), x2, z.y2(), z.z2());
    }

    /** x1 z1 x2 z2 of every event site, with room round it, for the recolour. */
    List<int[]> footprints() {
        List<int[]> out = new ArrayList<>();
        int d = dist(), m = 45;
        for (int[] c : new int[][]{{d, d}, {d, -d}, {-d, d}, {-d, -d}}) out.add(new int[]{c[0] - m, c[1] - m, c[0] + m, c[1] + m});
        int qx = hcf.getConfig().getInt("conquest.x", 0), qz = hcf.getConfig().getInt("conquest.z", 232);
        out.add(new int[]{qx - CQ_W - 12, qz - CQ_W - 12, qx + CQ_W + 12, qz + CQ_W + 12});
        Koth.Zone c = hcf.community == null ? null : hcf.community.citadel;
        if (c != null) {
            int cx = (c.x1() + c.x2()) / 2, cz = (c.z1() + c.z2()) / 2, r = Community.CIT_W + 14;
            out.add(new int[]{cx - r, cz - r, cx + r, cz + r});
        }
        return out;
    }

    /** For the self-test: problems with the layout. */
    List<String> check() {
        List<String> bad = new ArrayList<>();
        World w = hcf.world();
        if (w == null) return List.of("no world");
        int y = hcf.shaper.floor(), d = dist();
        for (String[] k : KEEPS) {
            int cx = d * Integer.parseInt(k[1]), cz = d * Integer.parseInt(k[2]);
            if (hcf.koth.zoneList().stream().noneMatch(z -> z.name().equalsIgnoreCase(k[0]))) bad.add("KOTH " + k[0] + " missing");
            if (w.getBlockAt(cx + 8, y + 5, cz + KEEP_W).getType().isAir()) bad.add(k[0] + " keep has no wall");
            if (w.getBlockAt(cx, y + 7, cz).getType().isAir()) bad.add(k[0] + " keep has no pavilion roof");
        }
        if (hcf.koth.zoneList().size() != 2) bad.add(hcf.koth.zoneList().size() + " KOTHs (want 2)");
        List<Integer> core = hcf.getConfig().getIntegerList("dtc.site");
        if (core.size() != 3) bad.add("no Core Sanctum");
        else {
            Material m = w.getBlockAt(core.get(0), core.get(1), core.get(2)).getType();
            if (m != Material.CRYING_OBSIDIAN && m != Material.AMETHYST_BLOCK) bad.add("core block is " + m);
        }
        if (hcf.conquest.points().size() != 4) bad.add(hcf.conquest.points().size() + " Conquest points (want 4)");
        for (Koth.Zone z : hcf.conquest.points()) {
            Location mid = new Location(w, (z.x1() + z.x2()) / 2.0, y + 1, (z.z1() + z.z2()) / 2.0);
            if (hcf.zone(mid) != EvadeHCF.Zone.WARZONE) bad.add("Conquest " + z.name() + " not in warzone");
            if (!mid.getBlock().getType().isAir()) bad.add("Conquest " + z.name() + " blocked");
        }
        return bad;
    }
}
