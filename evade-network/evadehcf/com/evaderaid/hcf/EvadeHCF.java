package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Evade Network's own Hardcore Factions core: teams with an 8 player roster and 5 online, wand claims,
 * DTR and raidable teams, deathbans from the HCF map, combat tag, pearl cooldown, PvP timer, SOTW,
 * KOTH, map kit enchant limits and the four classic classes.
 */
public final class EvadeHCF extends JavaPlugin implements Listener {

    static final TextColor RED = TextColor.color(0xFF3B3B), DARK = TextColor.color(0x8B0000);
    static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    // settings
    String worldName;
    DimensionSites dimSites;
    TeamBuffs teamBuffs;
    HoldOutpost outpost;
    HoldOutpost netherOutpost;
    FarmBoost farmBoost;
    int spawnRadius, warzoneRadius, borderRadius, roster, online, minSide, maxSide, maxClaims, buffer, claimMax;
    double dtrCap, dtrLoss, dtrRegen, dtrBase, dtrPer, dtrPerMember;
    int gappleSec, godAppleSec;
    Set<Material> banned = EnumSet.noneOf(Material.class);
    final Map<UUID, Long> gapple = new HashMap<>(), godApple = new HashMap<>();
    long regenFreezeMs, regenEveryMs;
    int deathbanMin, combatSec, pearlSec, pvpTimerMin, homeWarmup, stuckWarmup;
    String tntMode;
    List<String> blockedTagged, blockedInWorld;
    Map<Enchantment, Integer> enchantCaps = new HashMap<>();
    HcfPlus plus;
    TeamQuests quests;
    NewPlayers newPlayers;

    // state
    final Map<String, Team> teams = new LinkedHashMap<>();
    final Map<UUID, String> playerTeam = new HashMap<>();
    final Map<UUID, Long> deathban = new HashMap<>();
    final Map<UUID, Integer> pvpTimer = new HashMap<>(); // seconds left
    final Set<UUID> pvpDone = new HashSet<>(); // got their first timer already
    final Map<UUID, Long> combat = new HashMap<>();
    final Map<UUID, Long> pearl = new HashMap<>();
    final Set<UUID> teamChat = new HashSet<>();
    final Map<UUID, Location[]> selection = new HashMap<>();
    final Map<UUID, BukkitWarmup> warmups = new HashMap<>();
    long sotwEnd;

    NamespacedKey wandKey;
    Koth koth;
    Classes classes;
    Guide guide;
    Extras extras;
    Shop shop;
    SpawnExtras spawnExtras;
    Community community;

    /** A short line over everyone's hotbar instead of a chat line. */
    static void barAll(String s) {
        for (Player o : Bukkit.getOnlinePlayers()) o.sendActionBar(c(s));
    }

    /** How far from an event you can be and still count as taking part: you see its bar and its news. */
    static final double EVENT_RANGE = 150;

    static boolean nearEvent(Player p, Location at) {
        if (at == null || at.getWorld() == null || !p.getWorld().equals(at.getWorld())) return false;
        double dx = p.getLocation().getX() - at.getX(), dz = p.getLocation().getZ() - at.getZ();
        return dx * dx + dz * dz <= EVENT_RANGE * EVENT_RANGE;
    }

    /** An event's boss bar shows only for the players taking part in it (near it). */
    static void syncBar(org.bukkit.boss.BossBar bar, Location at) {
        if (bar == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean in = nearEvent(p, at), has = bar.getPlayers().contains(p);
            if (in && !has) bar.addPlayer(p);
            else if (!in && has) bar.removePlayer(p);
        }
    }

    /** Action-bar news for the players at an event only. */
    static void barNear(Location at, String s) {
        for (Player o : Bukkit.getOnlinePlayers()) if (nearEvent(o, at)) o.sendActionBar(c(s));
    }

