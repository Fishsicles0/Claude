package com.evaderaid.hcf;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.metadata.FixedMetadataValue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The look of a duel, our own code: a live HUD bar for both fighters and their spectators (names, hearts, map, clock,
 * and a tug-of-war fill that leans toward whoever has more health), coloured rings under the fighters during the
 * countdown, and red and black fireworks over the winner. Cosmetic only: nothing here touches the fight.
 */
final class DuelFlair implements Listener {
    private static final String COSMETIC = "evade_cosmetic";
    private static final Particle.DustOptions RED = new Particle.DustOptions(Color.fromRGB(220, 30, 30), 1.1f);
    private static final Particle.DustOptions WHITE = new Particle.DustOptions(Color.fromRGB(235, 235, 235), 1.1f);

    private final EvadeHCF hcf;
    private final KpDuels duels;
    private final Map<KpDuels.Match, BossBar> bars = new HashMap<>();
    private final Map<KpDuels.Match, Set<UUID>> shown = new HashMap<>();
    private int tick;

    DuelFlair(EvadeHCF hcf, KpDuels duels) {
        this.hcf = hcf;
        this.duels = duels;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 2L);
    }

    private void tick() {
        tick++;
        Set<KpDuels.Match> live = new HashSet<>(duels.matches());
        // bars for matches that ended go away
        for (var it = bars.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            if (live.contains(en.getKey())) continue;
            for (UUID u : shown.getOrDefault(en.getKey(), Set.of())) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.hideBossBar(en.getValue());
            }
            shown.remove(en.getKey());
            it.remove();
        }
        for (KpDuels.Match m : live) {
            if (m.countdown > 0 && !m.over) rings(m);
            if (tick % 5 == 0) bar(m);
        }
    }

    /** Red ring under the first fighter, white under the second, turning while the countdown runs. */
    private void rings(KpDuels.Match m) {
        double spin = tick * 0.35;
        for (int side = 0; side < 2; side++) {
            Player p = side == 0 ? m.a : m.b;
            if (!p.isOnline()) continue;
            Location c = p.getLocation();
            for (int i = 0; i < 12; i++) {
                double ang = spin + i * Math.PI / 6;
                p.getWorld().spawnParticle(Particle.DUST, c.getX() + Math.cos(ang) * 1.1, c.getY() + 0.15, c.getZ() + Math.sin(ang) * 1.1, 1, 0, 0, 0, 0,
                        side == 0 ? RED : WHITE);
            }
        }
    }

    private void bar(KpDuels.Match m) {
        double ha = m.a.isOnline() ? Math.max(0, m.a.getHealth()) : 0, hb = m.b.isOnline() ? Math.max(0, m.b.getHealth()) : 0;
        float fill = ha + hb <= 0 ? 0.5f : (float) (ha / (ha + hb));
        String score = m.need > 1 ? " &8(&f" + m.score.getOrDefault(m.a.getUniqueId(), 0) + "&7-&f" + m.score.getOrDefault(m.b.getUniqueId(), 0) + "&8)" : "";
        String clock = m.countdown > 0 ? "&e" + m.countdown : "&f" + EvadeHCF.time(m.seconds);
        String title = "&c" + m.a.getName() + " &f" + hearts(ha) + " &8| &7" + m.arena.pretty() + score + " &8• " + clock + " &8| &f" + hearts(hb) + " &f" + m.b.getName();
        BossBar b = bars.computeIfAbsent(m, k -> BossBar.bossBar(EvadeHCF.c(title), fill, BossBar.Color.RED, BossBar.Overlay.NOTCHED_20));
        b.name(EvadeHCF.c(title));
        b.progress(Math.max(0f, Math.min(1f, fill)));
        Set<UUID> want = new HashSet<>(List.of(m.a.getUniqueId(), m.b.getUniqueId()));
        want.addAll(m.spectators);
        Set<UUID> had = shown.computeIfAbsent(m, k -> new HashSet<>());
        for (UUID u : new HashSet<>(had))
            if (!want.contains(u)) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.hideBossBar(b);
                had.remove(u);
            }
        for (UUID u : want) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && had.add(u)) p.showBossBar(b);
        }
    }

    private static String hearts(double hp) {
        return String.format(java.util.Locale.ROOT, "%.1f❤", hp / 2);
    }

    /** Fireworks over the winner (they can't hurt anyone). */
    void win(KpDuels.Match m, Player winner) {
        if (winner == null || !winner.isOnline()) return;
        Location at = winner.getLocation().add(0, 1.2, 0);
        winner.getWorld().playSound(at, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1f);
        for (int i = 0; i < 3; i++) {
            final int n = i;
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (!winner.isOnline()) return;
                Location l = winner.getLocation().add(Math.cos(n * 2.1) * 1.5, 2.5 + n * 0.6, Math.sin(n * 2.1) * 1.5);
                Firework fw = l.getWorld().spawn(l, Firework.class, f -> {
                    f.setMetadata(COSMETIC, new FixedMetadataValue(hcf, true));
                    f.setSilent(false);
                    FireworkMeta fm = f.getFireworkMeta();
                    fm.addEffect(FireworkEffect.builder().with(n == 1 ? FireworkEffect.Type.STAR : FireworkEffect.Type.BALL_LARGE)
                            .withColor(Color.fromRGB(220, 20, 20), Color.fromRGB(20, 20, 20)).withFade(Color.WHITE).flicker(n != 1).trail(true).build());
                    fm.setPower(0);
                    f.setFireworkMeta(fm);
                });
                Bukkit.getScheduler().runTaskLater(hcf, fw::detonate, 1L);
            }, 4L + i * 8L);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFireworkHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Firework f && f.hasMetadata(COSMETIC)) e.setCancelled(true);
    }

    void shutdown() {
        for (var en : bars.entrySet())
            for (UUID u : shown.getOrDefault(en.getKey(), Set.of())) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.hideBossBar(en.getValue());
            }
        bars.clear();
        shown.clear();
    }
}
