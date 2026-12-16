package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.*;

/**
 * A holdable outpost (one instance per site, config section <key>-outpost):
 * - end (1.60.5, John Dec 16: "End is always about points/shard top"): pays faction points + shards.
 * - nether (1.60.7, John Dec 16: "make the nether koth an outpost as well"): the holding team has the Farm Boost
 *   (nether-outpost.farm-boost: spawner mob drops/XP + nether wart) for as long as it holds it (FarmBoost.of).
 * The End KOTH is now an always-on outpost.
 * A team takes it by standing in the cap square with no other team in it for capture-seconds (another team in it
 * pauses the timer). The owner keeps it until another team takes it. Every pay-minutes the owner gets faction
 * points, and each owning member in the End gets shards, but only while at least one owner is in the End.
 * Kept modest (John: "don't make it too overpowered"): defaults = 1 point + 2 shards each per 5 minutes, +3 points per capture.
 */
final class HoldOutpost {
    private final EvadeHCF hcf;
    private final File file;
    String owner;          // team id
    private String capturing;
    private int progress;
    private long nextPay;
    long takenAt;          // when the owner took it (the hold runs out hold-minutes later)
    private String lastTeam; // the team whose hold ran out: can't retake it until lastUntil
    private long lastUntil;

    final String key;      // "end" or "nether"
    final String title;    // "End Outpost"
    private final String col;

