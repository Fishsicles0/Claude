package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;

/**
 * Server-list voting (NuVotifier). Every vote on a listing site gives 1 Common Key (KitPvP crates), at most once per
 * site per cooldown, so a site that sends a vote twice pays once. Nothing here can be bought.
 * <ul>
 * <li>/vote: clickable links to every site, with which ones you've done today, your streak and month count.
 * /vote &lt;number&gt; still votes in a community poll (Community), so polls keep working.</li>
 * <li>/vote top: this month's top voters and last month's winner.</li>
 * <li>Votes for a name that has never joined wait in pending until that name joins (no Mojang lookup on the main thread).</li>
 * <li>Vote party: every N votes server-wide, each online player (one per IP) gets 1 Common Key.</li>
 * <li>Cosmetic titles (KitPvP /titles): Voter (25 votes), Loyal Voter (100), Top Voter (last month's #1).</li>
 * <li>Reminder on join and hourly for players who haven't voted today.</li>
 * </ul>
 * Owner: /vote setlink &lt;site&gt; &lt;url&gt; (evadehcf.admin) sets the link players click, no file editing.
 * Config (all optional, defaults shown): votes.enabled true, votes.keys-per-vote 1, votes.coins-per-vote 0,
 * votes.site-cooldown-hours 20, votes.party-goal 50, votes.remind-minutes 60.
 */
final class Votes implements Listener {
    record Site(String id, String name, String match) {}

    /** Longest match token first, so "topminecraftservers" is never read as "minecraftservers". */
    static final List<Site> SITES = List.of(
            new Site("mcmp", "Minecraft-MP", "minecraftmp"),
            new Site("mcso", "MinecraftServers.org", "minecraftserversorg"),
            new Site("mcsl", "Minecraft Server List", "minecraftserverlist"),
            new Site("pmc", "Planet Minecraft", "planetminecraft"),
            new Site("topg", "TopG", "topg"),
            new Site("mcsn", "Minecraft-Server.net", "minecraftservernet"),
            new Site("tmcs", "Top Minecraft Servers", "topminecraftservers"),
            new Site("buzz", "Minecraft.buzz", "minecraftbuzz"));

    static final String[][] TITLES = {
            {"voter", "&aVoter", "25 votes in total"},
            {"loyal", "&2Loyal Voter", "100 votes in total"},
            {"top", "&6Top Voter", "Most votes last month"}};

    static Votes instance;

    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;
    private final ZoneId zone = ZoneId.of("America/New_York");
    private final Map<UUID, Long> lastCast = new HashMap<>();
    boolean hooked;

