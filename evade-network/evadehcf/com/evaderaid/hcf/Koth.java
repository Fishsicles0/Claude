package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

import java.util.*;

/** King of the Hill: stand alone-ish in the cap zone until the timer hits zero. */
final class Koth implements Listener {
    record Zone(String name, String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        boolean in(Location l) {
            return l.getWorld() != null && l.getWorld().getName().equals(world)
                    && l.getBlockX() >= x1 && l.getBlockX() <= x2 && l.getBlockY() >= y1 && l.getBlockY() <= y2
                    && l.getBlockZ() >= z1 && l.getBlockZ() <= z2;
        }

        String where() {
            String dim = world.endsWith("_nether") ? " (Nether)" : world.endsWith("_the_end") ? " (End)" : "";
            return ((x1 + x2) / 2) + ", " + ((z1 + z2) / 2) + dim;
        }
    }

    private final EvadeHCF hcf;
    private final Map<String, Zone> zones = new LinkedHashMap<>();
    private Zone active;
    private int capSeconds, left;
    private UUID capper;
    private BossBar bar;

    Koth(EvadeHCF hcf) {
        this.hcf = hcf;
        if (hcf.pendingKoth != null) {
            ConfigurationSection s = hcf.pendingKoth.getConfigurationSection("koth");
            if (s != null) for (String k : s.getKeys(false)) {
                ConfigurationSection z = s.getConfigurationSection(k);
                zones.put(k.toLowerCase(Locale.ROOT), new Zone(k, z.getString("world"), z.getInt("x1"), z.getInt("y1"), z.getInt("z1"),
                        z.getInt("x2"), z.getInt("y2"), z.getInt("z2")));
            }
        }
    }

    /** Overworld zones only: terrain, roads, pads and the self-test all work on the HCF map itself. */
    List<Zone> zoneList() {
        List<Zone> o = new ArrayList<>();
        for (Zone z : zones.values()) if (z.world().equals(hcf.worldName)) o.add(z);
        return o;
    }

    /** Every zone, the Nether and End KOTHs included (O85). */
    List<Zone> allZones() {
        return new ArrayList<>(zones.values());
    }

    boolean has(String name) {
        return zones.containsKey(name.toLowerCase(Locale.ROOT));
    }

    void addZone(Zone z) {
        zones.put(z.name().toLowerCase(Locale.ROOT), z);
    }

    void removeZone(String name) {
        zones.remove(name.toLowerCase(Locale.ROOT));
    }

    Set<String> names() {
        return zones.keySet();
    }

    void save(YamlConfiguration y) {
        for (Zone z : zones.values()) {
            String b = "koth." + z.name() + ".";
            y.set(b + "world", z.world());
            y.set(b + "x1", z.x1());
            y.set(b + "y1", z.y1());
            y.set(b + "z1", z.z1());
            y.set(b + "x2", z.x2());
            y.set(b + "y2", z.y2());
            y.set(b + "z2", z.z2());
        }
    }

    /** One line per KOTH for the events menu. */
    List<String> lines() {
        List<String> out = new ArrayList<>();
        for (Zone z : zones.values())
            out.add((z == active ? "&a● &f" : "&8● &7") + z.name() + " &8- &7" + z.where() + (z == active ? " &a(live, " + EvadeHCF.time(left) + " left)" : ""));
        if (out.isEmpty()) out.add("&7No KOTHs set up yet.");
        return out;
    }

    boolean running() {
        return active != null;
    }

    /** Where the running KOTH is (null if none). */
    Location focus() {
        if (active == null) return null;
        org.bukkit.World w = Bukkit.getWorld(active.world());
        return w == null ? null : new Location(w, (active.x1() + active.x2()) / 2.0 + 0.5, active.y1(), (active.z1() + active.z2()) / 2.0 + 0.5);
    }

    String hud() {
        return active == null ? null : "&9&l" + active.name() + " &f" + EvadeHCF.time(left);
    }