    /** A big title on everyone's screen. */
    static void titleAll(String title, String sub) {
        for (Player o : Bukkit.getOnlinePlayers())
            o.showTitle(net.kyori.adventure.title.Title.title(c(title), c(sub), net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(300), java.time.Duration.ofMillis(3500), java.time.Duration.ofMillis(800))));
    }
    SpawnPolish polish;
    Additions additions;
    RoadWork roadWork;
    SpawnShops spawnShops;
    Progress progress;
    EventsPlus eventsPlus;
    EventsMax eventsMax;
    SpawnShow spawnShow;
    SpawnDistricts districts;
    Conquest conquest;
    Tournament tournament;
    private File dataFile;

    record BukkitWarmup(int task, Location start) {
    }

    KitPvp kitpvp;
    Hub hub;
    Ranks ranks;

    /** Register a listener whose handlers only see events from the HCF side (never KitPvP or the hub). */
    void listen(Listener l) {
        for (java.lang.reflect.Method m : l.getClass().getDeclaredMethods()) {
            EventHandler h = m.getAnnotation(EventHandler.class);
            if (h == null || m.getParameterCount() != 1 || !org.bukkit.event.Event.class.isAssignableFrom(m.getParameterTypes()[0])) continue;
            @SuppressWarnings("unchecked")
            Class<? extends org.bukkit.event.Event> type = (Class<? extends org.bukkit.event.Event>) m.getParameterTypes()[0];
            m.setAccessible(true);
            getServer().getPluginManager().registerEvent(type, l, h.priority(), (li, ev) -> {
                if (!type.isInstance(ev) || realmEvent(ev)) return;
                try {
                    m.invoke(li, ev);
                } catch (java.lang.reflect.InvocationTargetException x) {
                    throw new org.bukkit.event.EventException(x.getCause());
                } catch (Throwable x) {
                    throw new org.bukkit.event.EventException(x);
                }
            }, this, h.ignoreCancelled());
        }
    }

    /** True when an event happens in KitPvP (or the hub), where HCF rules don't apply. */
    boolean realmEvent(org.bukkit.event.Event ev) {
        try {
            if (ev instanceof PlayerTeleportEvent t)
                return KitPvp.realm(t.getFrom().getWorld()) && (t.getTo() == null || KitPvp.realm(t.getTo().getWorld()));
            if (ev instanceof PlayerChangedWorldEvent || ev instanceof PlayerLoginEvent) return false;
            World w = null;
            if (ev instanceof PlayerEvent pe) w = pe.getPlayer().getWorld();
            else if (ev instanceof EntityEvent ee) w = ee.getEntity().getWorld();
            else if (ev instanceof BlockEvent be) w = be.getBlock().getWorld();
            else if (ev instanceof org.bukkit.event.inventory.InventoryEvent ie) w = ie.getView().getPlayer().getWorld();
            else if (ev instanceof org.bukkit.event.world.WorldEvent we) w = we.getWorld();
            else if (ev instanceof org.bukkit.event.vehicle.VehicleEvent ve) w = ve.getVehicle().getWorld();
            else if (ev instanceof org.bukkit.event.hanging.HangingEvent he) w = he.getEntity().getWorld();
            return KitPvp.realm(w);
        } catch (Throwable x) {
            return false;
        }
    }

    // ================================================================ lifecycle

    @Override
    public void onEnable() {
        saveDefaultConfig();
        wandKey = new NamespacedKey(this, "claim_wand");
        loadSettings();
        dataFile = new File(getDataFolder(), "data.yml");
        load();
        koth = new Koth(this);
        classes = new Classes(this);
        guide = new Guide(this);
        extras = new Extras(this);
        shop = new Shop(this);
        conquest = new Conquest(this);
        tournament = new Tournament(this);
        spawnExtras = new SpawnExtras(this);
        community = new Community(this);
        polish = new SpawnPolish(this);
        spawnShops = new SpawnShops(this);
        progress = new Progress(this);
        eventsPlus = new EventsPlus(this);
        spawnShow = new SpawnShow(this);
        districts = new SpawnDistricts(this);
        additions = new Additions(this);
        roadWork = new RoadWork(this);
        listen(additions);
        listen(this);
        listen(guide);
        listen(extras);
        listen(shop);
        listen(tournament);
        listen(spawnExtras);
        listen(spawnShops);
        listen(progress);
        listen(eventsPlus);
        listen(districts);
        getServer().getPluginManager().registerEvents(new LegacyCombat(this), this);
        getServer().getPluginManager().registerEvents(new SwordBlockFix(this), this); // X60: same block-hit for 1.8 and 1.21 clients
        listen(koth);
        seasons = new Seasons(this);
        fightLog = new FightLog(this);
        getServer().getPluginManager().registerEvents(fightLog, this);
        oreWatch = new OreWatch(this);
        getServer().getPluginManager().registerEvents(oreWatch, this);
        getServer().getPluginManager().registerEvents(new WorldTidy(this), this);
        collector = new Collector(this);
        getServer().getPluginManager().registerEvents(collector, this);
        lff = new LookingForFaction(this);
        getServer().getPluginManager().registerEvents(lff, this);
        firstSteps = new FirstSteps(this);
        getServer().getPluginManager().registerEvents(firstSteps, this);
        raidLog = new RaidLog(this);
        alerts = new HcfAlerts(this);
        getServer().getPluginManager().registerEvents(alerts, this);
        getServer().getPluginManager().registerEvents(new PortalGuard(this), this);
        SafeStore.start(this);
        staffTools = new StaffTools(this);
        getServer().getPluginManager().registerEvents(staffTools, this);
        guideUpgrades = new GuideUpgrades(this);
        getServer().getPluginManager().registerEvents(guideUpgrades, this);
        chatGuard = new ChatGuard(this);
        getServer().getPluginManager().registerEvents(chatGuard, this);
        warps = new Warps(this);
        keyGrants = new KeyGrants(this);
        getServer().getPluginManager().registerEvents(warps, this);
        Bukkit.getScheduler().runTaskLater(this, StaffTools::sweep, 100L);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (districts != null) districts.relabelDuelBoards();
        }, 400L);
        getServer().getPluginManager().registerEvents(raidLog, this);
        friends = new Friends(this);
        getServer().getPluginManager().registerEvents(friends, this);
        bugs = new BugBounty(this);
        getServer().getPluginManager().registerEvents(bugs, this);
        votes = new Votes(this); // server-list voting: 1 Common Key per site per day, /vote links, top voters
        getServer().getPluginManager().registerEvents(votes, this);
        votes.start();
        hall = new HallOfSeasons(this);
        getServer().getPluginManager().registerEvents(hall, this);
        recap = new MapRecap(this); // X3 + X23: "your map" cards, class stats, EOTW highlights
        getServer().getPluginManager().registerEvents(recap, this);
        comeback = new Comeback(this); // X54: a key and the patch notes after 14+ days away
        getServer().getPluginManager().registerEvents(comeback, this);
        chatCards = new ChatCards(this); // X48: hover a name in chat for that player's card
        getServer().getPluginManager().registerEvents(chatCards, this);
        moreEvents = new MoreEvents(this); // H17 Warzone Boss, H20 Kill Confirmed, H23 Egg Hunt (staff-started until John sets times)
        getServer().getPluginManager().registerEvents(moreEvents, this);
        referrals = new Referrals(this); // X53: /refer <friend> in your first day, both get a Common key after 5 h
        getServer().getPluginManager().registerEvents(referrals, this);
        dimSites = new DimensionSites(this);
        spawnPortals = new SpawnPortals(this); // the walk-in Nether and End gates on the HCF plaza
        getServer().getPluginManager().registerEvents(spawnPortals, this);
        Bukkit.getScheduler().runTaskTimer(this, spawnPortals::tick, 60L, 2L);
        netherExits = new NetherExits(this); // 1.60.4: the two walk-in exit gates far out on the east and west Nether roads
        getServer().getPluginManager().registerEvents(netherExits, this);
        Bukkit.getScheduler().runTaskTimer(this, netherExits::tick, 64L, 2L);
        Bukkit.getScheduler().runTaskLater(this, () -> netherExits.place(netherExits.nether()), 400L);
        netherMap = new NetherMap(this); // the downloaded HCF Nether map: spawners, return portal, roads
        getServer().getPluginManager().registerEvents(netherMap, this);
        teamBuffs = new TeamBuffs(this); // 1.60.0: team-wide timed effects (End KOTH Speed III)
        outpost = new HoldOutpost(this, "end"); // 1.60.5: the End square is a points + shards outpost
        netherOutpost = new HoldOutpost(this, "nether"); // 1.60.7: the Nether KOTH is an outpost: holders get the Farm Boost
        farmBoost = new FarmBoost(this); // 1.60.4: the Nether KOTH's farming prize
        getServer().getPluginManager().registerEvents(farmBoost, this);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!Bukkit.getPluginManager().isPluginEnabled("DiscordSRV")) return;
            try {
                DiscordRealms.hook(this);
                getLogger().info("Discord: game chat goes to the hub, kitpvp, practice and hcf channels by realm.");
            } catch (Throwable ex) {
                getLogger().warning("Discord realm channels not hooked: " + ex);
            }
        }, 60L);
        listen(dimSites);
        getServer().getPluginManager().registerEvents(classes, this);
        plus = new HcfPlus(this);
        plus.load();
        try {
            staffPlus = new StaffPlus(this); // staff mode, punish menu, chat guard, sidebar, /settings, tab placeholders, /launchcheck
        } catch (Throwable ex) {
            getLogger().warning("Staff tools didn't start: " + ex);
        }
        getServer().getPluginManager().registerEvents(plus, this);
        eventsMax = new EventsMax(this);
        listen(eventsMax);
        quests = new TeamQuests(this);
        getServer().getPluginManager().registerEvents(quests, this);
        newPlayers = new NewPlayers(this);
        getServer().getPluginManager().registerEvents(newPlayers, this);
        listen(new Signs(this));
        kitpvp = new KitPvp(this);
        hub = new Hub(this);
        ranks = new Ranks(this);
        getServer().getPluginManager().registerEvents(kitpvp, this);
        getServer().getPluginManager().registerEvents(hub, this);
        getServer().getPluginManager().registerEvents(ranks, this);
        getServer().getPluginManager().registerEvents(new StaffKeep(this), this); // 1.60.6: staff keep fly/game mode across worlds and joins
        if (getCommand("kitpvp") != null) getCommand("kitpvp").setExecutor(kitpvp);
        if (getCommand("rank") != null) getCommand("rank").setExecutor(ranks);
        Bukkit.getScheduler().runTaskTimer(this, ranks::tick, 1200L, 1200L);
        builds = new WorldBuilds(this);
        netherWarts = new NetherWarts(this);
        netherOutposts = new NetherOutposts(this);
        islands = new EventIslands(this);
        guide51 = new Guide51(this);
        listen(guide51);
        hcfLayouts = new HcfLayouts(this);
        listen(hcfLayouts);
        storePerks = new StorePerks(this);
        listen(storePerks);
        // Keep the 3x3 chunks round each realm's spawn loaded, so /hub, /kitpvp and /hcf land without a load hitch.
        Bukkit.getScheduler().runTaskLater(this, () -> {
            for (java.util.function.Supplier<Location> s : List.<java.util.function.Supplier<Location>>of(() -> hub.spawn(), () -> kitpvp.spawn(), this::hcfSpawn)) {
                try {
                    Location l = s.get();
                    if (l == null || l.getWorld() == null) continue;
                    int cx = l.getBlockX() >> 4, cz = l.getBlockZ() >> 4;
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dz = -1; dz <= 1; dz++) {
                            int x = cx + dx, z = cz + dz;
                            World w = l.getWorld();
                            w.getChunkAtAsync(x, z).thenAccept(c -> w.addPluginChunkTicket(x, z, this));
                        }
                } catch (Throwable t) {
                    getLogger().warning("Spawn preload: " + t);
                }
            }
        }, 100L);
        Bukkit.getScheduler().runTask(this, () -> {
            try {
                kitpvp.load();
            } catch (Throwable ex) {
                getLogger().severe("KitPvP failed to load: " + ex);
            }
            try {
                hub.load();
            } catch (Throwable ex) {
                getLogger().severe("Hub failed to load: " + ex);
            }
        });
        Bukkit.getScheduler().runTaskLater(this, () -> { if (!getConfig().getBoolean("natural-mob-spawning", false)) getLogger().info("MOBS cleared: " + clearWildMobs()); }, 200L);
        landGuard = new LandGuard(this);
        if (getServer().getPluginManager().getPlugin("Apollo-Bukkit") != null) {
            try {
                Class.forName("com.lunarclient.apollo.Apollo");
                lunar = new LunarHook(this);
                getLogger().info("Lunar Client Apollo found: waypoints, team view and cooldowns are on.");
            } catch (Throwable t) {
                getLogger().warning("Apollo is installed but its API could not be reached: " + t);
            }
        }
        evadeHook = EvadeClientHook.load(this);
        if (evadeHook != null) getLogger().info("Evade Server API found: Evade Client players get waypoints, team markers and cooldowns.");
        listen(landGuard);
        Bukkit.getScheduler().runTaskTimer(this, this::tickSecond, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::save, 6000L, 6000L);
        enabledOk = true;
        Bukkit.getScheduler().runTaskLater(this, () -> { if (eventsPlus != null) eventsPlus.restoreCoreAfterRestart(); }, 100L);
        Bukkit.getScheduler().runTask(this, this::setupWorld);
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                Placeholders.hook(this);
            } catch (Throwable ex) {
                getLogger().warning("PlaceholderAPI hook failed: " + ex);
            }
        }
        getLogger().info("EvadeHCF ready: " + teams.size() + " teams, map world '" + worldName + "'.");
    }

    @Override
    public void onDisable() {
        try {
            if (guide51 != null) guide51.events.shutdownTotem();
        } catch (Throwable ignored) {
        }
        if (staffPlus != null) staffPlus.shutdown();
        if (plus != null) plus.shutdown();
        if (moreEvents != null) moreEvents.shutdown();
        if (eventsMax != null) eventsMax.flush();
        if (tournament != null) tournament.shutdown();
        if (oreWatch != null) oreWatch.save();
        if (raidLog != null) raidLog.save(false);
        if (districts != null) districts.shutdown();
        try {
            if (builds != null) builds.savePlaced();
        } catch (Throwable ignored) {
        }
        try {
            if (kitpvp != null && kitpvp.extras != null) kitpvp.extras.sweepGold();
        } catch (Throwable ignored) {
        }
        save();
        SafeStore.flush(this, true);
        if (getConfig().getBoolean("legacy-combat", true)) for (Player p : Bukkit.getOnlinePlayers()) {
            var a = p.getAttribute(org.bukkit.attribute.Attribute.ATTACK_SPEED);
            if (a != null) a.setBaseValue(LegacyCombat.MODERN);
        }
    }

    void loadSettings() {
        reloadConfig();
        ChatGuard.defaults(getConfig()); // reloadConfig() forgets defaults set in code
        FileConfiguration c = getConfig();
        worldName = c.getString("world", "world");
        spawnRadius = c.getInt("spawn-radius", 50);
        warzoneRadius = c.getInt("warzone-radius", 250);
        borderRadius = c.getInt("border-radius", 1000);
        roster = c.getInt("team.roster", 5);
        online = c.getInt("team.online", 5);
        if (community != null) community.applyTeamSize();
        dtrCap = c.getDouble("dtr.max", 5.5);
        dtrBase = c.getDouble("dtr.solo", 1.01);
        graceHours = c.getInt("dtr.new-team-grace-hours", 12);
        dtrPer = c.getDouble("dtr.per-extra-member", 0.9);
        dtrPerMember = c.getDouble("dtr.per-member", 0); // John 16 Dec: solo = dtr.solo, 2+ members = per-member x members
        dtrLoss = c.getDouble("dtr.death-loss", 1.0);
        dtrRegen = c.getDouble("dtr.regen-amount", 0.1);
        regenFreezeMs = c.getLong("dtr.freeze-minutes", 30) * 60_000L;
        regenEveryMs = c.getLong("dtr.regen-every-seconds", 60) * 1000L;
        minSide = c.getInt("claims.min-side", 5);
        maxSide = c.getInt("claims.max-side", 32);
        maxClaims = c.getInt("claims.max-claims", 1);
        buffer = c.getInt("claims.buffer", 16);
        claimMax = c.getInt("claims.max-blocks", maxSide * maxSide);
        gappleSec = c.getInt("golden-apple-cooldown-seconds", 60);
        godAppleSec = c.getInt("enchanted-golden-apple-cooldown-seconds", 3600);
        banned.clear();
        for (String s : c.getStringList("disabled-items")) {
            Material m = Material.matchMaterial(s);
            if (m != null) banned.add(m);
        }
        // always off, whatever the live config says: newer items that break the 1.8-style map kit
        for (String s : List.of("heavy_core", "breeze_rod", "netherite_pickaxe", "netherite_shovel", "netherite_hoe", "netherite_upgrade_smithing_template",
                "chorus_fruit", "wooden_spear", "stone_spear", "copper_spear", "iron_spear", "golden_spear", "diamond_spear", "netherite_spear")) {
            Material m = Material.matchMaterial(s);
            if (m != null) banned.add(m);
        }
        deathbanMin = c.getInt("deathban-minutes", 30);
        combatSec = c.getInt("combat-tag-seconds", 30);
        pearlSec = c.getInt("pearl-cooldown-seconds", 16);
        pvpTimerMin = c.getInt("pvp-timer-minutes", 30);
        homeWarmup = c.getInt("home-warmup-seconds", 10);
        stuckWarmup = c.getInt("stuck-warmup-seconds", 30);
        tntMode = c.getString("tnt", "raidable-only");
        blockedTagged = c.getStringList("blocked-while-tagged");
        blockedInWorld = c.getStringList("blocked-in-hcf-world");
        enchantCaps.clear();
        ConfigurationSection ec = c.getConfigurationSection("enchant-limits");
        if (ec != null) for (String k : ec.getKeys(false)) {
            Enchantment e = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(k.toLowerCase(Locale.ROOT)));
            if (e != null) enchantCaps.put(e, ec.getInt(k));
        }
    }

    int graceHours;

    /** Who disbanded a team and when: a new team with them in it gets no new-team grace for a day. */
    final Map<UUID, Long> recentDisband = new HashMap<>();

    void noGraceIfRecent(Team t, UUID u) {
        Long when = recentDisband.get(u);
        Object[] left = leftTeam.get(u);
        if (left != null && left[1] instanceof Long l && (when == null || l > when)) when = l;
        if (when != null && System.currentTimeMillis() - when < 86_400_000L) t.created = 0;
    }

    boolean inGrace(Team t) {
        return graceHours > 0 && System.currentTimeMillis() - t.created < graceHours * 3_600_000L;
    }

    double maxDtr(Team t) {
        int n = t.members.size();
        if (dtrPerMember > 0) return Math.min(dtrCap, n <= 1 ? dtrBase : dtrPerMember * n);
        return Math.min(dtrCap, dtrBase + dtrPer * Math.max(0, n - 1));
    }

    World world() {
        return Bukkit.getWorld(worldName);
    }

    /** HCF rules apply here: the HCF overworld, plus its Nether and End when allow-dimensions is on (John's OG grind design). */
    /** "5 min (10 min for a 2nd death within 30 min)" from config, for help text. */
    String banRule() {
        return deathbanMin + " min (" + getConfig().getInt("repeat-deathban-minutes", 10) + " min for a second death within " + getConfig().getInt("repeat-death-window-minutes", 30) + " min)";
    }

    boolean inMap(Location l) {
        if (l == null || l.getWorld() == null) return false;
        String n = l.getWorld().getName();
        return n.equals(worldName) || dims() && (n.equals(worldName + "_nether") || n.equals(worldName + "_the_end"));
    }

    boolean dims() {
        return getConfig().getBoolean("allow-dimensions", true);
    }

    /** The HCF overworld only: spawn, claims, roads and warzone are overworld coordinates. */
    boolean overworld(Location l) {
        return l != null && l.getWorld() != null && l.getWorld().getName().equals(worldName);
    }

    boolean inDimension(Location l) {
        return inMap(l) && !overworld(l);
    }

    private void setupWorld() {
        World w = world();
        if (w == null) {
            getLogger().warning("HCF world '" + worldName + "' is not loaded.");
            return;
        }
        WorldBorder b = w.getWorldBorder();
        b.setCenter(0.5, 0.5);
        b.setSize(borderRadius * 2.0);
        w.setGameRule(GameRule.KEEP_INVENTORY, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, false);
        w.setDifficulty(Difficulty.HARD);
        w.setPVP(true);
        w.setSpawnLocation(hcfSpawn());
        // the Nether is 1k x 1k (radius nether-border-radius, 500); the End keeps the overworld border
        World n = Bukkit.getWorld(worldName + "_nether"), en = Bukkit.getWorld(worldName + "_the_end");
        if (n != null) {
            n.getWorldBorder().setCenter(0.5, 0.5);
            n.getWorldBorder().setSize(getConfig().getInt("nether-border-radius") * 2.0);
            n.setPVP(true);
            n.setGameRule(GameRule.KEEP_INVENTORY, false);
        }
        if (en != null) {
            en.getWorldBorder().setCenter(0.5, 0.5);
            en.getWorldBorder().setSize(getConfig().getInt("end-border-radius", 400) * 2.0); // no hidden bases 60M out
            en.setPVP(true);
            en.setGameRule(GameRule.KEEP_INVENTORY, false);
        }
    }

    int spawnY = Integer.MIN_VALUE;
    double spawnX = 0.5, spawnZ = 6.5, spawnFeet = Double.NaN;

    Location hcfSpawn() {
        World w = world();
        if (!Double.isNaN(spawnFeet)) return new Location(w, spawnX, spawnFeet, spawnZ, 180f, 0f);
        int y = spawnY != Integer.MIN_VALUE ? spawnY + 1 : w.getHighestBlockYAt(0, 0, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
        return new Location(w, 0.5, y, 6.5, 180f, 0f);
    }

    /** Pastes the medieval spawn at 0,0 (only the columns it uses), fills under it, and finds the standing spot in the middle. */
    boolean pasteSpawn(CommandSender by) {
        World w = world();
        if (Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit") == null && Bukkit.getPluginManager().getPlugin("WorldEdit") == null) return false;
        int y = getConfig().getInt("spawn-paste-y", 85);
        String file = getConfig().getString("spawn-schematic", "spawn.schematic");
        boolean[][][] foot = new boolean[1][][];
        int[] box = SpawnPaste.paste(this, w, file, 0, y, 0, foot);
        if (box == null) return false;
        boolean[][] cols = foot[0];
        // a stone foundation under the build so it never floats over water or caves
        for (int x = box[0]; x <= box[3]; x++)
            for (int z = box[2]; z <= box[5]; z++) {
                if (!cols[x - box[0]][z - box[2]]) continue;
                for (int yy = box[1] - 1; yy >= box[1] - 24; yy--) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (b.getType().isSolid() && !b.isLiquid()) break;
                    b.setType(Material.STONE, false);
                }
            }
        spawnY = y;
        // a safe standing spot closest to the middle
        spawnFeet = Double.NaN;
        outer:
        for (int r = 0; r <= 12; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int fy = standY(w, dx, dz, y);
                    if (fy == Integer.MIN_VALUE) continue;
                    spawnX = dx + 0.5;
                    spawnZ = dz + 0.5;
                    spawnFeet = fy;
                    break outer;
                }
        w.setSpawnLocation(hcfSpawn());
        save();
        Bukkit.getScheduler().runTaskLater(this, guide::spawnNpcs, 100L); // after FAWE finishes writing the chunks
        String where = (int) Math.floor(spawnX) + ", " + (int) (Double.isNaN(spawnFeet) ? y : spawnFeet) + ", " + (int) Math.floor(spawnZ);
        if (by != null) msg(by, "Medieval spawn pasted at 0," + y + ",0. Players spawn at " + where + ".");
        getLogger().info("HCF spawn pasted at 0," + y + ",0, spawn point " + where + ".");
        return true;
    }

    /** The feet height of a safe spot at x,z near y (solid ground, two blocks of air), or MIN_VALUE. */
    int standY(World w, int x, int z, int y) {
        for (int yy = y + 6; yy >= y - 8; yy--) {
            Block g = w.getBlockAt(x, yy, z);
            if (!g.getType().isSolid() || g.isLiquid() || Tag.LEAVES.isTagged(g.getType())) continue;
            if (w.getBlockAt(x, yy + 1, z).getType().isAir() && w.getBlockAt(x, yy + 2, z).getType().isAir()) return yy + 1;
            return Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }
    // ================================================================ spawn build

    /** A round red and black plaza at 0,0 with roads out to the edge of the safe zone and a few holograms. */
    void buildSpawn(CommandSender by) {
        World w = world();
        int y = w.getHighestBlockYAt(0, 0, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        y = Math.max(y, w.getSeaLevel());
        int R = 26;
        for (int x = -R - 2; x <= R + 2; x++)
            for (int z = -R - 2; z <= R + 2; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > R + 1.5) continue;
                for (int dy = 1; dy <= 24; dy++) w.getBlockAt(x, y + dy, z).setType(Material.AIR, false);
                for (int dy = 1; dy <= 8; dy++) {
                    Block b = w.getBlockAt(x, y - dy, z);
                    if (!b.getType().isSolid()) b.setType(dy == 1 ? Material.STONE_BRICKS : Material.STONE, false);
                }
                Material m;
                if (d > R) m = Material.BLACKSTONE;
                else if (d > R - 1) m = Material.RED_NETHER_BRICKS;
                else if (d < 3) m = Material.CHISELED_POLISHED_BLACKSTONE;
                else if (d < 4) m = Material.RED_CONCRETE;
                else if (Math.abs(x) <= 1 || Math.abs(z) <= 1) m = Material.QUARTZ_BRICKS;
                else if ((int) d % 6 == 0) m = Material.RED_NETHER_BRICKS;
                else m = ((x + z) & 1) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_BLACKSTONE;
                w.getBlockAt(x, y, z).setType(m, false);
            }
        // roads to the edge of the safe zone
        for (int i = R; i <= spawnRadius; i++)
            for (int s = -2; s <= 2; s++)
                for (int[] dir : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = dir[0] * i + dir[1] * s, z = dir[1] * i + dir[0] * s;
                    int gy = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    for (int dy = 1; dy <= 4; dy++) w.getBlockAt(x, gy + dy, z).setType(Material.AIR, false);
                    w.getBlockAt(x, gy, z).setType(Math.abs(s) == 2 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.QUARTZ_BRICKS, false);
                    if (Math.abs(s) == 2 && i % 8 == 0) {
                        w.getBlockAt(x, gy + 1, z).setType(Material.POLISHED_BLACKSTONE_WALL);
                        w.getBlockAt(x, gy + 2, z).setType(Material.LANTERN);
                    }
                }
        // centre pillar with a red beam of glass
        for (int dy = 1; dy <= 3; dy++) w.getBlockAt(0, y + dy, 0).setType(Material.CHISELED_POLISHED_BLACKSTONE, false);
        w.getBlockAt(0, y + 4, 0).setType(Material.RED_STAINED_GLASS, false);
        for (int[] o : new int[][]{{2, 2}, {2, -2}, {-2, 2}, {-2, -2}}) {
            w.getBlockAt(o[0], y + 1, o[1]).setType(Material.POLISHED_BLACKSTONE_WALL);
            w.getBlockAt(o[0], y + 2, o[1]).setType(Material.SOUL_LANTERN);
        }
        // lantern posts around the rim
        for (int a = 0; a < 16; a++) {
            double ang = a * Math.PI / 8;
            int x = (int) Math.round(Math.cos(ang) * (R - 3)), z = (int) Math.round(Math.sin(ang) * (R - 3));
            if (Math.abs(x) <= 2 || Math.abs(z) <= 2) continue;
            w.getBlockAt(x, y + 1, z).setType(Material.POLISHED_BLACKSTONE_WALL);
            w.getBlockAt(x, y + 2, z).setType(Material.POLISHED_BLACKSTONE_WALL);
            w.getBlockAt(x, y + 3, z).setType(Material.LANTERN);
        }
        spawnY = y;
        // holograms
        NamespacedKey key = new NamespacedKey(this, "spawn_holo");
        for (Entity e : w.getNearbyEntities(new Location(w, 0, y, 0), 40, 30, 40))
            if (e.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) e.remove();
        String[][] lines = {
                {"0", "7.2", "0", "&4&lᴇᴠᴀᴅᴇ ɴᴇᴛᴡᴏʀᴋ"},
                {"0", "6.5", "0", "&7Hardcore Factions &8• &7Teams of " + online + " &8• &7Roster " + roster},
                {"0", "5.9", "0", "&f/f help &8• &f/f create &8• &f/pvp &8• &f/koth"},
        };
        for (String[] l : lines) holo(w, key, Double.parseDouble(l[0]) + 0.5, y + Double.parseDouble(l[1]), Double.parseDouble(l[2]) + 0.5, l[3], 1.6f);
        holo(w, key, 0.5, y + 3.2, -R + 4.5, "&c&lɴᴏʀᴛʜ ʀᴏᴀᴅ\n&7The warzone ends at " + warzoneRadius + ".", 1.2f);
        holo(w, key, 0.5, y + 3.2, R - 3.5, "&c&lꜱᴏᴜᴛʜ ʀᴏᴀᴅ\n&7The warzone ends at " + warzoneRadius + ".", 1.2f);
        holo(w, key, R - 3.5, y + 3.2, 0.5, "&c&lᴇᴀꜱᴛ ʀᴏᴀᴅ\n&7The warzone ends at " + warzoneRadius + ".", 1.2f);
        holo(w, key, -R + 4.5, y + 3.2, 0.5, "&c&lᴡᴇꜱᴛ ʀᴏᴀᴅ\n&7The warzone ends at " + warzoneRadius + ".", 1.2f);
        w.setSpawnLocation(hcfSpawn());
        save();
        if (by != null) msg(by, "Spawn built at 0, " + y + ", 0.");
        getLogger().info("HCF spawn built at 0," + y + ",0.");
    }

    private void holo(World w, NamespacedKey key, double x, double y, double z, String text, float scale) {
        w.spawn(new Location(w, x, y, z), TextDisplay.class, d -> {
            d.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            d.text(c(text));
            d.setBillboard(Display.Billboard.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
            d.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf(),
                    new org.joml.Vector3f(scale, scale, scale), new org.joml.Quaternionf()));
            d.setPersistent(true);
        });
    }

    Location hubSpawn() {
        return hcfSpawn();
    }

    /** Bans and the team online cap are enforced at login: the HCF map is the whole server. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onLogin(PlayerLoginEvent e) {
        Player p = e.getPlayer();
        if (staff(p)) return;
        long ban = banLeft(p.getUniqueId());
        if (ban > 0 && kitpvp != null && kitpvp.ready()) return;
        if (ban > 0) {
            e.disallow(PlayerLoginEvent.Result.KICK_BANNED, c("&4&lDEATHBANNED\n\n&7You can rejoin in &f" + time(ban / 1000) + "&7."));
            return;
        }
        Team t = team(p);
        if (t != null && onlineCount(t) >= online)
            e.disallow(PlayerLoginEvent.Result.KICK_FULL, c("&cYour team already has &f" + online + " &cplayers online.\n&7Roster " + roster + ", " + online + " online at once."));
    }

    /** /spawn takes you to the HCF spawn (instantly from spawn, with a warmup elsewhere, never while tagged). */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSpawnCommand(PlayerCommandPreprocessEvent e) {
        String l = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (!l.equals("spawn") && !l.equals("essentials:spawn") && !l.equals("hub") && !l.equals("lobby")) return;
        Player p = e.getPlayer();
        if (KitPvp.realm(p.getWorld())) return; // KitPvP and the hub handle these themselves (kit save, combat rules)
        e.setCancelled(true);
        if (tagged(p) && !staff(p)) {
            bad(p, "You can't go to spawn while combat tagged.");
            return;
        }
        boolean instant = !inMap(p.getLocation()) || inSafezone(p.getLocation()) || staff(p);
        if ((l.equals("hub") || l.equals("lobby")) && hub != null && hub.ready()) {
            if (kitpvp != null) kitpvp.pass(p);
            warmup(p, instant ? 0 : getConfig().getInt("spawn-warmup-seconds", 15), hub.spawn(), "the hub");
            return;
        }
        if (!instant && sotw()) { // SOTW: /spawn is instant from anywhere, once every 5 minutes
            long next = sotwSpawnAt.getOrDefault(p.getUniqueId(), 0L);
            if (next <= System.currentTimeMillis()) {
                sotwSpawnAt.put(p.getUniqueId(), System.currentTimeMillis() + 5 * 60_000L);
                warmup(p, 0, hcfSpawn(), "spawn");
                return;
            }
            msg(p, "SOTW instant /spawn is back in &f" + time((next - System.currentTimeMillis()) / 1000) + "&7. Walking warmup instead.");
        }
        warmup(p, instant ? 0 : getConfig().getInt("spawn-warmup-seconds", 15), hcfSpawn(), "spawn");
    }

    private final Map<UUID, Long> sotwSpawnAt = new HashMap<>();

    // ================================================================ zones

    enum Zone {SAFEZONE, WARZONE, WILDERNESS, CLAIM}

    LandGuard landGuard;
    LunarHook lunar;
    final WorldShaper shaper = new WorldShaper(this);
    WildCover wildCover;
    SpawnDecor spawnDecor;
    WorldBuilds builds;
    EventIslands islands;
    final EventSites eventSites = new EventSites(this);

    /** Show a cooldown on Lunar Client players' HUD (does nothing without Apollo). */
    void lunarCooldown(Player p, String name, long millis, String item) {
        if (lunar != null) lunar.cooldown(p, name, millis, item);
        if (evadeHook != null) evadeHook.cooldown(p, name, millis, item);
    }

    boolean eotw;

    boolean inSafezone(Location l) {
        if (kitpvp != null && kitpvp.safe(l)) return true;
        if (!eotw && netherNear(l, getConfig().getInt("nether-zones.safezone-radius"))) return true; // X24
        if (!eotw && dimSites != null && dimSites.endSpawn(l)) return true; // 1.60.0: the End map's arrival platform
        return !eotw && overworld(l) && Math.abs(l.getBlockX()) <= spawnRadius && Math.abs(l.getBlockZ()) <= spawnRadius;
    }

    /** X24: the Nether gets a small arrival safezone and a no-build warzone around 0,0, like the overworld spawn. */
    boolean netherNear(Location l, int r) {
        return l != null && l.getWorld() != null && dims() && l.getWorld().getName().equals(worldName + "_nether")
                && Math.abs(l.getBlockX()) <= r && Math.abs(l.getBlockZ()) <= r;
    }

    SpawnPortals spawnPortals;
    NetherExits netherExits;
    NetherMap netherMap;
    NetherWarts netherWarts;
    NetherOutposts netherOutposts;

    /** The Nether map's four roads (|x| or |z| within nether-zones.road-half-width, 11) are warzone to the border. */
    boolean netherRoad(Location l) {
        int h = getConfig().getInt("nether-zones.road-half-width", 11);
        return h >= 0 && l != null && l.getWorld() != null && dims() && l.getWorld().getName().equals(worldName + "_nether")
                && (Math.abs(l.getBlockX()) <= h || Math.abs(l.getBlockZ()) <= h);
    }

    /** John: "nobody can claim or mine anything in the Nether". With nether-zones.all-warzone (default on) the whole
     *  Nether outside its spawn is a no-build warzone; only ripe nether wart can be broken (NetherWarts replants it). */
    boolean netherAll(Location l) {
        return l != null && l.getWorld() != null && dims() && l.getWorld().getName().equals(worldName + "_nether")
                && getConfig().getBoolean("nether-zones.all-warzone", true);
    }

    boolean inWarzone(Location l) {
        if (inSafezone(l)) return false;
        if (netherNear(l, getConfig().getInt("nether-zones.warzone-radius", 100))) return true;
        if (netherRoad(l)) return true;
        if (netherAll(l)) return true;
        if (dimSites != null && dimSites.endMapWorld(l)) return true; // 1.60.0: the End map is all no-build warzone
        if (!overworld(l)) return false;
        int x = l.getBlockX(), z = l.getBlockZ();
        // the four main roads are warzone the whole way to the border, 2 chunks wide
        return Math.abs(x) <= warzoneRadius && Math.abs(z) <= warzoneRadius || shaper.onRoad(x, z);
    }

    Team claimAt(Location l) {
        if (!overworld(l)) return null;
        return claimAt(l.getBlockX(), l.getBlockZ());
    }

    Team claimAt(int x, int z) {
        for (Team t : teams.values()) for (Team.Claim c : t.claims) if (c.contains(x, z)) return t;
        return null;
    }

    Zone zone(Location l) {
        if (inSafezone(l)) return Zone.SAFEZONE;
        if (inWarzone(l)) return Zone.WARZONE;
        return claimAt(l) != null ? Zone.CLAIM : Zone.WILDERNESS;
    }

    String zoneName(Location l) {
        return switch (zone(l)) {
            case SAFEZONE -> dimSites != null && dimSites.endSpawn(l) ? "&aEnd Spawn" : "&aSpawn";
            case WARZONE -> dimSites != null && dimSites.endMapWorld(l) ? "&5The End" : "&cWarzone";
            case WILDERNESS -> "&7Wilderness";
            case CLAIM -> {
                Team t = claimAt(l);
                yield (t.raidable() ? "&4" : "&e") + t.name;
            }
        };
    }

    Team team(UUID u) {
        String id = playerTeam.get(u);
        return id == null ? null : teams.get(id);
    }

    Team team(Player p) {
        return team(p.getUniqueId());
    }

    /** Can this player count on a KOTH, Conquest zone or the Citadel? Staff can, unless in creative, spectator or vanished. */
    boolean canCap(Player p) {
        if (p.isDead()) return false;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            p.sendActionBar(c("&cYou're in " + p.getGameMode().name().toLowerCase(Locale.ROOT) + " mode, which can't cap. &f/gamemode survival"));
            return false;
        }
        for (var m : p.getMetadata("vanished")) if (m.asBoolean()) return false;
        if (hasPvpTimer(p)) {
            p.sendActionBar(c("&cYour PvP timer stops you capping. &f/pvp enable &cto turn it off."));
            return false;
        }
        return true;
    }

    static boolean staff(CommandSender s) {
        return s.hasPermission("evadehcf.admin");
    }

    /** Can this player change blocks at this spot of the HCF map? */
    boolean canBuild(Player p, Location l) {
        if (!inMap(l) || staff(p) && p.getGameMode() == GameMode.CREATIVE) return true;
        Zone z = zone(l);
        if (z == Zone.SAFEZONE || z == Zone.WARZONE) return staff(p);
        if (z == Zone.CLAIM) {
            Team owner = claimAt(l);
            return owner == team(p) || owner.raidable();
        }
        return true;
    }

    // ================================================================ messages

    static Component c(String s) {
        return LEGACY.deserialize(s);
    }

    /** Text without colour codes. */
    static String strip(String s) {
        return s == null ? "" : s.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    /** The chat prefix for where the player is: HCF, KitPvP or the hub. */
    static String realmTag(CommandSender s) {
        if (s instanceof Player p) {
            String w = p.getWorld().getName();
            if (w.equals("kitpvp")) return "ᴋɪᴛᴘᴠᴘ ";
            if (w.equals(Hub.WORLD)) return "ᴇᴠᴀᴅᴇ ";
        }
        return "ʜᴄꜰ ";
    }

    static void msg(CommandSender s, String text) {
        s.sendMessage(Component.text(realmTag(s), DARK, TextDecoration.BOLD).append(c("&8» &7" + text)));
    }

    /** John: "I can see events in KitPvP in HCF and vice versa". HCF news reaches only players in the HCF worlds
     *  (overworld, Nether, End) and the console; KitPvP news uses KpExtras.realmCast / kpCast; the Hub gets neither. */
    static void hcfCast(net.kyori.adventure.text.Component c) {
        EvadeHCF h = JavaPlugin.getPlugin(EvadeHCF.class);
        for (Player o : Bukkit.getOnlinePlayers()) if (h.hcfRealm(o.getWorld())) o.sendMessage(c);
        Bukkit.getConsoleSender().sendMessage(c);
    }

    /** KitPvP news: players in the KitPvP world only, and the console. */
    static void kpCast(net.kyori.adventure.text.Component c) {
        for (Player o : Bukkit.getOnlinePlayers()) if (o.getWorld().getName().equals(KitPvp.WORLD)) o.sendMessage(c);
        Bukkit.getConsoleSender().sendMessage(c);
    }

    boolean hcfRealm(World w) {
        if (w == null) return false;
        String n = w.getName();
        return n.equals(worldName) || n.equals(worldName + "_nether") || n.equals(worldName + "_the_end");
    }

    static void bad(CommandSender s, String text) {
        s.sendMessage(Component.text(realmTag(s), DARK, TextDecoration.BOLD).append(c("&8» &c" + text)));
        if (s instanceof Player p) p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1f);
    }

    void teamMsg(Team t, String text) {
        for (UUID u : t.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(c("&2[" + t.name + "] &a" + text));
        }
    }

    static String time(long sec) {
        if (sec < 0) sec = 0;
        long h = sec / 3600, m = sec % 3600 / 60, s = sec % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }

    static String dtr(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    // ================================================================ timers

    /** When the last automatic event started (KOTH, Core, Stairway, Treasure Hunt, Meteor). */
    long lastAutoEvent;

    /** Automatic events need 4 players online, at least 15 minutes between them, and nothing else big running. */
    boolean autoEventOk() {
        return Bukkit.getOnlinePlayers().size() >= getConfig().getInt("events.min-online", 4)
                && System.currentTimeMillis() - lastAutoEvent >= getConfig().getInt("events.gap-minutes", 15) * 60_000L
                && !sotw() && !eotw && !koth.running() && !conquest.running() && !community.citadelRunning()
                && (seasons == null || seasons.minsToRestart() > getConfig().getInt("restart-guard.no-events-minutes", 45));
    }

    /** Why an automatic event can't start right now, in words for a skip message ("" = it can). */
    String autoEventWhyNot() {
        int need = getConfig().getInt("events.min-online", 4);
        if (Bukkit.getOnlinePlayers().size() < need) return "it needs " + need + " players online";
        if (koth.running()) return "KOTH is still running";
        if (conquest.running()) return "Conquest is running";
        if (community.citadelRunning()) return "the Citadel siege is running";
        if (sotw()) return "SOTW is on";
        if (eotw) return "EOTW is on";
        if (seasons != null && seasons.minsToRestart() <= getConfig().getInt("restart-guard.no-events-minutes", 45)) return "a restart is coming up";
        long left = getConfig().getInt("events.gap-minutes", 15) * 60_000L - (System.currentTimeMillis() - lastAutoEvent);
        if (left > 0) return "another event just ended (gap " + getConfig().getInt("events.gap-minutes", 15) + " min)";
        return "";
    }

    void autoEventStarted() {
        lastAutoEvent = System.currentTimeMillis();
    }

    boolean sotw() {
        return System.currentTimeMillis() < sotwEnd;
    }

    /** Players who turned their own SOTW protection off with /sotw enable (cleared when a new SOTW starts). */
    final Set<UUID> sotwOptOut = new HashSet<>();

    /** Is this player still protected by SOTW? */
    boolean sotwSafe(Player p) {
        return sotw() && !sotwOptOut.contains(p.getUniqueId());
    }

    Seasons seasons;
    FightLog fightLog;
    OreWatch oreWatch;
    HallOfSeasons hall;
    MapRecap recap;
    Comeback comeback;
    ChatCards chatCards;
    MoreEvents moreEvents;
    Guide51 guide51; // 1.61.0: items from John's 51-page HCF guide
    HcfLayouts hcfLayouts; // 1.62.0: /kit layout for the HCF kits
    StorePerks storePerks; // 1.62.0: EvadeNetwork.com store cosmetics in game
    Referrals referrals;
    EvadeClientHook evadeHook;
    BugBounty bugs;
    Votes votes;
    Friends friends;
    RaidLog raidLog;
    HcfAlerts alerts;
    StaffTools staffTools;
    StaffPlus staffPlus;
    GuideUpgrades guideUpgrades;
    ChatGuard chatGuard;
    Warps warps;
    KeyGrants keyGrants;
    FirstSteps firstSteps;
    LookingForFaction lff;
    Collector collector;

    /** For the first 3 hours after SOTW a death costs half the usual DTR, so new teams don't go raidable on day one. */
    private final Map<UUID, Long> lastDeathAt = new HashMap<>();

    /**
     * John's rule: a normal deathban is deathban-minutes (5). Dying again within repeat-death-window-minutes (30) of the
     * previous death gives repeat-deathban-minutes (10), and that is the cap.
     */
    long banMinutes(UUID u) {
        long now = System.currentTimeMillis();
        Long prev = lastDeathAt.put(u, now);
        int window = getConfig().getInt("repeat-death-window-minutes", 30);
        if (prev != null && now - prev <= window * 60_000L) return Math.max(deathbanMin, getConfig().getInt("repeat-deathban-minutes", 10));
        return deathbanMin;
    }

    double dtrLossNow() {
        long since = System.currentTimeMillis() - sotwEnd;
        return sotwEnd > 0 && since >= 0 && since < 3 * 3600_000L ? dtrLoss / 2 : dtrLoss;
    }

    /** Posts a line in Discord through DiscordSRV's broadcast command, if DiscordSRV is running. */
    static void discord(String text) {
        if (!Bukkit.getPluginManager().isPluginEnabled("DiscordSRV")) return;
        String clean = text.replaceAll("[&§][0-9a-fk-or]", "").replace('\n', ' ');
        try {
            if (DiscordRealms.on != null && DiscordRealms.send("hcf", clean)) return; // HCF alerts go to the HCF channel
        } catch (Throwable ignored) {
        }
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "discordsrv broadcast " + clean);
        } catch (Throwable ignored) {
        }
    }

    /** Minutes already taken off each current deathban by KitPvP kills. */
    private final Map<UUID, Integer> banCut = new HashMap<>();

    /**
     * A deathbanned player who kills someone in KitPvP takes a minute off the ban, up to half of it.
     * Teammates and the same connection don't count.
     */
    void deathbanKill(Player k, Player v) {
        UUID u = k.getUniqueId();
        long left = banLeft(u);
        if (left <= 0 || deathbanMin <= 0 || eotw) return;
        if (team(k) != null && team(k) == team(v)) return;
        if (k.getAddress() != null && v.getAddress() != null && k.getAddress().getAddress().equals(v.getAddress().getAddress())) return;
        int cut = banCut.getOrDefault(u, 0);
        if (cut >= deathbanMin / 2.0 - 0.01) return;
        banCut.put(u, cut + 1);
        deathban.put(u, deathban.get(u) - 60_000L);
        long now = banLeft(u);
        if (now <= 0) {
            deathban.remove(u);
            msg(k, "&aThat kill cleared your deathban! &f/hcf join");
        } else msg(k, "Kill bonus: &a-1 min &7deathban. &f" + time(now / 1000) + " &7left.");
    }

    /** Half or more of a team's online members combat tagged. */
    boolean halfTagged(Team t) {
        int on = 0, tg = 0;
        for (Player o : Bukkit.getOnlinePlayers())
            if (team(o) == t) {
                on++;
                if (tagged(o)) tg++;
            }
        return on > 1 && tg * 2 >= on;
    }

    boolean tagged(Player p) {
        Long t = combat.get(p.getUniqueId());
        return t != null && t > System.currentTimeMillis();
    }

    void tag(Player p) {
        if (staff(p) && p.getGameMode() == GameMode.CREATIVE) return;
        boolean was = tagged(p);
        combat.put(p.getUniqueId(), System.currentTimeMillis() + combatSec * 1000L);
        if (!was) msg(p, "You are now &ccombat tagged &7for " + combatSec + "s. Don't log out!");
        cancelWarmup(p, "you got into combat");
        if (extras != null) extras.cancelLogout(p, "you got into a fight");
    }

    boolean hasPvpTimer(Player p) {
        return pvpTimer.getOrDefault(p.getUniqueId(), 0) > 0;
    }

    long banLeft(UUID u) {
        Long until = deathban.get(u);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    private void tickSecond() {
        long now = System.currentTimeMillis();
        // DTR regen
        for (Team t : teams.values()) {
            double max = maxDtr(t);
            if (eotw) {
                if (t.dtr > 0) t.dtr = 0;
                continue;
            }
            if (t.dtr < max && now >= t.regenAt) {
                t.dtr = Math.min(max, t.dtr + dtrRegen);
                t.regenAt = now + regenEveryMs;
                if (t.dtr >= max) teamMsg(t, "DTR fully regenerated (" + dtr(t.dtr) + ").");
            } else if (t.dtr > max) t.dtr = max;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            if (!inMap(p.getLocation())) continue;
            // PvP timer only runs while out of spawn
            Integer pv = pvpTimer.get(u);
            if (pv != null && pv > 0 && !inSafezone(p.getLocation())) {
                pvpTimer.put(u, pv - 1);
                if (pv - 1 == 0) msg(p, "Your &aPvP timer &7ran out. You can now fight and be fought.");
            }
            hud(p);
        }
        koth.tick();
        conquest.tick();
    }

    private void hud(Player p) {
        List<String> parts = new ArrayList<>();
        if (sotw()) parts.add("&a&lSOTW &f" + time((sotwEnd - System.currentTimeMillis()) / 1000));
        if (tagged(p)) parts.add("&c&lCombat &f" + time((combat.get(p.getUniqueId()) - System.currentTimeMillis()) / 1000));
        Long pe = pearl.get(p.getUniqueId());
        if (pe != null && pe > System.currentTimeMillis()) parts.add("&e&lPearl &f" + ((pe - System.currentTimeMillis()) / 1000 + 1) + "s");
        String tb = teamBuffs == null ? null : teamBuffs.hud(p);
        if (tb != null) parts.add(tb);
        String fb = farmBoost == null ? null : farmBoost.hud(p);
        if (fb != null) parts.add(fb);
        if (hasPvpTimer(p)) parts.add("&a&lPvP Timer &f" + time(pvpTimer.get(p.getUniqueId())));
        // each event shows only to the players taking part in it
        String k = koth.hud();
        if (k != null && nearEvent(p, koth.focus())) parts.add(k);
        String cq = conquest.hud();
        if (cq != null && nearEvent(p, conquest.focus())) parts.add(cq);
        String ci = community.hud();
        if (ci != null && nearEvent(p, community.citadelFocus())) parts.add(ci);
        String st = eventsPlus.stairHud();
        if (st != null && nearEvent(p, eventsPlus.stairFocus())) parts.add(st);
        String co = eventsPlus.coreHud();
        if (co != null && nearEvent(p, eventsPlus.coreFocus())) parts.add(co);
        if (eotw) parts.add("&4&lEOTW");
        String fo = extras.focusHud(p);
        if (fo != null) parts.add(fo);
        String cl = classes.hud(p);
        if (cl != null) parts.add(cl);
        if (parts.isEmpty()) parts.add(zoneName(p.getLocation()));
        p.sendActionBar(c(String.join(" &8| ", parts)));
    }

    // ================================================================ warmup teleports

    void warmup(Player p, int seconds, Location to, String what) {
        cancelWarmup(p, null);
        if (seconds <= 0 || staff(p)) {
            p.teleport(to);
            return;
        }
        msg(p, "Teleporting to " + what + " in &f" + seconds + "s&7. Don't move or take damage.");
        Location start = p.getLocation();
        int id = Bukkit.getScheduler().runTaskLater(this, () -> {
            warmups.remove(p.getUniqueId());
            if (p.isOnline()) {
                p.teleport(to);
                p.playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.2f);
            }
        }, seconds * 20L).getTaskId();
        warmups.put(p.getUniqueId(), new BukkitWarmup(id, start));
    }

    void cancelWarmup(Player p, String why) {
        BukkitWarmup w = warmups.remove(p.getUniqueId());
        if (w == null) return;
        Bukkit.getScheduler().cancelTask(w.task());
        if (why != null) bad(p, "Teleport cancelled: " + why + ".");
    }

    // ================================================================ entering the map

    /** Why this player can't be on the HCF map right now, or null. */
    String lockedOut(Player p) {
        if (staff(p)) return null;
        long ban = banLeft(p.getUniqueId());
        if (ban > 0) return "You are deathbanned from the HCF map for &f" + time(ban / 1000) + "&c.";
        Team t = team(p);
        if (t != null) {
            long on = t.members.keySet().stream().filter(u -> !u.equals(p.getUniqueId()))
                    .map(Bukkit::getPlayer).filter(o -> o != null && inMap(o.getLocation())).count();
            if (on >= online)
                return "Your team already has " + online + " players on the map (" + roster + " roster, " + online + " online).";
        }
        return null;
    }

    void join(Player p) {
        if (inMap(p.getLocation())) {
            bad(p, "You are already on the HCF map.");
            return;
        }
        String why = lockedOut(p);
        if (why != null) {
            bad(p, why);
            return;
        }
        if (!pvpDone.contains(p.getUniqueId()) && !staff(p)) {
            pvpDone.add(p.getUniqueId());
            pvpTimer.put(p.getUniqueId(), pvpTimerMin * 60);
            msg(p, "You have a &a" + pvpTimerMin + " minute PvP timer&7. It counts down once you leave spawn. &f/pvp enable &7to drop it.");
        } else if (plus != null) plus.motw(p);
        if (kitpvp != null) kitpvp.pass(p);
        p.teleport(kitpvp != null ? kitpvp.hcfReturn(p) : hcfSpawn());
        p.showTitle(net.kyori.adventure.title.Title.title(Component.text("ʜᴀʀᴅᴄᴏʀᴇ ꜰᴀᴄᴛɪᴏɴꜱ", RED, TextDecoration.BOLD),
                c("&7Teams of " + online + " &8• &7Roster " + roster + " &8• &7/f help")));
        p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.35f, 1.4f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        // chorus fruit, /tpa and the like can't carry a tagged player into spawn or a PvP-timer player into enemy land
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && e.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN
                && inMap(e.getTo()) && !staff(p)) {
            String why = null;
            if (tagged(p) && inSafezone(e.getTo()) && !inSafezone(e.getFrom())) why = "You can't teleport into spawn while combat tagged.";
            Team owner = claimAt(e.getTo());
            if (why == null && owner != null && hasPvpTimer(p) && owner != team(p) && claimAt(e.getFrom()) != owner)
                why = "You can't teleport into other teams' claims with a PvP timer.";
            if (why != null) {
                e.setCancelled(true);
                bad(p, why);
                return;
            }
        }
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL && inMap(e.getTo())) {
            String why = null;
            if (tagged(p) && inSafezone(e.getTo()) && !inSafezone(e.getFrom())) why = "You can't pearl into spawn while combat tagged.";
            Team owner = claimAt(e.getTo());
            if (why == null && owner != null && hasPvpTimer(p) && owner != team(p)) why = "You can't pearl into other teams' claims with a PvP timer.";
            if (why == null && pearlGlitch(e.getTo())) why = "That pearl would put you inside a block.";
            if (why != null) {
                e.setCancelled(true);
                pearl.remove(p.getUniqueId());
                p.setCooldown(Material.ENDER_PEARL, 0);
                p.getInventory().addItem(new ItemStack(Material.ENDER_PEARL));
                bad(p, why + " Pearl refunded.");
                return;
            }
        }
        if (!inMap(e.getTo()) || inMap(e.getFrom())) {
            // leaving the map, or moving inside it
            if (inMap(e.getFrom()) && !inMap(e.getTo()) && tagged(p) && !staff(p)) {
                e.setCancelled(true);
                bad(p, "You can't leave the HCF map while combat tagged.");
            }
            return;
        }
        String why = lockedOut(p);
        if (why != null) {
            e.setCancelled(true);
            bad(p, why);
        }
    }

    private final Set<String> warned = new HashSet<>();

    /** Announce an event 10, 5 and 1 minutes before it starts, once each. */
    void preWarn(String event, ZonedDateTimeCheck startsAt) {
        if (sotw()) return;
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(extras.zone);
        for (int m : new int[]{10, 5, 1}) {
            java.time.ZonedDateTime f = now.plusMinutes(m);
            if (!startsAt.at(f)) continue;
            String key = event + "|" + f.toLocalDate() + "|" + f.getHour() + ":" + f.getMinute() + "|" + m;
            if (!warned.add(key)) continue;
            if (warned.size() > 500) warned.clear();
            int need = getConfig().getInt("events.min-online", 4), on = Bukkit.getOnlinePlayers().size();
            hcfCast(c(event + " &7starts in &f" + m + " minute" + (m == 1 ? "" : "s") + "&7!" + (on < need ? " &c(needs " + need + " online, " + on + " now)" : "")));
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, m == 1 ? 1.6f : 1.0f);
        }
    }

    interface ZonedDateTimeCheck {
        boolean at(java.time.ZonedDateTime t);
    }

    static String hm(java.time.ZonedDateTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    /** A pearl landing spot that would leave you inside a wall, fence gate, trapdoor or door (the classic pearl glitch). */
    static boolean pearlGlitch(Location to) {
        for (int dy = 0; dy <= 1; dy++) {
            org.bukkit.block.Block b = to.clone().add(0, dy, 0).getBlock();
            if (b.isPassable()) continue;
            if (b.getBoundingBox().contains(to.getX(), to.getY() + dy * 0.9 + 0.05, to.getZ())) return true;
            String n = b.getType().name();
            if (n.endsWith("_FENCE_GATE") || n.endsWith("_TRAPDOOR") || n.endsWith("_DOOR")) return true;
        }
        return false;
    }

    /**
     * Log straight into the hub instead of loading HCF and then hopping worlds (each hop reloads the client's world).
     * The HCF inventory and spot are saved first, exactly as the walk out of HCF would save them.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnAtSync(org.spigotmc.event.player.PlayerSpawnLocationEvent e) {
        Location at = e.getSpawnLocation();
        if (hub == null || !hub.ready() || kitpvp == null || at == null || at.getWorld() == null || KitPvp.realm(at.getWorld())) return;
        UUID u = e.getPlayer().getUniqueId();
        // combat loggers (alive or killed), a live combat tag, or a deathban: load into HCF as before so those rules run first
        if (extras == null || extras.loggerPending(u) || combat.containsKey(u) || banLeft(u) > 0) return;
        try {
            kitpvp.saveHcf(e.getPlayer(), at);
        } catch (Throwable ex) {
            getLogger().warning("Couldn't save " + e.getPlayer().getName() + "'s HCF state at login, so they load in HCF as before: " + ex);
            return;
        }
        e.setSpawnLocation(hub.spawn());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(this, () -> {
            if (!p.isOnline()) return;
            if (hub != null && hub.in(p)) {
                if (!staff(p) && banLeft(p.getUniqueId()) > 0)
                    bad(p, "You're deathbanned from HCF for &f" + time(banLeft(p.getUniqueId()) / 1000) + "&c. Wait it out in KitPvP, then pick HCF.");
                if (!p.hasPlayedBefore()) help(p);
            }
            if (KitPvp.realm(p.getWorld())) return;
            // everyone, staff included, starts in the hub; HCF state is saved on the way out and restored by /hcf
            if (hub != null && hub.ready()) {
                boolean first = !p.hasPlayedBefore();
                hub.send(p);
                if (!staff(p) && banLeft(p.getUniqueId()) > 0)
                    bad(p, "You're deathbanned from HCF for &f" + time(banLeft(p.getUniqueId()) / 1000) + "&c. Wait it out in KitPvP, then pick HCF.");
                if (first) help(p);
                return;
            }
            if (!staff(p) && banLeft(p.getUniqueId()) > 0 && kitpvp != null && kitpvp.ready()) {
                kitpvp.sendBanned(p);
                return;
            }
            if (!p.hasPlayedBefore() && hub != null && hub.ready()) {
                hub.send(p);
                return;
            }
            if (!inMap(p.getLocation()) || !p.hasPlayedBefore()) p.teleport(hcfSpawn());
            if (!pvpDone.contains(p.getUniqueId()) && !staff(p)) {
                pvpDone.add(p.getUniqueId());
                pvpTimer.put(p.getUniqueId(), pvpTimerMin * 60);
                msg(p, "You have a &a" + pvpTimerMin + " minute PvP timer&7. It counts down once you leave spawn. &f/pvp enable &7to drop it.");
            }
            if (!p.hasPlayedBefore()) {
                p.showTitle(net.kyori.adventure.title.Title.title(Component.text("ᴇᴠᴀᴅᴇ ɴᴇᴛᴡᴏʀᴋ", RED, TextDecoration.BOLD),
                        c("&7Teams of " + online + " &8• &7Roster " + roster + " &8• &f/f help")));
                help(p);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        cancelWarmup(p, null);
        teamChat.remove(p.getUniqueId());
        if (tagged(p) && inMap(p.getLocation()) && !staff(p) && !p.isDead()) {
            combat.remove(p.getUniqueId());
            extras.leaveLogger(p);
        }
        extras.safeLogout.remove(p.getUniqueId()); // a safe logout only covers the quit it was for
    }

    // ================================================================ combat

    static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !inMap(victim.getLocation())) return;
        if (tournament != null && tournament.inArena(victim.getLocation())) return; // the tournament has its own rules
        if (districts != null && districts.inArena(victim.getLocation())) return; // so does the duel arena
        Player a = attacker(e.getDamager());
        if (a == null || a == victim) return;
        String why = null;
        if (sotwSafe(a)) why = "PvP is off during SOTW. &f/sotw enable &cto fight early.";
        else if (sotwSafe(victim)) why = victim.getName() + " still has SOTW protection.";
        else if (inSafezone(victim.getLocation()) || inSafezone(a.getLocation())) why = "You can't fight in spawn.";
        else if (hasPvpTimer(a)) why = "You have a PvP timer. &f/pvp enable &cto fight.";
        else if (hasPvpTimer(victim)) why = victim.getName() + " still has a PvP timer.";
        else if (team(a) != null && team(a) == team(victim)) why = victim.getName() + " is on your team.";
        if (why != null) {
            e.setCancelled(true);
            long now = System.currentTimeMillis(); // one message a second, so a bow or a fast clicker isn't spammed
            if (now - denyMsgAt.getOrDefault(a.getUniqueId(), 0L) >= 1000) {
                denyMsgAt.put(a.getUniqueId(), now);
                bad(a, why);
            }
        }
    }

    private final Map<UUID, Long> denyMsgAt = new HashMap<>();

    /** Combat tags only for hits that actually landed: anything cancelled later (anti-cheat, arenas) doesn't tag. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvpTag(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !inMap(victim.getLocation())) return;
        if (tournament != null && tournament.inArena(victim.getLocation())) return;
        if (districts != null && districts.inArena(victim.getLocation())) return;
        Player a = attacker(e.getDamager());
        if (a == null || a == victim) return;
        tag(a);
        tag(victim);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPotion(PotionSplashEvent e) {
        if (!(e.getPotion().getShooter() instanceof Player a) || !inMap(a.getLocation())) return;
        if (tournament != null && tournament.inArena(a.getLocation())) return;
        if (districts != null && districts.inArena(a.getLocation())) return;
        boolean harmful = e.getPotion().getEffects().stream().anyMatch(pe -> {
            String k = pe.getType().getKey().getKey();
            return k.equals("poison") || k.equals("slowness") || k.equals("weakness") || k.equals("instant_damage") || k.equals("wither");
        });
        if (!harmful) return;
        for (LivingEntity le : e.getAffectedEntities()) {
            if (!(le instanceof Player v) || v == a) continue;
            if (sotwSafe(a) || sotwSafe(v) || inSafezone(v.getLocation()) || hasPvpTimer(a) || hasPvpTimer(v) || (team(a) != null && team(a) == team(v)))
                e.setIntensity(v, 0);
            else {
                tag(a);
                tag(v);
            }
        }
    }

    /** Tagged players can't walk into spawn; PvP-timer players can't walk into other teams' land. */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo(), from = e.getFrom();
        if (to.getBlockX() == from.getBlockX() && to.getBlockZ() == from.getBlockZ()) return;
        Player p = e.getPlayer();
        BukkitWarmup w = warmups.get(p.getUniqueId());
        if (w != null && w.start().distanceSquared(to) > 0.5) cancelWarmup(p, "you moved");
        if (!inMap(to)) return;
        if (tagged(p) && inSafezone(to) && !inSafezone(from)) {
            e.setTo(from.setDirection(to.getDirection()));
            bad(p, "You can't enter spawn while combat tagged.");
            return;
        }
        Team owner = claimAt(to);
        if (owner != null && hasPvpTimer(p) && owner != team(p) && claimAt(from) != owner) {
            e.setTo(from.setDirection(to.getDirection()));
            bad(p, "You can't enter other teams' claims with a PvP timer.");
            return;
        }
        String a = zoneName(from), b = zoneName(to);
        if (!a.equals(b)) p.sendMessage(c("&7Now leaving: " + a + " &8» &7Now entering: " + b));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamageCancelsWarmup(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) cancelWarmup(p, "you took damage");
    }

    // ================================================================ pearls

    @EventHandler(priority = EventPriority.HIGH)
    public void onPearl(com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent e) {
        Player p = e.getPlayer();
        if (!(e.getProjectile() instanceof EnderPearl) || !inMap(p.getLocation())) return;
        Long until = pearl.get(p.getUniqueId());
        if (until != null && until > System.currentTimeMillis()) {
            // cancelled before it is thrown, so the pearl stays in the hand: nothing to give back, nothing to dupe
            e.setShouldConsume(false);
            e.setCancelled(true);
            p.setCooldown(Material.ENDER_PEARL, (int) ((until - System.currentTimeMillis()) / 50));
            bad(p, "Pearl cooldown: " + ((until - System.currentTimeMillis()) / 1000 + 1) + "s");
            return;
        }
        pearl.put(p.getUniqueId(), System.currentTimeMillis() + pearlSec * 1000L);
        p.setCooldown(Material.ENDER_PEARL, pearlSec * 20);
        lunarCooldown(p, "Enderpearl", pearlSec * 1000L, "ENDER_PEARL");
    }

    // ================================================================ deaths: DTR, deathban

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!inMap(p.getLocation())) return;
        combat.remove(p.getUniqueId());
        // the Duel Arena is practice: dying there never costs DTR, a life, a deathban or your items
        if (districts != null && (districts.inFight(p) || districts.inArena(p.getLocation()))) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            e.setKeepLevel(true);
            e.setDroppedExp(0);
            return;
        }
        applyDeath(p.getUniqueId(), p.getName(), p.getKiller(), p.getLocation(), false);
        if (!staff(p) && deathbanMin > 0) {
            if (!eotw && plus != null) plus.gulagOffer(p);
            long until = deathban.get(p.getUniqueId());
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline() && banLeft(p.getUniqueId()) > 0 && !(kitpvp != null && kitpvp.ready()))
                    p.kick(c("&4&lDEATHBANNED\n\n&7You died on Evade Network.\n&7You can rejoin in &f" + time((until - System.currentTimeMillis()) / 1000) + "&7."));
            }, 40L);
        }
    }

    /** A combat logger villager died: exactly what a real death does, at the villager's spot. */
    void loggerDeath(UUID u, Player killer, Location at) {
        String n = Bukkit.getOfflinePlayer(u).getName();
        applyDeath(u, (n == null ? "?" : n) + "'s logger", killer, at, true);
    }

    /**
     * Everything an HCF death costs, shared by real deaths and combat-logger deaths so the two never drift apart:
     * DTR (0.5 in the Nether or End), points, regen freeze, raidable broadcast, the killer's team kill and shard reward,
     * Conquest points, focus, and the deathban. Teammates never earn a kill or reward from each other.
     */
    void applyDeath(UUID u, String name, Player killer, Location at, boolean logger) {
        Team t = team(u);
        if (t != null) {
            boolean was = t.raidable();
            if (inGrace(t)) {
                teamMsg(t, "No DTR lost: your team is still in its &f" + graceHours + "h&a new-team grace period.");
            } else {
                // O59: a death in the Nether or End costs nether-dtr-loss (0.5) instead of the normal loss
                double loss = at != null && inDimension(at) ? getConfig().getDouble("nether-dtr-loss", 0.5) : dtrLossNow();
                t.dtr = Math.max(getConfig().getDouble("dtr-min", -5.5), t.dtr - loss); // O58: DTR never below -5.5
                if (extras != null) extras.points.merge(t.id, -getConfig().getInt("points.death", 1), Integer::sum); // O64
                t.regenAt = System.currentTimeMillis() + regenFreezeMs;
                teamMsg(t, name + " died. DTR is now &f" + dtr(t.dtr) + "&a, frozen for " + (regenFreezeMs / 60000) + " min.");
                // X40: one death from raidable gets a title, not just a chat line
                if (t.dtr > 0 && t.dtr <= 1.0) {
                    long regenMin = Math.max(1, (t.regenAt - System.currentTimeMillis() + 59_999) / 60_000);
                    for (UUID m : t.members.keySet()) {
                        Player mp = Bukkit.getPlayer(m);
                        if (mp == null) continue;
                        mp.showTitle(net.kyori.adventure.title.Title.title(c("&c&lDTR " + dtr(t.dtr)), c("&7One more death and the team is &4&lRAIDABLE&7."),
                                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(250), java.time.Duration.ofSeconds(3), java.time.Duration.ofMillis(500))));
                        mp.playSound(mp.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
                    }
                    teamMsg(t, "&c&lWARNING: &cone more death makes the team raidable. Regen starts in &f" + regenMin + " min&c. Play it safe.");
                }
            }
            if (!was && t.raidable()) hcfCast(c("&4&l" + t.name + " &cis now &4&lRAIDABLE&c!"));
        }
        if (killer != null && !killer.getUniqueId().equals(u)) {
            Team kt = team(killer);
            if (kt != null && kt != t) kt.kills++;
            if (kt == null || kt != t) shop.onKill(killer, u);
        }
        conquest.onDeath(u);
        if (extras != null)
            for (String fid : new ArrayList<>(extras.focus.keySet()))
                if (u.equals(extras.focus.get(fid))) extras.focus.remove(fid);
        if (deathbanMin > 0 && !(Bukkit.getPlayer(u) != null && staff(Bukkit.getPlayer(u)))) {
            deathban.put(u, System.currentTimeMillis() + (eotw ? 30L * 24 * 60 : banMinutes(u)) * 60_000L);
            banCut.remove(u);
            pvpDone.remove(u); // fresh PvP timer when they come back
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        {
            e.setRespawnLocation(hcfSpawn());
        }
    }

    // ================================================================ protection

    private boolean deny(Player p, Location l) {
        if (canBuild(p, l)) return false;
        Zone z = zone(l);
        bad(p, z == Zone.CLAIM ? "This land belongs to &f" + claimAt(l).name + "&c." : "You can't build in the " + (z == Zone.SAFEZONE ? "spawn" : "warzone") + ".");
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (eventsPlus != null && eventsPlus.isCore(e.getBlock())) return;
        if (guide51 != null && guide51.events.isTotem(e.getBlock())) return; // re-audit: Guide51Events.onTotemBreak handles it
        // X24: the Nether zones are natural rock with no spawn build yet, so digging stays allowed (you can always tunnel out); placing is what traps
        // ...but never the Nether spawn hall or the map's roads
        Location bl = e.getBlock().getLocation();
        // wart replants for everyone, staff included (John tested as op and it didn't replant)
        if (netherAll(bl) && e.getBlock().getType() == Material.NETHER_WART && netherWarts != null && netherWarts.onBreak(e)) return;
        // re-audit: Glowstone Mountain is the one place in the Nether that can be mined (only its own glowstone)
        if (netherAll(bl) && builds != null && builds.isGlowSpot(e.getBlock())) return;
        if (netherAll(bl) && !staff(e.getPlayer())) {
            // the whole Nether is no-mine: only ripe nether wart breaks, and NetherWarts replants it
            e.setCancelled(true);
            bad(e.getPlayer(), "You can't mine in the Nether. Only ripe nether wart can be harvested.");
            return;
        }
        if (!netherAll(bl) && netherNear(bl, getConfig().getInt("nether-zones.warzone-radius", 100)) && !inSafezone(bl) && !netherRoad(bl)) return;
        if (deny(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (deny(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (deny(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (deny(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !inMap(b.getLocation())) return;
        if (e.getAction() == org.bukkit.event.block.Action.PHYSICAL) {
            if (!canBuild(e.getPlayer(), b.getLocation()) && zone(b.getLocation()) == Zone.CLAIM)
                e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            return;
        }
        if (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        boolean usable = b.getState() instanceof org.bukkit.block.Container || b.getBlockData() instanceof org.bukkit.block.data.type.Door
                || b.getBlockData() instanceof org.bukkit.block.data.type.TrapDoor || b.getBlockData() instanceof org.bukkit.block.data.type.Gate
                || b.getBlockData() instanceof org.bukkit.block.data.type.Switch || b.getType().name().endsWith("_BUTTON")
                || b.getType() == Material.REPEATER || b.getType() == Material.COMPARATOR;
        if (usable && zone(b.getLocation()) == Zone.CLAIM && !canBuild(e.getPlayer(), b.getLocation())) {
            e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            bad(e.getPlayer(), "This land belongs to &f" + claimAt(b.getLocation()).name + "&c.");
        }
    }

    /** Explosions only break blocks in the wilderness and in raidable teams' land. */
    private void filterBlocks(List<Block> blocks) {
        blocks.removeIf(b -> {
            if (!inMap(b.getLocation())) return false;
            Zone z = zone(b.getLocation());
            if (z == Zone.SAFEZONE || z == Zone.WARZONE) return true;
            if (z == Zone.CLAIM) return "wilderness-only".equals(tntMode) || !"anywhere".equals(tntMode) && !claimAt(b.getLocation()).raidable();
            return "off".equals(tntMode);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        filterBlocks(e.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        filterBlocks(e.blockList());
    }

    private boolean crosses(Location from, Location to) {
        if (!inMap(to)) return false;
        Team a = claimAt(from), b = claimAt(to);
        if (b != null && b != a && !b.raidable()) return true;
        return (inSafezone(to) || inWarzone(to)) && !(inSafezone(from) || inWarzone(from));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (crosses(e.getBlock().getLocation(), e.getToBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent e) {
        Location from = e.getBlock().getLocation();
        for (Block b : e.getBlocks())
            if (crosses(from, b.getRelative(e.getDirection()).getLocation())) {
                e.setCancelled(true);
                return;
            }
        if (crosses(from, e.getBlock().getRelative(e.getDirection()).getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent e) {
        Location from = e.getBlock().getLocation();
        for (Block b : e.getBlocks())
            if (crosses(from, b.getLocation())) {
                e.setCancelled(true);
                return;
            }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobSpawn(CreatureSpawnEvent e) {
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        boolean natural = r == CreatureSpawnEvent.SpawnReason.NATURAL || r == CreatureSpawnEvent.SpawnReason.PATROL
                || r == CreatureSpawnEvent.SpawnReason.REINFORCEMENTS || r == CreatureSpawnEvent.SpawnReason.JOCKEY
                || r == CreatureSpawnEvent.SpawnReason.TRAP || r == CreatureSpawnEvent.SpawnReason.VILLAGE_INVASION;
        if (e.getEntityType() == org.bukkit.entity.EntityType.ENDER_DRAGON && !Guide51Events.dragonSpawning && e.getLocation().getWorld().getName().equals(worldName + "_the_end")) { e.setCancelled(true); return; } // O84
        if (natural && endMobs(e.getLocation().getWorld())) return; // O83: endermen roam the End
        if (natural && !getConfig().getBoolean("natural-mob-spawning", false)) e.setCancelled(true);
        else if (e.getEntity() instanceof Monster && inSafezone(e.getLocation()) && natural) e.setCancelled(true);
    }

    /** With natural spawning off, hostile mobs that spawned naturally before (saved in chunks) are taken away as they load. */
    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (getConfig().getBoolean("natural-mob-spawning", false) || endMobs(e.getWorld())) return;
        for (org.bukkit.entity.Entity en : e.getEntities()) if (wildHostile(en)) en.remove();
    }

    boolean endMobs(World w) {
        return w != null && w.getName().equals(worldName + "_the_end") && getConfig().getBoolean("end-natural-mobs", true);
    }

    static boolean wildHostile(org.bukkit.entity.Entity en) {
        return en instanceof org.bukkit.entity.Enemy && !(en instanceof Player) && en.customName() == null && en.getScoreboardTags().isEmpty()
                && en.getEntitySpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL;
    }

    int clearWildMobs() {
        int n = 0;
        for (World w : Bukkit.getWorlds())
            for (org.bukkit.entity.Entity en : endMobs(w) ? List.<org.bukkit.entity.Entity>of() : w.getEntities())
                if (wildHostile(en)) {
                    en.remove();
                    n++;
                }
        return n;
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && inSafezone(p.getLocation()) && e.getFoodLevel() < p.getFoodLevel())
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawnDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && inSafezone(p.getLocation()) && !(e instanceof EntityDamageByEntityEvent)
                && e.getCause() != EntityDamageEvent.DamageCause.VOID) e.setCancelled(true);
    }

    // ================================================================ gapples and disabled items

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        if (!inMap(p.getLocation())) return;
        Material m = e.getItem().getType();
        if (m != Material.GOLDEN_APPLE && m != Material.ENCHANTED_GOLDEN_APPLE) return;
        boolean god = m == Material.ENCHANTED_GOLDEN_APPLE;
        Map<UUID, Long> cd = god ? godApple : gapple;
        int sec = god ? godAppleSec : gappleSec;
        Long until = cd.get(p.getUniqueId());
        if (until != null && until > System.currentTimeMillis()) {
            e.setCancelled(true);
            bad(p, (god ? "Enchanted golden apple" : "Golden apple") + " cooldown: " + time((until - System.currentTimeMillis()) / 1000 + 1));
            return;
        }
        cd.put(p.getUniqueId(), System.currentTimeMillis() + sec * 1000L);
        p.setCooldown(m, sec * 20);
        lunarCooldown(p, god ? "God apple" : "Golden apple", sec * 1000L, m.name());
    }

    private boolean off(ItemStack it) {
        return it != null && banned.contains(it.getType());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCraftBanned(org.bukkit.event.inventory.PrepareItemCraftEvent e) {
        if (off(e.getInventory().getResult())) e.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSmithBanned(org.bukkit.event.inventory.PrepareSmithingEvent e) {
        if (off(e.getResult())) e.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUseBanned(PlayerInteractEvent e) {
        if (!inMap(e.getPlayer().getLocation()) || staff(e.getPlayer()) && e.getPlayer().getGameMode() == GameMode.CREATIVE) return;
        if (off(e.getItem()) && e.getAction() != org.bukkit.event.block.Action.PHYSICAL) {
            e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            if (e.getAction().isRightClick()) bad(e.getPlayer(), "That item is turned off on Evade Network.");
        }
    }

    /** Banned armour (netherite) can't be worn on the map: it goes back into the inventory, or drops if that's full. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onArmourBanned(com.destroystokyo.paper.event.player.PlayerArmorChangeEvent e) {
        Player p = e.getPlayer();
        if (!off(e.getNewItem()) || !inMap(p.getLocation()) || staff(p) && p.getGameMode() == GameMode.CREATIVE) return;
        Bukkit.getScheduler().runTask(this, () -> {
            var inv = p.getInventory();
            ItemStack[] armour = inv.getArmorContents();
            boolean moved = false;
            for (int i = 0; i < armour.length; i++)
                if (off(armour[i])) {
                    ItemStack it = armour[i];
                    armour[i] = null;
                    for (ItemStack left : inv.addItem(it).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
                    moved = true;
                }
            if (moved) {
                inv.setArmorContents(armour);
                bad(p, "Netherite armour is turned off on Evade Network.");
            }
        });
    }

    /** The server-list MOTD, kept in code so it always matches what's live. Red and black, no store. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPing(com.destroystokyo.paper.event.server.PaperServerListPingEvent e) {
        String news = getConfig().getString("motd-news", "&cKitPvP duels: 15 kits, 8 ranked");
        e.motd(c("          &4&l\u2694 &c&lEVADE NETWORK &4&l\u2694 &8[&71.7-26.4&8]\n      &7HCF &8\u2022 &7KitPvP &8\u2022 &7Duels &8| " + news));
    }
    /** No offhand in HCF or KitPvP: the 1.8 feel, and no offhand gapples, pearls or totems. The hub blocks it on its own. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOffhandSwap(org.bukkit.event.player.PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld().getName().equals(Hub.WORLD) || staff(p) && p.getGameMode() == GameMode.CREATIVE) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOffhandSlot(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || p.getWorld().getName().equals(Hub.WORLD) || staff(p) && p.getGameMode() == GameMode.CREATIVE) return;
        boolean offSlot = e.getClickedInventory() instanceof org.bukkit.inventory.PlayerInventory && e.getSlot() == 40
                && (e.getCursor() != null && !e.getCursor().getType().isAir() || e.getClick() == org.bukkit.event.inventory.ClickType.NUMBER_KEY);
        if (offSlot || e.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHitBanned(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player a && inMap(a.getLocation()) && off(a.getInventory().getItemInMainHand())) {
            e.setCancelled(true);
            bad(a, "That weapon is turned off on Evade Network.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLaunchBanned(ProjectileLaunchEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player p) || !inMap(p.getLocation())) return;
        if (e.getEntity() instanceof Trident && banned.contains(Material.TRIDENT)
                || e.getEntity() instanceof WindCharge && banned.contains(Material.WIND_CHARGE)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && banned.contains(Material.ELYTRA) && inMap(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent e) {
        if (banned.contains(Material.TOTEM_OF_UNDYING) && e.getEntity() instanceof Player && inMap(e.getEntity().getLocation()))
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRiptide(org.bukkit.event.player.PlayerRiptideEvent e) {
        if (banned.contains(Material.TRIDENT) && inMap(e.getPlayer().getLocation())) e.getPlayer().setVelocity(new org.bukkit.util.Vector());
    }

    // ================================================================ map kit: enchant limits

    @EventHandler(ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) {
        if (!inMap(e.getEnchanter().getLocation())) return;
        e.getEnchantsToAdd().replaceAll((en, lvl) -> Math.min(lvl, enchantCaps.getOrDefault(en, lvl)));
        e.getEnchantsToAdd().entrySet().removeIf(en -> en.getValue() <= 0);
    }

    /** Brings every enchant on the item down to the map's caps. True when something changed. */
    boolean clampEnchants(ItemStack out) {
        if (out == null) return false;
        ItemMeta m = out.getItemMeta();
        if (m == null) return false;
        boolean changed = false;
        for (Map.Entry<Enchantment, Integer> en : new HashMap<>(m.getEnchants()).entrySet()) {
            Integer cap = enchantCaps.get(en.getKey());
            if (cap != null && en.getValue() > cap) {
                m.removeEnchant(en.getKey());
                if (cap > 0) m.addEnchant(en.getKey(), cap, true);
                changed = true;
            }
        }
        if (m instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta sm)
            for (Map.Entry<Enchantment, Integer> en : new HashMap<>(sm.getStoredEnchants()).entrySet()) {
                Integer cap = enchantCaps.get(en.getKey());
                if (cap != null && en.getValue() > cap) {
                    sm.removeStoredEnchant(en.getKey());
                    if (cap > 0) sm.addStoredEnchant(en.getKey(), cap, true);
                    changed = true;
                }
            }
        if (changed) out.setItemMeta(m);
        return changed;
    }

    @EventHandler
    public void onAnvil(PrepareAnvilEvent e) {
        ItemStack out = e.getResult();
        if (out == null || !(e.getView().getPlayer() instanceof Player p) || !inMap(p.getLocation())) return;
        ItemMeta m = out.getItemMeta();
        if (m == null) return;
        boolean changed = false;
        for (Map.Entry<Enchantment, Integer> en : new HashMap<>(m.getEnchants()).entrySet()) {
            Integer cap = enchantCaps.get(en.getKey());
            if (cap != null && en.getValue() > cap) {
                m.removeEnchant(en.getKey());
                if (cap > 0) m.addEnchant(en.getKey(), cap, true);
                changed = true;
            }
        }
        if (m instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta sm)
            for (Map.Entry<Enchantment, Integer> en : new HashMap<>(sm.getStoredEnchants()).entrySet()) {
                Integer cap = enchantCaps.get(en.getKey());
                if (cap != null && en.getValue() > cap) {
                    sm.removeStoredEnchant(en.getKey());
                    if (cap > 0) sm.addStoredEnchant(en.getKey(), cap, true);
                    changed = true;
                }
            }
        if (changed) {
            out.setItemMeta(m);
            e.setResult(out);
        }
    }

    // ================================================================ commands blocked by combat / map

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (staff(p)) return;
        String label = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        // aliases like /etpa or /ehome are the same command: block them by what they really are
        Command real = Bukkit.getCommandMap().getCommand(label);
        if (real != null) {
            String rn = real.getName().toLowerCase(Locale.ROOT);
            if (!blockedTagged.contains(label) && !blockedInWorld.contains(label)) {
                if (blockedTagged.contains(rn) || blockedInWorld.contains(rn)) label = rn;
                else for (String al : real.getAliases())
                    if (blockedTagged.contains(al.toLowerCase(Locale.ROOT)) || blockedInWorld.contains(al.toLowerCase(Locale.ROOT))) {
                        label = al.toLowerCase(Locale.ROOT);
                        break;
                    }
            }
        }
        if (tagged(p) && blockedTagged.contains(label)) {
            e.setCancelled(true);
            bad(p, "You can't use /" + label + " while combat tagged.");
        } else if (inMap(p.getLocation()) && blockedInWorld.contains(label)
                && !((label.equals("warp") || label.equals("warps")) && warps != null && warps.inOwnClaim(p))) { // 1.60.6: /warp works from your own claim
            e.setCancelled(true);
            bad(p, "/" + label + " is turned off on the HCF map. Use &f/f home &cor &f/spawn&c.");
        }
    }

    // ================================================================ team chat

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!teamChat.contains(p.getUniqueId())) return;
        Team t = team(p);
        if (t == null) {
            teamChat.remove(p.getUniqueId());
            return;
        }
        e.setCancelled(true);
        String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message());
        Bukkit.getScheduler().runTask(this, () -> teamMsg(t, "&f" + p.getName() + "&a: " + text));
    }

    // ================================================================ claim wand

    ItemStack wand() {
        ItemStack it = new ItemStack(Material.GOLDEN_HOE);
        ItemMeta m = it.getItemMeta();
        m.displayName(c("&6&lClaim Wand").decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(c("&7Left-click: First corner.").decoration(TextDecoration.ITALIC, false),
                c("&7Right-click: Second corner.").decoration(TextDecoration.ITALIC, false),
                c("&7Then type &f/f claim confirm&7.").decoration(TextDecoration.ITALIC, false)));
        m.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    boolean isWand(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWand(PlayerInteractEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || !isWand(e.getItem()) || e.getClickedBlock() == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Location[] sel = selection.computeIfAbsent(p.getUniqueId(), k -> new Location[2]);
        int i = e.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK ? 0 : 1;
        sel[i] = e.getClickedBlock().getLocation();
        msg(p, "Corner " + (i + 1) + " set at &f" + sel[i].getBlockX() + ", " + sel[i].getBlockZ() + "&7.");
        if (sel[0] != null && sel[1] != null) {
            Team.Claim cl = Team.Claim.of(sel[0].getBlockX(), sel[0].getBlockZ(), sel[1].getBlockX(), sel[1].getBlockZ());
            msg(p, "Selection: &f" + (cl.x2() - cl.x1() + 1) + "x" + (cl.z2() - cl.z1() + 1) + " &7(" + cl.area() + " blocks). &f/f claim confirm &7to claim.");
            outline(p, cl);
        }
    }

    void outline(Player p, Team.Claim cl) {
        World w = p.getWorld();
        Particle.DustOptions d = new Particle.DustOptions(Color.fromRGB(0xFF3B3B), 1.5f);
        int y = p.getLocation().getBlockY() + 1;
        for (int[] corner : new int[][]{{cl.x1(), cl.z1()}, {cl.x1(), cl.z2() + 1}, {cl.x2() + 1, cl.z1()}, {cl.x2() + 1, cl.z2() + 1}})
            for (int h = 0; h < 6; h++) p.spawnParticle(Particle.DUST, corner[0], y + h, corner[1], 2, 0, 0.2, 0, 0, d);
    }

    String claimProblem(Player p, Team t, Team.Claim cl) {
        World w = world();
        if (w == null || !inMap(p.getLocation())) return "You have to be on the HCF map.";
        if (!overworld(p.getLocation())) return "The Nether and the End can't be claimed. Claim in the overworld."; // 1.60.0 (John, Dec 16)
        int sx = cl.x2() - cl.x1() + 1, sz = cl.z2() - cl.z1() + 1;
        if (sx < minSide || sz < minSide) return "Claims must be at least " + minSide + "x" + minSide + ".";
        if (sx > maxSide || sz > maxSide) return "Claims can be at most " + maxSide + "x" + maxSide + ".";
        if (t.claims.size() >= maxClaims) return "Your team already has its claim (" + maxClaims + " max). &f/f unclaim &cfirst.";
        if (t.claimedBlocks() + cl.area() > claimMax)
            return "That would take your team over " + claimMax + " claimed blocks.";
        int r = warzoneRadius + 1;
        int wz = warzoneRadius + buffer;
        if (cl.x1() <= wz && cl.x2() >= -wz && cl.z1() <= wz && cl.z2() >= -wz)
            return "You can't claim inside the warzone (within " + warzoneRadius + " blocks of spawn).";
        if (Math.max(Math.abs(cl.x1()), Math.abs(cl.x2())) > borderRadius || Math.max(Math.abs(cl.z1()), Math.abs(cl.z2())) > borderRadius)
            return "That's outside the border.";
        for (Team o : teams.values())
            for (Team.Claim oc : o.claims)
                if (o != t ? cl.near(oc, buffer) : cl.near(oc, -1))
                    return o == t ? "That overlaps your own claim." : "Too close to " + o.name + "'s claim (" + buffer + " block buffer).";
        int band = WorldShaper.HW + buffer;
        if (cl.x1() <= band && cl.x2() >= -band || cl.z1() <= band && cl.z2() >= -band)
            return "Too close to a main road (keep " + buffer + " blocks clear of the roads).";
        if (!t.claims.isEmpty() && t.claims.stream().noneMatch(oc -> cl.near(oc, 1)))
            return "New claims must touch your existing land.";
        return guide51 == null ? null : guide51.claimProblem(cl);
    }

    // ================================================================ commands

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        try {
            return command0(s, cmd, label, a);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ex) {
            bad(s, "That needs a number or another word there. Check the command and try again.");
            return true;
        }
    }

    private boolean command0(CommandSender s, Command cmd, String label, String[] a) {
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "f" -> teamCommand(s, a);
            case "hcf" -> hcfCommand(s, a);
            case "mentor" -> guide51.mentorCommand(s, a);
            case "perks" -> {
                if (s instanceof Player p && storePerks != null) storePerks.perksCommand(p);
            }
            case "nick" -> {
                if (s instanceof Player p && storePerks != null) storePerks.nickCommand(p, a);
            }
            case "crowbar" -> guide51.crowbarCommand(s, a);
            case "winter", "presents" -> guide51.events.winterCommand(s, a);
            case "pvp" -> pvpCommand(s, a);
            case "sotw" -> sotwCommand(s, a);
            case "review", "fightreview" -> fightLog.review(s, a);
            case "hall", "seasons", "halloffame" -> hall.command(s, a);
            case "koth" -> koth.command(s, a);
            case "outpost" -> {
                outpost.info(s);
                netherOutpost.info(s);
                if (!outpost.on() && !netherOutpost.on()) EvadeHCF.msg(s, "&7No outposts are running.");
            }
            case "conquest" -> conquest.command(s, a);
            case "tournament" -> tournament.command(s, a);
            case "lives" -> extras.livesCommand(s, a);
            case "bottle" -> {
                if (s instanceof Player pl) plus.bottle(pl);
            }
            case "mapkit" -> plus.mapkit(s);
            case "free", "earn", "rewards" -> plus.free(s);
            case "claim", "mailbox", "mail" -> plus.claim(s);
            case "shards", "shop" -> shop.command(s, cmd.getName(), a);
            case "keys" -> spawnExtras.command(s, a);
            case "citadel" -> community.citadelCommand(s, a);
            case "poll" -> community.pollCommand(s, a);
            case "vote" -> {
                if (votes == null || !votes.command(s, a, community)) community.vote(s, a);
            }
            case "report" -> community.report(s, a);
            case "appeal" -> community.appeal(s, a);
            case "reports" -> community.list(s, a, false);
            case "appeals" -> community.list(s, a, true);
            case "store" -> {
                if (storePerks == null || !storePerks.storeInfo(s)) community.store(s);
            }
            case "daily" -> spawnShops.dailyCommand(s);
            case "class" -> {
                if (s instanceof Player p) spawnExtras.classMenu(p);
            }
            case "stairway" -> eventsPlus.stairCommand(s, a);
            case "dtc" -> eventsPlus.dtcCommand(s, a);
            case "missions" -> progress.missionsCommand(s);
            case "stats" -> progress.statsCommand(s, a);
            case "duel" -> districts.duelCommand(s, a);
            case "practice" -> {
                if (s instanceof Player pl && kitpvp != null) kitpvp.practice(pl);
            }
            case "server" -> { // clients and old bookmarks send /server <name>: one server here, so it switches realm
                if (!(s instanceof Player pl)) return true;
                String to = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
                switch (to) {
                    case "factions", "hcf", "hardcore", "hcfactions" -> pl.performCommand("hcf join");
                    case "kitpvp", "kp", "ffa" -> pl.performCommand("kitpvp");
                    case "practice", "prac", "duels" -> pl.performCommand("practice");
                    case "hub", "lobby" -> pl.chat("/hub"); // 1.61.0: /hub is handled in the command listeners (warm-up, combat tag), so send it as typed
                    default -> msg(pl, "Realms: &f/server hcf&7, &f/server kitpvp &8(duels are there too)&7, &f/server hub&7.");
                }
            }
            case "queue", "leave", "spectate", "elo" -> bad(s, "Duels are in KitPvP: &f/duels&c.");
            case "bounty" -> districts.bountyCommand(s, a);
            case "parkour" -> districts.parkourCommand(s, a);
            case "places" -> {
                if (s instanceof Player pl) districts.placesMenu(pl);
            }
            case "eotw" -> community.eotw(s, a);
            case "patchnotes" -> community.patchNotes(s);
            case "recap" -> recap.command(s, a);
            case "refer" -> referrals.command(s, a);
            case "bugreport" -> community.bugReport(s, a);
            case "bugs" -> bugs.command(s, a);
            case "friend", "friends" -> friends.command(s, a);
            case "lff" -> lff.command(s, a);
            case "collector" -> {
                Collector.Want w = collector.want();
                msg(s, "&6The Collector &7wants &f" + w.amount() + "x " + w.name() + " &7today, for a &b&lRare key&7 (one trade per connection per day). Find them in the spawn market.");
            }
            case "firststeps" -> {
                if (s instanceof Player pl) firstSteps.show(pl);
                else bad(s, "Players only.");
            }
            case "blackmarket" -> {
                if (s instanceof Player p && staff(p)) spawnShops.blackMarket(p);
                else bad(s, "Find the Black Market at spawn.");
            }
            case "schedule" -> {
                if (moreEvents != null && moreEvents.handles(a)) moreEvents.command(s, a);
                else if (guide51 != null && guide51.events.handles(a)) guide51.events.command(s, a);
                else if (eventsMax != null && eventsMax.handles(a)) eventsMax.command(s, a);
                else extras.schedule(s);
            }
            case "restore" -> extras.restoreCommand(s, a, false);
            case "lastdeaths" -> extras.restoreCommand(s, a, true);
            case "freeze" -> extras.freezeCommand(s, a);
            case "logout" -> {
                if (s instanceof Player p) extras.logout(p);
            }
            case "guide" -> {
                if (s instanceof Player p) guide.open(p, "main");
            }
            case "starterkit" -> {
                if (s instanceof Player p) guide.starterKit(p);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> opts = switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "f" -> a.length == 1 ? List.of("help", "create", "invite", "uninvite", "join", "leave", "kick", "disband", "who", "list",
                    "claim", "unclaim", "sethome", "home", "stuck", "chat", "promote", "demote", "leader", "rename", "map", "top", "focus", "rally", "menu") : null;
            case "hcf" -> a.length == 1 ? (staff(s) ? List.of("join", "help", "revive", "setdtr", "disband", "reload", "info", "buildspawn", "npcs", "teamsize", "buildevents", "flatten", "cleararms", "roadmarkers", "oremountain", "endportals", "store", "totem", "eotwfinale") : List.of("join", "help")) : null;
            case "pvp" -> a.length == 1 ? List.of("enable", "time") : null;
            case "sotw" -> a.length == 1 ? List.of("start", "end", "enable") : null;
            case "koth" -> a.length == 1 ? List.of("list", "start", "stop", "create", "delete") : (a.length == 2 ? new ArrayList<>(koth.names()) : null);
            default -> null;
        };
        if (opts == null) {
            if (a.length >= 2 && cmd.getName().equalsIgnoreCase("f") && List.of("join", "who", "show", "info").contains(a[0].toLowerCase()))
                opts = teams.values().stream().map(t -> t.name).collect(Collectors.toList());
            else return null;
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        return opts.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(last)).collect(Collectors.toList());
    }

    private void help(CommandSender s) {
        s.sendMessage(c("&4&m          &r &c&lᴛᴇᴀᴍꜱ &4&m          "));
        String[][] h = {{"/hcf join", "go to the HCF map"}, {"/f create <name>", "start a team"}, {"/f invite <player>", "invite (roster " + roster + ")"},
                {"/f join <team>", "accept an invite"}, {"/f who [team]", "team info and DTR"}, {"/f claim", "get the claim wand"},
                {"/f sethome &7/ &c/f home", "team home"}, {"/f stuck", "get out of someone's land"}, {"/f chat", "team chat on/off"},
                {"/f promote <player>", "make a captain"}, {"/f list", "every team"}, {"/f top", "team leaderboard"},
                {"/f focus <player>", "mark an enemy for your team"}, {"/f rally", "set a 5 min rally waypoint"}, {"/coords", "where every event is"}, {"/lives", "lives and revives"}, {"/logout", "log out safely"}, {"/pvp enable", "drop your PvP timer"}};
        for (String[] l : h) s.sendMessage(c(" &c" + l[0] + " &8- &7" + l[1]));
        s.sendMessage(c(" &7" + online + " online per team, " + roster + " roster. Deathban " + banRule() + "."));
    }

    private Player online(CommandSender s, String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p == null) bad(s, name + " isn't online.");
        return p;
    }

    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{3,16}");

    Team byName(String n) {
        for (Team t : teams.values()) if (t.name.equalsIgnoreCase(n)) return t;
        return null;
    }

    private void teamCommand(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            if (a.length > 0 && (a[0].equalsIgnoreCase("raidlog") || a[0].equalsIgnoreCase("rl"))) {
                raidLog.command(s, a);
            } else if (a.length > 0 && (a[0].equalsIgnoreCase("list") || a[0].equalsIgnoreCase("who"))) {
                listOrWho(s, a);
            } else bad(s, "Players only.");
            return;
        }
        String sub = a.length == 0 ? "help" : a[0].toLowerCase(Locale.ROOT);
        Team t = team(p);
        UUID u = p.getUniqueId();
        switch (sub) {
            case "help" -> help(p);
            case "create" -> {
                if (t != null) {
                    bad(p, "Leave your team first.");
                    return;
                }
                if (a.length < 2 || !NAME.matcher(a[1]).matches()) {
                    bad(p, "Usage: /f create <name> (3 to 16 letters, numbers or _).");
                    return;
                }
                if (byName(a[1]) != null) {
                    bad(p, "That name is taken.");
                    return;
                }
                Team nt = new Team(UUID.randomUUID().toString().substring(0, 8), a[1], u);
                nt.dtr = maxDtr(nt);
                noGraceIfRecent(nt, u);
                teams.put(nt.id, nt);
                playerTeam.put(u, nt.id);
                hcfCast(c("&7Team &c" + nt.name + " &7was created by &f" + p.getName() + "&7."));
                save();
            }
            case "invite" -> {
                if (t == null || !t.isOfficer(u)) {
                    bad(p, "Only captains and the leader can invite.");
                    return;
                }
                if (a.length < 2) {
                    bad(p, "Usage: /f invite <player>");
                    return;
                }
                if (t.members.size() + t.invites.size() >= roster && t.members.size() >= roster) {
                    bad(p, "Your roster is full (" + roster + ").");
                    return;
                }
                Player o = online(p, a[1]);
                if (o == null) return;
                if (team(o) != null) {
                    bad(p, o.getName() + " is already on a team.");
                    return;
                }
                t.invites.add(o.getUniqueId());
                teamMsg(t, p.getName() + " invited " + o.getName() + ".");
                o.sendMessage(c("&7You were invited to &c" + t.name + "&7. ").append(c("&a&l[ACCEPT]")
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/f join " + t.name))));
            }
            case "uninvite" -> {
                if (t == null || !t.isOfficer(u) || a.length < 2) {
                    bad(p, "Usage: /f uninvite <player> (captains only).");
                    return;
                }
                OfflinePlayer o = Bukkit.getOfflinePlayer(a[1]);
                t.invites.remove(o.getUniqueId());
                msg(p, "Invite removed.");
            }
            case "join", "accept" -> {
                if (t != null) {
                    bad(p, "You're already on a team.");
                    return;
                }
                Team nt = a.length < 2 ? null : byName(a[1]);
                if (nt == null || !nt.invites.contains(u)) {
                    bad(p, "You don't have an invite from that team.");
                    return;
                }
                if (nt.members.size() >= roster) {
                    bad(p, nt.name + "'s roster is full (" + roster + ").");
                    return;
                }
                if (tagged(p)) {
                    bad(p, "You can't join a team while combat tagged.");
                    return;
                }
                nt.invites.remove(u);
                nt.members.put(u, Team.Role.MEMBER);
                noGraceIfRecent(nt, u);
                playerTeam.put(u, nt.id);
                nt.regenAt = Math.max(nt.regenAt, System.currentTimeMillis());
                teamMsg(nt, p.getName() + " joined the team. Roster " + nt.members.size() + "/" + roster + ".");
                save();
            }
            case "leave" -> {
                if (t == null) {
                    bad(p, "You're not on a team.");
                    return;
                }
                if (t.leader.equals(u)) {
                    bad(p, "You're the leader. Use /f leader <player> or /f disband.");
                    return;
                }
                if (tagged(p) || (inMap(p.getLocation()) && claimAt(p.getLocation()) == t)) {
                    bad(p, "You can't leave while tagged or while standing in your team's land.");
                    return;
                }
                noteLeft(u, t);
                t.members.remove(u);
                playerTeam.remove(u);
                teamChat.remove(u);
                t.dtr = Math.min(t.dtr, maxDtr(t));
                teamMsg(t, p.getName() + " left the team.");
                msg(p, "You left " + t.name + ".");
                save();
            }
            case "kick" -> {
                if (t == null || !t.isOfficer(u) || a.length < 2) {
                    bad(p, "Usage: /f kick <player> (captains only).");
                    return;
                }
                UUID target = null;
                for (UUID m : t.members.keySet())
                    if (a[1].equalsIgnoreCase(Bukkit.getOfflinePlayer(m).getName())) target = m;
                if (target == null || target.equals(t.leader) || (t.role(target) == Team.Role.CAPTAIN && t.role(u) != Team.Role.LEADER)) {
                    bad(p, "You can't kick that player.");
                    return;
                }
                Player tp = Bukkit.getPlayer(target);
                if (tp != null && tagged(tp)) {
                    bad(p, "They are combat tagged.");
                    return;
                }
                noteLeft(target, t);
                t.members.remove(target);
                playerTeam.remove(target);
                teamChat.remove(target);
                t.dtr = Math.min(t.dtr, maxDtr(t));
                teamMsg(t, a[1] + " was kicked by " + p.getName() + ".");
                if (tp != null) bad(tp, "You were kicked from " + t.name + ".");
                save();
            }
            case "disband" -> {
                if (t == null || !t.leader.equals(u)) {
                    bad(p, "Only the leader can disband.");
                    return;
                }
                if (t.raidable()) {
                    bad(p, "You can't disband while raidable.");
                    return;
                }
                if (t.regenAt > System.currentTimeMillis() || t.dtr < maxDtr(t) - 0.001) {
                    bad(p, "You can't disband while your DTR is frozen or below full. Wait for it to regenerate.");
                    return;
                }
                for (UUID m : t.members.keySet()) {
                    Player mp = Bukkit.getPlayer(m);
                    if (mp != null && tagged(mp)) {
                        bad(p, "You can't disband while " + mp.getName() + " is combat tagged.");
                        return;
                    }
                }
                for (UUID m : t.members.keySet()) recentDisband.put(m, System.currentTimeMillis());
                disband(t);
                hcfCast(c("&7Team &c" + t.name + " &7was disbanded."));
            }
            case "who", "show", "info", "list" -> listOrWho(p, a);
            case "claim" -> {
                if (t == null || !t.isOfficer(u)) {
                    bad(p, "Only captains and the leader can claim.");
                    return;
                }
                if (a.length > 1 && a[1].equalsIgnoreCase("confirm")) {
                    Location[] sel = selection.get(u);
                    if (sel == null || sel[0] == null || sel[1] == null) {
                        bad(p, "Select two corners with the wand first.");
                        return;
                    }
                    Team.Claim cl = Team.Claim.of(sel[0].getBlockX(), sel[0].getBlockZ(), sel[1].getBlockX(), sel[1].getBlockZ());
                    String why = claimProblem(p, t, cl);
                    if (why != null) {
                        bad(p, why);
                        return;
                    }
                    t.claims.add(cl);
                    selection.remove(u);
                    p.getInventory().removeItem(wand());
                    for (ItemStack it : p.getInventory().getContents()) if (isWand(it)) it.setAmount(0);
                    teamMsg(t, p.getName() + " claimed " + cl.area() + " blocks. Total " + t.claimedBlocks() + "/" + claimMax + ".");
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.2f);
                    save();
                } else {
                    if (!p.getInventory().containsAtLeast(wand(), 1)) p.getInventory().addItem(wand());
                    msg(p, "Left and right click the corners with the &6Claim Wand&7, then &f/f claim confirm&7. Min " + minSide + "x" + minSide
                            + ", max " + claimMax + " blocks, not within " + warzoneRadius + " of spawn.");
                }
            }
            case "unclaim" -> {
                if (t == null || !t.isOfficer(u)) {
                    bad(p, "Only captains and the leader can unclaim.");
                    return;
                }
                if (t.raidable()) {
                    bad(p, "You can't unclaim while raidable.");
                    return;
                }
                if (a.length > 1 && a[1].equalsIgnoreCase("all")) {
                    if (!t.leader.equals(u)) {
                        bad(p, "Only the leader can unclaim all.");
                        return;
                    }
                    t.claims.clear();
                    t.home = null;
                    teamMsg(t, p.getName() + " unclaimed all land.");
                } else {
                    Team.Claim here = null;
                    for (Team.Claim cl : t.claims)
                        if (overworld(p.getLocation()) && cl.contains(p.getLocation().getBlockX(), p.getLocation().getBlockZ())) here = cl;
                    if (here == null) {
                        bad(p, "Stand in the claim you want to remove, or use /f unclaim all.");
                        return;
                    }
                    t.claims.remove(here);
                    if (t.home != null && here.contains(t.home.getBlockX(), t.home.getBlockZ())) t.home = null;
                    teamMsg(t, p.getName() + " unclaimed " + here.area() + " blocks.");
                }
                save();
            }
            case "sethome" -> {
                if (t == null || !t.isOfficer(u)) {
                    bad(p, "Only captains and the leader can set home.");
                    return;
                }
                if (claimAt(p.getLocation()) != t) {
                    bad(p, "Home must be inside your team's land.");
                    return;
                }
                t.home = p.getLocation();
                teamMsg(t, p.getName() + " set the team home.");
                save();
            }
            case "home", "hq" -> {
                if (t == null || t.home == null) {
                    bad(p, "Your team has no home. &f/f sethome &cinside your land.");
                    return;
                }
                if (tagged(p)) {
                    bad(p, "You can't go home while combat tagged.");
                    return;
                }
                if (halfTagged(t)) {
                    bad(p, "Half your team online is in combat. Nobody can warp home until that ends.");
                    return;
                }
                if (!inMap(p.getLocation())) {
                    bad(p, "Join the HCF map first: &f/hcf join&c.");
                    return;
                }
                Team here = claimAt(p.getLocation());
                if (here != null && here != t) {
                    bad(p, "You can't go home from another team's land. Use &f/f stuck&c.");
                    return;
                }
                if (hasPvpTimer(p) && false) return;
                warmup(p, inSafezone(p.getLocation()) ? 0 : inDimension(p.getLocation()) ? getConfig().getInt("home-warmup-dimension-seconds", 30) : homeWarmup, t.home, "your team home"); // O61
            }
            case "stuck" -> {
                if (!inMap(p.getLocation()) || claimAt(p.getLocation()) == null || claimAt(p.getLocation()) == t) {
                    bad(p, "You're not stuck in another team's land.");
                    return;
                }
                Location safe = nearestOutside(p.getLocation());
                if (safe == null) {
                    bad(p, "Couldn't find a safe spot. Ask staff.");
                    return;
                }
                warmup(p, stuckWarmup, safe, "the nearest free land");
            }
            case "chat", "c" -> {
                if (t == null) {
                    bad(p, "You're not on a team.");
                    return;
                }
                if (!teamChat.remove(u)) {
                    teamChat.add(u);
                    msg(p, "Team chat &aon&7.");
                } else msg(p, "Team chat &coff&7.");
            }
            case "promote", "demote" -> {
                if (t == null || !t.leader.equals(u) || a.length < 2) {
                    bad(p, "Usage: /f " + sub + " <player> (leader only).");
                    return;
                }
                UUID target = memberByName(t, a[1]);
                if (target == null || target.equals(u)) {
                    bad(p, "Not a member.");
                    return;
                }
                t.members.put(target, sub.equals("promote") ? Team.Role.CAPTAIN : Team.Role.MEMBER);
                teamMsg(t, a[1] + " is now a " + (sub.equals("promote") ? "captain" : "member") + ".");
                save();
            }
            case "leader" -> {
                if (t == null || !t.leader.equals(u) || a.length < 2) {
                    bad(p, "Usage: /f leader <player> (leader only).");
                    return;
                }
                UUID target = memberByName(t, a[1]);
                if (target == null || target.equals(u)) {
                    bad(p, "Not a member.");
                    return;
                }
                t.members.put(u, Team.Role.CAPTAIN);
                t.members.put(target, Team.Role.LEADER);
                t.leader = target;
                teamMsg(t, a[1] + " is the new leader.");
                save();
            }
            case "rename" -> {
                if (t == null || !t.leader.equals(u) || a.length < 2 || !NAME.matcher(a[1]).matches() || byName(a[1]) != null) {
                    bad(p, "Usage: /f rename <new name> (leader only, unused name).");
                    return;
                }
                String old = t.name;
                t.name = a[1];
                hcfCast(c("&7Team &c" + old + " &7is now &c" + t.name + "&7."));
                save();
            }
            case "map" -> map(p);
            case "raidlog", "rl" -> raidLog.command(p, a);
            case "top" -> extras.top(p);
            case "quests", "quest", "q" -> quests.show(p);
            case "focus" -> extras.focusCommand(p, a);
            case "rally" -> additions.rallyCommand(p, a);
            case "menu", "gui" -> guide51.teamMenu(p);
            default -> help(p);
        }
    }

    private UUID memberByName(Team t, String name) {
        for (UUID m : t.members.keySet()) if (name.equalsIgnoreCase(Bukkit.getOfflinePlayer(m).getName())) return m;
        return null;
    }

    /** The team each player last left and when, so ex-teammates can't farm kills or bounties off each other for a day. */
    private final Map<UUID, Object[]> leftTeam = new HashMap<>();

    void noteLeft(UUID u, Team t) {
        leftTeam.put(u, new Object[]{t.id, System.currentTimeMillis()});
        if (raidLog != null) raidLog.noteLeft(u, t);
    }

    /** Are these two on the same team now, or were they in the last 24 hours? */
    boolean recentMates(UUID a, UUID b) {
        Team ta = team(a), tb = team(b);
        if (ta != null && ta == tb) return true;
        String la = recentLeft(a), lb = recentLeft(b);
        return la != null && (tb != null && la.equals(tb.id) || la.equals(lb)) || lb != null && ta != null && lb.equals(ta.id);
    }

    private String recentLeft(UUID u) {
        Object[] l = leftTeam.get(u);
        return l != null && System.currentTimeMillis() - (long) l[1] < 24 * 3_600_000L ? (String) l[0] : null;
    }

    void disband(Team t) {
        for (UUID m : t.members.keySet()) {
            noteLeft(m, t);
            playerTeam.remove(m);
            teamChat.remove(m);
        }
        teams.remove(t.id);
        save();
    }

    private void listOrWho(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            s.sendMessage(c("&4&m          &r &c&lᴛᴇᴀᴍꜱ &7(" + teams.size() + ") &4&m          "));
            teams.values().stream().sorted(Comparator.comparingLong(t -> -onlineCount(t))).limit(15).forEach(t ->
                    s.sendMessage(c(" " + (t.raidable() ? "&4" : "&c") + t.name + " &7" + onlineCount(t) + "/" + t.members.size()
                            + " online &8| &7DTR &f" + dtr(t.dtr))
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/f who " + t.name))));
            return;
        }
        Team t;
        if (a.length < 2) t = s instanceof Player p ? team(p) : null;
        else {
            t = byName(a[1]);
            if (t == null) {
                Player o = Bukkit.getPlayerExact(a[1]);
                if (o != null) t = team(o);
                else {
                    OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(a[1]);
                    if (op != null) t = team(op.getUniqueId());
                }
            }
        }
        if (t == null) {
            bad(s, "No such team.");
            return;
        }
        s.sendMessage(c("&4&m        &r &c&l" + t.name + " &7[" + onlineCount(t) + "/" + t.members.size() + "] &4&m        "));
        s.sendMessage(c(" &7Leader: &f" + Bukkit.getOfflinePlayer(t.leader).getName()));
        List<String> caps = new ArrayList<>(), mem = new ArrayList<>();
        for (Map.Entry<UUID, Team.Role> m : t.members.entrySet()) {
            if (m.getValue() == Team.Role.LEADER) continue;
            OfflinePlayer op = Bukkit.getOfflinePlayer(m.getKey());
            String n = (op.isOnline() ? "&a" : "&7") + op.getName();
            (m.getValue() == Team.Role.CAPTAIN ? caps : mem).add(n);
        }
        if (!caps.isEmpty()) s.sendMessage(c(" &7Captains: " + String.join("&7, ", caps)));
        if (!mem.isEmpty()) s.sendMessage(c(" &7Members: " + String.join("&7, ", mem)));
        long freeze = Math.max(0, t.regenAt - System.currentTimeMillis());
        s.sendMessage(c(" &7DTR: " + (t.raidable() ? "&4" : "&a") + dtr(t.dtr) + " &7/ " + dtr(maxDtr(t))
                + (t.raidable() ? " &4&lRAIDABLE" : "") + (freeze > 60_000 ? " &8(frozen " + time(freeze / 1000) + ")" : "")));
        s.sendMessage(c(" &7Home: &f" + (t.home == null ? "none" : t.home.getBlockX() + ", " + t.home.getBlockZ())
                + " &8| &7Land: &f" + t.claimedBlocks() + " blocks &8| &7Kills: &f" + t.kills));
    }

    long onlineCount(Team t) {
        return t.members.keySet().stream().filter(u -> Bukkit.getPlayer(u) != null).count();
    }

    private Location nearestOutside(Location l) {
        for (int r = 1; r < 200; r++)
            for (int[] d : new int[][]{{r, 0}, {-r, 0}, {0, r}, {0, -r}}) {
                int x = l.getBlockX() + d[0], z = l.getBlockZ() + d[1];
                if (claimAt(x, z) == null) {
                    int y = l.getWorld().getHighestBlockYAt(x, z) + 1;
                    return new Location(l.getWorld(), x + 0.5, y, z + 0.5);
                }
            }
        return null;
    }

    private void map(Player p) {
        if (!inMap(p.getLocation())) {
            bad(p, "Only on the HCF map.");
            return;
        }
        int cx = p.getLocation().getBlockX() >> 4, cz = p.getLocation().getBlockZ() >> 4;
        float yaw = (p.getLocation().getYaw() % 360 + 360) % 360;
        String[] dirs = {"South", "South-West", "West", "North-West", "North", "North-East", "East", "South-East"};
        String facing = dirs[Math.round(yaw / 45f) % 8];
        Map<Team, String> keys = new LinkedHashMap<>();
        boolean spawnSeen = false, warSeen = false, roadSeen = false, wildSeen = false;
        p.sendMessage(c("&8&m                    &r &6< &lMap &6> &8&m                    "));
        p.sendMessage(c("&6Facing &e→ &f" + facing + " &7(world: &f" + p.getWorld().getName() + " &8|| &7chunk: &f" + cx + ", " + cz + "&7)"));
        // a small compass beside the top three rows, with the way you face lit up
        String n = facing.startsWith("North") ? "&c&lN" : "&7N", s = facing.startsWith("South") ? "&c&lS" : "&7S";
        String w = facing.endsWith("West") ? "&c&lW" : "&7W", ea = facing.endsWith("East") ? "&c&lE" : "&7E";
        String[] compass = {"   &8\\ " + n + " &8/", "   " + w + " &f&l+ " + ea, "   &8/ " + s + " &8\\"};
        for (int dz = -4; dz <= 4; dz++) {
            StringBuilder row = new StringBuilder();
            for (int dx = -9; dx <= 9; dx++) {
                int x = (cx + dx) * 16 + 8, z = (cz + dz) * 16 + 8;
                if (dx == 0 && dz == 0) {
                    row.append("&f&l+&r");
                    continue;
                }
                Location l = new Location(p.getWorld(), x, 64, z);
                Team t = claimAt(x, z);
                if (t != null) {
                    String col = t == team(p) ? "&a" : t.raidable() ? "&4" : "&e";
                    keys.putIfAbsent(t, col);
                    row.append(col).append('#');
                } else if (inSafezone(l)) {
                    spawnSeen = true;
                    row.append("&2#");
                } else if (Math.abs(x) <= warzoneRadius && Math.abs(z) <= warzoneRadius) {
                    warSeen = true;
                    row.append("&c#");
                } else if (shaper.onRoad(x, z)) {
                    roadSeen = true;
                    row.append("&6#");
                } else {
                    wildSeen = true;
                    row.append("&7#");
                }
            }
            int ci = dz + 4;
            if (ci < 3) row.append(compass[ci]);
            p.sendMessage(c(row.toString()));
        }
        StringBuilder key = new StringBuilder("&6Key:");
        if (spawnSeen) key.append(" &2# Spawn");
        if (warSeen) key.append(" &c# Warzone");
        if (roadSeen) key.append(" &6# Road");
        if (wildSeen) key.append(" &7# Wilderness");
        keys.forEach((t, col) -> key.append(" ").append(col).append("# ").append(t.name).append(t == team(p) ? " &7(you)" : t.raidable() ? " &7(raidable)" : ""));
        p.sendMessage(c(key.toString()));
    }
    private void pvpCommand(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) return;
        if (a.length > 0 && a[0].equalsIgnoreCase("enable")) {
            if (!hasPvpTimer(p)) {
                bad(p, "You don't have a PvP timer.");
                return;
            }
            pvpTimer.remove(p.getUniqueId());
            msg(p, "PvP timer removed. Good luck.");
        } else msg(p, hasPvpTimer(p) ? "PvP timer: &a" + time(pvpTimer.get(p.getUniqueId())) + " &7(&f/pvp enable &7to drop it)" : "You have no PvP timer.");
    }

    private void sotwCommand(CommandSender s, String[] a) {
        if (a.length >= 1 && a[0].equalsIgnoreCase("enable") && s instanceof Player p) {
            if (!sotw()) bad(p, "SOTW isn't running.");
            else if (!(a.length > 1 && a[1].equalsIgnoreCase("confirm"))) bad(p, "This turns your SOTW protection off until the map ends SOTW: anyone else who did the same can hit you. Type &f/sotw enable confirm&c.");
            else if (!sotwOptOut.add(p.getUniqueId())) msg(p, "Your SOTW protection is already off.");
            else {
                msg(p, "&cSOTW protection off. &7You can fight others who did &f/sotw enable &7too.");
                p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.8f, 1f);
            }
            return;
        }
        if (!staff(s)) {
            msg(s, sotw() ? "SOTW ends in &a" + time((sotwEnd - System.currentTimeMillis()) / 1000) + "&7." + (s instanceof Player p && sotwOptOut.contains(p.getUniqueId()) ? " &cYour protection is off." : " &f/sotw enable &7to fight early.")
                    : seasons != null && seasons.secsUntil("sotw-schedule") > 0 ? "SOTW starts in &a" + time(seasons.secsUntil("sotw-schedule")) + "&7." : "SOTW isn't running.");
            return;
        }
        if (a.length >= 1 && a[0].equalsIgnoreCase("start")) {
            int min = a.length > 1 ? Integer.parseInt(a[1]) : 60;
            sotwEnd = System.currentTimeMillis() + min * 60_000L;
            sotwOptOut.clear();
            hcfCast(c("&a&lSOTW &7has started! PvP is off on the HCF map for &f" + min + " minutes&7."));
                discord(":sunrise: SOTW has started on the HCF map. PvP is off for " + min + " minutes.");
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1f);
        } else if (a.length >= 1 && a[0].equalsIgnoreCase("end")) {
            sotwEnd = 0;
            hcfCast(c("&a&lSOTW &7is over. &cPvP is on!"));
        } else bad(s, "Usage: /sotw start [minutes] | /sotw end | /sotw enable");
        save();
    }

    private void hcfCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "join" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("join") || sub.equals("play")) {
            if (s instanceof Player p) join(p);
            return;
        }
        if (sub.equals("help") || !staff(s)) {
            if (s instanceof Player pl && sub.equals("help")) guide.open(pl, "main");
            else help(s);
            return;
        }
        switch (sub) {
            case "revive" -> {
                if (a.length < 2) {
                    bad(s, "Usage: /hcf revive <player>");
                    return;
                }
                OfflinePlayer o = Bukkit.getOfflinePlayer(a[1]);
                deathban.remove(o.getUniqueId());
                msg(s, a[1] + " was revived.");
                save();
            }
            case "setdtr" -> {
                Team t = a.length < 3 ? null : byName(a[1]);
                if (t == null) {
                    bad(s, "Usage: /hcf setdtr <team> <dtr>");
                    return;
                }
                t.dtr = Double.parseDouble(a[2]);
                msg(s, t.name + " DTR set to " + dtr(t.dtr) + ".");
                save();
            }
            case "disband" -> {
                Team t = a.length < 2 ? null : byName(a[1]);
                if (t == null) {
                    bad(s, "Usage: /hcf disband <team>");
                    return;
                }
                disband(t);
                msg(s, "Disbanded " + t.name + ".");
            }
            case "reload" -> {
                loadSettings();
                setupWorld();
                msg(s, "Config reloaded.");
            }
            case "buildspawn" -> {
                if (!pasteSpawn(s)) buildSpawn(s);
            }
            case "flatten" -> {
                int r = a.length > 1 ? Integer.parseInt(a[1]) : getConfig().getInt("spawn-flatten-radius", 210);
                int py = getConfig().getInt("spawn-paste-y", 85);
                String file = getConfig().getString("spawn-schematic", "spawn.schematic");
                World w = world();
                msg(s, "Flattening around spawn (radius " + r + ")...");
                Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                    String res = SpawnPaste.flatten(this, w, file, 0, py, 0, r, borderRadius);
                    Bukkit.getScheduler().runTask(this, () -> {
                        if (res == null) bad(s, "Flatten failed, see console.");
                        else msg(s, res);
                        getLogger().info(res == null ? "Flatten failed." : res);
                    });
                });
            }
            case "buildevents" -> conquest.buildPads(s);
            case "roadmarkers", "oremountain", "endportals" -> guide51.builds.command(s, a);
            case "store" -> storePerks.staffCommand(s, a);
            case "eotwfinale" -> guide51.plus.status(s);
            case "totem" -> { // /hcf totem here: the Totem goes up where you stand next time
                if (!(s instanceof Player p)) {
                    bad(s, "In game only.");
                    break;
                }
                if (!staff(p)) {
                    bad(p, "Staff only.");
                    break;
                }
                if (a.length < 2 || !a[1].equalsIgnoreCase("here")) {
                    msg(p, "Totem spot: &f" + getConfig().getString("guide51.totem.at", "150 -150") + "&7. &f/hcf totem here &7moves it to where you stand. Start: &f/events start totem|minitotem");
                    break;
                }
                String why = guide51 != null && guide51.events != null ? guide51.events.totemProblem(p.getLocation()) : null;
                if (why != null) {
                    bad(p, why);
                    break;
                }
                getConfig().set("guide51.totem.at", p.getLocation().getBlockX() + " " + p.getLocation().getBlockZ());
                saveConfig();
                msg(p, "The Totem will go up at &f" + p.getLocation().getBlockX() + ", " + p.getLocation().getBlockZ() + "&7.");
            }
            case "teamsize" -> community.setTeamSize(s, a);
            case "selftest" -> new SelfTest(this).run(s);
            case "lag" -> alerts.lag(s);
            case "comeback" -> { // test the X54 comeback bonus: /hcf comeback <player> <days away>
                OfflinePlayer o = a.length < 3 ? null : Bukkit.getOfflinePlayerIfCached(a[1]);
                if (o == null) {
                    bad(s, "Usage: /hcf comeback <player> <days> (then they rejoin)");
                    return;
                }
                comeback.backdate(o.getUniqueId().toString(), Integer.parseInt(a[2]));
                msg(s, o.getName() + " now counts as last seen " + a[2] + " days ago.");
            }
            case "savebox", "pastepatch" -> {
                if (s instanceof Player pl && !pl.isOp()) EvadeHCF.bad(s, "Owner or console only.");
                else if (a[0].equalsIgnoreCase("savebox")) WorldTools.savebox(this, s, a);
                else WorldTools.pastepatch(this, s, a);
            }
            case "spawnmap" -> SpawnMap.scan(this, s);
            case "roadscan" -> shaper.roadScan(s, a.length > 1 ? Integer.parseInt(a[1]) : 20);
            case "roadends" -> shaper.roadEnds(s);
            case "islands" -> islands.command(s, a);
            case "spawntowers", "campfires", "glowstone", "grinders", "spawnring" -> builds.command(s, a[0].toLowerCase(Locale.ROOT), a);
            case "warts", "wartfarms" -> netherWarts.command(s, a);
            case "netheroutposts", "noutposts" -> netherOutposts.command(s, a);
            case "spawndecor" -> {
                if (spawnDecor == null) spawnDecor = new SpawnDecor(this);
                spawnDecor.command(s, a);
            }
            case "wildcover" -> {
                if (wildCover == null) wildCover = new WildCover(this);
                wildCover.command(s, a);
            }
            case "roadedges" -> shaper.roadEdges(s);
            case "eventsites" -> eventSites.rebuildAll(s);
            case "recolor", "recolour" -> Palette.sweep(this, s);
            case "roadmid" -> shaper.roadMid(s);
            case "rebuildkeeps" -> eventSites.rebuildKeeps(s);
            case "evenevents" -> eventSites.evenRoadEvents(s);
            case "repave" -> polish.repave(s);
            case "solidstairs" -> polish.solidStairs(s);
            case "levelground" -> polish.levelGround(s);
            case "conqueststairs" -> eventSites.rebuildStairs(s);
            case "citadelpad" -> community.evenCitadelPad(s);
            case "roadprofile" -> roadWork.profile(s);
            case "nobedrock" -> roadWork.noBedrock(s);
            case "roadlamps" -> roadWork.lamps(s);
            case "roadjoin" -> roadWork.roadJoin(s);
            case "roadjoin2" -> roadWork.roadJoin2(s);
            case "greenscan" -> roadWork.greenScan(s);
            case "tophist" -> roadWork.topHist(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]));
            case "floorpave" -> {
                Set<Material> extra = new HashSet<>();
                for (int i = 5; i < a.length; i++) { Material mm = Material.matchMaterial(a[i]); if (mm != null) extra.add(mm); }
                roadWork.floorFix(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), extra);
            }
            case "hallfloor" -> roadWork.hallFloor(s, a.length > 1 ? Integer.parseInt(a[1]) : 22);
            case "eventgrass" -> roadWork.eventGrass(s);
            case "drywild" -> {
                if (a.length > 1 && a[1].equals("status")) msg(s, shaper.dryStatus());
                else if (a.length > 1 && a[1].equals("stop")) shaper.dryStop(s);
                else shaper.dryStart(s, a.length > 1 && a[1].equals("resume"));
            }
            case "blockmap" -> {
                if (a.length < 5) {
                    bad(s, "/hcf blockmap <x1> <z1> <x2> <z2>");
                    return;
                }
                polish.blockMap(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), a.length > 5 ? Integer.parseInt(a[5]) : Integer.MIN_VALUE);
            }
            case "floorfix" -> polish.floorFix(s);
            case "scatter" -> polish.scatter(s, a.length > 1 ? Integer.parseInt(a[1]) : 260);
            case "tidyevents" -> polish.tidyEvents(s);
            case "skyscan" -> polish.skyScan(s, a.length > 1 ? Integer.parseInt(a[1]) : 130);
            case "cleartree" -> {
                if (a.length < 4) {
                    bad(s, "/hcf cleartree <x> <y> <z> [radius]");
                    return;
                }
                polish.clearTree(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), a.length > 4 ? Integer.parseInt(a[4]) : 5);
            }
            case "clearbox" -> {
                if (a.length < 7) {
                    bad(s, "/hcf clearbox <x1> <y1> <z1> <x2> <y2> <z2>");
                    return;
                }
                polish.clearBox(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5]), Integer.parseInt(a[6]));
            }
            case "deathban" -> {
                int mins = Integer.parseInt(a[1]);
                getConfig().set("deathban-minutes", mins);
                saveConfig();
                deathbanMin = mins;
                msg(s, "Deathban length set to " + mins + " minutes.");
            }
            case "roadoffset" -> {
                getConfig().set("events.road-offset", Integer.parseInt(a[1]));
                saveConfig();
                msg(s, "Road offset set to " + a[1] + ". Run /hcf eventsites to rebuild Conquest on it.");
            }
            case "fillholes" -> shaper.fillHoles(s);
            case "clearmobs" -> msg(s, "Removed " + clearWildMobs() + " wild hostile mobs.");
            case "movestair" -> {
                int dd = getConfig().getInt("event-pads.distance", 200);
                eventSites.moveStair(s, a.length > 2 ? Integer.parseInt(a[1]) : dd, a.length > 2 ? Integer.parseInt(a[2]) : dd);
                Palette.sweep(this, s);
            }
            case "roadrows" -> {
                if (a.length < 4) {
                    bad(s, "Usage: /hcf roadrows <north|east|south|west> <from> <to>");
                    return;
                }
                msg(s, "Road rows: " + shaper.roadRows(a[1].toLowerCase(Locale.ROOT), Integer.parseInt(a[2]), Integer.parseInt(a[3])) + " blocks changed.");
            }
            case "tiles" -> {
                World w = Bukkit.getWorld(a.length > 1 ? a[1] : "kitpvp");
                if (w == null) { bad(s, "No such world."); break; }
                Map<String, Integer> byType = new TreeMap<>(), hidden = new TreeMap<>();
                StringBuilder sb = new StringBuilder();
                int total = 0;
                for (org.bukkit.Chunk ch : w.getLoadedChunks())
                    for (org.bukkit.block.BlockState st : ch.getTileEntities()) {
                        total++;
                        String t = st.getType().name();
                        byType.merge(t, 1, Integer::sum);
                        org.bukkit.block.Block b = st.getBlock();
                        boolean enclosed = true;
                        for (org.bukkit.block.BlockFace f : new org.bukkit.block.BlockFace[]{org.bukkit.block.BlockFace.UP, org.bukkit.block.BlockFace.DOWN, org.bukkit.block.BlockFace.NORTH,
                                org.bukkit.block.BlockFace.SOUTH, org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST})
                            if (!b.getRelative(f).getType().isOccluding()) { enclosed = false; break; }
                        if (enclosed) { hidden.merge(t, 1, Integer::sum); sb.append("hidden ").append(t).append(' ').append(b.getX()).append(' ').append(b.getY()).append(' ').append(b.getZ()).append('\n'); }
                    }
                StringBuilder out = new StringBuilder("world " + w.getName() + " loaded chunks " + w.getLoadedChunks().length + " tiles " + total + "\n");
                byType.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).forEach(en -> out.append(en.getKey()).append(' ').append(en.getValue()).append(" hidden ").append(hidden.getOrDefault(en.getKey(), 0)).append('\n'));
                out.append(sb);
                try {
                    java.nio.file.Files.writeString(new File(getDataFolder(), "tiles-" + w.getName() + ".txt").toPath(), out);
                } catch (Exception ex) { bad(s, "Write failed: " + ex); }
                msg(s, "Tiles in " + w.getName() + ": " + total + ". Written to tiles-" + w.getName() + ".txt");
            }
            case "schedule", "events" -> extras.schedule(s);
            case "newplayers", "retention" -> {
                if (staff(s)) newPlayers.report(s);
            }
            case "meteor" -> plus.meteor(s);
            case "treasure" -> plus.treasure(s);
            case "colormap" -> {
                if (a.length < 5) bad(s, "Usage: /hcf colormap <x1> <z1> <x2> <z2> [world] [step] [maxY]");
                else if (a.length >= 6) {
                    World cw = Bukkit.getWorld(a[5]);
                    if (cw == null) bad(s, "No world " + a[5]);
                    else shaper.colorMap(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), cw, a.length > 6 ? Integer.parseInt(a[6]) : 1, a.length > 7 ? Integer.parseInt(a[7]) : Integer.MAX_VALUE);
                } else shaper.colorMap(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]));
            }
            case "surfacemap" -> {
                if (a.length < 5) {
                    bad(s, "Usage: /hcf surfacemap <x1> <z1> <x2> <z2>");
                    return;
                }
                shaper.surfaceMap(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]));
            }
            case "roadcopy" -> {
                if (a.length < 3) {
                    bad(s, "Usage: /hcf roadcopy <from> <to> [roads=east,south,west] [height=30]");
                    return;
                }
                List<String> rs = a.length > 3 ? List.of(a[3].toLowerCase(Locale.ROOT).split(",")) : List.of("east", "south", "west");
                shaper.roadCopy(s, Integer.parseInt(a[1]), Integer.parseInt(a[2]), rs, a.length > 4 ? Integer.parseInt(a[4]) : 30);
            }
            case "plains" -> {
                String sub2 = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
                if (sub2.equals("start")) shaper.plainsStart(s, false);
                else if (sub2.equals("resume")) shaper.plainsStart(s, true);
                else if (sub2.equals("warzone")) shaper.plainsStart(s, a.length > 2 && a[2].equalsIgnoreCase("resume"), true);
                else if (sub2.equals("stop")) shaper.plainsStop(s);
                else msg(s, shaper.plainsStatus());
            }
            case "cleararms" -> {
                int inner = a.length > 1 ? Integer.parseInt(a[1]) : 100, outer = a.length > 2 ? Integer.parseInt(a[2]) : 160;
                int floor = a.length > 3 ? Integer.parseInt(a[3]) : 64;
                World w = world();
                msg(s, "Clearing the outer spawn sections...");
                Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                    String res = SpawnPaste.clearArms(this, w, inner, outer, floor, borderRadius,
                            com.sk89q.worldedit.world.block.BlockTypes.COBBLESTONE.getDefaultState());
                    Bukkit.getScheduler().runTask(this, () -> {
                        if (res == null) bad(s, "Clearing failed, see console.");
                        else msg(s, res);
                        getLogger().info(res == null ? "Clear arms failed." : res);
                    });
                });
            }
            case "npcs" -> {
                guide.spawnNpcs();
                msg(s, "Spawn NPCs placed.");
            }
            case "info" -> msg(s, teams.size() + " teams, " + deathban.values().stream().filter(v -> v > System.currentTimeMillis()).count()
                    + " deathbanned, map '" + worldName + "' spawn r" + spawnRadius + " warzone r" + warzoneRadius + " border r" + borderRadius
                    + ", SOTW " + (sotw() ? "on" : "off") + ".");
            default -> help(s);
        }
    }

    // ================================================================ storage

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Team t : teams.values()) {
            String b = "teams." + t.id + ".";
            y.set(b + "name", t.name);
            y.set(b + "leader", t.leader.toString());
            for (Map.Entry<UUID, Team.Role> m : t.members.entrySet()) y.set(b + "members." + m.getKey(), m.getValue().name());
            y.set(b + "claims", t.claims.stream().map(Team.Claim::toString).collect(Collectors.toList()));
            y.set(b + "home", t.home);
            y.set(b + "dtr", t.dtr);
            y.set(b + "regenAt", t.regenAt);
            y.set(b + "kills", t.kills);
            y.set(b + "created", t.created);
        }
        long now = System.currentTimeMillis();
        deathban.forEach((u, v) -> {
            if (v > now) y.set("deathban." + u, v);
        });
        pvpTimer.forEach((u, v) -> {
            if (v > 0) y.set("pvptimer." + u, v);
        });
        y.set("pvpdone", pvpDone.stream().map(UUID::toString).collect(Collectors.toList()));
        y.set("sotwEnd", sotwEnd);
        if (spawnY != Integer.MIN_VALUE) y.set("spawnY", spawnY);
        if (!Double.isNaN(spawnFeet)) {
            y.set("spawnFeet", spawnFeet);
            y.set("spawnX", spawnX);
            y.set("spawnZ", spawnZ);
        }
        koth.save(y);
        conquest.save(y);
        guide.save(y);
        extras.save(y);
        if (shop != null) shop.save(y);
        if (spawnExtras != null) spawnExtras.save(y);
        if (community != null) community.save(y);
        if (spawnShops != null) spawnShops.save(y);
        if (progress != null) progress.save(y);
        if (eventsPlus != null) eventsPlus.save(y);
        if (districts != null) districts.save(y);
        y.set("eotw", eotw);
        if (loadFailed || !enabledOk) {
            if (!enabledOk && !loadFailed) getLogger().warning("Not saving data.yml: the plugin didn't finish starting, so some data isn't loaded.");
            getLogger().severe("Not saving data.yml: it failed to load at startup, so saving now would wipe it. Fix the file and restart.");
            return;
        }
        try {
            getDataFolder().mkdirs();
            File tmp = new File(getDataFolder(), "data.yml.tmp"), bak = new File(getDataFolder(), "data.yml.bak");
            y.save(tmp);
            // a backup at most every 30 minutes, so a bad save can always be rolled back
            if (!loadedFromBak && dataFile.exists() && (!bak.exists() || System.currentTimeMillis() - bak.lastModified() > 1_800_000L))
                java.nio.file.Files.copy(dataFile.toPath(), bak.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            try {
                java.nio.file.Files.move(tmp.toPath(), dataFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                java.nio.file.Files.move(tmp.toPath(), dataFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ex) {
            getLogger().warning("Couldn't save data.yml: " + ex);
        }
    }

    private boolean loadFailed, loadedFromBak, enabledOk;

    private void load() {
        if (!dataFile.exists()) return;
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(dataFile);
        } catch (Exception ex) {
            getLogger().severe("data.yml is broken (" + ex + "). Trying data.yml.bak.");
            try {
                y = new YamlConfiguration();
                y.load(new File(getDataFolder(), "data.yml.bak"));
                loadedFromBak = true;
            } catch (Exception ex2) {
                getLogger().severe("data.yml.bak failed too (" + ex2 + "). Saving is OFF so nothing gets overwritten.");
                loadFailed = true;
                return;
            }
        }
        ConfigurationSection ts = y.getConfigurationSection("teams");
        if (ts != null) for (String id : ts.getKeys(false)) try {
            ConfigurationSection s = ts.getConfigurationSection(id);
            Team t = new Team(id, s.getString("name"), UUID.fromString(s.getString("leader")));
            t.members.clear();
            ConfigurationSection ms = s.getConfigurationSection("members");
            if (ms != null) for (String k : ms.getKeys(false)) {
                UUID u = UUID.fromString(k);
                t.members.put(u, Team.Role.valueOf(ms.getString(k)));
                playerTeam.put(u, id);
            }
            for (String cl : s.getStringList("claims")) t.claims.add(Team.Claim.parse(cl));
            t.home = s.getLocation("home");
            t.dtr = s.getDouble("dtr");
            t.regenAt = s.getLong("regenAt");
            t.kills = s.getInt("kills");
            t.created = s.getLong("created", 0);
            teams.put(id, t);
        } catch (Exception ex) {
            getLogger().severe("Skipped a broken team entry " + id + " in data.yml: " + ex + ". It is kept in data-broken-teams.yml.");
            try {
                File bt = new File(getDataFolder(), "data-broken-teams.yml");
                YamlConfiguration b = bt.exists() ? YamlConfiguration.loadConfiguration(bt) : new YamlConfiguration();
                b.set(id, ts.get(id));
                b.save(bt);
            } catch (Exception ignored) {
            }
        }
        ConfigurationSection db = y.getConfigurationSection("deathban");
        if (db != null) for (String k : db.getKeys(false)) deathban.put(UUID.fromString(k), db.getLong(k));
        ConfigurationSection pt = y.getConfigurationSection("pvptimer");
        if (pt != null) for (String k : pt.getKeys(false)) pvpTimer.put(UUID.fromString(k), pt.getInt(k));
        for (String k : y.getStringList("pvpdone")) pvpDone.add(UUID.fromString(k));
        sotwEnd = y.getLong("sotwEnd");
        if (y.contains("spawnY")) spawnY = y.getInt("spawnY");
        if (y.contains("spawnFeet")) {
            spawnFeet = y.getDouble("spawnFeet");
            spawnX = y.getDouble("spawnX");
            spawnZ = y.getDouble("spawnZ");
        }
        eotw = y.getBoolean("eotw", false);
        this.pendingKoth = y;
    }

    YamlConfiguration pendingKoth;
}