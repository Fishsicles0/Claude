package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.util.*;

/**
 * C14: every /bugreport gets a number. Staff list the open ones with /bugs and pay with /bugs accept <id> [shards]
 * (online or not; offline players are told on their next join) or close them with /bugs reject <id> [reason].
 * Players see their own reports and what happened to them with /bugs.
 */
final class BugBounty implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;

    BugBounty(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "bugs.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("bugs.yml: " + e);
        }
    }

    /** Files a report and returns its number. */
    int file(Player p, String text) {
        int id = y.getInt("next", 1);
        y.set("next", id + 1);
        String b = "reports." + id + ".";
        y.set(b + "by", p.getUniqueId().toString());
        y.set(b + "name", p.getName());
        y.set(b + "at", System.currentTimeMillis());
        y.set(b + "where", p.getWorld().getName() + " " + p.getLocation().getBlockX() + "," + p.getLocation().getBlockY() + "," + p.getLocation().getBlockZ());
        y.set(b + "text", text);
        y.set(b + "state", "open");
        save();
        return id;
    }

    void command(CommandSender s, String[] a) {
        boolean staff = EvadeHCF.staff(s);
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (staff && (sub.equals("accept") || sub.equals("reject"))) {
            if (a.length < 2) {
                EvadeHCF.bad(s, "Use &f/bugs accept <id> [shards]&c or &f/bugs reject <id> [reason]");
                return;
            }
            String b = "reports." + a[1] + ".";
            if (!y.contains(b + "text")) {
                EvadeHCF.bad(s, "No report #" + a[1] + ".");
                return;
            }
            if (!"open".equals(y.getString(b + "state"))) {
                EvadeHCF.bad(s, "Report #" + a[1] + " is already " + y.getString(b + "state") + ".");
                return;
            }
            UUID u = UUID.fromString(y.getString(b + "by"));
            String name = y.getString(b + "name", "?");
            if (s instanceof Player me && me.getUniqueId().equals(u)) {
                EvadeHCF.bad(s, "That's your own report: another staff member has to judge it.");
                return;
            }
            if (sub.equals("accept")) {
                int n = hcf.getConfig().getInt("shards.per-bug", 25);
                if (a.length >= 3) try {
                    n = Math.max(1, Math.min(500, Integer.parseInt(a[2])));
                } catch (NumberFormatException e) {
                    EvadeHCF.bad(s, "Shards must be a number from 1 to 500.");
                    return;
                }
                y.set(b + "state", "accepted");
                y.set(b + "shards", n);
                y.set(b + "by-staff", s.getName());
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    hcf.shop.add(p, n, "Bug #" + a[1] + " confirmed");
                    EvadeHCF.msg(p, "Your bug report &f#" + a[1] + "&7 was confirmed. Thanks! &b+" + n + " shards&7.");
                    y.set(b + "told", true);
                } else hcf.shop.add(u, n);
                save();
                hcf.community.log(new File(hcf.getDataFolder(), "bugs.log"), "ACCEPTED #" + a[1] + " " + name + " +" + n + " shards by " + s.getName());
                EvadeHCF.msg(s, "Report &f#" + a[1] + "&7 accepted: &f" + name + "&7 got &b" + n + " shards&7" + (p == null ? " (offline, told on next join)" : "") + ".");
            } else {
                String why = a.length >= 3 ? String.join(" ", Arrays.copyOfRange(a, 2, a.length)) : "not a bug, or already known";
                y.set(b + "state", "rejected");
                y.set(b + "reason", why);
                y.set(b + "by-staff", s.getName());
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    EvadeHCF.msg(p, "Your bug report &f#" + a[1] + "&7 was closed: &f" + why + "&7. Thanks for sending it.");
                    y.set(b + "told", true);
                }
                save();
                EvadeHCF.msg(s, "Report &f#" + a[1] + "&7 rejected.");
            }
            return;
        }
        ConfigurationSection r = y.getConfigurationSection("reports");
        List<String> ids = r == null ? new ArrayList<>() : new ArrayList<>(r.getKeys(false));
        ids.sort(Comparator.comparingInt(Integer::parseInt));
        Collections.reverse(ids);
        if (staff && !sub.equals("mine")) {
            int shown = 0;
            EvadeHCF.msg(s, "&c&lOPEN BUG REPORTS &8(/bugs accept <id> [shards] • /bugs reject <id> [reason])");
            for (String id : ids) {
                String b = "reports." + id + ".";
                if (!"open".equals(y.getString(b + "state"))) continue;
                if (shown++ >= 10) break;
                s.sendMessage(EvadeHCF.c(" &f#" + id + " &7" + y.getString(b + "name") + " &8@ " + y.getString(b + "where") + "&7: &f" + y.getString(b + "text")));
            }
            if (shown == 0) EvadeHCF.msg(s, "No open reports.");
            return;
        }
        if (!(s instanceof Player p)) return;
        int shown = 0;
        EvadeHCF.msg(p, "&c&lYOUR BUG REPORTS");
        for (String id : ids) {
            String b = "reports." + id + ".";
            if (!p.getUniqueId().toString().equals(y.getString(b + "by"))) continue;
            if (shown++ >= 8) break;
            String st = y.getString(b + "state", "open");
            String tag = switch (st) {
                case "accepted" -> "&a✔ +" + y.getInt(b + "shards") + " shards";
                case "rejected" -> "&c✘ " + y.getString(b + "reason", "");
                default -> "&e⌛ waiting for staff";
            };
            String text = y.getString(b + "text", "");
            p.sendMessage(EvadeHCF.c(" &f#" + id + " " + tag + " &8- &7" + (text.length() > 40 ? text.substring(0, 40) + "…" : text)));
        }
        if (shown == 0) EvadeHCF.msg(p, "You haven't sent any. Found something broken? &f/bugreport <what and how>");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        ConfigurationSection r = y.getConfigurationSection("reports");
        if (r == null) return;
        boolean changed = false;
        for (String id : r.getKeys(false)) {
            String b = "reports." + id + ".";
            String st = y.getString(b + "state");
            if ("open".equals(st) || y.getBoolean(b + "told") || !p.getUniqueId().toString().equals(y.getString(b + "by"))) continue;
            y.set(b + "told", true);
            changed = true;
            String msg = "accepted".equals(st)
                    ? "While you were away, your bug report &f#" + id + "&7 was confirmed: &b+" + y.getInt(b + "shards") + " shards&7. Thanks!"
                    : "While you were away, your bug report &f#" + id + "&7 was closed: &f" + y.getString(b + "reason") + "&7.";
            Bukkit.getScheduler().runTaskLater(hcf, () -> EvadeHCF.msg(p, msg), 60L);
        }
        if (changed) save();
    }
}
