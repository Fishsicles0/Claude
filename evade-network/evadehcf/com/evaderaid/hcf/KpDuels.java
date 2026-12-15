package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.time.LocalDate;
import java.util.*;

/**
 * Practice duels, in the style of the big 1.8 practice servers (Kohi, Minemen, Hypixel Duels, ArenaPvP):
 * eleven kits written item by item, unranked and ranked queues with a per-kit ELO (placements, same-IP block,
 * a daily cap per pair), per-mode time limits, best-of rounds, a shrinking border in Classic and OP, a fight
 * summary with clickable final inventories, a rematch button and spectating. Free for everyone, nothing to buy.
 */
final class KpDuels implements Listener {

    // ---------------------------------------------------------------- kits

    /**
     * limit: seconds for the whole match (Sumo: per round). pearl: ender pearl cooldown in seconds.
     * border: the arena border closes in after 2 minutes.
     */
    record DKit(String id, String name, Material icon, String about, int limit, int pearl, boolean border) {}

    static final Map<String, DKit> KITS = new LinkedHashMap<>();
    /** Free-for-all kits (the duel kit with the same id) and their names. */
    static final Map<String, String> FFA_KITS = new LinkedHashMap<>();

    static {
        for (DKit k : new DKit[]{
                new DKit("nodebuff", "&d&lNoDebuff", Material.SPLASH_POTION,
                        "Diamond Prot II (Feather Falling IV boots), Sharp II + Fire Aspect I sword, 16 pearls, 4 Speed II, Fire Res, 28 Healing II.", 900, 16, false),
                new DKit("debuff", "&5&lDebuff", Material.FERMENTED_SPIDER_EYE,
                        "NoDebuff plus 2 Slowness and 2 Poison splashes, 24 Healing II.", 900, 16, false),
                new DKit("soup", "&6&lSoup", Material.MUSHROOM_STEW,
                        "Iron Prot I, Sharp I diamond sword, Speed I, 35 stews. Right-click a stew to heal 3.5 hearts.", 900, 16, false),
                new DKit("gapple", "&e&lGapple", Material.GOLDEN_APPLE,
                        "Two sets of Prot IV diamond, Sharp V + Fire Aspect II, 64 golden apples, Strength I and Speed II.", 900, 16, false),
                new DKit("combo", "&c&lCombo", Material.PUFFERFISH,
                        "Two sets of Prot IV diamond, Sharp II, 64 golden apples, 2 Strength I + Speed II brews, 5 pearls. Hits land every 2 ticks.", 900, 10, false),
                new DKit("diamond", "&b&lDiamond", Material.DIAMOND_SWORD,
                        "Plain diamond armour and sword, rod, bow, 8 arrows, 8 golden apples.", 600, 16, false),
                new DKit("classic", "&f&lClassic", Material.IRON_SWORD,
                        "Iron armour and sword, rod, bow, 5 arrows. The border closes in after 2 minutes.", 480, 16, true),
                new DKit("op", "&4&lOP", Material.NETHERITE_SWORD,
                        "Prot III/IV diamond, Sharp V, Power IV bow, rod, flint and steel, 6 golden apples, 2 Speed II and 2 Regen II splashes. Border after 2 minutes.", 480, 16, true),
                new DKit("builduhc", "&6&lBuild UHC", Material.COBBLESTONE,
                        "Prot II diamond, Sharp III sword, Power III bow, rod, 6 golden apples, cobble and planks to build with. Border after 2 minutes.", 600, 16, true),
                new DKit("finaluhc", "&e&lFinal UHC", Material.GOLDEN_APPLE,
                        "End-game UHC: Prot III diamond with a spare set, Sharp IV sword, Power IV bow, rod, 12 golden apples, cobble and planks. Border after 2 minutes.", 720, 16, true),
                new DKit("archer", "&a&lArcher", Material.BOW,
                        "Chainmail armour, Punch I + Infinity bow, 1 arrow, 1 pearl. Bows only, melee does nothing.", 480, 16, false),
                new DKit("boxing", "&e&lBoxing", Material.DIAMOND_CHESTPLATE,
                        "A diamond sword that does no damage and Speed II. First to 100 hits, or 50 ahead, wins.", 600, 16, false),
                new DKit("hcf", "&c&lHCF", Material.DIAMOND_CHESTPLATE,
                        "The HCF map kit: Prot I Unbreaking I diamond, Sharp I sword, 16 pearls, Speed II, Fire Res, Healing II splashes.", 900, 16, false),
                new DKit("linesumo", "&b&l1-Line Sumo", Material.END_ROD,
                        "Sumo on a one-block-wide bridge: no items, no damage, knock them off. 2 minutes a round.", 120, 16, false),
                new DKit("sumo", "&9&lSumo", Material.LEAD,
                        "No items, no damage. Knock them off the platform. Ranked is best of 3; 2 minutes a round.", 120, 16, false),
                // Bridge, Bed Fight, Fireball Fight, MLG Rush, Pearl Fight, Stick Fight and Spleef were removed (John, 2026-12-14)
        })
            KITS.put(k.id, k);
        for (String[] f : new String[][]{{"nodebuff", "&d&lNoDebuff FFA"}, {"soup", "&6&lSoup FFA"}, {"gapple", "&e&lGapple FFA"}, {"sumo", "&9&lSumo FFA"}})
            FFA_KITS.put(f[0], f[1]);
    }
    /** Modes where you place blocks; where beds matter; where you respawn instead of losing the round; per-round timers. */
    static final Set<String> BUILD = Set.of("bridge", "bedfight", "fireball_fight", "mlg_rush", "pearl_fight", "stick_fight", "builduhc", "finaluhc");
    static final Set<String> BEDS = Set.of("bedfight", "fireball_fight", "mlg_rush");
    static final Set<String> RESPAWN = Set.of("bridge", "bedfight", "fireball_fight", "mlg_rush");
    static final Set<String> ROUNDS = Set.of("sumo", "linesumo", "pearl_fight", "stick_fight", "spleef");
    /** Modes where hits do no damage, only knockback. */
    static final Set<String> NO_DAMAGE = Set.of("boxing", "sumo", "linesumo", "mlg_rush", "pearl_fight", "stick_fight");

    /** Wins needed for each mode: goals in Bridge, bed breaks in MLG Rush, rounds elsewhere. */
    static int needFor(String kit, boolean ranked, int bestOf) {
        return switch (kit) {
            case "bridge", "mlg_rush" -> 5;
            case "pearl_fight", "stick_fight" -> 3;
            case "spleef" -> 2;
            case "sumo", "linesumo" -> ranked ? 2 : Math.max(1, (bestOf + 1) / 2);
            default -> Math.max(1, (bestOf + 1) / 2);
        };
    }

    private final EvadeHCF hcf;
    final KitPvp kp;
    final World world;
    private final YamlConfiguration data;

    KpDuels(EvadeHCF hcf, KitPvp kp, World world) {
        this.hcf = hcf;
        this.kp = kp;
        this.world = world;
        this.data = kp.statsFile();
    }

    // ---------------------------------------------------------------- arenas

    /** The old hand-built row (fallback only, if the schematic arenas can't be pasted). */
    static final int AY = 200, AR = 20;
    /** The schematic arenas: a grid high over KitPvP (paste point y 280), away from the spawn island. Bump ARENAS_V to repaste. */
    static final int ARENA_Y = 280, ARENAS_V = 2;
    static final String[][] DESIGNS = {
            {"ruins", "2"}, {"nether_keep", "2"}, {"frost", "2"}, {"desert_temple", "2"}, {"end_island", "2"}, {"harbour", "2"},
            {"canyon", "2"}, {"cherry_woods", "2"}, {"badlands", "2"},
            {"sumo_classic", "2"}, {"sumo_ring", "2"}, {"sumo_pagoda", "2"},
            {"bridge_classic", "1"}, {"bridge_sandstone", "1"}, {"sky_islands", "2"}, {"rush_lane", "1"}, {"spleef_bowl", "1"},
            {"ffa_colosseum", "1"}, {"ffa_sumo", "1"}};
    /** Modes a design takes on top of the ones in its .json. */
    static final Map<String, Set<String>> EXTRA_MODES = Map.of("sky_islands", Set.of("pearl_fight", "stick_fight"));
    static final int[] GRID = {-240, -140, -40, 60, 160, 260};
    /** The second wing (same grid, y 200): big schematic maps first, then DuelArenaForge's courts. Bump WING2_V to rebuild it. */
    static final int ARENA_Y2 = 200, WING2_V = 1;
    static final String[][] DESIGNS2 = {{"riverlands", "2"}, {"snowpeaks", "2"}};

    /**
     * spawns: {dx, dy, dz, yaw} from the paste point (arena centre, first air above the floor). lose: fall below cy + lose
     * and you're out. half / halfZ: half the arena's width along x and z (border and clean-up). build: how high above the
     * floor blocks may go. marks: red goal min/max, blue goal min/max, red cage min/max, blue cage min/max (offsets, or null).
     */
    record Arena(int id, String name, Set<String> modes, int cx, int cy, int cz, double[][] spawns, int lose, int half, int halfZ, int build, int[][] marks) {
        boolean inBox(Location l, int[] min, int[] max) {
            if (min == null || max == null) return false;
            int x = l.getBlockX() - cx, y = l.getBlockY() - cy, z = l.getBlockZ() - cz;
            return x >= min[0] && x <= max[0] && y >= min[1] && y <= max[1] && z >= min[2] && z <= max[2];
        }

        boolean inside(Block b) {
            return Math.abs(b.getX() - cx) <= half && Math.abs(b.getZ() - cz) <= halfZ && b.getY() > cy + lose && b.getY() <= cy + build;
        }

        Location spawn(World w, int i) {
            return at(w, spawns[i]);
        }

        boolean sumo() {
            return modes.contains("sumo");
        }

        private Location at(World w, double[] s) {
            return new Location(w, cx + s[0] + 0.5, cy + s[1], cz + s[2] + 0.5, (float) s[3], 0);
        }

        Location spawnA(World w) {
            return at(w, spawns[0]);
        }

        Location spawnB(World w) {
            return at(w, spawns[1]);
        }

        String pretty() {
            StringBuilder sb = new StringBuilder();
            for (String part : name.split("_")) sb.append(sb.length() > 0 ? " " : "").append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            return sb.toString();
        }
    }

    private final List<Arena> arenas = new ArrayList<>();
    final Set<Integer> busy = new HashSet<>();
    /** Party vs party fights (set by KitPvp after construction). */
    PartyFights parties;
    PracticeTournament cup;
    BotDuels bots;
    KpLms lms;
    CustomKits custom;

