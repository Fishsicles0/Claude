package com.evaderaid.guard;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerCommandEvent;

import java.io.File;
import java.io.FileWriter;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Staff HQ (EvadeAC 1.7.0): everything the StaffHQ plugin sends to its paid web dashboard, kept on our own server
 * instead and shown in game (/staffhq). Nothing leaves the server except optional DiscordSRV posts.
 * <ul>
 *   <li>A timeline per player: joins and leaves, chat, commands (passwords and private messages blanked),
 *   punishments, rank changes, reports, anti-cheat alerts, AFK.</li>
 *   <li>Staff team: who is on, who is AFK, time online today and this week, punishments issued.</li>
 *   <li>Every punishment from any source (LibertyBans events, so the /punish menu counts too) and every kick.</li>
 *   <li>Server health: TPS, MSPT, players, staff, a 24 h history.</li>
 *   <li>Block history from CoreProtect (/staffhq inspect), PlaceholderAPI placeholders, a JSON snapshot for a future web page.</li>
 * </ul>
 */
final class StaffHQ implements Listener, CommandExecutor, TabCompleter {
    final EvadeGuard g;
    final File dir, actDir, staffFile;
    static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;
    static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a").withZone(Alerts.ZONE);
    static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MMM d h:mm a").withZone(Alerts.ZONE);

    enum Kind {
        JOIN("&a", "joined"), QUIT("&7", "left"), CHAT("&f", "chat"), CMD("&e", "command"), PUNISH("&c", "punishment"),
        KICK("&6", "kick"), RANK("&d", "rank"), REPORT("&6", "report"), AC("&4", "anti-cheat"), AFK("&8", "afk"), NOTE("&b", "note");
        final String col, word;

        Kind(String col, String word) {
            this.col = col;
            this.word = word;
        }
    }

    record Event(long at, Kind kind, UUID player, String name, String text, String actor) {}

    /** Newest last, per player (players seen since the restart). */
    final Map<UUID, ArrayDeque<Event>> timeline = new ConcurrentHashMap<>();
    final Map<String, UUID> names = new ConcurrentHashMap<>();
    /** The whole server's punishments, kicks, rank changes and reports, newest last. */
    final ArrayDeque<Event> actions = new ArrayDeque<>();
    private final ConcurrentLinkedQueue<String> toWrite = new ConcurrentLinkedQueue<>();
    final Map<UUID, Long> lastActive = new ConcurrentHashMap<>();
    final Set<UUID> afkNow = ConcurrentHashMap.newKeySet();
    final Map<UUID, Long> joinedAt = new ConcurrentHashMap<>();
    /** staff uuid -> day -> {online s, afk s, punishments, commands} */
    YamlConfiguration staff;
    /** {ms, tps, mspt, online, staff, afkStaff} once a minute, 24 h */
    final ArrayDeque<double[]> health = new ArrayDeque<>();
    final Map<UUID, Long> reportCooldown = new ConcurrentHashMap<>();
    private Object lbHook, lpHook, papiHook;
    final StaffMenu menu;

