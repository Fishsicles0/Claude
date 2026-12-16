package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.util.*;

/**
 * The hub ("lobby" world): where new players land and pick a realm. Built from John's Small Tower Hub map.
 * No PvP, no hunger, fixed day, void sends you back to the spawn. HCF rules never reach it.
 */
final class Hub implements Listener {
    static final String WORLD = "lobby";
    private static final int PASTE_Y = 40, BUILD = 1, PODIUM = 3, FLOOR = 81;
    static final String NPC = "evade_npc";
    private final Map<String, org.bukkit.entity.TextDisplay> holos = new HashMap<>();

    private final EvadeHCF hcf;
    private World world;
    private final File file;
    private final YamlConfiguration data;
    private final Set<UUID> hidden = new HashSet<>();

    Hub(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "hub.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    void load() {
        world = new WorldCreator(WORLD).generator(new KitPvp.Empty()).environment(World.Environment.NORMAL)
                .type(WorldType.FLAT).generateStructures(false).createWorld();
        if (world == null) {
            hcf.getLogger().warning("Hub world could not be loaded.");
            return;
        }
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        world.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setGameRule(GameRule.FALL_DAMAGE, false);
        world.setTime(6000);
        world.setStorm(false);
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setSpawnLocation(0, FLOOR + 3, 0);
        world.getWorldBorder().setCenter(0, 0);
        world.getWorldBorder().setSize(400);
        if (data.getInt("built", 0) < BUILD) {
            for (int cx = -14; cx <= 10; cx++) for (int cz = -8; cz <= 12; cz++) world.getChunkAt(cx, cz).load(true);
            try {
                int[] box = SpawnPaste.paste(hcf, world, "hub.schem", 0, PASTE_Y, 0, new boolean[1][][]);
                hcf.getLogger().info("Hub pasted: " + (box == null ? "FAILED (FAWE missing?)" : Arrays.toString(box)));
                if (box != null) data.set("built", BUILD);
            } catch (Throwable ex) {
                hcf.getLogger().warning("Hub paste failed: " + ex);
            }
            save();
        }
        if (data.getInt("podium", 0) < PODIUM && data.getInt("built", 0) >= BUILD) {
            try {
                if (data.getInt("podium", 0) == 1) {
                    // the first podium went in the wrong spot: put the original garden back
                    SpawnPaste.restore(hcf, world, "hub.schem", 0, PASTE_Y, 0, new int[]{15, 28, 75, 91, 59, 89});
                    data.set("spawn", null);
                }
                grandPodium();
                data.set("podium", PODIUM);
                save();
                hcf.getLogger().info("Hub podium built.");
            } catch (Throwable ex) {
                hcf.getLogger().warning("Hub podium failed: " + ex);
            }
        }
        Bukkit.getScheduler().runTaskLater(hcf, this::spawnNpcs, 20L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::refreshHolos, 60L, 40L);
        hcf.getLogger().info("Hub world ready.");
    }

    boolean ready() {
        return world != null;
    }

    boolean in(Player p) {
        return p.getWorld().getName().equals(WORLD);
    }

    Location spawn() {
        Location set = data.getLocation("spawn");
        if (set != null && set.getWorld() == world) return set; // /hub sethubspawn
        return new Location(world, 0.5, FLOOR + 3, 0.5, -90, 0); // on the green glass, facing the podium
    }

    /** Send a player to the hub (from HCF only through the normal /hub rules). */
    void send(Player p) {
        if (hcf.kitpvp != null) hcf.kitpvp.pass(p);
        p.teleport(spawn());
    }

