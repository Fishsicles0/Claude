package com.evaderaid.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * EvadeGuard: Evade Network's own anti-cheat, made to run NEXT TO Matrix.
 * <p>
 * Matrix stays in charge of stopping cheats (setbacks, cancelling). EvadeGuard only watches: it gives staff a
 * second opinion with clear, plain-English alerts and one-click buttons, keeps a flag log, reads Matrix's own alerts
 * into the same history, and queues ban waves. Because it never moves a player or changes knockback, the two
 * can't fight each other.
 */
public final class EvadeGuard extends JavaPlugin implements TabCompleter {
    private final Map<UUID, PData> data = new ConcurrentHashMap<>();
    network.evade.EvadeAC review;
    Alerts alerts;
    Checks checks;
    private PacketHook packets;
    Ghost ghost;
    Freeze freeze;
    Deep deep;
    Kit kit;
    Proto proto;
    Sight sight;
    Stone stone;
    Motion motion;
    Pvp pvp;
    Rules rules;
    Acts acts;
    Scan scan;
    Extra extra;
    Panel panel;
    CombatAI ai;
    StaffHQ hq;
    private MatrixBridge matrix;
    GrimBridge grim;
    Spectate spectate;
    private File waveFile;
    private YamlConfiguration wave;
    private volatile boolean lagging;

    private static final List<String> CHECKS = List.of("reach", "aim", "multiaura", "wallhit", "criticals", "clicks", "speed", "fly",
            "groundspoof", "velocity", "timer", "fastbreak", "nuker", "fastplace", "scaffold", "cheststeal", "ghost",
            "triggerbot", "aimassist", "kbverify", "hitbox", "jumpreset", "wtap", "autopot", "inventorymove", "autototem", "baitore",
            "keepsprint", "omnisprint", "noclose", "placewhiledig", "webspeed", "fakelag", "clientspoof", "misscooldown", "killaura", "superkb",
            "step", "jesus", "phase", "noslow", "invalidsprint", "fastuse", "blockreach", "autoblock", "badpackets",
            "aimsnap", "fastladder", "aiaura", "aitrigger", "aiassist",
            // 1.8.0 protocol rules (ideas from Grim, Hawk, Arctic, TruthfulAC; our own code)
            "noswing", "aimdup", "aimwrap", "blockaim", "aimgrid",
            // 1.8.3
            "hover",
            // 1.9.0 client view + StoneAC ideas (ideas from CultAC, Shard, Artemis, MX, StoneAC; our own code)
            "aimtrack", "autorespawn", "autoarmor", "autofish",
            // 2.0.0 movement prediction (the method Grim made famous; our own code)
            "motion", "gravity",
            // 3.0.0 rule book, elytra flight, join scan (ideas from Grim, Vulcan, TotemGuard, CultAC, NoCheatPlus, CheckHacks; our own code)
            "multimove", "slotswap", "crash", "spoof", "multibreak", "elytra", "vehicle", "airplace", "badface", "pingspoof", "slowtimer", "nojumpdelay", "packetorder", "crystalaura", "clientscan",
            // 3.1.0 every open anti-cheat gone through again (ideas from CultAC, LightningGrim, Grim, FLARE and TruthfulAC; our own code)
            "screenact", "anchoraura", "surround", "faststab");

    static final java.util.Set<String> LAG_SENSITIVE = java.util.Set.of("reach", "aim", "hitbox", "wallhit", "multiaura", "criticals",
            "velocity", "kbverify", "triggerbot", "aimassist", "clicks", "jumpreset", "wtap", "keepsprint", "autopot", "blockreach",
            "fastuse", "autoblock", "ghost", "step", "noslow",
            // 1.6.0: timer is a packet-rate check, so a connection that stalls and then bursts must not count
            "timer", "aimsnap", "inventorymove", "fastladder",
            // 1.7.0 combat AI: a stalling connection bends the aim timing it reads
            "aiaura", "aitrigger", "aiassist",
            // 1.8.1: these time block breaks, places and chest clicks by when their packets ARRIVE. After a stall the
            // delayed packets land together, so a fair player looked like Nuker / Fast Break (and lost the block).
            "nuker", "fastbreak", "fastplace", "cheststeal");

    // ================================================================ 1.6.0 config snapshot
    // Bukkit's FileConfiguration is a plain LinkedHashMap tree: reading it on the Netty thread while the main thread
    // edits it (Panel, /guard reload) is a data race. Hot paths read through this cache instead. It is filled from the
    // main thread where possible and cleared on every reload/save, so edits still apply at once.
    private final Map<String, Object> cfgCache = new ConcurrentHashMap<>();
    private volatile long serverSpikeAt;
    private long lastTickNs;

    double cd(String path, double def) {
        Object v = cfgCache.get(path);
        if (v instanceof Double x) return x;
        double r = getConfig().getDouble(path, def);
        cfgCache.put(path, r);
        return r;
    }

    long cl(String path, long def) {
        Object v = cfgCache.get(path);
        if (v instanceof Long x) return x;
        long r = getConfig().getLong(path, def);
        cfgCache.put(path, r);
        return r;
    }

    int ci(String path, int def) {
        Object v = cfgCache.get(path);
        if (v instanceof Integer x) return x;
        int r = getConfig().getInt(path, def);
        cfgCache.put(path, r);
        return r;
    }

    volatile boolean sightOn = true, motionOn = true;

    boolean cb(String path, boolean def) {
        Object v = cfgCache.get(path);
        if (v instanceof Boolean x) return x;
        boolean r = getConfig().getBoolean(path, def);
        cfgCache.put(path, r);
        return r;
    }

    String cs(String path, String def) {
        Object v = cfgCache.get(path);
        if (v instanceof String x) return x;
        String r = getConfig().getString(path, def);
        if (r == null) r = def == null ? "" : def;
        cfgCache.put(path, r);
        return r;
    }

    /** A string list as a lower-case set (1.6.0: bedrock.skip and exempt.* are matched case-insensitively). */
    @SuppressWarnings("unchecked")
    java.util.Set<String> cset(String path) {
        Object v = cfgCache.get("set:" + path);
        if (v instanceof java.util.Set<?> x) return (java.util.Set<String>) x;
        java.util.Set<String> r = new java.util.HashSet<>();
        for (String s : getConfig().getStringList(path)) if (s != null) r.add(s.trim().toLowerCase(Locale.ROOT));
        r = java.util.Set.copyOf(r);
        cfgCache.put("set:" + path, r);
        return r;
    }

    /** A read-only copy of a config section, safe to read on the network thread (1.6.0; Kit/Pvp packet checks). */
    org.bukkit.configuration.ConfigurationSection section(String path) {
        Object v = cfgCache.get("sec:" + path);
        if (v instanceof org.bukkit.configuration.ConfigurationSection x) return x;
        YamlConfiguration copy = new YamlConfiguration();
        var src = getConfig().getConfigurationSection(path);
        if (src != null) for (String k : src.getKeys(true)) if (!src.isConfigurationSection(k)) copy.set(k, src.get(k));
        cfgCache.put("sec:" + path, copy);
        return copy;
    }

    /** Why a settings file can't be read (a typo, or half a file after a crash), or null if it is fine or not there. */
    private static String broken(File f) {
        if (!f.isFile()) return null;
        try {
            new YamlConfiguration().load(f);
            return null;
        } catch (IOException e) {
            return null; // can't be opened right now: not the file's fault, leave it alone
        } catch (org.bukkit.configuration.InvalidConfigurationException e) {
            String m = String.valueOf(e.getMessage()).replaceAll("\\s+", " ");
            return m.length() > 160 ? m.substring(0, 160) + "..." : m;
        }
    }

    /**
     * 3.1.0: one typo in config.yml used to replace the whole file with the defaults at the next start, and a broken
     * evadeac.yml switched the review engine off. The unreadable file is kept next to it now, and staff are told.
     */
    private void setAside(File f) {
        String why = broken(f);
        if (why == null) return;
        File to = new File(f.getParentFile(), f.getName() + ".broken-" + System.currentTimeMillis() / 1000);
        if (f.renameTo(to)) getLogger().severe(f.getName() + " can't be read, so EvadeAC starts with a fresh one. Yours is kept as " + to.getName() + ": fix the line below, rename it back and restart. " + why);
        else getLogger().severe(f.getName() + " can't be read and couldn't be set aside: " + why);
    }

