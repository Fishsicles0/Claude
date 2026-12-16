package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

import java.time.ZonedDateTime;
import java.util.*;

/**
 * Two more events:
 * Stairway to Heaven - a huge spiral staircase south of spawn. The first player to the top who holds the summit alone
 * for the hold time wins. Anyone else on the summit pauses the clock; knock them off.
 * Destroy the Core - an obsidian core appears on one of the event pads. Every break takes one hit off it; the team
 * that broke the core the most times wins (not the final hit).
 */
final class EventsPlus implements Listener {
    private final EvadeHCF hcf;

    // ---------------------------------------------------------------- stairway
    Koth.Zone summit;
    private int stairX, stairZ, stairBase, stairTop;
    private boolean stairOn;
    private UUID climber;
    private int climbHeld;
    private long stairEnds;
    private BossBar stairBar;
    private final int stairHold;
    private final List<String> stairTimes;
    private String stairLast = "";

    // ---------------------------------------------------------------- destroy the core
    private Location core;
    private int coreHp, coreMax;
    private final Map<String, Integer> coreHits = new HashMap<>();
    private BossBar coreBar;
    private final List<String> dtcTimes;
    private String dtcLast = "";

    EventsPlus(EvadeHCF hcf) {
        this.hcf = hcf;
        var c = hcf.getConfig();
        stairHold = c.getInt("stairway.hold-seconds", 60);
        if (c.getBoolean("events-alternate-hourly", true)) {
            // John, Dec 15: Stairway and Destroy the Core take turns every hour at :30 (Stairway on even hours, DTC on odd),
            // so each runs every 2 hours. A slot that lands on KOTH, Conquest or another event is skipped when it comes.
            List<String> st = new ArrayList<>(), dt = new ArrayList<>();
            for (int h = 0; h < 24; h++) (h % 2 == 0 ? st : dt).add(String.format("%02d:30", h));
            stairTimes = st;
            dtcTimes = dt;
        } else {
            stairTimes = c.getStringList("stairway.times").isEmpty() ? List.of("16:00") : c.getStringList("stairway.times");
            dtcTimes = c.getStringList("dtc.times").isEmpty() ? List.of("22:00") : c.getStringList("dtc.times");
        }
        coreMax = c.getInt("dtc.core-health", 100);
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null && y.isConfigurationSection("stairway")) {
            stairX = y.getInt("stairway.x");
            stairZ = y.getInt("stairway.z");
            stairBase = y.getInt("stairway.base");
            stairTop = y.getInt("stairway.top");
            summit = new Koth.Zone("Summit", y.getString("stairway.world", "world"), stairX - 4, stairTop, stairZ - 4, stairX + 4, stairTop + 6, stairZ + 4);
        }
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    void save(YamlConfiguration y) {
        if (summit != null) {
            y.set("stairway.world", summit.world());
            y.set("stairway.x", stairX);
            y.set("stairway.z", stairZ);
            y.set("stairway.base", stairBase);
            y.set("stairway.top", stairTop);
        }
    }

    private String nextOf(List<String> times) {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        ZonedDateTime best = null;
        String bt = "";
        for (String hm : times) {
            String[] p = hm.split(":");
            ZonedDateTime at = now.withHour(Integer.parseInt(p[0].trim())).withMinute(Integer.parseInt(p[1].trim())).withSecond(0).withNano(0);
            if (!at.isAfter(now)) at = at.plusDays(1);
            if (best == null || at.isBefore(best)) {
                best = at;
                bt = hm;
            }
        }
        return best == null ? "Started by staff" : (times.size() >= 12 ? "Every 2 hours, next at " : times.size() > 1 ? "Next at " : "Daily at ") + bt + " ET &8(in " + EvadeHCF.time(java.time.Duration.between(now, best).getSeconds()) + ")";
    }