    void load() {
        loadArenas();
        if (arenas.isEmpty()) {
            // fallback: the old hand-built row east of the Agora map
            Set<String> pot = new HashSet<>(KITS.keySet());
            pot.remove("sumo");
            for (int i = 0; i < 6; i++)
                arenas.add(new Arena(i, "arena_" + (i + 1), pot, 285, AY + 1, -270 + i * 60, new double[][]{{-15, 0, 0, -90}, {15, 0, 0, 90}}, -4, AR, AR, 8, new int[8][]));
            for (int i = 0; i < 3; i++)
                arenas.add(new Arena(6 + i, "sumo_" + (i + 1), Set.of("sumo"), 285, AY + 1, 90 + i * 60, new double[][]{{-3, 0, 0, -90}, {3, 0, 0, 90}}, -2, 7, 7, 8, new int[8][]));
            if (data.getInt("duels.arenas-built", 0) < 2) {
                for (Arena a : arenas) build(a);
                data.set("duels.arenas-built", 2);
                kp.save();
            }
            hcf.getLogger().warning("Duels: using the fallback arenas (" + arenas.size() + ").");
        }
        // the old "Classic" kit was really plain diamond: its ratings move to the Diamond ladder (once)
        if (!data.getBoolean("duels.migrated-diamond", false)) {
            var sec = data.getConfigurationSection("players");
            int moved = 0;
            if (sec != null) for (String u : sec.getKeys(false)) {
                var old = sec.getConfigurationSection(u + ".duels.classic");
                if (old == null || sec.contains(u + ".duels.diamond")) continue;
                for (String k : old.getKeys(false)) sec.set(u + ".duels.diamond." + k, old.get(k));
                sec.set(u + ".duels.classic", null);
                moved++;
            }
            data.set("duels.migrated-diamond", true);
            kp.save();
            hcf.getLogger().info("Duels: moved " + moved + " Classic ratings to the Diamond ladder.");
        }
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    /** Reads every design's .json from the jar, lays the copies out on the grid and pastes them (once per ARENAS_V). */
    /** 1-Line Sumo: four one-block-wide bridges east of the arena grid, built once in code (no schematic needed). */
    static final int LINE_V = 1, LINE_LEN = 8;

    private void lineArenas(int id) {
        boolean build = data.getInt("duels.line-v", 0) < LINE_V;
        int x = GRID[GRID.length - 1] + 45; // inside the KitPvP border (x up to 321), clear of the 260 column
        for (int i = 0; i < 4; i++) {
            int z = GRID[0] + i * 40;
            Arena a = new Arena(id + i, "line_" + (i + 1), Set.of("linesumo"), x, ARENA_Y, z,
                    new double[][]{{-(LINE_LEN - 2), 0, 0, -90}, {LINE_LEN - 2, 0, 0, 90}}, -2, LINE_LEN + 2, 3, 6, new int[8][]);
            if (build) {
                for (int dx = -LINE_LEN - 2; dx <= LINE_LEN + 2; dx++)
                    for (int dz = -3; dz <= 3; dz++)
                        for (int dy = -6; dy <= 8; dy++) world.getBlockAt(x + dx, ARENA_Y + dy, z + dz).setType(Material.AIR, false);
                for (int dx = -LINE_LEN; dx <= LINE_LEN; dx++)
                    world.getBlockAt(x + dx, ARENA_Y - 1, z).setType(dx == 0 ? Material.RED_CONCRETE : Math.abs(dx) >= LINE_LEN - 1 ? Material.BLACK_CONCRETE : Material.QUARTZ_BLOCK, false);
                world.getBlockAt(x, ARENA_Y - 2, z).setType(Material.SEA_LANTERN, false);
            }
            arenas.add(a);
        }
        if (build) {
            data.set("duels.line-v", LINE_V);
            kp.save();
            hcf.getLogger().info("Duels: built 4 1-Line Sumo bridges at x " + x + ", y " + ARENA_Y + ".");
        }
    }

    private void loadArenas() {
        List<int[]> cells = new ArrayList<>();
        for (int x : GRID)
            for (int z : GRID)
                if (!((x == -40 || x == 60) && (z == -40 || z == 60))) cells.add(new int[]{x, z}); // the middle 4 stay empty, over the spawn island
        boolean paste = data.getInt("duels.arenas-v", 0) < ARENAS_V;
        int id = lay(DESIGNS, cells, ARENA_Y, paste, 0);
        int ok = laidOk;
        if (!paste && data.getInt("duels.scrub-v", 0) < 2) { // a tidy pass over arenas pasted before the rules grew
            for (Arena a : arenas) scrub(a);
            data.set("duels.scrub-v", 2);
            kp.save();
        }
        if (paste) data.set("duels.scrub-v", 2);
        if (paste && !arenas.isEmpty()) {
            data.set("duels.arenas-v", ARENAS_V);
            kp.save();
            hcf.getLogger().info("Duels: pasted " + ok + " schematic arenas at y " + ARENA_Y + ".");
            clearOldRow();
        }
        // the second wing, 80 blocks under the first: two big hill maps, then the Evade-built courts
        boolean paste2 = data.getInt("duels.wing2-v", 0) < WING2_V;
        id = lay(DESIGNS2, cells, ARENA_Y2, paste2, id);
        int ok2 = laidOk, cell2 = laidCells;
        for (String name : DuelArenaForge.DESIGNS)
            for (int c = 0; c < 2 && cell2 < cells.size(); c++) {
                int[] at = cells.get(cell2++);
                Arena a = DuelArenaForge.arena(id++, name, at[0], ARENA_Y2, at[1]);
                if (paste2) {
                    try {
                        DuelArenaForge.build(world, name, a.cx, a.cy, a.cz);
                        ok2++;
                    } catch (Throwable ex) {
                        hcf.getLogger().warning("Duels: couldn't build " + name + ": " + ex);
                        continue;
                    }
                }
                arenas.add(a);
            }
        if (paste2) {
            data.set("duels.wing2-v", WING2_V);
            kp.save();
            hcf.getLogger().info("Duels: built the second arena wing at y " + ARENA_Y2 + " (" + ok2 + " arenas).");
        }
        lineArenas(id);
        hcf.getLogger().info("Duels: " + arenas.size() + " arenas ready (" + (DESIGNS.length + DESIGNS2.length + DuelArenaForge.DESIGNS.length) + " designs), " + KITS.size() + " kits (" + RANKED_KITS.stream().filter(KITS::containsKey).count() + " ranked).");
    }

    private int laidOk, laidCells;

    /** Lays each design's copies out on the cells at height y (pasting them when paste is set); returns the next arena id. */
    private int lay(String[][] designs, List<int[]> cells, int y, boolean paste, int id) {
        int ok = 0, cell = 0;
        for (String[] d : designs) {
            String name = d[0];
            YamlConfiguration j; // JSON is valid YAML, so Bukkit reads it as it is
            try (var in = hcf.getResource("arenas/" + name + ".json")) {
                if (in == null) {
                    hcf.getLogger().warning("Duels: arenas/" + name + ".json is missing from the jar.");
                    continue;
                }
                j = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            } catch (Throwable ex) {
                hcf.getLogger().warning("Duels: couldn't read " + name + ".json: " + ex);
                continue;
            }
            Set<String> modes = new HashSet<>(j.getStringList("modes"));
            modes.addAll(EXTRA_MODES.getOrDefault(name, Set.of()));
            if (modes.contains("classic")) { modes.add("builduhc"); modes.add("finaluhc"); } // the open field maps suit UHC fights
            List<?> sp = j.getList("spawns", List.of());
            if (sp.size() < 2) continue;
            double[][] spawns = new double[sp.size()][];
            for (int i = 0; i < sp.size(); i++) {
                Map<?, ?> o = (Map<?, ?>) sp.get(i);
                List<?> off = (List<?>) o.get("offset");
                spawns[i] = new double[]{((Number) off.get(0)).doubleValue(), ((Number) off.get(1)).doubleValue(), ((Number) off.get(2)).doubleValue(),
                        ((Number) o.get("yaw")).doubleValue()};
            }
            int lose = j.contains("lose_below_offset") ? j.getInt("lose_below_offset") : j.contains("void_y_offset") ? j.getInt("void_y_offset") + 1 : -4;
            List<?> size = j.getList("size", List.of(41));
            int half = ((Number) size.get(0)).intValue() / 2, halfZ = size.size() > 2 ? ((Number) size.get(2)).intValue() / 2 : half;
            int build = j.getInt("build_limit_above_floor", 0) > 0 ? j.getInt("build_limit_above_floor") : 10;
            int[][] marks = new int[8][];
            String[] mk = {"red.goal_min", "red.goal_max", "blue.goal_min", "blue.goal_max", "red.cage_min", "red.cage_max", "blue.cage_min", "blue.cage_max"};
            for (int i = 0; i < mk.length; i++) {
                List<?> v = j.getList("teams." + mk[i]);
                if (v != null && v.size() >= 3) marks[i] = new int[]{((Number) v.get(0)).intValue(), ((Number) v.get(1)).intValue(), ((Number) v.get(2)).intValue()};
            }
            int copies = Integer.parseInt(d[1]);
            for (int c = 0; c < copies && cell < cells.size(); c++) {
                int[] at = cells.get(cell++);
                Arena a = new Arena(id++, name, modes, at[0], y, at[1], spawns, lose, half, halfZ, build, marks);
                if (paste) {
                    if (SpawnPaste.paste(hcf, world, "arenas/" + name + ".schem", a.cx, a.cy, a.cz, null) == null) continue;
                    scrub(a);
                    ok++;
                }
                arenas.add(a);
            }
        }
        laidOk = ok;
        laidCells = cell;
        return id;
    }

    /** House palette: no red nether brick (plain nether brick instead) and no podzol floors (coarse dirt). */
    private static final Map<Material, Material> SWAP = Map.of(
            Material.RED_NETHER_BRICKS, Material.NETHER_BRICKS, Material.RED_NETHER_BRICK_STAIRS, Material.NETHER_BRICK_STAIRS,
            Material.RED_NETHER_BRICK_SLAB, Material.NETHER_BRICK_SLAB, Material.RED_NETHER_BRICK_WALL, Material.NETHER_BRICK_WALL,
            Material.PODZOL, Material.COARSE_DIRT, Material.SHORT_GRASS, Material.AIR, Material.FERN, Material.AIR);

    private void scrub(Arena a) {
        int n = 0;
        for (int x = a.cx - a.half - 1; x <= a.cx + a.half + 1; x++)
            for (int z = a.cz - a.halfZ - 1; z <= a.cz + a.halfZ + 1; z++)
                for (int y = a.cy - 16; y <= a.cy + 48; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    Material to = SWAP.get(b.getType());
                    // plants and leaf bushes on the fighting floor block hits and the view; tree tops stay
                    if (to == null && y <= a.cy + 2 && (Tag.LEAVES.isTagged(b.getType()) || Tag.FLOWERS.isTagged(b.getType()) || Tag.SAPLINGS.isTagged(b.getType())
                            || b.getType() == Material.TALL_GRASS || b.getType() == Material.LARGE_FERN))
                        to = Material.AIR;
                    if (to == null) continue;
                    if (to.isAir() || !(b.getBlockData() instanceof org.bukkit.block.data.Directional || b.getBlockData() instanceof org.bukkit.block.data.type.Slab
                            || b.getBlockData() instanceof org.bukkit.block.data.type.Wall)) b.setType(to, false);
                    else b.setBlockData(Bukkit.createBlockData(b.getBlockData().getAsString().replace("red_nether_brick", "nether_brick")), false);
                    n++;
                }
        if (n > 0) hcf.getLogger().info("Duels: " + a.name() + " palette tidied (" + n + " blocks).");
    }

    /** Takes down the old hand-built row at x 285 once the schematic arenas are in. */
    private void clearOldRow() {
        if (data.getBoolean("duels.old-row-cleared", false)) return;
        int n = 0;
        for (int x = 263; x <= 307; x++)
            for (int z = -292; z <= 232; z++)
                for (int y = AY - 2; y <= AY + 26; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    if (!b.getType().isAir()) {
                        b.setType(Material.AIR, false);
                        n++;
                    }
                }
        data.set("duels.old-row-cleared", true);
        kp.save();
        hcf.getLogger().info("Duels: cleared the old arena row (" + n + " blocks).");
    }

    private void set(int x, int y, int z, Material m) {
        world.getBlockAt(x, y, z).setType(m, false);
    }

    /** Fallback arena: a 41x41 walled pit (or a sumo disc). */
    private void build(Arena a) {
        int fy = a.cy - 1;
        if (a.sumo()) {
            for (int x = -6; x <= 6; x++)
                for (int z = -6; z <= 6; z++) {
                    double d = Math.hypot(x, z);
                    if (d > 5.6) continue;
                    set(a.cx + x, fy, a.cz + z, d > 4.6 ? Material.BLACK_CONCRETE : d > 3.4 || x == 0 && z == 0 ? Material.RED_CONCRETE : Material.WHITE_CONCRETE);
                    set(a.cx + x, fy - 1, a.cz + z, Material.STONE_BRICKS);
                }
            return;
        }
        int r = AR;
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                boolean wall = Math.abs(x) == r || Math.abs(z) == r;
                Material floor = (x % 8 == 0 && z % 8 == 0) ? Material.GLOWSTONE : (Math.abs(x) + Math.abs(z)) % 6 == 0 ? Material.RED_NETHER_BRICKS
                        : (x + z) % 2 == 0 ? Material.STONE_BRICKS : Material.POLISHED_ANDESITE;
                set(a.cx + x, fy, a.cz + z, wall ? Material.STONE_BRICKS : floor);
                set(a.cx + x, fy - 1, a.cz + z, Material.STONE_BRICKS);
                if (wall) {
                    for (int y = fy + 1; y <= fy + 4; y++) set(a.cx + x, y, a.cz + z, y == fy + 4 ? Material.RED_NETHER_BRICKS : Material.STONE_BRICKS);
                    for (int y = fy + 5; y <= fy + 25; y++) set(a.cx + x, y, a.cz + z, Material.BARRIER);
                }
            }
    }

    Arena freeArena(String kit) {
        List<Arena> free = new ArrayList<>();
        for (Arena a : arenas) if (a.modes().contains(kit) && !busy.contains(a.id)) free.add(a);
        return free.isEmpty() ? null : free.get(new Random().nextInt(free.size()));
    }

    /** Fire from OP's flint and steel, and anything else left lying in the arena. */
    void clean(Arena a) {
        int r = a.half(), rz = a.halfZ();
        for (int x = a.cx - r; x <= a.cx + r; x++)
            for (int z = a.cz - rz; z <= a.cz + rz; z++)
                for (int y = a.cy; y <= a.cy + 8; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    Material bt = b.getType();
                    if (bt == Material.FIRE || bt == Material.WATER || bt == Material.LAVA) b.setType(Material.AIR, false); // O78: poured liquids too
                }
        for (var e : world.getNearbyEntities(new Location(world, a.cx + 0.5, a.cy + 8, a.cz + 0.5), r + 2, 20, rz + 2))
            if (e instanceof org.bukkit.entity.Item || e instanceof org.bukkit.entity.AbstractArrow || e instanceof ThrownPotion || e instanceof org.bukkit.entity.ExperienceOrb
                    || e instanceof org.bukkit.entity.Fireball || e instanceof EnderPearl)
                e.remove();
    }

    // ---------------------------------------------------------------- matches

    final class Match {
        final DKit kit;
        final boolean ranked;
        final Player a, b;
        final Arena arena;
        final int need; // round wins needed
        /** Runs with the winner when the match ends (the HCF Gulag). */
        java.util.function.Consumer<Player> after;
        int countdown = 4, seconds, roundSeconds, round = 1;
        boolean over, between;
        final Map<UUID, Integer> hits = new HashMap<>(), pots = new HashMap<>(), combo = new HashMap<>(), bestCombo = new HashMap<>(), score = new HashMap<>();
        final Map<UUID, Double> potHits = new HashMap<>();
        final Set<UUID> spectators = new HashSet<>(), dying = new HashSet<>();
        /** Blocks the fighters placed (the only ones they may break, apart from beds and Spleef snow). */
        final Set<Block> placed = new HashSet<>();
        boolean bedA = true, bedB = true;

        /** P58: the custom kit code for this unranked match, or null. */
        String custom;

        Match(DKit kit, boolean ranked, Player a, Player b, Arena arena, int need) {
            this.kit = kit;
            this.ranked = ranked;
            this.a = a;
            this.b = b;
            this.arena = arena;
            this.need = need;
        }

        Player other(Player p) {
            return p.getUniqueId().equals(a.getUniqueId()) ? b : a;
        }

        boolean live() {
            return !over && !between && countdown <= 0;
        }
    }

    private final Map<UUID, Match> matchOf = new HashMap<>();
    /** The duel HUD, countdown rings and win fireworks (set by KitPvp). */
    DuelFlair flair;

    /** Every 1v1 match running now (countdown, fight or the few seconds after). */
    java.util.Collection<Match> matches() {
        return new HashSet<>(matchOf.values());
    }

    /** Self-test: every second-wing arena is in, and each spawn stands on a floor with room to breathe; null when fine. */
    String wing2Problem() {
        Set<String> want = new HashSet<>(List.of(DuelArenaForge.DESIGNS));
        want.add("snowpeaks");
        want.add("riverlands");
        int forge = 0;
        for (Arena a : arenas) {
            if (a.cy() != ARENA_Y2) continue;
            want.remove(a.name());
            if (!List.of(DuelArenaForge.DESIGNS).contains(a.name())) continue;
            forge++;
            for (int i = 0; i < 2; i++) {
                Location s = a.spawn(world, i);
                if (!s.getChunk().isLoaded()) s.getChunk().load();
                if (!s.clone().add(0, -1, 0).getBlock().getType().isSolid() || s.getBlock().getType().isSolid() || s.clone().add(0, 1, 0).getBlock().getType().isSolid())
                    return a.name() + " spawn " + (i + 1) + " is blocked or floating at " + s.getBlockX() + "," + s.getBlockY() + "," + s.getBlockZ();
            }
        }
        if (!want.isEmpty()) return "missing " + want;
        return forge == DuelArenaForge.DESIGNS.length * 2 ? null : forge + " Evade courts (want " + DuelArenaForge.DESIGNS.length * 2 + ")";
    }

    int fighters() {
        return matchOf.size();
    }

    int queuedPlayers() {
        Set<UUID> u = new HashSet<>();
        for (Q q : queue.values()) u.add(q.u());
        return u.size();
    }
    private final Map<UUID, Match> watching = new HashMap<>();

    /** In a match or spectating: the rest of KitPvP leaves these players alone. */
    boolean busy(Player p) {
        return matchOf.containsKey(p.getUniqueId()) || watching.containsKey(p.getUniqueId()) || ffa.containsKey(p.getUniqueId()) || parties != null && parties.fighting(p) || bots != null && bots.fighting(p) || lms != null && lms.in(p);
    }

    // ---------------------------------------------------------------- free-for-all

    /** player -> FFA kit; spawn protection until; last hit on a player (by whom, when). */
    private final Map<UUID, String> ffa = new HashMap<>();
    private final Map<UUID, Long> ffaSafe = new HashMap<>();
    private final Map<UUID, Map.Entry<UUID, Long>> lastHit = new HashMap<>();
    private final Set<UUID> ffaDying = new HashSet<>();

    private Arena ffaArena(String kit) {
        String want = kit.equals("sumo") ? "ffa_sumo" : "ffa_colosseum";
        for (Arena a : arenas) if (a.name().equals(want)) return a;
        return null;
    }

    private int inFfa(String kit) {
        int n = 0;
        for (String k : ffa.values()) if (k.equals(kit)) n++;
        return n;
    }

    private Location ffaSpawn(Arena a) {
        double[] s = a.spawns()[new Random().nextInt(a.spawns().length)];
        Location l = new Location(world, a.cx() + s[0] + 0.5, a.cy() + s[1], a.cz() + s[2] + 0.5);
        if (s[0] != 0 || s[2] != 0) l.setDirection(new org.bukkit.util.Vector(-s[0], 0, -s[2])); // face the middle
        return l;
    }

    int practiceCount() {
        int n = 0;
        for (Player o : Bukkit.getOnlinePlayers()) if (kp.in(o)) n++;
        return n;
    }