    /** Drops the snapshot; called after every reload and save (so Panel edits apply at once). */
    void configChanged() {
        cfgCache.clear();
        PData.BUFFER_DECAY_MS = Math.max(1000L, getConfig().getLong("buffers.decay-seconds", 40) * 1000L);
        PData.BUFFER_FORGET_MS = Math.max(1000L, getConfig().getLong("buffers.forget-seconds", 20) * 1000L);
        // warm the hot keys on the main thread
        for (String ch : CHECKS) cb("checks." + ch + ".enabled", true);
        cset("bedrock.skip");
        cset("matrix.words");
        for (String ch : CHECKS) section("checks." + ch);
        // asked for every single packet: plain fields, no map lookup (3.1.0)
        sightOn = cb("sight.enabled", true);
        motionOn = cb("checks.motion.enabled", true) || cb("checks.gravity.enabled", true);
        cs("matrix.contains", "matrix");
        cb("matrix.any-logger", false);
        cl("lag.grace-ms", 2000);
        ci("lag.max-ping", 400);
    }

    @Override
    public void reloadConfig() {
        super.reloadConfig();
        configChanged();
    }

    @Override
    public void saveConfig() {
        super.saveConfig();
        configChanged();
    }

    /** True for a moment after the server itself hitched (one tick took far longer than 50 ms). */
    boolean serverSpike(long now) {
        return now - serverSpikeAt < cl("lag.server-grace-ms", 2000);
    }

    /** Lag on the player's side: a stalled connection, a high ping, or a recent ping spike. */
    boolean laggy(PData d, long now) {
        int max = ci("lag.max-ping", 400);
        return d.unstable(now, cl("lag.grace-ms", 2000)) || d.ping > max || d.pingMax > max;
    }