    /** Seconds until the next of these daily ET times, or -1 if there are none. */
    static long secsUntil(List<String> times, java.time.ZoneId zone) {
        ZonedDateTime now = ZonedDateTime.now(zone);
        long best = -1;
        for (String hm : times) {
            String[] p = hm.split(":");
            ZonedDateTime at = now.withHour(Integer.parseInt(p[0].trim())).withMinute(Integer.parseInt(p[1].trim())).withSecond(0).withNano(0);
            if (!at.isAfter(now)) at = at.plusDays(1);
            long s = java.time.Duration.between(now, at).getSeconds();
            if (best < 0 || s < best) best = s;
        }
        return best;
    }

    long stairSecs() {
        return summit == null ? -1 : secsUntil(stairTimes, hcf.extras.zone);
    }

    long dtcSecs() {
        return secsUntil(dtcTimes, hcf.extras.zone);
    }

    boolean stairLive() {
        return stairOn;
    }

    boolean coreLive() {
        return core != null;
    }

    String stairNext() {
        return nextOf(stairTimes);
    }

    String dtcNext() {
        return nextOf(dtcTimes);
    }

    String stairHud() {
        if (!stairOn) return null;
        Player cl = climber == null ? null : Bukkit.getPlayer(climber);
        return "&b&lStairway &f" + (cl == null ? "Nobody on top" : cl.getName() + " " + EvadeHCF.time(Math.max(0, stairHold - climbHeld)));
    }

    String coreHud() {
        return core == null ? null : "&5&lCore &f" + coreHp + "/" + coreMax;
    }

    Location stairFocus() {
        World w = summit == null ? null : Bukkit.getWorld(summit.world());
        return w == null ? null : new Location(w, stairX + 0.5, stairBase, stairZ + 0.5);
    }

    Location coreFocus() {
        return core;
    }

    String hud() {
        if (stairOn) {
            Player cl = climber == null ? null : Bukkit.getPlayer(climber);
            return "&b&lStairway &f" + (cl == null ? "Nobody on top" : cl.getName() + " " + EvadeHCF.time(Math.max(0, stairHold - climbHeld)));
        }
        if (core != null) return "&5&lCore &f" + coreHp + "/" + coreMax;
        return null;
    }

    private void tick() {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String hm = String.format("%02d:%02d", now.getHour(), now.getMinute());
        String slot = now.toLocalDate() + " " + hm;
        if (!hcf.sotw() && !slot.equals(stairLast) && stairTimes.contains(hm) && !stairOn && summit != null && !hcf.conquest.running() && !hcf.community.citadelRunning()) {
            stairLast = slot;
            if (hcf.autoEventOk()) { hcf.autoEventStarted(); startStair(); }
            else if (!Bukkit.getOnlinePlayers().isEmpty()) EvadeHCF.hcfCast(EvadeHCF.c("&b&lStairway to Heaven &7skipped: " + hcf.autoEventWhyNot() + ". Next one in 2 hours (&f/schedule&7)."));
        }
        if (!hcf.sotw() && !slot.equals(dtcLast) && dtcTimes.contains(hm) && core == null && !hcf.conquest.running() && !hcf.community.citadelRunning()) {
            dtcLast = slot;
            if (hcf.autoEventOk()) { hcf.autoEventStarted(); startCore(null); }
            else if (!Bukkit.getOnlinePlayers().isEmpty()) EvadeHCF.hcfCast(EvadeHCF.c("&5&lDestroy the Core &7skipped: " + hcf.autoEventWhyNot() + ". Next one in 2 hours (&f/schedule&7)."));
        }
        if (summit != null && !stairOn) hcf.preWarn("&b&lStairway to Heaven", t -> stairTimes.contains(EvadeHCF.hm(t)));
        if (core == null) hcf.preWarn("&5&lDestroy the Core", t -> dtcTimes.contains(EvadeHCF.hm(t)) && !hcf.conquest.running());
        if (stairOn) stairTick();
        if (core != null && coreBar != null) {
            coreBar.setProgress(Math.max(0, Math.min(1, coreHp / (double) coreMax)));
            EvadeHCF.syncBar(coreBar, coreFocus());
            if (core.getWorld() != null && core.getWorld().isChunkLoaded(core.getBlockX() >> 4, core.getBlockZ() >> 4))
                core.getWorld().spawnParticle(Particle.PORTAL, core.clone().add(0.5, 1, 0.5), 30, 0.5, 0.5, 0.5, 0.3);
        }
    }

