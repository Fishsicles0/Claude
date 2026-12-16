package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.EndPortalFrame;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.*;

/**
 * 1.61.0 builds from the guide (each with an undo log of the exact blocks that were there before):
 * <ul>
 * <li>5 /hcf roadmarkers build|undo: a distance post on both road edges every 250 blocks (edges only, never the road).</li>
 * <li>6 /hcf oremountain build|undo|reset|status: an ore hill in the overworld warzone that refills every 45 minutes.</li>
 * <li>26 /hcf endportals build|undo|status: four End portal shrines, one per quadrant, on unclaimable server land.
 *     Once they're built the spawn End gate points players to them (guide51.end-portals.spawn-gate: false).</li>
 * </ul>
 */
final class Guide51Builds implements Listener {
    private final Guide51 g;
    private final EvadeHCF hcf;
    static final String MARKER_TAG = "hcf_roadmarker", SHRINE_TAG = "hcf_endshrine";
    private final Log markers, ore, shrines;
    private final File oreFile;
    /** "x y z" -> ore material, for the refill. */
    private final Map<String, Material> oreSpots = new LinkedHashMap<>();
    private int[] oreAt; // x y z, or null
    private final List<int[]> shrineAt = new ArrayList<>(); // x y z of each shrine's centre (portal pool)
    private long nextRefill;
    private static final Random RND = new Random();

