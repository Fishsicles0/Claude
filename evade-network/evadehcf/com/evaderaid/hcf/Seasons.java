package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * O101: scheduled SOTW / EOTW countdowns (24 h, 1 h, 10 min) in game and on Discord.
 * Times live in config (sotw-schedule / eotw-schedule). Nothing here wipes or resets the map:
 * auto-map-reset stays false and a reset is always a staff action.
 * SOTW starts itself at its time. EOTW only counts down unless eotw-schedule.auto-start is true.
 */
final class Seasons {
    private final EvadeHCF hcf;
    private final Set<String> fired = new HashSet<>();
    static final long[] MARKS = {86_400, 3_600, 600};

    Seasons(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 200L, 20L);
        ZonedDateTime s = at("sotw-schedule"), e = at("eotw-schedule");
        hcf.getLogger().info("Seasons: SOTW " + (s == null ? "not scheduled" : s.format(FMT) + " for " + hcf.getConfig().getInt("sotw-schedule.minutes", 60) + " min")
                + "; EOTW " + (e == null ? "not scheduled" : e.format(FMT) + (hcf.getConfig().getBoolean("eotw-schedule.auto-start", false) ? " (auto-start)" : " (countdown only, staff start it)"))
                + "; auto-map-reset " + hcf.getConfig().getBoolean("auto-map-reset", false) + ".");
    }

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("EEE MMM d, h:mm a z", Locale.US);

    private ZoneId zone(String path) {
        try {
            return ZoneId.of(hcf.getConfig().getString(path + ".timezone", "America/New_York"));
        } catch (Exception ex) {
            return ZoneId.of("America/New_York");
        }
    }

    /** The scheduled start ("2026-12-18 19:00"), or null when it isn't set. */
    ZonedDateTime at(String path) {
        String s = hcf.getConfig().getString(path + ".at", "");
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDateTime.parse(s.trim().replace(' ', 'T')).atZone(zone(path));
        } catch (Exception ex) {
            return null;
        }
    }

    /** Seconds until a scheduled SOTW/EOTW, or -1. */
    long secsUntil(String path) {
        ZonedDateTime z = at(path);
        if (z == null) return -1;
        long s = Duration.between(ZonedDateTime.now(z.getZone()), z).getSeconds();
        return s < 0 ? -1 : s;
    }

    private static String human(long secs) {
        return secs >= 86_400 ? "24 hours" : secs >= 3_600 ? "1 hour" : "10 minutes";
    }

    /** C7: minutes until the host's daily restart (restart-guard.utc-time, the Apex scheduled task), or a big number if not set. */
    long minsToRestart() {
        String t = hcf.getConfig().getString("restart-guard.utc-time", "17:13");
        if (t == null || t.isBlank()) return Long.MAX_VALUE;
        try {
            String[] hm = t.trim().split(":");
            ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
            ZonedDateTime at = now.withHour(Integer.parseInt(hm[0])).withMinute(Integer.parseInt(hm[1])).withSecond(0).withNano(0);
            if (!at.isAfter(now)) at = at.plusDays(1);
            return Duration.between(now, at).toMinutes();
        } catch (Exception e) {
            return Long.MAX_VALUE;
        }
    }

    private final Set<String> restartWarned = new HashSet<>();

    private void restartWarnings() {
        long m = minsToRestart();
        if (m > 30) return;
        String day = LocalDate.now(ZoneOffset.UTC) + "#";
        for (int w : new int[]{30, 15, 5}) {
            if (m <= w && m > w - 2 && restartWarned.add(day + w)) {
                Bukkit.broadcast(EvadeHCF.c("&c&lRESTART &8» &7The daily restart is in &f" + w + " minutes&7. No new events will start before it."));
                for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            }
        }
    }

    private void tick() {
        restartWarnings();
        for (String path : List.of("sotw-schedule", "eotw-schedule")) {
            ZonedDateTime z = at(path);
            if (z == null) continue;
            boolean sotw = path.startsWith("sotw");
            long left = Duration.between(ZonedDateTime.now(z.getZone()), z).getSeconds();
            String id = path + "@" + z;
            for (long m : MARKS) {
                // a 2-minute window so a lag spike or a restart right on the mark still announces it, once
                if (left <= m && left > m - 120 && fired.add(id + "#" + m)) announce(sotw, m, z);
            }
            if (left <= 0 && left > -120 && fired.add(id + "#go")) go(sotw);
        }
    }

    private void announce(boolean sotw, long mark, ZonedDateTime z) {
        String when = human(mark);
        if (sotw) {
            Bukkit.broadcast(EvadeHCF.c("&a&lSOTW &8» &7Start of the World in &f" + when + " &8(" + z.format(FMT) + ")&7. PvP stays off for &f"
                    + hcf.getConfig().getInt("sotw-schedule.minutes", 60) + " minutes&7 after it starts."));
            hcf.discord(":sunrise: SOTW starts in " + when + " (" + z.format(FMT) + ").");
        } else {
            Bukkit.broadcast(EvadeHCF.c("&4&lEOTW &8» &cEnd of the World in &f" + when + " &8(" + z.format(FMT) + ")&c. Every team goes raidable and spawn loses its safety."));
            hcf.discord(":skull: EOTW starts in " + when + " (" + z.format(FMT) + ").");
        }
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, sotw ? 1.4f : 0.6f);
    }

    private void go(boolean sotw) {
        if (sotw) {
            if (hcf.sotw()) return;
            int min = Math.max(1, hcf.getConfig().getInt("sotw-schedule.minutes", 60));
            hcf.getLogger().info("Seasons: starting the scheduled SOTW (" + min + " min).");
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sotw start " + min);
        } else if (hcf.getConfig().getBoolean("eotw-schedule.auto-start", false)) {
            hcf.getLogger().info("Seasons: starting the scheduled EOTW (auto-start is on).");
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "eotw start confirm");
        } else {
            Bukkit.broadcast(EvadeHCF.c("&4&lEOTW &8» &cThe End of the World is due now. Staff will start it."));
            hcf.getLogger().info("Seasons: EOTW is due; auto-start is off, so staff start it with /eotw start confirm.");
        }
    }
}
