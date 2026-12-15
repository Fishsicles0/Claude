package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * X53: referrals. In their first day a new player can type /refer <friend> once. When the new player has played
 * referrals.needs-minutes (5 h) of active (not AFK) time, both get a Common crate key. A referrer is paid for at most
 * referrals.max (10) friends. Nothing is paid for a friend on the same connection (IPs are only kept as a hash), for
 * yourself, or for a name that has never played here. An offline referrer is paid the next time they join.
 */
final class Referrals implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;

    Referrals(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "referrals.yml");
        y = YamlConfiguration.loadConfiguration(file);
        Bukkit.getScheduler().runTaskTimer(hcf, this::check, 1200L, 1200L);
    }

    private boolean on() {
        return hcf.getConfig().getBoolean("referrals.enabled", true);
    }

    private static String hash(Player p) {
        String ip = p.getAddress() == null ? "" : p.getAddress().getAddress().getHostAddress();
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(("evade-ref|" + ip).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d, 0, 8);
        } catch (Exception e) {
            return Integer.toHexString(ip.hashCode());
        }
    }

    private void save() {
        SafeStore.mark(y, file);
    }

    void command(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            EvadeHCF.bad(s, "Players only.");
            return;
        }
        if (!on()) {
            EvadeHCF.bad(p, "Referrals are off right now.");
            return;
        }
        String me = p.getUniqueId().toString();
        long needMin = hcf.getConfig().getLong("referrals.needs-minutes", 300);
        if (a.length == 0) {
            int paid = y.getInt("by." + me + ".paid"), waiting = y.getStringList("by." + me + ".waiting").size();
            p.sendMessage(EvadeHCF.c("&4&m        &r &c&lREFER A FRIEND &4&m        "));
            p.sendMessage(EvadeHCF.c(" &7New here? In your first day, type &f/refer <friend> &7for the friend who brought you."));
            p.sendMessage(EvadeHCF.c(" &7When you've played &f" + EvadeHCF.time(needMin * 60) + "&7, you &cboth &7get a &fCommon key&7."));
            p.sendMessage(EvadeHCF.c(" &7Your friends: &f" + paid + " &7paid, &f" + waiting + " &7still playing towards it &8(max " + hcf.getConfig().getInt("referrals.max", 10) + ")"));
            String by = y.getString("ref." + me + ".by");
            if (by != null) {
                String n = Bukkit.getOfflinePlayer(UUID.fromString(by)).getName();
                p.sendMessage(EvadeHCF.c(" &7You were referred by &f" + n + (y.getBoolean("ref." + me + ".paid") ? " &a(paid)" : " &7(" + EvadeHCF.time(Math.max(0, needMin - Ranks.minutes(p)) * 60) + " to go)")));
            }
            return;
        }
        if (y.contains("ref." + me)) {
            EvadeHCF.bad(p, "You've already named who referred you.");
            return;
        }
        long first = p.getFirstPlayed();
        if (first > 0 && System.currentTimeMillis() - first > hcf.getConfig().getLong("referrals.window-hours", 24) * 3_600_000L) {
            EvadeHCF.bad(p, "/refer only works in your first day on the server.");
            return;
        }
        OfflinePlayer o = Bukkit.getOfflinePlayerIfCached(a[0]);
        if (o == null || (!o.isOnline() && !o.hasPlayedBefore())) {
            EvadeHCF.bad(p, a[0] + " has never played here.");
            return;
        }
        if (o.getUniqueId().equals(p.getUniqueId())) {
            EvadeHCF.bad(p, "You can't refer yourself.");
            return;
        }
        if (o.getFirstPlayed() >= first && first > 0) {
            EvadeHCF.bad(p, o.getName() + " joined after you, so they can't have referred you.");
            return;
        }
        String ref = o.getUniqueId().toString();
        boolean sameOk = hcf.getConfig().getBoolean("referrals.allow-same-connection", false); // households; off by default
        if (!sameOk && (o.getPlayer() != null && hash(o.getPlayer()).equals(hash(p)) || hash(p).equals(y.getString("by." + ref + ".ip")))) {
            EvadeHCF.bad(p, "You're on the same connection as " + o.getName() + ", so this can't pay out.");
            return;
        }
        if (y.getInt("by." + ref + ".paid") >= hcf.getConfig().getInt("referrals.max", 10)) {
            EvadeHCF.bad(p, o.getName() + " has already been paid for the most friends. Thanks anyway!");
            return;
        }
        y.set("ref." + me + ".by", ref);
        y.set("ref." + me + ".at", System.currentTimeMillis());
        y.set("ref." + me + ".ip", hash(p));
        List<String> w = new ArrayList<>(y.getStringList("by." + ref + ".waiting"));
        w.add(me);
        y.set("by." + ref + ".waiting", w);
        save();
        EvadeHCF.msg(p, "Got it: &f" + o.getName() + " &7referred you. Play &f" + EvadeHCF.time(needMin * 60) + " &7and you both get a &fCommon key&7.");
        if (o.getPlayer() != null) EvadeHCF.msg(o.getPlayer(), "&f" + p.getName() + " &7says you brought them here. When they've played &f" + EvadeHCF.time(needMin * 60) + "&7, you both get a &fCommon key&7.");
        hcf.getLogger().info("Referral: " + p.getName() + " was referred by " + o.getName() + ".");
    }

    /** Every minute: pay the new players who reached the playtime, and their referrers. */
    private void check() {
        if (!on()) return;
        long needMin = hcf.getConfig().getLong("referrals.needs-minutes", 300);
        for (Player p : Bukkit.getOnlinePlayers()) {
            String me = p.getUniqueId().toString();
            String by = y.getString("ref." + me + ".by");
            if (by == null || y.getBoolean("ref." + me + ".paid") || Ranks.minutes(p) < needMin) continue;
            y.set("ref." + me + ".paid", true);
            List<String> w = new ArrayList<>(y.getStringList("by." + by + ".waiting"));
            w.remove(me);
            y.set("by." + by + ".waiting", w);
            OfflinePlayer o = Bukkit.getOfflinePlayer(UUID.fromString(by));
            if (y.getInt("by." + by + ".paid") >= hcf.getConfig().getInt("referrals.max", 10)) {
                save();
                continue;
            }
            y.set("by." + by + ".paid", y.getInt("by." + by + ".paid") + 1);
            hcf.spawnExtras.giveKey(p, 0, 1, "referral");
            EvadeHCF.msg(p, "You've played &f" + EvadeHCF.time(needMin * 60) + "&7: you and &f" + o.getName() + " &7each get a &fCommon key&7. Welcome to Evade Network!");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
            if (o.getPlayer() != null) payReferrer(o.getPlayer(), p.getName());
            else y.set("by." + by + ".owed", y.getInt("by." + by + ".owed") + 1);
            save();
            hcf.getLogger().info("Referral paid: " + p.getName() + " and " + o.getName() + ".");
        }
    }

    private void payReferrer(Player r, String friend) {
        hcf.spawnExtras.giveKey(r, 0, 1, "referred " + friend);
        r.playSound(r.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String me = p.getUniqueId().toString();
        y.set("by." + me + ".ip", hash(p)); // so a later alt on this connection can't name this account
        int owed = y.getInt("by." + me + ".owed");
        if (owed > 0) {
            y.set("by." + me + ".owed", 0);
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (!p.isOnline()) return;
                for (int i = 0; i < owed; i++) payReferrer(p, "a friend");
                EvadeHCF.msg(p, "While you were away, &f" + owed + " &7friend" + (owed == 1 ? "" : "s") + " you referred played enough. Keys added.");
            }, 60L);
        }
        save();
    }
}
