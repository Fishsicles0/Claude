package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.*;

/**
 * /launchcheck: the guide's launch checklist (section 7 + 9) as one staff command. Green = ready, yellow = look at it,
 * red = fix before SOTW. It only reads things; it changes nothing.
 */
final class LaunchCheck {
    private final StaffPlus sp;
    private int ok, warn, bad;

    LaunchCheck(StaffPlus sp) {
        this.sp = sp;
    }

    private void line(CommandSender s, int level, String text) {
        String mark = switch (level) {
            case 0 -> {
                ok++;
                yield "&a✔";
            }
            case 1 -> {
                warn++;
                yield "&e⚠";
            }
            default -> {
                bad++;
                yield "&c✖";
            }
        };
        s.sendMessage(EvadeHCF.c(" " + mark + " &7" + text));
    }

    private static Plugin pl(String n) {
        Plugin p = Bukkit.getPluginManager().getPlugin(n);
        return p != null && p.isEnabled() ? p : null;
    }

    void run(CommandSender s) {
        ok = warn = bad = 0;
        s.sendMessage(EvadeHCF.c("&8&m        &r &c&lLAUNCH CHECK &8&m        "));

        // ---- anti-cheat and moderation
        line(s, pl("Matrix") != null ? 0 : 2, "Matrix anti-cheat " + (pl("Matrix") != null ? "running" : "NOT running"));
        line(s, StaffPlus.anticheat() ? 0 : 1, "EvadeAC (our own second anti-cheat) " + (StaffPlus.anticheat() ? "running" : "not installed"));
        line(s, pl("LibertyBans") != null ? 0 : 2, "LibertyBans (bans, mutes) " + (pl("LibertyBans") != null ? "running" : "NOT running"));
        line(s, pl("CoreProtect") != null ? 0 : 1, "CoreProtect block logging " + (pl("CoreProtect") != null ? "running" : "not installed"));
        line(s, sp.chat != null ? 0 : 1, "Chat guard " + (sp.chat != null ? "on" : "off (staff-plus.chat-guard)"));
        int staff = 0;
        for (var p : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(p)) staff++;
        line(s, 0, "Staff online now: " + staff);

        // ---- combat feel
        Plugin ocm = pl("OldCombatMechanics");
        line(s, ocm != null ? 0 : 2, "OldCombatMechanics (1.8 combat) " + (ocm != null ? ocm.getPluginMeta().getVersion() : "NOT running"));
        if (ocm != null) {
            YamlConfiguration oc = YamlConfiguration.loadConfiguration(new File(ocm.getDataFolder(), "config.yml"));
            List<String> old = oc.getStringList("modesets.old");
            line(s, old.contains("old-potion-throwing") ? 0 : 1, "1.8 potion throwing (X44) " + (old.contains("old-potion-throwing") ? "on" : "not in the 'old' modeset"));
            line(s, old.contains("sword-blocking") || oc.getStringList("always_enabled_modules").contains("sword-blocking") ? 0 : 1, "Sword block-hitting (X60) "
                    + (old.contains("sword-blocking") ? "on" : "not on"));
        }

        // ---- backups
        Plugin db = pl("DriveBackupV2");
        if (db == null) line(s, 2, "DriveBackupV2 NOT running: no off-site backups");
        else {
            File backups = new File(Bukkit.getWorldContainer(), "backups");
            long newest = newest(backups);
            long ago = newest == 0 ? -1 : (System.currentTimeMillis() - newest) / 3600_000L;
            YamlConfiguration dc = YamlConfiguration.loadConfiguration(new File(db.getDataFolder(), "config.yml"));
            boolean drive = dc.getBoolean("googledrive.enabled", false);
            line(s, drive ? 0 : 1, "DriveBackupV2 running, Google Drive " + (drive ? "on" : "not switched on"));
            line(s, newest == 0 ? 1 : ago <= 26 ? 0 : 2, newest == 0 ? "No local backup zip found in /backups yet (run /drivebackup backup once)" : "Newest local backup " + ago + " h old");
            line(s, 1, "Restore one backup to a test folder before launch (X58); a backup nobody restored is a guess");
        }

        // ---- worlds, borders, performance
        for (String wn : List.of("world", "world_nether", "world_the_end", "kitpvp", Hub.WORLD)) {
            World w = Bukkit.getWorld(wn);
            if (w == null) continue;
            double size = w.getWorldBorder().getSize();
            line(s, size < 100_000 ? 0 : 1, wn + ": border " + (size < 100_000 ? (int) size + " wide" : "not set") + ", " + w.getEntities().size() + " entities, "
                    + w.getLoadedChunks().length + " chunks loaded");
        }
        line(s, pl("Chunky") != null ? 0 : 1, "Chunky " + (pl("Chunky") != null ? "installed: run /chunky progress to confirm HCF (+-1000), Nether (+-500), End (+-400) are 100% (X59)" : "not installed"));
        double tps = Bukkit.getTPS()[0], mspt = Bukkit.getAverageTickTime();
        line(s, mspt < 40 ? 0 : mspt < 50 ? 1 : 2, String.format(Locale.ROOT, "TPS %.1f, MSPT %.1f right now", Math.min(20, tps), mspt));
        line(s, Bukkit.getViewDistance() <= 10 ? 0 : 1, "View distance " + Bukkit.getViewDistance() + ", simulation " + Bukkit.getSimulationDistance());
        line(s, 0, "Saving: " + SafeStore.stats());
        line(s, pl("spark") != null || hasPaperSpark() ? 0 : 1, "spark profiler available (/spark profiler during the stress test, X57)");

        // ---- tab and scoreboard
        Plugin tab = pl("TAB");
        if (tab != null) {
            YamlConfiguration tc = YamlConfiguration.loadConfiguration(new File(tab.getDataFolder(), "config.yml"));
            boolean tabBoard = tc.getBoolean("scoreboard.enabled", false);
            line(s, tabBoard && sp.sidebar != null ? 2 : 0, "TAB scoreboard " + (tabBoard ? "ON" : "off") + (tabBoard && sp.sidebar != null ? ": turn it off, it fights our sidebar" : ""));
        }
        line(s, sp.sidebar != null ? 0 : 1, "Sidebar scoreboard " + (sp.sidebar != null ? "on" : "off"));

        // ---- Discord and community
        Plugin dsrv = pl("DiscordSRV");
        if (dsrv == null) line(s, 1, "DiscordSRV not running");
        else {
            boolean ready;
            try {
                ready = github.scarsz.discordsrv.DiscordSRV.isReady;
            } catch (Throwable t) {
                ready = false;
            }
            line(s, ready ? 0 : 2, "Discord bot " + (ready ? "connected" : "NOT connected (check the bot token; John pastes it himself)"));
            YamlConfiguration dc = YamlConfiguration.loadConfiguration(new File(dsrv.getDataFolder(), "config.yml"));
            String ch = sp.cfg("reports").getString("discord-channel", "staff");
            Object channels = dc.get("Channels");
            boolean has = channels instanceof org.bukkit.configuration.ConfigurationSection cs && cs.contains(ch) || channels != null && channels.toString().contains(ch + "=");
            line(s, has ? 0 : 1, "Discord '" + ch + "' channel for reports and anti-cheat posts " + (has ? "set" : "not in DiscordSRV's Channels list"));
        }
        line(s, pl("Votifier") != null || pl("NuVotifier") != null ? 0 : 1, "Voting (NuVotifier) " + (pl("Votifier") != null || pl("NuVotifier") != null ? "installed" : "not installed yet (X51)"));

        // ---- the map
        line(s, sp.hcf.sotwEnd > 0 || sp.hcf.sotw() ? 0 : 1, sp.hcf.sotw() ? "SOTW is running" : "SOTW not scheduled yet (pre-launch: that's expected)");
        line(s, Bukkit.hasWhitelist() ? 1 : 0, "Whitelist " + (Bukkit.hasWhitelist() ? "ON (turn off for launch)" : "off"));
        line(s, Bukkit.getOnlineMode() || Bukkit.getPluginManager().getPlugin("floodgate") != null ? 0 : 2, "Online mode " + (Bukkit.getOnlineMode() ? "on" : "OFF"));
        s.sendMessage(EvadeHCF.c("&8&m                              "));
        s.sendMessage(EvadeHCF.c(" &a" + ok + " ready &8| &e" + warn + " to look at &8| &c" + bad + " to fix"));
    }

    private static boolean hasPaperSpark() {
        try {
            Class.forName("me.lucko.spark.api.Spark");
            return true;
        } catch (Throwable t) {
            return Bukkit.getCommandMap().getCommand("spark") != null;
        }
    }

    private static long newest(File dir) {
        if (!dir.isDirectory()) return 0;
        long best = 0;
        Deque<File> q = new ArrayDeque<>(List.of(dir));
        int seen = 0;
        while (!q.isEmpty() && seen < 5000) {
            File f = q.poll();
            File[] kids = f.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                seen++;
                if (k.isDirectory()) q.add(k);
                else if (k.getName().endsWith(".zip")) best = Math.max(best, k.lastModified());
            }
        }
        return best;
    }
}