    Guide51Builds(Guide51 g) {
        this.g = g;
        this.hcf = g.hcf;
        markers = new Log(new File(hcf.getDataFolder(), "roadmarkers.yml"));
        ore = new Log(new File(hcf.getDataFolder(), "oremountain.yml"));
        shrines = new Log(new File(hcf.getDataFolder(), "endshrines.yml"));
        oreFile = new File(hcf.getDataFolder(), "oremountain-spots.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(oreFile);
        for (String s : y.getStringList("spots")) {
            int i = s.lastIndexOf(' ');
            Material m = Material.matchMaterial(s.substring(i + 1));
            if (m != null) oreSpots.put(s.substring(0, i), m);
        }
        List<Integer> a = y.getIntegerList("at");
        if (a.size() == 3) oreAt = new int[]{a.get(0), a.get(1), a.get(2)};
        for (String s : y.getStringList("shrines")) {
            String[] p = s.split(" ");
            shrineAt.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])});
        }
        nextRefill = System.currentTimeMillis() + refillMs();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L * 10, 20L * 10);
    }

    private long refillMs() {
        return g.cfg("ore-mountain.refill-minutes", 45) * 60_000L;
    }

    /** The undo log: world x y z -> block data before we changed it. */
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
                int x = Integer.parseInt(p[1]), y = Integer.parseInt(p[2]), z = Integer.parseInt(p[3]);
                w.getChunkAt(x >> 4, z >> 4);
                w.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData(e.getValue()), false);
                n++;
            }
            before.clear();
            save();
            return n;
        }

        boolean contains(Block b) {
            return before.containsKey(b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ());
        }
    }

    private void saveOre() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> l = new ArrayList<>();
        oreSpots.forEach((k, m) -> l.add(k + " " + m.name()));
        y.set("spots", l);
        if (oreAt != null) y.set("at", List.of(oreAt[0], oreAt[1], oreAt[2]));
        List<String> s = new ArrayList<>();
        for (int[] a : shrineAt) s.add(a[0] + " " + a[1] + " " + a[2]);
        y.set("shrines", s);
        try {
            y.save(oreFile);
        } catch (Exception ex) {
            hcf.getLogger().warning("oremountain-spots.yml: " + ex);
        }
    }

    // ================================================================ commands

    void command(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff only.");
            return;
        }
        String what = a[0].toLowerCase(Locale.ROOT), sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
        switch (what) {
            case "roadmarkers" -> {
                if (sub.equals("build")) buildMarkers(s);
                else if (sub.equals("undo")) {
                    int n = markers.undo();
                    int e = removeTagged(MARKER_TAG);
                    EvadeHCF.msg(s, "Road markers removed: " + n + " blocks put back, " + e + " signs.");
                } else EvadeHCF.msg(s, "Road markers: " + (markers.before.isEmpty() ? "not built" : markers.before.size() + " blocks in") + " &8(/hcf roadmarkers build | undo)");
            }
            case "oremountain" -> {
                switch (sub) {
                    case "build" -> buildOre(s, a);
                    case "undo" -> {
                        oreSpots.clear();
                        oreAt = null;
                        saveOre();
                        removeTagged("hcf_oremountain");
                        EvadeHCF.msg(s, "Ore Mountain removed: " + ore.undo() + " blocks put back.");
                    }
                    case "reset" -> refill(s, true);
                    default -> EvadeHCF.msg(s, "Ore Mountain: " + (oreAt == null ? "not built" : "at " + oreAt[0] + " " + oreAt[1] + " " + oreAt[2] + ", " + oreSpots.size()
                            + " ore blocks, refills every " + g.cfg("ore-mountain.refill-minutes", 45) + " min") + " &8(/hcf oremountain build [x z] | undo | reset)");
                }
            }
            default -> {
                switch (sub) {
                    case "build" -> buildShrines(s);
                    case "undo" -> {
                        shrineAt.clear();
                        saveOre();
                        removeTagged(SHRINE_TAG);
                        EvadeHCF.msg(s, "End portals removed: " + shrines.undo() + " blocks put back. The spawn End gate works again.");
                        if (hcf.spawnPortals != null) hcf.spawnPortals.relabelEnd();
                    }
                    default -> {
                        StringBuilder b = new StringBuilder();
                        for (int[] p : shrineAt) b.append(" &f").append(p[0]).append(", ").append(p[2]);
                        EvadeHCF.msg(s, "End portals: " + (shrineAt.isEmpty() ? "not built" : shrineAt.size() + " at" + b) + " &8(/hcf endportals build | undo)");
                    }
                }
            }
        }
    }

    private int removeTagged(String tag) {
        int n = 0;
        World w = hcf.world();
        if (w == null) return 0;
        for (Entity e : w.getEntities()) if (e.getScoreboardTags().contains(tag)) {
            e.remove();
            n++;
        }
        return n;
    }

    private TextDisplay label(World w, Location at, String text, float scale, String tag) {
        return w.spawn(at, TextDisplay.class, t -> {
            t.addScoreboardTag(tag);
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(150, 12, 0, 0));
            t.setViewRange(0.5f);
            t.setLineWidth(200);
            t.setPersistent(true);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            t.text(EvadeHCF.c(text));
        });
    }

    // ================================================================ 5 road distance markers

    void buildMarkers(CommandSender s) {
        World w = hcf.world();
        if (w == null) return;
        if (!markers.before.isEmpty()) {
            EvadeHCF.bad(s, "Road markers are already in. /hcf roadmarkers undo first.");
            return;
        }
        int f = hcf.shaper.floor(), n = 0, every = g.cfg("road-markers.every", 250);
        String[] dir = {"North", "East", "South", "West"};
        for (int r = 0; r < 4; r++)
            for (int step = every; step <= hcf.borderRadius - 10; step += every) {
                // lamp posts stand on the same edge line every 24 blocks; put the marker halfway between two of them
                int lamp0 = hcf.spawnRadius + 12, k = Math.round((step - lamp0) / 24f), d = step;
                if (Math.abs(step - (lamp0 + 24 * k)) < 6) d = lamp0 + 24 * k + 12;
                for (int o : new int[]{-16, 15}) { // both road edges, where the lamp posts stand, so the road itself stays clear
                    int[] c = RoadWork.at(r, o, d);
                    w.getChunkAt(c[0] >> 4, c[1] >> 4);
                    if (nearShrineOrOre(c[0], c[1], 6)) continue;
                    Block base = w.getBlockAt(c[0], f, c[1]);
                    Material above = w.getBlockAt(c[0], f + 1, c[1]).getType();
                    if (!above.isAir() && above != Material.SHORT_GRASS && above != Material.TALL_GRASS) continue;
                    markers.put(base, Material.POLISHED_BLACKSTONE_BRICKS);
                    markers.put(w.getBlockAt(c[0], f + 1, c[1]), Material.CHISELED_STONE_BRICKS);
                    markers.put(w.getBlockAt(c[0], f + 2, c[1]), Material.POLISHED_BLACKSTONE_BRICK_WALL);
                    markers.put(w.getBlockAt(c[0], f + 3, c[1]), Bukkit.createBlockData("minecraft:red_candle[candles=1,lit=true]"));
                    label(w, new Location(w, c[0] + 0.5, f + 3.6, c[1] + 0.5), "&c&l" + d + "\n&7blocks to spawn\n&8" + dir[r] + " road", 0.9f, MARKER_TAG);
                    n++;
                }
            }
        markers.save();
        EvadeHCF.msg(s, "Placed " + n + " road markers (every " + every + " blocks on both edges of all 4 roads; /hcf roadmarkers undo).");
        hcf.getLogger().info("ROADMARKERS placed " + n);
    }

    // ================================================================ 6 Ore Mountain

    private static final Material[] SHELL = {Material.STONE, Material.STONE, Material.ANDESITE, Material.COBBLESTONE, Material.TUFF};

    private Material ore() {
        int r = RND.nextInt(100);
        return r < 40 ? Material.IRON_ORE : r < 62 ? Material.GOLD_ORE : r < 74 ? Material.DIAMOND_ORE : r < 82 ? Material.EMERALD_ORE
                : r < 92 ? Material.REDSTONE_ORE : Material.LAPIS_ORE;
    }

    private boolean clearSpot(int x, int z, int pad) {
        int road = WorldShaper.HW + pad;
        if (Math.abs(x) <= road || Math.abs(z) <= road) return false;
        if (Math.abs(x) <= hcf.spawnRadius + 20 + pad && Math.abs(z) <= hcf.spawnRadius + 20 + pad) return false;
        if (Math.abs(x) > hcf.warzoneRadius - pad || Math.abs(z) > hcf.warzoneRadius - pad) return false;
        for (int[] b : hcf.roadWork.eventBoxes())
            if (x >= b[0] - pad && x <= b[2] + pad && z >= b[1] - pad && z <= b[3] + pad) return false;
        return true;
    }

    private int ground(World w, int x, int z) {
        return w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
    }

    void buildOre(CommandSender s, String[] a) {
        World w = hcf.world();
        if (w == null) return;
        if (!ore.before.isEmpty()) {
            EvadeHCF.bad(s, "The Ore Mountain is already in. /hcf oremountain undo first.");
            return;
        }
        int bx = 0, bz = 0, by = Integer.MIN_VALUE, R = 12, H = 14;
        if (a.length >= 4) {
            bx = Integer.parseInt(a[2]);
            bz = Integer.parseInt(a[3]);
            w.getChunkAt(bx >> 4, bz >> 4);
            by = ground(w, bx, bz);
        } else {
            int best = Integer.MAX_VALUE;
            for (int r = 150; r <= 270 && by == Integer.MIN_VALUE; r += 20)
                for (int i = 0; i < 24; i++) {
                    double ang = Math.PI / 4 + i * Math.PI / 12; // start in the diagonals, away from the roads
                    int x = (int) Math.round(Math.cos(ang) * r), z = (int) Math.round(Math.sin(ang) * r);
                    if (!clearSpot(x, z, R + 6)) continue;
                    w.getChunkAt(x >> 4, z >> 4);
                    int y = ground(w, x, z), spread = 0;
                    for (int dx = -R; dx <= R; dx += 6)
                        for (int dz = -R; dz <= R; dz += 6) spread = Math.max(spread, Math.abs(ground(w, x + dx, z + dz) - y));
                    if (spread <= 6 && spread < best) {
                        best = spread;
                        bx = x;
                        bz = z;
                        by = y;
                    }
                }
        }
        if (by == Integer.MIN_VALUE) {
            EvadeHCF.bad(s, "No open, flat spot in the warzone. Pick one: /hcf oremountain build <x> <z>");
            return;
        }
        oreSpots.clear();
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > R) continue;
                int x = bx + dx, z = bz + dz;
                int base = ground(w, x, z);
                int top = by + (int) Math.round(H * Math.pow(1 - d / R, 1.25) + RND.nextDouble() * 1.2);
                for (int y = Math.min(base + 1, by + 1); y <= top; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    boolean surface = y >= top - 1 || d > R - 1.5;
                    if (surface && RND.nextInt(100) < 26) {
                        Material m = ore();
                        ore.put(b, m);
                        oreSpots.put(x + " " + y + " " + z, m);
                    } else ore.put(b, SHELL[RND.nextInt(SHELL.length)]);
                }
                // clear plants and snow sitting on top of the old ground inside the hill
                Block over = w.getBlockAt(x, top + 1, z);
                if (!over.getType().isAir() && !over.getType().isSolid()) ore.put(over, Material.AIR);
            }
        ore.save();
        oreAt = new int[]{bx, by, bz};
        saveOre();
        removeTagged("hcf_oremountain");
        label(w, new Location(w, bx + 0.5, by + H + 3.5, bz + 0.5), "&6&l⛏ ORE MOUNTAIN ⛏\n&7Iron, gold, diamond, emerald\n&7Refills every &f"
                + g.cfg("ore-mountain.refill-minutes", 45) + " &7minutes\n&cWarzone: PvP is on", 1.3f, "hcf_oremountain");
        nextRefill = System.currentTimeMillis() + refillMs();
        EvadeHCF.msg(s, "Ore Mountain built at " + bx + " " + by + " " + bz + ": " + oreSpots.size() + " ore blocks (" + ore.before.size() + " blocks logged; /hcf oremountain undo).");
        hcf.getLogger().info("OREMOUNTAIN at " + bx + " " + by + " " + bz + " ores " + oreSpots.size());
    }

    private void tick() {
        if (oreAt != null && System.currentTimeMillis() >= nextRefill) {
            nextRefill = System.currentTimeMillis() + refillMs();
            refill(null, true);
        }
    }

    void refill(CommandSender s, boolean announce) {
        World w = hcf.world();
        if (w == null || oreSpots.isEmpty()) return;
        int n = 0;
        if (!w.isChunkLoaded(oreAt[0] >> 4, oreAt[2] >> 4)) w.getChunkAt(oreAt[0] >> 4, oreAt[2] >> 4);
        for (var e : oreSpots.entrySet()) {
            String[] p = e.getKey().split(" ");
            Block b = w.getBlockAt(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            if (b.getType() != e.getValue()) {
                b.setType(e.getValue(), false);
                n++;
            }
        }
        if (announce && n > 0)
            EvadeHCF.hcfCast(EvadeHCF.c("&6&l⛏ ORE MOUNTAIN &ehas refilled in the warzone at &f" + oreAt[0] + ", " + oreAt[2] + "&e. PvP is on!"));
        if (s != null) EvadeHCF.msg(s, "Ore Mountain refilled: " + n + " blocks.");
    }

    boolean isOreSpot(Block b) {
        return oreAt != null && b.getWorld() == hcf.world() && oreSpots.containsKey(b.getX() + " " + b.getY() + " " + b.getZ());
    }

    /** The warzone is no-build, but the Ore Mountain's ore blocks may be mined (by hand, when they're ore). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMineOre(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!isOreSpot(b) || b.getType() != oreSpots.get(b.getX() + " " + b.getY() + " " + b.getZ())) return;
        if (hcf.inSafezone(b.getLocation())) return;
        e.setCancelled(false);
    }

    // ================================================================ 26 End portal shrines

    private static final int SHRINE_R = 6;

    private boolean nearShrineOrOre(int x, int z, int pad) {
        for (int[] p : shrineAt) if (Math.abs(x - p[0]) <= SHRINE_R + pad && Math.abs(z - p[2]) <= SHRINE_R + pad) return true;
        return oreAt != null && Math.abs(x - oreAt[0]) <= 14 + pad && Math.abs(z - oreAt[2]) <= 14 + pad;
    }

    boolean shrinesBuilt() {
        return !shrineAt.isEmpty();
    }

    /** The spawn End gate stays open until the shrines exist, then only if guide51.end-portals.spawn-gate is true. */
    boolean spawnEndClosed() {
        return shrinesBuilt() && !hcf.getConfig().getBoolean("guide51.end-portals.spawn-gate", false);
    }

    String shrineList() {
        StringBuilder b = new StringBuilder();
        for (int[] p : shrineAt) b.append(b.length() > 0 ? ", " : "").append(p[0]).append(" ").append(p[2]);
        return b.toString();
    }

    void buildShrines(CommandSender s) {
        World w = hcf.world();
        if (w == null) return;
        if (!shrines.before.isEmpty()) {
            EvadeHCF.bad(s, "The End portals are already in. /hcf endportals undo first.");
            return;
        }
        int dist = g.cfg("end-portals.distance", 350);
        dist = Math.min(dist, hcf.borderRadius - 40);
        shrineAt.clear();
        for (int[] q : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            int cx = q[0] * dist, cz = q[1] * dist;
            // slide along the diagonal if an event site or a claim is in the way
            for (int step = 0; step < 8; step++) {
                if (clearShrine(cx, cz)) break;
                cx += q[0] * 24;
                cz += q[1] * 24;
            }
            w.getChunkAt(cx >> 4, cz >> 4);
            int y = ground(w, cx, cz);
            build(w, cx, y, cz);
            shrineAt.add(new int[]{cx, y + 1, cz});
        }
        shrines.save();
        saveOre();
        EvadeHCF.msg(s, "Built 4 End portals at " + shrineList() + " (" + shrines.before.size() + " blocks logged; /hcf endportals undo). "
                + (spawnEndClosed() ? "The spawn End gate now points players to them." : "The spawn End gate stays open (guide51.end-portals.spawn-gate)."));
        hcf.getLogger().info("ENDPORTALS " + shrineList());
        if (hcf.spawnPortals != null) hcf.spawnPortals.relabelEnd();
    }

    private boolean clearShrine(int x, int z) {
        for (int[] b : hcf.roadWork.eventBoxes()) if (x >= b[0] - 12 && x <= b[2] + 12 && z >= b[1] - 12 && z <= b[3] + 12) return false;
        for (Team t : hcf.teams.values()) for (Team.Claim c : t.claims) if (c.near(new Team.Claim(x - 20, z - 20, x + 20, z + 20), 0)) return false;
        return !hcf.shaper.onRoad(x, z);
    }

    private void build(World w, int cx, int gy, int cz) {
        int R = SHRINE_R, fy = gy; // floor level = the ground under the middle
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++) {
                int x = cx + dx, z = cz + dz;
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > R + 0.5) continue;
                // fill under the floor down to the ground, clear 8 above it
                for (int y = ground(w, x, z) + 1; y < fy; y++) shrines.put(w.getBlockAt(x, y, z), Material.END_STONE);
                Material floor = d > R - 0.6 ? Material.PURPUR_BLOCK : (Math.abs(dx) + Math.abs(dz)) % 4 == 0 ? Material.PURPUR_PILLAR : Material.END_STONE_BRICKS;
                shrines.put(w.getBlockAt(x, fy, z), floor);
                for (int y = fy + 1; y <= fy + 8; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (!b.getType().isAir()) shrines.put(b, Material.AIR);
                }
            }
        // the 3x3 portal pool ringed by 12 frames with eyes, level with the floor
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                boolean inner = Math.abs(dx) <= 1 && Math.abs(dz) <= 1, corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                Block b = w.getBlockAt(cx + dx, fy, cz + dz);
                if (inner) {
                    shrines.put(w.getBlockAt(cx + dx, fy - 1, cz + dz), Material.OBSIDIAN);
                    shrines.put(b, Material.END_PORTAL);
                } else if (corner) shrines.put(b, Material.PURPUR_PILLAR);
                else {
                    BlockFace face = dx == -2 ? BlockFace.EAST : dx == 2 ? BlockFace.WEST : dz == -2 ? BlockFace.SOUTH : BlockFace.NORTH;
                    EndPortalFrame fr = (EndPortalFrame) Material.END_PORTAL_FRAME.createBlockData();
                    fr.setFacing(face);
                    fr.setEye(true);
                    shrines.put(b, fr);
                }
            }
        // four purpur pillars with end rods, at the edge on the diagonals (around the pool, not in the walkway)
        for (int[] c : new int[][]{{4, 4}, {4, -4}, {-4, 4}, {-4, -4}}) {
            for (int y = fy + 1; y <= fy + 4; y++) shrines.put(w.getBlockAt(cx + c[0], y, cz + c[1]), Material.PURPUR_PILLAR);
            shrines.put(w.getBlockAt(cx + c[0], fy + 5, cz + c[1]), Material.END_ROD);
        }
        label(w, new Location(w, cx + 0.5, fy + 4.2, cz + 0.5), "&5&l✦ THE END ✦\n&7Step into the portal\n&8Server land: no claims, PvP on", 1.1f, SHRINE_TAG);
    }

    /** No claims within 24 blocks of a shrine (it's server land). */
    String claimProblem(Team.Claim cl) {
        for (int[] p : shrineAt)
            if (cl.near(new Team.Claim(p[0], p[2], p[0], p[2]), SHRINE_R + 18)) return "Too close to the End portal at " + p[0] + ", " + p[2] + " (it's server land).";
        return null;
    }

    private boolean inShrine(Block b) {
        for (int[] p : shrineAt)
            if (Math.abs(b.getX() - p[0]) <= SHRINE_R + 1 && Math.abs(b.getZ() - p[2]) <= SHRINE_R + 1 && b.getY() >= p[1] - 4 && b.getY() <= p[1] + 9) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShrineBreak(BlockBreakEvent e) {
        if ((inShrine(e.getBlock()) || markers.contains(e.getBlock())) && !builder(e.getPlayer())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "That's server land.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShrinePlace(BlockPlaceEvent e) {
        if (inShrine(e.getBlock()) && !builder(e.getPlayer())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "No building at the End portals (no portal traps).");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShrineBucket(PlayerBucketEmptyEvent e) {
        if (inShrine(e.getBlock()) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    private static boolean builder(Player p) {
        return EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE;
    }

    /** Tagged players can't jump into a shrine's portal (same rule as the spawn gates). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShrinePortal(PlayerPortalEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.END_PORTAL || e.getFrom().getWorld() != hcf.world() || shrineAt.isEmpty()) return;
        if (!inShrine(e.getFrom().getBlock())) return;
        if (hcf.tagged(e.getPlayer())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "Not while you're in combat.");
        }
    }
}
