package com.evaderaid.hcf;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.*;

import java.util.*;

/**
 * X47: the sidebar scoreboard, one layout per realm (HCF, KitPvP, hub). Flicker-free: each line is a team whose prefix
 * changes, so the client never redraws the whole board. Refreshed every 10 ticks. TAB's own scoreboard must stay off
 * (TAB keeps the tab list). Players turn it off in /settings.
 */
final class Sidebar implements Listener {
    private static final int MAX = 15;
    private final StaffPlus sp;
    private final Map<UUID, Board> boards = new HashMap<>();

    private static final class Board {
        final Scoreboard sb;
        final Objective obj;
        final String[] shown = new String[MAX];
        int lines;
        String realm = "";

        Board(Scoreboard sb, Objective obj) {
            this.sb = sb;
            this.obj = obj;
        }
    }

    Sidebar(StaffPlus sp) {
        this.sp = sp;
        long every = Math.max(2, sp.cfg("sidebar").getLong("refresh-ticks", 10));
        Bukkit.getScheduler().runTaskTimer(sp.hcf, this::tick, 40L, every);
    }

    private static String entry(int i) {
        return "§" + "0123456789abcde".charAt(i) + "§r";
    }

    private Board board(Player p) {
        Board b = boards.get(p.getUniqueId());
        if (b != null && p.getScoreboard() == b.sb) return b;
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective o = sb.registerNewObjective("evade_sidebar", Criteria.DUMMY, EvadeHCF.c("&c&lEVADE"));
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        o.numberFormat(NumberFormat.blank());
        b = new Board(sb, o);
        boards.put(p.getUniqueId(), b);
        p.setScoreboard(sb);
        return b;
    }