    void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list") || !EvadeHCF.staff(s)) {
            if (active != null) EvadeHCF.msg(s, "&9" + active.name() + " &7is running at &f" + active.where() + " &7(" + EvadeHCF.time(left) + " left).");
            else EvadeHCF.msg(s, "No KOTH running. Zones: &f" + (zones.isEmpty() ? "none" : String.join(", ", zones.keySet())));
            return;
        }
        switch (sub) {
            case "create" -> {
                if (!(s instanceof Player p) || a.length < 2) {
                    EvadeHCF.bad(s, "Usage: /koth create <name> (select the cap zone with the claim wand first, /f claim).");
                    return;
                }
                Location[] sel = hcf.selection.get(p.getUniqueId());
                if (sel == null || sel[0] == null || sel[1] == null) {
                    EvadeHCF.bad(p, "Select the cap zone with the claim wand first (/f claim gives one).");
                    return;
                }
                int y = p.getLocation().getBlockY();
                Zone z = new Zone(a[1], p.getWorld().getName(), Math.min(sel[0].getBlockX(), sel[1].getBlockX()), y - 3,
                        Math.min(sel[0].getBlockZ(), sel[1].getBlockZ()), Math.max(sel[0].getBlockX(), sel[1].getBlockX()), y + 5,
                        Math.max(sel[0].getBlockZ(), sel[1].getBlockZ()));
                zones.put(a[1].toLowerCase(Locale.ROOT), z);
                hcf.selection.remove(p.getUniqueId());
                EvadeHCF.msg(p, "KOTH &9" + a[1] + " &7created at " + z.where() + ".");
                hcf.save();
            }
            case "delete" -> {
                if (a.length < 2 || zones.remove(a[1].toLowerCase(Locale.ROOT)) == null) EvadeHCF.bad(s, "No such KOTH.");
                else {
                    EvadeHCF.msg(s, "Deleted.");
                    hcf.save();
                }
            }
            case "start" -> {
                Zone z = a.length < 2 ? null : zones.get(a[1].toLowerCase(Locale.ROOT));
                if (z == null) {
                    EvadeHCF.bad(s, "Usage: /koth start <name> [cap minutes]");
                    return;
                }
                stop(false);
                active = z;
                startedAt = System.currentTimeMillis();
                // guide EvadeKOTH: each KOTH can have its own cap time (koth.zones.<name>.cap-minutes), else the global one
                capSeconds = (a.length > 2 ? Integer.parseInt(a[2]) : hcf.getConfig().getInt("koth.zones." + z.name().toLowerCase(Locale.ROOT) + ".cap-minutes",
                        hcf.getConfig().getInt("koth.cap-minutes", 10))) * 60;
                left = capSeconds;
                capper = null;
                bar = Bukkit.createBossBar("§9§lKOTH §f" + z.name() + " §7at §f" + z.where(), BarColor.BLUE, BarStyle.SEGMENTED_10);
                for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.4f, 1.3f);
                EvadeHCF.syncBar(bar, focus());
                EvadeHCF.hcfCast(EvadeHCF.c("&9&lKOTH &f" + z.name() + " &7has started at &f" + z.where() + "&7! Cap time " + EvadeHCF.time(capSeconds) + "."));
                EvadeHCF.discord(":crown: KOTH " + z.name() + " has started at " + z.where() + ". Cap time " + EvadeHCF.time(capSeconds).replaceAll("&.", "") + ".");
            }
            case "stop" -> stop(true);
            default -> EvadeHCF.bad(s, "/koth list | create <name> | delete <name> | start <name> [min] | stop");
        }
    }

    private void stop(boolean announce) {
        if (active == null) return;
        if (announce) EvadeHCF.hcfCast(EvadeHCF.c("&9&lKOTH &f" + active.name() + " &7was stopped."));
        active = null;
        capper = null;
        inSince.clear();
        if (bar != null) bar.removeAll();
        bar = null;
    }

    private long startedAt;
    /** When each player in the running KOTH's zone walked in (the longest-standing one takes over when the capper falls). */
    private final Map<UUID, Long> inSince = new HashMap<>();

    void tick() {
        if (active == null) return;
        // a KOTH nobody takes ends on its own, so it can't block every KOTH after it
        int maxMin = hcf.getConfig().getInt("koth.max-minutes", 45);
        if (maxMin > 0 && System.currentTimeMillis() - startedAt > maxMin * 60_000L) {
            EvadeHCF.hcfCast(EvadeHCF.c("&9&lKOTH &f" + active.name() + " &7ended with no winner after " + maxMin + " minutes."));
            stop(false);
            return;
        }
        // who is in the zone and able to cap, and since when (the next capper is whoever has stood in it longest)
        long now = System.currentTimeMillis();
        Set<UUID> inside = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers())
            if (active.in(p.getLocation()) && !p.isDead() && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
                inside.add(p.getUniqueId());
                inSince.putIfAbsent(p.getUniqueId(), now);
            }
        inSince.keySet().retainAll(inside);
        Player cur = capper == null ? null : Bukkit.getPlayer(capper);
        if (cur == null || !active.in(cur.getLocation()) || !hcf.canCap(cur)) {
            if (cur != null) EvadeHCF.barNear(focus(), "&9&lKOTH &f" + cur.getName() + " &7was knocked off &f" + active.name());
            capper = null;
            left = capSeconds;
            List<Map.Entry<UUID, Long>> queue = new ArrayList<>(inSince.entrySet());
            // events-max.koth-longest-takes-over (off by default, John's call): the player in the zone longest takes over;
            // off = the old way, whoever comes first in the online player list
            if (hcf.getConfig().getBoolean("events-max.koth-longest-takes-over", false)) queue.sort(Map.Entry.comparingByValue());
            else {
                queue.clear();
                for (Player p : Bukkit.getOnlinePlayers()) if (inSince.containsKey(p.getUniqueId())) queue.add(Map.entry(p.getUniqueId(), 0L));
            }
            for (Map.Entry<UUID, Long> q : queue) {
                Player p = Bukkit.getPlayer(q.getKey());
                if (p != null && hcf.canCap(p)) {
                    capper = p.getUniqueId();
                    EvadeHCF.barNear(focus(), "&9&lKOTH &f" + p.getName() + " &7is capping &f" + active.name());
                    break;
                }
            }
        } else {
            left--;
            if (left % 60 == 0 && left > 0)
                EvadeHCF.hcfCast(EvadeHCF.c("&9&lKOTH &f" + cur.getName() + " &7is capping &f" + active.name() + " &7(" + EvadeHCF.time(left) + ")"));
            // the final seconds, for everyone at the KOTH: a ticking clock so the last push is loud
            if (left > 0 && (left == 30 || left == 15 || left <= 10)) {
                Team ct = hcf.team(cur);
                EvadeHCF.barNear(focus(), "&9&lKOTH &f" + cur.getName() + (ct == null ? "" : " &8(" + ct.name + ")") + " &7caps in &c&l" + left + "s");
                Location f = focus();
                for (Player o : Bukkit.getOnlinePlayers())
                    if (EvadeHCF.nearEvent(o, f)) o.playSound(o.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, left <= 5 ? 2.0f : 1.4f);
            }
            if (left <= 0) {
                win(cur);
                return;
            }
        }
        if (bar != null) {
            bar.setProgress(Math.max(0, Math.min(1, left / (double) capSeconds)));
            EvadeHCF.syncBar(bar, focus());
        }
    }

    private void win(Player p) {
        Team t = hcf.team(p);
        EvadeHCF.hcfCast(EvadeHCF.c("&9&lKOTH &f" + active.name() + " &7was captured by &c" + p.getName()
                + (t != null ? " &7of &c" + t.name : "") + "&7!"));
        for (Player o : Bukkit.getOnlinePlayers()) o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1f);
        p.getWorld().spawn(p.getLocation(), org.bukkit.entity.Firework.class);
        // guide EvadeKOTH: per-KOTH rewards (koth.zones.<name>.rewards) replace the global list for that KOTH
        String zb = "koth.zones." + active.name().toLowerCase(Locale.ROOT) + ".", zk = zb + "rewards";
        for (String cmd : hcf.getConfig().isList(zk) ? hcf.getConfig().getStringList(zk) : hcf.getConfig().getStringList("koth.rewards"))
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", p.getName()).replace("{koth}", active.name()));
        // 1.60.0: koth.zones.<name>.standard-rewards: false = no keys, shards or life roll (points still count);
        // koth.zones.<name>.team-effect = a timed effect for the whole winning team (End KOTH: Speed III, 20 min)
        hcf.extras.kothWin(p, active.name(), hcf.getConfig().getBoolean(zb + "standard-rewards", true));
        // 1.60.4: koth.zones.<name>.farm-boost = the Nether KOTH's farming prize for the whole team (FarmBoost.java)
        if (hcf.farmBoost != null && hcf.getConfig().isConfigurationSection(zb + "farm-boost"))
            hcf.farmBoost.give(p, hcf.getConfig().getInt(zb + "farm-boost.minutes", 60), hcf.getConfig().getDouble(zb + "farm-boost.drops", 0.25),
                    hcf.getConfig().getDouble(zb + "farm-boost.xp", 0.25), hcf.getConfig().getDouble(zb + "farm-boost.wart", 0.25), active.name() + " KOTH");
        if (hcf.teamBuffs != null && hcf.getConfig().isConfigurationSection(zb + "team-effect")) {
            var ef = TeamBuffs.effect(hcf.getConfig().getString(zb + "team-effect.effect", "speed"));
            if (ef != null) hcf.teamBuffs.give(p, ef, hcf.getConfig().getInt(zb + "team-effect.level", 3), hcf.getConfig().getInt(zb + "team-effect.minutes", 20), active.name() + " KOTH");
        }
        if (hcf.eventsMax != null) hcf.eventsMax.won("koth", "KOTH " + active.name(), t, p, focus());
        stop(false);
    }
}