    HoldOutpost(EvadeHCF hcf, String key) {
        this.hcf = hcf;
        this.key = key;
        this.title = key.equals("end") ? "End Outpost" : "Nether Outpost";
        this.col = key.equals("end") ? "&5" : "&c";
        this.file = new File(hcf.getDataFolder(), "outpost.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        owner = y.getString(key + ".owner");
        takenAt = y.getLong(key + ".taken-at", System.currentTimeMillis());
        lastTeam = y.getString(key + ".expired-team");
        lastUntil = y.getLong(key + ".expired-until", 0);
        nextPay = System.currentTimeMillis() + payMs();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    boolean on() {
        if (!hcf.getConfig().getBoolean(key + "-outpost.enabled") || hcf.dimSites == null) return false;
        return key.equals("end") ? hcf.dimSites.endMapOn() : hcf.dimSites.nether() != null;
    }

    private World world() {
        return hcf.dimSites == null ? null : key.equals("end") ? hcf.dimSites.end() : hcf.dimSites.nether();
    }

    private int cfg(String k, int def) {
        return hcf.getConfig().getInt(key + "-outpost." + k, def);
    }

    private long payMs() {
        return Math.max(1, cfg("pay-every-minutes", 5)) * 60_000L;
    }

    /** The cap square "x1 y1 z1 x2 y2 z2": end-map.koth for the End, nether-outpost.zone for the Nether. */
    Koth.Zone zone() {
        World en = world();
        String v = hcf.getConfig().getString(key.equals("end") ? "end-map.koth" : "nether-outpost.zone");
        if (en == null || v == null) return null;
        String[] a = v.trim().split("[\\s,]+");
        if (a.length < 6) return null;
        int[] k = new int[6];
        try {
            for (int i = 0; i < 6; i++) k[i] = Integer.parseInt(a[i]);
        } catch (NumberFormatException ex) {
            return null;
        }
        return new Koth.Zone(title, en.getName(), Math.min(k[0], k[3]), Math.min(k[1], k[4]), Math.min(k[2], k[5]),
                Math.max(k[0], k[3]), Math.max(k[1], k[4]), Math.max(k[2], k[5]));
    }

    Team ownerTeam() {
        return owner == null ? null : hcf.teams.get(owner);
    }

    private void save() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file); // both outposts share the file
        y.set(key + ".owner", owner);
        y.set(key + ".taken-at", takenAt);
        y.set(key + ".expired-team", lastTeam);
        y.set(key + ".expired-until", lastUntil);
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
        // 1.60.7 (John, Dec 16): "if you hold it for an hour it runs out too ... so you can't gain too much from afking".
        // hold-minutes after the capture the hold ends: no more rewards, the outpost is free, and that team can't take it
        // back for retake-cooldown-minutes (so sitting AFK in the square doesn't just re-cap it).
        long holdMs = cfg("hold-minutes", 60) * 60_000L;
        if (owner != null && holdMs > 0 && System.currentTimeMillis() - takenAt >= holdMs) {
            Team ot = ownerTeam();
            lastTeam = owner;
            lastUntil = System.currentTimeMillis() + cfg("retake-cooldown-minutes", 15) * 60_000L;
            owner = null;
            capturing = null;
            progress = 0;
            save();
            EvadeHCF.hcfCast(EvadeHCF.c(col + "&l" + title.toUpperCase(Locale.ROOT) + " &7is free again: &c" + (ot == null ? "?" : ot.name)
                    + "&7's " + cfg("hold-minutes", 60) + "-minute hold ran out. Go take it!"));
            if (ot != null) hcf.teamMsg(ot, "&7Your " + cfg("hold-minutes", 60) + "-minute hold on the " + col + title
                    + " &7ran out, so its rewards stopped. Your team can take it again in &f" + cfg("retake-cooldown-minutes", 15) + " minutes&7.");
        }
        // who stands in the square, by team (players with no team can't hold it)
        Map<String, List<Player>> in = new LinkedHashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!z.in(p.getLocation()) || !hcf.canCap(p)) continue;
            Team t = hcf.team(p);
            if (t == null) {
                p.sendActionBar(EvadeHCF.c("&cJoin or make a team (&f/f create&c) to take the " + title + "."));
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
            } else if (t.equals(lastTeam) && System.currentTimeMillis() < lastUntil) {
                capturing = null;
                progress = 0;
                for (Player p : in.get(t)) p.sendActionBar(EvadeHCF.c(col + "&l" + title + " &7your hold just ran out: you can take it again in &f"
                        + EvadeHCF.time((lastUntil - System.currentTimeMillis()) / 1000)));
            } else {
                if (!t.equals(capturing)) {
                    capturing = t;
                    progress = 0;
                    Team ct = hcf.teams.get(t);
                    Team ot = ownerTeam();
                    if (ot != null) hcf.teamMsg(ot, "&c" + ct.name + " &7is taking your " + col + title + "&7! Get back there.");
                }
                progress++;
                for (Player p : in.get(t)) p.sendActionBar(EvadeHCF.c(col + "&l" + title + " &7taking it: &f" + progress + "/" + need + "s"));
                if (progress >= need) capture(hcf.teams.get(t));
            }
        } else if (in.size() > 1 && capturing != null) {
            for (List<Player> l : in.values()) for (Player p : l) p.sendActionBar(EvadeHCF.c(col + "&l" + title + " &ccontested &7(" + progress + "/" + need + "s, paused)"));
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
        int pts = cfg("points-per-pay", key.equals("end") ? 1 : 0), sh = cfg("shards-per-pay", key.equals("end") ? 2 : 0);
        if (pts <= 0 && sh <= 0) return; // the Nether Outpost pays in Farm Boost, not points
        World en = world();
        List<Player> there = new ArrayList<>();
        for (UUID u : ot.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m != null && !m.isDead() && m.getWorld() == en) there.add(m);
        }
        if (there.isEmpty()) return; // nobody from the team in the End: no pay
        hcf.extras.points.merge(ot.id, pts, Integer::sum);
        if (sh > 0) for (Player m : there) hcf.shop.add(m, sh, title);
        hcf.teamMsg(ot, col + title + " &7paid &f+" + pts + " point" + (pts == 1 ? "" : "s") + " &7and &f+" + sh + " shards &7to each of the "
                + there.size() + " in the End.");
        hcf.save();
    }

    private void capture(Team t) {
        Team old = ownerTeam();
        owner = t.id;
        takenAt = System.currentTimeMillis();
        capturing = null;
        progress = 0;
        nextPay = System.currentTimeMillis() + payMs();
        save();
        int cp = cfg("capture-points", 3);
        hcf.extras.points.merge(t.id, cp, Integer::sum);
        boolean end = key.equals("end");
        EvadeHCF.hcfCast(EvadeHCF.c(col + "&l" + title.toUpperCase(Locale.ROOT) + " &7taken by &c" + t.name + (old != null ? " &7from &c" + old.name : "")
                + (end ? "&7! It pays its holders points and shards." : "&7! Its holders farm faster while they keep it.")));
        EvadeHCF.discord((end ? ":purple_circle: " : ":red_circle: ") + t.name + " took the " + title + (old != null ? " from " + old.name : "") + ".");
        if (old != null) hcf.teamMsg(old, "&cYou lost the " + col + title + "&c to " + t.name + "." + (end ? "" : " Your Farm Boost from it has stopped."));
        hcf.teamMsg(t, "You hold the " + col + title + "&a: &f+" + cp + " points &anow, then " + perks() + "&a, for up to &f"
                + cfg("hold-minutes", 60) + " minutes&a (then it's free again).");
        Location f = focus();
        if (f != null) f.getWorld().playSound(f, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        hcf.save();
    }

    Location focus() {
        Koth.Zone z = zone();
        World w = z == null ? null : Bukkit.getWorld(z.world());
        return w == null ? null : new Location(w, (z.x1() + z.x2()) / 2.0 + 0.5, z.y1() + 2, (z.z1() + z.z2()) / 2.0 + 0.5);
    }

    /** Seconds left on the owner's hold (0 if nobody holds it or there's no limit). */
    long holdLeft() {
        long holdMs = cfg("hold-minutes", 60) * 60_000L;
        return owner == null || holdMs <= 0 ? 0 : Math.max(0, (takenAt + holdMs - System.currentTimeMillis()) / 1000);
    }

    /** What holding it gives, for messages. */
    String perks() {
        if (key.equals("end"))
            return "&f+" + cfg("points-per-pay", 1) + " point &aand &f+" + cfg("shards-per-pay", 2) + " shards &aeach every " + cfg("pay-every-minutes", 5)
                    + " minutes while any of you are in the End";
        org.bukkit.configuration.file.FileConfiguration c = hcf.getConfig();
        return "&aa Farm Boost for the whole team while you hold it: &f+" + FarmBoost.pct(c.getDouble("nether-outpost.farm-boost.drops", 0.25))
                + " &aspawner mob drops, &f+" + FarmBoost.pct(c.getDouble("nether-outpost.farm-boost.xp", 0.25)) + " &aXP and &f+"
                + FarmBoost.pct(c.getDouble("nether-outpost.farm-boost.wart", 0.25)) + " &anether wart";
    }

    /** Sidebar line for players in the outpost's world. */
    String hud(Player p) {
        if (!on() || p.getWorld() != world()) return null;
        Team ot = ownerTeam();
        String o = ot == null ? "&7nobody" : (ot == hcf.team(p) ? "&a" : "&c") + ot.name;
        long left = holdLeft();
        if (ot != null && left > 0) o += " &7" + EvadeHCF.time(left);
        if (capturing != null && progress > 0) {
            Team ct = hcf.teams.get(capturing);
            return col + "&lOutpost " + o + " &8(" + (ct == null ? "?" : ct.name) + " " + progress + "s)";
        }
        return col + "&lOutpost " + o;
    }

    /** /outpost: who holds it and what it gives. */
    void info(org.bukkit.command.CommandSender s) {
        if (!on()) return;
        Team ot = ownerTeam();
        Koth.Zone z = zone();
        String where = key.equals("end") ? "the pavilion on the End's east island" : "the blackstone citadel on the Nether plain"
                + (z == null ? "" : " at " + (z.x1() + z.x2()) / 2 + ", " + (z.z1() + z.z2()) / 2);
        EvadeHCF.msg(s, col + title + " &7(" + where + "): held by " + (ot == null ? "&fnobody" : "&c" + ot.name + " &7(" + EvadeHCF.time(holdLeft()) + " left)")
                + "&7. Stand in the cap square with no other team for &f" + cfg("capture-seconds", 60) + "s &7to take it (&f+"
                + cfg("capture-points", 3) + " points&7). Holding it gives " + perks().replace("&a", "&7") + "&7, for up to &f" + cfg("hold-minutes", 60) + " minutes&7.");
    }
}
