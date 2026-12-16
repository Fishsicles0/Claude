package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.*;

/**
 * 1.60.4 (John, Dec 16): "End is always about points/shard top". The End KOTH is now an always-on outpost.
 * A team takes it by standing in the cap square with no other team in it for capture-seconds (another team in it
 * pauses the timer). The owner keeps it until another team takes it. Every pay-minutes the owner gets faction
 * points, and each owning member in the End gets shards, but only while at least one owner is in the End.
 * Kept modest (John: "don't make it too overpowered"): defaults = 1 point + 2 shards each per 5 minutes, +3 points per capture.
 */
final class EndOutpost {
    private final EvadeHCF hcf;
    private final File file;
    String owner;          // team id
    private String capturing;
    private int progress;
    private long nextPay;

    EndOutpost(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "outpost.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        owner = y.getString("end.owner");
        nextPay = System.currentTimeMillis() + payMs();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    boolean on() {
        return hcf.getConfig().getBoolean("end-outpost.enabled") && hcf.dimSites != null && hcf.dimSites.endMapOn();
    }

    private int cfg(String k, int def) {
        return hcf.getConfig().getInt("end-outpost." + k, def);
    }

    private long payMs() {
        return Math.max(1, cfg("pay-every-minutes", 5)) * 60_000L;
    }

    /** The cap square: end-map.koth "x1 y1 z1 x2 y2 z2". */
    Koth.Zone zone() {
        World en = hcf.dimSites == null ? null : hcf.dimSites.end();
        String v = hcf.getConfig().getString("end-map.koth");
        if (en == null || v == null) return null;
        String[] a = v.trim().split("[\\s,]+");
        if (a.length < 6) return null;
        int[] k = new int[6];
        try {
            for (int i = 0; i < 6; i++) k[i] = Integer.parseInt(a[i]);
        } catch (NumberFormatException ex) {
            return null;
        }
        return new Koth.Zone("End Outpost", en.getName(), Math.min(k[0], k[3]), Math.min(k[1], k[4]), Math.min(k[2], k[5]),
                Math.max(k[0], k[3]), Math.max(k[1], k[4]), Math.max(k[2], k[5]));
    }

    Team ownerTeam() {
        return owner == null ? null : hcf.teams.get(owner);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("end.owner", owner);
        try {
            y.save(file);
        } catch (Exception ignored) {
        }
    }

    void tick() {
        if (!on()) return;
        Koth.Zone z = zone();
        if (z == null) return;
        if (owner != null && ownerTeam() == null) { // the team was disbanded
            owner = null;
            save();
        }
        // who stands in the square, by team (players with no team can't hold it)
        Map<String, List<Player>> in = new LinkedHashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!z.in(p.getLocation()) || !hcf.canCap(p)) continue;
            Team t = hcf.team(p);
            if (t == null) {
                p.sendActionBar(EvadeHCF.c("&cJoin or make a team (&f/f create&c) to take the End Outpost."));
                continue;
            }
            in.computeIfAbsent(t.id, k -> new ArrayList<>()).add(p);
        }
        int need = cfg("capture-seconds", 60);
        if (in.size() == 1) {
            String t = in.keySet().iterator().next();
            if (t.equals(owner)) {
                capturing = null;
                progress = 0;
            } else {
                if (!t.equals(capturing)) {
                    capturing = t;
                    progress = 0;
                    Team ct = hcf.teams.get(t);
                    Team ot = ownerTeam();
                    if (ot != null) hcf.teamMsg(ot, "&c" + ct.name + " &7is taking your &5End Outpost&7! Get back there.");
                }
                progress++;
                for (Player p : in.get(t)) p.sendActionBar(EvadeHCF.c("&5&lEnd Outpost &7taking it: &f" + progress + "/" + need + "s"));
                if (progress >= need) capture(hcf.teams.get(t));
            }
        } else if (in.size() > 1 && capturing != null) {
            for (List<Player> l : in.values()) for (Player p : l) p.sendActionBar(EvadeHCF.c("&5&lEnd Outpost &ccontested &7(" + progress + "/" + need + "s, paused)"));
        } else if (in.isEmpty() && capturing != null) {
            capturing = null; // walking off resets it
            progress = 0;
        }
        // pay the owner
        long now = System.currentTimeMillis();
        if (now < nextPay) return;
        nextPay = now + payMs();
        Team ot = ownerTeam();
        if (ot == null) return;
        World en = hcf.dimSites.end();
        List<Player> there = new ArrayList<>();
        for (UUID u : ot.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m != null && !m.isDead() && m.getWorld() == en) there.add(m);
        }
        if (there.isEmpty()) return; // nobody from the team in the End: no pay
        int pts = cfg("points-per-pay", 1), sh = cfg("shards-per-pay", 2);
        hcf.extras.points.merge(ot.id, pts, Integer::sum);
        for (Player m : there) hcf.shop.add(m, sh, "End Outpost");
        hcf.teamMsg(ot, "&5End Outpost &7paid &f+" + pts + " point" + (pts == 1 ? "" : "s") + " &7and &f+" + sh + " shards &7to each of the "
                + there.size() + " in the End.");
        hcf.save();
    }

    private void capture(Team t) {
        Team old = ownerTeam();
        owner = t.id;
        capturing = null;
        progress = 0;
        nextPay = System.currentTimeMillis() + payMs();
        save();
        int cp = cfg("capture-points", 3);
        hcf.extras.points.merge(t.id, cp, Integer::sum);
        EvadeHCF.hcfCast(EvadeHCF.c("&5&lEND OUTPOST &7taken by &c" + t.name + (old != null ? " &7from &c" + old.name : "") + "&7! It pays its holders points and shards."));
        EvadeHCF.discord(":purple_circle: " + t.name + " took the End Outpost" + (old != null ? " from " + old.name : "") + ".");
        hcf.teamMsg(t, "You hold the &5End Outpost&a: &f+" + cp + " points &anow, then &f+" + cfg("points-per-pay", 1) + " point &aand &f+"
                + cfg("shards-per-pay", 2) + " shards &aeach every " + cfg("pay-every-minutes", 5) + " minutes while any of you are in the End.");
        Location f = focus();
        if (f != null) f.getWorld().playSound(f, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        hcf.save();
    }

    Location focus() {
        Koth.Zone z = zone();
        World w = z == null ? null : Bukkit.getWorld(z.world());
        return w == null ? null : new Location(w, (z.x1() + z.x2()) / 2.0 + 0.5, z.y1() + 2, (z.z1() + z.z2()) / 2.0 + 0.5);
    }

    /** Sidebar line for players in the End. */
    String hud(Player p) {
        if (!on() || hcf.dimSites == null || p.getWorld() != hcf.dimSites.end()) return null;
        Team ot = ownerTeam();
        String o = ot == null ? "&7nobody" : (ot == hcf.team(p) ? "&a" : "&c") + ot.name;
        if (capturing != null && progress > 0) {
            Team ct = hcf.teams.get(capturing);
            return "&5&lOutpost " + o + " &8(" + (ct == null ? "?" : ct.name) + " " + progress + "s)";
        }
        return "&5&lOutpost " + o;
    }

    /** /outpost: who holds it and what it pays. */
    void info(org.bukkit.command.CommandSender s) {
        Team ot = ownerTeam();
        EvadeHCF.msg(s, "&5End Outpost &7(the pavilion on the End's east island): held by " + (ot == null ? "&fnobody" : "&c" + ot.name)
                + "&7. Stand in the cap square with no other team for &f" + cfg("capture-seconds", 60) + "s &7to take it. It pays &f+"
                + cfg("points-per-pay", 1) + " point &7and &f+" + cfg("shards-per-pay", 2) + " shards &7each every &f" + cfg("pay-every-minutes", 5)
                + " min &7while its team is in the End (&f+" + cfg("capture-points", 3) + " points &7when taken).");
    }
}