    Votes(EvadeHCF hcf) {
        this.hcf = hcf;
        instance = this;
        file = new File(hcf.getDataFolder(), "votes.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    void start() {
        hook();
        rollMonth();
        long every = Math.max(10, hcf.getConfig().getInt("votes.remind-minutes", 60)) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            rollMonth();
            for (Player p : Bukkit.getOnlinePlayers()) if (doneToday(p.getUniqueId()) == 0) remind(p);
        }, every, every);
    }

    private boolean on() {
        return hcf.getConfig().getBoolean("votes.enabled", true);
    }

    void save() {
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("votes.yml: " + e);
        }
    }

    private String p(UUID u, String key) {
        return "players." + u + "." + key;
    }

    // ================================================================ NuVotifier

    @SuppressWarnings("unchecked")
    private void hook() {
        Class<? extends Event> cls;
        try {
            cls = (Class<? extends Event>) Class.forName("com.vexsoftware.votifier.model.VotifierEvent");
        } catch (ClassNotFoundException e) {
            hcf.getLogger().info("Votes: NuVotifier not installed, /vote shows links only.");
            return;
        }
        Bukkit.getPluginManager().registerEvent(cls, this, EventPriority.NORMAL, (l, ev) -> {
            if (!cls.isInstance(ev)) return;
            try {
                Object vote = ev.getClass().getMethod("getVote").invoke(ev);
                String name = String.valueOf(vote.getClass().getMethod("getUsername").invoke(vote)).trim();
                String service = String.valueOf(vote.getClass().getMethod("getServiceName").invoke(vote)).trim();
                if (Bukkit.isPrimaryThread()) received(name, service);
                else Bukkit.getScheduler().runTask(hcf, () -> received(name, service));
            } catch (Exception ex) {
                hcf.getLogger().warning("Vote not handled: " + ex);
            }
        }, hcf);
        hooked = true;
        hcf.getLogger().info("Votes hooked: each site vote gives " + keysPerVote() + " Common Key" + (keysPerVote() == 1 ? "" : "s") + ".");
    }

    private int keysPerVote() {
        return Math.max(0, hcf.getConfig().getInt("votes.keys-per-vote", 1));
    }

    static String norm(String s) {
        String n = s == null ? "" : s.toLowerCase(Locale.ROOT);
        if (n.startsWith("www.")) n = n.substring(4);
        return n.replaceAll("[^a-z0-9]", "");
    }

    static Site site(String service) {
        String n = norm(service);
        Site best = null;
        for (Site s : SITES) if (n.startsWith(s.match()) && (best == null || s.match().length() > best.match().length())) best = s;
        return best;
    }

    /** The key a site's cooldown is stored under: the known site's id, or the cleaned-up service name. */
    static String siteKey(String service) {
        Site s = site(service);
        if (s != null) return s.id();
        String n = norm(service);
        return n.isEmpty() ? "unknown" : n.length() > 40 ? n.substring(0, 40) : n;
    }

    /** A vote came in (main thread). */
    void received(String name, String service) {
        if (!on()) return;
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            hcf.getLogger().info("Vote ignored, not a Minecraft name: '" + name + "' from " + service);
            return;
        }
        OfflinePlayer op = Bukkit.getPlayerExact(name);
        if (op == null) op = Bukkit.getOfflinePlayerIfCached(name);
        if (op == null || (!op.isOnline() && !op.hasPlayedBefore())) {
            List<String> q = new ArrayList<>(y.getStringList("pending." + name.toLowerCase(Locale.ROOT)));
            if (q.size() < 20) q.add(service + "|" + System.currentTimeMillis());
            y.set("pending." + name.toLowerCase(Locale.ROOT), q);
            save();
            hcf.getLogger().info("Vote from " + service + " for " + name + " kept until they join.");
            return;
        }
        credit(op.getUniqueId(), op.getName() == null ? name : op.getName(), service, System.currentTimeMillis());
    }

    /** Pays one vote. Returns false if this site already paid inside its cooldown. */
    boolean credit(UUID u, String name, String service, long at) {
        String sk = siteKey(service);
        long cd = Math.max(1, hcf.getConfig().getInt("votes.site-cooldown-hours", 20)) * 3_600_000L;
        long last = y.getLong(p(u, "last." + sk), 0);
        if (at - last < cd && at >= last) {
            hcf.getLogger().info("Vote from " + service + " for " + name + " already paid " + EvadeHCF.time((at - last) / 1000) + " ago, skipped.");
            return false;
        }
        y.set(p(u, "name"), name);
        y.set(p(u, "last." + sk), at);
        y.set(p(u, "total"), y.getInt(p(u, "total")) + 1);
        String month = YearMonth.now(zone).toString();
        y.set(p(u, "month." + month), y.getInt(p(u, "month." + month)) + 1);
        long today = LocalDate.now(zone).toEpochDay(), lastDay = y.getLong(p(u, "last-day"), Long.MIN_VALUE);
        if (lastDay != today) {
            y.set(p(u, "streak"), lastDay == today - 1 ? y.getInt(p(u, "streak")) + 1 : 1);
            y.set(p(u, "last-day"), today);
            y.set(p(u, "best-streak"), Math.max(y.getInt(p(u, "best-streak")), y.getInt(p(u, "streak"))));
        }
        int keys = keysPerVote(), coins = Math.max(0, hcf.getConfig().getInt("votes.coins-per-vote", 0));
        KpExtras ex = hcf.kitpvp == null ? null : hcf.kitpvp.extras;
        if (ex != null) {
            if (keys > 0) ex.giveKey(u, KpExtras.Key.COMMON, keys);
            if (coins > 0) ex.addCoins(u, coins);
            ex.save();
        } else if (keys > 0) {
            y.set(p(u, "owed-keys"), y.getInt(p(u, "owed-keys")) + keys); // KitPvP not loaded: paid on next join
        }
        Site s = site(service);
        String sn = s != null ? s.name() : service;
        int done = doneToday(u), of = linkedSites().size();
        Player pl = Bukkit.getPlayer(u);
        if (pl != null) {
            EvadeHCF.msg(pl, "&aThanks for voting on &f" + sn + "&a! &7+1 KitPvP Common Key " + (of > 0 ? "&8(&f" + done + "&7/" + of + " sites today&8) " : "")
                    + "&7Streak: &6" + y.getInt(p(u, "streak")) + " day" + (y.getInt(p(u, "streak")) == 1 ? "" : "s"));
            pl.playSound(pl.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
        }
        long now = System.currentTimeMillis();
        if (now - lastCast.getOrDefault(u, 0L) > 10 * 60_000L) {
            lastCast.put(u, now);
            Bukkit.broadcast(EvadeHCF.c("&c&lVOTE &8» &f" + name + " &7voted on &f" + sn + " &7and got a &aKitPvP Common Key&7. ")
                    .append(EvadeHCF.c("&e&n/vote").clickEvent(ClickEvent.runCommand("/vote")).hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Vote too: free key on every site")))));
        }
        titleUnlocks(u, pl);
        party(name);
        save();
        return true;
    }

    private void titleUnlocks(UUID u, Player pl) {
        int t = y.getInt(p(u, "total"));
        if (pl == null) return;
        if (t == 25) EvadeHCF.msg(pl, "&6New title: &8[&aVoter&8] &7(wear it in KitPvP with &f/titles&7)");
        if (t == 100) EvadeHCF.msg(pl, "&6New title: &8[&2Loyal Voter&8] &7(wear it in KitPvP with &f/titles&7)");
    }

    // ================================================================ vote party

    private void party(String lastName) {
        int goal = hcf.getConfig().getInt("votes.party-goal", 50);
        if (goal <= 0) return;
        int n = y.getInt("party.count") + 1;
        if (n < goal) {
            y.set("party.count", n);
            if (n == goal - 10 || n == goal - 1)
                Bukkit.broadcast(EvadeHCF.c("&d&lVOTE PARTY &8» &f" + (goal - n) + " &7more vote" + (goal - n == 1 ? "" : "s") + " until everyone online gets a &aKitPvP Common Key&7! &e/vote"));
            return;
        }
        y.set("party.count", 0);
        y.set("party.total", y.getInt("party.total") + 1);
        Bukkit.broadcast(EvadeHCF.c("&d&lVOTE PARTY &8» &f" + lastName + " &7cast vote #" + goal + "! Everyone online gets a &aKitPvP Common Key &7in 10 seconds."));
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            KpExtras ex = hcf.kitpvp == null ? null : hcf.kitpvp.extras;
            Set<String> ips = new HashSet<>();
            int given = 0;
            for (Player pl : Bukkit.getOnlinePlayers()) {
                String ip = pl.getAddress() == null ? pl.getUniqueId().toString() : pl.getAddress().getAddress().getHostAddress();
                if (!ips.add(ip)) continue; // one per connection, so alts don't multiply it
                if (ex != null) ex.giveKey(pl.getUniqueId(), KpExtras.Key.COMMON, 1);
                else y.set(p(pl.getUniqueId(), "owed-keys"), y.getInt(p(pl.getUniqueId(), "owed-keys")) + 1);
                pl.playSound(pl.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.8f, 1f);
                given++;
            }
            if (ex != null) ex.save();
            save();
            Bukkit.broadcast(EvadeHCF.c("&d&lVOTE PARTY &8» &7" + given + " player" + (given == 1 ? "" : "s") + " got a &aKitPvP Common Key&7. Thanks for voting!"));
        }, 200L);
    }

    // ================================================================ month, top voters, titles

    private void rollMonth() {
        String now = YearMonth.now(zone).toString(), was = y.getString("month");
        if (was == null) {
            y.set("month", now);
            save();
            return;
        }
        if (was.equals(now)) return;
        List<Map.Entry<UUID, Integer>> top = top(was, 3);
        y.set("month", now);
        if (!top.isEmpty()) {
            UUID w = top.get(0).getKey();
            y.set("top-voter", w.toString());
            y.set("history." + was, nameOf(w) + " (" + top.get(0).getValue() + ")");
            Bukkit.broadcast(EvadeHCF.c("&6&lTOP VOTER &8» &f" + nameOf(w) + " &7voted the most in " + was + " (&f" + top.get(0).getValue()
                    + "&7) and wears &8[&6Top Voter&8] &7this month."));
        } else {
            y.set("top-voter", null);
        }
        save();
    }

    private List<Map.Entry<UUID, Integer>> top(String month, int n) {
        List<Map.Entry<UUID, Integer>> all = new ArrayList<>();
        ConfigurationSection ps = y.getConfigurationSection("players");
        if (ps != null) for (String k : ps.getKeys(false)) {
            int v = ps.getInt(k + ".month." + month);
            if (v > 0) try {
                all.add(Map.entry(UUID.fromString(k), v));
            } catch (IllegalArgumentException ignored) {
            }
        }
        all.sort((a, b) -> b.getValue() - a.getValue());
        return all.subList(0, Math.min(n, all.size()));
    }

    private String nameOf(UUID u) {
        return y.getString(p(u, "name"), "?");
    }

    /** For KpAchievements: the vote title with this id, if the player owns it. */
    String ownedTitle(UUID u, String id) {
        for (String[] t : TITLES) if (t[0].equals(id) && owns(u, id)) return t[1];
        return null;
    }

    boolean owns(UUID u, String id) {
        int total = y.getInt(p(u, "total"));
        return switch (id) {
            case "voter" -> total >= 25;
            case "loyal" -> total >= 100;
            case "top" -> u.toString().equals(y.getString("top-voter"));
            default -> false;
        };
    }

    // ================================================================ joining

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player pl = e.getPlayer();
        UUID u = pl.getUniqueId();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!pl.isOnline()) return;
            String lk = pl.getName().toLowerCase(Locale.ROOT);
            List<String> q = y.getStringList("pending." + lk);
            if (!q.isEmpty()) {
                y.set("pending." + lk, null);
                for (String v : q) {
                    int bar = v.lastIndexOf('|');
                    long at;
                    try {
                        at = Long.parseLong(v.substring(bar + 1));
                    } catch (Exception ex) {
                        at = System.currentTimeMillis();
                    }
                    credit(u, pl.getName(), bar < 0 ? v : v.substring(0, bar), at);
                }
            }
            int owed = y.getInt(p(u, "owed-keys"));
            KpExtras ex = hcf.kitpvp == null ? null : hcf.kitpvp.extras;
            if (owed > 0 && ex != null) {
                y.set(p(u, "owed-keys"), null);
                ex.giveKey(u, KpExtras.Key.COMMON, owed);
                ex.save();
                save();
            }
            if (on() && doneToday(u) < linkedSites().size()) remind(pl);
        }, 15 * 20L);
    }

    private void remind(Player pl) {
        if (!on() || linkedSites().isEmpty()) return;
        int left = linkedSites().size() - doneToday(pl.getUniqueId());
        if (left <= 0) return;
        pl.sendMessage(EvadeHCF.c("&c&lVOTE &8» &7You can vote on &f" + left + " &7site" + (left == 1 ? "" : "s") + " today, &a1 KitPvP Common Key &7each. ")
                .append(EvadeHCF.c("&e&n[Vote]").clickEvent(ClickEvent.runCommand("/vote")).hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Show the voting links")))));
    }

    // ================================================================ /vote

    private Map<String, String> links() {
        Map<String, String> m = new LinkedHashMap<>();
        ConfigurationSection l = y.getConfigurationSection("links");
        for (Site s : SITES) {
            String url = l == null ? null : l.getString(s.id());
            if (url != null && !url.isBlank()) m.put(s.id(), url);
        }
        return m;
    }

    private List<Site> linkedSites() {
        Map<String, String> l = links();
        List<Site> out = new ArrayList<>();
        for (Site s : SITES) if (l.containsKey(s.id())) out.add(s);
        return out;
    }

    private boolean votedToday(UUID u, Site s) {
        long cd = Math.max(1, hcf.getConfig().getInt("votes.site-cooldown-hours", 20)) * 3_600_000L;
        return System.currentTimeMillis() - y.getLong(p(u, "last." + s.id()), 0) < cd;
    }

    private int doneToday(UUID u) {
        int n = 0;
        for (Site s : linkedSites()) if (votedToday(u, s)) n++;
        return n;
    }

    /** Returns true if it handled the command; false hands it to the community poll. */
    boolean command(CommandSender s, String[] a, Community community) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (sub.matches("\\d+")) return false; // /vote 2 = poll option 2
        if (sub.equals("top")) {
            top(s);
            return true;
        }
        if (sub.equals("setlink") || sub.equals("links") || sub.equals("test")) {
            if (!(s.hasPermission("evadehcf.admin") || !(s instanceof Player))) {
                EvadeHCF.bad(s, "Only the owner can do that.");
                return true;
            }
            if (sub.equals("links")) {
                for (Site st : SITES)
                    s.sendMessage(EvadeHCF.c(" &f" + st.id() + " &8- &7" + st.name() + " &8- " + (links().containsKey(st.id()) ? "&a" + links().get(st.id()) : "&cno link")));
                return true;
            }
            if (sub.equals("test")) {
                if (a.length < 2) {
                    EvadeHCF.bad(s, "Use &f/vote test <player> [site]");
                    return true;
                }
                received(a[1], a.length >= 3 ? a[2] : "Test");
                EvadeHCF.msg(s, "Test vote sent for &f" + a[1] + "&7.");
                return true;
            }
            if (a.length < 2) {
                EvadeHCF.bad(s, "Use &f/vote setlink <site> <url>&c (no url removes it). Sites: " + String.join(", ", SITES.stream().map(Site::id).toList()));
                return true;
            }
            Site st = SITES.stream().filter(x -> x.id().equalsIgnoreCase(a[1])).findFirst().orElse(null);
            if (st == null) {
                EvadeHCF.bad(s, "No site '" + a[1] + "'. Sites: " + String.join(", ", SITES.stream().map(Site::id).toList()));
                return true;
            }
            if (a.length < 3) {
                y.set("links." + st.id(), null);
                save();
                EvadeHCF.msg(s, "Removed the " + st.name() + " link.");
                return true;
            }
            String url = a[2];
            if (!url.matches("https://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/\\S*)?")) {
                EvadeHCF.bad(s, "Links must start with https:// and be a web address.");
                return true;
            }
            y.set("links." + st.id(), url);
            save();
            EvadeHCF.msg(s, st.name() + " link set: &f" + url);
            return true;
        }
        show(s);
        if (community.pollRunning()) s.sendMessage(EvadeHCF.c(" &7A community poll is running too: ")
                .append(EvadeHCF.c("&e&n/poll").clickEvent(ClickEvent.runCommand("/poll"))));
        return true;
    }

    private void show(CommandSender s) {
        Map<String, String> l = links();
        s.sendMessage(EvadeHCF.c("&4&m          &r &c&lVOTE FOR EVADE NETWORK &4&m          "));
        if (l.isEmpty()) {
            s.sendMessage(EvadeHCF.c(" &7Voting links are coming soon."));
            if (s.hasPermission("evadehcf.admin")) s.sendMessage(EvadeHCF.c(" &8Owner: add them with &7/vote setlink <site> <url>"));
            return;
        }
        UUID u = s instanceof Player pl ? pl.getUniqueId() : null;
        s.sendMessage(EvadeHCF.c(" &7Every site gives you &a1 KitPvP Common Key &7(crates on the KitPvP island), once a day. Nothing on HCF. Click to open:"));
        int i = 1;
        for (Site st : linkedSites()) {
            boolean done = u != null && votedToday(u, st);
            Component line = EvadeHCF.c(" " + (done ? "&a✔ " : "&c✘ ") + "&f" + i++ + ". " + (done ? "&7" : "&e&n") + st.name());
            if (!done || u == null) line = line.clickEvent(ClickEvent.openUrl(l.get(st.id())))
                    .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Opens &f" + l.get(st.id()) + "\n&eType your Minecraft name exactly on the site")));
            else line = line.append(EvadeHCF.c(" &8(done, again in " + EvadeHCF.time(again(u, st)) + ")"));
            s.sendMessage(line);
        }
        if (u != null) {
            String month = YearMonth.now(zone).toString();
            int streak = y.getLong(p(u, "last-day"), Long.MIN_VALUE) >= LocalDate.now(zone).toEpochDay() - 1 ? y.getInt(p(u, "streak")) : 0;
            s.sendMessage(EvadeHCF.c(" &7Today: &f" + doneToday(u) + "&7/" + l.size() + "  &8|  &7Streak: &6" + streak + " day" + (streak == 1 ? "" : "s")
                    + "  &8|  &7This month: &f" + y.getInt(p(u, "month." + month)) + "  &8|  &7Total: &f" + y.getInt(p(u, "total"))));
        }
        int goal = hcf.getConfig().getInt("votes.party-goal", 50);
        if (goal > 0) s.sendMessage(EvadeHCF.c(" &dVote party: &f" + y.getInt("party.count") + "&7/" + goal + " &8(everyone online gets a KitPvP key)"));
        s.sendMessage(EvadeHCF.c(" &e&n/vote top").clickEvent(ClickEvent.runCommand("/vote top")).append(EvadeHCF.c(" &7for this month's top voters")));
    }

    private long again(UUID u, Site st) {
        long cd = Math.max(1, hcf.getConfig().getInt("votes.site-cooldown-hours", 20)) * 3_600_000L;
        return Math.max(0, (y.getLong(p(u, "last." + st.id()), 0) + cd - System.currentTimeMillis()) / 1000);
    }

    private void top(CommandSender s) {
        String month = YearMonth.now(zone).toString();
        s.sendMessage(EvadeHCF.c("&4&m        &r &6&lTOP VOTERS &7" + month + " &4&m        "));
        List<Map.Entry<UUID, Integer>> t = top(month, 10);
        if (t.isEmpty()) s.sendMessage(EvadeHCF.c(" &7No votes yet this month. Be the first: &e/vote"));
        int i = 1;
        for (Map.Entry<UUID, Integer> e : t)
            s.sendMessage(EvadeHCF.c(" " + (i == 1 ? "&6" : i <= 3 ? "&e" : "&7") + i++ + ". &f" + nameOf(e.getKey()) + " &8- &7" + e.getValue() + " vote" + (e.getValue() == 1 ? "" : "s")));
        String last = y.getString("top-voter");
        if (last != null) s.sendMessage(EvadeHCF.c(" &7Last month's winner: &6" + nameOf(UUID.fromString(last)) + " &8[&6Top Voter&8]"));
        s.sendMessage(EvadeHCF.c(" &8The month's #1 wears the &6Top Voter &8title next month."));
    }
}