    /** C6: Bedrock players get a button list: queue a kit, ranked, FFA, a bot, or leave. */
    private boolean bedrockQueue(Player p, boolean ranked) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (queued(p.getUniqueId())) {
            labels.add("&c&lLeave the queue");
            acts.add(() -> leaveQueue(p, true));
        }
        for (DKit k : KITS.values()) {
            labels.add(k.name() + "\n&8" + (inQueue(k.id(), false) + playing(k.id())) + " playing");
            acts.add(() -> joinQueue(p, k.id(), false));
        }
        if (ranked) for (DKit k : KITS.values()) {
            if (!RANKED_KITS.contains(k.id())) continue;
            labels.add("&6Ranked " + k.name() + "\n&8Your ELO " + elo(p.getUniqueId(), k.id()));
            acts.add(() -> joinQueue(p, k.id(), true));
        }
        for (String fk : FFA_KITS.keySet()) {
            labels.add("&cFFA: " + FFA_KITS.get(fk) + "\n&8" + inFfa(fk) + " in");
            acts.add(() -> joinFfa(p, fk));
        }
        labels.add("&c&lPractice Bot\n&8normal");
        acts.add(() -> {
            if (bots != null) bots.command(p, new String[]{"normal"});
        });
        return BedrockForms.simple(hcf, p, "&c&lKitPvP Duels", "Pick a kit to queue. Ranked opens after 10 unranked wins.", labels, i -> {
            if (i >= 0 && i < acts.size()) acts.get(i).run();
        });
    }

    void joinFfa(Player p, String kit) {
        if (cup != null && cup.inCup(p.getUniqueId())) {
            EvadeHCF.bad(p, "You're still in the Practice Cup: wait on the island for your next match.");
            return;
        }
        if (!FFA_KITS.containsKey(kit)) {
            EvadeHCF.bad(p, "FFA kits: &f" + String.join(", ", FFA_KITS.keySet()));
            return;
        }
        if (!ready(p, true)) return;
        // O95: Practice FFA only opens while enough people are in KitPvP/Practice; otherwise the KitPvP arena is the place to brawl
        int need = hcf.getConfig().getInt("practice-ffa-min-players", 6), here = practiceCount();
        boolean evOpen = kp.extras != null && kp.extras.ffaEvent(kit) != null;
        if (here < need && inFfa(kit) == 0 && !evOpen && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "Practice FFA opens with &f" + need + "+ &cplayers in KitPvP/Practice (&f" + here + " &cnow). Queue a duel, try &f/bot&c, or fight in the KitPvP arena.");
            return;
        }
        Arena a = ffaArena(kit);
        if (a == null) {
            EvadeHCF.bad(p, "That FFA arena isn't ready yet.");
            return;
        }
        leaveQueue(p, false);
        ffa.put(p.getUniqueId(), kit);
        ffaRespawn(p, kit, a);
        EvadeHCF.msg(p, "Joined " + FFA_KITS.get(kit) + "&7. Kills refill your health. &f/leave &7to go back.");
        for (UUID u : ffa.keySet()) {
            Player o = Bukkit.getPlayer(u);
            if (o != null && o != p && kit.equals(ffa.get(u))) o.sendMessage(EvadeHCF.c("&c&lFFA &8» &f" + p.getName() + " &7joined."));
        }
    }

    private void ffaRespawn(Player p, String kit, Arena a) {
        prep(p, KITS.get(kit), false);
        p.teleport(ffaSpawn(a));
        ffaSafe.put(p.getUniqueId(), System.currentTimeMillis() + 3000);
        lastHit.remove(p.getUniqueId());
    }

    private void ffaDeath(Player p) {
        String kit = ffa.get(p.getUniqueId());
        if (kit == null || !ffaDying.add(p.getUniqueId())) return;
        Map.Entry<UUID, Long> lh = lastHit.remove(p.getUniqueId());
        Player k = lh != null && System.currentTimeMillis() - lh.getValue() < 15_000 ? Bukkit.getPlayer(lh.getKey()) : null;
        if (k != null && !kit.equals(ffa.get(k.getUniqueId()))) k = null;
        if (hcf.fightLog != null) hcf.fightLog.recap(p, k);
        add(p.getUniqueId(), "ffa.deaths");
        String msg = "&c&lFFA &8» &f" + p.getName() + (k == null ? " &7died." : " &7was killed by &f" + k.getName()
                + String.format(Locale.ROOT, " &8(&c%.1f❤&8)", k.getHealth() / 2));
        if (k != null) {
            add(k.getUniqueId(), "ffa.kills");
            if (kp.extras != null && kp.extras.ffaEvent(kit) != null) kp.extras.ffaEvent(kit).ffaKill(k);
            data.set(key(k.getUniqueId(), "name"), k.getName());
            var mh = k.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            k.setHealth(mh == null ? 20 : mh.getValue());
            k.playSound(k.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        }
        for (UUID u : ffa.keySet()) {
            Player o = Bukkit.getPlayer(u);
            if (o != null && kit.equals(ffa.get(u))) o.sendMessage(EvadeHCF.c(msg));
        }
        Arena a = ffaArena(kit);
        Bukkit.getScheduler().runTask(hcf, () -> {
            ffaDying.remove(p.getUniqueId());
            if (p.isOnline() && kit.equals(ffa.get(p.getUniqueId())) && a != null) ffaRespawn(p, kit, a);
        });
    }

    private boolean leaveFfa(Player p) {
        if (ffa.remove(p.getUniqueId()) == null) return false;
        ffaSafe.remove(p.getUniqueId());
        lastHit.remove(p.getUniqueId());
        home(p);
        return true;
    }

    boolean ready(Player p, boolean tell) {
        if (!kp.in(p)) {
            if (tell) EvadeHCF.bad(p, "Duels are in KitPvP. &f/practice");
            return false;
        }
        if (busy(p)) {
            if (tell) EvadeHCF.bad(p, "You're already in a match.");
            return false;
        }
        if (!kp.safe(p.getLocation()) || kp.tagged(p)) {
            if (tell) EvadeHCF.bad(p, "Duels start from the spawn island. Go back with &f/spawn&c.");
            return false;
        }
        return true;
    }

    void start(DKit kit, boolean ranked, Player a, Player b, int bestOf) {
        start(kit, ranked, a, b, bestOf, null);
    }

    void start(DKit kit, boolean ranked, Player a, Player b, int bestOf, String customCode) {
        leaveQueue(a, false);
        leaveQueue(b, false);
        Arena ar = freeArena(kit.id());
        if (ar == null) {
            for (Player p : List.of(a, b)) EvadeHCF.bad(p, "All the arenas are busy. Try again in a moment.");
            return;
        }
        busy.add(ar.id);
        int need = needFor(kit.id(), ranked, bestOf);
        Match m = new Match(kit, ranked, a, b, ar, need);
        if (!ranked) m.custom = customCode; // custom kits never reach ranked
        matchOf.put(a.getUniqueId(), m);
        matchOf.put(b.getUniqueId(), m);
        resetArena(m);
        place(m);
        String tag = ranked ? "&6Ranked" : "&7Unranked";
        for (Player p : List.of(a, b)) {
            Player o = m.other(p);
            p.sendMessage(EvadeHCF.c("&c&lDUEL &8» " + tag + " " + kit.name() + " &7vs &f" + o.getName()
                    + (ranked ? " &8(&e" + elo(o.getUniqueId(), kit.id()) + " ELO&8)" : "") + (need > 1 ? " &8• &fbest of " + (need * 2 - 1) : "") + " &8• &7map &f" + ar.pretty()
                    + " &8• &7ping &f" + o.getPing() + "ms"));
        }
    }

    /** The HCF Gulag: an unranked Classic 1v1 between two deathbanned players; after gets the winner. */
    boolean gulag(Player a, Player b, java.util.function.Consumer<Player> after) {
        if (busy(a) || busy(b) || !KITS.containsKey("classic")) return false;
        start(KITS.get("classic"), false, a, b, 1);
        Match m = matchOf.get(a.getUniqueId());
        if (m == null || m.other(a) != b) return false;
        m.after = after;
        return true;
    }

    /** Both fighters on their marks with fresh kits (start of the match and of every round). */
    private void place(Match m) {
        prep(m.a, m.kit, true);
        prep(m.b, m.kit, false);
        m.dying.clear();
        m.a.teleport(m.arena.spawnA(world));
        m.b.teleport(m.arena.spawnB(world));
        m.a.setWorldBorder(null);
        m.b.setWorldBorder(null);
        m.countdown = 4;
        m.roundSeconds = 0;
        m.between = false;
        m.combo.clear();
    }

    /** Puts the arena back as it was: placed blocks gone, and building, bed and Spleef maps pasted fresh (beds, cages, snow). */
    private void resetArena(Match m) {
        clean(m.arena);
        for (Block b : m.placed) if (b.getType() != Material.AIR) b.setType(Material.AIR, false);
        clean(m.arena); // second pass: liquid that flowed from a removed source
        m.placed.clear();
        String id = m.kit.id();
        if (BUILD.contains(id) || id.equals("spleef")) SpawnPaste.paste(hcf, world, "arenas/" + m.arena.name() + ".schem", m.arena.cx(), m.arena.cy(), m.arena.cz(), null);
        m.bedA = m.bedB = true;
    }

    /** The Bridge cages open when the countdown ends. */
    private void openCages(Match m) {
        int[][] k = m.arena.marks();
        for (int t = 4; t <= 6; t += 2) {
            if (k[t] == null || k[t + 1] == null) continue;
            for (int x = k[t][0]; x <= k[t + 1][0]; x++)
                for (int y = k[t][1]; y <= k[t + 1][1]; y++)
                    for (int z = k[t][2]; z <= k[t + 1][2]; z++) {
                        Block b = world.getBlockAt(m.arena.cx() + x, m.arena.cy() + y, m.arena.cz() + z);
                        if (b.getType().name().endsWith("STAINED_GLASS")) b.setType(Material.AIR, false);
                    }
        }
    }

    void prep(Player p, DKit kit, boolean red) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        p.setGameMode(GameMode.SURVIVAL);
        var mh = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        p.setHealth(mh == null ? 20 : mh.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setMaximumNoDamageTicks(kit.id().equals("combo") ? 4 : 20); // Combo: hits land every 2 ticks
        p.setCooldown(Material.ENDER_PEARL, 0);
        equip(p, kit.id(), red);
        if (editor != null) editor.apply(p, kit.id());
        if (custom != null) {
            Match mm = matchOf.get(p.getUniqueId());
            String code = mm != null ? (mm.ranked ? null : mm.custom) : parties != null ? parties.customFor(p) : null;
            custom.applyFor(p, kit.id(), code);
        }
    }

    KitEditor editor;

    /** The kit's items only (for the layout editor). */
    void equipFor(Player p, String kit) {
        equip(p, kit, false);
    }

    private static ItemStack item(Material m, int n, Object... ench) {
        ItemStack it = new ItemStack(m, n);
        ItemMeta im = it.getItemMeta();
        for (int i = 0; i + 1 < ench.length; i += 2) im.addEnchant((Enchantment) ench[i], (Integer) ench[i + 1], true);
        if (m.getMaxDurability() > 0 && m != Material.FLINT_AND_STEEL) im.setUnbreakable(true);
        it.setItemMeta(im);
        return it;
    }

    private static ItemStack potion(Material m, PotionType t, int n) {
        ItemStack it = new ItemStack(m, n);
        PotionMeta pm = (PotionMeta) it.getItemMeta();
        pm.setBasePotionType(t);
        it.setItemMeta(pm);
        return it;
    }

    /** Diamond armour, boots first, each piece with its own enchantments. */
    private static ItemStack[] armour(String set, Object[] boots, Object[] legs, Object[] chest, Object[] helm) {
        Object[][] e = {boots, legs, chest, helm};
        String[] parts = {"BOOTS", "LEGGINGS", "CHESTPLATE", "HELMET"};
        ItemStack[] a = new ItemStack[4];
        for (int i = 0; i < 4; i++) {
            a[i] = item(Material.valueOf(set + "_" + parts[i]), 1, e[i]);
            if (a[i].getItemMeta() instanceof LeatherArmorMeta lm) {
                lm.setColor(Color.fromRGB(0x8B0000));
                a[i].setItemMeta(lm);
            }
        }
        return a;
    }

    private static ItemStack[] armour(String set, Object... ench) {
        return armour(set, ench, ench, ench, ench);
    }

    private static void fill(org.bukkit.inventory.PlayerInventory inv, ItemStack it) {
        for (int i = 0; i < 36; i++) if (inv.getItem(i) == null) inv.setItem(i, it.clone());
    }

    static final org.bukkit.NamespacedKey HEAD = new org.bukkit.NamespacedKey("evadehcf", "golden_head");

    /** O76: a Golden Head, a named golden apple: Regeneration II for 8 s and Absorption for 2 min. */
    static ItemStack goldenHead(int n) {
        ItemStack it = new ItemStack(Material.GOLDEN_APPLE, n);
        var im = it.getItemMeta();
        im.displayName(EvadeHCF.c("&6&lGolden Head").decoration(TextDecoration.ITALIC, false));
        im.lore(List.of(EvadeHCF.c("&7Regeneration II (0:08), Absorption (2:00)").decoration(TextDecoration.ITALIC, false)));
        im.getPersistentDataContainer().set(HEAD, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(im);
        return it;
    }

    @EventHandler(ignoreCancelled = true)
    public void onHead(org.bukkit.event.player.PlayerItemConsumeEvent e) {
        var im = e.getItem().getItemMeta();
        if (im == null || !im.getPersistentDataContainer().has(HEAD)) return;
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(hcf, () -> {
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 160, 1));
            p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0));
        });
    }

    /** O78: buckets in build kits work inside the arena only, and what they pour is cleared on reset. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPour(org.bukkit.event.player.PlayerBucketEmptyEvent e) {
        Player p = e.getPlayer();
        Match m = matchOf.get(p.getUniqueId());
        if (m == null) {
            if (ffa.containsKey(p.getUniqueId())) e.setCancelled(true);
            return;
        }
        Block b = e.getBlock();
        boolean ok = BUILD.contains(m.kit.id()) && m.live() && m.arena.inside(b);
        e.setCancelled(!ok);
        if (ok) m.placed.add(b);
    }

    private void equip(Player p, String id, boolean red) {
        var inv = p.getInventory();
        Object[] p2u3 = {Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3};
        Object[] p4u3 = {Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3};
        int inf = PotionEffect.INFINITE_DURATION;
        switch (id) {
            case "nodebuff", "debuff" -> {
                inv.setArmorContents(armour("DIAMOND", new Object[]{Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3, Enchantment.FEATHER_FALLING, 4}, p2u3, p2u3, p2u3));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 3, Enchantment.FIRE_ASPECT, 1));
                inv.setItem(1, new ItemStack(Material.ENDER_PEARL, 16));
                inv.setItem(8, potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 1));
                inv.setItem(9, new ItemStack(Material.COOKED_BEEF, 64));
                inv.setItem(10, potion(Material.POTION, PotionType.LONG_FIRE_RESISTANCE, 1));
                for (int s : new int[]{17, 26, 35}) inv.setItem(s, potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 1));
                if (id.equals("debuff")) {
                    inv.setItem(11, potion(Material.SPLASH_POTION, PotionType.SLOWNESS, 1));
                    inv.setItem(12, potion(Material.SPLASH_POTION, PotionType.SLOWNESS, 1));
                    inv.setItem(13, potion(Material.SPLASH_POTION, PotionType.POISON, 1));
                    inv.setItem(14, potion(Material.SPLASH_POTION, PotionType.POISON, 1));
                }
                fill(inv, potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING, 1)); // 28 (NoDebuff) or 24 (Debuff)
            }
            case "hcf" -> { // O79: the map kit (Prot I / Sharp I, matching HCF's enchant caps)
                inv.setArmorContents(armour("DIAMOND", Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 1));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 1));
                inv.setItem(1, new ItemStack(Material.ENDER_PEARL, 16));
                inv.setItem(8, potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 1));
                inv.setItem(9, new ItemStack(Material.COOKED_BEEF, 64));
                inv.setItem(10, potion(Material.POTION, PotionType.LONG_FIRE_RESISTANCE, 1));
                for (int s : new int[]{17, 26, 35}) inv.setItem(s, potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 1));
                fill(inv, potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING, 1));
            }
            case "soup" -> {
                inv.setArmorContents(armour("IRON", Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 1));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 1));
                fill(inv, new ItemStack(Material.MUSHROOM_STEW, 1)); // 35
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, inf, 0, false, false));
            }
            case "gapple" -> {
                inv.setArmorContents(armour("DIAMOND", p4u3));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3, Enchantment.FIRE_ASPECT, 2));
                inv.setItem(1, new ItemStack(Material.GOLDEN_APPLE, 64));
                ItemStack[] spare = armour("DIAMOND", p4u3);
                for (int i = 0; i < 4; i++) inv.setItem(9 + i, spare[3 - i]);
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, inf, 0, false, false)); // OCM 1.8 Strength: +130% a level
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, inf, 1, false, false));
            }
            case "combo" -> {
                Object[] boots = {Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.FEATHER_FALLING, 2};
                inv.setArmorContents(armour("DIAMOND", boots, p4u3, p4u3, p4u3));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 2));
                inv.setItem(1, new ItemStack(Material.GOLDEN_APPLE, 64));
                inv.setItem(2, new ItemStack(Material.ENDER_PEARL, 5));
                ItemStack brew = new ItemStack(Material.POTION, 1);
                PotionMeta pm = (PotionMeta) brew.getItemMeta();
                pm.displayName(EvadeHCF.c("&cCombo Brew").decoration(TextDecoration.ITALIC, false));
                pm.setColor(Color.fromRGB(200, 40, 40));
                pm.addCustomEffect(new PotionEffect(PotionEffectType.STRENGTH, 20 * 90, 0), true);
                pm.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 90, 1), true);
                brew.setItemMeta(pm);
                inv.setItem(3, brew.clone());
                inv.setItem(4, brew.clone());
                ItemStack[] spare = armour("DIAMOND", boots, p4u3, p4u3, p4u3);
                for (int i = 0; i < 4; i++) inv.setItem(9 + i, spare[3 - i]);
            }
            case "diamond" -> {
                inv.setArmorContents(armour("DIAMOND"));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1));
                inv.setItem(1, item(Material.FISHING_ROD, 1));
                inv.setItem(2, item(Material.BOW, 1));
                inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, 8));
                inv.setItem(8, new ItemStack(Material.ARROW, 8));
            }
            case "classic" -> {
                inv.setArmorContents(armour("IRON"));
                inv.setItem(0, item(Material.IRON_SWORD, 1));
                inv.setItem(1, item(Material.FISHING_ROD, 1));
                inv.setItem(2, item(Material.BOW, 1));
                inv.setItem(8, new ItemStack(Material.ARROW, 5));
            }
            case "op" -> {
                Object[] p3 = {Enchantment.PROTECTION, 3};
                inv.setArmorContents(armour("DIAMOND", p3, p3, new Object[]{Enchantment.PROTECTION, 4}, p3));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 5));
                inv.setItem(1, item(Material.FISHING_ROD, 1));
                inv.setItem(2, item(Material.BOW, 1, Enchantment.POWER, 4));
                inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, 6));
                ItemStack fs = new ItemStack(Material.FLINT_AND_STEEL);
                if (fs.getItemMeta() instanceof Damageable dm) {
                    dm.setDamage(fs.getType().getMaxDurability() - 4); // 4 uses
                    fs.setItemMeta(dm);
                }
                inv.setItem(4, fs);
                inv.setItem(5, potion(Material.SPLASH_POTION, PotionType.STRONG_SWIFTNESS, 1));
                inv.setItem(6, potion(Material.SPLASH_POTION, PotionType.STRONG_REGENERATION, 1));
                inv.setItem(14, potion(Material.SPLASH_POTION, PotionType.STRONG_SWIFTNESS, 1));
                inv.setItem(15, potion(Material.SPLASH_POTION, PotionType.STRONG_REGENERATION, 1));
                inv.setItem(8, new ItemStack(Material.ARROW, 20));
            }
            case "builduhc", "finaluhc" -> {
                boolean fin = id.equals("finaluhc");
                Object[] pr = {Enchantment.PROTECTION, fin ? 3 : 2};
                // O74: Build UHC chestplate is Projectile Protection II instead (Hypixel-style)
                inv.setArmorContents(fin ? armour("DIAMOND", pr) : armour("DIAMOND", pr, pr, new Object[]{Enchantment.PROJECTILE_PROTECTION, 2}, pr));
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, fin ? 4 : 3));
                inv.setItem(1, item(Material.FISHING_ROD, 1));
                inv.setItem(2, item(Material.BOW, 1, Enchantment.POWER, fin ? 4 : 2)); // O74: Power II in Build UHC
                // O81: water bucket and golden heads on the hotbar (Practice has no layout editor); pick and axe go to the inventory
                inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, fin ? 12 : 6));
                inv.setItem(4, new ItemStack(Material.COBBLESTONE, 64));
                inv.setItem(5, new ItemStack(Material.OAK_PLANKS, 64));
                inv.setItem(6, new ItemStack(Material.WATER_BUCKET));
                inv.setItem(7, goldenHead(3));
                // O74/O75: second water bucket and lava
                inv.setItem(11, new ItemStack(Material.WATER_BUCKET));
                inv.setItem(12, new ItemStack(Material.LAVA_BUCKET));
                if (!fin) inv.setItem(13, new ItemStack(Material.LAVA_BUCKET));
                inv.setItem(15, item(Material.DIAMOND_PICKAXE, 1, Enchantment.EFFICIENCY, 3));
                inv.setItem(16, item(Material.DIAMOND_AXE, 1, Enchantment.EFFICIENCY, 3));
                inv.setItem(8, new ItemStack(Material.ARROW, fin ? 32 : 16));
                inv.setItem(9, new ItemStack(Material.COOKED_BEEF, 32));
                if (fin) {
                    ItemStack[] spare = armour("DIAMOND", pr);
                    for (int i = 0; i < 4; i++) inv.setItem(18 + i, spare[3 - i]);
                }
            }
            case "archer" -> {
                inv.setArmorContents(armour("CHAINMAIL"));
                inv.setItem(0, item(Material.BOW, 1, Enchantment.PUNCH, 1, Enchantment.INFINITY, 1));
                inv.setItem(1, new ItemStack(Material.ENDER_PEARL, 1));
                inv.setItem(9, new ItemStack(Material.ARROW, 1));
            }
            case "boxing" -> {
                inv.setItem(0, item(Material.DIAMOND_SWORD, 1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, inf, 1, false, false));
            }
            case "bridge" -> {
                inv.setArmorContents(teamArmour(red));
                inv.setItem(0, item(Material.IRON_SWORD, 1));
                inv.setItem(1, item(Material.BOW, 1));
                inv.setItem(2, item(Material.DIAMOND_PICKAXE, 1, Enchantment.EFFICIENCY, 2));
                inv.setItem(3, new ItemStack(red ? Material.RED_TERRACOTTA : Material.BLUE_TERRACOTTA, 64));
                inv.setItem(4, new ItemStack(red ? Material.RED_TERRACOTTA : Material.BLUE_TERRACOTTA, 64));
                inv.setItem(5, new ItemStack(Material.GOLDEN_APPLE, 8));
                inv.setItem(8, new ItemStack(Material.ARROW, 1));
            }
            case "bedfight" -> {
                inv.setArmorContents(teamArmour(red));
                inv.setItem(0, item(Material.STONE_SWORD, 1));
                inv.setItem(1, item(Material.SHEARS, 1));
                inv.setItem(2, item(Material.WOODEN_PICKAXE, 1, Enchantment.EFFICIENCY, 1));
                inv.setItem(3, item(Material.WOODEN_AXE, 1, Enchantment.EFFICIENCY, 1));
                inv.setItem(4, new ItemStack(red ? Material.RED_WOOL : Material.BLUE_WOOL, 64));
                inv.setItem(5, new ItemStack(red ? Material.RED_WOOL : Material.BLUE_WOOL, 64));
            }
            case "fireball_fight" -> {
                inv.setArmorContents(teamArmour(red));
                inv.setItem(0, item(Material.STONE_SWORD, 1));
                inv.setItem(1, new ItemStack(Material.FIRE_CHARGE, 16));
                inv.setItem(2, item(Material.SHEARS, 1));
                inv.setItem(3, item(Material.WOODEN_PICKAXE, 1, Enchantment.EFFICIENCY, 1));
                inv.setItem(4, new ItemStack(red ? Material.RED_WOOL : Material.BLUE_WOOL, 64));
            }
            case "mlg_rush", "pearl_fight", "stick_fight" -> {
                inv.setItem(0, item(Material.STICK, 1, Enchantment.KNOCKBACK, 1));
                if (id.equals("mlg_rush")) {
                    inv.setItem(1, item(Material.STONE_PICKAXE, 1, Enchantment.EFFICIENCY, 2));
                    inv.setItem(2, new ItemStack(Material.SANDSTONE, 64));
                    inv.setItem(3, new ItemStack(Material.SANDSTONE, 64));
                } else {
                    inv.setItem(1, new ItemStack(red ? Material.RED_WOOL : Material.BLUE_WOOL, 64));
                    if (id.equals("pearl_fight")) inv.setItem(2, new ItemStack(Material.ENDER_PEARL, 16));
                }
            }
            case "spleef" -> inv.setItem(0, item(Material.DIAMOND_SHOVEL, 1, Enchantment.EFFICIENCY, 5));
            default -> {
            }
        }
    }

    private static ItemStack[] teamArmour(boolean red) {
        ItemStack[] a = armour("LEATHER");
        for (ItemStack it : a)
            if (it.getItemMeta() instanceof LeatherArmorMeta lm) {
                lm.setColor(red ? Color.fromRGB(0xB02E26) : Color.fromRGB(0x3C44AA));
                it.setItemMeta(lm);
            }
        return a;
    }

    // ---------------------------------------------------------------- rounds and the end

    /** One player lost a round (killed, fell, or behind when a Sumo round timed out). */
    private void roundLost(Match m, Player loser, String why) {
        if (!m.live()) return;
        if (hcf.fightLog != null && !NO_DAMAGE.contains(m.kit.id())) hcf.fightLog.recap(loser, m.other(loser));
        Player w = m.other(loser);
        int s = m.score.merge(w.getUniqueId(), 1, Integer::sum);
        if (s >= m.need) {
            end(m, w, why);
            return;
        }
        m.between = true;
        String id = m.kit.id();
        for (Player p : List.of(m.a, m.b)) {
            String won = id.equals("bridge") ? "&a&lYOU SCORED" : id.equals("mlg_rush") ? "&a&lBED BROKEN" : "&a&lROUND WON";
            String lost = id.equals("bridge") ? "&c&lTHEY SCORED" : id.equals("mlg_rush") ? "&c&lYOUR BED BROKE" : "&c&lROUND LOST";
            p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(p == w ? won : lost),
                    EvadeHCF.c("&f" + m.score.getOrDefault(p.getUniqueId(), 0) + " &7- &f" + m.score.getOrDefault(m.other(p).getUniqueId(), 0) + " &8• &7" + why)));
            p.setGameMode(GameMode.ADVENTURE);
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 10, false, false));
        }
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (m.over || !m.a.isOnline() || !m.b.isOnline()) return;
            m.round++;
            resetArena(m);
            place(m);
        }, 50L);
    }

    record Snap(String name, ItemStack[] items, ItemStack[] armour, double health, int food, List<String> effects, long at) {}

    private final Map<String, Snap> snaps = new HashMap<>();

    private String snapshot(Player p) {
        String t = Long.toString(System.nanoTime() & 0xffffffffL, 36) + p.getName().length();
        List<String> fx = new ArrayList<>();
        for (PotionEffect e : p.getActivePotionEffects())
            fx.add(e.getType().getKey().getKey().replace('_', ' ') + " " + (e.getAmplifier() + 1) + (e.isInfinite() ? "" : " (" + e.getDuration() / 20 + "s)"));
        ItemStack[] items = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            ItemStack it = p.getInventory().getItem(i);
            items[i] = it == null ? null : it.clone();
        }
        ItemStack[] arm = p.getInventory().getArmorContents().clone();
        snaps.put(t, new Snap(p.getName(), items, arm, p.getHealth(), p.getFoodLevel(), fx, System.currentTimeMillis()));
        snaps.values().removeIf(s -> System.currentTimeMillis() - s.at() > 10 * 60_000L);
        return t;
    }

    private void openSnap(Player p, String token) {
        Snap s = snaps.get(token);
        if (s == null) {
            EvadeHCF.bad(p, "That inventory is no longer saved.");
            return;
        }
        Menu m = menu(54, "&8" + s.name() + "'s inventory");
        for (int i = 0; i < 54; i++) m.inv.setItem(i, null);
        for (int i = 9; i < 36; i++) m.inv.setItem(i - 9, s.items()[i]);
        for (int i = 0; i < 9; i++) m.inv.setItem(27 + i, s.items()[i]);
        for (int i = 0; i < 4; i++) m.inv.setItem(45 + i, s.armour()[3 - i]);
        int pots = 0, soups = 0;
        for (ItemStack it : s.items()) {
            if (it == null) continue;
            if (it.getType() == Material.SPLASH_POTION) pots += it.getAmount();
            if (it.getType() == Material.MUSHROOM_STEW) soups += it.getAmount();
        }
        List<String> lore = new ArrayList<>();
        lore.add(String.format(Locale.ROOT, "&7Health: &c%.1f❤", s.health() / 2));
        lore.add("&7Food: &f" + s.food());
        if (pots > 0) lore.add("&7Splash potions left: &f" + pots);
        if (soups > 0) lore.add("&7Stews left: &f" + soups);
        if (!s.effects().isEmpty()) {
            lore.add(" ");
            for (String f : s.effects()) lore.add("&8• &f" + f);
        }
        m.inv.setItem(53, named(Material.PAPER, "&f" + s.name(), lore));
        p.openInventory(m.inv);
    }

    private void end(Match m, Player winner, String why) {
        if (m.over) return;
        m.over = true;
        Player loser = winner == null ? null : m.other(winner);
        String change = "";
        if (winner != null) {
            String k = m.kit.id();
            add(winner.getUniqueId(), "duels." + k + ".wins");
            add(loser.getUniqueId(), "duels." + k + ".losses");
            add(winner.getUniqueId(), "duels.wins");
            if (!m.ranked) add(winner.getUniqueId(), "duels.unranked-wins");
            int ws = data.getInt(key(winner.getUniqueId(), "duels.streak"), 0) + 1;
            data.set(key(winner.getUniqueId(), "duels.streak"), ws);
            data.set(key(loser.getUniqueId(), "duels.streak"), 0);
            if (ws > data.getInt(key(winner.getUniqueId(), "duels.beststreak"), 0)) data.set(key(winner.getUniqueId(), "duels.beststreak"), ws);
            data.set(key(winner.getUniqueId(), "name"), winner.getName());
            data.set(key(loser.getUniqueId(), "name"), loser.getName());
            if (m.ranked) change = rate(winner, loser, k);
            if (kp.extras != null) kp.extras.duelReward(winner, loser, m.ranked);
        }
        if (cup != null) try { cup.result(m.a, m.b, winner); } catch (Throwable ex) { hcf.getLogger().warning("Cup result failed: " + ex); }
        Map<UUID, String> inv = new HashMap<>();
        for (Player p : List.of(m.a, m.b)) inv.put(p.getUniqueId(), snapshot(p));
        for (Player p : List.of(m.a, m.b)) {
            Player o = m.other(p);
            String res = winner == null ? "D" : p == winner ? "W" : "L";
            String ch = "";
            if (m.ranked && !change.isEmpty()) {
                java.util.regex.Matcher mm = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(p.getName()) + " ([+-]\\d+)").matcher(change);
                if (mm.find()) ch = mm.group(1);
            }
            String rec = System.currentTimeMillis() + "|" + m.kit.id() + "|" + (m.ranked ? "R" : "U") + "|" + o.getName() + "|" + res + "|" + ch + "|" + inv.get(o.getUniqueId()) + "|" + inv.get(p.getUniqueId());
            List<String> h = new ArrayList<>(data.getStringList(key(p.getUniqueId(), "duels.history")));
            h.add(0, rec);
            while (h.size() > 20) h.remove(h.size() - 1);
            data.set(key(p.getUniqueId(), "duels.history"), h);
            List<String> rc = new ArrayList<>(data.getStringList(key(p.getUniqueId(), "duels.recent")));
            rc.remove(m.kit.id());
            rc.add(0, m.kit.id());
            while (rc.size() > 3) rc.remove(rc.size() - 1);
            data.set(key(p.getUniqueId(), "duels.recent"), rc);
            data.set(key(p.getUniqueId(), "duels.last-ranked"), m.ranked ? System.currentTimeMillis() : data.getLong(key(p.getUniqueId(), "duels.last-ranked"), System.currentTimeMillis()));
        }
        kp.save();
        if (m.after != null && winner != null) {
            try {
                m.after.accept(winner);
            } catch (Throwable ex) {
                hcf.getLogger().warning("Gulag result failed: " + ex);
            }
        }
        String hp = winner == null ? "" : String.format(Locale.ROOT, " &7with &c%.1f❤", winner.getHealth() / 2);
        List<Component> lines = new ArrayList<>();
        lines.add(EvadeHCF.c("&8&m                                        "));
        lines.add(EvadeHCF.c(winner == null ? "&e&lDRAW &7(" + why + ")" : "&a&lWINNER: &f" + winner.getName() + hp + " &8(" + why + ")"));
        lines.add(EvadeHCF.c("&7" + (m.ranked ? "Ranked " : "Unranked ") + m.kit.name() + " &8• &7" + EvadeHCF.time(m.seconds)
                + (m.need > 1 ? " &8• &7rounds &f" + m.score.getOrDefault(m.a.getUniqueId(), 0) + "-" + m.score.getOrDefault(m.b.getUniqueId(), 0) : "")));
        boolean potKit = m.kit.id().equals("nodebuff") || m.kit.id().equals("debuff");
        for (Player p : List.of(m.a, m.b)) {
            UUID u = p.getUniqueId();
            int thrown = m.pots.getOrDefault(u, 0);
            String acc = thrown == 0 ? "-" : Math.round(100 * m.potHits.getOrDefault(u, 0d) / thrown) + "%";
            String line = "&f" + p.getName() + " &8» &7hits &f" + m.hits.getOrDefault(u, 0) + " &8• &7best combo &f" + m.bestCombo.getOrDefault(u, 0)
                    + (potKit ? " &8• &7pots &f" + thrown + " &8(&7" + acc + " accuracy&8) &8• &7left &f" + potsLeft(p) : "");
            lines.add(EvadeHCF.c(line + " ").append(EvadeHCF.c("&b&l[INV]").clickEvent(ClickEvent.runCommand("/duel inv " + inv.get(u)))
                    .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7See &f" + p.getName() + "&7's final inventory")))));
        }
        if (!change.isEmpty()) lines.add(EvadeHCF.c(change));
        lines.add(EvadeHCF.c("&8&m                                        "));
        List<Player> all = new ArrayList<>(List.of(m.a, m.b));
        for (UUID s : m.spectators) {
            Player sp = Bukkit.getPlayer(s);
            if (sp != null) all.add(sp);
        }
        for (Player p : all) {
            if (!p.isOnline()) continue;
            for (Component l : lines) p.sendMessage(l);
        }
        for (Player p : List.of(m.a, m.b)) {
            if (!p.isOnline()) continue;
            Player o = m.other(p);
            p.sendMessage(Component.text("  ").append(EvadeHCF.c("&a&l[REMATCH]").clickEvent(ClickEvent.runCommand("/duel " + o.getName() + " " + m.kit.id() + " " + (m.need * 2 - 1)))
                    .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Challenge &f" + o.getName() + " &7to " + m.kit.name() + " &7again"))))
                    .append(Component.text("  ")).append(EvadeHCF.c("&e&l[QUEUE AGAIN]").clickEvent(ClickEvent.runCommand((m.ranked ? "/ranked " : "/queue ") + m.kit.id()))));
            p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(p == winner ? "&a&lVICTORY" : winner == null ? "&e&lDRAW" : "&c&lDEFEAT"), EvadeHCF.c("&7" + why)));
            p.setGameMode(GameMode.ADVENTURE);
            p.setWorldBorder(null);
            for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 80, 10, false, false));
        }
        if (winner != null) world.spawnParticle(Particle.TOTEM_OF_UNDYING, winner.getLocation().add(0, 1, 0), 40, 0.4, 0.6, 0.4, 0.3);
        if (flair != null) flair.win(m, winner);
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            for (Player p : List.of(m.a, m.b)) {
                matchOf.remove(p.getUniqueId());
                p.setMaximumNoDamageTicks(20);
                if (p.isOnline() && kp.in(p)) home(p);
            }
            for (UUID s : m.spectators) {
                Player sp = Bukkit.getPlayer(s);
                watching.remove(s);
                if (sp != null && kp.in(sp)) home(sp);
            }
            resetArena(m);
            busy.remove(m.arena.id);
        }, 60L);
    }

    private int potsLeft(Player p) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && it.getType() == Material.SPLASH_POTION) n += it.getAmount();
        return n;
    }

    void home(Player p) {
        p.setGameMode(GameMode.SURVIVAL);
        p.setWorldBorder(null);
        p.setMaximumNoDamageTicks(20);
        p.teleport(kp.spawn());
        kp.reset(p);
    }

    // ---------------------------------------------------------------- stats and ELO

    private static String key(UUID u, String k) {
        return "players." + u + "." + k;
    }

    private void add(UUID u, String k) {
        data.set(key(u, k), data.getInt(key(u, k), 0) + 1);
    }

    int elo(UUID u, String kit) {
        return data.getInt(key(u, "duels." + kit + ".elo"), 1000);
    }

    /** Global rating: the average of ladders with 10+ ranked games; until a player has one, the average of ladders they've played. */
    int globalElo(UUID u) {
        int s = 0, n = 0, s10 = 0, n10 = 0;
        for (String k : KITS.keySet()) {
            int g = data.getInt(key(u, "duels." + k + ".games"), 0);
            if (g > 0 || data.contains(key(u, "duels." + k + ".elo"))) {
                s += elo(u, k);
                n++;
                if (g >= 10) { s10 += elo(u, k); n10++; }
            }
        }
        return n10 > 0 ? s10 / n10 : n == 0 ? 1000 : s / n;
    }

    /** K-factor by games played in the kit: 40 for placements (first 10), 24 up to 50 games, then 16. */
    private int kFactor(UUID u, String k) {
        int g = data.getInt(key(u, "duels." + k + ".games"), 0);
        return g <= 10 ? 40 : g <= 50 ? 24 : 16;
    }

    /** Tier title from ELO after the 10 placement games: Low Tier 5 up to High Tier 1. */
    static String tier(int elo, int games) {
        if (games < 10) return "&8Unplaced";
        int[] band = {1575, 1450, 1350, 1250, 1175, 1100, 1025, 950, 900};
        String[] name = {"&4&lHT1", "&c&lLT1", "&6HT2", "&6LT2", "&eHT3", "&eLT3", "&aHT4", "&aLT4", "&7HT5"};
        for (int i = 0; i < band.length; i++) if (elo >= band[i]) return name[i];
        return "&8LT5";
    }

    static String division(int elo) {
        if (elo >= 1600) return "&4&lChampion";
        if (elo >= 1450) return "&c&lMaster";
        if (elo >= 1300) return "&5Diamond";
        if (elo >= 1175) return "&bPlatinum";
        if (elo >= 1075) return "&6Gold";
        if (elo >= 975) return "&7Silver";
        return "&8Bronze";
    }

    private static String ip(Player p) {
        return p.getAddress() == null ? "?" : p.getAddress().getAddress().getHostAddress();
    }

    /**
     * Ranked ELO: K 40 for a player's first 10 games in a kit (placements), 24 up to 50 games, then 16; floor 100.
     * Only the first 3 ranked games a day between the same two players move ELO (anti-boosting).
     */
    private String rate(Player w, Player l, String k) {
        String pair = w.getUniqueId().compareTo(l.getUniqueId()) < 0 ? w.getUniqueId() + "_" + l.getUniqueId() : l.getUniqueId() + "_" + w.getUniqueId();
        String day = "duels.pairs." + LocalDate.now() + "." + pair;
        int games = data.getInt(day, 0) + 1;
        data.set(day, games);
        var pairs = data.getConfigurationSection("duels.pairs");
        if (pairs != null) for (String d : pairs.getKeys(false)) if (!d.equals(LocalDate.now().toString())) data.set("duels.pairs." + d, null);
        add(w.getUniqueId(), "duels." + k + ".games");
        add(l.getUniqueId(), "duels." + k + ".games");
        if (games > 3) return "&7No ELO change: you two have played 3 ranked games today.";
        monthGame(w.getUniqueId(), k); // only games that move Elo count toward the monthly minimum
        monthGame(l.getUniqueId(), k);
        int ew = elo(w.getUniqueId(), k), el = elo(l.getUniqueId(), k);
        double exp = 1.0 / (1 + Math.pow(10, (el - ew) / 400.0));
        int kw = kFactor(w.getUniqueId(), k);
        int kl = kFactor(l.getUniqueId(), k);
        int dw = (int) Math.max(1, Math.round(kw * (1 - exp))), dl = (int) Math.max(1, Math.round(kl * (1 - exp)));
        dl = Math.min(dl, Math.max(0, el - 100));
        data.set(key(w.getUniqueId(), "duels." + k + ".elo"), ew + dw);
        data.set(key(l.getUniqueId(), "duels." + k + ".elo"), el - dl);
        return "&a" + w.getName() + " +" + dw + " &8/ &c" + l.getName() + " -" + dl + " ELO";
    }

    /** /practice history: your last 20 matches with the opponent, kit, result, ELO change and both final inventories. */
    void history(Player p) {
        List<String> h = data.getStringList(key(p.getUniqueId(), "duels.history"));
        if (h.isEmpty()) {
            EvadeHCF.msg(p, "No matches yet. &f/practice &7to queue.");
            return;
        }
        p.sendMessage(EvadeHCF.c("&c&lMATCH HISTORY &8(last " + h.size() + ", newest first)"));
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.ENGLISH);
        for (String r : h) {
            String[] q = r.split("\\|", -1);
            if (q.length < 8) continue;
            DKit k = KITS.get(q[1]);
            String when = java.time.Instant.ofEpochMilli(Long.parseLong(q[0])).atZone(java.time.ZoneId.of("America/New_York")).format(fmt);
            String res = q[4].equals("W") ? "&a&lWIN" : q[4].equals("L") ? "&c&lLOSS" : "&e&lDRAW";
            Component line = EvadeHCF.c("&8" + when + " " + res + " &7vs &f" + q[3] + " &8• " + (k == null ? q[1] : k.name()) + " &8(" + (q[2].equals("R") ? "&6ranked" : "&7unranked") + "&8)"
                    + (q[5].isEmpty() ? "" : (q[5].startsWith("+") ? " &a" : " &c") + q[5] + " ELO") + " ");
            if (!q[7].equals("null")) line = line.append(EvadeHCF.c("&b[YOU]").clickEvent(ClickEvent.runCommand("/duel inv " + q[7]))).append(Component.text(" "));
            if (!q[6].equals("null")) line = line.append(EvadeHCF.c("&b[THEM]").clickEvent(ClickEvent.runCommand("/duel inv " + q[6])));
            p.sendMessage(line);
        }
    }

    /**
     * ELO decay: a player at 1450+ in a ranked kit who hasn't played ranked for 7 days loses 10 a day in that kit, never below 1450.
     * Runs once a day.
     */
    private void decay() {
        String today = LocalDate.now().toString();
        if (today.equals(data.getString("duels.decay-day"))) return;
        data.set("duels.decay-day", today);
        var pl = data.getConfigurationSection("players");
        if (pl == null) return;
        long cut = System.currentTimeMillis() - 7L * 24 * 3600_000L;
        for (String id : pl.getKeys(false)) {
            long last = data.getLong("players." + id + ".duels.last-ranked", 0L);
            if (last == 0L || last > cut) continue;
            for (String k : RANKED_KITS) {
                String ek = "players." + id + ".duels." + k + ".elo";
                int e = data.getInt(ek, 1000);
                if (e > 1450) data.set(ek, Math.max(1450, e - 10));
            }
        }
        kp.save();
    }

    private boolean rankedUnlocked(Player p) {
        UUID u = p.getUniqueId();
        if (EvadeHCF.staff(p) || data.getInt(key(u, "duels.unranked-wins"), 0) >= 10) return true;
        for (String k : KITS.keySet()) if (data.getInt(key(u, "duels." + k + ".games"), 0) > 0 || data.contains(key(u, "duels." + k + ".elo"))) return true;
        return false;
    }

    static String month() {
        return java.time.LocalDate.now(java.time.ZoneId.of("America/New_York")).toString().substring(0, 7);
    }

    /** Ranked games this month per kit (mg), reset when the month (mgm) changes. */
    private void monthGame(UUID u, String k) {
        String m = month(), b = "duels." + k + ".";
        if (!m.equals(data.getString(key(u, b + "mgm")))) {
            data.set(key(u, b + "mgm"), m);
            data.set(key(u, b + "mg"), 0);
        }
        data.set(key(u, b + "mg"), data.getInt(key(u, b + "mg"), 0) + 1);
    }

    /** The top n by Elo among players with at least minGames ranked games of this kit in that month. */
    List<Map.Entry<String, Integer>> monthTop(String kit, int n, String month, int minGames) {
        List<Map.Entry<String, Integer>> out = new ArrayList<>();
        var sec = data.getConfigurationSection("players");
        String b = ".duels." + kit + ".";
        if (sec != null) for (String u : sec.getKeys(false)) {
            if (!sec.contains(u + b + "elo") || !month.equals(sec.getString(u + b + "mgm")) || sec.getInt(u + b + "mg") < minGames) continue;
            out.add(Map.entry(sec.getString(u + ".name", "?"), sec.getInt(u + b + "elo")));
        }
        out.sort((x, y) -> y.getValue() - x.getValue());
        return out.subList(0, Math.min(n, out.size()));
    }

    List<Map.Entry<String, Integer>> top(String kit, int n) {
        List<Map.Entry<String, Integer>> out = new ArrayList<>();
        var sec = data.getConfigurationSection("players");
        if (sec != null) for (String u : sec.getKeys(false)) {
            if (!sec.contains(u + ".duels." + kit + ".elo")) continue;
            String name = sec.getString(u + ".name", "?");
            out.add(Map.entry(name, sec.getInt(u + ".duels." + kit + ".elo")));
        }
        out.sort((x, y) -> y.getValue() - x.getValue());
        return out.subList(0, Math.min(n, out.size()));
    }

    // ---------------------------------------------------------------- queues

    record Q(UUID u, String kit, boolean ranked, long since) {}

    /** O40 multi-queue: one entry per player, kit and ladder ("uuid|kit|ranked"); up to MAX_QUEUES at once, first match wins. */
    private final Map<String, Q> queue = new LinkedHashMap<>();
    static final int MAX_QUEUES = 3;

    private static String qk(UUID u, String kit, boolean ranked) {
        return u + "|" + kit + "|" + ranked;
    }

    boolean queued(UUID u) {
        for (Q q : queue.values()) if (q.u().equals(u)) return true;
        return false;
    }

    private List<Q> queuesOf(UUID u) {
        List<Q> o = new ArrayList<>();
        for (Q q : queue.values()) if (q.u().equals(u)) o.add(q);
        return o;
    }

    /** Ranked ladders: only these kits get a ranked queue, so ranked queues aren't empty on a small server. */
    static final Set<String> RANKED_KITS = Set.of("nodebuff", "classic", "builduhc", "finaluhc", "sumo", "boxing", "archer", "hcf");

    private void joinQueue(Player p, String kit, boolean ranked) {
        if (!ready(p, true)) return;
        if (cup != null && cup.inCup(p.getUniqueId())) {
            EvadeHCF.bad(p, "You're still in the Practice Cup: wait on the island for your next match.");
            return;
        }
        if (ranked && !RANKED_KITS.contains(kit)) {
            EvadeHCF.bad(p, KITS.get(kit).name() + " &cis unranked only. Ranked ladders: " + String.join(", ", RANKED_KITS.stream().filter(KITS::containsKey).map(x -> KITS.get(x).name().replaceAll("&.", "")).sorted().toList()) + ".");
            return;
        }
        long blocked = data.getLong(key(p.getUniqueId(), "duels.blocked-until"), 0L) - System.currentTimeMillis();
        if (blocked > 0) {
            EvadeHCF.bad(p, "You left 3 matches today. The queue opens again in &f" + EvadeHCF.time(blocked / 1000) + "&c.");
            return;
        }
        if (ranked && !rankedUnlocked(p)) {
            EvadeHCF.bad(p, "Ranked opens after &f10 unranked wins &c(you have &f" + data.getInt(key(p.getUniqueId(), "duels.unranked-wins"), 0) + "&c). It keeps new accounts out of the ladder.");
            return;
        }
        String k = qk(p.getUniqueId(), kit, ranked);
        if (queue.remove(k) != null) { // picking a queue you're already in takes you out of just that one
            EvadeHCF.msg(p, "Left the " + (ranked ? "&6Ranked " : "&7Unranked ") + KITS.get(kit).name() + " &7queue." + (queued(p.getUniqueId()) ? " Still queued for " + queuesOf(p.getUniqueId()).size() + " more." : ""));
            return;
        }
        if (queuesOf(p.getUniqueId()).size() >= MAX_QUEUES) {
            EvadeHCF.bad(p, "You can queue up to " + MAX_QUEUES + " kits at once. Pick one again to leave it, or &f/leave &cfor all.");
            return;
        }
        queue.put(k, new Q(p.getUniqueId(), kit, ranked, System.currentTimeMillis()));
        int n = queuesOf(p.getUniqueId()).size();
        EvadeHCF.msg(p, "Queued for " + (ranked ? "&6Ranked " : "&7Unranked ") + KITS.get(kit).name() + "&7" + (n > 1 ? " &8(" + n + " queues; first match wins)" : "") + ". &f/leave &7to stop. You can queue up to " + MAX_QUEUES + " kits.");
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
    }

    private void leaveQueue(Player p, boolean tell) {
        boolean any = queue.values().removeIf(q -> q.u().equals(p.getUniqueId()));
        if (any && tell) EvadeHCF.msg(p, "Left the queue.");
    }

    /** ±75 ELO at first, +15 a second, capped at ±400; after 45 s anyone, so nobody waits forever on a quiet server. */
    private int range(Q q) {
        long s = (System.currentTimeMillis() - q.since()) / 1000;
        return s >= 45 ? Integer.MAX_VALUE : (int) Math.min(400, 75 + s * 15);
    }

    private int decayTick;
    private final Map<UUID, Long> lastCall = new HashMap<>();

    private void tick() {
        if (++decayTick % 600 == 1) decay();
        // drop anyone who wandered off the island or left
        queue.values().removeIf(q -> {
            Player p = Bukkit.getPlayer(q.u());
            return p == null || !kp.in(p) || !kp.safe(p.getLocation()) || busy(p);
        });
        List<Q> qs = new ArrayList<>(queue.values());
        Set<UUID> used = new HashSet<>();
        for (int i = 0; i < qs.size(); i++) {
            Q x = qs.get(i);
            if (used.contains(x.u())) continue;
            for (int j = i + 1; j < qs.size(); j++) {
                Q y = qs.get(j);
                if (used.contains(y.u()) || x.u().equals(y.u()) || !x.kit().equals(y.kit()) || x.ranked() != y.ranked()) continue;
                Player px = Bukkit.getPlayer(x.u()), py = Bukkit.getPlayer(y.u());
                if (px == null || py == null) continue;
                if (x.ranked()) {
                    if (ip(px).equals(ip(py))) continue; // same connection never meets in ranked
                    int d = Math.abs(elo(x.u(), x.kit()) - elo(y.u(), y.kit()));
                    if (d > Math.min(range(x), range(y))) continue;
                }
                used.add(x.u());
                used.add(y.u());
                start(KITS.get(x.kit()), x.ranked(), px, py, 1);
                break;
            }
        }
        Set<UUID> shown = new HashSet<>();
        for (Q q : new ArrayList<>(queue.values())) {
            Player p = Bukkit.getPlayer(q.u());
            if (p == null || !shown.add(q.u())) continue;
            int more = queuesOf(q.u()).size() - 1;
            long s = (System.currentTimeMillis() - q.since()) / 1000;
            int r = range(q);
            p.sendActionBar(EvadeHCF.c("&c&lQUEUE &8» " + (q.ranked() ? "&6Ranked " : "&7Unranked ") + KITS.get(q.kit()).name() + " &8• &f" + EvadeHCF.time(s)
                    + " &8• &f" + inQueue(q.kit(), q.ranked()) + " &7waiting" + (q.ranked() ? " &8• &7range &f" + (r == Integer.MAX_VALUE ? "any" : "±" + r) : "") + (more > 0 ? " &8• &a+" + more + " more" : "") + " &8• &f/leave"));
            // a ranked player waiting 20 s gets one clickable "join" line to everyone else in KitPvP/Practice (max once per 2 min)
            if (q.ranked() && s >= 20 && inQueue(q.kit(), true) == 1 && System.currentTimeMillis() - lastCall.getOrDefault(q.u(), 0L) > 120_000) {
                lastCall.put(q.u(), System.currentTimeMillis());
                Component line = EvadeHCF.c("&c&lDUELS &8» &f" + p.getName() + " &7is queuing " + KITS.get(q.kit()).name() + " &6Ranked&7. ")
                        .append(EvadeHCF.c("&a&l[JOIN]").clickEvent(ClickEvent.runCommand("/ranked " + q.kit())));
                for (Player o : Bukkit.getOnlinePlayers()) if (o != p && kp.in(o) && !busy(o) && !queued(o.getUniqueId())) o.sendMessage(line);
            }        }
        // matches
        for (Match m : new HashSet<>(matchOf.values())) {
            if (m.over || m.between) continue;
            if (m.countdown > 0) {
                m.countdown--;
                for (Player p : List.of(m.a, m.b)) {
                    if (m.countdown > 0) {
                        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&l" + m.countdown), EvadeHCF.c("&7" + m.kit.name() + (m.need > 1 ? " &8• &7round " + m.round : "")),
                                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(900), java.time.Duration.ZERO)));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                    } else {
                        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&a&lFIGHT!"), EvadeHCF.c(switch (m.kit.id()) {
                            case "boxing" -> "&7First to 100 hits, or 50 ahead";
                            case "sumo", "linesumo", "stick_fight", "pearl_fight" -> "&7Knock them off";
                            case "archer" -> "&7Bows only";
                            case "bridge" -> "&7Jump in their goal";
                            case "bedfight", "fireball_fight" -> "&7Break their bed, then finish them";
                            case "mlg_rush" -> "&7Break their bed";
                            case "spleef" -> "&7Dig the snow out from under them";
                            default -> "&7Good luck";
                        })));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 2f);
                    }
                }
                if (m.countdown <= 0 && m.kit.id().equals("bridge")) openCages(m);
                continue;
            }
            // Bridge: an arrow back every 4 seconds if you've used yours
            if (m.kit.id().equals("bridge") && m.seconds % 4 == 0)
                for (Player p : List.of(m.a, m.b)) if (!p.getInventory().contains(Material.ARROW)) p.getInventory().addItem(new ItemStack(Material.ARROW));
            m.seconds++;
            m.roundSeconds++;
            if (m.kit.id().equals("combo")) for (Player p : List.of(m.a, m.b)) if (p.getMaximumNoDamageTicks() != 4) p.setMaximumNoDamageTicks(4);
            sidebar(m);
            if (m.kit.border()) border(m);
            if (ROUNDS.contains(m.kit.id())) {
                if (m.roundSeconds >= m.kit.limit()) {
                    // the round ran out: whoever is closer to the middle takes it
                    double da = Math.hypot(m.a.getX() - m.arena.cx - 0.5, m.a.getZ() - m.arena.cz - 0.5), db = Math.hypot(m.b.getX() - m.arena.cx - 0.5, m.b.getZ() - m.arena.cz - 0.5);
                    roundLost(m, da > db ? m.a : m.b, "closer to the middle when time ran out");
                }
                continue;
            }
            if (m.seconds >= m.kit.limit()) {
                if (m.kit.id().equals("boxing")) {
                    int ha = m.hits.getOrDefault(m.a.getUniqueId(), 0), hb = m.hits.getOrDefault(m.b.getUniqueId(), 0);
                    if (ha != hb) end(m, ha > hb ? m.a : m.b, "more hits when time ran out");
                    else end(m, null, "time ran out level on hits");
                } else if (m.kit.id().equals("bridge") || m.kit.id().equals("mlg_rush")) {
                    int sa = m.score.getOrDefault(m.a.getUniqueId(), 0), sb = m.score.getOrDefault(m.b.getUniqueId(), 0);
                    if (sa != sb) end(m, sa > sb ? m.a : m.b, "ahead when time ran out");
                    else end(m, null, "time ran out level");
                } else if (BEDS.contains(m.kit.id()) && m.bedA != m.bedB) end(m, m.bedA ? m.a : m.b, "still had a bed when time ran out");
                else end(m, null, "time ran out");
            }
        }
    }

    /** One line in the action bar while fighting: their health, the hit count, your combo, pots left and their ping. */
    private void sidebar(Match m) {
        for (Player p : List.of(m.a, m.b)) {
            Player o = m.other(p);
            UUID u = p.getUniqueId();
            StringBuilder sb = new StringBuilder();
            if (m.kit.id().equals("boxing")) {
                int mine = m.hits.getOrDefault(u, 0), theirs = m.hits.getOrDefault(o.getUniqueId(), 0);
                sb.append("&e&lBOXING &8» &a").append(mine).append(" &8- &c").append(theirs).append(" &8(").append(mine >= theirs ? "&a+" : "&c").append(mine - theirs).append("&8)");
            } else if (ROUNDS.contains(m.kit.id()) || m.kit.id().equals("bridge") || m.kit.id().equals("mlg_rush") || m.need > 1) {
                sb.append(m.kit.name()).append(" &8» &a").append(m.score.getOrDefault(u, 0))
                        .append(" &7- &c").append(m.score.getOrDefault(o.getUniqueId(), 0)).append(" &8(&7first to ").append(m.need).append("&8)");
                if (m.kit.id().equals("bridge")) sb.append(String.format(Locale.ROOT, " &8| &f%s &c%.1f❤", o.getName(), o.getHealth() / 2));
            } else {
                if (BEDS.contains(m.kit.id())) {
                    boolean mine = p == m.a ? m.bedA : m.bedB, theirs = p == m.a ? m.bedB : m.bedA;
                    sb.append("&7beds &f").append(mine ? "&a✔" : "&c✘").append(" &8/ ").append(theirs ? "&a✔" : "&c✘").append(" &8| ");
                }
                sb.append(String.format(Locale.ROOT, "&f%s &c%.1f❤", o.getName(), o.getHealth() / 2));
            }
            sb.append(" &8| &7hits &f").append(m.hits.getOrDefault(u, 0)).append(" &8| &7combo &f").append(m.combo.getOrDefault(u, 0));
            if (m.kit.id().equals("nodebuff") || m.kit.id().equals("debuff")) sb.append(" &8| &7pots &f").append(potsLeft(p));
            int left = (ROUNDS.contains(m.kit.id()) ? m.kit.limit() - m.roundSeconds : m.kit.limit() - m.seconds);
            sb.append(" &8| &f").append(EvadeHCF.time(Math.max(0, left))).append(" &8| &7ping &f").append(o.getPing());
            p.sendActionBar(EvadeHCF.c(sb.toString()));
        }
        // O103: spectators see the round score in best-of matches (and the health of both players otherwise)
        if (!m.spectators.isEmpty()) {
            String line = m.need > 1
                    ? String.format(Locale.ROOT, "&f%s &a%d &7- &c%d &f%s &8(&7first to %d&8) &8| &7round &f%d", m.a.getName(), m.score.getOrDefault(m.a.getUniqueId(), 0),
                    m.score.getOrDefault(m.b.getUniqueId(), 0), m.b.getName(), m.need, m.round)
                    : String.format(Locale.ROOT, "&f%s &c%.1f❤ &8vs &f%s &c%.1f❤", m.a.getName(), m.a.getHealth() / 2, m.b.getName(), m.b.getHealth() / 2);
            var c = EvadeHCF.c("&b&lWATCHING &8» " + m.kit.name() + " &8| " + line);
            for (UUID s : m.spectators) {
                Player sp = Bukkit.getPlayer(s);
                if (sp != null) sp.sendActionBar(c);
            }
        }
    }

    /** Classic and OP: after 2 minutes the arena closes in to 9 blocks over 2 minutes; outside it hurts. */
    private void border(Match m) {
        int t = m.roundSeconds - 120;
        if (t < 0) return;
        int full = m.arena.half() * 2 + 1;
        double size = Math.max(9, full - t * ((full - 9) / 120.0));
        if (t == 0)
            for (Player p : List.of(m.a, m.b)) {
                WorldBorder wb = Bukkit.createWorldBorder();
                wb.setCenter(m.arena.cx + 0.5, m.arena.cz + 0.5);
                wb.setSize(full);
                wb.setSize(9, 120);
                wb.setWarningDistance(2);
                p.setWorldBorder(wb);
                p.sendMessage(EvadeHCF.c("&c&lBORDER &8» &7The arena is closing in!"));
                p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1f, 0.8f);
            }
        for (Player p : List.of(m.a, m.b))
            if (Math.abs(p.getX() - m.arena.cx - 0.5) > size / 2 || Math.abs(p.getZ() - m.arena.cz - 0.5) > size / 2) p.damage(2.0);
    }

    // ---------------------------------------------------------------- the fight

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (watching.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        String fk = ffa.get(p.getUniqueId());
        if (fk != null) {
            if (System.currentTimeMillis() < ffaSafe.getOrDefault(p.getUniqueId(), 0L)) {
                e.setCancelled(true);
                return;
            }
            e.setCancelled(false);
            if (fk.equals("sumo")) {
                if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) e.setDamage(0);
                else e.setCancelled(true);
                return;
            }
            if (e.getCause() == EntityDamageEvent.DamageCause.FALL) e.setCancelled(true);
            else if (e.getFinalDamage() >= p.getHealth()) {
                e.setCancelled(true);
                ffaDeath(p);
            }
            return;
        }
        Match m = matchOf.get(p.getUniqueId());
        if (m == null) return;
        if (!m.live() || m.dying.contains(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false); // the rest of KitPvP doesn't get a say in a duel
        String id = m.kit.id();
        if (NO_DAMAGE.contains(id) || id.equals("spleef")) {
            if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK && !id.equals("spleef")) e.setDamage(0);
            else e.setCancelled(true);
            return;
        }
        if (id.equals("fireball_fight") && (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION || e.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION))
            e.setDamage(Math.min(e.getDamage(), 4)); // fireballs are for knockback, not one-shots
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            if (RESPAWN.contains(id)) died(m, p, "was killed by " + m.other(p).getName());
            else roundLost(m, p, p.getName() + " was killed");
        }
    }

    /** Bridge, Bed Fight, Fireball Fight and MLG Rush: you come back at your spawn (in the bed modes, only while your bed stands). */
    private void died(Match m, Player p, String why) {
        if (m.over || !m.dying.add(p.getUniqueId())) return;
        if (hcf.fightLog != null) hcf.fightLog.recap(p, m.other(p));
        boolean red = p == m.a;
        Player o = m.other(p);
        String id = m.kit.id();
        if ((id.equals("bedfight") || id.equals("fireball_fight")) && !(red ? m.bedA : m.bedB)) {
            m.dying.remove(p.getUniqueId());
            end(m, o, p.getName() + " was eliminated");
            return;
        }
        for (Player x : List.of(m.a, m.b)) x.sendMessage(EvadeHCF.c(m.kit.name() + " &8» " + (red ? "&c" : "&9") + p.getName() + " &7" + why));
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (m.over || !p.isOnline()) return;
            prep(p, m.kit, red);
            p.teleport(m.arena.spawn(world, red ? 0 : 1));
            p.setNoDamageTicks(40);
            m.dying.remove(p.getUniqueId());
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null) return;
        Match mv = matchOf.get(v.getUniqueId());
        Match ma = matchOf.get(a.getUniqueId());
        if (watching.containsKey(a.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        String fv = ffa.get(v.getUniqueId()), fa = ffa.get(a.getUniqueId());
        if (fv != null || fa != null) {
            boolean ok = fv != null && fv.equals(fa) && System.currentTimeMillis() >= ffaSafe.getOrDefault(v.getUniqueId(), 0L);
            e.setCancelled(!ok);
            if (ok) {
                ffaSafe.remove(a.getUniqueId()); // hitting someone ends your own spawn protection
                lastHit.put(v.getUniqueId(), Map.entry(a.getUniqueId(), System.currentTimeMillis()));
            }
            return;
        }
        if (mv == null && ma == null) return;
        if (mv != ma) {
            e.setCancelled(true);
            return;
        }
        if (!mv.live()) {
            e.setCancelled(true);
            return;
        }
        if ((mv.kit.id().equals("archer") && e.getDamager() instanceof Player) || mv.kit.id().equals("spleef")) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
        if (v.getNoDamageTicks() > v.getMaximumNoDamageTicks() / 2) return; // a hit inside the immunity window doesn't land
        int h = mv.hits.merge(a.getUniqueId(), 1, Integer::sum);
        int c = mv.combo.merge(a.getUniqueId(), 1, Integer::sum);
        mv.combo.put(v.getUniqueId(), 0);
        mv.bestCombo.merge(a.getUniqueId(), c, Math::max);
        if (mv.kit.id().equals("boxing")) {
            int them = mv.hits.getOrDefault(v.getUniqueId(), 0);
            if (h >= 100) end(mv, a, "100 hits");
            else if (h - them >= 50) end(mv, a, "50 hits ahead");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSplash(PotionSplashEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player p)) return;
        Match m = matchOf.get(p.getUniqueId());
        if (m == null) return;
        boolean heal = false;
        for (PotionEffect fx : e.getPotion().getEffects()) if (fx.getType().equals(PotionEffectType.INSTANT_HEALTH)) heal = true;
        if (e.getPotion().getItem().getItemMeta() instanceof PotionMeta pm && pm.getBasePotionType() != null
                && pm.getBasePotionType().getPotionEffects().stream().anyMatch(fx -> fx.getType().equals(PotionEffectType.INSTANT_HEALTH))) heal = true;
        if (!heal) return;
        m.pots.merge(p.getUniqueId(), 1, Integer::sum);
        m.potHits.merge(p.getUniqueId(), e.getIntensity(p), Double::sum);
    }

    /** Soup: right-click a stew to heal 3.5 hearts at once. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSoup(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it == null || it.getType() != Material.MUSHROOM_STEW) return;
        Player p = e.getPlayer();
        Match m = matchOf.get(p.getUniqueId());
        boolean inFfa = "soup".equals(ffa.get(p.getUniqueId()));
        if (!inFfa && (m == null || !m.kit.id().equals("soup"))) return;
        e.setCancelled(true);
        if (!inFfa && !m.live()) return;
        var mh = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        double max = mh == null ? 20 : mh.getValue();
        if (p.getHealth() >= max) return;
        p.setHealth(Math.min(max, p.getHealth() + 7));
        if (e.getHand() != null) p.getInventory().setItem(e.getHand(), new ItemStack(Material.BOWL));
        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_DRINK, 0.6f, 1.2f);
    }

    /** The pearl cooldown for the kit (16 s, or 10 s in Combo), the same as the HCF map. */
    @EventHandler(ignoreCancelled = true)
    public void onPearl(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl pe) || !(pe.getShooter() instanceof Player p)) return;
        Match m = matchOf.get(p.getUniqueId());
        if (m == null && !ffa.containsKey(p.getUniqueId())) return;
        int cd = (m == null ? 16 : m.kit.pearl()) * 20;
        Bukkit.getScheduler().runTask(hcf, () -> p.setCooldown(Material.ENDER_PEARL, cd));
    }

    /** OP's flint and steel may light fires inside its own arena; they're cleared when the round or match ends. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFire(BlockPlaceEvent e) {
        Match m = matchOf.get(e.getPlayer().getUniqueId());
        if (m == null || !m.kit.id().equals("op") || e.getBlockPlaced().getType() != Material.FIRE) return;
        Block b = e.getBlockPlaced();
        boolean inside = Math.abs(b.getX() - m.arena.cx) < m.arena.half() && Math.abs(b.getZ() - m.arena.cz) < m.arena.half() && b.getY() <= m.arena.cy + 8;
        e.setCancelled(!m.live() || !inside);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        String fk = ffa.get(p.getUniqueId());
        if (fk != null) {
            Arena fa = ffaArena(fk);
            if (fa != null && e.getTo().getY() < fa.cy() + fa.lose()) ffaDeath(p);
            return;
        }
        Match m = matchOf.get(p.getUniqueId());
        if (m == null || m.over) return;
        Location to = e.getTo(), from = e.getFrom();
        if (m.kit.id().equals("bridge") && m.live() && !m.dying.contains(p.getUniqueId())) {
            boolean red = p == m.a;
            int[][] k = m.arena.marks();
            if (m.arena.inBox(to, k[red ? 2 : 0], k[red ? 3 : 1])) { // their goal
                roundLost(m, m.other(p), p.getName() + " scored");
                return;
            }
            if (m.arena.inBox(to, k[red ? 0 : 2], k[red ? 1 : 3])) { // jumped in your own goal: back to your spawn
                died(m, p, "jumped in their own goal");
                return;
            }
        }
        if (m.countdown > 0 && !m.between && (to.getX() != from.getX() || to.getZ() != from.getZ())) {
            Location back = from.clone();
            back.setYaw(to.getYaw());
            back.setPitch(to.getPitch());
            e.setTo(back);
            return;
        }
        boolean off = to.getY() < m.arena.cy + m.arena.lose();
        if (off) {
            if (!m.live()) {
                p.teleport(p == m.a ? m.arena.spawnA(world) : m.arena.spawnB(world));
                return;
            }
            if (RESPAWN.contains(m.kit.id())) died(m, p, "fell into the void");
            else roundLost(m, p, p.getName() + (m.kit.id().endsWith("sumo") ? " fell off" : " fell"));
            return;
        }
        // nobody stalls on a wall top or the barrier ring: out of the fighting box puts you back on your mark
        if (m.live() && outOfBox(m.arena, to)) {
            p.teleport(p == m.a ? m.arena.spawnA(world) : m.arena.spawnB(world));
            EvadeHCF.bad(p, "Stay inside the arena.");
        }
    }

    /** True while p fights a duel in the HCF kit, the one KitPvP fight where HCF classes apply. */
    boolean classFight(Player p) {
        Match m = matchOf.get(p.getUniqueId());
        return m != null && !m.over && m.kit.id().equals("hcf");
    }

    /** Self-test: a spot past the first arena's edge counts as out of the box. */
    boolean firstArenaGuarded() {
        for (Arena a : arenas) return outOfBox(a, new Location(world, a.cx() + a.half() + 5, a.cy() + 2, a.cz()));
        return true;
    }

    /** Past the arena's edge, standing on its barrier ring, or far above any map's tallest hill. */
    static boolean outOfBox(Arena a, Location l) {
        if (Math.abs(l.getBlockX() - a.cx()) > a.half() + 1 || Math.abs(l.getBlockZ() - a.cz()) > a.halfZ() + 1 || l.getY() > a.cy() + 40) return true;
        if (l.getY() < a.cy() + 3) return false; // barrier floors and low edges are part of some maps
        Material under = l.clone().add(0, -0.2, 0).getBlock().getType();
        return under == Material.BARRIER || l.getBlock().getType() == Material.BARRIER;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearlOut(org.bukkit.event.player.PlayerTeleportEvent e) {
        if (e.getCause() != org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        Match m = matchOf.get(e.getPlayer().getUniqueId());
        if (m == null || m.over || !outOfBox(m.arena, e.getTo())) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "That pearl would land outside the arena.");
    }

    // ---------------------------------------------------------------- building, beds, fireballs

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBuild(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (ffa.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        Match m = matchOf.get(p.getUniqueId());
        if (m == null || !BUILD.contains(m.kit.id())) return;
        Block b = e.getBlockPlaced();
        boolean ok = m.live() && m.arena.inside(b);
        if (ok && m.kit.id().equals("bridge")) {
            int[][] k = m.arena.marks();
            Location l = b.getLocation();
            if (m.arena.inBox(l, k[0], k[1]) || m.arena.inBox(l, k[2], k[3])) ok = false; // no plugging the goals
        }
        e.setCancelled(!ok);
        if (ok) m.placed.add(b);
        else if (m.live()) p.sendActionBar(EvadeHCF.c("&cYou can't build there."));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDig(org.bukkit.event.block.BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (ffa.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        Match m = matchOf.get(p.getUniqueId());
        if (m == null) return;
        Block b = e.getBlock();
        String id = m.kit.id();
        if (!m.live()) {
            e.setCancelled(true);
            return;
        }
        if (BEDS.contains(id) && Tag.BEDS.isTagged(b.getType())) {
            e.setCancelled(true);
            boolean redBed = b.getType() == Material.RED_BED, red = p == m.a;
            if (redBed == red) {
                p.sendActionBar(EvadeHCF.c("&cThat's your own bed."));
                return;
            }
            if (b.getBlockData() instanceof org.bukkit.block.data.type.Bed bd) {
                Block other = b.getRelative(bd.getPart() == org.bukkit.block.data.type.Bed.Part.FOOT ? bd.getFacing() : bd.getFacing().getOppositeFace());
                other.setType(Material.AIR, false);
            }
            b.setType(Material.AIR, false);
            Player owner = m.other(p);
            world.playSound(b.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1.2f);
            if (id.equals("mlg_rush")) {
                roundLost(m, owner, p.getName() + " broke the bed");
                return;
            }
            if (red) m.bedB = false;
            else m.bedA = false;
            for (Player x : List.of(m.a, m.b)) x.sendMessage(EvadeHCF.c(m.kit.name() + " &8» &f" + p.getName() + " &7broke " + owner.getName() + "'s bed!"));
            owner.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lBED DESTROYED"), EvadeHCF.c("&7You won't come back if you die")));
            return;
        }
        boolean ok = m.placed.remove(b) || (id.equals("spleef") && b.getType() == Material.SNOW_BLOCK && m.arena.inside(b));
        e.setCancelled(!ok);
        if (ok) e.setDropItems(false);
    }

    /** Fireball Fight: right-click a fire charge to throw a fireball (half a second between throws). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFireball(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it == null || it.getType() != Material.FIRE_CHARGE) return;
        Player p = e.getPlayer();
        Match m = matchOf.get(p.getUniqueId());
        if (m == null || !m.kit.id().equals("fireball_fight")) return;
        e.setCancelled(true);
        if (!m.live() || p.hasCooldown(Material.FIRE_CHARGE)) return;
        org.bukkit.entity.Fireball f = p.launchProjectile(org.bukkit.entity.Fireball.class);
        f.setYield(2f);
        f.setIsIncendiary(false);
        p.setCooldown(Material.FIRE_CHARGE, 10);
        it.setAmount(it.getAmount() - 1);
    }

    /** A fireball only breaks blocks the players placed (never the map or a bed), and drops nothing. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlast(org.bukkit.event.entity.EntityExplodeEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Fireball f) || !(f.getShooter() instanceof Player p)) return;
        Match m = matchOf.get(p.getUniqueId());
        if (m == null) {
            e.blockList().clear();
            return;
        }
        e.setCancelled(false);
        e.blockList().removeIf(b -> !m.placed.contains(b));
        m.placed.removeAll(e.blockList());
        e.setYield(0);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        leaveQueue(p, false);
        requests.remove(p.getUniqueId());
        Match w = watching.remove(p.getUniqueId());
        if (w != null) w.spectators.remove(p.getUniqueId());
        if (ffa.containsKey(p.getUniqueId())) {
            Map.Entry<UUID, Long> lh = lastHit.get(p.getUniqueId());
            if (lh != null && System.currentTimeMillis() - lh.getValue() < 15_000) ffaDeath(p); // logging out mid-fight counts as a death
            leaveFfa(p);
        }
        Match m = matchOf.get(p.getUniqueId());
        if (m != null && !m.over) {
            end(m, m.other(p), p.getName() + " left");
            // repeat leavers: the 3rd leave in a day blocks the queue for 10 minutes
            String k = key(p.getUniqueId(), "duels.leaves." + LocalDate.now());
            int n = data.getInt(k, 0) + 1;
            data.set(k, n);
            var lv = data.getConfigurationSection(key(p.getUniqueId(), "duels.leaves"));
            if (lv != null) for (String day : lv.getKeys(false)) if (!day.equals(LocalDate.now().toString())) data.set(key(p.getUniqueId(), "duels.leaves." + day), null);
            if (n >= 3) data.set(key(p.getUniqueId(), "duels.blocked-until"), System.currentTimeMillis() + 10 * 60_000L);
            kp.save();
        }
        matchOf.remove(p.getUniqueId());
        if (m != null && kp.in(p)) home(p); // never log back in stuck in an arena with a kit
        p.setMaximumNoDamageTicks(20);
    }

    // ---------------------------------------------------------------- requests

    record Req(UUID from, String kit, int bestOf, long at, String code) {}

    /** target -> requests to them */
    private final Map<UUID, Map<UUID, Req>> requests = new HashMap<>();

    private void challenge(Player p, Player t, String kit, int bestOf) {
        challenge(p, t, kit, bestOf, null);
    }

    private static final java.util.regex.Pattern TIER = java.util.regex.Pattern.compile("(?i)[HL]T[1-5]");

    /** Staff tier tests: /tiertest <player> <kit> starts a best-of-3 unranked fight now; /tiertest set <player> <kit> <HT1..LT5|clear> records the result. */
    /** tested player -> {staff uuid, kit, expires} */
    private final Map<UUID, Object[]> tierOffers = new HashMap<>();

    private void tierTest(Player p, String[] a) {
        if (a.length >= 1 && a[0].equalsIgnoreCase("accept")) {
            Object[] o = tierOffers.remove(p.getUniqueId());
            Player st = o == null ? null : Bukkit.getPlayer((UUID) o[0]);
            if (o == null || (long) o[2] < System.currentTimeMillis() || st == null) {
                EvadeHCF.bad(p, "That tier test offer has run out.");
                return;
            }
            if (!ready(p, true)) return;
            if (!ready(st, false)) {
                EvadeHCF.bad(p, st.getName() + " isn't ready any more.");
                return;
            }
            EvadeHCF.msg(st, p.getName() + " accepted the tier test.");
            start(KITS.get((String) o[1]), false, st, p, 3);
            return;
        }
        if (!EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "Tier tests are run by staff. Ask in /helpop or Discord.");
            return;
        }
        if (a.length >= 4 && a[0].equalsIgnoreCase("set")) {
            var t = Bukkit.getOfflinePlayerIfCached(a[1]);
            String kit = a[2].toLowerCase(Locale.ROOT);
            if (t == null || !KITS.containsKey(kit)) {
                EvadeHCF.bad(p, "Use &f/tiertest set <player> <kit> <HT1-LT5|clear>&c (they must have played here).");
                return;
            }
            if (t.getUniqueId().equals(p.getUniqueId()) && !p.isOp()) {
                EvadeHCF.bad(p, "You can't set your own tier.");
                return;
            }
            boolean clear = a[3].equalsIgnoreCase("clear");
            if (!clear && !TIER.matcher(a[3]).matches()) {
                EvadeHCF.bad(p, "Tiers are HT1 (best) to LT5.");
                return;
            }
            String tier = clear ? null : a[3].toUpperCase(Locale.ROOT);
            data.set(key(t.getUniqueId(), "duels." + kit + ".tested"), tier);
            data.set(key(t.getUniqueId(), "duels." + kit + ".tested-by"), clear ? null : p.getName());
            kp.save();
            EvadeHCF.msg(p, clear ? "Cleared " + t.getName() + "'s " + KITS.get(kit).name() + " &7tier." : "Set " + t.getName() + "'s " + KITS.get(kit).name() + " &7tier to &b" + tier + "&7.");
            Player on = t.getPlayer();
            if (on != null && !clear) EvadeHCF.msg(on, "&bTier test result: &f" + tier + " &7in " + KITS.get(kit).name() + "&7. It shows on &f/elo&7.");
            hcf.getLogger().info("Tier test: " + p.getName() + " set " + t.getName() + " " + kit + " -> " + (clear ? "cleared" : tier));
            return;
        }
        Player t = a.length > 0 ? Bukkit.getPlayerExact(a[0]) : null;
        String kit = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "nodebuff";
        if (t == null || t == p || !KITS.containsKey(kit)) {
            EvadeHCF.bad(p, "Use &f/tiertest <player> <kit>&c to fight them now (best of 3), then &f/tiertest set <player> <kit> <HT1-LT5>&c.");
            return;
        }
        if (!ready(p, true)) return;
        if (!ready(t, false)) {
            EvadeHCF.bad(p, t.getName() + " needs to be on the KitPvP spawn island and out of combat.");
            return;
        }
        tierOffers.put(t.getUniqueId(), new Object[]{p.getUniqueId(), kit, System.currentTimeMillis() + 10_000});
        t.sendMessage(EvadeHCF.c("&b&lTIER TEST &8» &f" + p.getName() + " &7wants to tier test you in " + KITS.get(kit).name() + " &7(best of 3, unranked). ")
                .append(EvadeHCF.c("&a&l[ACCEPT]").clickEvent(ClickEvent.runCommand("/tiertest accept"))
                        .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Start the tier test (10 seconds)")))));
        EvadeHCF.msg(p, "Sent " + t.getName() + " a tier test offer. It lasts 10 seconds.");
    }

    private void challenge(Player p, Player t, String kit, int bestOf, String code) {
        if (!ready(p, true)) return;
        if (t == p) {
            EvadeHCF.bad(p, "You can't duel yourself.");
            return;
        }
        if (Ignores.blocks(t, p) && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, t.getName() + " isn't taking duel requests from you.");
            return;
        }
        if (!kp.in(t)) {
            EvadeHCF.bad(p, t.getName() + " isn't in KitPvP.");
            return;
        }
        if (!data.getBoolean(key(t.getUniqueId(), "duels.requests"), true)) {
            EvadeHCF.bad(p, t.getName() + " has duel requests turned off.");
            return;
        }
        bestOf = bestOf >= 5 ? 5 : bestOf >= 3 ? 3 : 1;
        requests.computeIfAbsent(t.getUniqueId(), x -> new HashMap<>()).put(p.getUniqueId(), new Req(p.getUniqueId(), kit, bestOf, System.currentTimeMillis(), code));
        String bo = (bestOf > 1 ? " &7(best of " + bestOf + ")" : "") + (code == null ? "" : " &d(custom " + code.toUpperCase(Locale.ROOT) + ": " + custom.get(code).describe() + ")");
        EvadeHCF.msg(p, "Sent " + t.getName() + " a " + KITS.get(kit).name() + bo + " &7duel request. It lasts 30 seconds.");
        t.sendMessage(EvadeHCF.c("&c&lDUEL &8» &f" + p.getName() + " &7wants to fight you in " + KITS.get(kit).name() + bo + "&7. ")
                .append(EvadeHCF.c("&a&l[ACCEPT]").clickEvent(ClickEvent.runCommand("/duel accept " + p.getName()))
                        .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Accept the duel")))));
        t.playSound(t.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
    }

    private void accept(Player p, String from) {
        Player f = Bukkit.getPlayerExact(from);
        Map<UUID, Req> mine = requests.get(p.getUniqueId());
        Req r = f == null || mine == null ? null : mine.get(f.getUniqueId());
        if (r == null || System.currentTimeMillis() - r.at() > 30_000) {
            EvadeHCF.bad(p, "That duel request has run out.");
            return;
        }
        mine.remove(f.getUniqueId());
        if (!ready(p, true)) return;
        if (!ready(f, false)) {
            EvadeHCF.bad(p, f.getName() + " isn't on the spawn island any more.");
            return;
        }
        start(KITS.get(r.kit()), false, f, p, r.bestOf(), r.code() != null && custom != null && custom.get(r.code()) != null ? r.code() : null);
    }

    // ---------------------------------------------------------------- spectating

    private void spectate(Player p, Player t) {
        if (cup != null && cup.inCup(p.getUniqueId())) {
            EvadeHCF.bad(p, "You're still in the Practice Cup: your next match starts soon. The final can be watched once you're out.");
            return;
        }
        Match m = t == null ? null : matchOf.get(t.getUniqueId());
        if (m == null || m.over) {
            EvadeHCF.bad(p, "They aren't in a match.");
            return;
        }
        if (!ready(p, true)) return;
        leaveQueue(p, false);
        watching.put(p.getUniqueId(), m);
        m.spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(new Location(world, m.arena.cx + 0.5, m.arena.cy + 10, m.arena.cz + 0.5, 0, 50));
        EvadeHCF.msg(p, "Spectating &f" + m.a.getName() + " &7vs &f" + m.b.getName() + "&7. &f/leave &7to go back.");
        for (Player x : List.of(m.a, m.b)) x.sendMessage(EvadeHCF.c("&7" + p.getName() + " is spectating."));
    }

    // ---------------------------------------------------------------- menus

    private static final class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Runnable> left = new HashMap<>(), right = new HashMap<>(), shift = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack named(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        it.setItemMeta(im);
        return it;
    }

    private Menu menu(int size, String title) {
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, size, EvadeHCF.c(title));
        ItemStack pane = named(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < size; i++) m.inv.setItem(i, pane);
        return m;
    }

    private int inQueue(String kit, boolean ranked) {
        int n = 0;
        for (Q q : queue.values()) if (q.kit().equals(kit) && q.ranked() == ranked) n++;
        return n;
    }

    private int playing(String kit) {
        int n = 0;
        for (Match m : matchOf.values()) if (m.kit.id().equals(kit)) n++;
        return n;
    }

    private static final int[] KIT_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
    private static final int[] FFA_SLOTS = {38, 39, 41, 42};

    void openQueue(Player p) {
        UUID u = p.getUniqueId();
        boolean ranked = rankedUnlocked(p);
        if (bedrockQueue(p, ranked)) return;
        Menu m = menu(54, "&8Practice");
        m.inv.setItem(4, named(Material.NETHER_STAR, "&c&lKitPvP Duels", List.of("&7Left-click a kit: &fUnranked",
                ranked ? "&7Right-click a kit: &6Ranked &7(ELO)" : "&7Ranked: &cafter 10 unranked wins &8(" + data.getInt(key(u, "duels.unranked-wins"), 0) + "/10)",
                " ", "&7Your rating: &e" + globalElo(u) + " " + division(globalElo(u)), "&7Wins: &f" + data.getInt(key(u, "duels.wins"), 0)
                        + " &8• &7best streak: &f" + data.getInt(key(u, "duels.beststreak"), 0), " ", "&7Challenge someone: &f/duel <name> [kit] [1|3|5]")));
        // O102: the busiest kits right now (queued + fighting), across the top row
        List<DKit> hot = new ArrayList<>(KITS.values());
        hot.removeIf(k -> inQueue(k.id(), false) + inQueue(k.id(), true) + playing(k.id()) == 0);
        hot.sort((x, y) -> Integer.compare(inQueue(y.id(), false) + inQueue(y.id(), true) + playing(y.id()), inQueue(x.id(), false) + inQueue(x.id(), true) + playing(x.id())));
        int[] HOT = {1, 2, 3, 5, 6, 7};
        for (int h = 0; h < Math.min(HOT.length, hot.size()); h++) {
            DKit k = hot.get(h);
            int busy = inQueue(k.id(), false) + inQueue(k.id(), true) + playing(k.id());
            var it = named(k.icon(), "&6&lPopular: " + k.name(), List.of("&f" + inQueue(k.id(), false) + " &7unranked + &f" + inQueue(k.id(), true) + " &7ranked queued", "&f" + playing(k.id()) + " &7fighting now",
                    " ", "&eClick: queue Unranked" + (RANKED_KITS.contains(k.id()) && ranked ? " &8• &6Right: Ranked" : "")));
            it.setAmount(Math.max(1, Math.min(64, busy)));
            m.inv.setItem(HOT[h], it);
            m.left.put(HOT[h], () -> {
                p.closeInventory();
                joinQueue(p, k.id(), false);
            });
            if (RANKED_KITS.contains(k.id())) m.right.put(HOT[h], () -> {
                p.closeInventory();
                joinQueue(p, k.id(), true);
            });
        }
        int i = 0;
        for (DKit k : KITS.values()) {
            if (i >= KIT_SLOTS.length) break;
            int s = KIT_SLOTS[i++];
            List<String> lore = new ArrayList<>();
            for (String line : wrap(k.about(), 38)) lore.add("&7" + line);
            lore.add(" ");
            lore.add("&7Unranked: &f" + inQueue(k.id(), false) + " queued");
            boolean rk = RANKED_KITS.contains(k.id());
            lore.add(rk ? "&6Ranked: &f" + inQueue(k.id(), true) + " queued" : "&8Unranked only");
            lore.add("&7Fighting now: &f" + playing(k.id()));
            int shown = 0, rn = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE; // P57: who is waiting right now
            for (Q q : queue.values()) {
                if (!q.kit().equals(k.id()) || q.u().equals(u)) continue;
                if (q.ranked()) { // ranked: only a count and an Elo range, so nobody can snipe a name
                    int e2 = elo(q.u(), k.id());
                    rn++;
                    lo = Math.min(lo, e2);
                    hi = Math.max(hi, e2);
                    continue;
                }
                Player w = Bukkit.getPlayer(q.u());
                if (w == null || !p.canSee(w) || shown >= 3) continue;
                shown++;
                lore.add("&8• &f" + w.getName() + " &7is waiting");
            }
            if (rn > 0) lore.add("&8• &6" + rn + " ranked waiting &7(" + (lo == hi ? String.format(Locale.ROOT, "%,d", lo) : String.format(Locale.ROOT, "%,d–%,d", lo, hi)) + ")");
            lore.add(" ");
            int e = elo(u, k.id());
            lore.add("&7Your ELO: &e" + e + " " + division(e) + " &8(" + data.getInt(key(u, "duels." + k.id() + ".wins"), 0) + "W "
                    + data.getInt(key(u, "duels." + k.id() + ".losses"), 0) + "L)");
            List<Map.Entry<String, Integer>> t = top(k.id(), 3);
            for (int j = 0; j < t.size(); j++) lore.add("&8#" + (j + 1) + " &f" + t.get(j).getKey() + " &e" + t.get(j).getValue());
            lore.add(" ");
            boolean inU = queue.containsKey(qk(u, k.id(), false)), inR = queue.containsKey(qk(u, k.id(), true));
            if (inU || inR) lore.add("&a&l✔ You're queued" + (inR ? " &6(Ranked)" : "") + " &7(click again to leave)");
            lore.add("&eLeft: Unranked" + (ranked && rk ? " &8• &6Right: Ranked" : "") + " &8• &7queue up to " + MAX_QUEUES + " kits");
            var item = named(k.icon(), k.name(), lore);
            if (inU || inR) {
                item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.UNBREAKING, 1);
                item.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }
            m.inv.setItem(s, item);
            m.left.put(s, () -> {
                p.closeInventory();
                joinQueue(p, k.id(), false);
            });
            m.right.put(s, () -> {
                p.closeInventory();
                joinQueue(p, k.id(), true);
            });
        }
        List<String> recent = data.getStringList(key(u, "duels.recent"));
        if (!recent.isEmpty()) {
            List<String> rl = new ArrayList<>(List.of("&7You played last:"));
            for (String r : recent) if (KITS.containsKey(r)) rl.add(" &8• " + KITS.get(r).name());
            rl.add(" ");
            rl.add("&eClick: queue " + (KITS.containsKey(recent.get(0)) ? KITS.get(recent.get(0)).name() : recent.get(0)) + " &eagain");
            m.inv.setItem(45, named(Material.CLOCK, "&e&lRecent modes", rl));
            m.left.put(45, () -> {
                p.closeInventory();
                if (KITS.containsKey(recent.get(0))) joinQueue(p, recent.get(0), false);
            });
        }
        m.inv.setItem(53, named(Material.WRITABLE_BOOK, "&b&lMatch history", List.of("&7Your last 20 matches with", "&7results, ELO and inventories.", " ", "&eClick to see them")));
        m.left.put(53, () -> {
            p.closeInventory();
            history(p);
        });
        int f = 0;
        for (var fe : FFA_KITS.entrySet()) {
            int s = FFA_SLOTS[f++];
            String kit = fe.getKey();
            m.inv.setItem(s, named(KITS.get(kit).icon(), fe.getValue(), List.of("&7Always open: jump in, fight everyone.", "&7A kill refills your health.",
                    " ", "&7Playing now: &f" + inFfa(kit), "&7Your kills: &f" + data.getInt(key(u, "ffa.kills"), 0) + " &8• &7deaths: &f" + data.getInt(key(u, "ffa.deaths"), 0),
                    " ", "&eClick to join &8• &f/leave &7to go back")));
            m.left.put(s, () -> {
                p.closeInventory();
                joinFfa(p, kit);
            });
        }
        int needF = hcf.getConfig().getInt("practice-ffa-min-players", 6), hereF = practiceCount();
        m.inv.setItem(40, named(Material.NETHERITE_SWORD, "&c&lFree For All", List.of("&7The four kits either side of this.", "&7Or: &f/practice ffa <kit>",
                hereF >= needF ? "&aOpen &8(" + hereF + " in Practice)" : "&cOpens with " + needF + "+ in Practice &8(" + hereF + " now)")));
        // O97: one click to invite every online teammate from your HCF team
        Team tm = hcf.team(p);
        int mates = 0;
        if (tm != null) for (UUID mu : tm.members.keySet()) if (!mu.equals(u) && Bukkit.getPlayer(mu) != null) mates++;
        m.inv.setItem(46, named(Material.PURPLE_BANNER, "&d&lParty up my HCF team", tm == null ? List.of("&7You're not in an HCF team.", "&7Make a party by hand: &f/party invite <name>")
                : List.of("&7Invites the &f" + mates + " &7online member" + (mates == 1 ? "" : "s") + " of &f" + tm.name + "&7.", "&7Then &f/party split &7or &f/party fight <leader>&7.", " ", "&eClick to invite")));
        m.left.put(46, () -> {
            p.closeInventory();
            if (parties != null) parties.command(p, new String[]{"team"});
        });
        m.inv.setItem(47, named(Material.ZOMBIE_HEAD, "&c&lPractice Bot", List.of("&7Warm up against a bot, Diamond kit.", "&7Unranked, nothing lost.", " ",
                "&eLeft: Normal &8• &eRight: Hard", "&7Easy: &f/bot easy")));
        m.left.put(47, () -> {
            p.closeInventory();
            if (bots != null) bots.command(p, new String[]{"normal"});
        });
        m.right.put(47, () -> {
            p.closeInventory();
            if (bots != null) bots.command(p, new String[]{"hard"});
        });
        boolean req = data.getBoolean(key(u, "duels.requests"), true);
        m.inv.setItem(48, named(req ? Material.LIME_DYE : Material.GRAY_DYE, req ? "&aDuel requests: ON" : "&7Duel requests: OFF", List.of("&7Click to switch.")));
        m.left.put(48, () -> {
            data.set(key(u, "duels.requests"), !req);
            kp.save();
            openQueue(p);
        });
        int running = new HashSet<>(matchOf.values()).size();
        m.inv.setItem(49, named(Material.ENDER_EYE, "&bSpectate", List.of("&7" + running + " match" + (running == 1 ? "" : "es") + " running.", "&f/spectate <name>")));
        m.inv.setItem(51, named(Material.CHEST, "&6&lKit Editor", List.of("&7Lay out any kit your way:", "&7hotbar, pots, pearls.", "&7Every match uses your order.", " ", "&eClick to edit")));
        m.left.put(51, () -> {
            p.closeInventory();
            if (editor != null) editor.openPicker(p);
        });
        m.inv.setItem(50, named(Material.BOOK, "&fYour ratings", List.of("&7Every kit's ELO: &f/elo")));
        m.left.put(50, () -> {
            p.closeInventory();
            command(p, "elo", new String[0]);
        });
        p.openInventory(m.inv);
    }

    private static List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            if (line.length() + word.length() + 1 > w && line.length() > 0) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    private void openKitPick(Player p, Player t) {
        Menu m = menu(45, "&8Duel " + t.getName());
        int i = 0;
        for (DKit k : KITS.values()) {
            if (i >= KIT_SLOTS.length) break;
            int s = KIT_SLOTS[i++];
            List<String> lore = new ArrayList<>();
            for (String line : wrap(k.about(), 38)) lore.add("&7" + line);
            lore.add(" ");
            lore.add("&eLeft: best of 1 &8• &eRight: best of 3");
            lore.add("&eShift-click: best of 5");
            m.inv.setItem(s, named(k.icon(), k.name(), lore));
            m.left.put(s, () -> {
                p.closeInventory();
                challenge(p, t, k.id(), 1);
            });
            m.right.put(s, () -> {
                p.closeInventory();
                challenge(p, t, k.id(), 3);
            });
            m.shift.put(s, () -> {
                p.closeInventory();
                challenge(p, t, k.id(), 5);
            });
        }
        p.openInventory(m.inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        Runnable r = e.isShiftClick() && m.shift.containsKey(e.getRawSlot()) ? m.shift.get(e.getRawSlot()) : (e.isRightClick() ? m.right : m.left).get(e.getRawSlot());
        if (r != null) r.run();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- commands (routed here from KitPvP)

    boolean command(Player p, String label, String[] a) {
        switch (label) {
            case "queue", "q", "ranked", "unranked", "duels", "practice", "prac" -> {
                if (a.length > 0 && a[0].equalsIgnoreCase("history")) history(p);
                else if (a.length > 0 && a[0].equalsIgnoreCase("ffa")) {
                    if (a.length > 1) joinFfa(p, a[1].toLowerCase(Locale.ROOT));
                    else openQueue(p);
                } else if (a.length > 0 && KITS.containsKey(a[0].toLowerCase(Locale.ROOT))) joinQueue(p, a[0].toLowerCase(Locale.ROOT), label.equals("ranked"));
                else openQueue(p);
                return true;
            }
            case "leave" -> {
                Match w = watching.remove(p.getUniqueId());
                if (w != null) {
                    w.spectators.remove(p.getUniqueId());
                    home(p);
                    return true;
                }
                if (leaveFfa(p)) EvadeHCF.msg(p, "Left the FFA.");
                else if (lms != null && lms.in(p)) lms.command(p, new String[]{"leave"});
                else if (parties != null && parties.leaveFight(p)) EvadeHCF.msg(p, "Left the party fight.");
                else if (bots != null && bots.leave(p)) { }
                else if (queued(p.getUniqueId())) leaveQueue(p, true);
                else EvadeHCF.bad(p, "You're not in a queue.");
                return true;
            }
            case "spectate", "spec" -> {
                if (a.length < 1) EvadeHCF.bad(p, "Use &f/spectate <name>&c.");
                else spectate(p, Bukkit.getPlayerExact(a[0]));
                return true;
            }
            case "elo", "rating" -> {
                Player t = a.length > 0 && Bukkit.getPlayerExact(a[0]) != null ? Bukkit.getPlayerExact(a[0]) : p;
                UUID u = t.getUniqueId();
                StringBuilder sb = new StringBuilder("&c&lELO &8» &f" + t.getName() + " &7(" + globalElo(u) + " " + division(globalElo(u)) + "&7)");
                for (DKit k : KITS.values()) {
                    int g = data.getInt(key(u, "duels." + k.id() + ".games"), 0);
                    sb.append("\n &8• ").append(k.name()).append(" &e").append(elo(u, k.id()))
                            .append(g > 0 && g < 10 ? " &8(placement " + g + "/10)" : RANKED_KITS.contains(k.id()) && g >= 10 ? " " + tier(elo(u, k.id()), g) : "");
                    String tested = data.getString(key(u, "duels." + k.id() + ".tested"));
                    if (tested != null) sb.append(" &b[Tested ").append(tested).append("]");
                }
                p.sendMessage(EvadeHCF.c(sb.toString()));
                return true;
            }
            case "duel", "1v1", "fight" -> {
                if (a.length == 0) {
                    openQueue(p);
                    return true;
                }
                if (a[0].equalsIgnoreCase("inv") && a.length > 1) {
                    openSnap(p, a[1]);
                    return true;
                }
                if (a[0].equalsIgnoreCase("accept") && a.length > 1) {
                    accept(p, a[1]);
                    return true;
                }
                if (a[0].equalsIgnoreCase("toggle")) {
                    boolean req = !data.getBoolean(key(p.getUniqueId(), "duels.requests"), true);
                    data.set(key(p.getUniqueId(), "duels.requests"), req);
                    kp.save();
                    EvadeHCF.msg(p, "Duel requests " + (req ? "&aon" : "&coff") + "&7.");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[0]);
                if (t == null) {
                    EvadeHCF.bad(p, "Nobody called " + a[0] + " is online.");
                    return true;
                }
                int bo = 1;
                if (a.length > 2) try {
                    bo = Integer.parseInt(a[2]);
                } catch (NumberFormatException ignored) {
                }
                if (a.length > 1 && KITS.containsKey(a[1].toLowerCase(Locale.ROOT))) challenge(p, t, a[1].toLowerCase(Locale.ROOT), bo);
                else if (a.length > 1 && custom != null && CustomKits.looksLikeCode(a[1])) {
                    CustomKits.Mods m = custom.get(a[1]);
                    if (m == null || !KITS.containsKey(m.base())) EvadeHCF.bad(p, "No custom kit with the code &f" + a[1] + "&c.");
                    else challenge(p, t, m.base(), bo, a[1].toUpperCase(Locale.ROOT));
                }
                else if (ready(p, true)) openKitPick(p, t);
                return true;
            }
            case "kiteditor", "editkit", "layout" -> {
                if (editor != null) editor.openPicker(p);
                return true;
            }
            case "bot", "pbot" -> {
                if (bots != null) bots.command(p, a);
                return true;
            }
            case "champions", "monthly" -> {
                if (kp.seasons != null) kp.seasons.champions(p);
                return true;
            }
            case "tiertest", "tt" -> {
                tierTest(p, a);
                return true;
            }
            case "customkit", "ck" -> {
                if (custom != null) custom.command(p, a);
                return true;
            }
            case "lms", "lastmanstanding" -> {
                if (lms != null) lms.command(p, a);
                return true;
            }
            case "party", "pt", "partyfight" -> {
                if (parties != null) parties.command(p, a);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    static final Set<String> LABELS = Set.of("kiteditor", "editkit", "layout", "champions", "monthly", "tiertest", "tt", "customkit", "ck", "lms", "lastmanstanding", "bot", "pbot", "party", "partyfight", "queue", "q", "ranked", "unranked", "duels", "practice", "prac", "leave", "spectate", "spec", "elo", "rating", "duel", "1v1", "fight");

    String placeholder(Player p, String id) {
        return switch (id) {
            case "kp_elo" -> String.valueOf(globalElo(p.getUniqueId()));
            case "kp_division" -> division(globalElo(p.getUniqueId()));
            default -> null;
        };
    }
}
