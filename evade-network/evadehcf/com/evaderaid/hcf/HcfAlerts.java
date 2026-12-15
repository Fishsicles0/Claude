package com.evaderaid.hcf;

import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.*;

/**
 * X1: claim intrusion alerts. An enemy walking into your claim pings your online members (action bar and a soft
 * sound), at most once a minute per intruder. Teammates, players on a PvP timer and creative/spectator staff
 * don't count.
 * X2: a raid summary at login, from RaidLog, when your claim was raided while you were away.
 * X8: /hcf lag (TPS, MSPT, entities per world, busiest chunks) and a staff warning when MSPT stays above 45.
 */
final class HcfAlerts implements Listener {
    private final EvadeHCF hcf;
    /** team id|intruder -> last alert time */
    private final Map<String, Long> pinged = new HashMap<>();
    private int slowSeconds;
    private long lastLagWarn;

    HcfAlerts(EvadeHCF hcf) {
        this.hcf = hcf;
        LAST_QUIT = new org.bukkit.NamespacedKey(hcf, "last_quit");
        Bukkit.getScheduler().runTaskTimer(hcf, this::watchLag, 200L, 20L);
    }

    // ---------- X1 ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        Player p = e.getPlayer();
        if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) return;
        if (!hcf.inMap(e.getTo())) return;
        Team to = hcf.claimAt(e.getTo());
        if (to == null || to == hcf.claimAt(e.getFrom()) || to.members.containsKey(p.getUniqueId())) return;
        if (hcf.hasPvpTimer(p) || p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY)) return; // never reveal a Rogue
        long now = System.currentTimeMillis();
        String key = to.id + "|" + p.getUniqueId();
        Long last = pinged.get(key);
        if (last != null && now - last < 60_000L) return;
        pinged.put(key, now);
        if (pinged.size() > 1000) pinged.values().removeIf(t -> now - t > 60_000L);
        Team theirs = hcf.team(p);
        String who = p.getName() + (theirs != null ? " &7(" + theirs.name + ")" : "")
                + (hcf.raidLog != null && hcf.raidLog.formerAt(to.id, p.getUniqueId(), now) ? " &4[former member]" : "");
        int x = e.getTo().getBlockX(), z = e.getTo().getBlockZ();
        for (UUID u : to.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m == null) continue;
            m.sendActionBar(EvadeHCF.c("&c&lINTRUDER &8» &f" + who + " &7entered your claim at &f" + x + ", " + z));
            m.playSound(m.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 0.7f);
        }
    }

    // ---------- X2 ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // getLastSeen() is "now" once online, so the logout time is kept on the player's own data at quit
        Long seen = p.getPersistentDataContainer().get(LAST_QUIT, org.bukkit.persistence.PersistentDataType.LONG);
        if (seen == null || seen <= 0 || hcf.raidLog == null) return;
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline()) return;
            Team t = hcf.team(p);
            if (t == null) return;
            List<RaidLog.Entry> got = hcf.raidLog.since(t.id, seen);
            if (got.isEmpty()) return;
            Map<String, int[]> by = new LinkedHashMap<>();
            for (RaidLog.Entry en : got) {
                if (t.members.containsKey(en.who())) continue;
                int[] c = by.computeIfAbsent(en.name() + (hcf.raidLog.former(en, t.id) ? " &4[former member]" : ""), k -> new int[3]);
                c[en.act() == 'B' ? 0 : en.act() == 'P' ? 1 : 2]++;
            }
            if (by.isEmpty()) return;
            p.sendMessage(EvadeHCF.c("&8&m      &r &4&lYOU WERE RAIDED &7while you were away &8&m      "));
            int n = 0;
            for (var en : by.entrySet()) {
                if (n++ == 4) {
                    p.sendMessage(EvadeHCF.c(" &7...and " + (by.size() - 4) + " more"));
                    break;
                }
                int[] c = en.getValue();
                p.sendMessage(EvadeHCF.c(" &f" + en.getKey() + " &8» &c" + c[0] + " &7broken, &e" + c[1] + " &7placed, &6" + c[2] + " &7containers opened"));
            }
            p.sendMessage(EvadeHCF.c(" &c&n[Full log]").clickEvent(ClickEvent.runCommand("/f raidlog")));
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.4f);
        }, 60L);
    }

    private final org.bukkit.NamespacedKey LAST_QUIT;

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        e.getPlayer().getPersistentDataContainer().set(LAST_QUIT, org.bukkit.persistence.PersistentDataType.LONG, System.currentTimeMillis());
    }

    // ---------- X8 ----------

    private void watchLag() {
        double mspt = Bukkit.getAverageTickTime();
        slowSeconds = mspt > 45 ? slowSeconds + 1 : 0;
        long now = System.currentTimeMillis();
        if (slowSeconds >= 30 && now - lastLagWarn > 5 * 60_000L) {
            lastLagWarn = now;
            String line = String.format(Locale.ROOT, "MSPT has been above 45 for 30 s (now %.1f, TPS %.1f). /hcf lag for details.", mspt, Bukkit.getTPS()[0]);
            hcf.getLogger().warning("[lag] " + line);
            for (Player o : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(o)) o.sendMessage(EvadeHCF.c("&c&lLAG &8» &7" + line));
        }
    }

    void lag(CommandSender s) {
        double[] tps = Bukkit.getTPS();
        s.sendMessage(EvadeHCF.c("&8&m        &r &c&lSERVER LOAD &8&m        "));
        s.sendMessage(EvadeHCF.c(String.format(Locale.ROOT, " &7TPS &f%.1f &8/ &f%.1f &8/ &f%.1f &8(1, 5, 15 min) &7MSPT &f%.1f",
                Math.min(20, tps[0]), Math.min(20, tps[1]), Math.min(20, tps[2]), Bukkit.getAverageTickTime())));
        Runtime r = Runtime.getRuntime();
        s.sendMessage(EvadeHCF.c(" &7Memory &f" + (r.totalMemory() - r.freeMemory()) / 1048576 + " &7/ &f" + r.maxMemory() / 1048576 + " MB &8• &7Players &f" + Bukkit.getOnlinePlayers().size()));
        List<Object[]> chunks = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) {
            s.sendMessage(EvadeHCF.c(" &f" + w.getName() + " &8» &7" + w.getEntityCount() + " entities, " + w.getLoadedChunks().length + " chunks, " + w.getTileEntityCount() + " tile entities"));
            for (Chunk c : w.getLoadedChunks()) {
                int n = c.getEntities().length + c.getTileEntities().length;
                if (n >= 20) chunks.add(new Object[]{n, w.getName() + " " + (c.getX() << 4) + ", " + (c.getZ() << 4)});
            }
        }
        chunks.sort((a, b) -> Integer.compare((int) b[0], (int) a[0]));
        s.sendMessage(EvadeHCF.c(" &7Busiest chunks:" + (chunks.isEmpty() ? " &fnone over 20 entities" : "")));
        for (int i = 0; i < Math.min(5, chunks.size()); i++)
            s.sendMessage(EvadeHCF.c("  &f" + chunks.get(i)[1] + " &8» &c" + chunks.get(i)[0] + " &7entities + tiles"));
    }
}