    void arrive(Player p) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setLevel(0);
        p.setExp(0);
        var a = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        p.setHealth(a == null ? 20 : a.getValue());
        p.setFoodLevel(20);
        p.setSaturation(10);
        if (!(EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE)) p.setGameMode(GameMode.ADVENTURE);
        items(p);
        applyHidden(p);
        if (hcf.ranks != null) hcf.ranks.hubPerks(p);
        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lEVADE NETWORK"), EvadeHCF.c("&7Pick a realm with the &fcompass")));
    }

    private static ItemStack named(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        it.setItemMeta(im);
        return it;
    }

    private void items(Player p) {
        p.getInventory().setItem(0, named(Material.BOOK, "&f&lServer Guide &7(right click)"));
        p.getInventory().setItem(4, named(Material.COMPASS, "&c&lRealm Selector &7(right click)"));
        boolean h = hidden.contains(p.getUniqueId());
        p.getInventory().setItem(8, named(h ? Material.GRAY_DYE : Material.LIME_DYE, h ? "&7Players: &cHidden &7(right click)" : "&7Players: &aShown &7(right click)"));
        p.getInventory().setHeldItemSlot(4);
    }

    /** Hiding players is a Hub setting: leaving the Hub shows everyone again (only our own hide, never vanish). */
    @org.bukkit.event.EventHandler
    public void onLeaveHub(org.bukkit.event.player.PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (world == null || !e.getFrom().equals(world)) return;
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o == p) continue;
            p.showPlayer(hcf, o);
            o.showPlayer(hcf, p);
        }
    }

    private void applyHidden(Player p) {
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o == p) continue;
            if (hidden.contains(p.getUniqueId()) && in(o) && !EvadeHCF.staff(o)) p.hidePlayer(hcf, o);
            else p.showPlayer(hcf, o);
            if (hidden.contains(o.getUniqueId()) && in(o) && in(p) && !EvadeHCF.staff(p)) o.hidePlayer(hcf, p);
            else o.showPlayer(hcf, p);
        }
    }

    // ================================================================ the spawn podium and the two NPCs

    private void set(int x, int y, int z, Material m) {
        world.getBlockAt(x, y, z).setType(m, false);
    }

    private void stair(int x, int y, int z, Material m, org.bukkit.block.BlockFace facing) {
        org.bukkit.block.Block b = world.getBlockAt(x, y, z);
        b.setType(m, false);
        if (b.getBlockData() instanceof org.bukkit.block.data.type.Stairs s) {
            s.setFacing(facing);
            b.setBlockData(s, false);
        }
    }

    private void lantern(int x, int y, int z) {
        set(x, y, z, Material.LANTERN);
    }

    /** Replaces the old spawn garden with a stone podium in the hub's own blocks, and two NPC pedestals in front of it. */
    void podium() {
        for (int x = -7; x <= 6; x++)
            for (int z = -8; z <= 8; z++)
                for (int y = FLOOR + 1; y <= FLOOR + 30; y++) {
                    String n = world.getBlockAt(x, y, z).getType().name();
                    // the two old planter trees: take their trunks and canopies too, but nothing that could be a building
                    if (y <= FLOOR + 9 || n.contains("LEAVES") || n.contains("LOG") || n.contains("PLANKS") || n.contains("TRAPDOOR")
                            || n.contains("PANE") || n.contains("FENCE") || n.contains("VINE") || n.contains("CHAIN") || n.contains("LANTERN") || n.contains("CORAL"))
                        set(x, y, z, Material.AIR);
                }
        // floor: andesite field, stone brick border, a light path from the podium to each NPC
        for (int x = -7; x <= 6; x++)
            for (int z = -8; z <= 8; z++) {
                boolean edge = x == -7 || x == 6 || z == -8 || z == 8;
                set(x, FLOOR, z, edge ? Material.STONE_BRICKS : (x + z & 1) == 0 ? Material.POLISHED_ANDESITE : Material.ANDESITE);
            }
        for (int x = 0; x <= 4; x++) {
            set(x, FLOOR, -3, Material.SMOOTH_STONE);
            set(x, FLOOR, 3, Material.SMOOTH_STONE);
        }
        // the podium: three tiers centred on (-3, 0)
        int cx = -3;
        for (int x = cx - 3; x <= cx + 3; x++)
            for (int z = -3; z <= 3; z++) {
                boolean ex = x == cx - 3 || x == cx + 3, ez = z == -3 || z == 3;
                if (ex && ez) set(x, FLOOR + 1, z, Material.CHISELED_STONE_BRICKS);
                else if (z == -3) stair(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, org.bukkit.block.BlockFace.SOUTH);
                else if (z == 3) stair(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, org.bukkit.block.BlockFace.NORTH);
                else if (x == cx - 3) stair(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, org.bukkit.block.BlockFace.EAST);
                else if (x == cx + 3) stair(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, org.bukkit.block.BlockFace.WEST);
                else set(x, FLOOR + 1, z, Material.STONE_BRICKS);
            }
        for (int x = cx - 2; x <= cx + 2; x++)
            for (int z = -2; z <= 2; z++) {
                boolean ex = x == cx - 2 || x == cx + 2, ez = z == -2 || z == 2;
                if (ex && ez) set(x, FLOOR + 2, z, Material.POLISHED_ANDESITE);
                else if (z == -2) stair(x, FLOOR + 2, z, Material.POLISHED_ANDESITE_STAIRS, org.bukkit.block.BlockFace.SOUTH);
                else if (z == 2) stair(x, FLOOR + 2, z, Material.POLISHED_ANDESITE_STAIRS, org.bukkit.block.BlockFace.NORTH);
                else if (x == cx - 2) stair(x, FLOOR + 2, z, Material.POLISHED_ANDESITE_STAIRS, org.bukkit.block.BlockFace.EAST);
                else if (x == cx + 2) stair(x, FLOOR + 2, z, Material.POLISHED_ANDESITE_STAIRS, org.bukkit.block.BlockFace.WEST);
                else set(x, FLOOR + 2, z, Material.POLISHED_ANDESITE);
            }
        for (int x = cx - 1; x <= cx + 1; x++)
            for (int z = -1; z <= 1; z++) set(x, FLOOR + 3, z, x == cx && z == 0 ? Material.CHISELED_STONE_BRICKS : Material.SMOOTH_STONE);
        // red and black trim and corner lanterns
        for (int[] c : new int[][]{{cx - 3, -3}, {cx - 3, 3}, {cx + 3, -3}, {cx + 3, 3}}) {
            set(c[0], FLOOR + 2, c[1], Material.STONE_BRICK_WALL);
            lantern(c[0], FLOOR + 3, c[1]);
        }
        set(cx - 1, FLOOR + 2, 0, Material.RED_TERRACOTTA);
        // NPC pedestals at (3, -3) and (3, 3)
        for (int pz : new int[]{-3, 3}) {
            for (int x = 2; x <= 4; x++)
                for (int z = pz - 1; z <= pz + 1; z++) set(x, FLOOR + 1, z, x == 3 && z == pz ? Material.CHISELED_STONE_BRICKS : Material.STONE_BRICKS);
            set(3, FLOOR + 2, pz, Material.POLISHED_ANDESITE);
            for (int[] c : new int[][]{{2, pz - 1}, {2, pz + 1}, {4, pz - 1}, {4, pz + 1}}) set(c[0], FLOOR + 2, c[1], Material.STONE_BRICK_SLAB);
            set(4, FLOOR + 2, pz, Material.STONE_BRICK_SLAB);
            set(2, FLOOR + 2, pz, Material.STONE_BRICK_SLAB);
            set(3, FLOOR + 2, pz - 1, Material.STONE_BRICK_SLAB);
            set(3, FLOOR + 2, pz + 1, Material.STONE_BRICK_SLAB);
            set(5, FLOOR + 1, pz, Material.STONE_BRICK_WALL);
            lantern(5, FLOOR + 2, pz);
        }
        // greenery in the corners, like the rest of the hub
        for (int[] c : new int[][]{{-6, -7}, {-6, 7}, {5, -7}, {5, 7}, {-6, -6}, {-6, 6}}) {
            set(c[0], FLOOR, c[1], Material.MOSS_BLOCK);
            set(c[0], FLOOR + 1, c[1], Material.FLOWERING_AZALEA);
        }
        for (int[] c : new int[][]{{0, -7}, {0, 7}, {-3, -7}, {-3, 7}}) {
            set(c[0], FLOOR, c[1], Material.GRASS_BLOCK);
            set(c[0], FLOOR + 1, c[1], Material.SWEET_BERRY_BUSH);
        }
    }

    private void stairs(int x, int y, int z, Material m, org.bukkit.block.BlockFace f) {
        stair(x, y, z, m, f);
    }

    private void wallBanner(int x, int y, int z, org.bukkit.block.BlockFace facing) {
        org.bukkit.block.Block b = world.getBlockAt(x, y, z);
        b.setType(Material.RED_WALL_BANNER, false);
        if (b.getBlockData() instanceof org.bukkit.block.data.Directional d) {
            d.setFacing(facing);
            b.setBlockData(d, false);
        }
        if (b.getState() instanceof org.bukkit.block.Banner bn) {
            bn.addPattern(new org.bukkit.block.banner.Pattern(org.bukkit.DyeColor.BLACK, org.bukkit.block.banner.PatternType.BORDER));
            bn.addPattern(new org.bukkit.block.banner.Pattern(org.bukkit.DyeColor.BLACK, org.bukkit.block.banner.PatternType.RHOMBUS));
            bn.addPattern(new org.bukkit.block.banner.Pattern(org.bukkit.DyeColor.RED, org.bukkit.block.banner.PatternType.CIRCLE));
            bn.update(true, false);
        }
    }

    private void lampPost(int x, int z, int h) {
        for (int y = FLOOR + 1; y < FLOOR + 1 + h; y++) set(x, y, z, Material.POLISHED_BLACKSTONE_BRICK_WALL);
        set(x, FLOOR + 1 + h, z, Material.LANTERN);
    }

    private void bush(int x, int z, Material top) {
        set(x, FLOOR, z, Material.MOSS_BLOCK);
        set(x, FLOOR + 1, z, top);
    }

    /**
     * The grand podium, on the old ender chest stage between the two planters. Red carpet up the middle,
     * a three-step dais with a red and black backdrop, and one raised pedestal each side for the HCF and KitPvP NPCs.
     */
    void grandPodium() {
        final org.bukkit.block.BlockFace E = org.bukkit.block.BlockFace.EAST, W = org.bukkit.block.BlockFace.WEST,
                N = org.bukkit.block.BlockFace.NORTH, S = org.bukkit.block.BlockFace.SOUTH;
        // clear the stage, the planters and their bushes; only the tree canopies high overhead stay
        for (int x = 18; x <= 35; x++)
            for (int z = -10; z <= 10; z++)
                for (int y = FLOOR + 1; y <= FLOOR + 12; y++) {
                    String n = world.getBlockAt(x, y, z).getType().name();
                    boolean tree = n.contains("LOG") || n.contains("WOOD") || n.contains("LEAVES");
                    if (Math.abs(z) == 10 && !n.contains("LEAVES") && !n.contains("AZALEA") && !n.contains("MOSS")) continue;
                    if (tree && y > FLOOR + 8) continue;
                    set(x, y, z, Material.AIR);
                }
        for (int x = 18; x <= 35; x++)
            for (int z = -10; z <= 10; z++) {
                String n = world.getBlockAt(x, FLOOR, z).getType().name();
                if (Math.abs(z) == 10 && (n.contains("MOSS") || n.contains("GRASS"))) set(x, FLOOR, z, Material.COARSE_DIRT);
            }
        // floor in the hub's own stone: stone brick border, a granite band like the brick patches, andesite checker
        for (int x = 18; x <= 35; x++)
            for (int z = -9; z <= 9; z++) {
                int ring = Math.min(Math.min(x - 18, 35 - x), 9 - Math.abs(z));
                Material m = ring == 0 ? Material.STONE_BRICKS : ring == 1 ? Material.POLISHED_GRANITE
                        : Math.abs(z) <= 1 ? Material.SMOOTH_STONE : ((x + z) & 1) == 0 ? Material.POLISHED_ANDESITE : Material.ANDESITE;
                set(x, FLOOR, z, m);
            }
        set(18, FLOOR, 0, Material.CHISELED_STONE_BRICKS);
        // red carpet up the middle to the steps
        for (int x = 18; x <= 24; x++) set(x, FLOOR + 1, 0, Material.RED_CARPET);
        for (int x = 18; x <= 24; x++) {
            set(x, FLOOR + 1, -1, Material.SPRUCE_TRAPDOOR);
            set(x, FLOOR + 1, 1, Material.SPRUCE_TRAPDOOR);
        }
        // the dais: stone brick steps, andesite, then a spruce top
        for (int x = 25; x <= 33; x++)
            for (int z = -3; z <= 3; z++) {
                if (x == 25) stairs(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, E);
                else if (z == -3) stairs(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, S);
                else if (z == 3) stairs(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, N);
                else set(x, FLOOR + 1, z, Material.STONE_BRICKS);
            }
        for (int x = 27; x <= 33; x++)
            for (int z = -2; z <= 2; z++) {
                if (x == 27) stairs(x, FLOOR + 2, z, Material.POLISHED_ANDESITE_STAIRS, E);
                else if (z == -2) stairs(x, FLOOR + 2, z, Material.POLISHED_ANDESITE_STAIRS, S);
                else if (z == 2) stairs(x, FLOOR + 2, z, Material.POLISHED_ANDESITE_STAIRS, N);
                else set(x, FLOOR + 2, z, Material.POLISHED_ANDESITE);
            }
        for (int x = 29; x <= 33; x++)
            for (int z = -1; z <= 1; z++) {
                if (x == 29) stairs(x, FLOOR + 3, z, Material.SPRUCE_STAIRS, E);
                else set(x, FLOOR + 3, z, z == 0 ? Material.STRIPPED_SPRUCE_LOG : Material.SPRUCE_PLANKS);
            }
        set(26, FLOOR + 2, 0, Material.RED_CARPET);
        set(28, FLOOR + 3, 0, Material.RED_CARPET);
        // the centrepiece: a spruce brazier
        set(31, FLOOR + 4, 0, Material.CHISELED_STONE_BRICKS);
        set(31, FLOOR + 5, 0, Material.CAMPFIRE);
        // the backdrop: a timber-framed wall like the hub's houses, with a spruce roof and the red Evade banners
        for (int z = -4; z <= 4; z++)
            for (int y = FLOOR + 1; y <= FLOOR + 8; y++) {
                boolean post = Math.abs(z) == 4 || z == 0;
                Material m = post ? Material.SPRUCE_LOG : y <= FLOOR + 3 ? Material.STONE_BRICKS : y == FLOOR + 8 ? Material.DARK_OAK_PLANKS : Material.SPRUCE_PLANKS;
                set(34, y, z, m);
            }
        for (int z = -5; z <= 5; z++) {
            stairs(33, FLOOR + 9, z, Material.SPRUCE_STAIRS, E);
            set(34, FLOOR + 9, z, Material.DARK_OAK_PLANKS);
            stairs(35, FLOOR + 9, z, Material.SPRUCE_STAIRS, W);
            stairs(34, FLOOR + 10, z, Material.SPRUCE_STAIRS, E);
        }
        // the arch over the dais
        for (int y = FLOOR + 1; y <= FLOOR + 7; y++) {
            set(33, y, -4, Material.SPRUCE_LOG);
            set(33, y, 4, Material.SPRUCE_LOG);
        }
        for (int z = -4; z <= 4; z++) set(33, FLOOR + 8, z, Math.abs(z) == 4 ? Material.DARK_OAK_PLANKS : Material.DARK_OAK_SLAB);
        set(34, FLOOR + 6, 0, Material.SPRUCE_LOG);
        wallBanner(33, FLOOR + 7, -2, W);
        wallBanner(33, FLOOR + 7, 2, W);
        set(32, FLOOR + 7, -3, Material.IRON_CHAIN);
        set(32, FLOOR + 6, -3, Material.LANTERN);
        set(32, FLOOR + 7, 3, Material.IRON_CHAIN);
        set(32, FLOOR + 6, 3, Material.LANTERN);
        // the two NPC pedestals, where the planters were
        for (int pz : new int[]{-6, 6}) {
            int out = pz < 0 ? -1 : 1;
            for (int x = 26; x <= 32; x++)
                for (int z = pz - 2; z <= pz + 2; z++) {
                    if (x == 26) stairs(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, E);
                    else if (z == pz + 2 * out) stairs(x, FLOOR + 1, z, Material.STONE_BRICK_STAIRS, out < 0 ? S : N);
                    else set(x, FLOOR + 1, z, Material.STONE_BRICKS);
                }
            for (int x = 28; x <= 31; x++)
                for (int z = pz - 1; z <= pz + 1; z++) {
                    if (x == 28) stairs(x, FLOOR + 2, z, Material.SPRUCE_STAIRS, E);
                    else set(x, FLOOR + 2, z, Material.SPRUCE_PLANKS);
                }
            set(29, FLOOR + 3, pz, Material.CHISELED_STONE_BRICKS);
            set(29, FLOOR + 3, pz - 1, Material.SPRUCE_SLAB);
            set(29, FLOOR + 3, pz + 1, Material.SPRUCE_SLAB);
            set(30, FLOOR + 3, pz, Material.SPRUCE_SLAB);
            for (int[] c : new int[][]{{26, pz - 2}, {26, pz + 2}, {32, pz - 2}, {32, pz + 2}}) {
                set(c[0], FLOOR + 1, c[1], Material.CHISELED_STONE_BRICKS);
                set(c[0], FLOOR + 2, c[1], Material.SPRUCE_FENCE);
                set(c[0], FLOOR + 3, c[1], Material.LANTERN);
            }
            set(27, FLOOR + 1, pz, Material.POLISHED_GRANITE);
            // a timber canopy over each pedestal
            for (int y = FLOOR + 2; y <= FLOOR + 6; y++) {
                set(32, y, pz - 1, Material.SPRUCE_FENCE);
                set(32, y, pz + 1, Material.SPRUCE_FENCE);
            }
            for (int z = pz - 2; z <= pz + 2; z++) {
                set(32, FLOOR + 7, z, Material.DARK_OAK_PLANKS);
                stairs(31, FLOOR + 7, z, Material.SPRUCE_STAIRS, E);
            }
            set(32, FLOOR + 5, pz, Material.SPRUCE_PLANKS);
            set(32, FLOOR + 6, pz, Material.SPRUCE_PLANKS);
            wallBanner(31, FLOOR + 6, pz, W);
            set(33, FLOOR + 1, pz, Material.STONE_BRICKS);
            set(33, FLOOR + 2, pz, Material.LANTERN);
        }
        // the entrance: spruce lamp posts, like the hub's own
        for (int z : new int[]{-3, 3}) {
            set(19, FLOOR + 1, z, Material.STONE_BRICK_WALL);
            for (int y = FLOOR + 2; y <= FLOOR + 3; y++) set(19, y, z, Material.SPRUCE_FENCE);
            set(19, FLOOR + 4, z, Material.LANTERN);
        }
        for (int z : new int[]{-8, 8}) {
            for (int y = FLOOR + 1; y <= FLOOR + 2; y++) set(19, y, z, Material.SPRUCE_FENCE);
            set(19, FLOOR + 3, z, Material.LANTERN);
            for (int y = FLOOR + 1; y <= FLOOR + 2; y++) set(34, y, z, Material.SPRUCE_FENCE);
            set(34, FLOOR + 3, z, Material.LANTERN);
        }
    }
    private void spawnNpcs() {
        if (world == null) return;
        // keep the spawn chunks loaded so the NPCs never unload with them
        // keep the hub spawn and the HCF landing spot loaded so realm switches drop you into ready chunks
        for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++) world.getChunkAt(cx, cz).addPluginChunkTicket(hcf);
        try {
            Location hs = hcf.hcfSpawn();
            if (hs != null && hs.getWorld() != null)
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
                    hs.getWorld().getChunkAt((hs.getBlockX() >> 4) + dx, (hs.getBlockZ() >> 4) + dz).addPluginChunkTicket(hcf);
        } catch (Throwable ex) {
            hcf.getLogger().warning("Couldn't keep the HCF spawn loaded: " + ex);
        }
        for (org.bukkit.entity.Entity e : world.getEntities()) if (e.getScoreboardTags().contains(NPC)) e.remove();
        holos.clear();
        npc("hcf", new Location(world, 29.5, FLOOR + 4, -5.5, 90, 0), Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_BOOTS, Material.DIAMOND_SWORD, "&c&lHCF", "&7Teams, claims and raids");
        npc("kitpvp", new Location(world, 29.5, FLOOR + 4, 6.5, 90, 0), Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS,
                Material.IRON_BOOTS, Material.IRON_SWORD, "&c&lKITPVP", "&7Kits, streaks, duels and ranked");
        // Practice is part of KitPvP now (duels, ranked, FFA and bots all run there), so the hub has two realms
    }

    private void npc(String id, Location at, Material h, Material c, Material l, Material b, Material hand, String title, String sub) {
        try {
            org.bukkit.entity.Mannequin m = world.spawn(at, org.bukkit.entity.Mannequin.class, x -> {
                x.addScoreboardTag(NPC);
                x.addScoreboardTag(NPC + "_" + id);
                x.setImmovable(true);
                x.setInvulnerable(true);
                x.setGravity(false);
                x.setSilent(true);
                x.setPersistent(false);
                x.setRemoveWhenFarAway(false);
                x.setDescription(EvadeHCF.c("&7Click to play"));
                String skin = data.getString("npc." + id + ".skin");
                if (skin != null && !skin.isBlank()) x.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name(skin).build());
                var eq = x.getEquipment();
                eq.setHelmet(new ItemStack(h));
                eq.setChestplate(new ItemStack(c));
                eq.setLeggings(new ItemStack(l));
                eq.setBoots(new ItemStack(b));
                eq.setItemInMainHand(new ItemStack(hand));
            });
            m.setRotation(at.getYaw(), 0);
        } catch (Throwable ex) {
            hcf.getLogger().warning("Hub NPC " + id + " failed: " + ex);
        }
        org.bukkit.entity.TextDisplay t = world.spawn(at.clone().add(0, 2.35, 0), org.bukkit.entity.TextDisplay.class, x -> {
            x.addScoreboardTag(NPC);
            x.setPersistent(false);
            x.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            x.setShadowed(true);
            x.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
            x.setAlignment(org.bukkit.entity.TextDisplay.TextAlignment.CENTER);
        });
        t.setMetadata("sub", new org.bukkit.metadata.FixedMetadataValue(hcf, title + "\n" + sub));
        holos.put(id, t);
        refreshHolos();
    }

    private void refreshHolos() {
        if (world != null && !holos.isEmpty() && holos.values().stream().anyMatch(t -> t == null || !t.isValid())
                && world.isChunkLoaded(0, 0)) {
            spawnNpcs();
            return;
        }
        for (var en : holos.entrySet()) {
            org.bukkit.entity.TextDisplay t = en.getValue();
            if (t == null || !t.isValid()) continue;
            String head = t.hasMetadata("sub") ? t.getMetadata("sub").get(0).asString() : "";
            int n = en.getKey().equals("hcf") ? hcfOnline() : count(KitPvp.WORLD);
            t.text(EvadeHCF.c(head + "\n&f" + n + " &7playing\n&e&lCLICK TO PLAY"));
        }
    }

    private void useNpc(Player p, org.bukkit.entity.Entity e) {
        if (e.getScoreboardTags().contains(NPC + "_hcf")) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1f);
            hcf.join(p);
        } else if (e.getScoreboardTags().contains(NPC + "_kitpvp")) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1f);
            if (hcf.kitpvp != null) hcf.kitpvp.go(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onNpcClick(PlayerInteractEntityEvent e) {
        if (!e.getRightClicked().getScoreboardTags().contains(NPC)) return;
        e.setCancelled(true);
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        useNpc(e.getPlayer(), e.getRightClicked());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onNpcHit(EntityDamageByEntityEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(NPC)) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p) useNpc(p, e.getEntity());
    }

    // ================================================================ the realm selector

    private static final class Menu implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    int count(String w) {
        World x = Bukkit.getWorld(w);
        return x == null ? 0 : x.getPlayers().size();
    }

    int hcfOnline() {
        int n = 0;
        for (Player o : Bukkit.getOnlinePlayers()) if (!KitPvp.realm(o.getWorld())) n++;
        return n;
    }

    void openMenu(Player p) {
        boolean kpOn = hcf.kitpvp != null && hcf.kitpvp.ready();
        if (BedrockForms.simple(hcf, p, "&c&lEvade Network", "Pick a realm. " + Bukkit.getOnlinePlayers().size() + " online.",
                List.of("&c&lHCF\n&8" + hcfOnline() + " playing", "&c&lKitPvP\n&8" + (kpOn ? count(KitPvp.WORLD) + " playing, duels and ranked" : "back soon")), i -> {
                    if (i == 0) hcf.join(p);
                    else if (i == 1 && hcf.kitpvp != null) hcf.kitpvp.go(p);
                })) return;
        Menu h = new Menu();
        Inventory inv = Bukkit.createInventory(h, 27, EvadeHCF.c("&8Pick a realm"));
        h.inv = inv;
        ItemStack pane = named(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        inv.setItem(11, named(Material.DIAMOND_SWORD, "&c&lHCF", "&7Teams, claims and raids.", "&7Teams of 5, 1.8 PvP, no store.", " ",
                "&f" + hcfOnline() + " &7playing", "&eClick to play"));
        boolean kp = hcf.kitpvp != null && hcf.kitpvp.ready();
        inv.setItem(15, named(Material.IRON_SWORD, "&c&lKitPvP", "&7Free kits, kill streaks and events.", "&7Duels: ranked and unranked 1v1s in 15 kits,", "&7NoDebuff, Gapple, Build UHC, HCF, Sumo and more.",
                "&7Plus FFA, bots, parties and the daily Cup.", "&7Nothing to lose, nothing to buy.", " ",
                kp ? "&f" + count(KitPvp.WORLD) + " &7playing" : "&cOffline", kp ? "&eClick to play" : "&7Back soon"));
        inv.setItem(4, named(Material.NETHER_STAR, "&f&lEvade Network", "&7You are in the hub.", "&f" + Bukkit.getOnlinePlayers().size() + " &7online in total."));
        inv.setItem(22, named(Material.BARRIER, "&cClose"));
        inv.setItem(26, named(Material.GOLDEN_HELMET, "&6&lHall of Seasons", "&7Every finished HCF map and its winners.", "&eClick to look"));
        p.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        switch (e.getRawSlot()) {
            case 11 -> {
                p.closeInventory();
                hcf.join(p);
            }
            case 15 -> {
                p.closeInventory();
                if (hcf.kitpvp != null) hcf.kitpvp.go(p);
            }
            case 22 -> p.closeInventory();
            case 26 -> {
                p.closeInventory();
                if (hcf.hall != null) hcf.hall.open(p);
            }
            default -> {
            }
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        if (!(EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE)) e.setCancelled(true);
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getItem() == null) return;
        switch (e.getItem().getType()) {
            case COMPASS -> openMenu(p);
            case LIME_DYE, GRAY_DYE -> {
                if (!hidden.remove(p.getUniqueId())) hidden.add(p.getUniqueId());
                applyHidden(p);
                items(p);
                EvadeHCF.msg(p, hidden.contains(p.getUniqueId()) ? "Players hidden." : "Players shown.");
            }
            case BOOK -> p.performCommand("guide");
            default -> {
            }
        }
    }

    // ================================================================ protection

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (!p.isOnline()) return;
            for (Player o : Bukkit.getOnlinePlayers())
                if (o != p && hidden.contains(o.getUniqueId()) && in(o) && in(p) && !EvadeHCF.staff(p)) o.hidePlayer(hcf, p);
            if (!in(p)) return;
            p.teleport(spawn());
            arrive(p);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        hidden.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !in(p)) return;
        e.setCancelled(true);
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID) {
            p.setFallDistance(0);
            p.teleport(spawn());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo().getY() < 0 && in(e.getPlayer())) {
            e.getPlayer().setFallDistance(0);
            e.getPlayer().teleport(spawn());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && in(p)) {
            e.setCancelled(true);
            p.setFoodLevel(20);
        }
    }

    private boolean builder(Player p) {
        return EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (in(e.getPlayer()) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (in(e.getPlayer()) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (in(e.getPlayer()) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && in(p) && !builder(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInvClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && in(p) && !builder(p) && !(e.getView().getTopInventory().getHolder() instanceof Menu))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (in(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawnMob(CreatureSpawnEvent e) {
        if (Hub.WORLD.equals(e.getLocation().getWorld().getName()) && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    // ================================================================ commands inside the hub

    private static final Set<String> ALLOWED = Set.of("warp", "warps", "lff", "hall", "seasons", "hcf", "play", "kitpvp", "kp", "ffa", "practice", "prac", "server", "free", "earn", "rewards", "claim", "mailbox", "mail", "spawn", "hub", "lobby", "msg", "tell", "w",
            "whisper", "m", "r", "reply", "list", "who", "online", "rules", "help", "report", "appeal", "bugreport", "bugs", "friend", "friends", "helpop", "ping",
            "discord", "ignore", "unignore", "stats", "patchnotes", "guide", "logout", "playtime", "pt", "rank", "ranks", "chatcolor",
            "chatcolour", "tag", "tags", "trails", "settings", "schedule", "events",
            "profile", "achievements", "ach", "titles", "kpsettings", "kpweekly", "weekly", "kpdaily", "kotw", "leaderboards", "lb",
            "vote", "poll", // 1.58.0: voting links and community polls work from the hub too
            "refer", "referral", "invited", "recap", "mymap", "maprecap", // 1.59.0: new players refer a friend from the hub
            "winter", "presents", "mentor", "perks", "nick"); // 1.61.0, 1.62.0

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        String[] parts = e.getMessage().substring(1).trim().split(" ");
        String label = parts[0].toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        switch (label) {
            case "spawn", "hub", "lobby" -> {
                e.setCancelled(true);
                if (parts.length > 1 && parts[1].equalsIgnoreCase("sethubspawn") && EvadeHCF.staff(p)) {
                    setSpawn(p);
                    return;
                }
                p.teleport(spawn());
                return;
            }
            case "logout" -> {
                e.setCancelled(true);
                EvadeHCF.msg(p, "You can log out safely in the hub.");
                return;
            }
            case "hcf", "play" -> {
                if (parts.length == 1) {
                    e.setCancelled(true);
                    hcf.join(p);
                }
                return;
            }
            default -> {
            }
        }
        if (KitPvp.HCF_ONLY.contains(label) || label.startsWith("kp") && !label.equals("kp")) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "/" + label + " doesn't work in the hub. Use the &fcompass &cto pick a realm.");
            return;
        }
        if (EvadeHCF.staff(p) || ALLOWED.contains(label)) return;
        e.setCancelled(true);
        EvadeHCF.bad(p, "/" + label + " doesn't work in the hub. Use the &fcompass &cto pick a realm.");
    }

    /** /hub sethubspawn for staff. */
    void setSpawn(Player p) {
        data.set("spawn", p.getLocation());
        save();
        EvadeHCF.msg(p, "Hub spawn set.");
    }

    void save() {
        try {
            data.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("Could not save hub.yml: " + ex);
        }
    }
}