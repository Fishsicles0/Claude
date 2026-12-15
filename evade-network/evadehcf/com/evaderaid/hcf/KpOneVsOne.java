package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;

/**
 * K52: a 1v1 zone on the KitPvP map. The first hit between two players inside locks them to each other: nobody else
 * can hit either of them (and they can't hit anyone else) until one dies, leaves the zone, logs off, or 20 seconds
 * pass without a hit. The zone is set in config (kitpvp.onev1-zone: world, x1, z1, x2, z2); without it this is off.
 */
final class KpOneVsOne implements Listener {
    private final EvadeHCF hcf;
    private final Map<UUID, UUID> lock = new HashMap<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();

    KpOneVsOne(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    boolean inZone(Location l) {
        ConfigurationSection z = hcf.getConfig().getConfigurationSection("kitpvp.onev1-zone");
        if (z == null || l.getWorld() == null || !l.getWorld().getName().equals(z.getString("world", "kitpvp"))) return false;
        int x1 = z.getInt("x1"), x2 = z.getInt("x2"), z1 = z.getInt("z1"), z2 = z.getInt("z2");
        return l.getBlockX() >= Math.min(x1, x2) && l.getBlockX() <= Math.max(x1, x2) && l.getBlockZ() >= Math.min(z1, z2) && l.getBlockZ() <= Math.max(z1, z2);
    }

    UUID partner(Player p) {
        return lock.get(p.getUniqueId());
    }

    /** Blocks hits that would break into someone else's 1v1. Runs before KitPvP tags anyone. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v) return;
        UUID va = lock.get(v.getUniqueId()), aa = lock.get(a.getUniqueId());
        if (va != null && !va.equals(a.getUniqueId())) {
            e.setCancelled(true);
            a.sendActionBar(EvadeHCF.c("&c" + v.getName() + " &7is in a 1v1. Wait your turn."));
            return;
        }
        if (aa != null && !aa.equals(v.getUniqueId())) {
            e.setCancelled(true);
            a.sendActionBar(EvadeHCF.c("&7You're in a 1v1 with &c" + name(aa) + "&7."));
        }
    }

    /** Splash potions from outside a locked pair do nothing to them (either way). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSplash(org.bukkit.event.entity.PotionSplashEvent e) {
        if (!(e.getPotion().getShooter() instanceof Player t)) return;
        for (var le : e.getAffectedEntities()) {
            if (!(le instanceof Player v) || v == t) continue;
            UUID o = lock.get(v.getUniqueId());
            if (o != null && !o.equals(t.getUniqueId())) e.setIntensity(le, 0);
        }
        UUID mine = lock.get(t.getUniqueId());
        if (mine != null) for (var le : e.getAffectedEntities()) // a locked player's potions only reach their opponent
            if (le instanceof Player v && v != t && !v.getUniqueId().equals(mine)) e.setIntensity(le, 0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCloud(org.bukkit.event.entity.AreaEffectCloudApplyEvent e) {
        if (!(e.getEntity().getSource() instanceof Player t)) return;
        UUID mine = lock.get(t.getUniqueId());
        e.getAffectedEntities().removeIf(le -> le instanceof Player v && v != t && (lock.containsKey(v.getUniqueId()) && !lock.get(v.getUniqueId()).equals(t.getUniqueId())
                || mine != null && !v.getUniqueId().equals(mine)));
    }

    /** A landed hit inside the zone starts (or keeps) the lock. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLanded(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v || !inZone(v.getLocation()) || !inZone(a.getLocation())) return;
        if (hcf.kitpvp == null || !hcf.kitpvp.in(v) || !hcf.kitpvp.in(a)) return;
        long now = System.currentTimeMillis();
        if (!lock.containsKey(v.getUniqueId()) && !lock.containsKey(a.getUniqueId())) {
            lock.put(v.getUniqueId(), a.getUniqueId());
            lock.put(a.getUniqueId(), v.getUniqueId());
            EvadeHCF.msg(a, "&6&l1v1 &7with &f" + v.getName() + "&7: nobody else can join in.");
            EvadeHCF.msg(v, "&6&l1v1 &7with &f" + a.getName() + "&7: nobody else can join in.");
        }
        lastHit.put(a.getUniqueId(), now);
        lastHit.put(v.getUniqueId(), now);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (UUID u : new ArrayList<>(lock.keySet())) {
            UUID o = lock.get(u);
            if (o == null) continue;
            Player p = Bukkit.getPlayer(u), q = Bukkit.getPlayer(o);
            boolean end = p == null || q == null || p.isDead() || q.isDead() || !inZone(p.getLocation()) || !inZone(q.getLocation())
                    || now - Math.max(lastHit.getOrDefault(u, 0L), lastHit.getOrDefault(o, 0L)) > 20_000;
            if (end) release(u, p == null ? null : "&71v1 over.");
            else p.sendActionBar(EvadeHCF.c("&6&l1v1 &8» &f" + q.getName() + " &c" + String.format(Locale.ROOT, "%.1f❤", q.getHealth() / 2)));
        }
    }

    private void release(UUID u, String why) {
        UUID o = lock.remove(u);
        lastHit.remove(u);
        if (o != null) {
            lock.remove(o);
            lastHit.remove(o);
            Player q = Bukkit.getPlayer(o);
            if (q != null && why != null) q.sendActionBar(EvadeHCF.c(why));
        }
        Player p = Bukkit.getPlayer(u);
        if (p != null && why != null) p.sendActionBar(EvadeHCF.c(why));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        release(e.getEntity().getUniqueId(), "&71v1 over.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        release(e.getPlayer().getUniqueId(), "&7Your opponent left. 1v1 over.");
    }

    private static String name(UUID u) {
        Player p = Bukkit.getPlayer(u);
        return p != null ? p.getName() : "?";
    }
}
