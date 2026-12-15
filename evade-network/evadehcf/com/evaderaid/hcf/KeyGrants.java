package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

/**
 * Our own key giving (John, Dec 15): /givekey and /keyall for HCF crate keys and KitPvP crate keys. Keys are free
 * rewards (nothing is sold). Only the console and holders of evade.keys.admin can use these: the node is default false
 * in plugin.yml, so op alone doesn't grant it, and it's given to the Owner group in LuckPerms.
 * /keyall gives one share per network address among the players online, so alts on the same connection can't stack it,
 * and every grant is written to plugins/EvadeHCF/key-grants.log.
 */
final class KeyGrants implements TabExecutor {
    static final String PERM = "evade.keys.admin";
    private static final String[] HCF = {"common", "rare", "legendary"};
    private static final int MAX = 64;
    private final EvadeHCF hcf;
    private final File log;

    KeyGrants(EvadeHCF hcf) {
        this.hcf = hcf;
        log = new File(hcf.getDataFolder(), "key-grants.log");
        for (String c : new String[]{"givekey", "keyall"}) {
            var pc = hcf.getCommand(c);
            if (pc != null) {
                pc.setExecutor(this);
                pc.setTabCompleter(this);
            }
        }
    }

    static boolean allowed(CommandSender s) {
        return s instanceof ConsoleCommandSender || s.hasPermission(PERM);
    }

    /** "hcf" or "kitpvp" and the tier index, or null. */
    static Object[] tier(String realm, String t) {
        String r = realm.toLowerCase(Locale.ROOT), k = t.toLowerCase(Locale.ROOT);
        if (r.equals("hcf")) {
            for (int i = 0; i < HCF.length; i++) if (HCF[i].equals(k)) return new Object[]{"hcf", i};
            return null;
        }
        if (r.equals("kitpvp") || r.equals("kp")) {
            for (KpExtras.Key key : KpExtras.Key.values()) if (key.name().equalsIgnoreCase(k)) return new Object[]{"kitpvp", key};
            return null;
        }
        return null;
    }

    private String label(Object[] t) {
        return t[0].equals("hcf") ? EvadeHCF.strip(SpawnExtras.TIER_NAME[(int) t[1]]) + " (HCF)" : ((KpExtras.Key) t[1]).title + " (KitPvP)";
    }

    private boolean give(UUID u, Object[] t, int n, String why) {
        if (t[0].equals("hcf")) {
            if (hcf.spawnExtras == null) return false;
            Player p = Bukkit.getPlayer(u);
            if (p != null) hcf.spawnExtras.giveKey(p, (int) t[1], n, why);
            else hcf.spawnExtras.keys.computeIfAbsent(u, k -> new int[3])[(int) t[1]] += n;
            hcf.save();
            return true;
        }
        if (hcf.kitpvp == null || hcf.kitpvp.extras == null) return false;
        hcf.kitpvp.extras.giveKey(u, (KpExtras.Key) t[1], n);
        hcf.kitpvp.extras.save();
        return true;
    }

    private void record(CommandSender by, String what) {
        String line = Instant.now() + " " + by.getName() + " " + what;
        hcf.getLogger().info("[keys] " + by.getName() + " " + what);
        try (PrintWriter w = new PrintWriter(new FileWriter(log, true))) {
            w.println(line);
        } catch (Exception e) {
            hcf.getLogger().warning("key-grants.log: " + e);
        }
    }

    private static String ipKey(Player p) {
        var a = p.getAddress();
        if (a == null || a.getAddress() == null) return p.getUniqueId().toString();
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("evade-keyall:" + a.getAddress().getHostAddress()).getBytes());
            return HexFormat.of().formatHex(h, 0, 8);
        } catch (Exception e) {
            return p.getUniqueId().toString();
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!allowed(s)) {
            EvadeHCF.bad(s, "Only the owner can give keys.");
            return true;
        }
        boolean all = c.getName().equalsIgnoreCase("keyall");
        int base = all ? 0 : 1;
        if (a.length < base + 2) {
            EvadeHCF.bad(s, all ? "Use /keyall <hcf|kitpvp> <tier> [amount]" : "Use /givekey <player> <hcf|kitpvp> <tier> [amount]");
            EvadeHCF.msg(s, "&7Tiers: HCF &fcommon, rare, legendary&7. KitPvP &fcommon, rare, epic, legendary&7.");
            return true;
        }
        Object[] t = tier(a[base], a[base + 1]);
        if (t == null) {
            EvadeHCF.bad(s, "Unknown realm or tier. HCF: common, rare, legendary. KitPvP: common, rare, epic, legendary.");
            return true;
        }
        int n = 1;
        if (a.length > base + 2)
            try {
                n = Integer.parseInt(a[base + 2]);
            } catch (NumberFormatException e) {
                EvadeHCF.bad(s, "Amount must be a number.");
                return true;
            }
        if (n < 1 || n > MAX) {
            EvadeHCF.bad(s, "Amount must be 1 to " + MAX + ".");
            return true;
        }
        String what = n + "x " + label(t);
        if (!all) {
            Player on = Bukkit.getPlayerExact(a[0]);
            OfflinePlayer op = on != null ? on : Bukkit.getOfflinePlayerIfCached(a[0]);
            if (op == null || (on == null && !op.hasPlayedBefore())) {
                EvadeHCF.bad(s, "No player called " + a[0] + " has played here.");
                return true;
            }
            if (!give(op.getUniqueId(), t, n, "from " + s.getName())) {
                EvadeHCF.bad(s, "That realm isn't loaded.");
                return true;
            }
            record(s, "gave " + what + " to " + op.getName() + " (" + op.getUniqueId() + ")");
            EvadeHCF.msg(s, "Gave &f" + what + "&7 to &f" + op.getName() + "&7" + (on == null ? " (offline, it's waiting for them)" : "") + ".");
            return true;
        }
        Set<String> seen = new HashSet<>();
        int got = 0, skipped = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!seen.add(ipKey(p))) {
                skipped++;
                EvadeHCF.msg(p, "&7Key all: someone on your connection already got this one.");
                continue;
            }
            if (give(p.getUniqueId(), t, n, "key all")) got++;
        }
        Bukkit.broadcast(EvadeHCF.c("&4&lKEY ALL &8» &f" + s.getName() + " &7gave everyone online &f" + what + "&7! "
                + (t[0].equals("hcf") ? "Open them at the HCF Crate Yard &8(/warp crates)" : "Open them at the KitPvP crates &8(/warp crates)") + "&7."));
        record(s, "keyall " + what + " to " + got + " players (" + skipped + " same-connection skipped)");
        EvadeHCF.msg(s, "Key all sent to &f" + got + "&7 players" + (skipped > 0 ? ", &f" + skipped + "&7 skipped as same-connection alts" : "") + ".");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        if (!allowed(s)) return List.of();
        int base = c.getName().equalsIgnoreCase("keyall") ? 0 : 1;
        int i = a.length - 1;
        List<String> opts;
        if (i < base) {
            opts = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) opts.add(p.getName());
        } else if (i == base) opts = List.of("hcf", "kitpvp");
        else if (i == base + 1) opts = a[base].equalsIgnoreCase("hcf") ? List.of(HCF) : List.of("common", "rare", "epic", "legendary");
        else if (i == base + 2) opts = List.of("1", "3", "5");
        else return List.of();
        String pre = a[i].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : opts) if (o.toLowerCase(Locale.ROOT).startsWith(pre)) out.add(o);
        return out;
    }
}
