package com.evaderaid.guard;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.Locale;

/**
 * 1.5.0 detections. Every one is built on things the real game cannot do, with buffers and lag gates so that a
 * fast PvP fight, a lag spike or a laggy connection does not produce a flag:
 * step / high jump, air boost (fly), jesus, phase, no slow, invalid sprint, fast eat / fast bow, block reach,
 * and attacking while using an item (auto block).
 */
final class Extra implements Listener {
    private final EvadeGuard g;

    Extra(EvadeGuard g) {
        this.g = g;
    }

    private static String f2(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    private double cfg(String path, double def) {
        return g.getConfig().getDouble("checks." + path, def);
    }

    private int cfgI(String path, int def) {
        return g.getConfig().getInt("checks." + path, def);
    }

    /** 3.0.0: a rocket used while gliding speeds the player up for a few seconds (elytra flight sits it out). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRocket(com.destroystokyo.paper.event.player.PlayerElytraBoostEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null) d.rocketAt = System.currentTimeMillis();
    }

    // ================================================================ movement

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || !d.mvFresh) return;
        d.mvFresh = false;
        Location from = e.getFrom(), to = e.getTo();
        if (!from.getWorld().equals(to.getWorld())) return;
        long now = System.currentTimeMillis();
        double dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        double h = Math.hypot(dx, dz);
        boolean ground = d.mvGround, fromGround = d.mvFromGround, special = d.mvSpecial;
        double lastDy = d.xLastDy;
        d.xLastDy = dy;

        if (g.checks.moveGrace(p, d, now)) {
            d.xAir = d.xJesus = d.xNoSlow = d.xSprint = d.phaseHits = 0;
            return;
        }

        step(p, d, now, dy, fromGround, special);
        airBoost(p, d, now, dy, lastDy, ground, fromGround, special);
        jesus(p, d, now, to, dy, h, ground);
        phase(p, d, now, from, to, h, dy);
        noSlow(p, d, now, h, ground, fromGround, special);
        invalidSprint(p, d, h);
        fastLadder(p, d, now, to, dy, ground);
        d.xAir = (!ground && !fromGround) ? d.xAir + 1 : 0;
    }

    /**
     * 1.6.0 fast ladder: climbing a ladder or vine moves 0.1176 blocks a tick up (both 1.8 and 1.21). A jump onto it
     * starts faster but slows below that within 4-5 ticks, so only a long streak above max-rise counts. Alert only.
     */
    private void fastLadder(Player p, PData d, long now, Location to, double dy, boolean ground) {
        if (ground || dy <= 0 || g.skip(p, d, "fastladder") || Checks.amp(p, PotionEffectType.JUMP_BOOST) >= 0) {
            d.ladderMoves = 0;
            return;
        }
        Material feet = to.getBlock().getType();
        if (!org.bukkit.Tag.CLIMBABLE.isTagged(feet) || feet == Material.SCAFFOLDING) {
            d.ladderMoves = 0;
            return;
        }
        if (dy > cfg("fastladder.max-rise", 0.2)) {
            if (++d.ladderMoves >= cfgI("fastladder.moves", 8) && d.buffer("fastladder", now) >= cfgI("fastladder.buffer", 2)) {
                g.alerts.flag(d, "fastladder", "climbed " + f2(dy * 20) + " blocks/s for " + d.ladderMoves + " updates (a ladder climbs about 2.4)", 1);
                d.ladderMoves = 0;
            }
        } else d.ladderMoves = 0;
    }

    /**
     * 1.6.0 inventory move (own inventory): the server is never told when a player opens their own inventory, but a
     * click proves it is open. Vanilla stops reading the movement keys while any screen is open, so walking speed
     * lasts at most a tick or two after opening (friction). Clicks spread over 300+ ms while still moving at walking
     * speed mean the keys are being held (InvMove / inventory walk). Alert only, part of the inventorymove check.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInvClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        PData d = g.data(p);
        if (d == null || !g.getConfig().getBoolean("checks.inventorymove.own-inventory", true)) return;
        long now = System.currentTimeMillis();
        double[] m = d.moves.peekLast();
        boolean moving = m != null && now - (long) m[0] <= 60 && m[1] > cfg("inventorymove.click-speed", 0.2) && m[2] == 0;
        if (!moving || g.checks.moveGrace(p, d, now) || now - d.velocityAt < 1500 || g.skip(p, d, "inventorymove")) {
            if (now - d.invClickAt > 1500) d.invClickMoves = 0;
            return;
        }
        if (d.invClickMoves == 0 || now - d.invClickAt > 1500) {
            d.invClickMoves = 1;
            d.invClickAt = now;
            return;
        }
        d.invClickMoves++;
        long span = now - d.invClickAt;
        if (d.invClickMoves >= cfgI("inventorymove.clicks", 4) && span >= 300) {
            if (d.buffer("inventorymove-click", now) >= cfgI("inventorymove.click-buffer", 2))
                g.alerts.flag(d, "inventorymove", d.invClickMoves + " inventory clicks in " + span + " ms while walking " + f2(m[1] * 20) + " blocks/s (keys are ignored while a screen is open)", 1);
            d.invClickMoves = 0;
        }
    }

    /** One movement update that rises further than a jump (or a step-up) can. */
    private void step(Player p, PData d, long now, double dy, boolean fromGround, boolean special) {
        if (g.skip(p, d, "step") || special || !fromGround || dy <= 0.5) return;
        int jb = Checks.amp(p, PotionEffectType.JUMP_BOOST);
        double max = cfg("step.max-rise", 0.75) + (jb >= 0 ? 0.1 * (jb + 1) : 0)
                // 3.1.0: items and plugins that raise how high they step or jump
                + Math.max(0, Checks.attr(p, Attribute.STEP_HEIGHT, 0.6) - 0.6) + Math.max(0, Checks.attr(p, Attribute.JUMP_STRENGTH, 0.42) - 0.42);
        if (dy > max) {
            if (d.buffer("step", now) >= cfgI("step.buffer", 2))
                g.alerts.flag(d, "step", "rose " + f2(dy) + " blocks in one update from the ground (a jump is 0.42, a step-up 0.6)", 1);
        }
    }

    /** In mid-air a rise can only get smaller each tick; getting faster means something pushed them up. */
    private void airBoost(Player p, PData d, long now, double dy, double lastDy, boolean ground, boolean fromGround, boolean special) {
        if (g.skip(p, d, "fly") || special || ground || fromGround || d.xAir < 3) return;
        if (dy > 0.05 && dy > lastDy + 0.07) {
            if (d.buffer("airboost", now) >= cfgI("fly.air-boost-buffer", 3))
                g.alerts.flag(d, "fly", "went up faster than the tick before in mid-air (" + f2(lastDy) + " -> " + f2(dy) + ")", 1);
        }
    }

    /** Standing on top of water: no vertical movement at all for a dozen updates while moving sideways. */
    private void jesus(Player p, PData d, long now, Location to, double dy, double h, boolean ground) {
        if (g.skip(p, d, "jesus")) {
            d.xJesus = 0;
            return;
        }
        Block feet = to.getBlock();
        double frac = to.getY() - Math.floor(to.getY());
        boolean onTop = feet.getType() == Material.WATER && frac >= 0.8 && !ground;
        if (onTop && feet.getRelative(0, 1, 0).getType().isAir() && !(feet.getBlockData() instanceof org.bukkit.block.data.Waterlogged)
                && Math.abs(dy) < 0.0005 && h > 0.08 && !p.isInsideVehicle()) {
            if (++d.xJesus >= cfgI("jesus.moves", 12)) {
                g.alerts.flag(d, "jesus", "moved " + d.xJesus + " updates in a row on top of water without sinking or bobbing", 1);
                d.xJesus = 0;
            }
        } else d.xJesus = 0;
    }

    /** Walked into a solid block that the position before did not touch (only the low part of the body is tested). */
    private void phase(Player p, PData d, long now, Location from, Location to, double h, double dy) {
        if (g.skip(p, d, "phase") || (h < 0.05 && Math.abs(dy) < 0.05) || now - d.teleportAt < 2500 || d.mvSpecial) {
            d.phaseHits = 0;
            return;
        }
        double w = p.getWidth() / 2 - 0.1;
        BoundingBox tb = new BoundingBox(to.getX() - w, to.getY() + 0.1, to.getZ() - w, to.getX() + w, to.getY() + 0.5, to.getZ() + w);
        BoundingBox fb = new BoundingBox(from.getX() - w, from.getY() + 0.1, from.getZ() - w, from.getX() + w, from.getY() + 0.5, from.getZ() + w);
        World wd = to.getWorld();
        // 1.6.0: only full, solid cubes count. 1.8 clients (ViaRewind) see different shapes for many newer or
        // partial blocks (walls, panes, chests, hoppers, doors...), so walking "into" those is not a cheat.
        if (fullBlockIn(wd, tb) && !wd.hasCollisionsIn(fb)) {
            if (++d.phaseHits >= cfgI("phase.moves", 3) && d.buffer("phase", now) >= cfgI("phase.buffer", 2)) {
                g.alerts.flag(d, "phase", "moved into a solid block (" + d.phaseHits + " updates)", 1);
                d.phaseHits = 0;
            }
        } else d.phaseHits = Math.max(0, d.phaseHits - 1);
    }

    private static boolean fullBlockIn(World w, BoundingBox b) {
        for (int x = (int) Math.floor(b.getMinX()); x <= (int) Math.floor(b.getMaxX()); x++)
            for (int y = (int) Math.floor(b.getMinY()); y <= (int) Math.floor(b.getMaxY()); y++)
                for (int z = (int) Math.floor(b.getMinZ()); z <= (int) Math.floor(b.getMaxZ()); z++) {
                    Block k = w.getBlockAt(x, y, z);
                    if (k.getType().isOccluding() && k.getType().isSolid() && k.getBoundingBox().overlaps(b)) return true;
                }
        return false;
    }

    private static boolean slowItem(Material m) {
        return m.isEdible() || m == Material.POTION || m == Material.MILK_BUCKET || m == Material.HONEY_BOTTLE
                || m == Material.BOW || m == Material.CROSSBOW;
    }

    /** Using an item slows you to a fifth of your speed. Full speed on the ground while eating/drawing is not possible. */
    private void noSlow(Player p, PData d, long now, double h, boolean ground, boolean fromGround, boolean special) {
        // 1.6.1: knockback while eating/blocking pushes you at full speed for a few ticks (HCF: gapple mid-combo)
        if (!p.isHandRaised() || g.skip(p, d, "noslow") || special || !ground || !fromGround || d.legacyOrUnknown()
                || now - d.velocityAt < 1000 + (long) (d.velocityH * 1500)) {
            d.xNoSlow = 0;
            d.xUseSince = p.isHandRaised() ? d.xUseSince : 0;
            if (p.isHandRaised() && d.xUseSince == 0) d.xUseSince = now;
            return;
        }
        if (d.xUseSince == 0) d.xUseSince = now;
        Material m = p.getActiveItem().getType();
        if (!slowItem(m) || now - d.xUseSince < 700) return;
        int sp = Checks.amp(p, PotionEffectType.SPEED);
        double limit = cfg("noslow.max-speed", 0.17) * (sp >= 0 ? 1 + 0.2 * (sp + 1) : 1) * Math.max(1.0, p.getWalkSpeed() / 0.2f);
        if (h > limit) {
            if (++d.xNoSlow >= cfgI("noslow.moves", 8) && d.buffer("noslow", now) >= cfgI("noslow.buffer", 2)) {
                g.alerts.flag(d, "noslow", "moved " + f2(h * 20) + " blocks/s while using " + m.name().toLowerCase(Locale.ROOT) + " (limit " + f2(limit * 20) + ")", 1);
                d.xNoSlow = 0;
            }
        } else d.xNoSlow = Math.max(0, d.xNoSlow - 1);
    }

    /** The client never sprints on 6 or less food, or while blind. */
    private void invalidSprint(Player p, PData d, double h) {
        // 1.8.1: a 1.8 client only checks blindness when it STARTS sprinting, and keeps a sprint it already had
        // (1.21 stops it). So blindness only counts for clients known to be 1.9+.
        boolean blind = p.hasPotionEffect(PotionEffectType.BLINDNESS) && !d.legacyOrUnknown();
        if (!p.isSprinting() || h < 0.12 || g.motion != null && g.motion.sprintDoubt(p.getUniqueId()) || g.skip(p, d, "invalidsprint")
                || !(p.getFoodLevel() <= 6 || blind)) {
            d.xSprint = 0;
            return;
        }
        if (++d.xSprint >= cfgI("invalidsprint.moves", 25)) {
            g.alerts.flag(d, "invalidsprint", "sprinted for " + d.xSprint + " updates with " + p.getFoodLevel() + " food"
                    + (blind ? " and blindness" : ""), 1);
            d.xSprint = 0;
        }
    }

    // ================================================================ item use

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        PData d = g.data(e.getPlayer());
        if (d == null || e.getItem() == null) return;
        if (!e.getPlayer().isHandRaised()) d.useAt = System.currentTimeMillis(); // a repeated click while already using doesn't restart it
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || d.useAt == 0 || g.skip(p, d, "fastuse")) return;
        long now = System.currentTimeMillis();
        double secs = 1.6;
        try {
            var c = e.getItem().getData(io.papermc.paper.datacomponent.DataComponentTypes.CONSUMABLE);
            if (c != null) secs = c.consumeSeconds();
        } catch (Throwable ignored) {
            // older API: the default of 1.6 s is right for most food and drinks
        }
        long took = now - d.useAt;
        long need = (long) (secs * 1000 * cfg("fastuse.min-share", 0.8));
        if (secs >= 0.5 && took < need) {
            if (d.buffer("fastuse", now) >= cfgI("fastuse.buffer", 2))
                g.alerts.flag(d, "fastuse", "finished " + e.getItem().getType().name().toLowerCase(Locale.ROOT) + " in " + took + " ms (takes " + Math.round(secs * 1000) + " ms)", 1);
        }
        d.useAt = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBow(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getBow() == null || e.getBow().getType() != Material.BOW) return;
        PData d = g.data(p);
        if (d == null || d.useAt == 0 || g.skip(p, d, "fastuse")) return;
        float f = e.getForce();
        long now = System.currentTimeMillis();
        if (f >= 0.7f) {
            double secs = -1 + Math.sqrt(1 + 3 * f); // inverse of the game's draw curve
            long took = now - d.useAt;
            if (took < secs * 1000 * 0.75 && d.buffer("fastuse", now) >= cfgI("fastuse.buffer", 2))
                g.alerts.flag(d, "fastuse", "drew a bow to " + Math.round(f * 100) + "% power in " + took + " ms (needs about " + Math.round(secs * 1000) + " ms)", 1);
        }
        d.useAt = 0;
    }

    /** A 1.9+ client can't attack while using an item (the game swallows the click), so a hit during use is a cheat. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        PData d = g.data(p);
        if (d == null || d.legacyClient || !d.nativeClient || !p.isHandRaised() || p.getActiveItemUsedTime() < 4 || !g.ownHit(p, e.getEntity()) || g.skip(p, d, "autoblock")) return;
        // 1.8.1: the server times eating and drinking itself. The client finishes on its own clock and may hit on the
        // very next tick, which can reach the server a tick or two before ITS timer ends. Hits in those last ticks
        // (plus the ping) aren't proof of anything.
        int left = p.getActiveItemRemainingTime();
        if (left >= 0 && left <= 3 + Math.min(10, p.getPing() / 50)) return;
        long now = System.currentTimeMillis();
        if (d.buffer("autoblock", now) >= cfgI("autoblock.buffer", 3))
            g.alerts.flag(d, "autoblock", "hit something while using " + p.getActiveItem().getType().name().toLowerCase(Locale.ROOT) + " for " + p.getActiveItemUsedTime() + " ticks", 1);
    }

    // ================================================================ blocks

    private void reachCheck(Player p, Block target, org.bukkit.event.Cancellable ev, String what) {
        PData d = g.data(p);
        if (d == null || p.getGameMode() == GameMode.CREATIVE || g.skip(p, d, "blockreach")) return;
        AttributeInstance ai = p.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        double range = ai == null ? 4.5 : ai.getValue();
        Vector eye = p.getEyeLocation().toVector();
        BoundingBox b = target.getBoundingBox();
        if (b.getVolume() == 0) b = BoundingBox.of(target);
        double dist = Checks.distance(eye, b);
        // 1.6.0: 1.8 sneak eye height (0.27 higher on their screen) and Bedrock touch/controller margins
        double extra = (d.legacyOrUnknown() && p.isSneaking() ? 0.27 : 0) + (d.bedrock ? g.cd("bedrock.reach-margin", 0.3) : 0);
        if (dist > range + cfg("blockreach.margin", 0.5) + extra) {
            long now = System.currentTimeMillis();
            if (d.buffer("blockreach", now) >= cfgI("blockreach.buffer", 3))
                g.alerts.flag(d, "blockreach", what + " a block " + f2(dist) + " blocks away (limit " + f2(range) + ")", 1);
            if (g.getConfig().getBoolean("checks.blockreach.cancel", false) && dist > range + 1.5 && p.getPing() <= 250) ev.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (g.ownPlace(e.getPlayer())) reachCheck(e.getPlayer(), e.getBlockAgainst(), e, "placed against");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (g.ownBreak(e.getPlayer(), e.getBlock())) reachCheck(e.getPlayer(), e.getBlock(), e, "broke");
    }
}


