package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Staff and server tools from John's master guide + the next-level plan (X6, X7, X31-X34, X47, X49, X50, launch check),
 * kept in their own files so EvadeHCF.java only needs three lines:
 * /staff (staff mode), /punish (punishment ladder menu), chat guard, the sidebar, /settings, tab placeholders for TAB,
 * reports to Discord and /launchcheck. Every part can be switched off in config.yml under staff-plus.
 */
final class StaffPlus implements CommandExecutor, TabCompleter {
    final EvadeHCF hcf;
    PlayerSettings settings;
    StaffMode staffMode;
    Punish punish;
    ChatGuardPlus chat;
    Sidebar sidebar;
    LaunchCheck launch;

    StaffPlus(EvadeHCF hcf) {
        this.hcf = hcf;
        reportsFile = new java.io.File(hcf.getDataFolder(), "report-claims.yml");
        reports = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(reportsFile);
        settings = new PlayerSettings(this);
        listen(settings);
        if (on("staff-mode")) listen(staffMode = new StaffMode(this));
        if (on("punish")) punish = new Punish(this);
        if (punish != null) listen(punish);
        if (on("chat-guard")) listen(chat = new ChatGuardPlus(this)); // extras on top of the server's ChatGuard
        if (on("sidebar")) listen(sidebar = new Sidebar(this));
        launch = new LaunchCheck(this);
        for (String c : List.of("staff", "punish", "chatguard", "launchcheck")) { // /settings is KpPlus's menu; ours opens from its "More settings" button
            var pc = hcf.getCommand(c);
            if (pc != null) {
                pc.setExecutor(this);
                pc.setTabCompleter(this);
            }
        }
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                new EvadePapi(this).register();
            } catch (Throwable t) {
                hcf.getLogger().warning("Tab placeholders (%evade_...%, %rel_evade_...%) not registered: " + t);
            }
        }
        hcf.getLogger().info("Staff tools: staff mode " + (staffMode != null) + ", punish menu " + (punish != null) + ", chat guard " + (chat != null)
                + ", sidebar " + (sidebar != null) + ", /settings, /launchcheck.");
    }

    private void listen(org.bukkit.event.Listener l) {
        hcf.getServer().getPluginManager().registerEvents(l, hcf);
    }

    /** staff-plus.<part>.enabled, default on. */
    boolean on(String part) {
        return hcf.getConfig().getBoolean("staff-plus." + part + ".enabled", true);
    }

    ConfigurationSection cfg(String part) {
        ConfigurationSection s = hcf.getConfig().getConfigurationSection("staff-plus." + part);
        return s != null ? s : hcf.getConfig().createSection("staff-plus." + part);
    }

    void shutdown() {
        if (staffMode != null) staffMode.exitAll();
        if (punish != null) punish.save(true);
        settings.save(true);
        if (chat != null) chat.save();
        SafeStore.mark(reports, reportsFile);
    }

    // ---------------------------------------------------------------- X34 reports to Discord, claimable

    private java.io.File reportsFile;
    private org.bukkit.configuration.file.YamlConfiguration reports;

    /** Called by Community.report after a /report: numbers it, tells staff how to claim it and posts it to Discord. */
    void reported(String by, String who, String why, String where) {
        int id = reports.getInt("next", 1);
        reports.set("next", id + 1);
        String k = "open." + id;
        reports.set(k + ".by", by);
        reports.set(k + ".who", who);
        reports.set(k + ".why", why);
        reports.set(k + ".at", System.currentTimeMillis());
        SafeStore.mark(reports, reportsFile);
        for (Player p : Bukkit.getOnlinePlayers())
            if (EvadeHCF.staff(p)) p.sendMessage(EvadeHCF.c(" &8[&aClaim report #" + id + "&8]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/staff claim " + id))
                    .append(EvadeHCF.c(" &8[&eTP&8]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/tp " + who)))
                    .append(EvadeHCF.c(" &8[&bLookup&8]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/lookup " + who))));
        String ch = cfg("reports").getString("discord-channel", "staff");
        if (ch == null || ch.isBlank() || !Bukkit.getPluginManager().isPluginEnabled("DiscordSRV")) return;
        String text = ":rotating_light: **Report #" + id + "**: **" + by + "** reported **" + who + "**" + where + ": " + why
                + "\nClaim it in game: `/staff claim " + id + "`";
        if (!DiscordRealms.send(ch, text)) hcf.getLogger().info("Report not posted to Discord: no '" + ch + "' channel in DiscordSRV's Channels list.");
    }

    private void claim(Player p, String arg) {
        if (arg == null) {
            var open = reports.getConfigurationSection("open");
            if (open == null || open.getKeys(false).isEmpty()) {
                EvadeHCF.msg(p, "No open reports.");
                return;
            }
            EvadeHCF.msg(p, "Open reports (click to claim):");
            for (String id : open.getKeys(false)) {
                String k = "open." + id;
                String claimedBy = reports.getString(k + ".claimed");
                p.sendMessage(EvadeHCF.c(" &f#" + id + " &c" + reports.getString(k + ".who") + " &7by " + reports.getString(k + ".by") + ": &f" + reports.getString(k + ".why")
                        + (claimedBy != null ? " &a(" + claimedBy + ")" : "")).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/staff claim " + id)));
            }
            return;
        }
        String k = "open." + arg.replace("#", "");
        if (!reports.contains(k)) {
            EvadeHCF.bad(p, "No open report #" + arg + ". &f/staff reports &cto list them.");
            return;
        }
        String already = reports.getString(k + ".claimed");
        if (already != null && !already.equals(p.getName())) {
            EvadeHCF.bad(p, "Report #" + arg + " is already claimed by " + already + ".");
            return;
        }
        if (already != null) { // second claim by the same staff member closes it
            reports.set(k, null);
            reports.set("closed." + arg + ".by", p.getName());
            SafeStore.mark(reports, reportsFile);
            Extras.staffMsg("&a" + p.getName() + " &7closed report #" + arg + ".");
            return;
        }
        reports.set(k + ".claimed", p.getName());
        SafeStore.mark(reports, reportsFile);
        String who = reports.getString(k + ".who");
        Extras.staffMsg("&a" + p.getName() + " &7is handling report #" + arg + " &8(" + who + ")&7.");
        String ch = cfg("reports").getString("discord-channel", "staff");
        if (ch != null && !ch.isBlank() && Bukkit.getPluginManager().isPluginEnabled("DiscordSRV"))
            DiscordRealms.send(ch, ":white_check_mark: Report #" + arg + " (" + who + ") claimed by **" + p.getName() + "**.");
        EvadeHCF.msg(p, "Claimed. &f/staff claim " + arg + " &7again when you're done to close it.");
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        switch (cmd.getName()) {
            case "settings" -> {
                if (s instanceof Player p) settings.open(p);
            }
            case "staff" -> {
                if (!EvadeHCF.staff(s)) {
                    EvadeHCF.bad(s, "Staff only.");
                    return true;
                }
                if (!(s instanceof Player p)) return true;
                if (a.length > 0 && (a[0].equalsIgnoreCase("claim") || a[0].equalsIgnoreCase("reports"))) {
                    claim(p, a[0].equalsIgnoreCase("claim") && a.length > 1 ? a[1] : null);
                    return true;
                }
                if (staffMode == null) EvadeHCF.bad(s, "Staff mode is switched off in config.yml (staff-plus.staff-mode).");
                else staffMode.toggle(p);
            }
            case "punish" -> {
                if (!EvadeHCF.staff(s)) {
                    EvadeHCF.bad(s, "Staff only.");
                    return true;
                }
                if (punish == null) EvadeHCF.bad(s, "The punish menu is switched off in config.yml.");
                else punish.command(s, a);
            }
            case "chatguard" -> {
                if (!EvadeHCF.staff(s)) {
                    EvadeHCF.bad(s, "Staff only.");
                    return true;
                }
                if (chat == null) EvadeHCF.bad(s, "The chat guard is switched off in config.yml.");
                else chat.command(s, a);
            }
            case "launchcheck" -> {
                if (!EvadeHCF.staff(s)) {
                    EvadeHCF.bad(s, "Staff only.");
                    return true;
                }
                launch.run(s);
            }
            default -> {
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (!EvadeHCF.staff(s) || a.length == 0) return List.of();
        List<String> opts = new ArrayList<>();
        String c = cmd.getName();
        if (c.equals("chatguard") && a.length == 1) opts.addAll(List.of("add", "remove", "list", "strikes", "test"));
        else if (c.equals("punish") && a.length == 1) {
            opts.add("history");
            for (Player p : Bukkit.getOnlinePlayers()) opts.add(p.getName());
        } else for (Player p : Bukkit.getOnlinePlayers()) opts.add(p.getName());
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        opts.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last));
        return opts;
    }

    /** Our own anti-cheat: EvadeAC 1.0.0 (EvadeGuard + John's EvadeAC merged), or the older EvadeGuard jar. */
    static boolean anticheat() {
        var pm = org.bukkit.Bukkit.getPluginManager();
        return pm.isPluginEnabled("EvadeAC") && pm.getPlugin("EvadeAC").getDescription().getCommands().containsKey("guard")
                || pm.isPluginEnabled("EvadeGuard");
    }
}
