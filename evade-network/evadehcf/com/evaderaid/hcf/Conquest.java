package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.util.*;

/**
 * Conquest: every KOTH zone is live at once. A team that holds a zone on its own for the cap time scores points;
 * the first team to the target wins. Also builds the four event pads in the warzone that KOTH and Conquest use.
 */
final class Conquest {
    private final EvadeHCF hcf;
    private boolean on;
    private final Map<String, Integer> score = new HashMap<>(); // team id -> points
    private final Map<String, String> holder = new HashMap<>(); // zone -> team id
    private final Map<String, Integer> held = new HashMap<>();  // zone -> seconds held
    private BossBar bar;
    private final int target, capSec, perCap, deathCost;
    private final DayOfWeek day;
    private final String at;
    private String lastSlot = "";
    /** The capture shrines at the Conquest Grounds. Empty means fall back to the KOTH zones. */
    private final List<Koth.Zone> points = new ArrayList<>();

    Conquest(EvadeHCF hcf) {
        this.hcf = hcf;
        var c = hcf.getConfig();
        target = c.getInt("conquest.points-to-win", 300); // O71 (John: 20-40 min games)
        capSec = c.getInt("conquest.cap-seconds", 30);
        perCap = c.getInt("conquest.points-per-cap", 2);
        deathCost = c.getInt("conquest.death-penalty", 10);
        DayOfWeek d;
        try {
            d = DayOfWeek.valueOf(c.getString("conquest.day", "SUNDAY").toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            d = DayOfWeek.SATURDAY;
        }
        day = d;
        at = c.getString("conquest.time", "18:00");
        var y = hcf.pendingKoth;
        if (y != null && y.isConfigurationSection("conquest-points")) {
            var s = y.getConfigurationSection("conquest-points");
            for (String k : s.getKeys(false)) {
                var z = s.getConfigurationSection(k);
                points.add(new Koth.Zone(k, z.getString("world"), z.getInt("x1"), z.getInt("y1"), z.getInt("z1"), z.getInt("x2"), z.getInt("y2"), z.getInt("z2")));
            }
        }
    }

    List<Koth.Zone> points() {
        return points;
    }

    List<Koth.Zone> zones() {
        return points.isEmpty() ? hcf.koth.zoneList() : points;
    }

    void setPoints(List<Koth.Zone> l) {
        points.clear();
        points.addAll(l);
        hcf.save();
    }

    void save(org.bukkit.configuration.file.YamlConfiguration y) {
        for (Koth.Zone z : points) {
            String b = "conquest-points." + z.name() + ".";
            y.set(b + "world", z.world());
            y.set(b + "x1", z.x1());
            y.set(b + "y1", z.y1());
            y.set(b + "z1", z.z1());
            y.set(b + "x2", z.x2());
            y.set(b + "y2", z.y2());
            y.set(b + "z2", z.z2());
        }
    }

    private long startedAt = System.currentTimeMillis();

    boolean running() {
        return on;
    }

    long secsNext() {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String[] p = at.split(":");
        ZonedDateTime t = now.withHour(Integer.parseInt(p[0].trim())).withMinute(Integer.parseInt(p[1].trim())).withSecond(0).withNano(0);
        while (t.getDayOfWeek() != day || !t.isAfter(now)) t = t.plusDays(1);
        return java.time.Duration.between(now, t).getSeconds();
    }

    String next() {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String[] p = at.split(":");
        ZonedDateTime t = now.withHour(Integer.parseInt(p[0].trim())).withMinute(Integer.parseInt(p[1].trim())).withSecond(0).withNano(0);
        while (t.getDayOfWeek() != day || !t.isAfter(now)) t = t.plusDays(1);
        return day.name().charAt(0) + day.name().substring(1, 3).toLowerCase(Locale.ROOT) + " " + at + " ET &8(in " + EvadeHCF.time(java.time.Duration.between(now, t).getSeconds()) + ")";
    }

    /** The middle of the Conquest shrines. */
    org.bukkit.Location focus() {
        List<Koth.Zone> zs = zones();
        if (zs.isEmpty()) return null;
        org.bukkit.World w = Bukkit.getWorld(zs.get(0).world());
        if (w == null) return null;
        double x = 0, z = 0;
        for (Koth.Zone k : zs) {
            x += (k.x1() + k.x2()) / 2.0;
            z += (k.z1() + k.z2()) / 2.0;
        }
        return new org.bukkit.Location(w, x / zs.size(), zs.get(0).y1(), z / zs.size());
    }

    String hud() {
        if (!on) return null;
        String best = null;
        int bp = 0;
        for (Map.Entry<String, Integer> e : score.entrySet()) if (e.getValue() > bp) {
            bp = e.getValue();
            best = e.getKey();
        }
        Team t = best == null ? null : hcf.teams.get(best);
        return "&6&lConquest &f" + (t == null ? "no leader" : t.name + " " + bp + "/" + target);
    }

    void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "status" : a[0].toLowerCase(Locale.ROOT);
        if (!EvadeHCF.staff(s) || sub.equals("status")) {
            if (!on) EvadeHCF.msg(s, "Conquest isn't running. Next: &f" + next());
            else {
                EvadeHCF.msg(s, "&6Conquest &7- first team to &f" + target + "&7 points. Hold a zone alone for &f" + capSec + "s&7 for &f+" + perCap + "&7.");
                score.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(5).forEach(e -> {
                    Team t = hcf.teams.get(e.getKey());
                    if (t != null) s.sendMessage(EvadeHCF.c(" &6" + t.name + " &f" + e.getValue()));
                });
            }
            return;
        }
        switch (sub) {
            case "start" -> start();
            case "stop" -> {
                if (on) Bukkit.broadcast(EvadeHCF.c("&6&lConquest &7was stopped."));
                stop();
            }
            default -> EvadeHCF.bad(s, "/conquest status | start | stop");
        }
    }

