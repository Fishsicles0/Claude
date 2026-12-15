package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.util.List;

/**
 * X54: the comeback bonus. A player who has been away comeback.days (14) or more, and had played at least
 * comeback.min-hours (2) before, gets a Common crate key and the latest patch notes when they come back. Once per
 * comeback.every-days (30) per player, and only for accounts that were here before, so fresh alts get nothing.
 */
final class Comeback implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;

    Comeback(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "comeback.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    private boolean on() {
        return hcf.getConfig().getBoolean("comeback.enabled", true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        y.set(e.getPlayer().getUniqueId() + ".seen", System.currentTimeMillis());
        SafeStore.mark(y, file);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String k = p.getUniqueId().toString();
        long now = System.currentTimeMillis();
        long seen = y.getLong(k + ".seen", 0);
        y.set(k + ".seen", now);
        SafeStore.mark(y, file);
        if (!on() || seen == 0) return;
        long away = now - seen;
        long days = hcf.getConfig().getLong("comeback.days", 14);
        if (away < days * 86_400_000L) return;
        if (now - y.getLong(k + ".bonus", 0) < hcf.getConfig().getLong("comeback.every-days", 30) * 86_400_000L) return;
        if (Ranks.hours(p) < hcf.getConfig().getLong("comeback.min-hours", 2)) return;
        y.set(k + ".bonus", now);
        SafeStore.mark(y, file);
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline()) return;
            p.sendMessage(EvadeHCF.c("&4&m        &r &c&lWELCOME BACK &4&m        "));
            p.sendMessage(EvadeHCF.c(" &7You were away &f" + away / 86_400_000L + " days&7. Here's a &fCommon key &7to get going again."));
            hcf.spawnExtras.giveKey(p, 0, 1, "welcome back");
            List<String> notes = hcf.getConfig().getStringList("patch-notes");
            if (!notes.isEmpty()) {
                p.sendMessage(EvadeHCF.c(" &c&lWhat's new:"));
                for (int i = 0; i < Math.min(5, notes.size()); i++) p.sendMessage(EvadeHCF.c("  &c• &7" + notes.get(i)));
            }
            p.sendMessage(EvadeHCF.c(" &8/patchnotes for everything, /schedule for the next events"));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.1f);
            hcf.getLogger().info("Comeback bonus: " + p.getName() + " was away " + away / 86_400_000L + " days, got a Common key.");
        }, 100L);
    }

    /** For tests: pretend this player was last seen this many days ago (staff: /hcf comeback <player> <days>). */
    void backdate(String uuid, int days) {
        y.set(uuid + ".seen", System.currentTimeMillis() - days * 86_400_000L);
        y.set(uuid + ".bonus", null);
        SafeStore.mark(y, file);
    }
}