    @Override
    public void onEnable() {
        for (String f : List.of("config.yml", "evadeac.yml", "evadeac-cases.yml", "wave.yml", "staffhq/staff.yml", "ai/labels.yml")) setAside(new File(getDataFolder(), f));
        migrateFrom012();
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        upgradeConfig();
        upgradeConfig141();
        upgradeConfig143();
        upgradeConfig150();
        upgradeConfig160();
        upgradeConfig170();
        upgradeConfig180();
        upgradeConfig181();
        upgradeConfig183();
        upgradeConfig190();
        upgradeConfig200();
        upgradeConfig300();
        upgradeConfig310();
        saveConfig();
        configChanged();
        // 3.3.0: ViaBackwards' own switch for anti-cheats: the player's game answers our pings, not ViaBackwards for it
        if (getConfig().getBoolean("older-clients.real-pings", true)) System.setProperty("com.viaversion.handlePingsAsInvAcknowledgements", "true");
        alerts = new Alerts(this);
        checks = new Checks(this);
        // 1.0.0: John's EvadeAC review engine runs inside this plugin; its flags join the same alert stream
        try {
            review = new network.evade.EvadeAC(this, (p, check, detail) -> {
                PData d = data(p);
                if (d != null) alerts.external(d, "EvadeAC " + check, detail);
            });
            review.ownHit = this::ownHit;
            review.ownPlace = this::ownPlace;
            review.onEnable();
            var ac = getCommand("evadeac");
            if (ac != null) {
                ac.setExecutor(review);
                ac.setTabCompleter(review);
            }
        } catch (Throwable t) {
            review = null;
            getLogger().warning("EvadeAC review engine failed to start: " + t);
        }
        getServer().getPluginManager().registerEvents(new Doors(this), this);
        getServer().getPluginManager().registerEvents(checks, this);
        extra = new Extra(this);
        getServer().getPluginManager().registerEvents(extra, this);
        deep = new Deep(this);
        getServer().getPluginManager().registerEvents(deep, this);
        freeze = new Freeze(this);
        ai = new CombatAI(this);
        getServer().getPluginManager().registerEvents(ai, this);
        hq = new StaffHQ(this);
        stone = new Stone(this);
        getServer().getPluginManager().registerEvents(stone, this);
        spectate = new Spectate(this);
        getServer().getPluginManager().registerEvents(spectate, this);
        getServer().getPluginManager().registerEvents(hq, this);
        var shq = getCommand("staffhq");
        if (shq != null) {
            shq.setExecutor(hq);
            shq.setTabCompleter(hq);
        }
        panel = new Panel(this);
        getServer().getPluginManager().registerEvents(panel, this);
        getServer().getPluginManager().registerEvents(freeze, this);
        waveFile = new File(getDataFolder(), "wave.yml");
        wave = YamlConfiguration.loadConfiguration(waveFile);
        for (Player p : Bukkit.getOnlinePlayers()) add(p);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 1L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, alerts::decay, 400L, 400L);
        Bukkit.getScheduler().runTaskTimer(this, checks::stillHoverTick, 40L, 1L); // 1.8.3 // 1.6.0: every 20 s, a third of the per-minute decay
        hooks();
        var cmd = getCommand("guard");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        getLogger().info("EvadeAC " + getPluginMeta().getVersion() + " on: " + CHECKS.size() + " EvadeGuard checks + " + (review != null ? "4 EvadeAC review checks" : "no review engine") + ", " + modeText() + " (never bans by itself), packetevents "
                + (packets != null ? "on" : "off") + ", Matrix console bridge " + (matrix != null ? "on" : "off") + ".");
    }

    /** 1.0.0: EvadeAC 0.1.2 kept its settings in plugins/EvadeAC/config.yml. That file is now the EvadeGuard
     *  config, so an old 0.1.2 file is moved to evadeac.yml (John's settings kept) before anything reads it. */
    private void migrateFrom012() {
        File old = new File(getDataFolder(), "config.yml"), ac = new File(getDataFolder(), "evadeac.yml");
        if (!old.exists() || ac.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(old);
        if (!y.isConfigurationSection("profiles") || y.isConfigurationSection("checks.reach")) return;
        if (old.renameTo(ac)) {
            getLogger().info("Moved the EvadeAC 0.1.2 config.yml to evadeac.yml (settings kept).");
            YamlConfiguration n = YamlConfiguration.loadConfiguration(ac);
            Map<String, String> live = Map.of("world", "hcf", "world_nether", "hcf", "world_the_end", "hcf", "kitpvp", "kitpvp", "lobby", "kitpvp");
            boolean added = false;
            for (var e : live.entrySet())
                if (!n.contains("worlds." + e.getKey()) && n.isConfigurationSection("profiles." + e.getValue())) {
                    n.set("worlds." + e.getKey(), e.getValue());
                    added = true;
                }
            try {
                if (added) n.save(ac);
            } catch (java.io.IOException ex) {
                getLogger().warning("evadeac.yml: " + ex.getMessage());
            }
        }
        else getLogger().warning("Couldn't move the old EvadeAC 0.1.2 config.yml; move it to evadeac.yml by hand.");
    }

    /** 1.6.0: packetevents enabling after us (late load or a plugin manager reload) now hooks in instead of staying off. */
    void onPluginEnable(org.bukkit.event.server.PluginEnableEvent e) {
        if (e.getPlugin() == this) return;
        String n = e.getPlugin().getName();
        if (n.equalsIgnoreCase("packetevents") && packets == null) {
            getLogger().info("packetevents enabled after EvadeAC; hooking in now.");
            hookPackets();
        } else if (n.equalsIgnoreCase("ViaVersion") || n.equalsIgnoreCase("floodgate")) Compat.reset();
    }

    private void hooks() {
        hookPackets();
        if (packets == null)
            getLogger().warning("packetevents is not installed (or failed): click timing, timer, ghost and kill-aura order checks are off, "
                    + "and client versions come only from ViaVersion (unknown versions are treated as 1.8 for the 1.8-sensitive checks).");
        hookMatrix();
        grim = GrimBridge.attach(this);
    }

    private void hookMatrix() {
        // 1.6.0: only when Matrix is actually installed (the bridge used to read every console line regardless)
        if (getConfig().getBoolean("matrix.read-console", true) && Bukkit.getPluginManager().getPlugin("Matrix") != null) {
            try {
                matrix = MatrixBridge.attach(this);
            } catch (Throwable t) {
                matrix = null;
                getLogger().warning("Matrix console bridge failed: " + t);
            }
        }
    }

    PacketHook packetHook() {
        return packets;
    }

    private void hookPackets() {
        if (Bukkit.getPluginManager().isPluginEnabled("packetevents") && packets == null) {
            try {
                kit = new Kit(this);
                getServer().getPluginManager().registerEvents(kit, this);
                proto = new Proto(this);
                sight = new Sight(this);
                motion = new Motion(this);
                getServer().getPluginManager().registerEvents(motion, this);
                pvp = new Pvp(this);
                getServer().getPluginManager().registerEvents(pvp, this);
                acts = new Acts(this); // before the rule book: it tells the player's own blocks from a plugin's
                getServer().getPluginManager().registerEvents(acts, this);
                rules = new Rules(this);
                getServer().getPluginManager().registerEvents(rules, this);
                scan = new Scan(this);
                packets = PacketHook.register(this);
                sight.start();
                if (getConfig().getBoolean("ghost.enabled", true)) ghost = Ghost.register(this);
            } catch (Throwable t) {
                getLogger().warning("packetevents hook failed (click timing and timer check off): " + t);
            }
        }
    }

    @Override
    public void onDisable() {
        if (panel != null) panel.closeAll();
        if (hq != null) {
            hq.menu.closeAll();
            hq.disable();
        }
        if (freeze != null) freeze.clear();
        if (review != null) review.onDisable();
        if (ghost != null) ghost.unregister();
        if (packets != null) packets.unregister();
        if (matrix != null) matrix.detach();
        if (grim != null) grim.detach();
        if (sight != null) sight.stop();
        if (spectate != null) spectate.stopAll();
        Bukkit.getScheduler().cancelTasks(this); // 1.6.0: stop the async log writer before the final flush
        if (alerts != null) alerts.flush();
    }

    // ================================================================ player data

    PData data(Player p) {
        return data.get(p.getUniqueId());
    }

    PData data(UUID id) {
        return data.get(id);
    }

    /** Safe from the network thread. */
    PData dataAsync(UUID id) {
        return data.get(id);
    }

    Collection<PData> all() {
        return data.values();
    }

    private void add(Player p) {
        PData d = new PData(p.getUniqueId(), p.getName());
        d.joinAt = System.currentTimeMillis();
        d.lastAirAt = d.joinAt;
        d.bedrock = Compat.bedrock(p.getUniqueId(), p.getName(), getConfig().getString("bedrock.name-prefix", ""));
        d.bypass = p.hasPermission("evadeguard.bypass");
        data.put(p.getUniqueId(), d);
        if (sight != null) sight.join(p);
        clientVersion(d);
        if (!d.versionKnown) Bukkit.getScheduler().runTaskLater(this, () -> clientVersion(d), 20L);
    }

    /** 1.6.0: the ViaVersion API tells us the client version even without packetevents (and before its first packet). */
    void clientVersion(PData d) {
        if (d.versionKnown) return;
        int pv = Compat.viaProtocol(d.id);
        if (pv <= 0) return;
        d.legacyClient = pv < Compat.PROTOCOL_1_9;
        d.pre117 = pv < 755;
        d.itemMove = pv >= 755 && pv < 767; // 1.17 to 1.20.6
        if ("?".equals(d.clientVersion)) d.clientVersion = d.legacyClient ? (pv <= 5 ? "1.7" : "1.8") : "protocol " + pv;
        d.versionKnown = true;
    }

    void onJoin(PlayerJoinEvent e) {
        add(e.getPlayer());
        if (scan != null) scan.join(e.getPlayer());
    }

    void onQuit(PlayerQuitEvent e) {
        data.remove(e.getPlayer().getUniqueId());
        alerts.muted.remove(e.getPlayer().getUniqueId());
        alerts.forget(e.getPlayer().getUniqueId());
        if (ghost != null) ghost.forget(e.getPlayer().getUniqueId());
        if (deep != null) deep.forget(e.getPlayer().getUniqueId());
        if (proto != null) proto.quit(e.getPlayer().getUniqueId());
        if (sight != null) sight.quit(e.getPlayer());
        if (stone != null) stone.forget(e.getPlayer().getUniqueId());
        if (motion != null) motion.quit(e.getPlayer().getUniqueId());
        if (rules != null) rules.quit(e.getPlayer().getUniqueId());
        if (acts != null) acts.quit(e.getPlayer().getUniqueId());
        if (scan != null) scan.quit(e.getPlayer().getUniqueId());
    }

    private int tickNo;

    private void tick() {
        lagging = Bukkit.getTPS()[0] < cd("lag.min-tps", 17.5);
        long now = System.currentTimeMillis();
        // 1.6.0: a single long tick (GC pause, chunk load, a heavy plugin) makes every client's packets pile up and
        // arrive at once. The 1-minute TPS average doesn't see that, so checks pause for lag.server-grace-ms after one.
        long ns = System.nanoTime();
        if (lastTickNs != 0 && (ns - lastTickNs) / 1_000_000L > cl("lag.server-spike-ms", 150)) serverSpikeAt = now;
        lastTickNs = ns;
        boolean slow = ++tickNo % 20 == 0;
        if (tickNo % 1200 == 0) {
            java.util.function.Predicate<UUID> gone = id -> Bukkit.getPlayer(id) == null;
            if (acts != null) acts.prune(gone);
            if (rules != null) rules.prune(gone);
            if (proto != null) proto.prune(gone);
            if (motion != null) motion.prune(gone);
            if (sight != null) sight.prune(gone);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = data(p);
            if (d == null) continue;
            d.ping = p.getPing();
            d.pingHist[d.pingHistPos] = d.ping;
            d.pingHistPos = (d.pingHistPos + 1) % d.pingHist.length; // last 5 s
            if (slow || d.ping > d.pingMax) {
                int mx = 0;
                for (int v : d.pingHist) mx = Math.max(mx, v);
                d.pingMax = mx;
            }
            d.inVehicle = p.isInsideVehicle();
            if (sight != null) sight.cache(p, d);
            if (motion != null) motion.tick(p, d);
            if (p.isRiptiding()) d.riptideAt = now;
            d.creativeOrSpectator = p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR;
            if (slow) {
                d.bypass = p.hasPermission("evadeguard.bypass");
                if (!d.versionKnown) clientVersion(d);
            }
            checks.tick(p, d, now);
        }
    }

    // ================================================================ 3.0.0 join scan command

    private void scanCmd(CommandSender s, String[] a) {
        if (scan == null) {
            msg(s, "The join scan needs packetevents.");
            return;
        }
        if (a.length < 2) {
            if (Bukkit.getOnlinePlayers().isEmpty()) msg(s, "Nobody online.");
            for (Player p : Bukkit.getOnlinePlayers()) msg(s, "&f" + p.getName() + "&7: " + scan.summary(p.getUniqueId()));
            return;
        }
        Player p = Bukkit.getPlayerExact(a[1]);
        if (p == null) {
            msg(s, a[1] + " isn't online.");
            return;
        }
        String why = scan.start(p, 0);
        msg(s, why != null ? "Not scanned: " + why : "Asked " + p.getName() + "'s client which mods it has...");
        if (why == null) Bukkit.getScheduler().runTaskLater(this, () -> msg(s, "&f" + p.getName() + "&7: " + scan.summary(p.getUniqueId())), 40L);
    }

    // ================================================================ who gets checked

    static boolean staff(CommandSender s) {
        return s.hasPermission("evadeguard.staff") || s.hasPermission("evadehcf.admin");
    }

    boolean lagging() {
        return lagging;
    }

    boolean packetsOn() {
        return packets != null;
    }

    boolean matrixOn() {
        return matrix != null;
    }

    org.bukkit.configuration.ConfigurationSection waveQueue() {
        return wave.getConfigurationSection("queue");
    }

    int waveSize() {
        var q = waveQueue();
        return q == null ? 0 : q.getKeys(false).size();
    }

    /**
     * 1.4.0: old configs keep their old values, so the lenient pre-1.4 defaults are moved to the new ones once
     * (only where the value is still the old default, so staff changes stay).
     */
    private void upgradeConfig() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 2) return;
        if (c.getDouble("checks.reach.margin", 0.2) == 0.35) c.set("checks.reach.margin", 0.2);
        for (String k : new String[]{"reach", "aim", "wallhit"})
            if (!c.getBoolean("checks." + k + ".cancel", true)) c.set("checks." + k + ".cancel", true);
        c.set("config-rev", 2);
        getLogger().info("Config moved to 1.4.0 defaults: reach margin 0.2, impossible hits are blocked.");
    }

    /** 1.4.1: aim and hitbox can't drop hits any more; aim, hitbox and ghost stop freezing (live false alarms Dec 16). */
    private void upgradeConfig141() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 3) return;
        c.set("checks.aim.cancel", false);
        c.set("checks.hitbox.cancel", false);
        if (c.getDouble("checks.aim.cancel-angle", 100) < 100) c.set("checks.aim.cancel-angle", 100);
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("freeze.except"));
        for (String k : new String[]{"aim", "hitbox", "ghost", "keepsprint", "kbverify", "velocity"}) if (!ex.contains(k)) ex.add(k);
        c.set("freeze.except", ex);
        c.set("config-rev", 3);
        getLogger().info("Config moved to 1.4.1: aim/hitbox no longer drop hits; aim, hitbox, ghost, keep sprint and velocity alert without freezing.");
    }

    /**
     * 1.4.3: Bedrock players come in through Geyser. Touch players tap the target (no crosshair), Geyser rebuilds
     * rotations, inventory clicks and sprint states, so every check built on aim, tick timing or inventory timing
     * can misfire on them. They skip those; reach, multi aura, wall hits, nuker, fast place and bait ores still run.
     */
    private void upgradeConfig143() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 4) return;
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        for (String k : BEDROCK_SKIP) if (!sk.contains(k)) sk.add(k);
        c.set("bedrock.skip", sk);
        c.set("config-rev", 4);
        getLogger().info("Config moved to 1.4.3: Bedrock (Geyser) players skip the aim, timing and inventory-timing checks.");
    }

    /** 1.5.0: smart freeze, softer cancel margin, new checks skip Bedrock where they'd misread Geyser. */
    private void upgradeConfig150() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 5) return;
        if (c.getDouble("checks.reach.cancel-margin", 0.5) == 0.3) c.set("checks.reach.cancel-margin", 0.5);
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        for (String k : new String[]{"step", "jesus", "phase", "noslow", "invalidsprint", "fastuse", "autoblock"}) if (!sk.contains(k)) sk.add(k);
        c.set("bedrock.skip", sk);
        c.set("freeze.mode", "smart");
        c.set("config-rev", 5);
        getLogger().info("Config moved to 1.5.0: smart freezes (proof or several checks agreeing), lag-aware combat checks.");
    }

    /**
     * 1.6.0: never set players back by default (the plugin's promise), ask Fish before punishing a logout, and mark the
     * new checks as alert-only. Only values still at the old default are changed, so staff edits stay.
     */
    private void upgradeConfig160() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 6) return;
        for (String k : new String[]{"speed", "fly"})
            if ("auto".equalsIgnoreCase(c.getString("checks." + k + ".setback", "auto"))) c.set("checks." + k + ".setback", false);
        if (c.getBoolean("freeze.logout.kill", true)
                && "ban {player} 1d EvadeAC: logged out while frozen ({check})".equals(c.getString("freeze.logout.command"))) {
            c.set("freeze.logout.kill", false);
            c.set("freeze.logout.command", "");
            getLogger().warning("1.6.0: logging out while frozen no longer kills or bans by default. To turn it back on set "
                    + "freeze.logout.kill: true and freeze.logout.command in config.yml (only a normal disconnect counts now).");
        }
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("freeze.except"));
        for (String k : new String[]{"aimsnap", "fastladder"}) if (!ex.contains(k)) ex.add(k);
        c.set("freeze.except", ex);
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        for (String k : new String[]{"aimsnap", "fastladder"}) if (!sk.contains(k)) sk.add(k);
        c.set("bedrock.skip", sk);
        c.set("config-rev", 6);
        getLogger().info("Config moved to 1.6.0: no setbacks, decaying buffers, lag spike pauses, aim snap + fast ladder (alert only).");
    }

    /**
     * 1.7.0: the combat AI (aiaura, aitrigger, aiassist) and Staff HQ. The AI checks ship alert-only: never freeze,
     * never cancel, skipped for Bedrock. Only adds to lists; staff edits stay.
     */
    private void upgradeConfig170() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 7) return;
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("freeze.except"));
        for (String k : new String[]{"aiaura", "aitrigger", "aiassist"}) if (!ex.contains(k)) ex.add(k);
        c.set("freeze.except", ex);
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        for (String k : new String[]{"aiaura", "aitrigger", "aiassist"}) if (!sk.contains(k)) sk.add(k);
        c.set("bedrock.skip", sk);
        for (String k : new String[]{"aiaura", "aitrigger", "aiassist"}) {
            if (!c.contains("checks." + k + ".cancel")) c.set("checks." + k + ".cancel", false);
            if (!c.contains("checks." + k + ".alert-vl")) c.set("checks." + k + ".alert-vl", 1);
        }
        c.set("config-rev", 7);
        getLogger().info("Config moved to 1.7.0: combat AI (kill aura, trigger bot, aim assist) on, alert only; Staff HQ on.");
    }

    /** 1.8.0: the protocol rules ship alert-only like the AI: never freeze, never cancel, skipped for Bedrock. */
    private void upgradeConfig180() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 8) return;
        String[] neu = {"noswing", "aimdup", "aimwrap", "blockaim", "aimgrid"};
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("freeze.except"));
        for (String k : neu) if (!ex.contains(k)) ex.add(k);
        c.set("freeze.except", ex);
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        for (String k : neu) if (!sk.contains(k)) sk.add(k);
        c.set("bedrock.skip", sk);
        for (String k : neu) {
            if (!c.contains("checks." + k + ".cancel")) c.set("checks." + k + ".cancel", false);
            if (!c.contains("checks." + k + ".alert-vl")) c.set("checks." + k + ".alert-vl", 1);
        }
        c.set("config-rev", 8);
        getLogger().info("Config moved to 1.8.0: protocol rules (no swing, duplicate look, yaw wrap, block aim, aim grid) on, alert only.");
    }

    /**
     * 1.8.1: a player exempt from the Trigger Bot check (an auto clicker the server allows) is also exempt from the
     * Combat AI's trigger-bot net, which reads the same clicks.
     */
    private void upgradeConfig181() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 9) return;
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("exempt.aitrigger"));
        for (String n : c.getStringList("exempt.triggerbot")) if (!ex.contains(n)) ex.add(n);
        c.set("exempt.aitrigger", ex);
        c.set("config-rev", 9);
        getLogger().info("Config moved to 1.8.1: players exempt from the trigger-bot check are exempt from its AI twin too; ghost parking on.");
    }

    /**
     * 1.8.3: the new Hover check (still in mid-air) ships alert-only: no freeze, no cancel, skipped for Bedrock.
     * Fast Use is switched off: on 1.21 the server itself times eating, drinking and bows, so it can't catch anything.
     */
    private void upgradeConfig183() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 10) return;
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("freeze.except"));
        if (!ex.contains("hover")) ex.add("hover");
        c.set("freeze.except", ex);
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        if (!sk.contains("hover")) sk.add("hover");
        c.set("bedrock.skip", sk);
        if (!c.contains("checks.hover.cancel")) c.set("checks.hover.cancel", false);
        if (!c.contains("checks.hover.alert-vl")) c.set("checks.hover.alert-vl", 2);
        c.set("checks.fastuse.enabled", false);
        c.set("config-rev", 10);
        getLogger().info("Config moved to 1.8.3: Hover check (alert only); Fast Use off (the server already times eating and bows).");
    }

    /** 1.9.0: client view (exact reach/hitbox, watch-only aim delay) and the StoneAC ideas, all alert only. */
    private void upgradeConfig190() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 11) return;
        String[] neu = {"aimtrack", "autorespawn", "autoarmor", "autofish"};
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("freeze.except"));
        for (String k : neu) if (!ex.contains(k)) ex.add(k);
        c.set("freeze.except", ex);
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        for (String k : new String[]{"aimtrack", "autoarmor"}) if (!sk.contains(k)) sk.add(k);
        c.set("bedrock.skip", sk);
        for (String k : neu) {
            if (!c.contains("checks." + k + ".cancel")) c.set("checks." + k + ".cancel", false);
            if (!c.contains("checks." + k + ".alert-vl")) c.set("checks." + k + ".alert-vl", 1);
        }
        c.set("config-rev", 11);
        getLogger().info("Config moved to 1.9.0: client view on (exact reach + hitbox), aim delay watch-only, auto respawn/armour/fish on, alert only.");
    }

    /** 2.0.0: movement prediction (motion + gravity) ships alert only: no freeze, no cancel, skipped for Bedrock. */
    private void upgradeConfig200() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 12) return;
        String[] neu = {"motion", "gravity"};
        java.util.List<String> ex = new java.util.ArrayList<>(c.getStringList("freeze.except"));
        for (String k : neu) if (!ex.contains(k)) ex.add(k);
        c.set("freeze.except", ex);
        java.util.List<String> sk = new java.util.ArrayList<>(c.getStringList("bedrock.skip"));
        for (String k : neu) if (!sk.contains(k)) sk.add(k);
        c.set("bedrock.skip", sk);
        for (String k : neu) {
            if (!c.contains("checks." + k + ".cancel")) c.set("checks." + k + ".cancel", false);
            if (!c.contains("checks." + k + ".alert-vl")) c.set("checks." + k + ".alert-vl", 2);
        }
        // No Miss Cooldown was wrong: releasing the mouse button clears the game's miss cooldown (MinecraftClient
        // handleBlockBreaking), so it alerted on fair clickers. Real-client test: ~45 alerts a minute in fair PvP.
        c.set("checks.misscooldown.enabled", false);
        // reach limit 3.05 -> 3.03: real 1.21.11 clients never went past 2.99 in 1,900+ fair hits at up to 250 ms
        if (Math.abs(c.getDouble("checks.reach.exact-tolerance", 0.05) - 0.05) < 1e-9) c.set("checks.reach.exact-tolerance", 0.03);
        c.set("config-rev", 12);
        getLogger().info("Config moved to 2.0.0: movement prediction on (Motion + Gravity), alert only; No Miss Cooldown off (it alerted on fair clickers).");
    }

    /** 3.0.0: the rule book, elytra flight and the join scan ship alert only: no freeze, no cancel, no kick, skipped for Bedrock. */
    private void upgradeConfig300() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 13) return;
        for (String list : new String[]{"freeze.except", "bedrock.skip"}) {
            java.util.List<String> l = new java.util.ArrayList<>(c.getStringList(list));
            for (String k : NEW_300) if (!l.contains(k)) l.add(k);
            c.set(list, l);
        }
        if (c.getInt("checks.groundspoof.alert-vl", 5) == 5) c.set("checks.groundspoof.alert-vl", 2); // the exact rule needs no pile-up
        c.set("scan.action", "alert");
        c.set("config-rev", 13);
        getLogger().info("Config moved to 3.0.0: rule book, elytra flight, vehicles and the join scan are on, alert only.");
    }

    /** 3.1.0: the new checks ship alert only: no freeze, no cancel, skipped for Bedrock. */
    private void upgradeConfig310() {
        var c = getConfig();
        if (c.getInt("config-rev", 0) >= 14) return;
        for (String list : new String[]{"freeze.except", "bedrock.skip"}) {
            java.util.List<String> l = new java.util.ArrayList<>(c.getStringList(list));
            for (String k : NEW_310) if (!l.contains(k)) l.add(k);
            c.set(list, l);
        }
        if (!c.contains("time-zone", true)) c.set("time-zone", "America/New_York"); // what every version before this one used
        c.set("config-rev", 14);
        getLogger().info("Config moved to 3.1.0: container, anchor, surround and spear checks are on, alert only.");
    }

    static final List<String> NEW_310 = List.of("screenact", "anchoraura", "surround", "faststab");

    static final List<String> NEW_300 = List.of("multimove", "slotswap", "crash", "spoof", "multibreak", "elytra", "vehicle", "airplace", "badface", "pingspoof", "slowtimer", "nojumpdelay", "packetorder", "crystalaura", "clientscan");

    static final List<String> BEDROCK_SKIP = List.of("speed", "fly", "groundspoof", "velocity", "clicks", "timer",
            "aim", "hitbox", "ghost", "triggerbot", "aimassist", "criticals", "keepsprint", "omnisprint", "kbverify",
            "jumpreset", "wtap", "autopot", "autototem", "inventorymove", "cheststeal", "noclose", "scaffold",
            "fastbreak", "placewhiledig", "webspeed", "fakelag", "clientspoof", "misscooldown", "killaura", "superkb",
            "step", "jesus", "phase", "noslow", "invalidsprint", "fastuse", "autoblock", "aiaura", "aitrigger", "aiassist",
            "noswing", "aimdup", "aimwrap", "blockaim", "aimgrid", "hover", "aimtrack", "autoarmor", "motion", "gravity",
            "multimove", "slotswap", "crash", "spoof", "multibreak", "elytra", "vehicle", "airplace", "badface", "pingspoof", "slowtimer", "nojumpdelay", "packetorder", "crystalaura", "clientscan",
            "screenact", "anchoraura", "surround", "faststab");

    /** 1.8.4: what the startup and /guard status lines say (it used to claim freezes even when they were off). */
    String modeText() {
        boolean fr = getConfig().getBoolean("freeze.enabled", false) && !"off".equalsIgnoreCase(getConfig().getString("freeze.mode", "smart"));
        int cancels = 0;
        var cs = getConfig().getConfigurationSection("checks");
        if (cs != null) for (String k : cs.getKeys(false)) if (cs.getBoolean(k + ".cancel", false)) cancels++;
        if (!fr && cancels == 0) return "alert-only (no freezes, no cancels)";
        return "alerts" + (fr ? " + " + getConfig().getLong("freeze.seconds", 5) + " s freeze (" + getConfig().getString("freeze.mode", "smart") + ")" : ", no freezes")
                + (cancels > 0 ? ", " + cancels + " check" + (cancels == 1 ? "" : "s") + " cancel impossible actions" : ", no cancels");
    }

    /** 3.1.0: true when the player's own client asked for this hit, break or place (always true without packetevents). */
    boolean ownHit(Player p, org.bukkit.entity.Entity target) {
        return acts == null || acts.ownHit(p.getUniqueId(), target.getEntityId());
    }

    boolean ownBreak(Player p, org.bukkit.block.Block b) {
        return acts == null || acts.ownBreak(p.getUniqueId(), b);
    }

    boolean ownPlace(Player p) {
        return acts == null || acts.ownPlace(p.getUniqueId());
    }

    /** True if this check should not run for this player right now. */
    boolean skip(Player p, PData d, String check) {
        if (!cb("checks." + check + ".enabled", true)) return true;
        long now = System.currentTimeMillis();
        // 1.8.1: d.bypass is refreshed every second on the main thread; asking the permission plugin on every move was
        // the single most called thing in EvadeAC
        if (lagging || serverSpike(now) || d.bypass) return true;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return true;
        if (freeze != null && freeze.isFrozen(d.id)) return true;
        if (LAG_SENSITIVE.contains(check) && laggy(d, now)) return true;
        return common(d, check);
    }

    /** The same rules, for the network thread (no Bukkit calls; bypass and game mode come from the per-tick cache). */
    boolean packetCheck(PData d, String check) {
        if (!cb("checks." + check + ".enabled", true) || lagging) return false;
        long now = System.currentTimeMillis();
        if (serverSpike(now) || d.bypass || d.creativeOrSpectator) return false;
        if (LAG_SENSITIVE.contains(check) && laggy(d, now)) return false;
        return !common(d, check);
    }

    private boolean common(PData d, String check) {
        if (d.exemptUntil > System.currentTimeMillis()) return true;
        if (freeze != null && freeze.isFrozen(d.id)) return true;
        String c = check.toLowerCase(Locale.ROOT);
        if (cset("exempt." + check).contains(d.name.toLowerCase(Locale.ROOT))) return true;
        return d.bedrock && cset("bedrock.skip").contains(c);
    }

    // ================================================================ commands

    private static Component c(String s) {
        return Alerts.c(s);
    }

    private static void msg(CommandSender s, String text) {
        s.sendMessage(c("&c&lGUARD &8» &7" + text));
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String sub = a.length == 0 ? "help" : a[0].toLowerCase(Locale.ROOT);
        boolean admin = s.hasPermission("evadeguard.admin") || s.hasPermission("evadehcf.admin");
        if (sub.equals("external")) { // Matrix punishment commands and the console call this
            if (!(s instanceof org.bukkit.command.ConsoleCommandSender) && !admin) return deny(s);
            if (a.length < 3) {
                msg(s, "Use &f/guard external <player> <source> [detail]");
                return true;
            }
            Player t = Bukkit.getPlayerExact(a[1]);
            PData d = t == null ? null : data(t);
            if (d == null) {
                msg(s, a[1] + " isn't online.");
                return true;
            }
            alerts.external(d, a[2], String.join(" ", Arrays.copyOfRange(a, 3, a.length)));
            return true;
        }
        if (!staff(s)) return deny(s);
        if ((a.length == 0 || sub.equals("menu") || sub.equals("gui")) && s instanceof Player pl) {
            Player target = a.length >= 2 ? Bukkit.getPlayerExact(a[1]) : null;
            if (target != null) panel.player(pl, target.getUniqueId());
            else panel.home(pl);
            return true;
        }
        switch (sub) {
            case "ai" -> aiCmd(s, a, admin);
            case "alerts" -> {
                if (!(s instanceof Player p)) return true;
                boolean off = alerts.muted.add(p.getUniqueId());
                if (!off) alerts.muted.remove(p.getUniqueId());
                msg(s, "Alerts " + (off ? "&cOFF" : "&aON") + "&7.");
            }
            case "info" -> {
                if (a.length < 2) {
                    msg(s, "Use &f/guard info <player>");
                    return true;
                }
                info(s, a[1]);
            }
            case "top" -> top(s);
            case "scan" -> scanCmd(s, a);
            case "motion" -> {
                // 2.0.0: movement prediction stats for one player (or everyone online)
                if (motion == null) { msg(s, "Movement prediction needs packetevents."); return true; }
                int shown = 0;
                for (Player t : Bukkit.getOnlinePlayers()) {
                    if (a.length >= 2 && !t.getName().equalsIgnoreCase(a[1])) continue;
                    String m = motion.summary(t.getUniqueId());
                    msg(s, "&f" + t.getName() + "&7: " + (m == null ? "no moves judged yet" : m));
                    shown++;
                }
                if (shown == 0) msg(s, a.length >= 2 ? a[1] + " isn't online." : "Nobody is online. Use &f/guard motion [player]&7 while players are on.");
            }
            case "status" -> status(s);
            case "debug" -> {
                if (!(s instanceof Player p) || a.length < 2) {
                    msg(s, "Use &f/guard debug <player> &7(again to stop)");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                PData me = data(p);
                if (t == null || me == null) {
                    msg(s, a[1] + " isn't online.");
                    return true;
                }
                boolean on = !(me.debugTo && t.getUniqueId().equals(me.debugTarget));
                me.debugTo = on;
                me.debugTarget = on ? t.getUniqueId() : null;
                msg(s, on ? "Showing every check result for &f" + t.getName() + "&7." : "Debug off.");
            }
            case "exempt" -> {
                if (!admin) return deny(s);
                if (a.length < 3) {
                    msg(s, "Use &f/guard exempt <player> <minutes|off>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                PData d = t == null ? null : data(t);
                if (d == null) {
                    msg(s, a[1] + " isn't online.");
                    return true;
                }
                if (a[2].equalsIgnoreCase("off")) d.exemptUntil = 0;
                else try {
                    d.exemptUntil = System.currentTimeMillis() + Math.max(1, Math.min(1440, Long.parseLong(a[2]))) * 60_000L;
                } catch (NumberFormatException ex) {
                    msg(s, "Minutes must be a number.");
                    return true;
                }
                getLogger().info(s.getName() + " exempted " + t.getName() + " (" + a[2] + ")");
                msg(s, t.getName() + (d.exemptUntil == 0 ? " is checked again." : " isn't checked for " + a[2] + " min."));
            }
            case "wave" -> wave(s, a, admin);
            case "ghost" -> {
                if (ghost == null) {
                    msg(s, "The ghost watcher needs packetevents and ghost.enabled: true.");
                    return true;
                }
                if (a.length < 2) {
                    msg(s, "Ghost watcher: " + ghost.status() + ". &f/guard ghost <player> [seconds|off]");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) {
                    msg(s, "Not online.");
                    return true;
                }
                if (a.length > 2 && a[2].equalsIgnoreCase("off")) {
                    ghost.stop(t);
                    msg(s, "Stopped watching &f" + t.getName() + "&7.");
                    return true;
                }
                long secs = 120;
                try {
                    if (a.length > 2) secs = Math.max(5, Math.min(1800, Long.parseLong(a[2])));
                } catch (NumberFormatException ignored) {
                }
                ghost.stop(t);
                var gh = ghost.start(t, secs * 1000L);
                gh.forced = true;
                msg(s, "A ghost is watching &f" + t.getName() + " &7for " + secs + " s. Any hit on it shows up as &cGhost (kill aura)&7.");
            }
            case "freeze", "unfreeze", "freezes" -> freezeCmd(s, sub, a);
            case "spectate", "spec" -> {
                if (!(s instanceof Player sp)) return true;
                if (a.length < 2) {
                    String r = spectate.stop(sp);
                    msg(s, r != null ? r : "Use &f/guard spectate <player>&7: watch them in spectator mode; run it again with no name to come back.");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) {
                    msg(s, "They're not online.");
                    return true;
                }
                msg(s, spectate.start(sp, t));
            }
            case "lure" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : null;
                if (t == null || ghost == null) {
                    msg(s, "Use &f/guard lure <player> &7(online, packetevents needed). Puts an invisible lure 35° to their side for 2.5 s; aim assist gets pulled onto it.");
                    return true;
                }
                PData td = data(t);
                if (td != null) td.aimWhy = "staff test by " + s.getName();
                msg(s, ghost.lure(t, getConfig().getLong("checks.aimassist.lure-ms", 2500)) != null ? "Lure sent to &f" + t.getName() + "&7. The result shows in &f/guard debug " + t.getName() + "&7, and as an alert if their aim was pulled." : t.getName() + " already has a lure out.");
            }
            case "reload" -> {
                if (!admin) return deny(s);
                for (File f : new File[]{new File(getDataFolder(), "config.yml"), waveFile}) {
                    String why = broken(f);
                    if (why == null) continue;
                    msg(s, "&c" + f.getName() + " has a mistake in it, nothing was changed: &7" + why);
                    return true;
                }
                reloadConfig(); // also refreshes the thread-safe snapshot (configChanged)
                Compat.reset();
                if (matrix != null) {
                    matrix.detach();
                    matrix = null;
                }
                hookMatrix();
                if (packets == null) hookPackets();
                wave = YamlConfiguration.loadConfiguration(waveFile);
                msg(s, "Config reloaded (config.yml + wave.yml).");
            }
            default -> {
                msg(s, "&f/guard &8- &7the EvadeAC control center (menu)");
                msg(s, "&f/guard alerts &8- &7turn your alerts on/off");
                msg(s, "&f/guard info <player> &8- &7their flags and violation levels");
                msg(s, "&f/guard ghost <player> [seconds|off] &8- &7send an invisible watcher after someone");
                msg(s, "&f/guard freeze|unfreeze <player> &8- &7anti-cheat freeze by hand / let them go");
                msg(s, "&f/guard freezes &8- &7the last freezes and what happened");
                msg(s, "&f/guard lure <player> &8- &7test someone for aim assist with an invisible lure");
                msg(s, "&f/guard top &8- &7most flagged players online");
                msg(s, "&f/guard motion [player] &8- &7movement prediction stats (how much was judged, worst error)");
                msg(s, "&f/guard status &8- &7what's on, server lag, flags today");
                msg(s, "&f/guard debug <player> &8- &7watch every check result live");
                if (admin) {
                    msg(s, "&f/guard exempt <player> <minutes|off> &8- &7pause checks for someone");
                    msg(s, "&f/guard wave add|remove|list|run &8- &7ban waves");
                    msg(s, "&f/guard reload");
                }
            }
        }
        return true;
    }

    /** 1.7.0: /guard ai [status|player|label|bench|train|apply|reset] */
    private void aiCmd(CommandSender s, String[] a, boolean admin) {
        String op = a.length < 2 ? "menu" : a[1].toLowerCase(Locale.ROOT);
        switch (op) {
            case "menu" -> {
                if (s instanceof Player p) panel.ai(p);
                else msg(s, "Combat AI " + (ai.on() ? "&aon" : "&coff") + "&7, models: " + ai.modelSource);
            }
            case "status" -> msg(s, "Combat AI " + (ai.on() ? "&aon" : "&coff") + "&7, models &f" + ai.modelSource + "&7, "
                    + ai.recordedFiles() + " recording days, " + (ai.recordedBytes() / 1024) + " KB, " + ai.labels().size() + " labels.");
            case "player" -> {
                Player t = a.length < 3 ? null : Bukkit.getPlayerExact(a[2]);
                CombatAI.State st = t == null ? null : ai.states.get(t.getUniqueId());
                if (st == null || st.last == null) {
                    msg(s, "No fight windows for that player yet.");
                    return;
                }
                msg(s, t.getName() + ": aura &f" + Math.round(st.last[0] * 100) + "% &7trigger &f" + Math.round(st.last[1] * 100)
                        + "% &7assist &f" + Math.round(st.last[2] * 100) + "% &8(" + st.windowsJudged + " windows judged)");
            }
            case "label" -> {
                if (!admin) {
                    deny(s);
                    return;
                }
                if (a.length < 4) {
                    msg(s, "Use &f/guard ai label <player> <legit|killaura|triggerbot|aimassist> [hours back, default 24]");
                    return;
                }
                String lab = a[3].toLowerCase(Locale.ROOT);
                if (!List.of("legit", "killaura", "triggerbot", "aimassist").contains(lab)) {
                    msg(s, "Label must be legit, killaura, triggerbot or aimassist.");
                    return;
                }
                double hours = 24;
                try {
                    if (a.length >= 5) hours = Math.max(0.1, Math.min(24 * 21, Double.parseDouble(a[4])));
                } catch (NumberFormatException ex) {
                    msg(s, "Hours must be a number.");
                    return;
                }
                long now = System.currentTimeMillis();
                try {
                    ai.label(a[2], lab, now - (long) (hours * 3_600_000L), now);
                    msg(s, "Labelled &f" + a[2] + "&7's recorded fights of the last " + f1(hours) + " h as &f" + lab + "&7. Run &f/guard ai bench&7.");
                    getLogger().info(s.getName() + " labelled " + a[2] + " " + lab + " for " + hours + " h");
                } catch (Exception ex) {
                    msg(s, "Couldn't save the label: " + ex.getMessage());
                }
            }
            case "bench" -> {
                msg(s, "Running the benchmark on labelled fights...");
                ai.bench(t -> {
                    for (String line : t.split("\n")) s.sendMessage(line);
                });
            }
            case "train" -> {
                if (!admin) {
                    deny(s);
                    return;
                }
                if (a.length >= 3 && a[2].equalsIgnoreCase("apply")) {
                    msg(s, ai.apply());
                    getLogger().info(s.getName() + " applied retrained combat AI models");
                    return;
                }
                msg(s, "Retraining on labelled fights (this runs off the main thread)...");
                ai.train(t -> {
                    for (String line : t.split("\n")) s.sendMessage(line);
                });
            }
            case "reset" -> {
                if (!admin) {
                    deny(s);
                    return;
                }
                msg(s, ai.reset());
            }
            default -> msg(s, "Use &f/guard ai [status|player <name>|label|bench|train [apply]|reset]");
        }
    }

    private static String f1(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private boolean deny(CommandSender s) {
        msg(s, "&cStaff only.");
        return true;
    }

    private void info(CommandSender s, String name) {
        Player t = Bukkit.getPlayerExact(name);
        PData d = t == null ? null : data(t);
        DateTimeFormatter tf = DateTimeFormatter.ofPattern("MMM d HH:mm").withZone(Alerts.ZONE);
        s.sendMessage(c("&8&m       &r &c&l" + (t != null ? t.getName() : name) + " &7EvadeGuard &8&m       "));
        if (d != null) {
            s.sendMessage(c(" &7Ping &f" + t.getPing() + " ms &8| &7CPS now &f" + d.lastCps + (d.bedrock ? " &8| &bBedrock" : "")
                    + (d.exemptUntil > System.currentTimeMillis() ? " &8| &eexempt" : "")));
            if (d.vl.isEmpty()) s.sendMessage(c(" &aNo active violations."));
            else {
                StringBuilder b = new StringBuilder(" &7Violations: ");
                d.vl.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                        .forEach(en -> b.append("&c").append(Alerts.nice(en.getKey())).append(" &f").append((int) Math.ceil(en.getValue())).append("&8, "));
                s.sendMessage(c(b.substring(0, b.length() - 4)));
            }
            int n = 0;
            List<Alerts.Flag> mine = new ArrayList<>();
            for (Iterator<Alerts.Flag> it = alerts.recent.descendingIterator(); it.hasNext() && n < 8; ) {
                Alerts.Flag f = it.next();
                if (f.id().equals(d.id)) {
                    mine.add(f);
                    n++;
                }
            }
            for (Alerts.Flag f : mine) s.sendMessage(c(" &8" + tf.format(Instant.ofEpochMilli(f.at())) + " &e" + Alerts.nice(f.check()) + " &7" + f.detail()));
        } else {
            // 1.6.0: reading up to 7 log files is disk I/O; do it off the main thread
            boolean queued = wave.contains(waveKey(name));
            Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                List<String> lines = alerts.fromLogs(name, 7, 10);
                Bukkit.getScheduler().runTask(this, () -> {
                    if (lines.isEmpty()) s.sendMessage(c(" &7Offline, and no flags in the last 7 days."));
                    else {
                        s.sendMessage(c(" &7Offline. Last flags (7 days):"));
                        for (String l : lines) s.sendMessage(Component.text(" " + Alerts.clean(l), net.kyori.adventure.text.format.NamedTextColor.DARK_GRAY));
                    }
                    if (queued) s.sendMessage(c(" &4Queued for the next ban wave."));
                });
            });
            return;
        }
        if (wave.contains(waveKey(name))) s.sendMessage(c(" &4Queued for the next ban wave."));
    }

    private void top(CommandSender s) {
        List<PData> l = new ArrayList<>(all());
        l.removeIf(d -> d.vl.isEmpty());
        l.sort(Comparator.comparingDouble((PData d) -> d.vl.values().stream().mapToDouble(Double::doubleValue).sum()).reversed());
        if (l.isEmpty()) {
            msg(s, "Nobody online has any violations.");
            return;
        }
        msg(s, "Most flagged online (click one):");
        for (int i = 0; i < Math.min(10, l.size()); i++) {
            PData d = l.get(i);
            double sum = d.vl.values().stream().mapToDouble(Double::doubleValue).sum();
            String worst = d.vl.entrySet().stream().max(Map.Entry.comparingByValue()).map(en -> Alerts.nice(en.getKey())).orElse("");
            s.sendMessage(c(" &f" + (i + 1) + ". " + d.name + " &c" + (int) Math.ceil(sum) + " &8(mostly " + worst + ")").clickEvent(ClickEvent.runCommand("/guard info " + d.name)));
        }
    }

    private void status(CommandSender s) {
        double tps = Bukkit.getTPS()[0];
        msg(s, "&fEvadeAC " + getPluginMeta().getVersion() + " &7(" + modeText() + "; never bans by itself." + (matrix != null ? " Matrix still stops cheats.)" : ")"));
        StringBuilder on = new StringBuilder(), off = new StringBuilder();
        for (String ch : CHECKS) (getConfig().getBoolean("checks." + ch + ".enabled", true) ? on : off).append(Alerts.nice(ch)).append(", ");
        msg(s, "On: &a" + (on.length() > 0 ? on.substring(0, on.length() - 2) : "none"));
        if (off.length() > 0) msg(s, "Off: &c" + off.substring(0, off.length() - 2));
        msg(s, "packetevents: " + (packets != null ? "&aon &7(click timing + timer)" : "&coff &7(no click timing or timer check)")
                + " &8| &7Matrix bridge: " + (matrix != null ? "&aon" : "&coff") + " &8| &7Grim bridge: " + (grim != null ? "&aon" : "&8off") + " &8| &7Discord: "
                + (getConfig().getString("discord.channel", "").isBlank() ? "&7off" : "&a" + getConfig().getString("discord.channel")));
        msg(s, "TPS &f" + String.format(Locale.ROOT, "%.1f", tps) + (lagging ? " &c(checks paused: server lag)" : " &a(checking)") + " &8| &7flags since restart &f" + alerts.total);
    }

    private void wave(CommandSender s, String[] a, boolean admin) {
        String op = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "list";
        switch (op) {
            case "add" -> {
                if (a.length < 3) {
                    msg(s, "Use &f/guard wave add <player> [reason]");
                    return;
                }
                if (!VALID_NAME.matcher(a[2]).matches()) {
                    msg(s, "That isn't a valid player name.");
                    return;
                }
                OfflinePlayer t = Bukkit.getOfflinePlayerIfCached(a[2]);
                String key = waveKey(a[2]);
                wave.set(key + ".name", t != null && t.getName() != null ? t.getName() : a[2]);
                wave.set(key + ".by", s.getName());
                wave.set(key + ".at", System.currentTimeMillis());
                String reason = a.length > 3 ? Alerts.clean(String.join(" ", Arrays.copyOfRange(a, 3, a.length))) : getConfig().getString("wave.default-reason");
                if (reason != null && reason.length() > 120) reason = reason.substring(0, 120);
                wave.set(key + ".reason", reason);
                saveWave();
                getLogger().info(s.getName() + " queued " + a[2] + " for the ban wave");
                msg(s, a[2] + " is queued for the next wave. Nothing happens to them until the owner runs it.");
            }
            case "remove" -> {
                if (!admin) { // 1.6.0: only admins can take someone off the wave
                    deny(s);
                    return;
                }
                if (a.length < 3) return;
                wave.set(waveKey(a[2]), null);
                saveWave();
                msg(s, a[2] + " taken off the wave.");
            }
            case "run" -> {
                if (!admin) {
                    deny(s);
                    return;
                }
                var q = wave.getConfigurationSection("queue");
                if (q == null || q.getKeys(false).isEmpty()) {
                    msg(s, "The wave is empty.");
                    return;
                }
                if (a.length < 3 || !a[2].equalsIgnoreCase("confirm")) {
                    msg(s, q.getKeys(false).size() + " players will be banned with: &f" + getConfig().getString("wave.command") + "&7. Type &f/guard wave run confirm");
                    return;
                }
                int n = 0;
                for (String k : q.getKeys(false)) {
                    String name = q.getString(k + ".name", k), reason = q.getString(k + ".reason", "Cheating");
                    if (!VALID_NAME.matcher(name).matches()) {
                        getLogger().warning("WAVE: skipped invalid queued name " + Alerts.clean(name));
                        continue;
                    }
                    String line = getConfig().getString("wave.command", "ban {player} 30d {reason}").replace("{player}", name).replace("{reason}", Alerts.clean(reason));
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
                    getLogger().info("WAVE (" + s.getName() + "): " + line);
                    n++;
                }
                wave.set("queue", null);
                wave.set("last-run", System.currentTimeMillis() + " by " + s.getName() + ", " + n + " players");
                saveWave();
                msg(s, "Ban wave done: &f" + n + " &7players.");
            }
            default -> {
                var q = wave.getConfigurationSection("queue");
                if (q == null || q.getKeys(false).isEmpty()) {
                    msg(s, "The wave is empty. &f/guard wave add <player> [reason]");
                    return;
                }
                msg(s, "Queued for the next wave (" + q.getKeys(false).size() + "):");
                for (String k : q.getKeys(false))
                    s.sendMessage(c(" &f" + q.getString(k + ".name", k) + " &8by " + q.getString(k + ".by") + " &7" + q.getString(k + ".reason")));
            }
        }
    }

    /** Minecraft names, plus Floodgate's "." (or other) Bedrock prefix. */
    static final java.util.regex.Pattern VALID_NAME = java.util.regex.Pattern.compile("^[A-Za-z0-9_.*-]{1,32}$");

    /** 1.6.0: a YAML key for a name. "." is Bukkit's path separator, so Floodgate names like ".fish_on_4k" broke the file. */
    static String waveKey(String name) {
        return "queue." + name.toLowerCase(Locale.ROOT).replace(".", "_dot_");
    }

    private void saveWave() {
        try {
            wave.save(waveFile);
        } catch (IOException e) {
            getLogger().warning("Couldn't save wave.yml: " + e.getMessage());
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (!staff(s)) return List.of();
        if (a.length == 1) return filter(List.of("alerts", "info", "top", "status", "debug", "exempt", "wave", "ghost", "freeze", "unfreeze", "freezes", "lure", "spectate", "menu", "reload", "ai"), a[0]);
        if (a.length == 2 && a[0].equalsIgnoreCase("ai")) return filter(List.of("status", "player", "label", "bench", "train", "reset"), a[1]);
        if (a.length == 4 && a[0].equalsIgnoreCase("ai") && a[1].equalsIgnoreCase("label")) return filter(List.of("legit", "killaura", "triggerbot", "aimassist"), a[3]);
        if (a.length == 3 && a[0].equalsIgnoreCase("ai") && a[1].equalsIgnoreCase("train")) return filter(List.of("apply"), a[2]);
        if (a.length == 2 && a[0].equalsIgnoreCase("wave")) return filter(List.of("add", "remove", "list", "run"), a[1]);
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
        return filter(names, a[a.length - 1]);
    }

    private void freezeCmd(CommandSender s, String sub, String[] a) {
        if (sub.equals("freezes")) {
            if (freeze.recent.isEmpty()) {
                msg(s, "No freezes since the restart. Full log: plugins/EvadeAC/freezes.log");
                return;
            }
            var fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
            List<Freeze.Entry> l = new ArrayList<>(freeze.recent);
            for (int i = Math.max(0, l.size() - 10); i < l.size(); i++) {
                var x = l.get(i);
                msg(s, "&8" + java.time.Instant.ofEpochMilli(x.at()).atZone(Alerts.ZONE).format(fmt) + " &f" + x.name() + " &7" + x.check() + " &8- &7" + x.outcome());
            }
            return;
        }
        if (a.length < 2) {
            msg(s, "Use &f/guard " + sub + " <player>");
            return;
        }
        Player t = Bukkit.getPlayerExact(a[1]);
        if (t == null) {
            msg(s, "Not online.");
            return;
        }
        boolean senderAdmin = !(s instanceof Player) || s.hasPermission("evadeguard.admin") || s.hasPermission("evadeac.admin");
        if (sub.equals("freeze") && !senderAdmin && (t.hasPermission("evadeguard.admin") || t.hasPermission("evadeac.admin")
                || t.hasPermission("evadeac.freeze.exempt"))) {
            msg(s, "Only an admin can freeze " + t.getName() + ".");
            return;
        }
        if (sub.equals("unfreeze")) {
            msg(s, freeze.release(t, s.getName()) ? "Let &f" + t.getName() + " &7go." : t.getName() + " isn't frozen.");
            return;
        }
        if (freeze.isFrozen(t.getUniqueId())) {
            msg(s, t.getName() + " is already frozen.");
            return;
        }
        freeze.freeze(t, "manual", "frozen by " + s.getName(), getConfig().getLong("freeze.seconds", 5) * 1000L, s.getName());
    }

    private static List<String> filter(List<String> l, String start) {
        List<String> out = new ArrayList<>();
        for (String x : l) if (x.toLowerCase(Locale.ROOT).startsWith(start.toLowerCase(Locale.ROOT))) out.add(x);
        return out;
    }
}





