package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * The community side, taken from what players loved about the old big HCF servers and leaving out what they hated:
 * a weekly Citadel siege, player votes on the rules, reports and a real appeals process, rotating team sizes,
 * and a plain "no store, ever" answer for anyone who asks.
 */
final class Community {
    private final EvadeHCF hcf;

    // citadel
    Koth.Zone citadel;
    private boolean citOn;
    private String citHolder;      // team id holding the cap right now
    private int citHeld;           // seconds the current holder has held it
    private long citEnds;
    private BossBar citBar;
    private final int citCapSec, citMaxMin;
    private final DayOfWeek citDay;
    private final String citAt;
    private String citLastSlot = "";
    String lastCitadelWinner = "";

    // polls
    private String pollQ;
    private final List<String> pollOpts = new ArrayList<>();
    private final Map<UUID, Integer> votes = new HashMap<>();
    private long pollEnds;

    // reports and appeals
    private final Map<UUID, Long> reportCd = new HashMap<>(), appealCd = new HashMap<>();
    private final File reportFile, appealFile;

    int teamSize; // 0 = use config

    Community(EvadeHCF hcf) {
        this.hcf = hcf;
        var c = hcf.getConfig();
        citCapSec = c.getInt("citadel.cap-seconds", 300);
        citMaxMin = c.getInt("citadel.max-minutes", 60);
        DayOfWeek d;
        try {
            d = DayOfWeek.valueOf(c.getString("citadel.day", "SATURDAY").toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            d = DayOfWeek.SUNDAY;
        }
        citDay = d;
        citAt = c.getString("citadel.time", "18:00");
        reportFile = new File(hcf.getDataFolder(), "reports.log");
        appealFile = new File(hcf.getDataFolder(), "appeals.log");
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null) {
            ConfigurationSection z = y.getConfigurationSection("citadel");
            if (z != null)
                citadel = new Koth.Zone("Citadel", z.getString("world", "world"), z.getInt("x1"), z.getInt("y1"), z.getInt("z1"), z.getInt("x2"), z.getInt("y2"), z.getInt("z2"));
            lastCitadelWinner = y.getString("citadelWinner", "");
            pollQ = y.getString("poll.q");
            pollOpts.addAll(y.getStringList("poll.opts"));
            pollEnds = y.getLong("poll.ends", 0);
            ConfigurationSection v = y.getConfigurationSection("poll.votes");
            if (v != null) for (String k : v.getKeys(false)) votes.put(UUID.fromString(k), v.getInt(k));
            teamSize = y.getInt("teamsize", 0);
        }
        applyTeamSize();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    void save(YamlConfiguration y) {
        if (citadel != null) {
            y.set("citadel.world", citadel.world());
            y.set("citadel.x1", citadel.x1());
            y.set("citadel.y1", citadel.y1());
            y.set("citadel.z1", citadel.z1());
            y.set("citadel.x2", citadel.x2());
            y.set("citadel.y2", citadel.y2());
            y.set("citadel.z2", citadel.z2());
        }
        y.set("citadelWinner", lastCitadelWinner);
        if (pollQ != null) {
            y.set("poll.q", pollQ);
            y.set("poll.opts", pollOpts);
            y.set("poll.ends", pollEnds);
            votes.forEach((u, n) -> y.set("poll.votes." + u, n));
        }
        if (teamSize > 0) y.set("teamsize", teamSize);
    }

    void applyTeamSize() {
        if (teamSize > 0) {
            hcf.roster = teamSize;
            hcf.online = teamSize;
        }
    }

    private void tick() {
        citadelTick();
        if (pollQ != null && pollEnds > 0 && System.currentTimeMillis() >= pollEnds) endPoll(Bukkit.getConsoleSender());
    }

    // ================================================================ citadel

    long citadelSecs() {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String[] p = citAt.split(":");
        ZonedDateTime t = now.withHour(Integer.parseInt(p[0].trim())).withMinute(Integer.parseInt(p[1].trim())).withSecond(0).withNano(0);
        while (t.getDayOfWeek() != citDay || !t.isAfter(now)) t = t.plusDays(1);
        return java.time.Duration.between(now, t).getSeconds();
    }

    String citadelNext() {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String[] p = citAt.split(":");
        ZonedDateTime t = now.withHour(Integer.parseInt(p[0].trim())).withMinute(Integer.parseInt(p[1].trim())).withSecond(0).withNano(0);
        while (t.getDayOfWeek() != citDay || !t.isAfter(now)) t = t.plusDays(1);
        return citDay.name().charAt(0) + citDay.name().substring(1, 3).toLowerCase(Locale.ROOT) + " " + citAt + " ET &8(in "
                + EvadeHCF.time(java.time.Duration.between(now, t).getSeconds()) + ")";
    }

    boolean citadelRunning() {
        return citOn;
    }

    org.bukkit.Location citadelFocus() {
        if (citadel == null) return null;
        org.bukkit.World w = Bukkit.getWorld(citadel.world());
        return w == null ? null : new org.bukkit.Location(w, (citadel.x1() + citadel.x2()) / 2.0, citadel.y1(), (citadel.z1() + citadel.z2()) / 2.0);
    }

    String hud() {
        if (!citOn) return null;
        Team t = citHolder == null ? null : hcf.teams.get(citHolder);
        return "&4&lCitadel &f" + (t == null ? "Open" : t.name + " " + EvadeHCF.time(Math.max(0, citCapSec - citHeld)));
    }

    void citadelCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "status" : a[0].toLowerCase(Locale.ROOT);
        if (!EvadeHCF.staff(s) || sub.equals("status")) {
            if (citadel == null) EvadeHCF.msg(s, "The Citadel hasn't been built yet.");
            else if (citOn) EvadeHCF.msg(s, "&4Citadel &7is under siege at &f" + citadel.where() + "&7. " + hud());
            else EvadeHCF.msg(s, "&4Citadel &7at &f" + citadel.where() + "&7. Next siege: &f" + citadelNext()
                    + (lastCitadelWinner.isEmpty() ? "" : "&7. Held by &c" + lastCitadelWinner));
            return;
        }
        switch (sub) {
            case "build" -> buildCitadel(s);
            case "start" -> startCitadel();
            case "stop" -> {
                if (citOn) EvadeHCF.hcfCast(EvadeHCF.c("&4&lCitadel &7siege was stopped."));
                stopCitadel();
            }
            default -> EvadeHCF.bad(s, "/citadel status | build | start | stop");
        }
    }

