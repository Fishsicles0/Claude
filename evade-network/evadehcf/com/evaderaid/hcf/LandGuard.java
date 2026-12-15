package com.evaderaid.hcf;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * Closes the gaps in land protection that block break and place don't cover:
 * fire, item frames, armour stands, storage minecarts, dispensers, mobs that move blocks and trees growing into a base.
 */
final class LandGuard implements Listener {
    private final EvadeHCF hcf;

    LandGuard(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    /** Spawn, warzone and the land of a team that isn't raidable. */
    boolean guarded(Location l) {
        if (!hcf.inMap(l)) return false;
        EvadeHCF.Zone z = hcf.zone(l);
        if (z == EvadeHCF.Zone.SAFEZONE || z == EvadeHCF.Zone.WARZONE) return true;
        return z == EvadeHCF.Zone.CLAIM && !hcf.claimAt(l).raidable();
    }

    private boolean deny(Player p, Location l) {
        return p != null && hcf.inMap(l) && !hcf.canBuild(p, l);
    }

    // ---------------------------------------------------------------- fire

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        Location l = e.getBlock().getLocation();
        if (e.getPlayer() != null) {
            if (deny(e.getPlayer(), l)) {
                e.setCancelled(true);
                EvadeHCF.bad(e.getPlayer(), "You can't light fires here.");
            }
            return;
        }
        if (guarded(l)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (guarded(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (e.getNewState().getType() == Material.FIRE && guarded(e.getBlock().getLocation())) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- frames, stands, carts

    private static boolean decoration(Entity en) {
        return en instanceof Hanging || en instanceof ArmorStand || en instanceof StorageMinecart || en instanceof HopperMinecart
                || en instanceof ChestBoat;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        Player p = EvadeHCF.attacker(e.getRemover());
        if (p != null ? deny(p, e.getEntity().getLocation()) : guarded(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBoom(HangingBreakEvent e) {
        if (e.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION && guarded(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        if (deny(e.getPlayer(), e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStand(PlayerArmorStandManipulateEvent e) {
        if (deny(e.getPlayer(), e.getRightClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityUse(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        if ((en instanceof ItemFrame || en instanceof StorageMinecart || en instanceof HopperMinecart || en instanceof ChestBoat)
                && deny(e.getPlayer(), en.getLocation())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "This isn't yours.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDecorHit(EntityDamageByEntityEvent e) {
        if (!decoration(e.getEntity())) return;
        Player p = EvadeHCF.attacker(e.getDamager());
        if (p != null ? deny(p, e.getEntity().getLocation()) : guarded(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCartBreak(VehicleDestroyEvent e) {
        Player p = EvadeHCF.attacker(e.getAttacker());
        if (p != null && deny(p, e.getVehicle().getLocation())) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- blocks moved by things that aren't players

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent e) {
        Material m = e.getItem().getType();
        if (m != Material.LAVA_BUCKET && m != Material.WATER_BUCKET && m != Material.FLINT_AND_STEEL && m != Material.FIRE_CHARGE
                && m != Material.BUCKET && m != Material.POWDER_SNOW_BUCKET && !m.name().endsWith("_SHULKER_BOX")) return;
        Block from = e.getBlock();
        if (!(from.getBlockData() instanceof org.bukkit.block.data.Directional d)) return;
        Location to = from.getRelative(d.getFacing()).getLocation();
        if (!hcf.inMap(to)) return;
        if (hcf.claimAt(to) != hcf.claimAt(from.getLocation()) && guarded(to)
                || guarded(to) && hcf.zone(to) != EvadeHCF.Zone.CLAIM && hcf.zone(from.getLocation()) != hcf.zone(to))
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityBlock(EntityChangeBlockEvent e) {
        Location l = e.getBlock().getLocation();
        if (e.getEntity() instanceof Player p) {
            if (deny(p, l)) e.setCancelled(true);
            return;
        }
        if (e.getEntity() instanceof FallingBlock) return;
        if (guarded(l)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGrow(StructureGrowEvent e) {
        Player p = e.getPlayer();
        e.getBlocks().removeIf(s -> p != null ? deny(p, s.getLocation()) : guarded(s.getLocation())
                && hcf.claimAt(s.getLocation()) != hcf.claimAt(e.getLocation()));
    }
}
