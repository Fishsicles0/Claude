package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.Map;

/**
 * Old 1.8 PotPvP on the HCF map: no attack cooldown (spam clicking), no sweeping edge, axes back to 1.8
 * damage so they don't beat swords, and the slow 1.8 food regeneration (half a heart every 4 seconds).
 */
final class LegacyCombat implements Listener {
    static final double NO_COOLDOWN = 1024.0, MODERN = 4.0;
    // 1.8 axe damage (attack damage attribute total) by material
    private static final Map<Material, Double> AXE_18 = Map.of(
            Material.WOODEN_AXE, 4.0, Material.GOLDEN_AXE, 4.0, Material.STONE_AXE, 5.0,
            Material.IRON_AXE, 6.0, Material.DIAMOND_AXE, 7.0, Material.NETHERITE_AXE, 8.0);
    private static final Map<Material, Double> AXE_NEW = Map.of(
            Material.WOODEN_AXE, 7.0, Material.GOLDEN_AXE, 7.0, Material.STONE_AXE, 9.0,
            Material.IRON_AXE, 9.0, Material.DIAMOND_AXE, 9.0, Material.NETHERITE_AXE, 10.0);

    private final EvadeHCF hcf;
    final boolean on;

    LegacyCombat(EvadeHCF hcf) {
        this.hcf = hcf;
        on = hcf.getConfig().getBoolean("legacy-combat", true);
        if (!on) return;
        Bukkit.getScheduler().runTaskTimer(hcf, this::regen, 80L, 80L);
        Bukkit.getScheduler().runTask(hcf, () -> Bukkit.getOnlinePlayers().forEach(this::apply));
    }

    void apply(Player p) {
        if (!on) return; // OldCombatMechanics owns attack speed when this is off
        AttributeInstance a = p.getAttribute(Attribute.ATTACK_SPEED);
        if (a == null) return;
        double want = on && hcf.inMap(p.getLocation()) ? NO_COOLDOWN : MODERN;
        if (a.getBaseValue() != want) a.setBaseValue(want);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTaskLater(hcf, () -> apply(e.getPlayer()), 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        apply(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Bukkit.getScheduler().runTaskLater(hcf, () -> apply(e.getPlayer()), 2L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!on || !hcf.inMap(e.getEntity().getLocation())) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            e.setCancelled(true);
            return;
        }
        if (e.getDamager() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            Material m = p.getInventory().getItemInMainHand().getType();
            Double old = AXE_18.get(m);
            if (old != null) e.setDamage(e.getDamage() * old / AXE_NEW.get(m));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (on && e.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED && e.getEntity() instanceof Player p && hcf.inMap(p.getLocation()))
            e.setCancelled(true);
    }

    /** 1.8 natural regen: with 18+ food, half a heart every 4 seconds for 3 exhaustion. */
    private void regen() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!hcf.inMap(p.getLocation()) || p.isDead() || p.getFoodLevel() < 18) continue;
            AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
            double cap = max == null ? 20 : max.getValue();
            if (p.getHealth() >= cap) continue;
            p.setHealth(Math.min(cap, p.getHealth() + 1));
            p.setExhaustion(p.getExhaustion() + 3f);
        }
    }
}