    void startCitadel() {
        if (citOn || citadel == null) {
            if (citadel == null) hcf.getLogger().warning("Citadel isn't built (/citadel build).");
            return;
        }
        if (hcf.koth.running()) hcf.koth.command(Bukkit.getConsoleSender(), new String[]{"stop"});
        citOn = true;
        citHolder = null;
        citHeld = 0;
        citEnds = System.currentTimeMillis() + citMaxMin * 60_000L;
        citBar = Bukkit.createBossBar("§4§lCITADEL SIEGE", BarColor.RED, BarStyle.SEGMENTED_10);
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.9f, 0.7f);
        EvadeHCF.syncBar(citBar, citadelFocus());
        EvadeHCF.hcfCast(EvadeHCF.c("&4&m          &r &4&lCITADEL SIEGE &4&m          "));
        EvadeHCF.hcfCast(EvadeHCF.c(" &7The Citadel at &f" + citadel.where() + " &7is open."));
        EvadeHCF.discord(":european_castle: The Citadel siege has started at " + citadel.where() + ".");
        EvadeHCF.hcfCast(EvadeHCF.c(" &7Hold the keep with only your team on it for &f" + EvadeHCF.time(citCapSec) + "&7."));
        EvadeHCF.hcfCast(EvadeHCF.c(" &7A contested keep pauses the clock. If another team takes it, the clock restarts."));
        EvadeHCF.hcfCast(EvadeHCF.c(" &7The winners hold the Citadel for the week: keys, shards, a life each and F-Top points."));
    }

    private void stopCitadel() {
        citOn = false;
        if (citBar != null) citBar.removeAll();
        citBar = null;
    }

    private void citadelTick() {
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String slot = now.toLocalDate() + " " + citAt;
        String hm = String.format("%02d:%02d", now.getHour(), now.getMinute());
        if (!citOn && citadel != null && now.getDayOfWeek() == citDay && hm.equals(citAt) && !slot.equals(citLastSlot) && !hcf.sotw()) {
            citLastSlot = slot;
            startCitadel();
        }
        if (!citOn && citadel != null) hcf.preWarn("&4&lCitadel Siege", t -> t.getDayOfWeek() == citDay && EvadeHCF.hm(t).equals(citAt));
        if (!citOn) return;
        if (System.currentTimeMillis() > citEnds) {
            EvadeHCF.hcfCast(EvadeHCF.c("&4&lCitadel &7nobody held the keep long enough. It stays unclaimed this week."));
            stopCitadel();
            return;
        }
        Set<Team> in = new HashSet<>();
        boolean loner = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!citadel.in(p.getLocation()) || !hcf.canCap(p)) continue;
            Team t = hcf.team(p);
            if (t == null) loner = true;
            else in.add(t);
        }
        if (in.size() == 1 && !loner) {
            Team t = in.iterator().next();
            if (!t.id.equals(citHolder)) {
                Team old = citHolder == null ? null : hcf.teams.get(citHolder);
                citHolder = t.id;
                citHeld = 0;
                EvadeHCF.hcfCast(EvadeHCF.c("&4&lCitadel &c" + t.name + " &7took the keep" + (old == null ? "" : " from &c" + old.name) + "&7."));
            } else if (++citHeld >= citCapSec) {
                winCitadel(t);
                return;
            } else if ((citCapSec - citHeld) % 60 == 0)
                EvadeHCF.hcfCast(EvadeHCF.c("&4&lCitadel &c" + t.name + " &7needs &f" + EvadeHCF.time(citCapSec - citHeld) + " &7more."));
        }
        if (citBar != null) {
            citBar.setProgress(Math.min(1, citHeld / (double) citCapSec));
            String h = hud();
            citBar.setTitle(org.bukkit.ChatColor.translateAlternateColorCodes('&', h == null ? "Citadel" : h + (in.size() > 1 || (loner && !in.isEmpty()) ? " &e(contested)" : "")));
            EvadeHCF.syncBar(citBar, citadelFocus());
        }
    }

    private void winCitadel(Team t) {
        stopCitadel();
        lastCitadelWinner = t.name;
        EvadeHCF.hcfCast(EvadeHCF.c("&4&m          &r &4&lCITADEL TAKEN &4&m          "));
        EvadeHCF.hcfCast(EvadeHCF.c(" &c" + t.name + " &7hold the Citadel this week!"));
        for (Player o : Bukkit.getOnlinePlayers()) o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 0.8f);
        hcf.extras.points.merge(t.id, hcf.getConfig().getInt("points.citadel", 40), Integer::sum);
        for (Player m : Extras.took(hcf, t, hcf.world() == null ? null : new org.bukkit.Location(hcf.world(), (citadel.x1() + citadel.x2()) / 2.0, 64, (citadel.z1() + citadel.z2()) / 2.0))) {
            hcf.shop.add(m, hcf.getConfig().getInt("shards.per-citadel", 75), "Citadel");
            hcf.spawnExtras.giveKey(m, 2, 1, "Citadel");
            if (hcf.progress != null) hcf.progress.eventWin(m);
            hcf.extras.giveLife(m.getUniqueId(), 1);
        }
        EvadeHCF.titleAll("&4&lCITADEL TAKEN", "&c" + t.name);
        if (hcf.eventsMax != null) {
            hcf.eventsMax.won("citadel", "Citadel", t, null, citadelFocus());
            hcf.eventsMax.citadelWon(t);
        }
        hcf.save();
    }

    /**
     * The Citadel: a black and red fortress on the flat ground of the north road, inside the warzone. A square curtain wall
     * with four towers you can climb, two gatehouses the road runs through, an open courtyard with a roofed pavilion over
     * the cap point, stairs up to the wall walk, and one secret way in: a trapdoor hidden by a bush outside the east wall,
     * a tunnel under the wall to a hidden chamber, and a ladder up to a trapdoor in the courtyard floor.
     */
    private static final Set<Material> PAD = EnumSet.of(Material.RED_CONCRETE, Material.GOLD_BLOCK, Material.REDSTONE_BLOCK, Material.RED_WOOL,
            Material.RED_TERRACOTTA, Material.RED_CONCRETE_POWDER, Material.RED_GLAZED_TERRACOTTA);

    /**
     * Evens the Citadel's capture pad: finds the red centre blocks, finds the whole red and gold pad round them, and
     * re-lays it as a pad of equal reach on every side of that centre (trimmed to the shortest side, so it never runs
     * into the pillars), with a gold border and red inside, any red carpet kept to the new pad only. The capture zone
     * is moved to cover exactly the new pad. Running it again changes nothing.
     */
    void evenCitadelPad(CommandSender by) {
        if (citadel == null) return;
        World w = Bukkit.getWorld(citadel.world());
        if (w == null) return;
        int y = citadel.y1() + 1;
        int ccx = (citadel.x1() + citadel.x2()) / 2, ccz = (citadel.z1() + citadel.z2()) / 2;
        // the floor level of the pad: the layer near y with redstone in it
        int py = Integer.MIN_VALUE;
        List<int[]> core = new ArrayList<>();
        for (int yy = y - 2; yy <= y + 2 && core.isEmpty(); yy++) {
            for (int x = ccx - 12; x <= ccx + 12; x++)
                for (int z = ccz - 12; z <= ccz + 12; z++)
                    if (w.getBlockAt(x, yy, z).getType() == Material.REDSTONE_BLOCK) core.add(new int[]{x, z});
            if (!core.isEmpty()) py = yy;
        }
        if (core.isEmpty()) {
            if (by != null) EvadeHCF.bad(by, "No red centre found on the Citadel pad.");
            return;
        }
        int cx1 = Integer.MAX_VALUE, cx2 = Integer.MIN_VALUE, cz1 = Integer.MAX_VALUE, cz2 = Integer.MIN_VALUE;
        for (int[] c : core) {
            cx1 = Math.min(cx1, c[0]);
            cx2 = Math.max(cx2, c[0]);
            cz1 = Math.min(cz1, c[1]);
            cz2 = Math.max(cz2, c[1]);
        }
        // the whole pad: red and gold joined to the centre
        Set<Long> pad = new HashSet<>();
        Deque<int[]> q = new ArrayDeque<>();
        for (int[] c : core) {
            pad.add(((long) c[0] << 32) ^ (c[1] & 0xffffffffL));
            q.add(c);
        }
        int px1 = cx1, px2 = cx2, pz1 = cz1, pz2 = cz2;
        Map<Material, Integer> reds = new HashMap<>();
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + o[0], z = c[1] + o[1];
                long k = ((long) x << 32) ^ (z & 0xffffffffL);
                if (pad.contains(k) || Math.abs(x - ccx) > 20 || Math.abs(z - ccz) > 20) continue;
                Material m = w.getBlockAt(x, py, z).getType();
                if (!PAD.contains(m)) continue;
                if (m != Material.GOLD_BLOCK && m != Material.REDSTONE_BLOCK) reds.merge(m, 1, Integer::sum);
                pad.add(k);
                q.add(new int[]{x, z});
                px1 = Math.min(px1, x);
                px2 = Math.max(px2, x);
                pz1 = Math.min(pz1, z);
                pz2 = Math.max(pz2, z);
            }
        }
        Material red = reds.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Material.RED_CONCRETE);
        // equal reach from the centre block(s) on all four sides: the shortest one
        int reach = Math.min(Math.min(cx1 - px1, px2 - cx2), Math.min(cz1 - pz1, pz2 - cz2));
        reach = Math.max(3, reach);
        int nx1 = cx1 - reach, nx2 = cx2 + reach, nz1 = cz1 - reach, nz2 = cz2 + reach;
        // what the courtyard floor is made of, just off the pad
        Map<Material, Integer> floorCount = new HashMap<>();
        for (int x = px1 - 2; x <= px2 + 2; x++)
            for (int z = pz1 - 2; z <= pz2 + 2; z++) {
                if (x >= px1 && x <= px2 && z >= pz1 && z <= pz2) continue;
                Material m = w.getBlockAt(x, py, z).getType();
                if (m.isOccluding() && !PAD.contains(m)) floorCount.merge(m, 1, Integer::sum);
            }
        Material floor = floorCount.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Material.STONE_BRICKS);
        int changed = 0;
        for (int x = Math.min(px1, nx1); x <= Math.max(px2, nx2); x++)
            for (int z = Math.min(pz1, nz1); z <= Math.max(pz2, nz2); z++) {
                boolean in = x >= nx1 && x <= nx2 && z >= nz1 && z <= nz2;
                boolean ring = in && (x == nx1 || x == nx2 || z == nz1 || z == nz2);
                boolean centre = x >= cx1 && x <= cx2 && z >= cz1 && z <= cz2;
                long k = ((long) x << 32) ^ (z & 0xffffffffL);
                Block b = w.getBlockAt(x, py, z), above = w.getBlockAt(x, py + 1, z);
                Material want = !in ? (pad.contains(k) ? floor : null) : centre ? Material.REDSTONE_BLOCK : ring ? Material.GOLD_BLOCK : red;
                if (want != null && b.getType() != want) {
                    b.setType(want, false);
                    changed++;
                }
                if (!in && above.getType() == Material.RED_CARPET) {
                    above.setType(Material.AIR, false);
                    changed++;
                }
            }
        citadel = new Koth.Zone("Citadel", citadel.world(), nx1, citadel.y1(), nz1, nx2, citadel.y2(), nz2);
        hcf.save();
        String msg = "CITADEL PAD centre x " + cx1 + ".." + cx2 + " z " + cz1 + ".." + cz2 + ", old pad x " + px1 + ".." + px2 + " z " + pz1 + ".." + pz2
                + ", new pad x " + nx1 + ".." + nx2 + " z " + nz1 + ".." + nz2 + " (" + red + ", floor " + floor + "), " + changed + " blocks";
        hcf.getLogger().info(msg);
        if (by != null) EvadeHCF.msg(by, "Citadel pad evened: " + (nx2 - nx1 + 1) + "x" + (nz2 - nz1 + 1) + ", centred.");
    }

    static final int CIT_W = 34; // outer face of the curtain wall, from the middle

    private int[] cfgXYZ(String key) {
        List<Integer> l = hcf.getConfig().getIntegerList(key);
        return l.size() == 3 ? new int[]{l.get(0), l.get(1), l.get(2)} : null;
    }

    /** Problems with the Citadel, or an empty list when it all checks out. */
    List<String> citadelCheck() {
        List<String> bad = new ArrayList<>();
        World w = hcf.world();
        if (w == null || citadel == null) {
            bad.add("not built");
            return bad;
        }
        int cx = (citadel.x1() + citadel.x2()) / 2, cz = (citadel.z1() + citadel.z2()) / 2, y = citadel.y1() + 1, W = CIT_W;
        if (!w.getBlockAt(cx, y + 3, cz).isEmpty()) bad.add("cap point is blocked");
        if (!w.getBlockAt(cx, y + 9, cz).getType().isSolid()) bad.add("no pavilion roof");
        for (int[] o : new int[][]{{W - 1, 10}, {-(W - 1), -10}, {10, W - 1}, {-10, -(W - 1)}})
            if (!w.getBlockAt(cx + o[0], y + 6, cz + o[1]).getType().isSolid()) bad.add("wall missing at " + (cx + o[0]) + "," + (cz + o[1]));
        for (int side : new int[]{-1, 1})
            for (int k : new int[]{W - 5, W, W + 3})
                if (!w.getBlockAt(cx, y + 2, cz + side * k).isEmpty() || !w.getBlockAt(cx, y + 1, cz + side * k).isEmpty()) {
                    bad.add((side < 0 ? "north" : "south") + " gate is blocked");
                    break;
                }
        int[] sec = cfgXYZ("citadel.secret"), in = cfgXYZ("citadel.inner"), ch = cfgXYZ("citadel.chamber");
        if (sec == null || in == null || ch == null) {
            bad.add("secret way not recorded");
            return bad;
        }
        if (!w.getBlockAt(sec[0], sec[1], sec[2]).getType().name().endsWith("_TRAPDOOR")) bad.add("no hidden trapdoor outside");
        for (int yy = sec[1] - 1; yy >= sec[1] - 11; yy--)
            if (w.getBlockAt(sec[0], yy, sec[2]).getType() != Material.LADDER) {
                bad.add("outside ladder is broken at y " + yy);
                break;
            }
        for (int x = ch[0] - 10; x < sec[0]; x++)
            if (!w.getBlockAt(x, ch[1] + 1, ch[2]).isPassable() && x > ch[0] + 10) {
                bad.add("tunnel blocked at x " + x);
                break;
            }
        if (!w.getBlockAt(ch[0], ch[1] + 2, ch[2]).isEmpty()) bad.add("hidden chamber is filled in");
        if (!w.getBlockAt(in[0], in[1], in[2]).getType().name().endsWith("_TRAPDOOR")) bad.add("no trapdoor in the courtyard");
        for (int yy = in[1] - 1; yy >= in[1] - 11; yy--)
            if (w.getBlockAt(in[0], yy, in[2]).getType() != Material.LADDER) {
                bad.add("courtyard ladder is broken at y " + yy);
                break;
            }
        return bad;
    }

    /** One step of the wall stairs: a stone stair with an upside-down stair under it, so the flight is a clean sloped band. */
    private static void citadelStep(World w, int x, int y, int z, int i) {
        boolean pier = i >= 2 && i % 3 == 2;
        for (int yy = 1; yy < i; yy++)
            w.getBlockAt(x, y + yy, z).setType(pier ? (yy == i - 1 ? Material.CHISELED_STONE_BRICKS : Material.STONE_BRICKS) : Material.AIR, false);
        if (i >= 1) w.getBlockAt(x, y + i, z).setBlockData(Bukkit.createBlockData("minecraft:stone_brick_stairs[facing=north,half=top]"), false);
        w.getBlockAt(x, y + 1 + i, z).setBlockData(Bukkit.createBlockData("minecraft:stone_brick_stairs[facing=north]"), false);
    }

    /**
     * Re-centres the Citadel's two gates on the road paving (8 wide, centred half a block west of x 0): the passage, the
     * arch, the portcullis, the apron and the lanterns and banners either side are moved so both sides match.
     */
    void centreCitadelGates() {
        World w = hcf.world();
        if (w == null || citadel == null) return;
        int cx = (citadel.x1() + citadel.x2()) / 2, cz = (citadel.z1() + citadel.z2()) / 2, y = hcf.shaper.floor(), W = CIT_W;
        java.util.function.BiConsumer<int[], String> bd = (p, s) -> w.getBlockAt(p[0], p[1], p[2]).setBlockData(Bukkit.createBlockData(Palette.map(s, true)), false);
        for (int s : new int[]{-1, 1}) {
            for (int k = W - 5; k <= W + 3; k++) {
                int z = cz + s * k;
                // passage: x -4..3, arch row above it -3..2
                for (int yy = 1; yy <= 6; yy++) w.getBlockAt(cx - 4, y + yy, z).setType(Material.AIR, false);
                w.getBlockAt(cx - 3, y + 7, z).setType(Material.AIR, false);
                w.getBlockAt(cx + 3, y + 7, z).setType(Material.STONE_BRICKS, false);
                for (int dx = -4; dx <= 3; dx++) w.getBlockAt(cx + dx, y, z).setType(dx == -1 || dx == 0 ? Material.SMOOTH_STONE : Material.STONE_BRICKS, false);
            }
            int fz = cz + s * (W + 3), iz = cz + s * (W - 5);
            String out = s < 0 ? "north" : "south";
            w.getBlockAt(cx - 3, y + 7, fz).setType(Material.IRON_BARS, false);
            w.getBlockAt(cx + 3, y + 7, fz).setType(Material.STONE_BRICKS, false);
            for (int z : new int[]{fz, iz}) {
                String facing = z == fz ? out : (s < 0 ? "south" : "north");
                int oz = z == fz ? s : -s;
                // the left lantern post and banner move one out, so they sit as far from the passage as the right ones
                w.getBlockAt(cx - 4, y + 1, z + oz).setType(Material.AIR, false);
                w.getBlockAt(cx - 4, y + 2, z + oz).setType(Material.AIR, false);
                w.getBlockAt(cx - 5, y + 1, z + oz).setType(Material.STONE_BRICK_WALL, false);
                w.getBlockAt(cx - 5, y + 2, z + oz).setType(Material.LANTERN, false);
                w.getBlockAt(cx - 5, y + 11, z + oz).setType(Material.AIR, false);
                w.getBlockAt(cx - 5, y + 5, z + oz).setType(Material.AIR, false);
                bd.accept(new int[]{cx - 6, y + 11, z + oz}, "minecraft:red_wall_banner[facing=" + facing + "]");
                bd.accept(new int[]{cx - 6, y + 5, z + oz}, "minecraft:stone_brick_wall");
            }
            for (int k = W + 4; k <= W + 6; k++)
                for (int dx = -4; dx <= 3; dx++) w.getBlockAt(cx + dx, y, cz + s * k).setType(dx == -1 || dx == 0 ? Material.SMOOTH_STONE : Material.STONE_BRICKS, false);
        }
        hcf.getLogger().info("CITADEL gates centred on the road");
    }

    /** Rebuilds the Citadel's two wall stairways in place, without touching the rest of it. */
    void fixCitadelStairs() {
        World w = hcf.world();
        if (w == null || citadel == null) return;
        int cx = (citadel.x1() + citadel.x2()) / 2, cz = (citadel.z1() + citadel.z2()) / 2, y = hcf.shaper.floor(), W = CIT_W;
        for (int sx : new int[]{-1, 1})
            for (int i = 0; i < 12; i++)
                for (int x : new int[]{cx + sx * (W - 3), cx + sx * (W - 4)}) citadelStep(w, x, y, cz - 6 - i, i);
        hcf.getLogger().info("CITADEL stairs rebuilt");
    }

    void buildCitadel(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        int cx = hcf.getConfig().getInt("citadel.x", 0), cz = hcf.getConfig().getInt("citadel.z", -240);
        final int W = CIT_W, M = W + 8;
        for (int x = (cx - M - 12) >> 4; x <= (cx + M + 12) >> 4; x++) for (int z = (cz - M) >> 4; z <= (cz + M) >> 4; z++) w.getChunkAt(x, z).load(true);
        final int y = hcf.shaper.floor();
        Random rnd = new Random(cx * 31L + cz);
        java.util.function.BiFunction<Integer, Integer, Boolean> roadBand = (x, z) -> Math.abs(x) <= WorldShaper.HW;

        // 0. clear the site (the road outside the walls is left as it is) and put solid ground under it
        for (int x = cx - W - 3; x <= cx + W + 3; x++)
            for (int z = cz - W - 3; z <= cz + W + 3; z++) {
                boolean outside = Math.abs(x - cx) > W || Math.abs(z - cz) > W;
                if (outside && roadBand.apply(x, z) && Math.abs(x - cx) > 8) continue;
                for (int yy = y + 1; yy <= y + 60; yy++) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                for (int yy = y - 1; yy >= y - 5; yy--) {
                    Block b = w.getBlockAt(x, yy, z);
                    if (!b.getType().isSolid() || b.isLiquid()) b.setType(yy >= y - 3 ? Material.DIRT : Material.STONE, false);
                }
                if (outside && !roadBand.apply(x, z)) w.getBlockAt(x, y, z).setType(Material.GRASS_BLOCK, false);
            }

        // 1. the courtyard floor
        for (int dx = -(W - 3); dx <= W - 3; dx++)
            for (int dz = -(W - 3); dz <= W - 3; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                Material m;
                if (Math.abs(dx) <= 3 && Math.abs(dz) <= 3) m = dx == 0 && dz == 0 ? Material.REDSTONE_BLOCK : Material.RED_CONCRETE;
                else if (r == 4) m = Material.GOLD_BLOCK;
                else if (Math.abs(dx) <= 3) m = dx == 0 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS;
                else if (r % 6 == 0) m = Material.RED_NETHER_BRICKS;
                else if (r == W - 3) m = Material.POLISHED_BLACKSTONE_BRICKS;
                else m = rnd.nextInt(9) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : ((dx + dz) & 1) == 0 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE;
                w.getBlockAt(cx + dx, y, cz + dz).setType(m, false);
            }

        // 2. the curtain wall: 3 thick, 12 high, red bands, merlons and lanterns on top, buttresses outside
        for (int dx = -W - 1; dx <= W + 1; dx++)
            for (int dz = -W - 1; dz <= W + 1; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz), r = Math.max(ax, az);
                if (r == W + 1) {
                    // buttresses every 8 blocks along the outer face, not at the gates or the towers
                    int along = ax == W + 1 ? dz : dx;
                    if (ax == W + 1 && az == W + 1) continue;
                    if (Math.floorMod(along, 8) != 4 || Math.abs(along) > W - 7 || (az == W + 1 && ax <= 10)) continue;
                    for (int yy = 1; yy <= 9; yy++) w.getBlockAt(cx + dx, y + yy, cz + dz).setType(yy == 9 ? Material.POLISHED_BLACKSTONE_BRICK_SLAB
                            : yy == 6 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS, false);
                    w.getBlockAt(cx + dx, y, cz + dz).setType(Material.POLISHED_BLACKSTONE, false);
                    continue;
                }
                if (r < W - 2 || r > W) continue;
                boolean outer = r == W, inner = r == W - 2;
                int along = ax >= az ? dz : dx;
                for (int yy = 0; yy <= 14; yy++) {
                    Material m = null;
                    if (yy == 0) m = Material.POLISHED_BLACKSTONE;
                    else if (yy <= 11) m = (outer || inner) && (yy == 6 || yy == 11) ? Material.RED_NETHER_BRICKS
                            : yy == 1 ? Material.POLISHED_BLACKSTONE : rnd.nextInt(8) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS;
                    else if (yy == 12) m = outer || inner ? Material.POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_DEEPSLATE;
                    else if (yy == 13 && outer) m = Math.floorMod(along, 2) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : null;
                    else if (yy == 14 && outer && Math.floorMod(along, 8) == 0) m = Material.LANTERN;
                    if (m != null) w.getBlockAt(cx + dx, y + yy, cz + dz).setType(m, false);
                }
            }

        // 3. four corner towers, hollow above the wall walk, with doors onto the walk and a ladder to the roof
        for (int sx : new int[]{-1, 1})
            for (int sz : new int[]{-1, 1}) {
                int tx = cx + sx * (W - 1), tz = cz + sz * (W - 1);
                for (int a = -5; a <= 5; a++)
                    for (int b = -5; b <= 5; b++) {
                        boolean shell = Math.abs(a) == 5 || Math.abs(b) == 5;
                        for (int yy = 0; yy <= 21; yy++) {
                            Material m;
                            if (yy == 0) m = Material.POLISHED_BLACKSTONE;
                            else if (yy <= 12 || yy == 20) m = shell && (yy == 6 || yy == 11 || yy == 20) ? Material.RED_NETHER_BRICKS
                                    : yy == 12 && !shell ? Material.POLISHED_DEEPSLATE : rnd.nextInt(8) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS;
                            else if (yy < 20) m = shell ? (yy == 17 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS) : Material.AIR;
                            else m = shell && Math.floorMod(a + b, 2) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.AIR;
                            w.getBlockAt(tx + a, y + yy, tz + b).setType(m, false);
                        }
                        // arrow slits
                        if (shell && (Math.abs(a) == 5 ^ Math.abs(b) == 5) && (a == 0 || b == 0))
                            for (int yy = 15; yy <= 17; yy++) w.getBlockAt(tx + a, y + yy, tz + b).setType(Material.IRON_BARS, false);
                    }
                // doors from the wall walk (one on each wall that meets this tower)
                for (int yy = 13; yy <= 14; yy++) {
                    w.getBlockAt(tx - sx * 5, y + yy, tz).setType(Material.AIR, false);
                    w.getBlockAt(tx, y + yy, tz - sz * 5).setType(Material.AIR, false);
                }
                // ladder to the roof in the outer corner, hole in the roof above it
                int lx = tx + sx * 4, lz = tz + sz * 4;
                for (int yy = 13; yy <= 20; yy++)
                    w.getBlockAt(lx, y + yy, lz).setBlockData(Bukkit.createBlockData("minecraft:ladder[facing=" + (sx > 0 ? "west" : "east") + "]"), false);
                w.getBlockAt(lx, y + 21, lz).setType(Material.AIR, false);
                w.getBlockAt(tx, y + 19, tz).setType(Material.IRON_CHAIN, false);
                w.getBlockAt(tx, y + 18, tz).setBlockData(Bukkit.createBlockData("minecraft:lantern[hanging=true]"), false);
                w.getBlockAt(tx, y + 22, tz).setType(Material.POLISHED_BLACKSTONE_BRICK_WALL, false);
                w.getBlockAt(tx, y + 23, tz).setType(Material.LANTERN, false);
            }

        // 4. two gatehouses the road runs through, with turrets, a raised portcullis and banners
        for (int s : new int[]{-1, 1}) {
            for (int dx = -8; dx <= 8; dx++)
                for (int k = W - 5; k <= W + 3; k++) {
                    int z = cz + s * k, ax = Math.abs(dx);
                    boolean face = k == W + 3 || k == W - 5, turret = ax >= 6;
                    int top = turret ? 18 : 15;
                    for (int yy = 0; yy <= top + 1; yy++) {
                        Material m;
                        if (yy == 0) m = ax <= 3 ? (dx == 0 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS) : Material.POLISHED_BLACKSTONE;
                        else if (ax <= 3 && yy <= 6) m = Material.AIR; // the passage
                        else if (ax <= 2 && yy == 7) m = Material.AIR;
                        else if (yy == top + 1) m = (face || ax == 8 || (turret && ax == 6)) && Math.floorMod(dx + k, 2) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.AIR;
                        else if (yy == top) m = Material.POLISHED_DEEPSLATE;
                        else if (yy == 8 && ax <= 2) m = dx == 0 && Math.floorMod(k, 3) == 0 ? Material.SHROOMLIGHT : Material.DEEPSLATE_TILES;
                        else if ((yy == 8 || yy == 13) && (face || ax == 8)) m = Material.RED_NETHER_BRICKS;
                        else if (yy == 9 && dx == 0 && face) m = Material.CHISELED_POLISHED_BLACKSTONE;
                        else m = rnd.nextInt(8) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS;
                        w.getBlockAt(cx + dx, y + yy, z).setType(m, false);
                    }
                }
            int fz = cz + s * (W + 3), iz = cz + s * (W - 5);
            String out = s < 0 ? "north" : "south";
            // the raised portcullis: a row of iron bars across the top of the arch on the outer face
            for (int dx = -2; dx <= 2; dx++) w.getBlockAt(cx + dx, y + 7, fz).setType(Material.IRON_BARS, false);
            // banners and lanterns either side of the arch, on both faces
            for (int z : new int[]{fz, iz}) {
                String facing = z == fz ? out : (s < 0 ? "south" : "north");
                int oz = z == fz ? s : -s;
                for (int dx : new int[]{-5, 5}) {
                    w.getBlockAt(cx + dx, y + 11, z + oz).setBlockData(Bukkit.createBlockData("minecraft:red_wall_banner[facing=" + facing + "]"), false);
                    w.getBlockAt(cx + dx, y + 5, z + oz).setBlockData(Bukkit.createBlockData("minecraft:polished_blackstone_brick_wall"), false);
                }
                for (int dx : new int[]{-4, 4}) {
                    w.getBlockAt(cx + dx, y + 1, z + oz).setType(Material.POLISHED_BLACKSTONE_BRICK_WALL, false);
                    w.getBlockAt(cx + dx, y + 2, z + oz).setType(Material.LANTERN, false);
                }
            }
            // a red carpet of stone out of the gate onto the road
            for (int k = W + 4; k <= W + 6; k++)
                for (int dx = -3; dx <= 3; dx++)
                    w.getBlockAt(cx + dx, y, cz + s * k).setType(dx == 0 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS, false);
        }

        // 5. stairs up to the wall walk, inside the east and west walls
        for (int sx : new int[]{-1, 1})
            for (int i = 0; i < 12; i++) {
                int z = cz - 6 - i;
                for (int x : new int[]{cx + sx * (W - 3), cx + sx * (W - 4)}) {
                    citadelStep(w, x, y, z, i);
                }
            }

        // 6. the pavilion over the cap point: four pillars, a roof, hanging lanterns and a crown on top
        for (int[] o : new int[][]{{-6, -6}, {6, -6}, {-6, 6}, {6, 6}}) {
            for (int yy = 1; yy <= 8; yy++)
                w.getBlockAt(cx + o[0], y + yy, cz + o[1]).setType(yy == 1 || yy == 8 ? Material.CHISELED_POLISHED_BLACKSTONE : Material.POLISHED_BLACKSTONE_BRICKS, false);
            w.getBlockAt(cx + o[0], y + 11, cz + o[1]).setType(Material.POLISHED_BLACKSTONE_BRICK_WALL, false);
            w.getBlockAt(cx + o[0], y + 12, cz + o[1]).setType(Material.LANTERN, false);
        }
        for (int dx = -7; dx <= 7; dx++)
            for (int dz = -7; dz <= 7; dz++) {
                int r = Math.max(Math.abs(dx), Math.abs(dz));
                w.getBlockAt(cx + dx, y + 9, cz + dz).setType(r == 7 ? Material.RED_NETHER_BRICKS : dx == 0 && dz == 0 ? Material.SHROOMLIGHT
                        : (dx % 3 == 0 && dz % 3 == 0) ? Material.SHROOMLIGHT : Material.DEEPSLATE_TILES, false);
                if (r == 7) w.getBlockAt(cx + dx, y + 10, cz + dz).setType(Math.floorMod(dx + dz, 2) == 0 ? Material.POLISHED_BLACKSTONE_BRICK_WALL : Material.AIR, false);
                if (r <= 2) w.getBlockAt(cx + dx, y + 10, cz + dz).setType(r == 2 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.RED_NETHER_BRICKS, false);
            }
        for (int yy = 11; yy <= 13; yy++) w.getBlockAt(cx, y + yy, cz).setType(yy == 13 ? Material.REDSTONE_BLOCK : Material.POLISHED_BLACKSTONE_BRICKS, false);
        w.getBlockAt(cx, y + 14, cz).setType(Material.RED_STAINED_GLASS, false);
        for (int[] o : new int[][]{{-4, 0}, {4, 0}, {0, -4}, {0, 4}}) {
            w.getBlockAt(cx + o[0], y + 8, cz + o[1]).setType(Material.IRON_CHAIN, false);
            w.getBlockAt(cx + o[0], y + 7, cz + o[1]).setBlockData(Bukkit.createBlockData("minecraft:lantern[hanging=true]"), false);
        }
        // lamp posts around the courtyard (off the road strip)
        for (int[] o : new int[][]{{12, 12}, {-12, 12}, {12, -12}, {-12, -12}, {22, 22}, {-22, 22}, {22, -22}, {-22, -22}, {24, 0}, {-24, 0}}) {
            for (int yy = 1; yy <= 3; yy++) w.getBlockAt(cx + o[0], y + yy, cz + o[1]).setType(Material.POLISHED_BLACKSTONE_BRICK_WALL, false);
            w.getBlockAt(cx + o[0], y + 4, cz + o[1]).setType(Material.LANTERN, false);
        }

        // 7. the secret way in: a trapdoor behind a bush outside the east wall, a ladder down, a tunnel under the wall,
        //    the hidden chamber under the courtyard, and a ladder up to a trapdoor in the courtyard floor
        int zc = cz - 12, sx = cx + W + 9, x1 = cx + 12, x2 = cx + 22, fy = y - 12;
        // chamber shell + inside
        for (int x = x1 - 1; x <= x2 + 1; x++)
            for (int z = zc - 5; z <= zc + 5; z++)
                for (int yy = fy; yy <= y - 6; yy++) {
                    boolean shell = x < x1 || x > x2 || Math.abs(z - zc) == 5 || yy == fy || yy == y - 6;
                    w.getBlockAt(x, yy, z).setType(shell ? (yy == fy ? Material.POLISHED_DEEPSLATE : yy == y - 6 ? Material.DEEPSLATE_TILES : Material.DEEPSLATE_BRICKS) : Material.AIR, false);
                }
        // solid rock between the chamber roof and the courtyard floor
        for (int x = x1 - 1; x <= x2 + 1; x++)
            for (int z = zc - 5; z <= zc + 5; z++)
                for (int yy = y - 5; yy <= y - 1; yy++) w.getBlockAt(x, yy, z).setType(Material.DEEPSLATE, false);
        // tunnel east from the chamber to the outside shaft
        for (int x = x2 + 1; x <= sx; x++)
            for (int z = zc - 1; z <= zc + 1; z++)
                for (int yy = fy; yy <= fy + 3; yy++) {
                    boolean shell = z != zc || yy == fy || yy == fy + 3;
                    w.getBlockAt(x, yy, z).setType(shell ? (yy == fy ? Material.POLISHED_DEEPSLATE : Material.DEEPSLATE_BRICKS) : Material.AIR, false);
                }
        for (int x = x2 + 4; x < sx; x += 6) w.getBlockAt(x, fy + 1, zc + 1).setBlockData(Bukkit.createBlockData("minecraft:soul_lantern"), false); // in little alcoves, out of the way
        // outside shaft: ladder on its east side, rock round it
        for (int yy = fy + 1; yy <= y - 1; yy++) {
            for (int[] o : new int[][]{{1, 0}, {0, 1}, {0, -1}, {-1, 0}}) {
                Block b = w.getBlockAt(sx + o[0], yy, zc + o[1]);
                if (yy > fy + 2 || o[0] >= 0) if (!b.getType().isSolid()) b.setType(Material.STONE, false);
            }
            if (yy >= fy + 1) w.getBlockAt(sx, yy, zc).setBlockData(Bukkit.createBlockData("minecraft:ladder[facing=west]"), false);
        }
        w.getBlockAt(sx + 1, fy + 1, zc).setType(Material.DEEPSLATE_BRICKS, false);
        w.getBlockAt(sx + 1, fy + 2, zc).setType(Material.DEEPSLATE_BRICKS, false);
        w.getBlockAt(sx, y, zc).setBlockData(Bukkit.createBlockData("minecraft:spruce_trapdoor[half=top,open=false,facing=west]"), false);
        for (int[] o : new int[][]{{1, 0}, {1, -1}, {0, -1}, {1, 1}, {2, 0}})
            w.getBlockAt(sx + o[0], y + 1, zc + o[1]).setBlockData(Bukkit.createBlockData("minecraft:oak_leaves[persistent=true]"), false);
        w.getBlockAt(sx - 1, y + 1, zc + 1).setType(Material.SHORT_GRASS, false);
        w.getBlockAt(sx - 1, y + 1, zc - 1).setType(Material.MOSSY_COBBLESTONE_SLAB, false);
        // courtyard trapdoor and ladder down into the chamber
        int ix = cx + 13, iz = zc - 4;
        for (int yy = fy + 1; yy <= y - 1; yy++) {
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, -1}})
                if (yy >= y - 6) w.getBlockAt(ix + o[0], yy, iz + o[1]).setType(Material.DEEPSLATE, false);
            if (yy >= y - 6) w.getBlockAt(ix, yy, iz + 1).setType(Material.DEEPSLATE, false);
            w.getBlockAt(ix, yy, iz).setBlockData(Bukkit.createBlockData("minecraft:ladder[facing=south]"), false);
        }
        w.getBlockAt(ix, y, iz).setBlockData(Bukkit.createBlockData("minecraft:dark_oak_trapdoor[half=top,open=false,facing=south]"), false);
        // inside the chamber: dark, quiet, somewhere to wait out a fight
        for (int x = x1 + 1; x <= x2 - 1; x++) w.getBlockAt(x, fy + 1, zc).setType(Material.RED_CARPET, false);
        for (int x : new int[]{x1 + 2, x2 - 2}) {
            w.getBlockAt(x, fy + 1, zc - 4).setBlockData(Bukkit.createBlockData("minecraft:polished_blackstone_brick_stairs[facing=north]"), false);
            w.getBlockAt(x, fy + 1, zc + 4).setBlockData(Bukkit.createBlockData("minecraft:polished_blackstone_brick_stairs[facing=south]"), false);
            w.getBlockAt(x, fy + 5, zc).setType(Material.IRON_CHAIN, false);
            w.getBlockAt(x, fy + 4, zc).setBlockData(Bukkit.createBlockData("minecraft:soul_lantern[hanging=true]"), false);
        }
        w.getBlockAt(x2, fy + 1, zc - 4).setType(Material.COBWEB, false);
        w.getBlockAt(x1, fy + 4, zc + 4).setType(Material.COBWEB, false);
        w.getBlockAt(x1, fy + 1, zc + 3).setBlockData(Bukkit.createBlockData("minecraft:red_candle[candles=3,lit=true]"), false);
        w.getBlockAt(x2, fy + 1, zc + 3).setBlockData(Bukkit.createBlockData("minecraft:red_candle[candles=2,lit=true]"), false);

        citadel = new Koth.Zone("Citadel", w.getName(), cx - 3, y - 1, cz - 3, cx + 3, y + 6, cz + 3);
        hcf.getConfig().set("citadel.mountain", false);
        hcf.getConfig().set("citadel.flat", true);
        hcf.getConfig().set("citadel.secret", List.of(sx, y, zc));
        hcf.getConfig().set("citadel.inner", List.of(ix, y, iz));
        hcf.getConfig().set("citadel.chamber", List.of((x1 + x2) / 2, fy, zc));
        hcf.saveConfig();
        hcf.save();
        if (by != null) EvadeHCF.msg(by, "Built the &4Citadel &7fortress at " + cx + ", " + y + ", " + cz
                + ". Gates north and south, secret trapdoor outside the east wall at " + sx + ", " + y + ", " + zc + ".");
        hcf.getLogger().info("CITADEL fortress built at " + cx + " " + y + " " + cz + ", secret trapdoor " + sx + " " + y + " " + zc
                + ", chamber " + x1 + ".." + x2 + " " + fy + " " + (zc - 4) + ".." + (zc + 4) + ", courtyard trapdoor " + ix + " " + y + " " + iz);
    }    // ================================================================ community votes

    void pollCommand(CommandSender s, String[] a) {
        if (a.length == 0 || !EvadeHCF.staff(s)) {
            showPoll(s);
            return;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("end")) {
            endPoll(s);
            return;
        }
        if (sub.equals("show")) {
            showPoll(s);
            return;
        }
        // /poll [hours] question | option | option ...
        int hours = 24, start = 0;
        if (a[0].matches("\\d+h?")) {
            hours = Integer.parseInt(a[0].replace("h", ""));
            start = 1;
        }
        String[] parts = String.join(" ", Arrays.copyOfRange(a, start, a.length)).split("\\|");
        if (parts.length < 3) {
            EvadeHCF.bad(s, "Usage: /poll [hours] Question | Option 1 | Option 2 [| more]");
            return;
        }
        if (pollQ != null) endPoll(s);
        pollQ = parts[0].trim();
        pollOpts.clear();
        for (int i = 1; i < parts.length && i <= 6; i++) pollOpts.add(parts[i].trim());
        votes.clear();
        pollEnds = System.currentTimeMillis() + hours * 3_600_000L;
        hcf.save();
        Bukkit.broadcast(EvadeHCF.c("&4&m          &r &c&lCOMMUNITY VOTE &4&m          "));
        for (Player p : Bukkit.getOnlinePlayers()) {
            showPoll(p);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.2f);
        }
    }

    private void showPoll(CommandSender s) {
        if (pollQ == null) {
            EvadeHCF.msg(s, "There's no vote running. Staff start one with &f/poll Question | A | B&7.");
            return;
        }
        int[] n = tally();
        s.sendMessage(EvadeHCF.c(" &f" + pollQ + " &8(ends in " + EvadeHCF.time(Math.max(0, (pollEnds - System.currentTimeMillis()) / 1000)) + ")"));
        Integer mine = s instanceof Player p ? votes.get(p.getUniqueId()) : null;
        for (int i = 0; i < pollOpts.size(); i++) {
            Component line = EvadeHCF.c(" &c" + (i + 1) + ". " + (mine != null && mine == i ? "&a" : "&f") + pollOpts.get(i) + " &8- &7" + n[i] + " vote" + (n[i] == 1 ? "" : "s")
                    + (mine != null && mine == i ? " &a(your vote)" : ""));
            s.sendMessage(line.clickEvent(ClickEvent.runCommand("/vote " + (i + 1))).hoverEvent(HoverEvent.showText(EvadeHCF.c("&eClick to vote for this"))));
        }
        s.sendMessage(EvadeHCF.c(" &7Click an option or type &f/vote <number>&7. You can change your vote."));
    }

    private int[] tally() {
        int[] n = new int[pollOpts.size()];
        for (int v : votes.values()) if (v >= 0 && v < n.length) n[v]++;
        return n;
    }

    boolean pollRunning() {
        return pollQ != null;
    }

    void vote(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) return;
        if (pollQ == null) {
            EvadeHCF.bad(p, "There's no vote running.");
            return;
        }
        int i;
        try {
            i = Integer.parseInt(a.length == 0 ? "x" : a[0]) - 1;
        } catch (NumberFormatException e) {
            showPoll(p);
            return;
        }
        if (i < 0 || i >= pollOpts.size()) {
            EvadeHCF.bad(p, "Pick 1 to " + pollOpts.size() + ".");
            return;
        }
        votes.put(p.getUniqueId(), i);
        hcf.save();
        EvadeHCF.msg(p, "Voted for &f" + pollOpts.get(i) + "&a.");
    }

    private void endPoll(CommandSender by) {
        if (pollQ == null) {
            EvadeHCF.bad(by, "There's no vote running.");
            return;
        }
        int[] n = tally();
        int best = 0;
        for (int i = 1; i < n.length; i++) if (n[i] > n[best]) best = i;
        Bukkit.broadcast(EvadeHCF.c("&c&lVote closed &7" + pollQ));
        for (int i = 0; i < pollOpts.size(); i++) Bukkit.broadcast(EvadeHCF.c(" &f" + pollOpts.get(i) + " &8- &7" + n[i]));
        Bukkit.broadcast(EvadeHCF.c(" &7Winner: &a" + pollOpts.get(best) + "&7 (" + votes.size() + " players voted)"));
        log(new File(hcf.getDataFolder(), "votes.log"), pollQ + " -> " + pollOpts.get(best) + " " + Arrays.toString(n));
        pollQ = null;
        pollOpts.clear();
        votes.clear();
        pollEnds = 0;
        hcf.save();
    }

    // ================================================================ reports and appeals

    void log(File f, String line) {
        try (FileWriter w = new FileWriter(f, true)) {
            w.write(ZonedDateTime.now(hcf.extras.zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + " ET  " + line + "\n");
        } catch (IOException e) {
            hcf.getLogger().warning("Couldn't write " + f.getName() + ": " + e);
        }
    }

    private void tellStaff(String text) {
        for (Player p : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(p)) {
            p.sendMessage(EvadeHCF.c(text));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.4f);
        }
        hcf.getLogger().info(org.bukkit.ChatColor.stripColor(org.bukkit.ChatColor.translateAlternateColorCodes('&', text)));
    }

    void report(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) return;
        if (a.length < 2) {
            EvadeHCF.bad(p, "Usage: /report <player> <what happened>");
            return;
        }
        long left = reportCd.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis();
        if (left > 0) {
            EvadeHCF.bad(p, "You can report again in " + (left / 1000 + 1) + "s.");
            return;
        }
        reportCd.put(p.getUniqueId(), System.currentTimeMillis() + 60_000L);
        String why = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
        Player t = Bukkit.getPlayerExact(a[0]);
        String where = t == null ? "" : " @ " + t.getLocation().getBlockX() + "," + t.getLocation().getBlockY() + "," + t.getLocation().getBlockZ();
        log(reportFile, p.getName() + " reported " + a[0] + where + ": " + why);
        tellStaff("&c&lReport &f" + p.getName() + " &7reported &c" + a[0] + "&7" + where + ": &f" + why);
        if (hcf.staffPlus != null) hcf.staffPlus.reported(p.getName(), a[0], why, where);
        EvadeHCF.msg(p, "Thanks, staff have your report.");
    }

    void appeal(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) return;
        if (a.length < 3) {
            EvadeHCF.bad(p, "Usage: /appeal <what happened and why it should be undone>");
            return;
        }
        long left = appealCd.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis();
        if (left > 0) {
            EvadeHCF.bad(p, "You already sent an appeal. You can send another in " + EvadeHCF.time(left / 1000 + 1) + ".");
            return;
        }
        appealCd.put(p.getUniqueId(), System.currentTimeMillis() + 10 * 60_000L);
        String text = String.join(" ", a);
        log(appealFile, p.getName() + " (" + p.getUniqueId() + "): " + text);
        tellStaff("&e&lAppeal &f" + p.getName() + "&7: &f" + text);
        EvadeHCF.msg(p, "Appeal sent. Every appeal is read by a staff member who wasn't involved, and you'll get an answer in game or on Discord.");
    }

    void list(CommandSender s, String[] a, boolean appeals) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff only.");
            return;
        }
        File f = appeals ? appealFile : reportFile;
        if (!f.exists()) {
            EvadeHCF.msg(s, "None yet.");
            return;
        }
        try {
            List<String> l = Files.readAllLines(f.toPath());
            EvadeHCF.msg(s, "Last " + Math.min(10, l.size()) + " " + (appeals ? "appeals" : "reports") + " (full list in plugins/EvadeHCF/" + f.getName() + "):");
            for (String line : l.subList(Math.max(0, l.size() - 10), l.size())) s.sendMessage(EvadeHCF.c(" &7" + line));
        } catch (IOException e) {
            EvadeHCF.bad(s, "Couldn't read it: " + e.getMessage());
        }
    }

    // ================================================================ team size and the no-store answer

    void setTeamSize(CommandSender s, String[] a) {
        if (a.length < 2) {
            EvadeHCF.msg(s, "Teams are &f" + hcf.roster + "&7-man. Staff: &f/hcf teamsize <2-30>&7.");
            return;
        }
        int n = Integer.parseInt(a[1]);
        if (n < 1 || n > 30) {
            EvadeHCF.bad(s, "Pick 1 to 30.");
            return;
        }
        teamSize = n;
        applyTeamSize();
        hcf.save();
        EvadeHCF.hcfCast(EvadeHCF.c("&c&lTeam size &7this map is now &f" + n + "-man&7. Teams already bigger keep their members but can't invite."));
    }

    void store(CommandSender s) {
        s.sendMessage(EvadeHCF.c("&4&m          &r &c&lNO STORE &4&m          "));
        s.sendMessage(EvadeHCF.c(" &7Evade Network has &fno store, and never will&7."));
        s.sendMessage(EvadeHCF.c(" &7No ranks, keys, kits, lives, unbans or queue skips for sale."));
        s.sendMessage(EvadeHCF.c(" &7Everything here is earned by playing: shards (&f/shards&7), crate keys (&f/keys&7)"));
        s.sendMessage(EvadeHCF.c(" &7and lives from events (&f/schedule&7)."));
    }

    // ================================================================ end of the world, patch notes, bug reports

    void eotw(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.msg(s, hcf.eotw ? "&4&lEnd of the World &7is on. Every team is raidable and spawn has PvP." : "The map isn't ending yet.");
            return;
        }
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("start") && a.length > 1 && a[1].equalsIgnoreCase("confirm")) {
            hcf.eotw = true;
            for (Team t : hcf.teams.values()) t.dtr = 0;
            hcf.save();
            EvadeHCF.hcfCast(EvadeHCF.c("&4&m          &r &4&lEND OF THE WORLD &4&m          "));
            EvadeHCF.hcfCast(EvadeHCF.c(" &cEvery team is now raidable and DTR won't come back."));
            EvadeHCF.hcfCast(EvadeHCF.c(" &cSpawn is no longer safe. Deaths ban you until the map ends."));
            EvadeHCF.hcfCast(EvadeHCF.c(" &7Last team standing takes it all. Good luck."));
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 0.6f);
        } else if (sub.equals("start")) {
            EvadeHCF.bad(s, "This makes every team raidable, turns on PvP at spawn and bans the dead until the map ends. Type /eotw start confirm.");
        } else if (sub.equals("stop")) {
            hcf.eotw = false;
            hcf.save();
            EvadeHCF.hcfCast(EvadeHCF.c("&4&lEnd of the World &7was turned off by staff."));
        } else EvadeHCF.msg(s, "/eotw start confirm | stop  &8(now " + (hcf.eotw ? "on" : "off") + ")");
    }

    void patchNotes(CommandSender s) {
        s.sendMessage(EvadeHCF.c("&4&m          &r &c&lPATCH NOTES &4&m          "));
        List<String> notes = hcf.getConfig().getStringList("patch-notes");
        if (notes.isEmpty()) notes = List.of(
                "Classes: /class menu, kits match each class, Archer and Rogue sugar/feather boosts",
                "New events: Stairway to Heaven, Destroy the Core, Citadel",
                "Daily missions (/missions), player stats (/stats), killstreaks",
                "Spawn: Black Market, Blacksmith, Key Master, crates, class hall, live leaderboards and statues",
                "Community votes (/vote), reports and appeals, no store ever");
        for (String n : notes) s.sendMessage(EvadeHCF.c(" &c• &7" + n));
    }

    void bugReport(CommandSender s, String[] a) {
        // staff pay out a confirmed report: /bugreport confirm <player> [shards]
        if (a.length >= 2 && a[0].equalsIgnoreCase("confirm") && EvadeHCF.staff(s)) {
            Player who = Bukkit.getPlayerExact(a[1]);
            int n = hcf.getConfig().getInt("shards.per-bug", 25);
            if (a.length >= 3) try {
                n = Math.max(1, Math.min(500, Integer.parseInt(a[2])));
            } catch (NumberFormatException ignored) {
            }
            if (who == null) {
                EvadeHCF.bad(s, a[1] + " has to be online to be paid.");
                return;
            }
            if (who == s) {
                EvadeHCF.bad(s, "You can't pay your own report: another staff member has to.");
                return;
            }
            hcf.shop.add(who, n, "Confirmed bug report");
            log(new File(hcf.getDataFolder(), "bugs.log"), "CONFIRMED " + who.getName() + " +" + n + " shards by " + s.getName());
            EvadeHCF.msg(who, "Your bug report was confirmed. Thanks! &f+" + n + " shards&7.");
            EvadeHCF.msg(s, "Paid &f" + who.getName() + " " + n + " shards&7.");
            return;
        }
        if (!(s instanceof Player p)) return;
        if (a.length < 3) {
            EvadeHCF.bad(p, "Usage: /bugreport <what's broken and how to make it happen>");
            return;
        }
        long left = reportCd.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis();
        if (left > 0) {
            EvadeHCF.bad(p, "You can send another in " + (left / 1000 + 1) + "s.");
            return;
        }
        reportCd.put(p.getUniqueId(), System.currentTimeMillis() + 60_000L);
        String text = String.join(" ", a);
        int id = hcf.bugs.file(p, text);
        log(new File(hcf.getDataFolder(), "bugs.log"), "#" + id + " " + p.getName() + " @ " + p.getLocation().getBlockX() + "," + p.getLocation().getBlockY() + "," + p.getLocation().getBlockZ() + ": " + text);
        tellStaff("&a&lBug #" + id + " &f" + p.getName() + "&7: &f" + text + " &8(/bugs accept " + id + " [shards] • /bugs reject " + id + ")");
        EvadeHCF.msg(p, "Thanks! That's report &f#" + id + "&7. Real bugs are paid in shards once staff confirm them; check with &f/bugs&7.");
    }
}