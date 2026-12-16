package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Campfire;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.*;

/**
 * Builds approved by John on Dec 14, each with its own undo log (the exact block data that was there before):
 * <ul>
 * <li>/hcf spawntowers build|undo: spawn option B, a stone brick and spruce gateway tower either side of each spawn exit.</li>
 * <li>/hcf campfires out|restore: puts out the KitPvP campfires away from spawn (same look, no smoke) for client FPS.</li>
 * <li>/hcf glowstone build|undo|reset|status: Glowstone Mountain in the Nether, refilled every 30 minutes.</li>
 * </ul>
 */
final class WorldBuilds implements org.bukkit.event.Listener {
    private final EvadeHCF hcf;
    final Log towers, fires, glow, grind, ring;
    private final List<String> glowSpots = new ArrayList<>();
    private final Set<String> glowSet = new HashSet<>();
    private String glowAt = "";
    private final File glowFile;
    private static final Random RND = new Random();

    WorldBuilds(EvadeHCF hcf) {
        this.hcf = hcf;
        towers = new Log(new File(hcf.getDataFolder(), "spawntowers.yml"));
        fires = new Log(new File(hcf.getDataFolder(), "campfires.yml"));
        glow = new Log(new File(hcf.getDataFolder(), "glowstone.yml"));
        grind = new Log(new File(hcf.getDataFolder(), "grinders.yml"));
        spMin = hcf.getConfig().getInt("grinder.min-delay-ticks", 60);
        spMax = hcf.getConfig().getInt("grinder.max-delay-ticks", 180);
        spCount = hcf.getConfig().getInt("grinder.spawn-count", 5);
        spNear = hcf.getConfig().getInt("grinder.max-nearby", 10);
        netherOreFile = new File(hcf.getDataFolder(), "netherores.yml");
        netherOres = YamlConfiguration.loadConfiguration(netherOreFile).getInt("revealed", 0);
        Bukkit.getScheduler().runTaskLater(hcf, this::grinderReport, 100L);
        ring = new Log(new File(hcf.getDataFolder(), "spawnring.yml"));
        oreBoost = hcf.getConfig().getBoolean("ore-boost.enabled", true);
        Bukkit.getPluginManager().registerEvents(this, hcf);
        loadPlaced();
        Bukkit.getScheduler().runTaskTimer(hcf, this::savePlaced, 6000L, 6000L);
        glowFile = new File(hcf.getDataFolder(), "glowstone-spots.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(glowFile);
        glowSpots.addAll(y.getStringList("spots"));
        glowAt = y.getString("at", "");
        // refill the mountain every 30 minutes
        Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            if (!glowSpots.isEmpty()) resetGlow(null, true);
        }, 36000L, 36000L);
    }

    /** One build's undo log, saved as "world x y z|blockdata" lines in its own file. */
    final class Log {
        final File file;
        final LinkedHashMap<String, String> before = new LinkedHashMap<>();

        Log(File f) {
            file = f;
            for (String s : YamlConfiguration.loadConfiguration(f).getStringList("blocks")) {
                int i = s.indexOf('|');
                if (i > 0) before.put(s.substring(0, i), s.substring(i + 1));
            }
        }

        void put(Block b, BlockData d) {
            before.putIfAbsent(b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ(), b.getBlockData().getAsString());
            b.setBlockData(d, false);
        }

        void put(Block b, Material m) {
            put(b, m.createBlockData());
        }

        void save() {
            YamlConfiguration y = new YamlConfiguration();
            List<String> out = new ArrayList<>(before.size());
            for (var e : before.entrySet()) out.add(e.getKey() + "|" + e.getValue());
            y.set("blocks", out);
            try {
                y.save(file);
            } catch (Exception ex) {
                hcf.getLogger().warning(file.getName() + " save failed: " + ex);
            }
        }

        int undo() {
            List<Map.Entry<String, String>> list = new ArrayList<>(before.entrySet());
            Collections.reverse(list);
            int n = 0;
            for (var e : list) {
                String[] p = e.getKey().split(" ");
                World w = Bukkit.getWorld(p[0]);
                if (w == null) continue;
                try {
                    w.getBlockAt(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])).setBlockData(Bukkit.createBlockData(e.getValue()), false);
                    n++;
                } catch (Exception ignored) {
                }
            }
            before.clear();
            save();
            return n;
        }
    }

    private void say(CommandSender s, String m) {
        hcf.getLogger().info(EvadeHCF.strip(m));
        if (s != null) EvadeHCF.msg(s, m);
    }

    // ================================================================ spawn option B: gateway towers

    private static boolean soft(Material m) {
        if (m.isAir()) return true;
        String n = m.name();
        return n.contains("LEAVES") || n.equals("SHORT_GRASS") || n.equals("TALL_GRASS") || n.equals("FERN") || n.equals("LARGE_FERN") || n.contains("FLOWER")
                || n.equals("DANDELION") || n.equals("POPPY") || n.contains("TULIP") || n.equals("SNOW") || n.contains("BUSH") || n.contains("SAPLING")
                || n.equals("AZURE_BLUET") || n.equals("OXEYE_DAISY") || n.equals("CORNFLOWER") || n.equals("ALLIUM") || n.equals("BLUE_ORCHID") || n.equals("LILY_OF_THE_VALLEY")
                || n.equals("PEONY") || n.equals("LILAC") || n.equals("ROSE_BUSH") || n.equals("VINE") || n.equals("MOSS_CARPET") || n.equals("PINK_PETALS") || n.equals("LEAF_LITTER");
    }

    /** Paving or path along the avenues, which a tower must never sit on. */
    private static boolean road(Material m) {
        String n = m.name();
        return n.contains("STONE_BRICK") || n.contains("ANDESITE") || n.equals("COBBLESTONE") || n.equals("SMOOTH_STONE") || n.contains("SLAB") || n.contains("STAIRS")
                || n.equals("DIRT_PATH") || n.equals("GRAVEL") || n.contains("TILES") || n.equals("BRICKS") || n.contains("POLISHED");
    }

    private int ground(World w, int x, int z) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        while (y > w.getMinHeight() && soft(w.getBlockAt(x, y, z).getType())) y--;
        return y;
    }

    void buildTowers(CommandSender s) {
        if (!towers.before.isEmpty()) {
            EvadeHCF.bad(s, "Gateway towers are already in. /hcf spawntowers undo first.");
            return;
        }
        World w = hcf.world();
        if (w == null) return;
        int R = Math.max(60, hcf.spawnRadius - 4);
        int[][] dirs = {{0, -1}, {0, 1}, {1, 0}, {-1, 0}};
        // plan all 8 first (a pair either side of each exit); build only if every one fits, so spawn stays symmetric
        List<int[]> plan = new ArrayList<>();
        List<String> miss = new ArrayList<>();
        for (int[] d : dirs)
            for (int side : new int[]{-1, 1}) {
                int px = -d[1] * side, pz = d[0] * side;
                int[] found = null;
                for (int t = R; t >= R - 24 && found == null; t -= 2) {
                    // where the avenue's paving ends on this side, then the tower stands just beyond it
                    int edge = -1;
                    for (int k = 2; k <= 30; k++) {
                        int x = d[0] * t + px * k, z = d[1] * t + pz * k;
                        if (!road(w.getBlockAt(x, ground(w, x, z), z).getType())) {
                            edge = k;
                            break;
                        }
                    }
                    if (edge < 0) continue;
                    for (int o = 3; o <= 7 && found == null; o++) {
                        int cx = d[0] * t + px * (edge + o), cz = d[1] * t + pz * (edge + o);
                        if (fits(w, cx, cz)) found = new int[]{cx, cz, d[0], d[1]};
                    }
                }
                if (found == null) miss.add((d[0] > 0 ? "east" : d[0] < 0 ? "west" : d[1] > 0 ? "south" : "north") + (side > 0 ? " right" : " left"));
                else plan.add(found);
            }
        if (!miss.isEmpty()) {
            say(s, "Gateway towers not built: no room at " + String.join(", ", miss) + ". Nothing was changed.");
            return;
        }
        for (int[] f : plan) tower(w, f[0], f[1], new int[]{f[2], f[3]});
        towers.save();
        StringBuilder at = new StringBuilder();
        for (int[] f : plan) at.append(" (").append(f[0]).append(", ").append(f[1]).append(")");
        say(s, "Gateway towers in: 8 at" + at + " (" + towers.before.size() + " blocks logged; /hcf spawntowers undo removes them).");
    }

    /** A 5x5, 9-high watchtower: spruce log corners, stone brick walls, crenellated top, lantern crown, red banner facing the avenue. */
    /** Room for a 5x5 tower: natural ground (no paving, water or claims), nothing solid overhead, at most 5 blocks of slope. */
    private boolean fits(World w, int cx, int cz) {
        int hi = Integer.MIN_VALUE, lo = Integer.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                int g = ground(w, cx + dx, cz + dz);
                Block b = w.getBlockAt(cx + dx, g, cz + dz);
                if (road(b.getType()) || b.isLiquid()) return false;
                if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
                    hi = Math.max(hi, g);
                    lo = Math.min(lo, g);
                    for (int h = 1; h <= 10; h++) {
                        Material m = w.getBlockAt(cx + dx, g + h, cz + dz).getType();
                        if (!soft(m) && !m.name().endsWith("_LOG")) return false;
                    }
                }
            }
        return hi - lo <= 5;
    }

    private boolean tower(World w, int cx, int cz, int[] dir) {
        int y0 = Integer.MIN_VALUE, lo = Integer.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                int g = ground(w, cx + dx, cz + dz);
                y0 = Math.max(y0, g);
                lo = Math.min(lo, g);
            }
        // clear any tree trunk and leaves in the tower's space
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int h = 1; h <= 12; h++) {
                    Block b = w.getBlockAt(cx + dx, y0 + h, cz + dz);
                    if (b.getType().name().endsWith("_LOG") || b.getType().name().contains("LEAVES")) towers.put(b, Material.AIR);
                }
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2, rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                for (int yy = lo + 1; yy <= y0; yy++) towers.put(w.getBlockAt(cx + dx, yy, cz + dz), Material.STONE_BRICKS); // foundation
                for (int h = 1; h <= 7; h++) {
                    Block b = w.getBlockAt(cx + dx, y0 + h, cz + dz);
                    if (corner) {
                        Orientable log = (Orientable) Material.SPRUCE_LOG.createBlockData();
                        log.setAxis(Axis.Y);
                        towers.put(b, log);
                    } else if (rim || h == 7) towers.put(b, h == 7 ? Material.SPRUCE_PLANKS : RND.nextInt(5) == 0 ? Material.CRACKED_STONE_BRICKS : Material.STONE_BRICKS);
                    else towers.put(b, Material.STONE_BRICKS);
                }
                if (rim && (corner || (dx + dz) % 2 == 0)) towers.put(w.getBlockAt(cx + dx, y0 + 8, cz + dz), Material.STONE_BRICK_WALL);
            }
        towers.put(w.getBlockAt(cx, y0 + 8, cz), Material.SPRUCE_FENCE);
        towers.put(w.getBlockAt(cx, y0 + 9, cz), Material.LANTERN);
        // banner on the face that looks down the avenue toward the warzone
        BlockFace f = dir[0] > 0 ? BlockFace.EAST : dir[0] < 0 ? BlockFace.WEST : dir[1] > 0 ? BlockFace.SOUTH : BlockFace.NORTH;
        for (int h : new int[]{6, 5}) {
            Block b = w.getBlockAt(cx + f.getModX() * 3, y0 + h, cz + f.getModZ() * 3);
            if (!soft(b.getType())) continue;
            Directional ban = (Directional) Material.RED_WALL_BANNER.createBlockData();
            ban.setFacing(f);
            towers.put(b, ban);
        }
        return true;
    }

    // ================================================================ spawn option C: ring inlay and lit avenues

    /** A full paving block (no slabs or stairs), so the inlay only swaps flat paving. */
    private static boolean flatPave(Material m) {
        return road(m) && !m.name().contains("SLAB") && !m.name().contains("STAIRS") && m != Material.DIRT_PATH && m != Material.GRAVEL;
    }

    /** Avenue paving under open sky near plaza height: scans down from y 90 and returns the first paving block, or MIN if it meets anything else first. */
    private static int paveY(World w, int x, int z) {
        for (int y = 90; y > 60; y--) {
            Material m = w.getBlockAt(x, y, z).getType();
            if (m.isAir() || soft(m)) continue;
            return road(m) && m != Material.DIRT_PATH && m != Material.GRAVEL ? y : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    void buildRing(CommandSender s, String[] a) {
        if (!ring.before.isEmpty()) {
            EvadeHCF.bad(s, "The spawn ring is already in. /hcf spawnring undo first.");
            return;
        }
        World w = hcf.world();
        if (w == null) return;
        int cx = 0, cz = 0; // the plaza and avenues are centred on 0, 0 (the spawn point itself sits a little south)
        // the ring sits where the centre paving is still (almost) unbroken all the way round
        int r = -1;
        if (a.length > 2) try { r = Integer.parseInt(a[2]); } catch (NumberFormatException ignored) {}
        if (r < 0) {
            for (int rr = 8; rr <= 30; rr++) {
                int hit = 0;
                for (int i = 0; i < 72; i++) {
                    double ang = i * Math.PI / 36;
                    int x = cx + (int) Math.round(Math.cos(ang) * rr), z = cz + (int) Math.round(Math.sin(ang) * rr);
                    if (road(w.getBlockAt(x, ground(w, x, z), z).getType())) hit++;
                }
                if (hit >= 64) r = rr;
            }
            r -= 2;
        }
        if (r < 6) {
            say(s, "Spawn ring not built: the centre paving is too small or broken. Try /hcf spawnring build <radius>.");
            return;
        }
        int inlay = 0;
        for (int dx = -r - 2; dx <= r + 2; dx++)
            for (int dz = -r - 2; dz <= r + 2; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d < r - 0.5 || d >= r + 1.5) continue;
                int x = cx + dx, z = cz + dz, y = ground(w, x, z);
                Block b = w.getBlockAt(x, y, z);
                Material bm = b.getType();
                if (!road(bm) || bm == Material.DIRT_PATH || bm == Material.GRAVEL) continue;
                boolean point = Math.abs(dx) <= 1 && Math.abs(Math.abs(dz) - r) <= 1 || Math.abs(dz) <= 1 && Math.abs(Math.abs(dx) - r) <= 1;
                if (bm.name().contains("SLAB") && b.getBlockData() instanceof org.bukkit.block.data.type.Slab old) {
                    org.bukkit.block.data.type.Slab nw = (org.bukkit.block.data.type.Slab) Material.POLISHED_ANDESITE_SLAB.createBlockData();
                    nw.setType(old.getType());
                    ring.put(b, nw);
                } else if (bm.name().contains("STAIRS") && b.getBlockData() instanceof org.bukkit.block.data.type.Stairs old) {
                    org.bukkit.block.data.type.Stairs nw = (org.bukkit.block.data.type.Stairs) Material.POLISHED_ANDESITE_STAIRS.createBlockData();
                    nw.setFacing(old.getFacing());
                    nw.setHalf(old.getHalf());
                    nw.setShape(old.getShape());
                    ring.put(b, nw);
                } else ring.put(b, point ? Material.CHISELED_STONE_BRICKS : Material.POLISHED_ANDESITE);
                inlay++;
            }
        // lit avenues: a spruce lamp post just off the paving on both sides, every 10 blocks out to the warzone
        int R = Math.max(60, hcf.spawnRadius - 4), lamps = 0;
        int[][] dirs = {{0, -1}, {0, 1}, {1, 0}, {-1, 0}};
        for (int[] d : dirs)
            for (int side : new int[]{-1, 1}) {
                int px = -d[1] * side, pz = d[0] * side;
                for (int t = r + 10; t <= R; t += 10) {
                    // the avenue paving level on the centre line, scanned down from above the plaza (never a roof or treetop)
                    int mx = cx + d[0] * t, mz = cz + d[1] * t, ry = paveY(w, mx, mz);
                    if (ry == Integer.MIN_VALUE) continue;
                    int edge = -1, ey = ry;
                    for (int k = 1; k <= 30; k++) {
                        int py = paveY(w, mx + px * k, mz + pz * k);
                        if (py == Integer.MIN_VALUE || Math.abs(py - ry) > 2) {
                            edge = k - 1;
                            break;
                        }
                        ey = py;
                    }
                    if (edge < 1) continue;
                    // the lamp stands on the outermost paving block of the avenue
                    int x = mx + px * edge, z = mz + pz * edge, g = ey;
                    Block base = w.getBlockAt(x, g, z);
                    if (!road(base.getType())) continue;
                    boolean clear = true;
                    for (int h = 1; h <= 4; h++) if (!w.getBlockAt(x, g + h, z).getType().isAir()) clear = false;
                    if (!clear) continue;
                    ring.put(w.getBlockAt(x, g + 1, z), Material.SPRUCE_FENCE);
                    ring.put(w.getBlockAt(x, g + 2, z), Material.SPRUCE_FENCE);
                    ring.put(w.getBlockAt(x, g + 3, z), Material.LANTERN);
                    lamps++;
                }
            }
        ring.save();
        say(s, "Spawn ring in at radius " + r + " (" + inlay + " paving blocks) with " + lamps + " avenue lamps (" + ring.before.size() + " blocks logged; /hcf spawnring undo).");
    }

    // ================================================================ KitPvP campfires out (FPS)

    void campfires(CommandSender s, boolean out) {
        if (!out) {
            say(s, "KitPvP campfires lit again: " + fires.undo() + " blocks put back.");
            return;
        }
        if (!fires.before.isEmpty()) {
            EvadeHCF.bad(s, "Campfires are already out. /hcf campfires restore first.");
            return;
        }
        World w = Bukkit.getWorld(KitPvp.WORLD);
        if (w == null) return;
        Location sp = hcf.kitpvp.spawn();
        int[] left = {0}, done = {0};
        List<int[]> chunks = new ArrayList<>();
        for (int cx = -14; cx < 14; cx++) for (int cz = -14; cz < 14; cz++) chunks.add(new int[]{cx, cz});
        left[0] = chunks.size();
        for (int[] c : chunks)
            w.getChunkAtAsync(c[0], c[1], false).whenComplete((ch, err) -> Bukkit.getScheduler().runTask(hcf, () -> {
                if (ch != null)
                    for (BlockState st : ch.getTileEntities()) {
                        if (st.getType() != Material.CAMPFIRE && st.getType() != Material.SOUL_CAMPFIRE) continue;
                        if (st.getLocation().distance(sp) < 40) continue; // spawn keeps its lit fires
                        if (st.getBlockData() instanceof Campfire cf && cf.isLit()) {
                            Campfire off = (Campfire) cf.clone();
                            off.setLit(false);
                            fires.put(st.getBlock(), off);
                            done[0]++;
                        }
                    }
                if (--left[0] == 0) {
                    fires.save();
                    say(s, "KitPvP campfires put out: " + done[0] + " (spawn's kept lit). /hcf campfires restore lights them again.");
                }
            }));
    }

    // ================================================================ Glowstone Mountain (Nether)

    private World nether() {
        for (World w : Bukkit.getWorlds()) if (w.getEnvironment() == World.Environment.NETHER) return w;
        return null;
    }

    /** False if (x,z) is within pad blocks of the Nether map's roads (nether-zones.road-half-width), its spawn hall
     *  (nether-zones.safezone-radius) or the Nether KOTH (nether-koth x/z, radius 12; 28 for the Nether Outpost). */
    private boolean clearOfMap(int x, int z, int pad) {
        int road = hcf.getConfig().getInt("nether-zones.road-half-width", 11), safe = hcf.getConfig().getInt("nether-zones.safezone-radius", 25);
        if (road >= 0 && (Math.abs(x) <= road + pad || Math.abs(z) <= road + pad)) return false;
        if (Math.abs(x) <= safe + pad && Math.abs(z) <= safe + pad) return false;
        int kx = hcf.getConfig().getInt("nether-koth.x", 0), kz = hcf.getConfig().getInt("nether-koth.z", 140);
        int kr = hcf.getConfig().getBoolean("nether-outpost.enabled") ? 28 : 12; // 1.60.7: the Nether Outpost citadel is r24 + gate aprons
        return Math.abs(x - kx) > kr + pad || Math.abs(z - kz) > kr + pad;
    }

    /** Floor height under the roof: first solid block below air, scanning down from y 100, or MIN if none. */
    private static int floor(World w, int x, int z) {
        boolean air = false;
        for (int y = 100; y > 32; y--) {
            Material m = w.getBlockAt(x, y, z).getType();
            if (m.isAir()) air = true;
            else if (air) return m == Material.LAVA || m.isSolid() ? y : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    private static final Set<Material> NETHER_NATURAL = EnumSet.of(Material.NETHERRACK, Material.SOUL_SAND, Material.SOUL_SOIL, Material.BASALT,
            Material.SMOOTH_BASALT, Material.BLACKSTONE, Material.MAGMA_BLOCK, Material.GLOWSTONE, Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE,
            Material.GRAVEL, Material.LAVA, Material.FIRE, Material.SOUL_FIRE, Material.CRIMSON_NYLIUM, Material.WARPED_NYLIUM, Material.CRIMSON_FUNGUS,
            Material.WARPED_FUNGUS, Material.CRIMSON_ROOTS, Material.WARPED_ROOTS, Material.NETHER_SPROUTS, Material.WEEPING_VINES,
            Material.WEEPING_VINES_PLANT, Material.TWISTING_VINES, Material.TWISTING_VINES_PLANT, Material.SHROOMLIGHT, Material.NETHER_WART_BLOCK,
            Material.WARPED_WART_BLOCK, Material.CRIMSON_STEM, Material.WARPED_STEM, Material.BONE_BLOCK, Material.ANCIENT_DEBRIS, Material.BEDROCK,
            Material.BROWN_MUSHROOM, Material.RED_MUSHROOM, Material.AIR, Material.CAVE_AIR, Material.VOID_AIR);

    /** True if anything someone built (decor, paths, structures) is within r blocks: the mountain must only go on bare Nether. */
    private static boolean builtNear(World w, int x, int y, int z, int r) {
        for (int dx = -r; dx <= r; dx += 2)
            for (int dz = -r; dz <= r; dz += 2)
                for (int yy = y - 3; yy <= y + 16; yy++)
                    if (!NETHER_NATURAL.contains(w.getBlockAt(x + dx, yy, z + dz).getType())) return true;
        return false;
    }

    void buildGlow(CommandSender s, boolean here) {
        if (!glow.before.isEmpty()) {
            EvadeHCF.bad(s, "Glowstone Mountain is already in at " + glowAt + ". /hcf glowstone undo first.");
            return;
        }
        World w = nether();
        if (w == null) {
            EvadeHCF.bad(s, "No Nether world is loaded.");
            return;
        }
        // find open, fairly flat ground 80 to 200 blocks out with room overhead
        int bx = 0, bz = 0, by = Integer.MIN_VALUE, best = Integer.MAX_VALUE;
        if (here) { // staff pick the spot: /hcf glowstone build here
            if (!(s instanceof org.bukkit.entity.Player p) || !p.getWorld().equals(w)) {
                EvadeHCF.bad(s, "Stand in the Nether where the mountain should go.");
                return;
            }
            bx = p.getLocation().getBlockX();
            bz = p.getLocation().getBlockZ();
            if (!clearOfMap(bx, bz, 12)) {
                EvadeHCF.bad(s, "Too close to a road, the spawn hall or the Nether Outpost.");
                return;
            }
            by = floor(w, bx, bz);
            if (by == Integer.MIN_VALUE || builtNear(w, bx, by, bz, 12)) {
                EvadeHCF.bad(s, by == Integer.MIN_VALUE ? "No floor here." : "There are builds within 12 blocks: pick bare Nether.");
                return;
            }
        }
        // find open, fairly flat, bare ground (no decor or builds) 130 to 400 blocks out with room overhead
        int nMap = 0, nFloor = 0, nRough = 0, nBuilt = 0;
        for (int r = 130; r <= 400 && by == Integer.MIN_VALUE; r += 30)
            for (int a = 0; a < 16; a++) {
                int x = (int) Math.round(Math.cos(a * Math.PI / 8) * r), z = (int) Math.round(Math.sin(a * Math.PI / 8) * r);
                if (!clearOfMap(x, z, 12)) { // keep off the Nether map's roads, spawn hall and KOTH
                    nMap++;
                    continue;
                }
                int y = floor(w, x, z);
                if (y == Integer.MIN_VALUE) {
                    nFloor++;
                    continue;
                }
                int spread = 0;
                boolean ok = true;
                for (int dx = -12; dx <= 12 && ok; dx += 6)
                    for (int dz = -12; dz <= 12 && ok; dz += 6) {
                        int yy = floor(w, x + dx, z + dz);
                        if (yy == Integer.MIN_VALUE) ok = false;
                        else spread = Math.max(spread, Math.abs(yy - y));
                    }
                for (int h = 1; h <= 15 && ok; h++) if (!w.getBlockAt(x, y + h, z).getType().isAir()) ok = false;
                if (!ok || spread > 9) nRough++;
                else if (spread < best && builtNear(w, x, y, z, 13)) nBuilt++;
                else if (spread < best) {
                    best = spread;
                    bx = x;
                    bz = z;
                    by = y;
                }
            }
        if (by == Integer.MIN_VALUE) {
            EvadeHCF.bad(s, "No open, flat, bare spot found in the Nether (" + nMap + " on roads/spawn, " + nFloor + " no floor, " + nRough + " too rough or low roof, " + nBuilt + " near builds). Stand on one and use /hcf glowstone build here.");
            return;
        }
        glowSpots.clear();
        int R = 11, H = 13;
        Material[] shell = {Material.NETHERRACK, Material.NETHERRACK, Material.NETHER_BRICKS, Material.NETHERRACK};
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > R) continue;
                int top = by + (int) Math.round(H * Math.pow(1 - d / R, 1.3) + RND.nextDouble() * 1.5);
                int base = floor(w, bx + dx, bz + dz);
                if (base == Integer.MIN_VALUE) base = by - 2;
                for (int y = Math.min(base + 1, by); y <= top; y++) {
                    Block b = w.getBlockAt(bx + dx, y, bz + dz);
                    if (!b.getType().isAir() && b.getType() != Material.LAVA && y < base) continue;
                    boolean surface = y >= top - 1;
                    if (surface && RND.nextInt(100) < 45) {
                        glow.put(b, Material.GLOWSTONE);
                        glowSpots.add(bx + dx + " " + y + " " + (bz + dz));
                    } else glow.put(b, shell[RND.nextInt(shell.length)]);
                }
            }
        glow.save();
        glowAt = bx + " " + by + " " + bz;
        saveGlow();
        say(s, "Glowstone Mountain built in the Nether at " + glowAt + ": " + glowSpots.size() + " glowstone, refills every 30 minutes (" + glow.before.size() + " blocks logged; /hcf glowstone undo).");
    }

    private void saveGlow() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("spots", glowSpots);
        y.set("at", glowAt);
        try {
            y.save(glowFile);
        } catch (Exception ex) {
            hcf.getLogger().warning("glowstone save failed: " + ex);
        }
    }

    /** Re-audit fix: the Nether is no-mine, but Glowstone Mountain's own glowstone must break (EvadeHCF.onBreak asks here). */
    boolean isGlowSpot(Block b) {
        if (glowSpots.isEmpty() || b.getType() != Material.GLOWSTONE || nether() == null || !b.getWorld().equals(nether())) return false;
        if (glowSet.size() != glowSpots.size()) {
            glowSet.clear();
            glowSet.addAll(glowSpots);
        }
        return glowSet.contains(b.getX() + " " + b.getY() + " " + b.getZ());
    }

    int glowSpotCount() {
        return glowSpots.size();
    }

    void resetGlow(CommandSender s, boolean announce) {
        World w = nether();
        if (w == null || glowSpots.isEmpty()) return;
        int n = 0;
        for (String sp : glowSpots) {
            String[] p = sp.split(" ");
            Block b = w.getBlockAt(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            if (b.getType().isAir()) {
                b.setType(Material.GLOWSTONE, false);
                n++;
            }
        }
        if (announce && n > 0) {
            String[] p = glowAt.split(" ");
            EvadeHCF.hcfCast(EvadeHCF.c("&6&lGLOWSTONE MOUNTAIN &ehas refilled in the Nether at &f" + p[0] + ", " + p[2] + "&e. Go fight for it!"));
        }
        if (s != null) EvadeHCF.msg(s, "Glowstone Mountain refilled: " + n + " blocks.");
    }

    // ================================================================ Nether blaze and magma grinders

    /** Spawner speed (John: "spawners need to spawn more often"): default every 3 to 9 seconds, 5 at a time, within 20 blocks. */
    static int spMin = 60, spMax = 180, spCount = 5, spNear = 10;
    /** Nether ores revealed by the mining boost, all time (saved in netherores.yml). */
    private int netherOres;
    private final File netherOreFile;
    static void fast(Block b, org.bukkit.entity.EntityType type) {
        if (!(b.getState() instanceof org.bukkit.block.CreatureSpawner cs)) return;
        cs.setSpawnedType(type);
        int max = Math.max(spMin + 1, spMax);
        if (max < cs.getMinSpawnDelay()) { // a fresh spawner (min 200): lower min first so it never passes max mid-update
            cs.setMinSpawnDelay(spMin);
            cs.setMaxSpawnDelay(max);
        } else {
            cs.setMaxSpawnDelay(max);
            cs.setMinSpawnDelay(spMin);
        }
        cs.setDelay(Math.min(cs.getDelay(), spMin));
        cs.setSpawnCount(spCount);
        cs.setMaxNearbyEntities(spNear); // vanilla stops this spawner while this many of its mob are near it
        cs.setRequiredPlayerRange(20);
        cs.update(true, false);
    }

    /** An 11x11 nether brick arena with a fence rim, two fast spawners on low plinths, and no light so blazes can spawn. */
    private void arena(World w, int cx, int y, int cz, org.bukkit.entity.EntityType type) {
        for (int dx = -5; dx <= 5; dx++)
            for (int dz = -5; dz <= 5; dz++) {
                int base = floor(w, cx + dx, cz + dz);
                int from = base == Integer.MIN_VALUE ? y - 4 : Math.min(base + 1, y);
                for (int yy = from; yy <= y; yy++) grind.put(w.getBlockAt(cx + dx, yy, cz + dz), (dx + dz) % 3 == 0 ? Material.CRACKED_NETHER_BRICKS : Material.NETHER_BRICKS);
                for (int h = 1; h <= 6; h++) grind.put(w.getBlockAt(cx + dx, y + h, cz + dz), Material.AIR);
                boolean rim = Math.abs(dx) == 5 || Math.abs(dz) == 5, gap = Math.abs(dx) <= 1 || Math.abs(dz) <= 1;
                if (rim && !gap) grind.put(w.getBlockAt(cx + dx, y + 1, cz + dz), Material.NETHER_BRICK_FENCE);
            }
        for (int s : new int[]{-2, 2}) {
            int sx = type == org.bukkit.entity.EntityType.BLAZE ? cx + s : cx, sz = type == org.bukkit.entity.EntityType.BLAZE ? cz : cz + s;
            grind.put(w.getBlockAt(sx, y + 1, sz), Material.CHISELED_NETHER_BRICKS);
            Block sp = w.getBlockAt(sx, y + 2, sz);
            grind.put(sp, Material.SPAWNER);
            fast(sp, type);
        }
    }

    /** Boot log: every Nether grinder spawner (type and coordinates), so testers can check them with /data get block. */
    void grinderReport() {
        List<String> out = new ArrayList<>();
        for (String k : grind.before.keySet()) {
            String[] p = k.split(" ");
            World w = Bukkit.getWorld(p[0]);
            if (w == null) continue;
            Block b = w.getBlockAt(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
            if (b.getType() == Material.SPAWNER && b.getState() instanceof org.bukkit.block.CreatureSpawner cs) {
                if (cs.getSpawnedType() != null) fast(b, cs.getSpawnedType()); // existing grinders pick up the faster speed
                out.add((cs.getSpawnedType() == null ? "?" : cs.getSpawnedType().name()) + " " + b.getX() + " " + b.getY() + " " + b.getZ());
            }
        }
        hcf.getLogger().info("Nether grind: " + (out.isEmpty() ? "no grinder spawners built (/hcf grinders build)" : out.size() + " spawners: " + String.join(", ", out))
                + " (every " + spMin / 20.0 + "-" + spMax / 20.0 + "s, " + spCount + " mobs, stops at " + spNear + " nearby)"
                + "; glowstone mountain " + (glowAt.isEmpty() ? "not built" : "at " + glowAt)
                + "; Nether ore boost " + (oreBoost ? "on (per netherrack/basalt/blackstone mined: quartz " + nq / 100.0 + "%, gold " + ng / 100.0 + "%, debris " + nd / 100.0 + "%), " + netherOres + " ores revealed so far" : "off") + ".");
    }

    void buildGrinders(CommandSender s) {
        if (!grind.before.isEmpty()) {
            EvadeHCF.bad(s, "The Nether grinders are already in. /hcf grinders undo first.");
            return;
        }
        World w = nether();
        if (w == null) return;
        if (hcf.getConfig().isConfigurationSection("grinder.roads")) {
            buildRoadGrinders(s, w);
            return;
        }
        List<int[]> spots = new ArrayList<>();
        for (int r = 60; r <= 340 && spots.size() < 4; r += 25)
            for (int a = 0; a < 16 && spots.size() < 4; a++) {
                double ang = a * Math.PI / 8 + r * 0.01;
                int x = (int) Math.round(Math.cos(ang) * r), z = (int) Math.round(Math.sin(ang) * r);
                boolean far = true;
                for (int[] o : spots) if (Math.hypot(o[0] - x, o[2] - z) < 90) far = false;
                if (!glowAt.isEmpty()) {
                    String[] g = glowAt.split(" ");
                    if (Math.hypot(Integer.parseInt(g[0]) - x, Integer.parseInt(g[2]) - z) < 50) far = false;
                }
                if (!far || !clearOfMap(x, z, 6)) continue; // keep off the Nether map's roads, spawn hall and KOTH
                int y = floor(w, x, z);
                if (y == Integer.MIN_VALUE || y > 90) continue;
                boolean ok = true;
                for (int dx = -5; dx <= 5 && ok; dx += 5)
                    for (int dz = -5; dz <= 5 && ok; dz += 5) {
                        int yy = floor(w, x + dx, z + dz);
                        if (yy == Integer.MIN_VALUE || Math.abs(yy - y) > 6) ok = false;
                    }
                for (int h = 1; h <= 7 && ok; h++) if (!w.getBlockAt(x, y + h, z).getType().isAir()) ok = false;
                if (ok) spots.add(new int[]{x, y, z});
            }
        if (spots.size() < 4) {
            say(s, "Only found room for " + spots.size() + " of 4 grinders in the Nether. Nothing was changed.");
            return;
        }
        StringBuilder at = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            int[] sp = spots.get(i);
            // grinder.types: which mob each arena gets, in turn (the Nether map has 23 blaze spawners of its own, so live runs magma only)
            List<String> types = hcf.getConfig().getStringList("grinder.types");
            if (types.isEmpty()) types = List.of("blaze", "magma");
            boolean magma = types.get(i % types.size()).toLowerCase(java.util.Locale.ROOT).startsWith("magma");
            org.bukkit.entity.EntityType type = magma ? org.bukkit.entity.EntityType.MAGMA_CUBE : org.bukkit.entity.EntityType.BLAZE;
            arena(w, sp[0], sp[1], sp[2], type);
            at.append(magma ? " magma " : " blaze ").append(sp[0]).append(",").append(sp[2]);
        }
        grind.save();
        say(s, "Nether grinders in:" + at + " (" + grind.before.size() + " blocks logged; /hcf grinders undo).");
    }

    /** John: "put the blaze spawners down one road and the magma cube spawners down the opposite road".
     *  grinder.roads maps a mob to a road (north, south, east or west); each road gets grinder.per-road arenas
     *  (2 spawners each) just off the road's edge, alternating sides, every grinder.road-spacing blocks
     *  from grinder.road-start out. The arenas' rim gaps face the road so players walk straight in. */
    private void buildRoadGrinders(CommandSender s, World w) {
        org.bukkit.configuration.ConfigurationSection rs = hcf.getConfig().getConfigurationSection("grinder.roads");
        // a live config without the key gets an empty section back from Bukkit: fall back to the jar's defaults
        if ((rs == null || rs.getKeys(false).isEmpty()) && hcf.getConfig().getDefaults() != null)
            rs = hcf.getConfig().getDefaults().getConfigurationSection("grinder.roads");
        if (rs == null) { say(s, "grinder.roads is missing. Nothing was changed."); return; }
        int per = Math.max(1, hcf.getConfig().getInt("grinder.per-road", 4));
        int start = hcf.getConfig().getInt("grinder.road-start", 120), gap = Math.max(30, hcf.getConfig().getInt("grinder.road-spacing", 110));
        int road = hcf.getConfig().getInt("nether-zones.road-half-width", 11), off = road + 7;
        int kx = hcf.getConfig().getInt("nether-koth.x", 0), kz = hcf.getConfig().getInt("nether-koth.z", 140);
        StringBuilder at = new StringBuilder();
        int built = 0;
        for (String mob : rs.getKeys(false)) {
            String dir = rs.getString(mob, "").toLowerCase(java.util.Locale.ROOT);
            int ax, az; // unit step along the road
            switch (dir) {
                case "north" -> { ax = 0; az = -1; }
                case "south" -> { ax = 0; az = 1; }
                case "east" -> { ax = 1; az = 0; }
                case "west" -> { ax = -1; az = 0; }
                default -> { say(s, "grinder.roads." + mob + ": '" + dir + "' is not north, south, east or west."); continue; }
            }
            org.bukkit.entity.EntityType type = mob.toLowerCase(java.util.Locale.ROOT).startsWith("magma") ? org.bukkit.entity.EntityType.MAGMA_CUBE : org.bukkit.entity.EntityType.BLAZE;
            at.append(" ").append(type == org.bukkit.entity.EntityType.BLAZE ? "blaze" : "magma").append(" (").append(dir).append(" road):");
            for (int i = 0; i < per; i++) {
                int side = i % 2 == 0 ? 1 : -1, along = start + i * gap;
                int bestY = Integer.MIN_VALUE, bx = 0, bz = 0;
                // slide up to 40 blocks along the road for ground near road height with headroom
                for (int d = 0; d <= 40 && bestY == Integer.MIN_VALUE; d += 8) {
                    int a2 = along + d;
                    int x = ax * a2 + (ax == 0 ? side * off : 0), z = az * a2 + (az == 0 ? side * off : 0);
                    if (Math.abs(x - kx) <= 20 && Math.abs(z - kz) <= 20) continue;
                    int y = floor(w, x, z);
                    if (y == Integer.MIN_VALUE || Math.abs(y - 60) > 10) continue;
                    boolean ok = true;
                    for (int h = 1; h <= 6 && ok; h++) if (w.getBlockAt(x, y + h, z).getType() != Material.AIR) ok = false;
                    if (ok) { bestY = y; bx = x; bz = z; }
                }
                if (bestY == Integer.MIN_VALUE) { // nothing open: cut the arena in at road height
                    bx = ax * along + (ax == 0 ? side * off : 0);
                    bz = az * along + (az == 0 ? side * off : 0);
                    bestY = 60;
                }
                arena(w, bx, bestY, bz, type);
                // a 3-wide nether brick path from the road edge to the arena's road-side gap
                for (int t = road + 1; t <= off - 5; t++)
                    for (int wv = -1; wv <= 1; wv++) {
                        int px = ax == 0 ? side * t : bx + wv, pz = ax == 0 ? bz + wv : side * t;
                        grind.put(w.getBlockAt(px, bestY, pz), Material.NETHER_BRICKS);
                        for (int h = 1; h <= 3; h++) grind.put(w.getBlockAt(px, bestY + h, pz), Material.AIR);
                    }
                at.append(" ").append(bx).append(",").append(bz);
                built++;
            }
        }
        if (built == 0) {
            say(s, "grinder.roads is set but names no road. Nothing was changed.");
            return;
        }
        grind.save();
        say(s, "Nether road grinders in:" + at + " (" + built * 2 + " spawners, " + grind.before.size() + " blocks logged; /hcf grinders undo).");
    }

    // ================================================================ ore boost (HCF overworld)

    private final boolean oreBoost;
    /** Stone players placed this session: mining it back never rolls ore, so nobody can farm the boost. */
    private final Set<Long> placed = new HashSet<>();

    private static long key(Block b) {
        return ((long) b.getX() & 0x3FFFFFF) << 38 | ((long) b.getZ() & 0x3FFFFFF) << 12 | (b.getY() & 0xFFF);
    }

    private File placedFile() {
        return new File(hcf.getDataFolder(), "placed-stone.yml");
    }

    private void loadPlaced() {
        for (String s : YamlConfiguration.loadConfiguration(placedFile()).getStringList("k"))
            try {
                placed.add(Long.parseLong(s));
            } catch (NumberFormatException ignored) {
            }
    }

    /** Saved every 5 minutes and on shutdown, so placed stone never rolls ore even after a restart. */
    void savePlaced() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> out = new ArrayList<>(placed.size());
        for (long k : placed) out.add(Long.toString(k));
        y.set("k", out);
        try {
            y.save(placedFile());
        } catch (Exception ex) {
            hcf.getLogger().warning("placed-stone save failed: " + ex);
        }
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true, priority = org.bukkit.event.EventPriority.MONITOR)
    public void onPlaceStone(org.bukkit.event.block.BlockPlaceEvent e) {
        if (oreBoost && (e.getBlock().getWorld() == hcf.world() && e.getBlock().getY() <= 60 || nether(e.getBlock().getWorld()))) placed.add(key(e.getBlock()));
    }

    /** Mining stone in HCF has a small chance to turn a hidden neighbour into ore, so strip mining pays: ores are how you get better loot. */
    @org.bukkit.event.EventHandler(ignoreCancelled = true, priority = org.bukkit.event.EventPriority.MONITOR)
    public void onMine(org.bukkit.event.block.BlockBreakEvent e) {
        if (!oreBoost) return;
        Block b = e.getBlock();
        if (nether(b.getWorld())) {
            netherMine(e);
            return;
        }
        World w = hcf.world();
        if (w == null || b.getWorld() != w) return;
        Material m = b.getType();
        boolean deep = m == Material.DEEPSLATE || m == Material.TUFF;
        if (!deep && m != Material.STONE && m != Material.ANDESITE && m != Material.DIORITE && m != Material.GRANITE) return;
        if (b.getY() > 60 || e.getPlayer().getGameMode() != GameMode.SURVIVAL || placed.remove(key(b))) return;
        int roll = RND.nextInt(10000), y = b.getY();
        Material ore = null;
        if (roll < 50 && y < 16) ore = deep ? Material.DEEPSLATE_DIAMOND_ORE : Material.DIAMOND_ORE;
        else if (roll < 65) ore = deep ? Material.DEEPSLATE_EMERALD_ORE : Material.EMERALD_ORE;
        else if (roll < 165 && y < 32) ore = deep ? Material.DEEPSLATE_GOLD_ORE : Material.GOLD_ORE;
        else if (roll < 415) ore = deep ? Material.DEEPSLATE_IRON_ORE : Material.IRON_ORE;
        else if (roll < 515) ore = deep ? Material.DEEPSLATE_REDSTONE_ORE : Material.REDSTONE_ORE;
        else if (roll < 575) ore = deep ? Material.DEEPSLATE_LAPIS_ORE : Material.LAPIS_ORE;
        else if (roll < 775) ore = deep ? Material.DEEPSLATE_COAL_ORE : Material.COAL_ORE;
        if (ore == null) return;
        BlockFace[] faces = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        Block n = b.getRelative(faces[RND.nextInt(faces.length)]);
        Material nm = n.getType();
        if (nm == Material.STONE || nm == Material.DEEPSLATE || nm == Material.ANDESITE || nm == Material.DIORITE || nm == Material.GRANITE || nm == Material.TUFF)
            n.setType(ore, false);
    }

    private boolean nether(World w) {
        return w != null && w.getName().equals(hcf.world() == null ? "world_nether" : hcf.world().getName() + "_nether");
    }

    /** Nether ore boost (O-coord): only reveals ore next to a block a player mines, so anti-xray still hides everything unmined. Rates in 1/10000. */
    private final int nq = 600, ng = 400, nd = 40;

    private void netherMine(org.bukkit.event.block.BlockBreakEvent e) {
        Block b = e.getBlock();
        Material m = b.getType();
        if (m != Material.NETHERRACK && m != Material.BASALT && m != Material.BLACKSTONE) return;
        if (e.getPlayer().getGameMode() != GameMode.SURVIVAL || placed.remove(key(b))) return;
        int q = hcf.getConfig().getInt("nether-ore-boost.quartz", nq), g = hcf.getConfig().getInt("nether-ore-boost.gold", ng), d = hcf.getConfig().getInt("nether-ore-boost.debris", nd);
        int roll = RND.nextInt(10000);
        Material ore = roll < d && b.getY() < 120 ? Material.ANCIENT_DEBRIS : roll < d + g ? Material.NETHER_GOLD_ORE : roll < d + g + q ? Material.NETHER_QUARTZ_ORE : null;
        if (ore == null) return;
        BlockFace[] faces = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        Block n = b.getRelative(faces[RND.nextInt(faces.length)]);
        Material nm = n.getType();
        if (nm != Material.NETHERRACK && nm != Material.BASALT && nm != Material.BLACKSTONE) return;
        n.setType(ore, false);
        if (++netherOres % 20 == 0) {
            YamlConfiguration y = new YamlConfiguration();
            y.set("revealed", netherOres);
            try {
                y.save(netherOreFile);
            } catch (Exception ignored) {
            }
        }
    }

    void command(CommandSender s, String what, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
        switch (what) {
            case "spawnring" -> {
                if (sub.equals("build")) buildRing(s, a);
                else if (sub.equals("undo")) say(s, "Spawn ring removed: " + ring.undo() + " blocks put back.");
                else EvadeHCF.msg(s, "Spawn ring: " + (ring.before.isEmpty() ? "not in" : ring.before.size() + " blocks in") + " &8(/hcf spawnring build [radius] | undo)");
            }
            case "grinders" -> {
                if (sub.equals("build")) buildGrinders(s);
                else if (sub.equals("undo")) say(s, "Nether grinders removed: " + grind.undo() + " blocks put back.");
                else EvadeHCF.msg(s, "Nether grinders: " + (grind.before.isEmpty() ? "not in" : grind.before.size() + " blocks in") + " &8(/hcf grinders build | undo)");
            }
            case "spawntowers" -> {
                if (sub.equals("build")) buildTowers(s);
                else if (sub.equals("undo")) say(s, "Gateway towers removed: " + towers.undo() + " blocks put back.");
                else EvadeHCF.msg(s, "Gateway towers: " + (towers.before.isEmpty() ? "not in" : towers.before.size() + " blocks in") + " &8(/hcf spawntowers build | undo)");
            }
            case "campfires" -> {
                if (sub.equals("out")) campfires(s, true);
                else if (sub.equals("restore")) campfires(s, false);
                else EvadeHCF.msg(s, "KitPvP campfires: " + (fires.before.isEmpty() ? "lit" : fires.before.size() + " put out") + " &8(/hcf campfires out | restore)");
            }
            default -> {
                switch (sub) {
                    case "build" -> buildGlow(s, a.length > 2 && a[2].equalsIgnoreCase("here"));
                    case "undo" -> {
                        glowSpots.clear();
                        glowAt = "";
                        saveGlow();
                        say(s, "Glowstone Mountain removed: " + glow.undo() + " blocks put back.");
                    }
                    case "reset" -> resetGlow(s, true);
                    default -> EvadeHCF.msg(s, "Glowstone Mountain: " + (glowSpots.isEmpty() ? "not built" : "at " + glowAt + ", " + glowSpots.size() + " glowstone") + " &8(/hcf glowstone build [here] | undo | reset)");
                }
            }
        }
    }
}