    void start() {
        if (on) return;
        if (zones().size() < 2) {
            hcf.getLogger().warning("Conquest needs at least 2 KOTH zones (/hcf buildevents).");
            return;
        }
        hcf.koth.command(Bukkit.getConsoleSender(), new String[]{"stop"});
        on = true;
        startedAt = System.currentTimeMillis();
        score.clear();
        holder.clear();
        held.clear();
        bar = Bukkit.createBossBar("§6§lCONQUEST §7- first to §f" + target, BarColor.YELLOW, BarStyle.SEGMENTED_10);
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.8f, 1f);
        EvadeHCF.syncBar(bar, focus());
        Bukkit.broadcast(EvadeHCF.c("&6&m          &r &6&lCONQUEST &6&m          "));
        Bukkit.broadcast(EvadeHCF.c((points.isEmpty() ? " &7Every KOTH is live." : " &7All four shrines at the &6Conquest Grounds &7(south road) are live.") + " Hold one with only your team on it for &f" + capSec + "s &7to score &f+" + perCap + "&7."));
        for (Koth.Zone z : zones()) Bukkit.broadcast(EvadeHCF.c(" &6● &f" + z.name() + " &7at " + z.where()));
        Bukkit.broadcast(EvadeHCF.c(" &7First team to &f" + target + " &7points wins. A death costs your team &f" + deathCost + "&7."));
    }

    private void stop() {
        on = false;
        if (bar != null) bar.removeAll();
        bar = null;
    }

    /** A death in the map costs the dead player's team points while Conquest runs. */
    void onDeath(Player p) {
        onDeath(p.getUniqueId());
    }

    void onDeath(UUID p) {
        if (!on) return;
        Team t = hcf.team(p);
        if (t != null && score.containsKey(t.id)) score.put(t.id, Math.max(0, score.get(t.id) - deathCost));
    }

    void tick() {
        // weekly schedule
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String slot = now.toLocalDate() + " " + at;
        String hm = String.format("%02d:%02d", now.getHour(), now.getMinute());
        if (!on && now.getDayOfWeek() == day && hm.equals(at) && !slot.equals(lastSlot) && !hcf.sotw()) {
            lastSlot = slot;
            start();
        }
        if (!on) hcf.preWarn("&6&lConquest", t -> t.getDayOfWeek() == day && EvadeHCF.hm(t).equals(at));
        if (!on) return;
        int maxMin = hcf.getConfig().getInt("conquest.max-minutes", 90);
        if (maxMin > 0 && System.currentTimeMillis() - startedAt > maxMin * 60_000L) {
            Bukkit.broadcast(EvadeHCF.c("&6&lConquest &7ended with no winner after " + maxMin + " minutes."));
            stop();
            return;
        }
        for (Koth.Zone z : zones()) {
            Set<Team> in = new HashSet<>();
            boolean loner = false;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!z.in(p.getLocation()) || !hcf.canCap(p)) continue;
                Team t = hcf.team(p);
                if (t == null) loner = true;
                else in.add(t);
            }
            String key = z.name();
            if (in.size() != 1 || loner) {
                if (holder.remove(key) != null) held.remove(key);
                continue;
            }
            Team t = in.iterator().next();
            if (!t.id.equals(holder.get(key))) {
                holder.put(key, t.id);
                held.put(key, 0);
                hcf.teamMsg(t, "Your team is capping &6" + z.name() + "&a in Conquest.");
                continue;
            }
            int s = held.merge(key, 1, Integer::sum);
            if (s >= capSec) {
                held.put(key, 0);
                int pts = score.merge(t.id, perCap, Integer::sum);
                Bukkit.broadcast(EvadeHCF.c("&6&lConquest &c" + t.name + " &7captured &f" + z.name() + " &7(" + pts + "/" + target + ")"));
                if (pts >= target) {
                    win(t);
                    return;
                }
            }
        }
        if (bar != null) {
            int bp = score.values().stream().max(Integer::compare).orElse(0);
            bar.setProgress(Math.min(1, bp / (double) target));
            String h = hud();
            bar.setTitle(org.bukkit.ChatColor.translateAlternateColorCodes('&', h == null ? "Conquest" : h));
            EvadeHCF.syncBar(bar, focus());
        }
    }

    private void win(Team t) {
        Bukkit.broadcast(EvadeHCF.c("&6&m          &r &6&lCONQUEST WON &6&m          "));
        Bukkit.broadcast(EvadeHCF.c(" &c" + t.name + " &7won Conquest!"));
        for (Player o : Bukkit.getOnlinePlayers()) o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 0.9f);
        hcf.extras.points.merge(t.id, hcf.getConfig().getInt("points.conquest", 30), Integer::sum);
        org.bukkit.World cw = hcf.world();
        for (Player m : Extras.took(hcf, t, cw == null ? null : new org.bukkit.Location(cw, 0, 64, hcf.getConfig().getInt("conquest.z", 232)))) {
            hcf.shop.add(m, hcf.getConfig().getInt("shards.per-conquest", 50), "Conquest");
            hcf.spawnExtras.giveKey(m, 2, 1, "Conquest win");
            if (hcf.progress != null) hcf.progress.eventWin(m);
            hcf.extras.giveLife(m.getUniqueId(), 1);
        }
        EvadeHCF.titleAll("&6&lCONQUEST WON", "&c" + t.name);
        for (String cmd : hcf.getConfig().getStringList("conquest.rewards"))
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{team}", t.name));
        if (hcf.eventsMax != null) hcf.eventsMax.won("conquest", "Conquest", t, null, cw == null ? null : new org.bukkit.Location(cw, 0, 64, hcf.getConfig().getInt("conquest.z", 232)));
        stop();
        hcf.save();
    }

    // ================================================================ event pads

    private static final String[][] PADS = {{"Ember", "1", "-1"}, {"Ash", "1", "1"}, {"Obsidian", "-1", "1"}, {"Crimson", "-1", "-1"}};

    /** Builds four flat KOTH pads on the diagonals of the warzone and registers them as KOTH zones. */
    void buildPads(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int d = hcf.getConfig().getInt("event-pads.distance", 200);
        for (String[] p : PADS) {
            int cx = d * Integer.parseInt(p[1]), cz = d * Integer.parseInt(p[2]);
            w.getChunkAt(cx >> 4, cz >> 4).load(true);
            int y = Math.max(w.getSeaLevel(), w.getHighestBlockYAt(cx, cz, HeightMap.MOTION_BLOCKING_NO_LEAVES));
            int R = 12;
            for (int x = cx - R; x <= cx + R; x++)
                for (int z = cz - R; z <= cz + R; z++) {
                    double dist = Math.hypot(x - cx, z - cz);
                    if (dist > R + 0.5) continue;
                    for (int yy = y + 1; yy <= y + 25; yy++) w.getBlockAt(x, yy, z).setType(Material.AIR, false);
                    for (int yy = y - 1; yy >= y - 12; yy--) {
                        Block b = w.getBlockAt(x, yy, z);
                        if (b.getType().isSolid() && !b.isLiquid()) break;
                        b.setType(Material.STONE, false);
                    }
                    Material top = dist <= 2.6 ? Material.RED_CONCRETE
                            : dist <= 3.6 ? Material.GOLD_BLOCK
                            : dist > R - 1.2 ? Material.POLISHED_BLACKSTONE_BRICKS
                            : ((x + z) & 1) == 0 ? Material.RED_NETHER_BRICKS : Material.BLACKSTONE;
                    w.getBlockAt(x, y, z).setType(top, false);
                }
            // corner pillars with lanterns so the pad is easy to spot
            for (int[] o : new int[][]{{-8, -8}, {8, -8}, {-8, 8}, {8, 8}}) {
                for (int yy = 1; yy <= 4; yy++) w.getBlockAt(cx + o[0], y + yy, cz + o[1]).setType(Material.POLISHED_BLACKSTONE_BRICK_WALL);
                w.getBlockAt(cx + o[0], y + 5, cz + o[1]).setType(Material.SHROOMLIGHT);
            }
            hcf.koth.addZone(new Koth.Zone(p[0], w.getName(), cx - 3, y - 1, cz - 3, cx + 3, y + 5, cz + 3));
            if (by != null) EvadeHCF.msg(by, "Built KOTH &9" + p[0] + " &7at " + cx + ", " + y + ", " + cz + ".");
        }
        hcf.save();
    }
}