    StaffHQ(EvadeGuard g) {
        this.g = g;
        dir = new File(g.getDataFolder(), "staffhq");
        actDir = new File(dir, "activity");
        actDir.mkdirs();
        staffFile = new File(dir, "staff.yml");
        staff = YamlConfiguration.loadConfiguration(staffFile);
        menu = new StaffMenu(this);
        Bukkit.getPluginManager().registerEvents(menu, g);
        for (Player p : Bukkit.getOnlinePlayers()) {
            joinedAt.put(p.getUniqueId(), System.currentTimeMillis());
            lastActive.put(p.getUniqueId(), System.currentTimeMillis());
            names.put(p.getName().toLowerCase(Locale.ROOT), p.getUniqueId());
        }
        Bukkit.getScheduler().runTaskTimer(g, this::everySecond, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(g, this::everyMinute, 1200L, 1200L);
        Bukkit.getScheduler().runTaskTimerAsynchronously(g, this::writeLog, 60L, 60L);
        // 1.8.1: staffhq.keep-days used to cover only staff.yml; the activity logs (every player's chat and commands)
        // were kept forever. They are deleted after keep-days now, checked at start and every 6 hours.
        long keep = g.getConfig().getLong("staffhq.keep-days", 30);
        Bukkit.getScheduler().runTaskTimerAsynchronously(g, () -> Logs.prune(g, actDir, ".log", g.cl("staffhq.keep-days", keep)), 200L, 6 * 72_000L);
        Bukkit.getScheduler().runTaskLater(g, this::hooks, 40L); // after LibertyBans / LuckPerms / PAPI are up
    }

    boolean on() {
        return g.cb("staffhq.enabled", true);
    }

    private void hooks() {
        var pm = Bukkit.getPluginManager();
        if (pm.isPluginEnabled("LibertyBans"))
            try {
                lbHook = StaffHooks.libertyBans(this);
            } catch (Throwable t) {
                g.getLogger().warning("Staff HQ: LibertyBans hook failed (commands still logged): " + t);
            }
        if (pm.isPluginEnabled("LuckPerms"))
            try {
                lpHook = StaffHooks.luckPerms(this);
            } catch (Throwable t) {
                g.getLogger().warning("Staff HQ: LuckPerms hook failed: " + t);
            }
        if (pm.isPluginEnabled("PlaceholderAPI"))
            try {
                papiHook = StaffHooks.placeholders(this);
            } catch (Throwable t) {
                g.getLogger().warning("Staff HQ: PlaceholderAPI hook failed: " + t);
            }
        g.getLogger().info("Staff HQ on: LibertyBans " + (lbHook != null ? "hooked" : "not hooked") + ", LuckPerms " + (lpHook != null ? "hooked" : "not hooked")
                + ", PlaceholderAPI " + (papiHook != null ? "hooked" : "not hooked") + ", CoreProtect " + (pm.isPluginEnabled("CoreProtect") ? "found" : "not found") + ".");
    }

    void disable() {
        try {
            if (lbHook != null) StaffHooks.unLibertyBans(lbHook);
            if (lpHook != null) StaffHooks.unLuckPerms(lpHook);
            if (papiHook != null) StaffHooks.unPlaceholders(papiHook);
        } catch (Throwable ignored) {
        }
        everyMinuteSave();
        writeLog();
    }

    // ================================================================ who is staff

    boolean isStaff(Player p) {
        if (p.hasPermission("evadeac.staff") || p.hasPermission("evadehcf.admin") || p.hasPermission("evadehcf.staff")) return true;
        for (String gr : g.getConfig().getStringList("staffhq.staff-groups")) if (p.hasPermission("group." + gr.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    // ================================================================ recording

    void add(Kind kind, UUID id, String name, String text, String actor) {
        if (!on()) return;
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(g, () -> add(kind, id, name, text, actor));
            return;
        }
        String clean = Alerts.clean(text);
        Event e = new Event(System.currentTimeMillis(), kind, id, name, clean, actor == null ? "" : actor);
        if (id != null) {
            ArrayDeque<Event> l = timeline.computeIfAbsent(id, k -> new ArrayDeque<>());
            l.addLast(e);
            while (l.size() > g.ci("staffhq.timeline-size", 400)) l.pollFirst();
            if (name != null) names.put(name.toLowerCase(Locale.ROOT), id);
        }
        boolean auto = e.actor().startsWith("auto:");
        if (!auto && (kind == Kind.PUNISH || kind == Kind.KICK || kind == Kind.RANK || kind == Kind.REPORT)) {
            // A punishment kicks first and reports after: keep one line for it in the action log.
            if (kind == Kind.PUNISH && id != null)
                actions.removeIf(o -> o.kind() == Kind.KICK && id.equals(o.player()) && e.at() - o.at() < 5000);
            boolean dup = kind == Kind.KICK && id != null && actions.stream().anyMatch(o -> o.kind() == Kind.PUNISH && id.equals(o.player()) && e.at() - o.at() < 5000);
            if (!dup) {
                actions.addLast(e);
                while (actions.size() > 1000) actions.pollFirst();
                // With LibertyBans hooked its own event reports the kick, so Discord gets one post, not two.
                if (!(kind == Kind.KICK && lbHook != null && e.actor().equals("plugin"))) discord(e);
            }
        }
        if (timeline.size() > 2000) { // forget the oldest offline players
            UUID oldest = null;
            long at = Long.MAX_VALUE;
            for (var en : timeline.entrySet()) {
                if (Bukkit.getPlayer(en.getKey()) != null || en.getValue().isEmpty()) continue;
                long t = en.getValue().peekLast().at();
                if (t < at) { at = t; oldest = en.getKey(); }
            }
            if (oldest != null) timeline.remove(oldest);
        }
        toWrite.add(LocalDateTime.now(Alerts.ZONE).toString().substring(0, 19) + "\t" + kind.name() + "\t" + (id == null ? "-" : id) + "\t" + (name == null ? "-" : name)
                + "\t" + e.actor() + "\t" + clean.replace('\t', ' '));
    }

    private void writeLog() {
        if (toWrite.isEmpty()) return;
        File f = new File(actDir, LocalDate.now(Alerts.ZONE).format(DAY) + ".log");
        try (FileWriter w = new FileWriter(f, java.nio.charset.StandardCharsets.UTF_8, true)) {
            String l;
            int n = 0;
            while (n++ < 20000 && (l = toWrite.poll()) != null) w.write(l + "\n");
        } catch (Exception e) {
            g.getLogger().warning("Staff HQ log: " + e.getMessage());
        }
    }

    /** Timeline for a player who isn't in memory: the last days' log files (call off the main thread). */
    List<Event> fromDisk(String name, int days, int max) {
        List<Event> out = new ArrayList<>();
        String low = name.toLowerCase(Locale.ROOT);
        for (int d = days - 1; d >= 0; d--) {
            File f = new File(actDir, LocalDate.now(Alerts.ZONE).minusDays(d).format(DAY) + ".log");
            if (!f.isFile()) continue;
            try {
                for (String line : Files.readAllLines(f.toPath())) {
                    String[] p = line.split("\t", 6);
                    if (p.length < 6 || !p[3].toLowerCase(Locale.ROOT).equals(low)) continue;
                    long at = LocalDateTime.parse(p[0]).atZone(Alerts.ZONE).toInstant().toEpochMilli();
                    Kind k;
                    try {
                        k = Kind.valueOf(p[1]);
                    } catch (IllegalArgumentException bad) {
                        continue;
                    }
                    out.add(new Event(at, k, p[2].equals("-") ? null : UUID.fromString(p[2]), p[3], p[5], p[4]));
                }
            } catch (Exception ignored) {
            }
        }
        while (out.size() > max) out.remove(0);
        return out;
    }

    // ================================================================ events

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        joinedAt.put(p.getUniqueId(), now);
        lastActive.put(p.getUniqueId(), now);
        PData d = g.data(p);
        String grp = Bukkit.getPluginManager().isPluginEnabled("LuckPerms") ? StaffHooks.group(p.getUniqueId()) : "";
        add(Kind.JOIN, p.getUniqueId(), p.getName(), "joined" + (grp.isEmpty() || grp.equals("default") ? "" : " as " + grp)
                + (d != null ? " (" + (d.bedrock ? "Bedrock" : d.clientVersion) + ")" : ""), null);
        if (isStaff(p)) staffNotice("&a" + p.getName() + " &7(staff) came online");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Long j = joinedAt.remove(p.getUniqueId());
        add(Kind.QUIT, p.getUniqueId(), p.getName(), "left after " + (j == null ? "?" : dur((System.currentTimeMillis() - j) / 1000)), null);
        afkNow.remove(p.getUniqueId());
        lastActive.remove(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        lastActive.put(p.getUniqueId(), System.currentTimeMillis());
        if (!g.cb("staffhq.log.chat", true)) return;
        String msg = PlainTextComponentSerializer.plainText().serialize(e.message());
        add(Kind.CHAT, p.getUniqueId(), p.getName(), msg, null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        lastActive.put(p.getUniqueId(), System.currentTimeMillis());
        String raw = e.getMessage();
        String[] parts = raw.substring(1).trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return;
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        if (cmd.contains(":")) cmd = cmd.substring(cmd.indexOf(':') + 1);
        if (isStaff(p)) bump(p.getUniqueId(), "commands", 1);
        report(p, cmd, parts);
        // 3.1.0: anyone could type /ban and it was written down (and told to staff and Discord) as if it had happened
        if (!e.isCancelled() && isStaff(p)) commandPunishment(p.getUniqueId(), p.getName(), cmd, parts);
        if (!g.cb("staffhq.log.commands", true)) return;
        if (cset("staffhq.log.never").contains(cmd)) return;
        String shown = raw;
        if (cset("staffhq.log.hide-args").contains(cmd)) shown = "/" + parts[0] + " [hidden]";
        else if (!g.cb("staffhq.log.private-messages", false) && cset("staffhq.log.private").contains(cmd))
            shown = "/" + parts[0] + (parts.length > 1 && !cmd.equals("r") && !cmd.equals("reply") ? " " + parts[1] : "") + " [private message]";
        add(Kind.CMD, p.getUniqueId(), p.getName(), shown + (e.isCancelled() ? " (blocked)" : ""), null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onConsole(ServerCommandEvent e) {
        String raw = e.getCommand().trim();
        if (raw.startsWith("/")) raw = raw.substring(1);
        String[] parts = raw.split("\\s+");
        if (parts.length == 0) return;
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        if (cmd.contains(":")) cmd = cmd.substring(cmd.indexOf(':') + 1);
        commandPunishment(null, e.getSender().getName(), cmd, parts);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent e) {
        Player p = e.getPlayer();
        String reason = PlainTextComponentSerializer.plainText().serialize(e.reason());
        String cause = e.getCause().name();
        // Only kicks a person or a plugin chose go to the staff action log. The server's own kicks
        // (flying, timeouts, spam, bad packets) stay on the player's timeline.
        boolean staff = cause.equals("KICK_COMMAND") || cause.equals("PLUGIN") || cause.contains("BANNED");
        String text = (p.isBanned() ? "banned + kicked: " : staff ? "kicked: " : "kicked by the server: ") + reason;
        add(Kind.KICK, p.getUniqueId(), p.getName(), text, (staff ? "" : "auto:") + cause.toLowerCase(Locale.ROOT));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getBlockX() != e.getTo().getBlockX() || e.getFrom().getBlockZ() != e.getTo().getBlockZ() || e.getFrom().getBlockY() != e.getTo().getBlockY()
                || Math.abs(e.getFrom().getYaw() - e.getTo().getYaw()) > 15)
            lastActive.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        lastActive.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    /** Anti-cheat alerts join the timeline (called by Alerts). */
    void anticheat(PData d, String check, String detail) {
        add(Kind.AC, d.id, d.name, Alerts.nice(check) + ": " + detail, null);
    }

    // ================================================================ punishments, ranks, reports

    private static final Set<String> PUNISH_CMDS = Set.of("ban", "tempban", "ipban", "banip", "tempipban", "mute", "tempmute", "ipmute",
            "warn", "kick", "unban", "pardon", "unmute", "unwarn", "jail", "blacklist");

    /** Only when LibertyBans isn't hooked (it reports every punishment itself, with the real operator). */
    private void commandPunishment(UUID actor, String actorName, String cmd, String[] parts) {
        if (lbHook != null || !PUNISH_CMDS.contains(cmd) || parts.length < 2) return;
        OfflinePlayer t = Bukkit.getOfflinePlayerIfCached(parts[1]);
        UUID tid = t == null ? null : t.getUniqueId();
        String rest = String.join(" ", Arrays.copyOfRange(parts, 2, parts.length));
        punishment(tid, parts[1], actor, cmd, "", rest, actorName);
    }

    void punishment(UUID victim, String victimName, UUID operator, String type, String length, String reason, String source) {
        String vn = victimName;
        if (vn == null && victim != null) vn = Bukkit.getOfflinePlayer(victim).getName();
        if (vn == null) vn = "?";
        String on = operator == null ? (source != null && !source.startsWith("LibertyBans") ? source : "Console") : nameOf(operator);
        String text = type + (length == null || length.isEmpty() ? "" : " (" + length + ")") + (reason == null || reason.isBlank() ? "" : ": " + reason) + " by " + on;
        add(Kind.PUNISH, victim, vn, text, on);
        if (operator != null) {
            bump(operator, "punishments", 1);
            add(Kind.NOTE, operator, on, "gave " + vn + " a " + type + (reason == null || reason.isBlank() ? "" : " (" + reason + ")"), on);
        }
        staffNotice("&c" + vn + " &7" + text);
    }

    void rank(UUID id, String name, String change) {
        add(Kind.RANK, id, name, (change.startsWith("+") ? "added to group " : "removed from group ") + change.substring(1), null);
    }

    private void report(Player p, String cmd, String[] parts) {
        if (!cset("staffhq.report-commands").contains(cmd) || parts.length < 3) return;
        Player t = Bukkit.getPlayerExact(parts[1]);
        String reason = String.join(" ", Arrays.copyOfRange(parts, 2, parts.length));
        long now = System.currentTimeMillis();
        Long last = reportCooldown.get(p.getUniqueId());
        if (last != null && now - last < 10_000) return; // the report plugin has its own cooldown; this just avoids double logs
        reportCooldown.put(p.getUniqueId(), now);
        add(Kind.REPORT, t == null ? null : t.getUniqueId(), t == null ? parts[1] : t.getName(), "reported by " + p.getName() + ": " + reason, p.getName());
        add(Kind.NOTE, p.getUniqueId(), p.getName(), "reported " + parts[1] + ": " + reason, p.getName());
    }

    // ================================================================ AFK, staff time, health

    private void everySecond() {
        if (!on()) return;
        updatePlaceholders();
        long now = System.currentTimeMillis();
        long afkMs = g.cl("staffhq.afk-minutes", 5) * 60_000L;
        String day = LocalDate.now(Alerts.ZONE).format(DAY);
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            boolean afk = now - lastActive.getOrDefault(id, now) > afkMs;
            if (afk && afkNow.add(id)) add(Kind.AFK, id, p.getName(), "went AFK", null);
            else if (!afk && afkNow.remove(id)) add(Kind.AFK, id, p.getName(), "back from AFK", null);
            if (isStaff(p)) {
                String base = id + "." + day + ".";
                staff.set(id + ".name", p.getName());
                staff.set(id + ".last-seen", now);
                staff.set(base + "online", staff.getLong(base + "online") + 1);
                if (afk) staff.set(base + "afk", staff.getLong(base + "afk") + 1);
            }
        }
    }

    private void bump(UUID id, String what, int n) {
        String base = id + "." + LocalDate.now(Alerts.ZONE).format(DAY) + ".";
        staff.set(base + what, staff.getLong(base + what) + n);
    }

    private void everyMinute() {
        if (!on()) return;
        double tps = Math.min(20, Bukkit.getTPS()[0]);
        int st = 0, afk = 0;
        for (Player p : Bukkit.getOnlinePlayers())
            if (isStaff(p)) {
                st++;
                if (afkNow.contains(p.getUniqueId())) afk++;
            }
        health.addLast(new double[]{System.currentTimeMillis(), tps, Bukkit.getAverageTickTime(), Bukkit.getOnlinePlayers().size(), st, afk});
        while (health.size() > 1440) health.pollFirst();
        everyMinuteSave();
        if (g.cb("staffhq.snapshot", true)) snapshot();
    }

    private void everyMinuteSave() {
        // forget days older than staffhq.keep-days
        LocalDate cut = LocalDate.now(Alerts.ZONE).minusDays(g.cl("staffhq.keep-days", 30));
        for (String id : staff.getKeys(false)) {
            var sec = staff.getConfigurationSection(id);
            if (sec == null) continue;
            for (String k : sec.getKeys(false)) {
                if (k.length() == 10 && k.charAt(4) == '-' && k.compareTo(cut.format(DAY)) < 0) sec.set(k, null);
            }
        }
        try {
            // written next to it first, so a crash half way can't leave half a file
            File tmp = new File(staffFile.getParentFile(), staffFile.getName() + ".tmp");
            staff.save(tmp);
            Files.move(tmp.toPath(), staffFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            g.getLogger().warning("Staff HQ: couldn't save staff.yml: " + e.getMessage());
        }
    }

    /** Totals for one staff member over the last N days: {online s, afk s, punishments, commands}. */
    long[] totals(UUID id, int days) {
        long[] t = new long[4];
        for (int d = 0; d < days; d++) {
            String base = id + "." + LocalDate.now(Alerts.ZONE).minusDays(d).format(DAY) + ".";
            t[0] += staff.getLong(base + "online");
            t[1] += staff.getLong(base + "afk");
            t[2] += staff.getLong(base + "punishments");
            t[3] += staff.getLong(base + "commands");
        }
        return t;
    }

    /** Everyone who has ever been staff (from staff.yml) plus staff online now. */
    List<UUID> staffIds() {
        LinkedHashMap<UUID, Boolean> s = new LinkedHashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (isStaff(p)) s.put(p.getUniqueId(), true);
        for (String k : staff.getKeys(false))
            try {
                s.putIfAbsent(UUID.fromString(k), true);
            } catch (IllegalArgumentException ignored) {
            }
        return new ArrayList<>(s.keySet());
    }

    /** LuckPerms keeps names in lower case; prefer the name as the player spells it. */
    String nameOf(UUID id, String fallback) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) return p.getName();
        ArrayDeque<Event> l = timeline.get(id);
        if (l != null && !l.isEmpty() && l.peekLast().name() != null) return l.peekLast().name();
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n != null ? n : fallback;
    }

    String nameOf(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) return p.getName();
        String n = staff.getString(id + ".name");
        if (n != null) return n;
        n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    /** A JSON snapshot for a web page later (plugins/EvadeAC/staffhq/dashboard.json). No chat in it. */
    private void snapshot() {
        StringBuilder s = new StringBuilder("{\"at\":").append(System.currentTimeMillis());
        double tps = Math.min(20, Bukkit.getTPS()[0]);
        s.append(",\"tps\":").append(String.format(Locale.ROOT, "%.2f", tps)).append(",\"mspt\":").append(String.format(Locale.ROOT, "%.2f", Bukkit.getAverageTickTime()));
        s.append(",\"online\":").append(Bukkit.getOnlinePlayers().size()).append(",\"staff\":[");
        boolean first = true;
        for (UUID id : staffIds()) {
            long[] t = totals(id, 7);
            Player p = Bukkit.getPlayer(id);
            if (!first) s.append(',');
            first = false;
            s.append("{\"name\":\"").append(json(nameOf(id))).append("\",\"online\":").append(p != null).append(",\"afk\":").append(afkNow.contains(id))
                    .append(",\"week_online_s\":").append(t[0]).append(",\"week_punishments\":").append(t[2]).append('}');
        }
        s.append("],\"recent_actions\":[");
        first = true;
        List<Event> last = new ArrayList<>(actions);
        for (int i = Math.max(0, last.size() - 50); i < last.size(); i++) {
            Event e = last.get(i);
            if (!first) s.append(',');
            first = false;
            s.append("{\"at\":").append(e.at()).append(",\"kind\":\"").append(e.kind().word).append("\",\"player\":\"").append(json(e.name())).append("\",\"text\":\"").append(json(e.text())).append("\"}");
        }
        s.append("]}");
        String out = s.toString();
        Bukkit.getScheduler().runTaskAsynchronously(g, () -> {
            try {
                Files.writeString(new File(dir, "dashboard.json").toPath(), out);
            } catch (Exception ignored) {
            }
        });
    }

    private static String json(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("[\\p{Cntrl}]", " ");
    }

    /** staff online, AFK staff, reports today, punishments today: worked out once a second on the main thread. */
    private volatile int[] phStats = new int[4];

    private void updatePlaceholders() {
        int staffOn = 0, afk = 0;
        for (Player o : Bukkit.getOnlinePlayers())
            if (isStaff(o)) {
                staffOn++;
                if (afkNow.contains(o.getUniqueId())) afk++;
            }
        long dayStart = LocalDate.now(Alerts.ZONE).atStartOfDay(Alerts.ZONE).toInstant().toEpochMilli();
        int rep = 0, pun = 0;
        for (Event e : actions) {
            if (e.at() < dayStart) continue;
            if (e.kind() == Kind.REPORT) rep++;
            else if (e.kind() == Kind.PUNISH) pun++;
        }
        phStats = new int[]{staffOn, afk, rep, pun};
    }

    /**
     * PlaceholderAPI. 1.8.1: scoreboard/TAB plugins ask from their own threads, so this only reads the snapshot
     * above (it used to walk the action list while the main thread changed it, and scan it on every request).
     */
    String placeholder(OfflinePlayer p, String id) {
        int[] st = phStats;
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "staff_online" -> String.valueOf(st[0]);
            case "staff_active" -> String.valueOf(st[0] - st[1]);
            case "staff_afk" -> String.valueOf(st[1]);
            case "afk" -> p != null && afkNow.contains(p.getUniqueId()) ? "AFK" : "";
            case "reports_today" -> String.valueOf(st[2]);
            case "punishments_today" -> String.valueOf(st[3]);
            default -> null;
        };
    }

    // ================================================================ notices

    private void staffNotice(String text) {
        if (!g.cb("staffhq.notify-staff", true)) return;
        var line = Alerts.c("&3&lStaff HQ &8» " + text);
        for (Player s : Bukkit.getOnlinePlayers())
            if (s.hasPermission("evadeac.staff") && !g.alerts.muted.contains(s.getUniqueId())) s.sendMessage(line);
    }

    private void discord(Event e) {
        String ch = g.cs("staffhq.discord-channel", "");
        if (ch == null || ch.isBlank() || !Bukkit.getPluginManager().isPluginEnabled("DiscordSRV")) return;
        String icon = switch (e.kind()) {
            case PUNISH -> ":hammer:";
            case KICK -> ":boot:";
            case RANK -> ":label:";
            case REPORT -> ":triangular_flag_on_post:";
            default -> ":memo:";
        };
        try {
            DiscordHook.send(ch, icon + " **" + DiscordHook.escape(e.name()) + "** " + DiscordHook.escape(e.text()));
        } catch (Throwable ignored) {
        }
    }

    java.util.Set<String> cset(String path) {
        return g.cset(path);
    }

    static String dur(long secs) {
        if (secs < 0) return "?";
        if (secs < 60) return secs + "s";
        if (secs < 3600) return (secs / 60) + "m";
        if (secs < 86400) return (secs / 3600) + "h " + (secs % 3600 / 60) + "m";
        return (secs / 86400) + "d " + (secs % 86400 / 3600) + "h";
    }

    static String ago(long at) {
        return dur((System.currentTimeMillis() - at) / 1000) + " ago";
    }

    // ================================================================ /staffhq

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        // 1.8.1: the same staff rule as /guard (the /guard menu's Staff HQ button said "Staff only." to evadehcf.admin)
        if (!EvadeGuard.staff(s) && !s.hasPermission("evadeac.staff")) {
            s.sendMessage(Alerts.c("&cStaff only."));
            return true;
        }
        String sub = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "menu", "gui" -> {
                if (s instanceof Player p) menu.home(p);
                else s.sendMessage(status());
            }
            case "status" -> s.sendMessage(status());
            case "player", "p", "timeline" -> {
                if (a.length < 2) {
                    s.sendMessage(Alerts.c("&7Use &f/staffhq player <name>"));
                    return true;
                }
                if (s instanceof Player p) menu.player(p, a[1], 0, null);
                else for (Event e : events(a[1], 20)) s.sendMessage(Alerts.c(line(e)));
            }
            case "staff" -> {
                if (s instanceof Player p) menu.staff(p);
                else for (UUID id : staffIds()) {
                    long[] t = totals(id, 7);
                    s.sendMessage(nameOf(id) + ": " + dur(t[0]) + " online this week, " + t[2] + " punishments");
                }
            }
            case "punishments", "actions" -> {
                if (s instanceof Player p) menu.actions(p, 0);
            }
            case "inspect" -> inspect(s, a);
            case "note" -> {
                if (a.length < 3) {
                    s.sendMessage(Alerts.c("&7Use &f/staffhq note <player> <text>"));
                    return true;
                }
                OfflinePlayer t = Bukkit.getOfflinePlayerIfCached(a[1]);
                add(Kind.NOTE, t == null ? null : t.getUniqueId(), t == null ? a[1] : t.getName(), "staff note by " + s.getName() + ": " + String.join(" ", Arrays.copyOfRange(a, 2, a.length)), s.getName());
                s.sendMessage(Alerts.c("&3Staff HQ &8» &7Note saved on &f" + a[1] + "&7's timeline."));
            }
            default -> s.sendMessage(Alerts.c("&3/staffhq &7menu | player <name> | staff | punishments | inspect <player> [minutes] | note <player> <text> | status"));
        }
        return true;
    }

    String status() {
        int st = 0, afk = 0;
        for (Player o : Bukkit.getOnlinePlayers())
            if (isStaff(o)) {
                st++;
                if (afkNow.contains(o.getUniqueId())) afk++;
            }
        return String.format(Locale.ROOT, "Staff HQ: TPS %.1f, MSPT %.1f, %d online, %d staff (%d AFK), %d actions logged", Math.min(20, Bukkit.getTPS()[0]),
                Bukkit.getAverageTickTime(), Bukkit.getOnlinePlayers().size(), st, afk, actions.size());
    }

    /** In-memory timeline for a name (newest last), or empty. */
    List<Event> events(String name, int max) {
        UUID id = names.get(name.toLowerCase(Locale.ROOT));
        if (id == null) {
            Player p = Bukkit.getPlayerExact(name);
            if (p != null) id = p.getUniqueId();
        }
        ArrayDeque<Event> l = id == null ? null : timeline.get(id);
        if (l == null) return List.of();
        List<Event> out = new ArrayList<>(l);
        return out.subList(Math.max(0, out.size() - max), out.size());
    }

    static String line(Event e) {
        return "&8" + STAMP.format(Instant.ofEpochMilli(e.at())) + " " + e.kind().col + e.kind().word + " &7" + e.text();
    }

    private final Map<UUID, Long> inspectAt = new HashMap<>();

    void inspect(CommandSender s, String[] a) {
        if (!s.hasPermission("evadeac.staff")) return;
        if (a.length < 2) {
            s.sendMessage(Alerts.c("&7Use &f/staffhq inspect <player> [minutes]"));
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("CoreProtect")) {
            s.sendMessage(Alerts.c("&cCoreProtect isn't running."));
            return;
        }
        int minutes = 10;
        if (a.length >= 3)
            try {
                minutes = Math.max(1, Math.min(60 * 24 * 7, Integer.parseInt(a[2])));
            } catch (NumberFormatException e) {
                s.sendMessage(Alerts.c("&cMinutes must be a number."));
                return;
            }
        if (s instanceof Player p) {
            long now = System.currentTimeMillis();
            Long last = inspectAt.get(p.getUniqueId());
            if (last != null && now - last < 5000) {
                s.sendMessage(Alerts.c("&7One lookup every 5 seconds."));
                return;
            }
            inspectAt.put(p.getUniqueId(), now);
        }
        String name = a[1];
        int mins = minutes;
        s.sendMessage(Alerts.c("&3Staff HQ &8» &7Looking up &f" + name + "&7's blocks for the last " + mins + " min..."));
        Bukkit.getScheduler().runTaskAsynchronously(g, () -> {
            List<StaffHooks.Block> b;
            try {
                b = StaffHooks.blocks(name, mins * 60, 15);
            } catch (Throwable t) {
                b = List.of();
            }
            List<StaffHooks.Block> res = b;
            Bukkit.getScheduler().runTask(g, () -> {
                if (res.isEmpty()) {
                    s.sendMessage(Alerts.c("&7No block changes found for &f" + name + "&7."));
                    return;
                }
                s.sendMessage(Alerts.c("&3" + name + "&7's last " + res.size() + " block changes (" + mins + " min):"));
                for (StaffHooks.Block x : res) {
                    var line = Alerts.c("&8" + ago(x.at()) + " &f" + x.action() + " &e" + x.type() + " &7at " + x.x() + " " + x.y() + " " + x.z() + " &8" + x.world());
                    if (s instanceof Player)
                        line = line.clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/tp " + x.x() + " " + x.y() + " " + x.z()))
                                .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Alerts.c("&7Click to teleport there")));
                    s.sendMessage(line);
                }
            });
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 1) return filter(List.of("menu", "player", "staff", "punishments", "inspect", "note", "status"), a[0]);
        if (a.length == 2 && !a[0].equalsIgnoreCase("menu")) {
            List<String> n = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) n.add(p.getName());
            return filter(n, a[1]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> l, String start) {
        List<String> out = new ArrayList<>();
        for (String s : l) if (s.toLowerCase(Locale.ROOT).startsWith(start.toLowerCase(Locale.ROOT))) out.add(s);
        return out;
    }
}
