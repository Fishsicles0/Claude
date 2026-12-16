package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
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
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.util.*;

/**
 * KitPvP: a free-for-all arena in its own world ("kitpvp") on the same server as HCF.
 * Free kits only, nothing to buy, 1.8 combat, its own stats. HCF rules never reach this world,
 * and a player's HCF inventory is put away while they are here and handed back when they return.
 * Deathbanned HCF players wait out their deathban here instead of being kicked.
 */
final class KitPvp implements Listener, CommandExecutor {
    static final String WORLD = "kitpvp";
    private static final int FLOOR = 64, ISLAND = 141, GROUND = 151, R = 34, D = 48, BUILD = 2, AGORA = 2, KILL_Y = -20;

    private final EvadeHCF hcf;
    private World world;
    KpExtras extras;
    KpBounty bounty;
    KpPrestige prestige;
    KpDuels duels;
    KpOneVsOne oneVsOne;
    KpSeasons seasons;
    /** Profile, settings, achievements, coin cosmetics, weekly quests, Kit of the Week, login streak (KpPlus). */
    KpPlus plus;

    YamlConfiguration statsFile() {
        return stats;
    }
    private final File statsFile, stateDir;
    private final YamlConfiguration stats;
    private final Map<UUID, Long> tag = new HashMap<>(), leftSpawn = new HashMap<>(), pass = new HashMap<>();
    private final Map<UUID, Integer> streak = new HashMap<>();
    private final Map<UUID, String> kitOf = new HashMap<>();
    /** victim -> attacker -> damage dealt since the victim last spawned (assists and reward split). */
    private final Map<UUID, Map<UUID, Double>> dealt = new HashMap<>();
    /** The combat tag as a shrinking boss bar. */
    private final Map<UUID, org.bukkit.boss.BossBar> tagBars = new HashMap<>();
    private boolean barTask;
    /** 3 seconds of protection after a kill, so a fight's winner isn't cleaned straight away. */
    private final Map<UUID, Long> killProt = new HashMap<>();
    /** Each kit's items, armour last, worked out once for the preview and the refill on a kill. */
    private final Map<String, ItemStack[]> kitTemplate = new HashMap<>();
    private final Map<UUID, Location> lastFrom = new HashMap<>();
    private final Map<UUID, UUID> lastHit = new HashMap<>();

    KitPvp(EvadeHCF hcf) {
        this.hcf = hcf;
        statsFile = new File(hcf.getDataFolder(), "kitpvp.yml");
        stats = YamlConfiguration.loadConfiguration(statsFile);
        stateDir = new File(hcf.getDataFolder(), "realm-saves");
        stateDir.mkdirs();
    }

    // ================================================================ world

