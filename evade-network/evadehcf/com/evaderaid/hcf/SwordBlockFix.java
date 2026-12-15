package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

/**
 * X60: makes 1.8 sword block-hitting the same for every client version.
 *
 * OldCombatMechanics' sword-blocking gives 1.20.5+ clients a native blocking sword, but 1.7/1.8 clients (through
 * ViaRewind) get a temporary shield in the offhand. Vanilla treats a hit on that shield as a full shield block, so
 * (tested on the rig, Dec 15 2026):
 *  - the blocker took NO knockback at all, while a 1.21 client blocking the same hit took normal 1.8 knockback;
 *  - an axe hit disabled the block for 5 seconds (shield cooldown), which never happened in 1.8 and doesn't happen
 *    to 1.21 clients.
 * This listener gives the old-client blocker the same knockback OCM gives everyone else (OCM's own formula and its
 * old-player-knockback numbers, read from OCM's config) and stops axes disabling OCM's temporary shield.
 * Only OCM's marked temporary shield is touched; real shields are banned anyway. Off with legacy-block-fix: false.
 */
final class SwordBlockFix implements Listener {
    private final EvadeHCF hcf;
    private final NamespacedKey marker;
    final boolean on;

    SwordBlockFix(EvadeHCF hcf) {
        this.hcf = hcf;
        this.on = hcf.getConfig().getBoolean("legacy-block-fix", true);
        Plugin ocm = Bukkit.getPluginManager().getPlugin("OldCombatMechanics");
        this.marker = ocm == null ? null : new NamespacedKey(ocm, "temporary_legacy_shield");
    }

    /** True when the offhand holds OCM's temporary sword-blocking shield (old clients only). */
    boolean legacyBlocking(Player p) {
        if (marker == null || !p.isBlocking()) return false;
        ItemStack off = p.getInventory().getItemInOffHand();
        if (off.getType() != Material.SHIELD || !off.hasItemMeta()) return false;
        ItemMeta m = off.getItemMeta();
        return m != null && m.getPersistentDataContainer().has(marker, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShieldDisable(io.papermc.paper.event.player.PlayerShieldDisableEvent e) {
        if (on && legacyBlocking(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockedHit(EntityDamageByEntityEvent e) {
        if (!on || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getEntity() instanceof Player v) || !(e.getDamager() instanceof LivingEntity a) || !legacyBlocking(v)) return;
        Plugin ocm = Bukkit.getPluginManager().getPlugin("OldCombatMechanics");
        if (ocm == null || !ocm.isEnabled()) return;
        FileConfiguration c = ocm.getConfig();
        String k = "old-player-knockback.";
        double h = c.getDouble(k + "knockback-horizontal", 0.4), vert = c.getDouble(k + "knockback-vertical", 0.4);
        double limit = c.getDouble(k + "knockback-vertical-limit", 0.4), friction = c.getDouble(k + "knockback-friction", 2.0);
        double exH = c.getDouble(k + "knockback-extra-horizontal", 0.5), exV = c.getDouble(k + "knockback-extra-vertical", 0.1);
        if (!(friction > 0) || Double.isInfinite(friction)) friction = 2.0;
        // the same maths as OCM's ModulePlayerKnockback (1.8 EntityLivingBase.knockBack + EntityPlayer.attackTargetEntityWithCurrentItem)
        double dx = a.getLocation().getX() - v.getLocation().getX(), dz = a.getLocation().getZ() - v.getLocation().getZ();
        while (dx * dx + dz * dz < 1.0E-4) {
            dx = (Math.random() - Math.random()) * 0.01;
            dz = (Math.random() - Math.random()) * 0.01;
        }
        double mag = Math.sqrt(dx * dx + dz * dz);
        Vector vel = v.getVelocity();
        vel.setX(vel.getX() / friction - dx / mag * h);
        vel.setY(vel.getY() / friction + vert);
        vel.setZ(vel.getZ() / friction - dz / mag * h);
        int bonus = 0;
        if (a.getEquipment() != null) {
            ItemStack held = a.getEquipment().getItemInMainHand();
            if (held.getType().isAir()) held = a.getEquipment().getItemInOffHand();
            bonus = held.getEnchantmentLevel(Enchantment.KNOCKBACK);
        }
        if (a instanceof Player pa && pa.isSprinting()) bonus++;
        if (vel.getY() > limit) vel.setY(limit);
        if (bonus > 0) {
            double yaw = Math.toRadians(a.getLocation().getYaw());
            vel.add(new Vector(-Math.sin(yaw) * bonus * exH, exV, Math.cos(yaw) * bonus * exH));
        }
        v.setVelocity(vel);
        // An axe hit on the shield resets the blocker's motion later in the same tick, so check again next tick.
        Vector want = vel.clone();
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (!v.isOnline() || v.isDead()) return;
            Vector now = v.getVelocity();
            double wantH = want.getX() * want.getX() + want.getZ() * want.getZ(), nowH = now.getX() * now.getX() + now.getZ() * now.getZ();
            if (nowH < wantH * 0.25) v.setVelocity(want);
        });
    }
}
