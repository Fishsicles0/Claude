package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.util.*;

/**
 * Events 2.0, the layer every event shares:
 * - an event record: every HCF event win (KOTH, Conquest, Citadel, Stairway, Destroy the Core, Treasure Hunt, Faction
 *   Tournament) and every KitPvP arena event / Practice Cup win is saved per map, per week and all-time.
 *   /events top | players | me | recent, /kpevent top. Each win is posted on Discord.
 * - taking part pays: players who fought at an HCF event for 2+ minutes (not AFK, one account per connection) and
 *   didn't win get a few shards when it ends, so losing a KOTH still pays a little.
 * - the Citadel treasury (the "Palace" idea): the team that wins the Saturday siege owns the keep's treasury chests
 *   all week. They restock every day; only the holders can open them, so everyone knows where the loot is.
 * - a weekly recap (Sunday night ET, after Conquest): the week's top teams and players, in game and on Discord.
 * Nothing here can be bought; all rewards are the server's own shards and the loot table below.
 */
final class EventsMax implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration data;
    private boolean dirty;

    /** Seconds each player has spent at each live event, by event key. */
    private final Map<String, Map<UUID, Integer>> present = new HashMap<>();
    private final Map<String, Integer> goneFor = new HashMap<>();

    /** X12: the fighting at each live event, for the highlight line when it's won. */
    private static final class Fight {
        final long start = System.currentTimeMillis();
        Location at;
        final Map<UUID, Double> dmg = new HashMap<>();
        final Map<UUID, Integer> kills = new HashMap<>();
        int total;
    }

    private final Map<String, Fight> fights = new HashMap<>();

    EventsMax(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "events-max.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 20L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::flush, 20 * 60L, 20 * 60L);
    }

    void flush() {
        if (!dirty) return;
        dirty = false;
        try {
            data.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("Couldn't save events-max.yml: " + ex);
        }
    }

    private int cfg(String k, int def) {
        return hcf.getConfig().getInt("events-max." + k, def);
    }

    private boolean on(String k) {
        return hcf.getConfig().getBoolean("events-max." + k, true);
    }

    private String mapId() {
        return String.valueOf(hcf.sotwEnd);
    }

    private String weekId() {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        return now.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    private static String strip(String s) {
        return s.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    // ================================================================ the event record

    /**
     * An HCF event was won. team may be null (a solo player). by is the player who took it (null for team-scored
     * events). at is where it was, for paying the players who took part (null = no participation pay).
     */
    void won(String key, String title, Team team, Player by, Location at) {
        try {
            record(key, title, team, by);
            if (at != null) payTakingPart(key, title, team, by);
        } catch (Throwable t) {
            hcf.getLogger().warning("Event record failed for " + key + ": " + t);
        } finally {
            present.remove(key);
            fights.remove(key);
        }
    }

    private void record(String key, String title, Team team, Player by) {
        String m = "map." + mapId() + ".", w = "week." + weekId() + ".";
        if (team != null) {
            data.set(m + "team." + team.id + "." + key, data.getInt(m + "team." + team.id + "." + key) + 1);
            data.set(m + "team-name." + team.id, team.name);
            data.set(w + "team." + team.id, data.getInt(w + "team." + team.id) + 1);
            data.set(w + "team-name." + team.id, team.name);
        }
        // a team win also counts for each member who took part; a solo win for the player
        Set<UUID> who = new LinkedHashSet<>();
        if (by != null) who.add(by.getUniqueId());
        if (team != null && by == null)
            for (Player p : Bukkit.getOnlinePlayers()) if (hcf.team(p) == team) who.add(p.getUniqueId());
        for (UUID u : who) addPlayer("hcf", u, key);
        List<String> recent = new ArrayList<>(data.getStringList("recent"));
        recent.add(0, System.currentTimeMillis() + "|" + strip(title) + "|" + (team == null ? "" : team.name) + "|" + (by == null ? "" : by.getName()));
        while (recent.size() > 20) recent.remove(recent.size() - 1);
        data.set("recent", recent);
        dirty = true;
        if (on("discord-results")) {
            String champ = team != null ? team.name + (by != null ? " (" + by.getName() + ")" : "") : by != null ? by.getName() : "nobody";
            int wins = team == null ? 0 : teamWins(team.id);
            EvadeHCF.discord(":trophy: " + strip(title) + " won by **" + champ + "**" + (wins > 1 ? ", their " + ordinal(wins) + " event win this map." : ".")
                    + highlight(key, true));
        }
        String line = highlight(key, false);
        if (!line.isEmpty() && fights.get(key) != null)
            for (Player p : Bukkit.getOnlinePlayers())
                if (EvadeHCF.nearEvent(p, fights.get(key).at) || present.getOrDefault(key, Map.of()).containsKey(p.getUniqueId()))
                    EvadeHCF.msg(p, "&6✦ &7" + strip(title) + ":" + line);
    }

    private void addPlayer(String realm, UUID u, String key) {
        String n = Bukkit.getOfflinePlayer(u).getName();
        for (String b : new String[]{"map." + mapId() + ".player." + realm + ".", "week." + weekId() + ".player." + realm + ".", "all.player." + realm + "."}) {
            data.set(b + u + "." + key, data.getInt(b + u + "." + key) + 1);
            data.set(b + u + ".total", data.getInt(b + u + ".total") + 1);
            if (n != null) data.set(b + u + ".name", n);
        }
        dirty = true;
    }

    /** A KitPvP arena event (or the Practice Cup) was won by this player. */
    void kpWin(UUID u, String key, String title) {
        if (u == null) return;
        try {
            addPlayer("kp", u, key);
            List<String> recent = new ArrayList<>(data.getStringList("kp-recent"));
            String n = Bukkit.getOfflinePlayer(u).getName();
            recent.add(0, System.currentTimeMillis() + "|" + strip(title) + "|" + (n == null ? "?" : n));
            while (recent.size() > 20) recent.remove(recent.size() - 1);
            data.set("kp-recent", recent);
            int total = data.getInt("all.player.kp." + u + ".total");
            Player p = Bukkit.getPlayer(u);
            if (p != null && (total == 1 || total % 10 == 0))
                EvadeHCF.msg(p, "&6♕ &7That's your &f" + ordinal(total) + " &7arena event win. &f/kpevent top");
        } catch (Throwable t) {
            hcf.getLogger().warning("KitPvP event record failed: " + t);
        }
    }

    int teamWins(String teamId) {
        ConfigurationSection s = data.getConfigurationSection("map." + mapId() + ".team." + teamId);
        if (s == null) return 0;
        int n = 0;
        for (String k : s.getKeys(false)) n += s.getInt(k);
        return n;
    }

    private static String ordinal(int n) {
        int m = n % 100;
        String suf = m >= 11 && m <= 13 ? "th" : switch (n % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return n + suf;
    }

    // ================================================================ taking part pays

    /** Every second: count who is at each live HCF event (within the event range, alive, not AFK). */
    private void tick() {
        try {
            Map<String, Location> live = liveEvents();
            for (var en : live.entrySet()) {
                goneFor.remove(en.getKey());
                Map<UUID, Integer> m = present.computeIfAbsent(en.getKey(), k -> new HashMap<>());
                fights.computeIfAbsent(en.getKey(), k -> new Fight()).at = en.getValue();
                long now = System.currentTimeMillis();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.isDead() || p.getGameMode() != GameMode.SURVIVAL || !EvadeHCF.nearEvent(p, en.getValue())) continue;
                    if (now - Ranks.ACTIVE.getOrDefault(p.getUniqueId(), now) >= Ranks.AFK_AFTER_MS) continue;
                    m.merge(p.getUniqueId(), 1, Integer::sum);
                }
            }
            // an event that ended with no winner: forget who was there after a short grace (its win may come a tick late)
            for (String k : new ArrayList<>(present.keySet())) {
                if (live.containsKey(k)) continue;
                if (goneFor.merge(k, 1, Integer::sum) > 10) {
                    present.remove(k);
                    fights.remove(k);
                    goneFor.remove(k);
                }
            }
            treasuryTick();
            recapTick();
            purgeTick();
        } catch (Throwable t) {
            hcf.getLogger().warning("Events tick failed: " + t);
        }
    }

    private Map<String, Location> liveEvents() {
        Map<String, Location> m = new HashMap<>();
        if (hcf.koth != null && hcf.koth.running()) m.put("koth", hcf.koth.focus());
        if (hcf.conquest != null && hcf.conquest.running() && hcf.world() != null)
            m.put("conquest", new Location(hcf.world(), 0, 64, hcf.getConfig().getInt("conquest.z", 232)));
        if (hcf.community != null && hcf.community.citadelRunning()) m.put("citadel", hcf.community.citadelFocus());
        if (hcf.eventsPlus != null) {
            if (hcf.eventsPlus.stairLive()) m.put("stairway", hcf.eventsPlus.stairFocus());
            if (hcf.eventsPlus.coreLive()) m.put("dtc", hcf.eventsPlus.coreFocus());
        }
        m.values().removeIf(Objects::isNull);
        return m;
    }

    /** X12: " 12 kills in 14:32. Top fighter: Bob (84 hearts dealt, 5 kills)." Empty when nobody fought. */
    String highlight(String key, boolean discord) {
        if (!on("highlights")) return "";
        Fight f = fights.get(key);
        if (f == null || f.dmg.isEmpty()) return "";
        UUID top = null;
        double best = -1;
        for (var e : f.dmg.entrySet()) if (e.getValue() > best) { best = e.getValue(); top = e.getKey(); }
        String name = Bukkit.getOfflinePlayer(top).getName();
        int k = f.kills.getOrDefault(top, 0);
        String len = EvadeHCF.time((int) ((System.currentTimeMillis() - f.start) / 1000)).replaceAll("&.", "");
        String b = discord ? "**" : "&f", e = discord ? "**" : "&7";
        String fight = f.total > 0 ? " " + b + f.total + e + (f.total == 1 ? " kill" : " kills") + " in " + len + "." : " Fought for " + len + ".";
        return fight + " Top fighter: " + b + (name == null ? "?" : name) + e
                + " (" + Math.round(best / 2) + " hearts dealt" + (k > 0 ? ", " + k + (k == 1 ? " kill" : " kills") : "") + ").";
    }

    private static Player shooter(org.bukkit.entity.Entity d) {
        if (d instanceof Player p) return p;
        if (d instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFightHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (fights.isEmpty() || !(e.getEntity() instanceof Player v)) return;
        Player a = shooter(e.getDamager());
        if (a == null || a == v) return;
        double d = Math.min(e.getFinalDamage(), v.getHealth());
        if (d <= 0) return;
        for (Fight f : fights.values())
            if (EvadeHCF.nearEvent(v, f.at)) f.dmg.merge(a.getUniqueId(), d, Double::sum);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFightKill(org.bukkit.event.entity.PlayerDeathEvent e) {
        if (fights.isEmpty()) return;
        Player v = e.getEntity(), k = v.getKiller();
        if (k == null || k == v) return;
        for (Fight f : fights.values())
            if (EvadeHCF.nearEvent(v, f.at)) {
                f.total++;
                f.kills.merge(k.getUniqueId(), 1, Integer::sum);
            }
    }

    private void payTakingPart(String key, String title, Team winner, Player by) {
        if (!on("taking-part.enabled")) return;
        Map<UUID, Integer> m = present.get(key);
        if (m == null) return;
        int need = cfg("taking-part.min-seconds", 120), shards = cfg("taking-part.shards", 5);
        if (shards <= 0) return;
        Set<String> ips = new HashSet<>();
        long now = System.currentTimeMillis();
        int paid = 0;
        for (var en : m.entrySet()) {
            if (en.getValue() < need) continue;
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || (by != null && p == by) || (winner != null && hcf.team(p) == winner)) continue;
            if (now - Ranks.ACTIVE.getOrDefault(p.getUniqueId(), now) >= Ranks.AFK_AFTER_MS) continue;
            String ip = p.getAddress() == null ? p.getUniqueId().toString() : p.getAddress().getAddress().getHostAddress();
            if (!ips.add(ip)) continue;
            hcf.shop.add(p, shards, "taking part in " + strip(title));
            paid++;
        }
        if (paid > 0) hcf.getLogger().info(strip(title) + ": " + paid + " players paid " + shards + " shards for taking part.");
    }

    // ================================================================ /events top | players | me | recent

    /** True if /events (or /schedule) with these args is ours; plain /events stays the schedule. */
    boolean handles(String[] a) {
        return a.length > 0 && Set.of("top", "teams", "players", "me", "recent", "treasury", "purge").contains(a[0].toLowerCase(Locale.ROOT));
    }

    void command(CommandSender s, String[] a) {
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "top", "teams" -> teamTop(s);
            case "players" -> playerTop(s, "hcf", "&c&lTop event winners this map", "map." + mapId());
            case "me" -> me(s);
            case "recent" -> recent(s, "recent", "&c&lLast HCF event winners");
            case "treasury" -> treasuryCommand(s, Arrays.copyOfRange(a, 1, a.length));
            case "purge" -> purgeCommand(s, Arrays.copyOfRange(a, 1, a.length));
            default -> {
            }
        }
    }

    private static final Map<String, String> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("koth", "KOTH");
        NAMES.put("conquest", "Conquest");
        NAMES.put("citadel", "Citadel");
        NAMES.put("stairway", "Stairway");
        NAMES.put("dtc", "Core");
        NAMES.put("treasure", "Treasure");
        NAMES.put("tournament", "Tournament");
        NAMES.put("killconfirmed", "Kill Confirmed");
        NAMES.put("egghunt", "Egg Hunt");
        NAMES.put("boss", "Warzone Boss");
    }

    private void teamTop(CommandSender s) {
        ConfigurationSection sec = data.getConfigurationSection("map." + mapId() + ".team");
        s.sendMessage(EvadeHCF.c("&4&m        &r &c&lEVENT WINS THIS MAP &4&m        "));
        if (sec == null || sec.getKeys(false).isEmpty()) {
            s.sendMessage(EvadeHCF.c(" &7No team has won an event yet this map. &f/schedule &7shows the next one."));
            return;
        }
        List<Map.Entry<String, Integer>> rows = new ArrayList<>();
        for (String id : sec.getKeys(false)) rows.add(Map.entry(id, teamWins(id)));
        rows.sort((x, y) -> y.getValue() - x.getValue());
        int i = 1;
        for (var r : rows.subList(0, Math.min(10, rows.size()))) {
            Team t = hcf.teams.get(r.getKey());
            String name = t != null ? t.name : data.getString("map." + mapId() + ".team-name." + r.getKey(), "?") + " &8(disbanded)";
            StringBuilder parts = new StringBuilder();
            for (var n : NAMES.entrySet()) {
                int c = sec.getInt(r.getKey() + "." + n.getKey());
                if (c > 0) parts.append(parts.length() == 0 ? "" : "&8, ").append("&7").append(n.getValue()).append(" &f").append(c);
            }
            s.sendMessage(EvadeHCF.c(" &8#" + i++ + " &c" + name + " &f" + r.getValue() + " &8(" + parts + "&8)"));
        }
        s.sendMessage(EvadeHCF.c(" &7Also: &f/events players&7, &f/events me&7, &f/events recent"));
    }

    private void playerTop(CommandSender s, String realm, String title, String base) {
        ConfigurationSection sec = data.getConfigurationSection(base + ".player." + realm);
        s.sendMessage(EvadeHCF.c("&4&m        &r " + title + " &4&m        "));
        if (sec == null || sec.getKeys(false).isEmpty()) {
            s.sendMessage(EvadeHCF.c(" &7Nobody yet. Be the first!"));
            return;
        }
        List<Map.Entry<String, Integer>> rows = new ArrayList<>();
        for (String u : sec.getKeys(false)) rows.add(Map.entry(sec.getString(u + ".name", "?"), sec.getInt(u + ".total")));
        rows.sort((x, y) -> y.getValue() - x.getValue());
        int i = 1;
        for (var r : rows.subList(0, Math.min(10, rows.size())))
            s.sendMessage(EvadeHCF.c(" &8#" + i++ + " &f" + r.getKey() + " &7" + r.getValue() + " win" + (r.getValue() == 1 ? "" : "s")));
    }

    private void me(CommandSender s) {
        if (!(s instanceof Player p)) return;
        String u = p.getUniqueId().toString();
        s.sendMessage(EvadeHCF.c("&4&m        &r &c&lYOUR EVENT WINS &4&m        "));
        for (String realm : new String[]{"hcf", "kp"}) {
            int map = data.getInt("map." + mapId() + ".player." + realm + "." + u + ".total"), week = data.getInt("week." + weekId() + ".player." + realm + "." + u + ".total"),
                    all = data.getInt("all.player." + realm + "." + u + ".total");
            s.sendMessage(EvadeHCF.c(" " + (realm.equals("hcf") ? "&cHCF" : "&6KitPvP") + " &7this week &f" + week + " &8• &7this map &f" + map + " &8• &7all time &f" + all));
        }
        Team t = hcf.team(p);
        if (t != null) s.sendMessage(EvadeHCF.c(" &7Your team &c" + t.name + " &7has &f" + teamWins(t.id) + " &7event wins this map."));
    }

    private void recent(CommandSender s, String key, String title) {
        s.sendMessage(EvadeHCF.c("&4&m        &r " + title + " &4&m        "));
        List<String> r = data.getStringList(key);
        if (r.isEmpty()) s.sendMessage(EvadeHCF.c(" &7Nothing yet."));
        long now = System.currentTimeMillis();
        for (String line : r.subList(0, Math.min(10, r.size()))) {
            String[] q = line.split("\\|", -1);
            if (q.length < 3) continue;
            long ago = (now - Long.parseLong(q[0])) / 1000;
            String who = q.length > 3 ? (q[2].isEmpty() ? q[3] : q[2] + (q[3].isEmpty() ? "" : " &8(" + q[3] + ")")) : q[2];
            s.sendMessage(EvadeHCF.c(" &f" + q[1] + " &7won by &c" + (who.isEmpty() ? "?" : who) + " &8" + EvadeHCF.time(ago) + " ago"));
        }
    }

    /** /kpevent top | recent | me, for KitPvP arena events. */
    void kpCommand(CommandSender s, String sub) {
        switch (sub) {
            case "recent" -> recent(s, "kp-recent", "&6&lLast arena event winners");
            case "week" -> playerTop(s, "kp", "&6&lArena event wins this week", "week." + weekId());
            case "me" -> me(s);
            default -> playerTop(s, "kp", "&6&lArena event wins, all time", "all");
        }
        if (!sub.equals("me")) s.sendMessage(EvadeHCF.c(" &7Also: &f/kpevent top&7, &f/kpevent week&7, &f/kpevent recent&7, &f/kpevent me"));
    }

    // ================================================================ the Citadel treasury (Palace)

    /** The team that holds the Citadel this week (null if nobody, or the team is gone). */
    Team citadelHolder() {
        String id = data.getString("citadel.holder");
        return id == null ? null : hcf.teams.get(id);
    }

    /** Called when a team wins the Citadel siege: they own the treasury until the next siege, and it fills now. */
    void citadelWon(Team t) {
        data.set("citadel.holder", t.id);
        data.set("citadel.holder-name", t.name);
        data.set("citadel.since", System.currentTimeMillis());
        dirty = true;
        int n = restock();
        if (n > 0) {
            for (Player p : Bukkit.getOnlinePlayers())
                if (hcf.team(p) == t) EvadeHCF.msg(p, "&4&lCitadel &7Your team owns the &6Citadel treasury &7this week (" + n + " chests). It restocks every day at &f"
                        + hcf.getConfig().getString("events-max.treasury.restock", "18:00") + " ET&7. Only your team can open it.");
        }
        flush();
    }

    private List<Block> treasuryChests() {
        List<Block> out = new ArrayList<>();
        for (String s : data.getStringList("citadel.chests")) {
            String[] q = s.split(" ");
            World w = q.length == 4 ? Bukkit.getWorld(q[0]) : null;
            if (w == null) continue;
            try {
                out.add(w.getBlockAt(Integer.parseInt(q[1]), Integer.parseInt(q[2]), Integer.parseInt(q[3])));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private static String key(Block b) {
        return b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ();
    }

    private boolean isTreasury(Block b) {
        if (b == null || !(b.getType() == Material.CHEST || b.getType() == Material.TRAPPED_CHEST || b.getType() == Material.BARREL)) return false;
        List<String> l = data.getStringList("citadel.chests");
        if (l.isEmpty()) return false;
        if (l.contains(key(b))) return true;
        // the other half of a double chest
        if (b.getState() instanceof Chest c && c.getInventory().getHolder() instanceof org.bukkit.block.DoubleChest dc) {
            for (Object side : new Object[]{dc.getLeftSide(), dc.getRightSide()})
                if (side instanceof Chest sc && l.contains(key(sc.getBlock()))) return true;
        }
        return false;
    }

    private String lastRestock = "";

    private void treasuryTick() {
        if (!on("treasury.enabled") || data.getStringList("citadel.chests").isEmpty()) return;
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String at = hcf.getConfig().getString("events-max.treasury.restock", "18:00");
        String slot = now.toLocalDate() + " " + at;
        if (!EvadeHCF.hm(now).equals(at) || slot.equals(lastRestock) || slot.equals(data.getString("citadel.last-restock"))) return;
        lastRestock = slot;
        data.set("citadel.last-restock", slot);
        Team t = citadelHolder();
        if (t == null) return;
        int n = restock();
        if (n == 0) return;
        Location f = hcf.community.citadelFocus();
        EvadeHCF.hcfCast(EvadeHCF.c("&4&lCitadel &7The treasury restocked for &c" + t.name + "&7." + (f == null ? "" : " Take it from them at &f"
                + f.getBlockX() + ", " + f.getBlockZ() + "&7.")));
        EvadeHCF.discord(":european_castle: The Citadel treasury restocked for " + t.name + ".");
    }

    /** Fills every treasury chest from the loot table. Returns how many chests were filled. */
    int restock() {
        List<String> table = hcf.getConfig().getStringList("events-max.treasury.loot");
        if (table.isEmpty()) table = DEFAULT_LOOT;
        int rolls = cfg("treasury.rolls-per-chest", 4), n = 0;
        Random rnd = new Random();
        List<Object[]> parsed = new ArrayList<>();
        int total = 0;
        for (String line : table) {
            Object[] e = parse(line);
            if (e == null) continue;
            parsed.add(e);
            total += (int) e[1];
        }
        if (total <= 0) return 0;
        for (Block b : treasuryChests()) {
            if (!(b.getState() instanceof org.bukkit.block.Container c)) continue;
            Inventory inv = c.getInventory();
            inv.clear();
            for (int r = 0; r < rolls; r++) {
                int pick = rnd.nextInt(total);
                for (Object[] e : parsed) {
                    pick -= (int) e[1];
                    if (pick < 0) {
                        int slot = rnd.nextInt(inv.getSize());
                        for (int tries = 0; tries < inv.getSize() && inv.getItem(slot) != null; tries++) slot = (slot + 1) % inv.getSize();
                        inv.setItem(slot, ((ItemStack) e[0]).clone());
                        break;
                    }
                }
            }
            n++;
        }
        return n;
    }

    static final List<String> DEFAULT_LOOT = List.of(
            "DIAMOND_HELMET 1 protection:2,unbreaking:3 6",
            "DIAMOND_CHESTPLATE 1 protection:2,unbreaking:3 4",
            "DIAMOND_LEGGINGS 1 protection:2,unbreaking:3 4",
            "DIAMOND_BOOTS 1 protection:2,feather_falling:4,unbreaking:3 6",
            "DIAMOND_SWORD 1 sharpness:2,unbreaking:3 5",
            "ENDER_PEARL 8 - 10",
            "GOLDEN_APPLE 8 - 8",
            "EXPERIENCE_BOTTLE 32 - 8",
            "NETHER_WART 32 - 8",
            "DIAMOND 16 - 6",
            "GOLD_BLOCK 4 - 6",
            "IRON_BLOCK 8 - 6",
            "BLAZE_ROD 8 - 6",
            "ENCHANTED_GOLDEN_APPLE 1 - 1");

    /** "MATERIAL amount enchants|- weight" -> {item, weight}. */
    @SuppressWarnings("deprecation")
    static Object[] parse(String line) {
        try {
            String[] q = line.trim().split("\\s+");
            Material m = Material.matchMaterial(q[0]);
            if (m == null || q.length < 4) return null;
            ItemStack it = new ItemStack(m, Integer.parseInt(q[1]));
            if (!q[2].equals("-")) for (String en : q[2].split(",")) {
                String[] kv = en.split(":");
                org.bukkit.enchantments.Enchantment e = org.bukkit.Registry.ENCHANTMENT.get(NamespacedKey.minecraft(kv[0].toLowerCase(Locale.ROOT)));
                if (e != null) it.addUnsafeEnchantment(e, Integer.parseInt(kv[1]));
            }
            return new Object[]{it, Integer.parseInt(q[3])};
        } catch (Exception ex) {
            return null;
        }
    }

    void treasuryCommand(CommandSender s, String[] a) {
        Team t = citadelHolder();
        String sub = a.length == 0 ? "status" : a[0].toLowerCase(Locale.ROOT);
        if (!EvadeHCF.staff(s) || sub.equals("status")) {
            EvadeHCF.msg(s, "&4Citadel treasury&7: " + (t == null ? "nobody holds the Citadel. Win the Saturday siege to own it." : "held by &c" + t.name
                    + "&7. Restocks daily at &f" + hcf.getConfig().getString("events-max.treasury.restock", "18:00") + " ET&7.")
                    + " &8(" + data.getStringList("citadel.chests").size() + " chests)");
            return;
        }
        List<String> l = new ArrayList<>(data.getStringList("citadel.chests"));
        switch (sub) {
            case "add", "remove" -> {
                if (!(s instanceof Player p)) return;
                Block b = p.getTargetBlockExact(6);
                if (b == null || !(b.getState() instanceof org.bukkit.block.Container)) {
                    EvadeHCF.bad(p, "Look at a chest or barrel (within 6 blocks).");
                    return;
                }
                if (sub.equals("add")) {
                    if (hcf.community.citadel != null && !hcf.community.citadel.world().equals(b.getWorld().getName())) {
                        EvadeHCF.bad(p, "Treasury chests go in the Citadel's world.");
                        return;
                    }
                    if (!l.contains(key(b))) l.add(key(b));
                    EvadeHCF.msg(p, "Treasury chest added (" + l.size() + " now). Put them in the hidden chamber or the towers, never on the cap floor.");
                } else {
                    l.remove(key(b));
                    EvadeHCF.msg(p, "Treasury chest removed (" + l.size() + " left).");
                }
                data.set("citadel.chests", l);
                dirty = true;
                flush();
            }
            case "restock" -> EvadeHCF.msg(s, "Restocked " + restock() + " treasury chests.");
            case "holder" -> {
                if (a.length > 1 && a[1].equalsIgnoreCase("none")) data.set("citadel.holder", null);
                else if (a.length > 1) {
                    Team nt = null;
                    for (Team x : hcf.teams.values()) if (x.name.equalsIgnoreCase(a[1])) nt = x;
                    if (nt == null) {
                        EvadeHCF.bad(s, "No team " + a[1] + ".");
                        return;
                    }
                    data.set("citadel.holder", nt.id);
                    data.set("citadel.holder-name", nt.name);
                }
                dirty = true;
                flush();
                EvadeHCF.msg(s, "Treasury holder: " + (citadelHolder() == null ? "none" : citadelHolder().name));
            }
            case "list" -> {
                for (String x : l) s.sendMessage(EvadeHCF.c(" &7" + x));
                if (l.isEmpty()) EvadeHCF.msg(s, "No treasury chests yet. Look at a chest and /events treasury add.");
            }
            default -> EvadeHCF.bad(s, "/events treasury status | add | remove | list | restock | holder <team|none>");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTreasuryOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        Location l = e.getInventory().getLocation();
        if (l == null || !isTreasury(l.getBlock())) return;
        if (EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE) return;
        Team t = citadelHolder();
        if (t == null || hcf.team(p) != t) {
            e.setCancelled(true);
            EvadeHCF.bad(p, t == null ? "Nobody holds the Citadel. Win the Saturday siege to own this treasury." : "This treasury belongs to &f" + t.name
                    + "&c, the Citadel holders. Take the Citadel on Saturday to make it yours.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTreasuryBreak(BlockBreakEvent e) {
        if (isTreasury(e.getBlock()) && e.getPlayer().getGameMode() != GameMode.CREATIVE) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "The Citadel treasury can't be broken.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTreasuryExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::isTreasury);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTreasuryHopper(InventoryMoveItemEvent e) {
        Location l = e.getSource().getLocation();
        if (l != null && isTreasury(l.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTreasuryNeighbour(BlockPlaceEvent e) {
        Material m = e.getBlockPlaced().getType();
        if (m != Material.CHEST && m != Material.TRAPPED_CHEST && m != Material.HOPPER) return;
        for (org.bukkit.block.BlockFace f : new org.bukkit.block.BlockFace[]{org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH,
                org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST, org.bukkit.block.BlockFace.UP})
            if (isTreasury(e.getBlockPlaced().getRelative(f))) {
                e.setCancelled(true);
                return;
            }
    }

    // ================================================================ the weekly recap

    private void recapTick() {
        if (!on("weekly-recap.enabled")) return;
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        DayOfWeek day;
        try {
            day = DayOfWeek.valueOf(hcf.getConfig().getString("events-max.weekly-recap.day", "SUNDAY").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            day = DayOfWeek.SUNDAY;
        }
        String at = hcf.getConfig().getString("events-max.weekly-recap.time", "23:00");
        if (now.getDayOfWeek() != day || !EvadeHCF.hm(now).equals(at) || weekId().equals(data.getString("recap-done"))) return;
        data.set("recap-done", weekId());
        dirty = true;
        recap(null);
    }

    /** The week so far: top 3 teams (HCF event wins), top HCF player, top KitPvP arena player. */
    void recap(CommandSender only) {
        String w = "week." + weekId();
        List<String> lines = new ArrayList<>();
        ConfigurationSection ts = data.getConfigurationSection(w + ".team");
        if (ts != null) {
            List<Map.Entry<String, Integer>> rows = new ArrayList<>();
            for (String id : ts.getKeys(false)) rows.add(Map.entry(id, ts.getInt(id)));
            rows.sort((x, y) -> y.getValue() - x.getValue());
            String[] medal = {"&6#1", "&7#2", "&c#3"};
            for (int i = 0; i < Math.min(3, rows.size()); i++)
                lines.add(" " + medal[i] + " &c" + data.getString(w + ".team-name." + rows.get(i).getKey(), "?") + " &f" + rows.get(i).getValue() + " &7event wins");
        }
        for (String realm : new String[]{"hcf", "kp"}) {
            ConfigurationSection ps = data.getConfigurationSection(w + ".player." + realm);
            if (ps == null) continue;
            String best = null;
            int bn = 0;
            for (String u : ps.getKeys(false))
                if (ps.getInt(u + ".total") > bn) {
                    bn = ps.getInt(u + ".total");
                    best = ps.getString(u + ".name", "?");
                }
            if (best != null) lines.add(" " + (realm.equals("hcf") ? "&cHCF MVP" : "&6Arena MVP") + " &f" + best + " &7(" + bn + " wins)");
        }
        if (lines.isEmpty()) lines.add(" &7No events were won this week.");
        List<CommandSender> to = new ArrayList<>();
        if (only != null) to.add(only);
        else to.addAll(Bukkit.getOnlinePlayers());
        for (CommandSender s : to) {
            s.sendMessage(EvadeHCF.c("&4&m        &r &c&lTHIS WEEK'S EVENT CHAMPIONS &4&m        "));
            for (String l : lines) s.sendMessage(EvadeHCF.c(l));
        }
        if (only == null) {
            StringBuilder d = new StringBuilder(":calendar: **This week's event champions**");
            for (String l : lines) d.append("\n").append(strip(l).trim());
            EvadeHCF.discord(d.toString());
        }
    }

    // ================================================================ the Purge (once a map, the day before EOTW)

    /**
     * John's pick (Dec 15): one Purge hour a map, starting events-max.purge.hours-before-eotw (24) before the scheduled
     * EOTW, lasting events-max.purge.minutes (60). Warnings at 10, 5 and 1 minutes. While it runs every team counts as
     * raidable (Team.purge); DTR, claims and deathbans are not changed, so everything goes back when it ends.
     * No EOTW scheduled = no automatic Purge (staff can still /events purge start).
     */
    private void purgeTick() {
        long end = data.getLong("purge.ends", 0), now = System.currentTimeMillis();
        if (end > 0) {
            Team.purge = true;
            long left = (end - now) / 1000;
            if (left == 600 || left == 300 || left == 60) EvadeHCF.hcfCast(EvadeHCF.c("&4&lPURGE &7ends in &f" + (left / 60) + " minute" + (left == 60 ? "" : "s") + "&7."));
            if (now >= end || hcf.eotw) endPurge();
            return;
        }
        Team.purge = false;
        if (!on("purge.enabled") || hcf.seasons == null || mapId().equals(data.getString("purge.done-map"))) return;
        long toEotw = hcf.seasons.secsUntil("eotw-schedule");
        if (toEotw < 0) return;
        long toStart = toEotw - cfg("purge.hours-before-eotw", 24) * 3600L;
        if (toStart == 600 || toStart == 300 || toStart == 60) {
            EvadeHCF.hcfCast(EvadeHCF.c("&4&lPURGE &7starts in &f" + (toStart / 60) + " minute" + (toStart == 60 ? "" : "s") + "&7: every team will be &4&lRAIDABLE &7for "
                    + cfg("purge.minutes", 60) + " minutes. Guard your base."));
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.7f, toStart == 60 ? 1.6f : 1.0f);
            if (toStart == 600) EvadeHCF.discord(":rotating_light: The Purge starts on the HCF map in 10 minutes: every team is raidable for " + cfg("purge.minutes", 60) + " minutes.");
        }
        if (toStart <= 0 && toStart > -cfg("purge.minutes", 60) * 60L) startPurge(null);
    }

    private void startPurge(CommandSender by) {
        long mins = cfg("purge.minutes", 60);
        data.set("purge.ends", System.currentTimeMillis() + mins * 60_000L);
        data.set("purge.done-map", mapId());
        dirty = true;
        flush();
        Team.purge = true;
        EvadeHCF.hcfCast(EvadeHCF.c("&4&m          &r &4&lTHE PURGE &4&m          "));
        EvadeHCF.hcfCast(EvadeHCF.c(" &cEvery team is &4&lRAIDABLE &cfor &f" + mins + " minutes&c. DTR comes back as it was when it ends."));
        EvadeHCF.titleAll("&4&lTHE PURGE", "&cEvery team is raidable for " + mins + " minutes.");
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.6f, 0.8f);
        EvadeHCF.discord(":rotating_light: **The Purge has started.** Every team on the HCF map is raidable for " + mins + " minutes.");
        if (by != null) hcf.getLogger().info(by.getName() + " started the Purge.");
    }

    private void endPurge() {
        data.set("purge.ends", null);
        dirty = true;
        flush();
        Team.purge = false;
        EvadeHCF.hcfCast(EvadeHCF.c("&4&lPURGE &7is over. Teams are only raidable at 0 DTR again."));
        EvadeHCF.discord(":shield: The Purge is over.");
    }

    boolean purgeLive() {
        return data.getLong("purge.ends", 0) > 0;
    }

    void purgeCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "status" : a[0].toLowerCase(Locale.ROOT);
        if (EvadeHCF.staff(s) && sub.equals("start")) {
            if (purgeLive()) EvadeHCF.bad(s, "The Purge is already on.");
            else if (a.length < 2 || !a[1].equalsIgnoreCase("confirm")) EvadeHCF.bad(s, "This makes every team raidable for " + cfg("purge.minutes", 60) + " minutes. Type /events purge start confirm.");
            else startPurge(s);
            return;
        }
        if (EvadeHCF.staff(s) && sub.equals("stop")) {
            if (purgeLive()) endPurge();
            else EvadeHCF.bad(s, "The Purge isn't on.");
            return;
        }
        if (purgeLive()) {
            EvadeHCF.msg(s, "&4&lThe Purge is on&7: every team is raidable for &f" + EvadeHCF.time((data.getLong("purge.ends") - System.currentTimeMillis()) / 1000) + "&7.");
            return;
        }
        long toEotw = hcf.seasons == null ? -1 : hcf.seasons.secsUntil("eotw-schedule");
        long toStart = toEotw < 0 ? -1 : toEotw - cfg("purge.hours-before-eotw", 24) * 3600L;
        EvadeHCF.msg(s, mapId().equals(data.getString("purge.done-map")) ? "The Purge already happened this map."
                : toStart > 0 ? "The Purge starts in &f" + EvadeHCF.time(toStart) + " &7(the day before EOTW) and lasts " + cfg("purge.minutes", 60) + " minutes."
                : "The Purge runs once a map, the day before EOTW. EOTW isn't scheduled yet.");
    }
}