    // ================================================================ stairway to heaven

    void stairCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "status" : a[0].toLowerCase(Locale.ROOT);
        if (!EvadeHCF.staff(s) || sub.equals("status")) {
            if (summit == null) EvadeHCF.msg(s, "The Stairway to Heaven hasn't been built yet.");
            else if (stairOn) EvadeHCF.msg(s, "&bStairway to Heaven &7is live at &f" + stairX + ", " + stairZ + "&7. " + hud());
            else EvadeHCF.msg(s, "&bStairway to Heaven &7at &f" + stairX + ", " + stairZ + "&7 (" + (stairTop - stairBase) + " blocks high). Next: &f" + stairNext());
            return;
        }
        switch (sub) {
            case "build" -> buildStair(s);
            case "start" -> {
                if (summit == null) EvadeHCF.bad(s, "Build it first: /stairway build");
                else startStair();
            }
            case "stop" -> {
                if (stairOn) EvadeHCF.hcfCast(EvadeHCF.c("&b&lStairway to Heaven &7was stopped."));
                stopStair();
            }
            default -> EvadeHCF.bad(s, "/stairway status | build | start | stop");
        }
    }

    private void startStair() {
        if (stairOn) return;
        stairOn = true;
        climber = null;
        climbHeld = 0;
        stairEnds = System.currentTimeMillis() + 30 * 60_000L;
        stairBar = Bukkit.createBossBar("§b§lSTAIRWAY TO HEAVEN", BarColor.WHITE, BarStyle.SEGMENTED_10);
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 0.8f);
        EvadeHCF.syncBar(stairBar, stairFocus());
        EvadeHCF.hcfCast(EvadeHCF.c("&b&lSTAIRWAY TO HEAVEN &7is live at &f" + stairX + ", " + stairZ + "&7! Hold the gold summit alone for &f" + stairHold + "s&7. Falls never hurt."));
        EvadeHCF.titleAll("&b&lSTAIRWAY TO HEAVEN", "&7Race to the top at &f" + stairX + ", " + stairZ + "&7.");
    }

    private void stopStair() {
        stairOn = false;
        climber = null;
        if (stairBar != null) stairBar.removeAll();
        stairBar = null;
    }

    private void stairTick() {
        if (System.currentTimeMillis() > stairEnds) {
            EvadeHCF.hcfCast(EvadeHCF.c("&b&lStairway to Heaven &7ended with nobody holding the top."));
            stopStair();
            return;
        }
        List<Player> on = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (summit.in(p.getLocation()) && hcf.canCap(p)) on.add(p);
        Player cur = climber == null ? null : Bukkit.getPlayer(climber);
        if (cur == null || !on.contains(cur)) {
            if (cur != null) EvadeHCF.barNear(stairFocus(), "&b&lStairway &f" + cur.getName() + " &7was knocked off the summit!");
            climber = null;
            climbHeld = 0;
            if (!on.isEmpty()) {
                cur = on.get(0);
                climber = cur.getUniqueId();
                EvadeHCF.barNear(stairFocus(), "&b&lStairway &f" + cur.getName() + " &7reached the top!");
            }
        } else {
            Team ct = hcf.team(cur);
            boolean contested = false;
            for (Player o : on) if (o != cur && (ct == null || hcf.team(o) != ct)) contested = true;
            if (!contested && ++climbHeld >= stairHold) {
                winStair(cur);
                return;
            }
        }
        if (stairBar != null) {
            stairBar.setProgress(Math.min(1, climbHeld / (double) stairHold));
            String h = hud();
            stairBar.setTitle(org.bukkit.ChatColor.translateAlternateColorCodes('&', h == null ? "Stairway" : h));
            EvadeHCF.syncBar(stairBar, stairFocus());
        }
    }

    private void winStair(Player p) {
        stopStair();
        Team t = hcf.team(p);
        EvadeHCF.hcfCast(EvadeHCF.c("&b&lSTAIRWAY CONQUERED &7by &f" + p.getName() + (t == null ? "" : " &7of &c" + t.name) + "&7!"));
        EvadeHCF.titleAll("&b&lSTAIRWAY CONQUERED", "&f" + p.getName() + (t == null ? "" : " &7of &c" + t.name));
        for (Player o : Bukkit.getOnlinePlayers()) o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.3f);
        p.getWorld().spawn(p.getLocation(), org.bukkit.entity.Firework.class);
        hcf.shop.add(p, hcf.getConfig().getInt("stairway.shards", 40), "Stairway to Heaven");
        hcf.spawnExtras.giveKey(p, 0, 1, "Stairway to Heaven");
        if (t != null) hcf.extras.points.merge(t.id, hcf.getConfig().getInt("points.stairway", 15), Integer::sum);
        if (t != null && hcf.quests != null) hcf.quests.add(t, "stairway", 1);
        if (hcf.progress != null) hcf.progress.eventWin(p);
        if (hcf.eventsMax != null) hcf.eventsMax.won("stairway", "Stairway to Heaven", t, p, p.getLocation());
        hcf.save();
    }

    /** A tall spiral staircase with no railings around a red and black pillar, with a gold summit on top. */
    void buildStair(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int cx = hcf.getConfig().getInt("stairway.x", 0), cz = hcf.getConfig().getInt("stairway.z", 240);
        int height = Math.min(hcf.getConfig().getInt("stairway.height", 110), w.getMaxHeight() - 90);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) w.getChunkAt((cx >> 4) + dx, (cz >> 4) + dz).load(true);
        // rebuilding in the same spot keeps the old ground level instead of building on top of the old summit
        int y0 = summit != null && stairX == cx && stairZ == cz ? stairBase
                : Math.max(w.getSeaLevel(), w.getHighestBlockYAt(cx, cz, HeightMap.MOTION_BLOCKING_NO_LEAVES));
        int R = 7;
        // clear the column and lay a plaza at the bottom
        for (int x = cx - R - 4; x <= cx + R + 4; x++)
            for (int z = cz - R - 4; z <= cz + R + 4; z++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d > R + 4.5) continue;
                for (int yy = y0 + 1; yy <= y0 + height + 12; yy++) w.getBlockAt(x, yy, z).setType(Material.AIR, false);
                for (int yy = y0 - 1; yy >= y0 - 10; yy--) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (b.getType().isSolid() && !b.isLiquid()) break;
                    b.setType(Material.STONE, false);
                }
                w.getBlockAt(x, y0, z).setType(d > R + 3.2 ? Material.POLISHED_BLACKSTONE_BRICKS : ((x + z) & 1) == 0 ? Material.BLACKSTONE : Material.RED_NETHER_BRICKS, false);
            }
        // the pillar
        for (int yy = y0 + 1; yy <= y0 + height; yy++)
            for (int x = cx - 3; x <= cx + 3; x++)
                for (int z = cz - 3; z <= cz + 3; z++)
                    if (Math.hypot(x - cx, z - cz) <= 3.3)
                        w.getBlockAt(x, yy, z).setType((yy / 4) % 2 == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.RED_NETHER_BRICKS, false);
        // the steps: a walking line round the pillar climbs half a block per column (slab, block, slab...) so you can run up
        // without jumping. Each column in the 3-wide ring copies the height of the nearest column on that line. No railings.
        int halves = height * 2, lap = path().size();
        for (int x = cx - 7; x <= cx + 7; x++)
            for (int z = cz - 7; z <= cz + 7; z++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d < STEP_IN || d > STEP_OUT) continue;
                int base = cellStep(x - cx, z - cz);
                for (int n = base; n < halves; n += lap) {
                    int yy = y0 + 1 + n / 2;
                    boolean slab = n % 2 == 0, accent = n % 20 < 2;
                    w.getBlockAt(x, yy, z).setType(slab ? (accent ? Material.RED_NETHER_BRICK_SLAB : Material.POLISHED_BLACKSTONE_BRICK_SLAB)
                            : (accent ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS), false);
                }
            }        // lights set into the pillar along the climb
        for (int n = 0; n < halves; n += 14) {
            double a = (n % lap + 0.5) * (Math.PI * 2 / lap);
            w.getBlockAt(cx + (int) Math.round(Math.cos(a) * 3.0), y0 + 2 + n / 2, cz + (int) Math.round(Math.sin(a) * 3.0)).setType(Material.SHROOMLIGHT, false);
        }        // the summit: a 9x9 disc with a gold centre
        int top = y0 + 1 + height;
        for (int x = cx - 5; x <= cx + 5; x++)
            for (int z = cz - 5; z <= cz + 5; z++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d > 5.3) continue;
                // leave a gap over the last stretch of steps so climbers don't hit their heads
                if (d > 3.4 && (w.getBlockAt(x, top - 2, z).getType() != Material.AIR || w.getBlockAt(x, top - 3, z).getType() != Material.AIR
                        || w.getBlockAt(x, top - 4, z).getType() != Material.AIR)) continue;
                w.getBlockAt(x, top - 1, z).setType(d <= 2.2 ? Material.GOLD_BLOCK : d <= 3.6 ? Material.WHITE_CONCRETE : Material.QUARTZ_BRICKS, false);
            }
        w.getBlockAt(cx, top - 2, cz).setType(Material.BEACON, false);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) w.getBlockAt(cx + x, top - 3, cz + z).setType(Material.IRON_BLOCK, false);
        w.getBlockAt(cx, top - 1, cz).setType(Material.WHITE_STAINED_GLASS, false);
        stairX = cx;
        stairZ = cz;
        stairBase = y0;
        stairTop = top;
        summit = new Koth.Zone("Summit", w.getName(), cx - 4, top, cz - 4, cx + 4, top + 6, cz + 4);
        hcf.save();
        if (by != null) EvadeHCF.msg(by, "Built the &bStairway to Heaven &7at " + cx + ", " + y0 + ", " + cz + " up to y " + top + ".");
    }

    static final double STEP_IN = 3.9, STEP_MID = 5.1, STEP_OUT = 6.6;
    private static List<int[]> path;
    private static double[] pathAng;

    /** The middle walking line of one lap, as columns in order (offsets from the centre). */
    static List<int[]> path() {
        if (path != null) return path;
        List<int[]> l = new ArrayList<>();
        int lx = Integer.MIN_VALUE, lz = 0;
        for (double a = 0; a < Math.PI * 2; a += 0.005) {
            int dx = (int) Math.round(Math.cos(a) * STEP_MID), dz = (int) Math.round(Math.sin(a) * STEP_MID);
            if (dx == lx && dz == lz) continue;
            if (!l.isEmpty() && l.get(0)[0] == dx && l.get(0)[1] == dz) break;
            l.add(new int[]{dx, dz});
            lx = dx;
            lz = dz;
        }
        pathAng = new double[l.size()];
        for (int i = 0; i < pathAng.length; i++) {
            double a = Math.atan2(l.get(i)[1], l.get(i)[0]);
            pathAng[i] = a < 0 ? a + Math.PI * 2 : a;
        }
        return path = l;
    }

    /** Which half-step of a lap the column at this offset belongs to: the nearest column on the walking line. */
    static int cellStep(int dx, int dz) {
        path();
        double a = Math.atan2(dz, dx);
        if (a < 0) a += Math.PI * 2;
        int best = 0;
        double bd = 9;
        for (int i = 0; i < pathAng.length; i++) {
            double d = Math.abs(a - pathAng[i]);
            d = Math.min(d, Math.PI * 2 - d);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }
    /** The standing height on the step in this column nearest to half-step u of the climb, or NaN if there's no step. */
    private double surfaceAt(World w, int dx, int dz, double u, int halves, List<String> bad) {
        int b0 = cellStep(dx, dz);
        int lap = path().size();
        int n = b0 + lap * (int) Math.round((u - b0) / lap);
        if (n < 0 || n >= halves) return Double.NaN;
        int x = stairX + dx, z = stairZ + dz, yy = stairBase + 1 + n / 2;
        Block b = w.getBlockAt(x, yy, z);
        boolean slab = b.getType().name().endsWith("_SLAB");
        if (!slab && !b.getType().isSolid()) {
            if (bad != null) bad.add("hole at " + x + "," + yy + "," + z);
            return Double.NaN;
        }
        double surf = slab ? yy + 0.5 : yy + 1;
        int head = (int) Math.ceil(surf);
        if (bad != null && (w.getBlockAt(x, head, z).getType().isSolid() || w.getBlockAt(x, head + 1, z).getType().isSolid()))
            bad.add("no headroom at " + x + "," + yy + "," + z);
        return surf;
    }

    /** Walks the staircase in code along its middle line: each step at most half a block above the last, with room to stand. */
    List<String> stairCheck() {
        List<String> bad = new ArrayList<>();
        World w = summit == null ? null : Bukkit.getWorld(summit.world());
        if (w == null) {
            bad.add("not built");
            return bad;
        }
        int halves = (stairTop - 1 - stairBase) * 2;
        double last = stairBase + 1;
        int lastX = Integer.MIN_VALUE, lastZ = 0;
        for (double u = 0; u < halves; u += 0.05) {
            double a = u / path().size() * Math.PI * 2;
            int dx = (int) Math.round(Math.cos(a) * 5.1), dz = (int) Math.round(Math.sin(a) * 5.1);
            if (dx == lastX && dz == lastZ) continue;
            if (lastX != Integer.MIN_VALUE && dx != lastX && dz != lastZ) {
                // a diagonal move: a player steps through one of the two side columns, so take the easier one
                double s1 = surfaceAt(w, lastX, dz, u, halves, null), s2 = surfaceAt(w, dx, lastZ, u, halves, null);
                double mid = Double.isNaN(s1) ? s2 : Double.isNaN(s2) ? s1 : Math.min(s1, s2);
                if (!Double.isNaN(mid)) {
                    if (mid - last > 0.51) bad.add("jump of " + (mid - last) + " near " + (stairX + dx) + "," + (stairZ + dz));
                    last = Math.max(last, mid);
                }
            }
            lastX = dx;
            lastZ = dz;
            double surf = surfaceAt(w, dx, dz, u, halves, bad);
            if (Double.isNaN(surf)) continue;
            if (surf - last > 0.51) bad.add("jump of " + (surf - last) + " at " + (stairX + dx) + "," + (int) surf + "," + (stairZ + dz));
            last = surf;
        }
        if (w.getBlockAt(stairX, stairTop - 1, stairZ).getType() == Material.AIR) bad.add("no summit floor");
        if (stairTop - last > 0.51) bad.add("last step is " + (stairTop - last) + " below the summit");
        return bad;
    }
    /** The times Stairway and Destroy the Core really start at (the hourly alternation when it's on, else the config lists). */
    List<String> stairSchedule() {
        return stairTimes;
    }

    List<String> dtcSchedule() {
        return dtcTimes;
    }

    int stairHeight() {
        return summit == null ? 0 : stairTop - stairBase;
    }

    boolean stairRunning() {
        return stairOn;
    }

    boolean isCore(Block b) {
        return core != null && b.getWorld().equals(core.getWorld()) && b.getX() == core.getBlockX() && b.getY() == core.getBlockY() && b.getZ() == core.getBlockZ();
    }

    boolean coreRunning() {
        return core != null;
    }

    // ================================================================ destroy the core

    void dtcCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "status" : a[0].toLowerCase(Locale.ROOT);
        if (!EvadeHCF.staff(s) || sub.equals("status")) {
            if (core == null) EvadeHCF.msg(s, "&5Destroy the Core &7isn't running. Next: &f" + dtcNext());
            else EvadeHCF.msg(s, "&5The Core &7is at &f" + core.getBlockX() + ", " + core.getBlockY() + ", " + core.getBlockZ() + " &7(" + coreHp + "/" + coreMax + ").");
            return;
        }
        switch (sub) {
            case "start" -> startCore(s);
            case "stop" -> {
                if (core != null) EvadeHCF.hcfCast(EvadeHCF.c("&5&lDestroy the Core &7was stopped."));
                stopCore();
            }
            default -> EvadeHCF.bad(s, "/dtc status | start | stop");
        }
    }

    /** After a restart mid-event: put the pad back where the core stood. */
    void restoreCoreAfterRestart() {
        List<Integer> live = hcf.getConfig().getIntegerList("dtc.live");
        World w = hcf.world();
        if (live.size() != 3 || w == null || core != null) return;
        org.bukkit.block.Block b = w.getBlockAt(live.get(0), live.get(1), live.get(2));
        if (b.getType() == Material.AMETHYST_BLOCK)
            b.setType(hcf.getConfig().getIntegerList("dtc.site").size() == 3 ? Material.CRYING_OBSIDIAN : Material.RED_CONCRETE, false);
        hcf.getConfig().set("dtc.live", null);
        hcf.saveConfig();
        hcf.getLogger().info("DTC core from before the restart cleared at " + live);
    }

    private void startCore(CommandSender by) {
        if (core != null) return;
        List<Koth.Zone> pads = hcf.koth.zoneList();
        World w = hcf.world();
        if (pads.isEmpty() || w == null) {
            if (by != null) EvadeHCF.bad(by, "Needs the event pads (/hcf buildevents).");
            return;
        }
        List<Integer> site = hcf.getConfig().getIntegerList("dtc.site");
        Koth.Zone z = site.size() == 3 ? new Koth.Zone("the Core Sanctum", w.getName(), site.get(0), site.get(1), site.get(2), site.get(0), site.get(1), site.get(2))
                : pads.get(new Random().nextInt(pads.size()));
        int x = (z.x1() + z.x2()) / 2, zz = (z.z1() + z.z2()) / 2, y = site.size() == 3 ? site.get(1) : z.y1() + 2;
        w.getChunkAt(x >> 4, zz >> 4).load(true);
        core = new Location(w, x, y, zz);
        core.getBlock().setType(Material.AMETHYST_BLOCK, false);
        // remember it, so a restart mid-event puts the pad back; and end it if nobody finishes it
        hcf.getConfig().set("dtc.live", List.of(x, y, zz));
        hcf.saveConfig();
        Location mine = core;
        int maxMin = hcf.getConfig().getInt("dtc.max-minutes", 45);
        if (maxMin > 0) Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (core == mine) {
                EvadeHCF.hcfCast(EvadeHCF.c("&5&lDestroy the Core &7ended with no winner after " + maxMin + " minutes."));
                stopCore();
            }
        }, maxMin * 1200L);
        coreHp = coreMax;
        coreHits.clear();
        coreBar = Bukkit.createBossBar("§5§lDESTROY THE CORE", BarColor.PURPLE, BarStyle.SEGMENTED_10);
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.2f);
        EvadeHCF.syncBar(coreBar, coreFocus());
        EvadeHCF.hcfCast(EvadeHCF.c("&5&m          &r &5&lDESTROY THE CORE &5&m          "));
        EvadeHCF.hcfCast(EvadeHCF.c(" &7A core appeared on &f" + z.name() + " &7at &f" + x + ", " + zz + "&7."));
        EvadeHCF.hcfCast(EvadeHCF.c(" &7Mine it &f" + coreMax + " &7times. The team with the &fmost breaks &7wins."));
    }

    private String coreLeader() {
        return coreHits.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> {
            Team lt = e.getKey().startsWith("p:") ? null : hcf.teams.get(e.getKey());
            Player lp = e.getKey().startsWith("p:") ? Bukkit.getPlayer(UUID.fromString(e.getKey().substring(2))) : null;
            return (lt != null ? lt.name : lp != null ? lp.getName() : "?") + " &7(" + e.getValue() + ")";
        }).orElse("nobody");
    }

    private void stopCore() {
        if (core != null && core.getBlock().getType() == Material.AMETHYST_BLOCK) core.getBlock().setType(hcf.getConfig().getIntegerList("dtc.site").size() == 3 ? Material.CRYING_OBSIDIAN : Material.RED_CONCRETE, false);
        core = null;
        hcf.getConfig().set("dtc.live", null);
        hcf.saveConfig();
        if (coreBar != null) coreBar.removeAll();
        coreBar = null;
    }

    /** Falling off the Stairway never hurts: you just have to climb again. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStairFall(org.bukkit.event.entity.EntityDamageEvent e) {
        if (summit == null || e.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL || !(e.getEntity() instanceof Player p)) return;
        Location l = p.getLocation();
        if (!l.getWorld().getName().equals(summit.world())) return;
        double dx = l.getX() - stairX - 0.5, dz = l.getZ() - stairZ - 0.5;
        if (dx * dx + dz * dz <= 14 * 14 && l.getY() >= stairBase - 2) e.setCancelled(true);
    }

    boolean fallSafe(Location l) {
        if (summit == null || !l.getWorld().getName().equals(summit.world())) return false;
        double dx = l.getX() - stairX - 0.5, dz = l.getZ() - stairZ - 0.5;
        return dx * dx + dz * dz <= 14 * 14 && l.getY() >= stairBase - 2;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCoreBreak(BlockBreakEvent e) {
        if (core == null || !e.getBlock().getLocation().equals(core.getBlock().getLocation())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!hcf.canCap(p)) return;
        Team t = hcf.team(p);
        coreHp--;
        coreHits.merge(t != null ? t.id : "p:" + p.getUniqueId(), 1, Integer::sum);
        p.playSound(core, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.8f, 1.4f);
        if (coreHp % 25 == 0 && coreHp > 0)
            EvadeHCF.barNear(core, "&5&lCore &f" + coreHp + "/" + coreMax + " &7left. Leading: &f" + coreLeader());
        if (coreHp <= 0) {
            Location at = core.clone();
            stopCore();
            at.getWorld().createExplosion(at.clone().add(0.5, 0.5, 0.5), 0f, false, false);
            // the winner is whoever broke it most: a team, or a player on their own
            String best = coreHits.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            int hits = best == null ? 0 : coreHits.get(best);
            Team wt = best == null || best.startsWith("p:") ? null : hcf.teams.get(best);
            Player solo = best != null && best.startsWith("p:") ? Bukkit.getPlayer(UUID.fromString(best.substring(2))) : null;
            String who = wt != null ? "&c" + wt.name : solo != null ? "&f" + solo.getName() : "&f" + p.getName();
            EvadeHCF.hcfCast(EvadeHCF.c("&5&lCORE DESTROYED &7" + who + " &7wins with the most breaks (&f" + hits + "&7)!"));
            EvadeHCF.titleAll("&5&lCORE DESTROYED", who + " &7wins with &f" + hits + " &7breaks.");
            for (Player o : Bukkit.getOnlinePlayers()) o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
            if (wt != null) {
                hcf.extras.points.merge(wt.id, hcf.getConfig().getInt("points.dtc", 20), Integer::sum);
                if (hcf.quests != null) hcf.quests.add(wt, "dtc", 1);
                for (Player m : Extras.took(hcf, wt, null)) {
                    hcf.shop.add(m, hcf.getConfig().getInt("dtc.shards", 35), "Destroy the Core");
                    hcf.spawnExtras.giveKey(m, 0, 1, "Destroy the Core");
                    if (hcf.progress != null) hcf.progress.eventWin(m);
                }
            } else {
                Player w2 = solo != null ? solo : p;
                hcf.shop.add(w2, hcf.getConfig().getInt("dtc.shards", 35), "Destroy the Core");
                hcf.spawnExtras.giveKey(w2, 0, 1, "Destroy the Core");
                if (hcf.progress != null) hcf.progress.eventWin(w2);
            }
            if (hcf.eventsMax != null) hcf.eventsMax.won("dtc", "Destroy the Core", wt, wt == null ? (solo != null ? solo : p) : null, at);
            hcf.save();
        }
    }
}