    static final class Empty extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }

    void load() {
        world = new WorldCreator(WORLD).generator(new Empty()).environment(World.Environment.NORMAL)
                .type(WorldType.FLAT).generateStructures(false).createWorld();
        if (world == null) {
            hcf.getLogger().warning("KitPvP world could not be loaded.");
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
        world.setGameRule(GameRule.KEEP_INVENTORY, false);
        world.setGameRule(GameRule.NATURAL_REGENERATION, true);
        world.setTime(6000);
        world.setStorm(false);
        world.setDifficulty(Difficulty.EASY);
        world.setSpawnLocation(0, GROUND, -20);
        world.getWorldBorder().setCenter(9, 13);
        world.getWorldBorder().setSize(624);
        if (stats.getInt("built", 0) < BUILD) {
            build();
            stats.set("built", BUILD);
            save();
        }
        if (stats.getInt("agora", 0) < AGORA) {
            agora();
            stats.set("agora", AGORA);
            save();
        }
        swapMapIfChanged();
        Bukkit.getScheduler().runTaskTimer(hcf, this::rotationTick, 1200L, 1200L);
        try {
            extras = new KpExtras(hcf, this);
            Bukkit.getPluginManager().registerEvents(extras, hcf);
            for (String c : List.of("kpshop", "kpstats", "kpevent", "kpkeys"))
                if (hcf.getCommand(c) != null) hcf.getCommand(c).setExecutor(extras);
            extras.load(world);
            try {
                bounty = new KpBounty(hcf, this, extras);
                Bukkit.getPluginManager().registerEvents(bounty, hcf);
                prestige = new KpPrestige(hcf, this, extras);
                Bukkit.getPluginManager().registerEvents(prestige, hcf);
                extras.prestige = prestige;
            } catch (Throwable ex) {
                hcf.getLogger().severe("KitPvP bounty/prestige failed: " + ex);
            }
            try {
                plus = new KpPlus(hcf, this, extras);
                extras.plus = plus;
            } catch (Throwable ex) {
                plus = null;
                hcf.getLogger().severe("KitPvP plus failed: " + ex);
            }
            try {
                duels = new KpDuels(hcf, this, world);
        duels.flair = new DuelFlair(hcf, duels);
        Bukkit.getPluginManager().registerEvents(duels.flair, hcf);
        new DuelBoard(hcf, this);
                Bukkit.getPluginManager().registerEvents(duels, hcf); duels.parties = new PartyFights(hcf, duels); Bukkit.getPluginManager().registerEvents(duels.parties, hcf); duels.cup = new PracticeTournament(hcf, duels); Bukkit.getPluginManager().registerEvents(duels.cup, hcf); duels.bots = new BotDuels(hcf, duels); Bukkit.getPluginManager().registerEvents(duels.bots, hcf); Bukkit.getScheduler().runTaskLater(hcf, duels.bots::sweep, 60L); duels.editor = new KitEditor(hcf, duels); Bukkit.getPluginManager().registerEvents(duels.editor, hcf); oneVsOne = new KpOneVsOne(hcf); Bukkit.getPluginManager().registerEvents(oneVsOne, hcf); duels.lms = new KpLms(hcf, duels); Bukkit.getPluginManager().registerEvents(duels.lms, hcf); seasons = new KpSeasons(hcf, this); duels.custom = new CustomKits(hcf);
                duels.load();
            } catch (Throwable ex) {
                duels = null;
                hcf.getLogger().severe("KitPvP duels failed: " + ex);
            }
        } catch (Throwable ex) {
            hcf.getLogger().severe("KitPvP extras failed: " + ex);
        }
        hcf.getLogger().info("KitPvP world ready.");
    }

    boolean ready() {
        return world != null;
    }

    /** KitPvP or the hub: the worlds where HCF rules never apply. */
    static boolean realm(World w) {
        return w != null && (w.getName().equals(WORLD) || w.getName().equals(Hub.WORLD));
    }

    static boolean arena(World w) {
        return w != null && w.getName().equals(WORLD);
    }

    /** victim -> {killer, when}: X5 revenge, paid once per pair per 10 minutes */
    private final Map<UUID, Object[]> killedBy = new HashMap<>();
    private final Map<String, Long> revenged = new HashMap<>();

    private void revenge(Player k, Player v) {
        long now = System.currentTimeMillis();
        Object[] by = killedBy.remove(k.getUniqueId());
        killedBy.put(v.getUniqueId(), new Object[]{k.getUniqueId(), now});
        if (killedBy.size() > 500) killedBy.values().removeIf(o -> now - (long) o[1] > 180_000L);
        if (by == null || !v.getUniqueId().equals(by[0]) || now - (long) by[1] > 180_000L) return;
        String pair = k.getUniqueId() + "|" + v.getUniqueId();
        Long last = revenged.get(pair);
        if (last != null && now - last < 600_000L) return;
        revenged.put(pair, now);
        if (revenged.size() > 1000) revenged.values().removeIf(t -> now - t > 600_000L);
        if (extras != null) extras.addCoins(k, 10);
        k.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(""), EvadeHCF.c("&c&lREVENGE! &e+10 coins"),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(1200), java.time.Duration.ofMillis(300))));
        k.playSound(k.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.6f, 1.4f);
    }

    /** X29: kills and deaths per kit since the stats began, so balance changes can be argued from data. */
    void kitStats(org.bukkit.command.CommandSender p) {
        p.sendMessage(EvadeHCF.c("&8&m        &r &c&lKIT STATS &7(all players) &8&m        "));
        List<String[]> rows = new ArrayList<>();
        for (Kit kt : KITS.values()) {
            int ki = stats.getInt("kitstats." + kt.id() + ".kills"), de = stats.getInt("kitstats." + kt.id() + ".deaths");
            rows.add(new String[]{kt.name(), String.valueOf(ki), String.valueOf(de), String.format(Locale.ROOT, "%.2f", ki / (double) Math.max(1, de))});
        }
        rows.sort((x, y) -> Double.compare(Double.parseDouble(y[3]), Double.parseDouble(x[3])));
        for (String[] r : rows) p.sendMessage(EvadeHCF.c(" " + r[0] + " &8» &a" + r[1] + " &7kills, &c" + r[2] + " &7deaths &8(&fK/D " + r[3] + "&8)"));
        p.sendMessage(EvadeHCF.c(" &8Kills with a kit over deaths in it. Over 1.3 or under 0.7 with 100+ fights is worth a look."));
    }

    /** The KitPvP kit this player has on right now, or null. */
    String kitOf(Player p) {
        return kitOf.get(p.getUniqueId());
    }

    int streakOf(Player p) {
        return streak.getOrDefault(p.getUniqueId(), 0);
    }

    boolean in(Player p) {
        return arena(p.getWorld());
    }

    Location spawn() {
        return new Location(world, 0.5, GROUND, -20.5, 0, 0);
    }

    /** The drop-down island: no damage, kits are picked here, drop through the hole to fight. */
    boolean safe(Location l) {
        return l != null && arena(l.getWorld()) && l.getY() >= ISLAND - 3;
    }

    private static boolean inside(int x, int z) {
        return Math.abs(x) <= R && Math.abs(z) <= R && Math.abs(x) + Math.abs(z) <= D;
    }

    private void set(int x, int y, int z, Material m) {
        world.getBlockAt(x, y, z).setType(m, false);
    }

    /**
     * X17: kitpvp.map picks the arena under the island (agora or sunscar). When it differs from the one built, the old
     * box is emptied and the new map pasted, at boot before anyone joins. live-agora.schem is the Agora copy to go back to.
     */
    /** The map that should be built now: the rotation's pick when it is on, else kitpvp.map. */
    String wantedMap() {
        if (hcf.getConfig().getBoolean("kitpvp.rotation.enabled", true)) return rotationWant(System.currentTimeMillis());
        return hcf.getConfig().getString("kitpvp.map", "agora").toLowerCase(Locale.ROOT);
    }

    private void swapMapIfChanged() {
        swapTo(wantedMap());
    }

    private void swapTo(String want) {
        String have = stats.getString("map", "agora");
        if (want.equals(have)) return;
        if (!want.equals("agora") && !want.equals("sunscar")) {
            hcf.getLogger().warning("kitpvp.map: " + want + " isn't a map (agora or sunscar). Keeping " + have + ".");
            return;
        }
        for (int cx = -5; cx <= 4; cx++) for (int cz = -4; cz <= 10; cz++) world.getChunkAt(cx, cz).load(true);
        // keep the outgoing map as it stands now (decor fixes included), so the next swap back restores it exactly
        try {
            WorldTools.saveRegion(world, new java.io.File(hcf.getDataFolder(), "live-" + have + ".schem"), -60, 30, -40, 60, 119, 160);
        } catch (Throwable t) {
            hcf.getLogger().warning("Couldn't save the outgoing " + have + " map, swap cancelled: " + t);
            return;
        }
        String res = new java.io.File(hcf.getDataFolder(), "live-" + want + ".schem").exists() ? "live-" + want + ".schem" : want + ".schem";
        String done = SpawnPaste.swapMap(hcf, world, res, new int[]{-60, 30, -40, 60, 119, 160}, -60, 30, -40);
        if (done == null) {
            hcf.getLogger().warning("KitPvP map swap " + have + " -> " + want + " FAILED (is plugins/EvadeHCF/" + res + " there?). Map left as it was.");
            return;
        }
        stats.set("map", want);
        save();
        hcf.getLogger().info("KitPvP map swapped " + have + " -> " + want + ": " + done);
    }

    // ---------------------------------------------------------------- X17 map rotation
    // John, Dec 15: Agora and Sunscar swap every 2 weeks, starting Sunday Dec 20, 2 PM Eastern. A backup runs 10 minutes
    // before, players get 10, 5 and 1 minute warnings, and a running KitPvP event or Practice Cup delays the swap.
    private final Set<Integer> warned = new HashSet<>();

    /** The map the rotation wants at time t, and when the current period ends. */
    String rotationWant(long t) {
        var c = hcf.getConfig();
        List<String> maps = c.getStringList("kitpvp.rotation.maps");
        if (maps.isEmpty()) maps = List.of("agora", "sunscar");
        long anchor = rotationAnchor(), period = c.getLong("kitpvp.rotation.days", 14) * 86_400_000L;
        if (t < anchor) return maps.get(0);
        long k = (t - anchor) / period;
        return maps.get((int) ((k + 1) % maps.size()));
    }

    long rotationAnchor() {
        var c = hcf.getConfig();
        try {
            return java.time.LocalDateTime.parse(c.getString("kitpvp.rotation.start", "2026-12-20T14:00"))
                    .atZone(java.time.ZoneId.of(c.getString("kitpvp.rotation.timezone", "America/New_York"))).toInstant().toEpochMilli();
        } catch (Exception e) {
            return Long.MAX_VALUE;
        }
    }

    /** The next time the rotation changes the map, after t. */
    long nextSwap(long t) {
        long anchor = rotationAnchor(), period = hcf.getConfig().getLong("kitpvp.rotation.days", 14) * 86_400_000L;
        if (t < anchor) return anchor;
        return anchor + ((t - anchor) / period + 1) * period;
    }

    private void rotationTick() {
        if (!hcf.getConfig().getBoolean("kitpvp.rotation.enabled", true)) return;
        long now = System.currentTimeMillis();
        String want = rotationWant(now), have = mapName();
        if (!want.equals(have)) {
            if (extras != null && extras.eventLive() || duels != null && duels.cup != null && duels.cup.live()) {
                if (warned.add(-1)) broadcastKp("&7The map swap is waiting for the event to finish.");
                return;
            }
            swapLive(want);
            warned.clear();
            return;
        }
        long left = nextSwap(now) - now;
        String next = rotationWant(nextSwap(now) + 1000);
        if (next.equals(have)) return;
        for (int m : new int[]{10, 5, 1})
            if (left <= m * 60_000L && left > (m * 60_000L - 60_000L) && warned.add(m)) {
                if (m == 10) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "drivebackup backup");
                broadcastKp("&c&lMAP SWAP &7in &f" + m + " min&7: &f" + pretty(have) + " &7becomes &f" + pretty(next) + "&7. You'll be lifted to the island.");
            }
    }

    private static String pretty(String m) {
        return m.equals("sunscar") ? "Sunscar Canyon" : "Agora";
    }

    private void broadcastKp(String msg) {
        for (Player p : world.getPlayers()) EvadeHCF.msg(p, msg);
        hcf.getLogger().info("[KitPvP rotation] " + msg.replaceAll("&.", ""));
    }

    /** Lifts everyone off the arena to the island, then swaps the map in place. */
    private void swapLive(String want) {
        for (Player p : world.getPlayers())
            if (!safe(p.getLocation()) && !(duels != null && duels.busy(p))) p.teleport(world.getSpawnLocation().clone().add(0.5, 0, 0.5));
        swapTo(want);
        if (mapName().equals(want)) broadcastKp("&a&lNEW MAP: &f" + pretty(want) + "&7. Drop in and fight!");
    }

    String mapName() {
        return stats.getString("map", "agora");
    }

    /** The Agora map under the island: the hole drops you onto its north road, next to the temple. */
    private void agora() {
        if (stats.getInt("agora", 0) < 1) {
            for (int cx = -3; cx <= 2; cx++) for (int cz = -3; cz <= 2; cz++) world.getChunkAt(cx, cz).load(true);
            for (int x = -36; x <= 36; x++)
                for (int z = -36; z <= 36; z++)
                    for (int y = FLOOR - 1; y <= FLOOR + 31; y++)
                        if (world.getBlockAt(x, y, z).getType() != Material.AIR) set(x, y, z, Material.AIR);
        }
        // the whole map now; only the top of the far west hill is trimmed so it stays under the spawn island
        boolean ok = SpawnPaste.pasteInto(hcf, world, "agora.schem", -2, 45, 26, new int[]{0, 600, 0, 700, 140});
        hcf.getLogger().info(ok ? "KitPvP Agora arena built." : "KitPvP Agora paste FAILED (FAWE missing?)");
    }

    /** An original red and black arena: octagon floor, walls, cover, and a raised spawn deck to drop from. */
    void build() {
        for (int cx = -9; cx <= 9; cx++) for (int cz = -9; cz <= 9; cz++) world.getChunkAt(cx, cz).load(true);
        try {
            int[] box = SpawnPaste.paste(hcf, world, "kitpvp.schem", 0, ISLAND, 0, new boolean[1][][]);
            hcf.getLogger().info("KitPvP island pasted: " + (box == null ? "FAILED (FAWE missing?)" : Arrays.toString(box)));
        } catch (Throwable ex) {
            hcf.getLogger().warning("KitPvP island paste failed: " + ex);
        }
        Random rnd = new Random(1907);
        for (int x = -R - 1; x <= R + 1; x++)
            for (int z = -R - 1; z <= R + 1; z++) {
                for (int y = FLOOR; y <= FLOOR + 30; y++) set(x, y, z, Material.AIR);
                if (!inside(x, z)) continue;
                double d = Math.sqrt(x * x + z * z);
                Material f = rnd.nextInt(100) < 14 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : rnd.nextInt(100) < 10 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE_BRICKS;
                if (Math.abs(d - 14) < 0.55 || Math.abs(d - 26) < 0.55) f = Material.RED_NETHER_BRICKS;
                set(x, FLOOR, z, f);
                set(x, FLOOR - 1, z, Material.BLACKSTONE);
                boolean edge = !inside(x + 1, z) || !inside(x - 1, z) || !inside(x, z + 1) || !inside(x, z - 1);
                if (edge) {
                    boolean post = Math.floorMod(x + z, 8) == 0;
                    for (int y = FLOOR + 1; y <= FLOOR + 7; y++)
                        set(x, y, z, post ? (y == FLOOR + 7 ? Material.CHISELED_POLISHED_BLACKSTONE : Material.RED_NETHER_BRICKS)
                                : y == FLOOR + 4 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS);
                    for (int y = FLOOR + 8; y <= FLOOR + 30; y++) set(x, y, z, Material.BARRIER);
                }
            }
        // pillars round the middle
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            int px = (int) Math.round(Math.cos(a) * 19), pz = (int) Math.round(Math.sin(a) * 19);
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    for (int y = FLOOR + 1; y <= FLOOR + 5; y++)
                        set(px + dx, y, pz + dz, y == FLOOR + 5 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS);
            set(px, FLOOR + 6, pz, Material.LANTERN);
        }
        // low cover walls on the outer ring
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i + Math.PI / 8;
            double cx = Math.cos(a) * 29, cz = Math.sin(a) * 29, tx = -Math.sin(a), tz = Math.cos(a);
            for (int s = -3; s <= 3; s++) {
                int x = (int) Math.round(cx + tx * s), z = (int) Math.round(cz + tz * s);
                set(x, FLOOR + 1, z, Material.POLISHED_BLACKSTONE_BRICKS);
                set(x, FLOOR + 2, z, Math.abs(s) == 3 ? Material.POLISHED_BLACKSTONE_BRICK_WALL : Material.POLISHED_BLACKSTONE_BRICK_SLAB);
            }
        }
        // light under the island
        for (int x = -R; x <= R; x += 7)
            for (int z = -R; z <= R; z += 7)
                if (inside(x, z) && world.getBlockAt(x, FLOOR + 4, z).getType() == Material.AIR) set(x, FLOOR + 4, z, Material.LIGHT);
        hcf.getLogger().info("KitPvP arena built.");
    }

    // ================================================================ moving between HCF and KitPvP

    /** Let one teleport into the named world through the realm guard (used by /hcf and /kitpvp). */
    void pass(Player p) {
        pass.put(p.getUniqueId(), System.currentTimeMillis() + 20_000);
    }

    boolean tagged(Player p) {
        return tag.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    /** Where /hcf puts a player back: where they left the map, or the HCF spawn. */
    Location hcfReturn(Player p) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(stateFile(p.getUniqueId()));
        Location l = y.getLocation("location");
        return l != null && l.getWorld() != null && hcf.inMap(l) ? l : hcf.hcfSpawn();
    }

    void go(Player p) {
        if (!ready()) {
            EvadeHCF.bad(p, "KitPvP isn't open right now.");
            return;
        }
        if (in(p)) {
            EvadeHCF.bad(p, "You're already in KitPvP.");
            return;
        }
        if (hcf.tagged(p) && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "You can't leave the HCF map while combat tagged.");
            return;
        }
        if (hcf.hub != null && hcf.hub.in(p)) {
            pass(p);
            p.teleport(spawn());
            return;
        }
        boolean instant = EvadeHCF.staff(p) || !hcf.inMap(p.getLocation()) || hcf.inSafezone(p.getLocation());
        pass(p);
        hcf.warmup(p, instant ? 0 : 10, spawn(), "KitPvP");
    }

    /** Practice from anywhere: straight to the duel menu in KitPvP (from the hub it's instant). */
    void practice(Player p) {
        if (in(p)) {
            if (duels != null) duels.openQueue(p);
            return;
        }
        go(p);
        if (hcf.hub != null && hcf.hub.in(p)) return; // go() refused
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (p.isOnline() && in(p) && duels != null && safe(p.getLocation())) duels.openQueue(p);
        }, 15L);
    }

    private File stateFile(UUID u) {
        return new File(stateDir, u + ".yml");
    }

    /** Put away what a player carries on the HCF map. */
    void saveHcf(Player p, Location where) {
        YamlConfiguration y = new YamlConfiguration();
        y.set("inventory", Arrays.asList(p.getInventory().getContents()));
        y.set("health", p.getHealth());
        y.set("food", p.getFoodLevel());
        y.set("saturation", (double) p.getSaturation());
        y.set("level", p.getLevel());
        y.set("exp", (double) p.getExp());
        y.set("fire", p.getFireTicks());
        y.set("effects", new ArrayList<>(p.getActivePotionEffects()));
        if (where != null && hcf.inMap(where)) y.set("location", where);
        y.set("saved", System.currentTimeMillis());
        try {
            y.save(stateFile(p.getUniqueId()));
        } catch (Exception ex) {
            hcf.getLogger().severe("Could not save " + p.getName() + "'s HCF inventory: " + ex);
        }
    }

    /** Hand back what they carried on the HCF map, once. */
    @SuppressWarnings("unchecked")
    private void restoreHcf(Player p) {
        File f = stateFile(p.getUniqueId());
        clear(p);
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        List<?> inv = y.getList("inventory", List.of());
        ItemStack[] items = new ItemStack[p.getInventory().getSize()];
        for (int i = 0; i < items.length && i < inv.size(); i++) if (inv.get(i) instanceof ItemStack it) items[i] = it;
        p.getInventory().setContents(items);
        double max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) == null ? 20 : p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
        p.setHealth(Math.max(1, Math.min(max, y.getDouble("health", 20))));
        p.setFoodLevel(y.getInt("food", 20));
        p.setSaturation((float) y.getDouble("saturation", 5));
        p.setLevel(y.getInt("level", 0));
        p.setExp((float) y.getDouble("exp", 0));
        p.setFireTicks(y.getInt("fire", 0));
        for (Object o : y.getList("effects", List.of())) if (o instanceof PotionEffect fx) p.addPotionEffect(fx);
        if (!f.delete()) hcf.getLogger().warning("Could not remove " + f.getName());
    }

    private void clear(Player p) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setLevel(0);
        p.setExp(0);
    }

    /** Arrive in KitPvP with nothing: pick a kit on the deck. */
    void reset(Player p) {
        arrive(p);
    }

    boolean busy(Player p) {
        return duels != null && duels.busy(p);
    }

    private void arrive(Player p) {
        clear(p);
        var a = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        p.setHealth(a == null ? 20 : a.getValue());
        p.setFoodLevel(20);
        p.setSaturation(10);
        if (!EvadeHCF.staff(p) || p.getGameMode() != GameMode.CREATIVE) p.setGameMode(GameMode.SURVIVAL);
        kitOf.remove(p.getUniqueId());
        streak.remove(p.getUniqueId());
        tag.remove(p.getUniqueId());
        lobbyItems(p);
        String last = stats.getString("players." + p.getUniqueId() + ".kit");
        if (last != null && KITS.containsKey(last) && stats.getBoolean("players." + p.getUniqueId() + ".auto", true)) giveKit(p, last, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleportSeen(PlayerTeleportEvent e) {
        if (e.getTo() != null && e.getFrom().getWorld() != e.getTo().getWorld()) lastFrom.put(e.getPlayer().getUniqueId(), e.getFrom());
    }

    /** Nothing crosses between HCF and KitPvP except through /hcf and /kitpvp (staff excepted). */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCrossTeleport(PlayerTeleportEvent e) {
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN && e.getTo() != null && Hub.WORLD.equals(e.getTo().getWorld().getName())) return;
        if (e.getTo() == null || realm(e.getFrom().getWorld()) == realm(e.getTo().getWorld())) return;
        Player p = e.getPlayer();
        if (EvadeHCF.staff(p)) return;
        Long ok = pass.remove(p.getUniqueId());
        if (ok != null && ok > System.currentTimeMillis()) return;
        e.setCancelled(true);
        EvadeHCF.bad(p, "Use &f/hcf &cor &f/kitpvp &cto switch between HCF and KitPvP.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        boolean was = realm(e.getFrom()), now = realm(p.getWorld());
        Location from = lastFrom.remove(p.getUniqueId());
        kitOf.remove(p.getUniqueId());
        tag.remove(p.getUniqueId());
        if (!was && now) saveHcf(p, from);
        if (now && !in(p)) {
            if (hcf.hub != null) hcf.hub.arrive(p);
            return;
        }
        if (now) {
            arrive(p);
            EvadeHCF.msg(p, "Welcome to &c&lKitPvP&7. Pick a kit, drop down the hole in the middle and fight. Your HCF items are kept safe. &f/hcf &7to go back.");
            p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lKITPVP"), EvadeHCF.c("&7Free kits &8• &71.8 combat &8• &7No stakes")));
        } else if (was) {
            p.setGameMode(GameMode.SURVIVAL);
            restoreHcf(p);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (!p.isOnline() || !in(p)) return;
            if (hcf.hub != null && hcf.hub.ready()) {
                hcf.hub.send(p);
                return;
            }
            p.teleport(spawn());
            arrive(p);
        });
    }

    /** Send a deathbanned player to KitPvP to wait it out. */
    void sendBanned(Player p) {
        pass(p);
        p.teleport(spawn());
        EvadeHCF.bad(p, "You're deathbanned from HCF for &f" + EvadeHCF.time(hcf.banLeft(p.getUniqueId()) / 1000) + "&c. Fight in KitPvP until it's over, then &f/hcf&c.");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!ready()) return;
        if (in(p)) {
            e.setRespawnLocation(spawn());
            Bukkit.getScheduler().runTask(hcf, () -> {
                if (p.isOnline() && in(p)) arrive(p);
            });
        } else if (hcf.inMap(p.getLocation()) && !EvadeHCF.staff(p) && hcf.banLeft(p.getUniqueId()) > 0) {
            e.setRespawnLocation(spawn());
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (p.isOnline() && in(p))
                    EvadeHCF.bad(p, "You're deathbanned from HCF for &f" + EvadeHCF.time(hcf.banLeft(p.getUniqueId()) / 1000) + "&c. Fight in KitPvP until it's over, then &f/hcf&c.");
            }, 5L);
        }
    }

    // ================================================================ kits

    record Kit(String id, String name, Material icon, String about) {
    }

    static final Map<String, Kit> KITS = new LinkedHashMap<>();

    // KitPvP's own kits: all iron-tier and evenly matched, each with a different way to fight.
    // Diamond gear and strong enchants only come from crate keys (and are lost on death).
    static {
        for (Kit k : new Kit[]{
                new Kit("fighter", "&c&lFighter", Material.IRON_SWORD, "Iron armour Prot I, Sharp I iron sword, a rod, 3 golden apples. The all-rounder."),
                new Kit("tank", "&8&lTank", Material.IRON_CHESTPLATE, "Iron armour Prot II, plain iron sword, 4 golden apples. Slow to kill, slow to die."),
                new Kit("archer", "&a&lArcher", Material.BOW, "Chain and leather armour, stone sword, Power II Infinity bow, 2 Speed II potions, 2 golden apples."),
                new Kit("scout", "&b&lScout", Material.ENDER_PEARL, "Mixed chain armour, Sharp I iron sword, 6 pearls, 2 Speed II potions, 2 golden apples. Hit and run."),
                new Kit("potter", "&d&lPotter", Material.SPLASH_POTION, "Prot I iron armour, iron sword, 8 Healing II splashes, a Speed II potion. Heal through the fight."),
                new Kit("berserker", "&4&lBerserker", Material.IRON_AXE, "Gold and iron armour, Sharp I iron sword, a Strength I potion, 2 golden apples. Hit hard, burn out."),
                new Kit("classic", "&f&lClassic", Material.FISHING_ROD, "Iron armour, iron sword, bow and 16 arrows, a rod, 4 golden apples.")})
            KITS.put(k.id, k);
    }
    private static ItemStack item(Material m, int n, Object... ench) {
        ItemStack it = new ItemStack(m, n);
        ItemMeta im = it.getItemMeta();
        for (int i = 0; i + 1 < ench.length; i += 2) im.addEnchant((Enchantment) ench[i], (Integer) ench[i + 1], true);
        if (m.getMaxDurability() > 0) im.setUnbreakable(true);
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

    void giveKit(Player p, String id, boolean announce) {
        Kit k = KITS.get(id);
        if (k == null) return;
        if (!safe(p.getLocation()) && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "Pick kits on the spawn island.");
            return;
        }
        equipKeepWon(p, id);
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 0.8f, 1.1f);
        if (announce) EvadeHCF.msg(p, "Kit: " + k.name() + "&7. Drop down the hole in the middle to fight.");
    }

    /** A kit pick clears the inventory: crate wins held on the island come back on top of the new kit. */
    private void equipKeepWon(Player p, String id) {
        List<ItemStack> won = extras == null ? List.of() : extras.takeWon(p);
        equip(p, id);
        for (ItemStack it : won) extras.giveNow(p, it);
    }

    private static ItemStack[] set(Material boots, Material legs, Material chest, Material helm, int prot) {
        Material[] m = {boots, legs, chest, helm};
        ItemStack[] a = new ItemStack[4];
        for (int i = 0; i < 4; i++) {
            a[i] = prot > 0 ? item(m[i], 1, Enchantment.PROTECTION, prot) : item(m[i], 1);
            if (a[i].getItemMeta() instanceof LeatherArmorMeta lm) {
                lm.setColor(Color.fromRGB(0x8B0000));
                a[i].setItemMeta(lm);
            }
        }
        return a;
    }

    private void equip(Player p, String id) {
        clear(p);
        var inv = p.getInventory();
        Material I = Material.IRON_BOOTS;
        switch (id) {
            case "tank" -> {
                inv.setArmorContents(set(I, Material.IRON_LEGGINGS, Material.IRON_CHESTPLATE, Material.IRON_HELMET, 2));
                inv.setItem(0, item(Material.IRON_SWORD, 1));
                inv.setItem(1, new ItemStack(Material.GOLDEN_APPLE, 4));
            }
            case "archer" -> {
                inv.setArmorContents(set(Material.LEATHER_BOOTS, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_CHESTPLATE, Material.LEATHER_HELMET, 1));
                inv.setItem(0, item(Material.STONE_SWORD, 1));
                inv.setItem(1, item(Material.BOW, 1, Enchantment.POWER, 2, Enchantment.INFINITY, 1));
                inv.setItem(2, potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 2));
                inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, 2));
                inv.setItem(9, new ItemStack(Material.ARROW, 1));
            }
            case "scout" -> {
                inv.setArmorContents(set(Material.CHAINMAIL_BOOTS, Material.IRON_LEGGINGS, Material.CHAINMAIL_CHESTPLATE, Material.IRON_HELMET, 1));
                inv.setItem(0, item(Material.IRON_SWORD, 1, Enchantment.SHARPNESS, 1));
                inv.setItem(1, new ItemStack(Material.ENDER_PEARL, 6));
                inv.setItem(2, potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 2));
                inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, 2));
            }
            case "potter" -> {
                inv.setArmorContents(set(I, Material.IRON_LEGGINGS, Material.IRON_CHESTPLATE, Material.IRON_HELMET, 1));
                inv.setItem(0, item(Material.IRON_SWORD, 1));
                inv.setItem(1, potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 1));
                ItemStack heal = potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING, 1);
                for (int s = 2; s <= 8; s++) inv.setItem(s, heal.clone());
                inv.setItem(9, heal.clone());
            }
            case "berserker" -> {
                inv.setArmorContents(set(I, Material.IRON_LEGGINGS, Material.GOLDEN_CHESTPLATE, Material.GOLDEN_HELMET, 1));
                inv.setItem(0, item(Material.IRON_SWORD, 1, Enchantment.SHARPNESS, 1));
                inv.setItem(1, potion(Material.POTION, PotionType.STRENGTH, 1));
                inv.setItem(2, new ItemStack(Material.GOLDEN_APPLE, 2));
            }
            case "classic" -> {
                inv.setArmorContents(set(I, Material.IRON_LEGGINGS, Material.IRON_CHESTPLATE, Material.IRON_HELMET, 0));
                inv.setItem(0, item(Material.IRON_SWORD, 1));
                inv.setItem(1, item(Material.FISHING_ROD, 1));
                inv.setItem(2, item(Material.BOW, 1));
                inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, 4));
                inv.setItem(8, new ItemStack(Material.ARROW, 16));
            }
            default -> { // fighter
                id = "fighter";
                inv.setArmorContents(set(I, Material.IRON_LEGGINGS, Material.IRON_CHESTPLATE, Material.IRON_HELMET, 1));
                inv.setItem(0, item(Material.IRON_SWORD, 1, Enchantment.SHARPNESS, 1));
                inv.setItem(1, item(Material.FISHING_ROD, 1));
                inv.setItem(2, new ItemStack(Material.GOLDEN_APPLE, 3));
            }
        }
        kitOf.put(p.getUniqueId(), id);
        stats.set("players." + p.getUniqueId() + ".kit", id);
        if (!kitTemplate.containsKey(id)) {
            ItemStack[] all = p.getInventory().getContents(), copy = new ItemStack[all.length];
            for (int i = 0; i < all.length; i++) copy[i] = all[i] == null ? null : all[i].clone();
            kitTemplate.put(id, copy);
        }
        // guide EvadeKits /kiteditor: the player's saved order for this FFA kit (the template above stays the default order)
        if (duels != null && duels.editor != null) duels.editor.apply(p, "ffa:" + id);
    }

    /** Kit editor: put this FFA kit in the inventory without changing the player's kit, stats or level. */
    void equipForEditor(Player p, String id) {
        String keepKit = kitOf.get(p.getUniqueId()), keepStat = stats.getString("players." + p.getUniqueId() + ".kit");
        int lvl = p.getLevel();
        float xp = p.getExp();
        equip(p, KITS.containsKey(id) ? id : "fighter");
        if (keepKit == null) kitOf.remove(p.getUniqueId());
        else kitOf.put(p.getUniqueId(), keepKit);
        stats.set("players." + p.getUniqueId() + ".kit", keepStat);
        p.setLevel(lvl);
        p.setExp(xp);
    }

    /** Kit mastery: level 1 to 10, one level every 25 kills with that kit. */
    static int mastery(int kills) {
        return Math.min(10, 1 + kills / 25);
    }

    /** KitPvP chat tags: a trophy for the latest event winner, and a star for a kit at mastery 10. Ranks adds the rank tag in front. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onKpChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        StringBuilder pre = new StringBuilder();
        if (extras != null && p.getUniqueId().equals(extras.champion())) pre.append("&6\u2655 ");
        if (duels != null && duels.cup != null && duels.cup.champion(p.getUniqueId())) pre.append("&6&l[Champion] ");
        String kit = kitOf.get(p.getUniqueId());
        if (kit != null && mastery(stats.getInt("players." + p.getUniqueId() + ".mastery." + kit)) >= 10)
            pre.append("&8[").append(KITS.get(kit).name()).append("&e\u2726&8] ");
        if (pre.length() == 0) return;
        var tagC = EvadeHCF.c(pre.toString());
        io.papermc.paper.chat.ChatRenderer old = e.renderer();
        e.renderer((src, name, msg, viewer) -> tagC.append(old.render(src, name, msg, viewer)));
    }

    private static final Set<Material> REFILL = Set.of(Material.ARROW, Material.ENDER_PEARL, Material.POTION, Material.SPLASH_POTION, Material.MUSHROOM_STEW);

    /** A kill tops your kit's arrows, pearls, potions and soup back up and gives a golden apple. */
    private void refill(Player k) {
        if (!in(k) || k.isDead()) return;
        ItemStack[] tp = kitTemplate.get(kitOf.get(k.getUniqueId()));
        var inv = k.getInventory();
        if (tp != null) {
            List<ItemStack> done = new ArrayList<>();
            for (int i = 0; i < Math.min(36, tp.length); i++) {
                ItemStack want = tp[i];
                if (want == null || !REFILL.contains(want.getType()) || done.stream().anyMatch(want::isSimilar)) continue;
                done.add(want);
                int need = 0, have = 0;
                for (int j = 0; j < Math.min(36, tp.length); j++) if (tp[j] != null && tp[j].isSimilar(want)) need += tp[j].getAmount();
                for (ItemStack it : inv.getStorageContents()) if (it != null && it.isSimilar(want)) have += it.getAmount();
                for (int left = need - have; left > 0; ) {
                    ItemStack add = want.clone();
                    add.setAmount(Math.min(left, want.getMaxStackSize()));
                    left -= add.getAmount();
                    if (!inv.addItem(add).isEmpty()) break;
                }
            }
        }
        inv.addItem(new ItemStack(Material.GOLDEN_APPLE));
    }

    /** Shows every item of a kit before you take it (right-click in the kit menu). */
    private void preview(Player p, String id) {
        ItemStack[] tp = kitTemplate.get(id);
        if (tp == null) {
            if (!safe(p.getLocation())) {
                EvadeHCF.bad(p, "Preview kits on the spawn island.");
                return;
            }
            // work the kit out once on the island, then put the player's things back
            ItemStack[] keep = p.getInventory().getContents();
            String keepKit = kitOf.get(p.getUniqueId()), keepStat = stats.getString("players." + p.getUniqueId() + ".kit");
            equip(p, id);
            tp = kitTemplate.get(id);
            p.getInventory().setContents(keep);
            if (keepKit == null) kitOf.remove(p.getUniqueId());
            else kitOf.put(p.getUniqueId(), keepKit);
            stats.set("players." + p.getUniqueId() + ".kit", keepStat);
            if (tp == null) return;
        }
        Kit k = KITS.get(id);
        Preview h = new Preview();
        Inventory inv = Bukkit.createInventory(h, 54, EvadeHCF.c("&8Preview: " + k.name()));
        h.inv = inv;
        h.kit = id;
        for (int i = 0; i < Math.min(36, tp.length); i++) if (tp[i] != null) inv.setItem(i < 9 ? 27 + i : i - 9, tp[i].clone());
        for (int i = 36; i < Math.min(40, tp.length); i++) if (tp[i] != null) inv.setItem(45 + (39 - i), tp[i].clone());
        inv.setItem(49, named(Material.LIME_DYE, "&a&lTake this kit"));
        inv.setItem(53, named(Material.ARROW, "&7Back"));
        p.openInventory(inv);
    }

    private static final class Preview implements InventoryHolder {
        Inventory inv;
        String kit;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreviewClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Preview h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (e.getRawSlot() == 49) {
            p.closeInventory();
            giveKit(p, h.kit, true);
        } else if (e.getRawSlot() == 53) openMenu(p);
    }

    private static final String MENU = "Kit Selector";

    private static final class Menu implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void openMenu(Player p) {
        Menu h = new Menu();
        Inventory inv = Bukkit.createInventory(h, 27, EvadeHCF.c("&8" + MENU));
        h.inv = inv;
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.displayName(EvadeHCF.c(" "));
        pane.setItemMeta(pm);
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        int slot = 10;
        String cur = kitOf.get(p.getUniqueId());
        for (Kit k : KITS.values()) {
            ItemStack it = new ItemStack(k.icon());
            ItemMeta im = it.getItemMeta();
            im.displayName(EvadeHCF.c(k.name()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (String line : wrap(k.about(), 34)) lore.add(EvadeHCF.c("&7" + line).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            lore.add(EvadeHCF.c(" "));
            lore.add(EvadeHCF.c(k.id().equals(cur) ? "&aEquipped" : "&aFree &8• &eLeft-click to equip").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            int mk = stats.getInt("players." + p.getUniqueId() + ".mastery." + k.id());
            int ml = mastery(mk);
            lore.add(EvadeHCF.c("&7Mastery: &e" + (ml == 10 ? "&6&lLevel 10 (max)" : "Level " + ml + " &8(" + mk + "/" + (ml * 25) + " kills)")).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            if (plus != null && k.id().equals(plus.weekly.kitOfWeek()))
                lore.add(EvadeHCF.c("&6&l\u2605 Kit of the Week &e+" + KpWeekly.KOTW_BONUS + "% coins and XP").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            lore.add(EvadeHCF.c("&eRight-click to preview").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            im.lore(lore);
            im.addItemFlags(org.bukkit.inventory.ItemFlag.values());
            it.setItemMeta(im);
            inv.setItem(slot++, it);
        }
        boolean auto = stats.getBoolean("players." + p.getUniqueId() + ".auto", true);
        ItemStack t = new ItemStack(auto ? Material.LIME_DYE : Material.GRAY_DYE);
        ItemMeta tm = t.getItemMeta();
        tm.displayName(EvadeHCF.c((auto ? "&aAuto kit: ON" : "&7Auto kit: OFF")).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        tm.lore(List.of(EvadeHCF.c("&7Get your last kit back when you respawn.").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
        t.setItemMeta(tm);
        inv.setItem(22, t);
        p.openInventory(inv);
    }

    private static List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String word : s.split(" ")) {
            if (b.length() + word.length() + 1 > w && b.length() > 0) {
                out.add(b.toString());
                b.setLength(0);
            }
            if (b.length() > 0) b.append(' ');
            b.append(word);
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int s = e.getRawSlot();
        if (s == 22) {
            String k = "players." + p.getUniqueId() + ".auto";
            stats.set(k, !stats.getBoolean(k, true));
            openMenu(p);
            return;
        }
        int i = s - 10;
        if (i < 0 || i >= KITS.size()) return;
        String id = new ArrayList<>(KITS.keySet()).get(i);
        if (e.isRightClick()) {
            preview(p, id);
            return;
        }
        p.closeInventory();
        giveKit(p, id, true);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu || e.getView().getTopInventory().getHolder() instanceof Preview) e.setCancelled(true);
    }

    private ItemStack named(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        it.setItemMeta(im);
        return it;
    }

    private void lobbyItems(Player p) {
        p.getInventory().setItem(0, named(Material.NETHER_STAR, "&c&lKit Selector &7(right click)"));
        String last = stats.getString("players." + p.getUniqueId() + ".kit");
        if (last != null && KITS.containsKey(last))
            p.getInventory().setItem(1, named(Material.CLOCK, "&e&lLast kit: &f" + KITS.get(last).name().replaceAll("&[0-9a-fk-or]", "") + " &7(right click)"));
        p.getInventory().setItem(4, named(Material.DIAMOND, DUELS_ITEM));
        p.getInventory().setItem(8, named(Material.RED_BED, "&7Back to the &c&lHub &7(right click)"));
    }

    /** The spawn hotbar's duel gem (not a weapon, so it's no use if carried off the island) (ranked and unranked 1v1s, FFA, bots, parties: what used to be Practice). */
    private static final String DUELS_ITEM = "&c&lDuels &7(right click)";

    private boolean duelsItem(org.bukkit.inventory.ItemStack it) {
        if (it == null || it.getType() != Material.DIAMOND || !it.hasItemMeta() || !it.getItemMeta().hasDisplayName()) return false;
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName()).startsWith("Duels (right click)");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        if (e.getClickedBlock() != null && e.getAction() == Action.RIGHT_CLICK_BLOCK && !EvadeHCF.staff(p)
                && e.getClickedBlock().getState() instanceof InventoryHolder) {
            e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getItem() == null) return;
        if (e.getItem().getType() == Material.NETHER_STAR) {
            e.setCancelled(true);
            openMenu(p);
        } else if (duelsItem(e.getItem()) && safe(p.getLocation()) && !busy(p)) {
            e.setCancelled(true);
            if (duels != null) duels.openQueue(p);
        } else if (e.getItem().getType() == Material.RED_BED) {
            e.setCancelled(true);
            back(p);
        } else if (e.getItem().getType() == Material.CLOCK && safe(p.getLocation())) {
            e.setCancelled(true);
            String last = stats.getString("players." + p.getUniqueId() + ".kit");
            if (last != null && KITS.containsKey(last)) giveKit(p, last, true);
        }
    }

    void back(Player p) {
        if (tagged(p) && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "You can't leave KitPvP while in combat.");
            return;
        }
        if (!safe(p.getLocation()) && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "Go back to the spawn island first (&f/spawn&c).");
            return;
        }
        if (hcf.hub != null && hcf.hub.ready()) hcf.hub.send(p);
        else hcf.join(p);
    }

    // ================================================================ the fight

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!in(p) || busy(p)) return;
        Location to = e.getTo(), from = e.getFrom();
        if (to.getY() < KILL_Y && !p.isDead() && p.getGameMode() == GameMode.SURVIVAL) {
            p.setHealth(0);
            return;
        }
        if (to.getBlockX() == from.getBlockX() && to.getBlockY() == from.getBlockY() && to.getBlockZ() == from.getBlockZ()) return;
        boolean was = safe(from), now = safe(to);
        if (was && !now) {
            if (!kitOf.containsKey(p.getUniqueId()) && !EvadeHCF.staff(p)) {
                String last = stats.getString("players." + p.getUniqueId() + ".kit", "fighter");
                equipKeepWon(p, KITS.containsKey(last) ? last : "fighter");
                EvadeHCF.msg(p, "No kit picked, so you got " + KITS.get(kitOf.get(p.getUniqueId())).name() + "&7.");
            }
            leftSpawn.put(p.getUniqueId(), System.currentTimeMillis());
            if (extras != null) extras.onDrop(p);
        } else if (!was && now && tagged(p) && !EvadeHCF.staff(p)) {
            e.setTo(from);
            EvadeHCF.bad(p, "You can't go back to the island while in combat.");
        }

    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !in(p) || busy(p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID) return;
        if (safe(p.getLocation())) {
            e.setCancelled(true);
            return;
        }
        // the drop from the island never hurts: the first landing within 30s of leaving it is free
        Long left = leftSpawn.get(p.getUniqueId());
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && left != null) {
            leftSpawn.remove(p.getUniqueId());
            if (System.currentTimeMillis() - left < 30_000) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v) || !in(v) || busy(v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v || busy(a)) return;
        if (safe(a.getLocation()) || safe(v.getLocation())) {
            e.setCancelled(true);
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (killProt.getOrDefault(v.getUniqueId(), 0L) > nowMs) { // 3 s after a kill nobody can clean you
            e.setCancelled(true);
            a.sendActionBar(EvadeHCF.c("&7" + v.getName() + " just got a kill: &fprotected for a moment"));
            return;
        }
        killProt.remove(a.getUniqueId()); // hitting someone ends your own protection
    }

    /** Players on the safe island can't heal fighters below with splashes. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSafeSplash(org.bukkit.event.entity.PotionSplashEvent e) {
        if (!(e.getPotion().getShooter() instanceof Player t) || !in(t) || !safe(t.getLocation())) return;
        for (var le : e.getAffectedEntities())
            if (le instanceof Player v && v != t && !safe(v.getLocation())) e.setIntensity(le, 0);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHitDone(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v) || !in(v) || busy(v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v) return;
        if (!busy(a)) { // tag only on hits that landed (MONITOR, not cancelled)
            long until = System.currentTimeMillis() + 15_000;
            if (!tagged(v)) EvadeHCF.msg(v, "&cIn combat &7for 15s.");
            hcf.cancelWarmup(v, "you got into combat");
            hcf.cancelWarmup(a, "you got into combat");
            tag.put(v.getUniqueId(), until);
            tag.put(a.getUniqueId(), until);
            lastHit.put(v.getUniqueId(), a.getUniqueId());
            startTagBars();
        }
        double d = Math.min(e.getFinalDamage(), v.getHealth());
        if (d > 0) dealt.computeIfAbsent(v.getUniqueId(), x -> new HashMap<>()).merge(a.getUniqueId(), d, Double::sum);
        if (d > 0 && extras != null) extras.onDamage(a, v, d);
        combo(a, v);
    }

    /** X18: attacker -> {victim, hits in a row}. Getting hit, or 3 s without a hit, breaks the combo. */
    private final Map<UUID, Object[]> combos = new HashMap<>();

    private void combo(Player a, Player v) {
        long now = System.currentTimeMillis();
        combos.remove(v.getUniqueId());
        Object[] c = combos.get(a.getUniqueId());
        int n = c != null && v.getUniqueId().equals(c[0]) && now - (long) c[2] < 3000 ? (int) c[1] + 1 : 1;
        combos.put(a.getUniqueId(), new Object[]{v.getUniqueId(), n, now});
        if (n < 3) return;
        a.sendActionBar(EvadeHCF.c((n >= 10 ? "&4&l" : n >= 6 ? "&c&l" : "&e&l") + n + " HIT COMBO"));
        String key = "players." + a.getUniqueId() + ".combo";
        if (n > stats.getInt(key, 0)) stats.set(key, n);
    }

    private void startTagBars() {
        if (barTask) return;
        barTask = true;
        Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            long now = System.currentTimeMillis();
            for (Player p : world.getPlayers()) {
                long until = tag.getOrDefault(p.getUniqueId(), 0L);
                org.bukkit.boss.BossBar b = tagBars.get(p.getUniqueId());
                if (until <= now || busy(p)) {
                    if (b != null) b.removeAll();
                    tagBars.remove(p.getUniqueId());
                    continue;
                }
                if (b == null) {
                    b = Bukkit.createBossBar("", org.bukkit.boss.BarColor.RED, org.bukkit.boss.BarStyle.SOLID);
                    b.addPlayer(p);
                    tagBars.put(p.getUniqueId(), b);
                }
                b.setTitle(org.bukkit.ChatColor.RED + "" + org.bukkit.ChatColor.BOLD + "COMBAT " + org.bukkit.ChatColor.WHITE + String.format(Locale.ROOT, "%.1fs", (until - now) / 1000.0));
                b.setProgress(Math.max(0, Math.min(1, (until - now) / 15000.0)));
            }
            tagBars.keySet().removeIf(u -> {
                Player p = Bukkit.getPlayer(u);
                if (p != null && in(p)) return false;
                tagBars.get(u).removeAll();
                return true;
            });
        }, 4L, 4L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearl(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL || !in(e.getPlayer())) return;
        if (safe(e.getTo()) && !safe(e.getFrom())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "You can't pearl onto the spawn island.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity();
        if (!in(v)) return;
        e.getDrops().clear();
        if (busy(v)) {
            e.setDroppedExp(0);
            e.deathMessage(null);
            return;
        }
        e.setDroppedExp(0);
        e.setKeepLevel(false);
        e.deathMessage(null);
        Player k = v.getKiller();
        if (k == null) {
            UUID h = lastHit.get(v.getUniqueId());
            if (h != null && tag.getOrDefault(v.getUniqueId(), 0L) > System.currentTimeMillis()) k = Bukkit.getPlayer(h);
        }
        died(v, k);
    }

    private void died(Player v, Player k) {
        UUID vu = v.getUniqueId();
        if (hcf.fightLog != null) hcf.fightLog.recap(v, k);
        if (hcf.staffTools != null) hcf.staffTools.save(v, k, "kitpvp");
        add(vu, "deaths", 1);
        stats.set("players." + vu + ".name", v.getName());
        int lost = streak.getOrDefault(vu, 0);
        String vKit = kitOf.get(vu), kKit = k != null ? kitOf.get(k.getUniqueId()) : null;
        if (vKit != null) stats.set("kitstats." + vKit + ".deaths", stats.getInt("kitstats." + vKit + ".deaths") + 1); // X29
        if (kKit != null && k != v) stats.set("kitstats." + kKit + ".kills", stats.getInt("kitstats." + kKit + ".kills") + 1);
        if (kKit != null && vKit != null && k != v) stats.set("kitstats." + kKit + ".vs." + vKit, stats.getInt("kitstats." + kKit + ".vs." + vKit) + 1);
        streak.remove(vu);
        tag.remove(vu);
        lastHit.remove(vu);
        dealt.remove(vu);
        kitOf.remove(vu);
        String line;
        if (k != null && k != v && in(k)) {
            UUID ku = k.getUniqueId();
            boolean farmed = extras != null && extras.farmed(k, v); // once: it records the kill
            stats.set("players." + ku + ".name", k.getName());
            int s;
            if (farmed) s = streak.getOrDefault(ku, 0); // alt or repeat kill: no stat, no streak, no heal (streak kept)
            else {
                add(ku, "kills", 1);
                if (seasons != null) seasons.kill(k, v);
                s = streak.merge(ku, 1, Integer::sum);
                if (s > stats.getInt("players." + ku + ".best", 0)) stats.set("players." + ku + ".best", s);
            }
            String hp = String.format(Locale.ROOT, "%.1f", k.getHealth() / 2);
            line = "&c" + v.getName() + " &7was slain by &a" + k.getName() + " &7(&c" + hp + "❤&7)";
            String custom = plus == null ? null : plus.shop.killLine(ku, k.getName(), v.getName(), hp);
            if (custom != null) line = custom;
            if (!farmed) {
                var mh = k.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                k.setHealth(mh == null ? 20 : mh.getValue());
                k.setFireTicks(0);
                k.playSound(k.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
            }
            if (!farmed && s % 5 == 0) {
                for (Player o : world.getPlayers()) if (o == k || plus == null || plus.wants(o, "streaks")) o.sendMessage(EvadeHCF.c("&c&lKITPVP &8» &f" + k.getName() + " &7is on a &c" + s + " kill streak&7!"));
                world.playSound(k.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.6f);
            }
            if (lost >= 5) for (Player o : world.getPlayers()) if (o == k || o == v || plus == null || plus.wants(o, "streaks")) o.sendMessage(EvadeHCF.c("&c&lKITPVP &8» &f" + k.getName() + " &7ended &f" + v.getName() + "&7's &c" + lost + " kill streak&7."));
            Map<UUID, Double> hits = dealt.getOrDefault(vu, Map.of());
            double total = hits.values().stream().mapToDouble(Double::doubleValue).sum();
            double share = total <= 0 ? 1.0 : hits.getOrDefault(ku, 0.0) / total;
            if (extras != null) extras.onKill(k, v, s, share, farmed);
            if (bounty != null) bounty.onKill(k, v, s, farmed);
            if (!farmed) revenge(k, v);
            if (duels != null && k.isOnline()) {
                final String kn = k.getName();
                Bukkit.getScheduler().runTaskLater(hcf, () -> {
                    if (v.isOnline() && k.isOnline())
                        v.sendMessage(EvadeHCF.c("&7Want a rematch on even terms? &c&n[1v1 " + kn + "]")
                                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/duel " + kn))
                                .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(EvadeHCF.c("&7Send &f" + kn + " &7a duel request"))));
                }, 30L);
            }
            if (prestige != null && !farmed) prestige.killEffect(k, v.getLocation());
            if (total > 0) {
                List<Map.Entry<UUID, Double>> helpers = new ArrayList<>(hits.entrySet());
                helpers.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
                int n = 0;
                for (Map.Entry<UUID, Double> en : helpers) {
                    if (n >= 4 || en.getKey().equals(ku) || en.getValue() / total < 0.15) continue;
                    Player h = Bukkit.getPlayer(en.getKey());
                    if (h == null || !in(h)) continue;
                    n++;
                    add(en.getKey(), "assists", 1);
                    if (extras != null) extras.onAssist(h, v, en.getValue() / total);
                    else EvadeHCF.msg(h, "Assist on &f" + v.getName() + "&7.");
                }
            }
            if (!farmed) {
                refill(k);
                killProt.put(ku, System.currentTimeMillis() + 3000);
            }
            String kk = kitOf.get(ku);
            if (kk != null && !farmed) {
                String mk = "players." + ku + ".mastery." + kk;
                int before = mastery(stats.getInt(mk));
                stats.set(mk, stats.getInt(mk) + 1);
                int after = mastery(stats.getInt(mk));
                if (after > before) {
                    EvadeHCF.msg(k, KITS.get(kk).name() + " &7mastery is now &e&lLevel " + after + (after == 10 ? " &6(max!)" : "") + "&7.");
                    k.playSound(k.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                }
            }
            hcf.deathbanKill(k, v);
        } else line = "&c" + v.getName() + " &7died.";
        if (extras != null) extras.onDeath(v);
        for (Player o : world.getPlayers()) if (plus == null || plus.seesKill(o, k, v)) o.sendMessage(EvadeHCF.c(line));
        save();
    }

    private void add(UUID u, String key, int n) {
        String k = "players." + u + "." + key;
        stats.set(k, stats.getInt(k, 0) + n);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (in(p) && tagged(p) && !busy(p) && !EvadeHCF.staff(p)) {
            UUID h = lastHit.get(p.getUniqueId());
            Player k = h == null ? null : Bukkit.getPlayer(h);
            for (Player o : world.getPlayers()) if (o != p) o.sendMessage(EvadeHCF.c("&c" + p.getName() + " &7logged out in combat."));
            died(p, k);
        }
        tag.remove(p.getUniqueId());
        kitOf.remove(p.getUniqueId());
        streak.remove(p.getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && in(p)) {
            e.setCancelled(true);
            p.setFoodLevel(20);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (in(e.getPlayer()) && !EvadeHCF.staff(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && in(p) && !EvadeHCF.staff(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (in(e.getPlayer()) && !(EvadeHCF.staff(e.getPlayer()) && e.getPlayer().getGameMode() == GameMode.CREATIVE)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (in(e.getPlayer()) && !(EvadeHCF.staff(e.getPlayer()) && e.getPlayer().getGameMode() == GameMode.CREATIVE)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawnMob(CreatureSpawnEvent e) {
        if (realm(e.getLocation().getWorld()) && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    // ================================================================ commands inside KitPvP

    /** HCF gameplay commands: blocked outside HCF for everyone, staff included, so realms never mix. */
    static final Set<String> HCF_ONLY = Set.of("f", "t", "team", "faction", "factions", "pvp", "pvptimer", "starterkit", "lives", "class",
            "classes", "hcfclass", "stairway", "stairs", "heaven", "dtc", "core", "bounty", "bounties", "places", "areas", "spawnmenu",
            "blackmarket", "shards", "shard", "citadel", "conquest", "duel", "duels", "parkour", "pk", "tournament", "tourney", "f2", "focus", "stuck");

    private static final Set<String> ALLOWED = Set.of("hall", "seasons", "kitpvp", "kp", "ffa", "server", "free", "earn", "rewards", "claim", "mailbox", "mail", "kit", "kits", "hcf", "play", "spawn", "hub", "lobby", "keys", "key", "crates", "quests", "quest", "level", "events", "kpshop", "kpstats", "kptop", "kpevent", "kpevents", "kpkeys", "echest", "enderchest", "ec",
            "msg", "tell", "w", "whisper", "m", "r", "reply", "list", "who", "online", "rules", "help", "report", "appeal", "bugreport", "bugs", "friend", "friends",
            "helpop", "ping", "discord", "ignore", "unignore", "logout", "stats", "patchnotes", "guide", "rank", "ranks", "pt",
            "chatcolor", "chatcolour", "tags", "trails", "combattag", "ct", "energy", "kitstats", "warp", "warps",
            "vote", "poll", "refer", "referral", "invited", "recap", "mymap", "maprecap", // 1.58.0
            "winter", "presents", "mentor", "perks", "nick"); // 1.61.0, 1.62.0

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        String label = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        if (duels != null && KpDuels.LABELS.contains(label)) {
            e.setCancelled(true);
            String[] parts = e.getMessage().trim().split("\\s+");
            duels.command(p, label, Arrays.copyOfRange(parts, 1, parts.length));
            return;
        }
        if (busy(p) && !EvadeHCF.staff(p) && !Set.of("msg", "tell", "w", "r", "reply", "ping", "list", "help").contains(label)) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "Finish your match first. In FFA or spectating? &f/leave");
            return;
        }
        if (plus != null && KpPlus.LABELS.contains(label)) {
            e.setCancelled(true);
            String[] parts = e.getMessage().trim().split("\\s+");
            plus.command(p, label, Arrays.copyOfRange(parts, 1, parts.length));
            return;
        }
        if (HCF_ONLY.contains(label)) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "/" + label + " is an HCF command. Use &f/hcf &cto play HCF.");
            return;
        }
        switch (label) {
            case "kitstats" -> {
                e.setCancelled(true);
                kitStats(p);
                return;
            }
            case "cosmetics", "killfx", "killeffects", "kpcosmetics", "trails" -> {
                e.setCancelled(true);
                if (plus != null) plus.shop.open(p);
                else if (extras != null) extras.openCosmetics(p);
                return;
            }
            case "keys", "key", "crates" -> {
                e.setCancelled(true);
                if (extras != null) extras.openKeys(p);
                return;
            }
            case "quests", "quest", "level", "missions", "mission", "daily" -> {
                e.setCancelled(true);
                if (extras != null) extras.openQuests(p);
                return;
            }
            case "events", "schedule", "schedules", "kpevents" -> {
                e.setCancelled(true);
                if (extras != null) extras.openEvents(p);
                return;
            }
            case "shop", "merchant" -> {
                e.setCancelled(true);
                if (!safe(p.getLocation()) && !EvadeHCF.staff(p)) EvadeHCF.bad(p, "The shop is on the spawn island.");
                else if (extras != null) extras.openShop(p);
                return;
            }
            case "echest", "enderchest", "ec", "eechest", "eenderchest", "ender", "eec" -> {
                e.setCancelled(true);
                if (tagged(p) && !EvadeHCF.staff(p)) EvadeHCF.bad(p, "You can't open your ender chest while in combat.");
                else if (extras != null) extras.openEchest(p);
                return;
            }
            case "kit", "kits" -> {
                e.setCancelled(true);
                if (!safe(p.getLocation()) && !EvadeHCF.staff(p)) EvadeHCF.bad(p, "Pick kits on the spawn island.");
                else openMenu(p);
                return;
            }
            case "spawn" -> {
                e.setCancelled(true);
                if (tagged(p) && !EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, "You can't go to spawn while in combat.");
                    return;
                }
                hcf.warmup(p, safe(p.getLocation()) || EvadeHCF.staff(p) ? 0 : 10, spawn(), "the KitPvP spawn");
                return;
            }
            case "hub", "lobby" -> {
                e.setCancelled(true);
                back(p);
                return;
            }
            case "logout" -> {
                e.setCancelled(true);
                EvadeHCF.msg(p, tagged(p) ? "&cYou're in combat: logging out now counts as a death." : "You can log out safely here.");
                return;
            }
            default -> {
            }
        }
        if (EvadeHCF.staff(p) || ALLOWED.contains(label)) {
            if ((label.equals("hcf") || label.equals("play")) && e.getMessage().trim().split(" ").length == 1) {
                e.setCancelled(true);
                if (tagged(p) && !EvadeHCF.staff(p)) EvadeHCF.bad(p, "You can't leave KitPvP while in combat.");
                else if (!safe(p.getLocation()) && !EvadeHCF.staff(p)) EvadeHCF.bad(p, "Go back to the spawn island first (&f/spawn&c).");
                else hcf.join(p);
            }
            return;
        }
        e.setCancelled(true);
        EvadeHCF.bad(p, "/" + label + " doesn't work in KitPvP. &f/hcf &cto go back.");
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String lbl, String[] a) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "" -> {
                if (s instanceof Player p) {
                    if (in(p)) openMenu(p);
                    else go(p);
                }
            }
            case "stats" -> {
                String name = a.length > 1 ? a[1] : s.getName();
                ConfigurationSection pl = stats.getConfigurationSection("players");
                String id = null;
                if (pl != null) for (String k : pl.getKeys(false)) if (name.equalsIgnoreCase(pl.getString(k + ".name"))) id = k;
                if (id == null) {
                    EvadeHCF.bad(s, "No KitPvP stats for " + name + ".");
                    return true;
                }
                int k = pl.getInt(id + ".kills"), d = pl.getInt(id + ".deaths");
                s.sendMessage(EvadeHCF.c("&c&lKITPVP &8» &f" + pl.getString(id + ".name") + "&7: &a" + k + " &7kills, &c" + d + " &7deaths, KDR &f"
                        + kdr(k, d) + "&7, assists &f" + pl.getInt(id + ".assists") + "&7, best streak &e" + pl.getInt(id + ".best") + "&7, best combo &e" + pl.getInt(id + ".combo")));
            }
            case "season", "seasons" -> {
                if (seasons != null) seasons.command(s);
            }
            case "top" -> {
                ConfigurationSection pl = stats.getConfigurationSection("players");
                List<String> ids = pl == null ? List.of() : new ArrayList<>(pl.getKeys(false));
                List<String> sorted = new ArrayList<>(ids);
                sorted.sort((x, y) -> pl.getInt(y + ".kills") - pl.getInt(x + ".kills"));
                s.sendMessage(EvadeHCF.c("&c&lKITPVP &7top kills"));
                int n = 0;
                for (String id : sorted) {
                    if (pl.getInt(id + ".kills") <= 0 || ++n > 10) break;
                    s.sendMessage(EvadeHCF.c("&7" + n + ". &f" + pl.getString(id + ".name", "?") + " &8- &a" + pl.getInt(id + ".kills") + " &7kills"));
                }
                if (n == 0) s.sendMessage(EvadeHCF.c("&7No kills yet."));
            }
            case "rebuild" -> {
                if (!EvadeHCF.staff(s)) return true;
                build();
                EvadeHCF.msg(s, "KitPvP arena rebuilt.");
            }
            default -> EvadeHCF.msg(s, "&f/kitpvp &7go to KitPvP or pick a kit, &f/kitpvp stats [name]&7, &f/kitpvp top&7, &f/hcf &7back to HCF.");
        }
        return true;
    }

    static String kdr(int k, int d) {
        return String.format(Locale.ROOT, "%.2f", d == 0 ? k : (double) k / d);
    }

    // ================================================================ placeholders

    String placeholder(Player p, String id) {
        UUID u = p.getUniqueId();
        String b = "players." + u + ".";
        return switch (id) {
            case "kp_elo", "kp_division" -> duels == null ? "1000" : duels.placeholder(p, id);
            case "kp_kills" -> String.valueOf(stats.getInt(b + "kills"));
            case "kp_deaths" -> String.valueOf(stats.getInt(b + "deaths"));
            case "kp_assists" -> String.valueOf(stats.getInt(b + "assists"));
            case "kp_kdr" -> kdr(stats.getInt(b + "kills"), stats.getInt(b + "deaths"));
            case "kp_best" -> String.valueOf(stats.getInt(b + "best"));
            case "kp_combo" -> String.valueOf(stats.getInt(b + "combo"));
            case "kp_streak" -> String.valueOf(streak.getOrDefault(u, 0));
            case "kp_kit" -> {
                String k = kitOf.get(u);
                yield k == null ? "&7None" : KITS.get(k).name();
            }
            case "kp_combat" -> tagged(p) ? "&c" + ((tag.get(u) - System.currentTimeMillis()) / 1000 + 1) + "s" : "&aSafe";
            case "kp_online" -> String.valueOf(world == null ? 0 : world.getPlayers().size());
            case "realm" -> in(p) ? "KitPvP" : hcf.hub != null && hcf.hub.in(p) ? "Hub" : "HCF";
            default -> extras == null ? null : extras.placeholder(p, id);
        };
    }

    /** X56: marks kitpvp.yml for the next SafeStore write (every 60 s and on shutdown) instead of writing it now. */
    void save() {
        SafeStore.mark(stats, statsFile);
    }
}