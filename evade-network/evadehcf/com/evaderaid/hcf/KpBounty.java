package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * K55: streak bounties in KitPvP. From a 5-kill streak a player carries a coin bounty: 25 coins, +10 for every
 * kill after that, up to 200. Whoever ends the streak collects it. A farmed kill (same network, same victim
 * over and over) pays nothing, and neither does killing the same bounty holder twice inside 10 minutes.
 * The holder shows a gold sparkle over their head. Coins only: nothing to buy, nothing pay-to-win.
 */
final class KpBounty implements Listener {
    static final int START = 5, BASE = 25, STEP = 10, CAP = 200;
    private static final Particle.DustOptions GOLD = new Particle.DustOptions(Color.fromRGB(255, 200, 40), 1.3f);

    private final EvadeHCF hcf;
    private final KitPvp kp;
    private final KpExtras ex;
    private final Map<UUID, Integer> bounty = new HashMap<>();
    /** killer|victim -> when that killer last collected that victim's bounty */
    private final Map<String, Long> claimed = new HashMap<>();

    KpBounty(EvadeHCF hcf, KitPvp kp, KpExtras ex) {
        this.hcf = hcf;
        this.kp = kp;
        this.ex = ex;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 20L);
    }

    static int valueFor(int streak) {
        return streak < START ? 0 : Math.min(CAP, BASE + STEP * (streak - START));
    }

    int of(Player p) {
        return bounty.getOrDefault(p.getUniqueId(), 0);
    }

    /** Called once per KitPvP kill, after the farm check. */
    void onKill(Player killer, Player victim, int streak, boolean farmed) {
        if (killer == null || victim == null) return;
        Integer b = bounty.get(victim.getUniqueId());
        if (!farmed) {
            bounty.remove(victim.getUniqueId());
            if (b != null && b > 0) {
                String key = killer.getUniqueId() + "|" + victim.getUniqueId();
                long now = System.currentTimeMillis();
                Long last = claimed.get(key);
                if (last != null && now - last < 10 * 60_000L) {
                    EvadeHCF.msg(killer, "&7No bounty: you already collected &f" + victim.getName() + "&7's bounty in the last 10 minutes.");
                } else {
                    claimed.put(key, now);
                    if (claimed.size() > 2000) claimed.values().removeIf(t -> now - t > 10 * 60_000L);
                    ex.addCoins(killer, b);
                    killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.6f);
                    broadcast("&6&lBOUNTY &8» &f" + killer.getName() + " &7ended &f" + victim.getName() + "&7's streak and collected &6" + b + " coins&7!");
                }
            }
        }
        int nb = valueFor(streak);
        if (nb <= 0) return;
        Integer had = bounty.put(killer.getUniqueId(), nb);
        if (had == null || streak % 5 == 0)
            broadcast("&6&lBOUNTY &8» &f" + killer.getName() + " &7is on a &c" + streak + " kill streak&7. Bounty: &6" + nb + " coins&7.");
    }

    private void broadcast(String s) {
        for (Player o : Bukkit.getOnlinePlayers()) if (kp.in(o)) o.sendMessage(EvadeHCF.c(s));
    }

    private void tick() {
        for (var it = bounty.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || !kp.in(p) || kp.streakOf(p) < START) {
                it.remove();
                continue;
            }
            if (kp.safe(p.getLocation()) || p.isDead()) continue;
            p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 2.35, 0), 6, 0.25, 0.08, 0.25, 0, GOLD);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        bounty.remove(e.getPlayer().getUniqueId());
    }
}
