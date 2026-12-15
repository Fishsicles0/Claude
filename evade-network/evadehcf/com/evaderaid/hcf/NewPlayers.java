package com.evaderaid.hcf;

import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.*;

/**
 * First-join welcome (O69) and new-player retention log (O70): how long each brand-new player's first session lasts,
 * and the weekly share who stay 10 minutes or more. /hcf newplayers shows the last 4 weeks.
 */
final class NewPlayers implements Listener {
    private final EvadeHCF hcf;
    private final Map<UUID, Long> started = new HashMap<>();
    private final File file;
    private final YamlConfiguration data;

    NewPlayers(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "newplayers.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private static String week(LocalDate d) {
        return d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (p.hasPlayedBefore()) return;
        started.put(p.getUniqueId(), System.currentTimeMillis());
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline()) return;
            p.showTitle(Title.title(EvadeHCF.c("&c&lEvade Network"), EvadeHCF.c("&7New? Start with &c&lKitPvP"),
                    Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofSeconds(1))));
            p.sendMessage(EvadeHCF.c("&c&lWELCOME &8» &fNew here? Start with &c&lKitPvP&f: pick a kit and fight right away."));
            p.sendMessage(EvadeHCF.c("&8» &7Right click the &fcompass &7and choose &cKitPvP&7, or walk to the KitPvP NPC."));
            p.sendMessage(EvadeHCF.c("&8» &7Ready for more? &fKitPvP &7has ranked 1v1 duels, and &fHCF &7is the full team map. The book explains it all."));
        }, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Long s = started.remove(e.getPlayer().getUniqueId());
        if (s == null) return;
        long min = (System.currentTimeMillis() - s) / 60_000;
        String w = "weeks." + week(LocalDate.now(ZoneId.of("America/New_York")));
        data.set(w + ".new", data.getInt(w + ".new") + 1);
        if (min >= 10) data.set(w + ".stayed10", data.getInt(w + ".stayed10") + 1);
        data.set(w + ".minutes", data.getLong(w + ".minutes") + min);
        try { data.save(file); } catch (java.io.IOException ignored) { }
    }

    /** Is this player still in their very first session? (for the selector highlight) */
    boolean firstSession(Player p) {
        return started.containsKey(p.getUniqueId());
    }

    void report(CommandSender s) {
        s.sendMessage(EvadeHCF.c("&c&lNEW PLAYERS &8(first session, last 4 weeks)"));
        LocalDate d = LocalDate.now(ZoneId.of("America/New_York"));
        for (int i = 0; i < 4; i++) {
            String w = week(d.minusWeeks(i));
            int n = data.getInt("weeks." + w + ".new"), st = data.getInt("weeks." + w + ".stayed10");
            long m = data.getLong("weeks." + w + ".minutes");
            s.sendMessage(EvadeHCF.c(" &f" + w + " &8» &f" + n + " &7new, &a" + st + " &7stayed 10+ min"
                    + (n > 0 ? " &8(&f" + (st * 100 / n) + "%&8)&7, avg &f" + (m / n) + " min" : "")));
        }
        s.sendMessage(EvadeHCF.c(" &8Shards this week: earned &f" + hcf.shop.ledger.getOrDefault(shardWeek() + ".earned", 0)
                + "&8, spent &f" + hcf.shop.ledger.getOrDefault(shardWeek() + ".spent", 0)));
    }

    private static String shardWeek() {
        return week(LocalDate.now(ZoneId.of("America/New_York")));
    }
}