    void refresh(Player p) {
        if (!sp.settings.sidebar(p.getUniqueId())) {
            if (boards.remove(p.getUniqueId()) != null) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            return;
        }
        draw(p);
    }

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                refresh(p);
            } catch (Throwable t) {
                sp.hcf.getLogger().warning("Sidebar for " + p.getName() + ": " + t);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTaskLater(sp.hcf, () -> {
            if (e.getPlayer().isOnline()) refresh(e.getPlayer());
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        boards.remove(e.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- layouts

    private void draw(Player p) {
        List<String> l = new ArrayList<>();
        String realm;
        String title;
        EvadeHCF h = sp.hcf;
        if (h.hub != null && h.hub.in(p)) {
            realm = "hub";
            title = "&c&lEVADE &7Network";
            hub(p, l);
        } else if (h.kitpvp != null && h.kitpvp.in(p)) {
            realm = "kitpvp";
            title = "&c&lEVADE &f&lKitPvP";
            kitpvp(p, l);
        } else {
            realm = "hcf";
            title = "&c&lEVADE &f&lHCF";
            hcf(p, l);
        }
        Board b = board(p);
        if (!realm.equals(b.realm)) {
            b.realm = realm;
            b.obj.displayName(EvadeHCF.c(title));
        }
        String bar = "&7&m                    ";
        l.add(0, bar);
        l.add(bar);
        l.add(sp.cfg("sidebar").getString("footer", "&cplay.evadenetwork.com"));
        while (l.size() > MAX) l.remove(l.size() - 3); // drop the least important body lines, keep the bars and footer
        for (int i = 0; i < MAX; i++) {
            String want = i < l.size() ? l.get(i) : null;
            String key = entry(i);
            org.bukkit.scoreboard.Team t = b.sb.getTeam("l" + i);
            if (want == null) {
                if (b.shown[i] != null) {
                    b.sb.resetScores(key);
                    b.shown[i] = null;
                }
                continue;
            }
            if (t == null) {
                t = b.sb.registerNewTeam("l" + i);
                t.addEntry(key);
            }
            if (!want.equals(b.shown[i])) {
                t.prefix(EvadeHCF.c(want));
                b.shown[i] = want;
            }
            Score s = b.obj.getScore(key);
            if (!s.isScoreSet() || s.getScore() != MAX - i) s.setScore(MAX - i);
        }
        b.lines = l.size();
    }

    private static String time(long ms) {
        return EvadeHCF.time(Math.max(0, (ms + 999) / 1000));
    }

    private void hcf(Player p, List<String> l) {
        EvadeHCF h = sp.hcf;
        UUID u = p.getUniqueId();
        long now = System.currentTimeMillis();
        PlayerSettings st = sp.settings;
        if (h.sotw()) l.add("&a&lSOTW &f" + time(h.sotwEnd - now));
        if (h.eotw) l.add("&4&lEOTW &cEvery team is raidable");
        else if (st.section(u, "map") && h.seasons != null) {
            // 1.61.0 (guide item 4): the map countdown, once an EOTW date is set
            long left = h.seasons.secsUntil("eotw-schedule");
            if (left > 0) l.add("&4&lMap ends &f" + EvadeHCF.time(left));
        }
        if (st.section(u, "timers")) {
            Long c = h.combat.get(u);
            if (c != null && c > now) l.add("&c&lCombat &f" + time(c - now));
            Long pe = h.pearl.get(u);
            if (pe != null && pe > now) l.add("&e&lPearl &f" + time(pe - now));
            Long ga = h.gapple.get(u);
            if (ga != null && ga > now) l.add("&6&lApple &f" + time(ga - now));
            if (h.hasPvpTimer(p)) l.add("&a&lPvP Timer &f" + EvadeHCF.time(h.pvpTimer.getOrDefault(u, 0)));
        }
        if (st.section(u, "class")) {
            String cl = h.classes == null ? null : h.classes.hud(p);
            if (cl != null) l.add(cl);
            String tb = h.teamBuffs == null ? null : h.teamBuffs.hud(p);
            if (tb != null) l.add(tb);
            String fb = h.farmBoost == null ? null : h.farmBoost.hud(p);
            if (fb != null) l.add(fb);
            String op = h.outpost == null ? null : h.outpost.hud(p);
            if (op != null) l.add(op);
            String np = h.netherOutpost == null ? null : h.netherOutpost.hud(p);
            if (np != null) l.add(np);
        }
        if (st.section(u, "events")) {
            // events: same rule as the action bar, only for players near them
            String k = h.koth.hud();
            if (k != null && EvadeHCF.nearEvent(p, h.koth.focus())) l.add(k);
            String cq = h.conquest.hud();
            if (cq != null && EvadeHCF.nearEvent(p, h.conquest.focus())) l.add(cq);
            String ci = h.community == null ? null : h.community.hud();
            if (ci != null && EvadeHCF.nearEvent(p, h.community.citadelFocus())) l.add(ci);
            if (h.eventsPlus != null) {
                String sx = h.eventsPlus.stairHud();
                if (sx != null && EvadeHCF.nearEvent(p, h.eventsPlus.stairFocus())) l.add(sx);
                String co = h.eventsPlus.coreHud();
                if (co != null && EvadeHCF.nearEvent(p, h.eventsPlus.coreFocus())) l.add(co);
            }
            String g = h.guide51 == null ? null : h.guide51.hud(p);
            if (g != null) l.add(g);
        }
        if (st.section(u, "team")) {
            if (!l.isEmpty()) l.add(" ");
            Team t = h.team(p);
            if (t == null) l.add("&7Team: &fNone &8(/f create)");
            else {
                l.add("&7Team: &f" + t.name + " &8(" + h.onlineCount(t) + "/" + t.members.size() + ")");
                String dtr = (t.raidable() ? "&4&l" : t.dtr < h.maxDtr(t) ? "&e" : "&a") + EvadeHCF.dtr(t.dtr) + "&7/" + EvadeHCF.dtr(h.maxDtr(t));
                long regen = t.regenAt - now;
                l.add("&7DTR: " + dtr + (t.raidable() ? " &4RAIDABLE" : "") + (regen > 0 && t.dtr < h.maxDtr(t) ? " &8Regen " + time(regen) : ""));
                if (!t.raidable() && t.dtr <= 1.0) l.add("&c&lOne death from raidable");
            }
            String fo = h.extras == null ? null : h.extras.focusHud(p);
            if (fo != null) l.add(fo);
        }
        if (st.section(u, "zone")) {
            Location loc = p.getLocation();
            String zone = h.zoneName(loc);
            if (st.sidebarCoords(u)) l.add("&7" + EvadeHCF.strip(zone) + " &8(" + loc.getBlockX() + ", " + loc.getBlockZ() + ")");
            else l.add("&7" + EvadeHCF.strip(zone));
        }
        if (l.isEmpty()) l.add("&8Everything is hidden &7(/settings)");
    }

    private void kitpvp(Player p, List<String> l) {
        EvadeHCF h = sp.hcf;
        KitPvp kp = h.kitpvp;
        l.add("&7Kills: &a" + kp.placeholder(p, "kp_kills") + " &8| &7Deaths: &c" + kp.placeholder(p, "kp_deaths"));
        l.add("&7Streak: &f" + kp.placeholder(p, "kp_streak") + " &8(Best " + kp.placeholder(p, "kp_best") + ")");
        l.add("&7K/D: &f" + kp.placeholder(p, "kp_kdr"));
        if (kp.extras != null) {
            UUID u = p.getUniqueId();
            l.add("&7Coins: &e" + kp.extras.coins(u));
            l.add("&7Level: &b" + kp.extras.level(u));
        }
        String combat = kp.placeholder(p, "kp_combat");
        if (combat != null && !combat.contains("Safe")) l.add("&c&lCombat &f" + EvadeHCF.strip(combat));
        if (kp.extras != null) {
            try {
                l.add(" ");
                l.add("&d&lEvent &f" + kp.extras.eventLine());
            } catch (Throwable ignored) {
            }
        }
        l.add("&7Online here: &f" + kp.placeholder(p, "kp_online"));
    }

    private void hub(Player p, List<String> l) {
        EvadeHCF h = sp.hcf;
        if (h.ranks != null) {
            String rank = h.ranks.placeholder(p, "rank");
            l.add("&7Rank: " + (rank == null || org.bukkit.ChatColor.stripColor(org.bukkit.ChatColor.translateAlternateColorCodes('&', rank)).isBlank() ? "&fMember" : rank));
            l.add("&7Playtime: &f" + h.ranks.placeholder(p, "playtime"));
            String next = h.ranks.placeholder(p, "next_rank");
            if (next != null && !next.isBlank()) l.add("&7Next: &f" + next);
            l.add(" ");
        }
        int hcf = 0, kit = 0, hub = 0;
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (h.hub != null && h.hub.in(o)) hub++;
            else if (h.kitpvp != null && h.kitpvp.in(o)) kit++;
            else hcf++;
        }
        l.add("&c&lHCF &f" + hcf + " &7online");
        l.add("&b&lKitPvP &f" + kit + " &7online");
        l.add("&7Hub &f" + hub + " &7online");
    }
}
