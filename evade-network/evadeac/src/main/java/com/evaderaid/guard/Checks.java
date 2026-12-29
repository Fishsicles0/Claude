package com.evaderaid.guard;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * All of EvadeGuard's checks. Each one only records a flag (and, if its config says cancel, cancels that one
 * impossible action). Nothing here moves a player, changes knockback or punishes anyone.
 */
final class Checks implements Listener {
    private final EvadeGuard g;

    Checks(EvadeGuard g) {
        this.g = g;
    }

    private static String f2(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    // ================================================================ environment helpers

    static BoundingBox boxAt(Location l, Player p) {
        double w = p.getWidth() / 2;
        return new BoundingBox(l.getX() - w, l.getY(), l.getZ() - w, l.getX() + w, l.getY() + p.getHeight(), l.getZ() + w);
    }

    /** Is there something solid right under these feet (blocks, boats, shulkers, the world border)? */
    static boolean realGround(World w, Location l, Player p) {
        double hw = p.getWidth() / 2 + 0.001;
        BoundingBox under = new BoundingBox(l.getX() - hw, l.getY() - 0.12, l.getZ() - hw, l.getX() + hw, l.getY() + 0.01, l.getZ() + hw);
        return w.hasCollisionsIn(under);
    }

    /** Water, lava, ladders, webs, powder snow, honey, scaffolding, bubbles: movement there follows other rules. */
    static boolean special(Location l, Player p) {
        World w = l.getWorld();
        int x0 = (int) Math.floor(l.getX() - 0.4), x1 = (int) Math.floor(l.getX() + 0.4);
        int z0 = (int) Math.floor(l.getZ() - 0.4), z1 = (int) Math.floor(l.getZ() + 0.4);
        int y0 = (int) Math.floor(l.getY() - 0.6), y1 = (int) Math.floor(l.getY() + p.getHeight() + 0.2);
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) {
                    Block b = w.getBlockAt(x, y, z);
                    Material m = b.getType();
                    if (b.isLiquid() || Tag.CLIMBABLE.isTagged(m)) return true;
                    switch (m) {
                        case COBWEB, POWDER_SNOW, HONEY_BLOCK, SLIME_BLOCK, SCAFFOLDING, BUBBLE_COLUMN, SWEET_BERRY_BUSH, SOUL_SAND,
                             SOUL_SOIL, ICE, PACKED_ICE, BLUE_ICE, FROSTED_ICE, KELP, KELP_PLANT, SEAGRASS, TALL_SEAGRASS,
                             END_PORTAL, NETHER_PORTAL, END_GATEWAY, LILY_PAD, CAKE, PISTON_HEAD, MOVING_PISTON -> {
                            return true;
                        }
                        default -> {
                        }
                    }
                    if (Tag.BEDS.isTagged(m) || Tag.SHULKER_BOXES.isTagged(m)) return true;
                    if (b.getBlockData() instanceof org.bukkit.block.data.Waterlogged wl && wl.isWaterlogged()) return true;
                }
        return false;
    }

    /** An attribute's value now, or what every player starts with. */
    static double attr(Player p, Attribute a, double def) {
        AttributeInstance i = p.getAttribute(a);
        return i == null ? def : i.getValue();
    }

    static int amp(Player p, PotionEffectType t) {
        PotionEffect e = p.getPotionEffect(t);
        return e == null ? -1 : e.getAmplifier();
    }

    /** 3.3.0: clients before 1.17 know no blocks below 0 or above 255: they fall, hang or get pushed back there without cheating. */
    static boolean outsideOldWorld(PData d, double y) {
        return d.pre117 && (y < 3 || y > 253);
    }

    /** Things that make any movement check meaningless right now. */
    boolean moveGrace(Player p, PData d, long now) {
        if (p.getAllowFlight() || p.isFlying() || p.isGliding() || p.isRiptiding() || p.isInsideVehicle() || p.isSwimming()) return true;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return true;
        if (outsideOldWorld(d, p.getLocation().getY())) return true;
        if (now - d.teleportAt < 1500 || now - d.respawnAt < 2000 || now - d.worldAt < 2000 || now - d.joinAt < 3000) return true;
        if (now - d.glideAt < 2000 || now - d.vehicleAt < 1500 || now - d.riptideAt < 2000) return true; // 1.6.0: riptide
        if (now - d.velocityAt < 1200 + (long) (d.velocityH * 1500)) return true;
        return amp(p, PotionEffectType.LEVITATION) >= 0 || amp(p, PotionEffectType.SLOW_FALLING) >= 0 || amp(p, PotionEffectType.DOLPHINS_GRACE) >= 0;
    }

    /**
     * 1.8.3: a fly/hover cheat that holds the player perfectly still in the air sends no movement, so onMove (which
     * Paper only calls for moves over 1/16 block) never sees it. Once a tick: in the air, nothing special around, and
     * not moved since last tick, while their client is still sending (so it is not just lag).
     */
    void stillHoverTick() {
        long now = System.currentTimeMillis();
        int need = g.getConfig().getInt("checks.hover.ticks", 40);
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = g.data(p);
            if (d == null) continue;
            Location l = p.getLocation();
            boolean same = Math.abs(l.getX() - d.stillX) < 0.03 && Math.abs(l.getY() - d.stillY) < 0.005 && Math.abs(l.getZ() - d.stillZ) < 0.03;
            d.stillX = l.getX();
            d.stillY = l.getY();
            d.stillZ = l.getZ();
            if (!same || p.isDead() || p.isSleeping() || moveGrace(p, d, now) || g.skip(p, d, "hover")
                    || System.nanoTime() - d.lagLastNs > 1_200_000_000L // their client went quiet: lag, not a cheat
                    || now - d.lagAt < 2000
                    // the client can hang in the air until it has the chunk under it (pearls, /tp, joins)
                    || now - d.teleportAt < 5000 || now - d.joinAt < 8000 || now - d.worldAt < 8000 || now - d.respawnAt < 5000
                    || p.getWalkSpeed() <= 0.001f || (g.freeze != null && g.freeze.isFrozen(p.getUniqueId()))
                    || !p.getWorld().getNearbyEntities(p.getBoundingBox().expand(0.2, 0.6, 0.2), en -> en != p && !(en instanceof Player)).isEmpty()
                    || realGround(l.getWorld(), l, p) || special(l, p)) {
                d.stillAir = 0;
                continue;
            }
            if (++d.stillAir >= need) {
                g.alerts.flag(d, "hover", "hung still in the air for " + d.stillAir + " ticks", 1);
                d.stillAir = 0;
            }
        }
    }

    // ================================================================ grace bookkeeping

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        PData d = g.data(e.getPlayer());
        if (d == null) return;
        d.teleportAt = System.currentTimeMillis();
        d.moves.clear();
        d.hoverMoves = d.airMoves = 0;
        d.kbVel = null;
        d.timerBalance -= 100;
        d.lastAirAt = d.teleportAt; // the client answers a teleport with an extra position packet
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null) d.respawnAt = System.currentTimeMillis();
        if (g.ghost != null) g.ghost.stop(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null) d.worldAt = System.currentTimeMillis();
        if (g.ghost != null) g.ghost.stop(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGlide(org.bukkit.event.entity.EntityToggleGlideEvent e) {
        if (e.getEntity() instanceof Player p) {
            PData d = g.data(p);
            if (d != null) d.glideAt = System.currentTimeMillis();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDismount(org.bukkit.event.entity.EntityDismountEvent e) {
        if (e.getEntity() instanceof Player p) {
            PData d = g.data(p);
            if (d != null) d.vehicleAt = System.currentTimeMillis();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            PData d = g.data(p);
            if (d == null) return;
            d.damageAt = System.currentTimeMillis();
            if (e instanceof EntityDamageByEntityEvent) d.attackedAt = d.damageAt; // a hit with knockback
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null) return;
        long now = System.currentTimeMillis();
        Vector v = e.getVelocity();
        double h = Math.hypot(v.getX(), v.getZ());
        d.velocityAt = now;
        d.velocityH = Math.max(h, Math.abs(v.getY()));
        // jump reset (Poseidon JumpReset, Vape/Drip-style velocity): note ground knockback whose upward push isn't a jump's
        @SuppressWarnings("deprecation") boolean onGround = p.isOnGround();
        if (now - d.attackedAt < 150 && h > 0.2 && onGround && v.getY() > 0.1 && Math.abs(v.getY() - 0.42) > 0.03
                && amp(p, PotionEffectType.JUMP_BOOST) < 0) {
            d.jrVy = v.getY();
            d.jrAt = now;
        }
        // knockback from a hit: watch whether they actually move with it
        if (now - d.attackedAt < 150 && h > 0.2 && !d.legacyOrUnknown() && !g.skip(p, d, "velocity")) {
            Location l = p.getLocation();
            if (d.kbVel == null) {
                d.kbStartX = l.getX();
                d.kbStartZ = l.getZ();
                d.kbVel = new Vector(v.getX(), 0, v.getZ());
                d.kbAt = now;
            } else d.kbVel.add(new Vector(v.getX(), 0, v.getZ()).multiply(0.5)); // a combo: some more expected
        }
    }

    // ================================================================ per tick

    void tick(Player p, PData d, long now) {
        // hitbox history for lag-compensated hits
        d.history.addLast(new PData.Snap(now, p.getWorld().getName(), p.getBoundingBox()));
        while (d.history.size() > 30) d.history.pollFirst();

        // clicks per second, counted here so a burst inside one tick doesn't matter
        if (now - d.cpsWindow >= 1000) {
            d.lastCps = d.cpsTick;
            int max = g.getConfig().getInt("checks.clicks.max-cps", 24);
            // 1.8.4: drag/butterfly clicking bursts past the limit for a second as the finger slides, then stops; an
            // auto clicker holds it. Only seconds in a row count (max-cps-seconds), so fair drag clickers never alert.
            if (d.cpsTick > max && !g.skip(p, d, "clicks")) {
                if (++d.cpsOverRun >= g.getConfig().getInt("checks.clicks.max-cps-seconds", 3)) {
                    g.alerts.flag(d, "clicks", d.cpsTick + " CPS, over " + max + " for " + d.cpsOverRun + " s in a row", 1);
                }
            } else d.cpsOverRun = 0;
            d.cpsTick = 0;
            d.cpsWindow = now;
        }

        // knockback that wasn't taken
        if (d.kbVel != null && now - d.kbAt > 450 + Math.min(300, p.getPing())) {
            Vector kb = d.kbVel;
            d.kbVel = null;
            // 3.3.0: not when that hit killed them: the server stops moving a dead player, so it looked like 0% knockback
            if (!p.isDead() && !g.skip(p, d, "velocity") && !special(p.getLocation(), p) && !p.isInsideVehicle()) {
                Location l = p.getLocation();
                double moved = Math.hypot(l.getX() - d.kbStartX, l.getZ() - d.kbStartZ);
                double expected = kb.length() * 2.1; // velocity summed over ~5 ticks of ground friction
                Vector dir = kb.clone().normalize().multiply(0.6);
                boolean blocked = p.getWorld().hasCollisionsIn(p.getBoundingBox().shift(dir.getX(), 0.05, dir.getZ()));
                double share = moved / expected;
                double min = g.getConfig().getDouble("checks.velocity.min-share", 0.15);
                if (!blocked && share < min && now - d.teleportAt > 1000) {
                    if (d.buffer("velocity", now) >= g.getConfig().getInt("checks.velocity.buffer", 3))
                        g.alerts.flag(d, "velocity", "took " + Math.round(share * 100) + "% of knockback (moved " + f2(moved) + " of " + f2(expected) + ")", 1);
                } else g.alerts.debug(d, "&7velocity ok " + Math.round(share * 100) + "%" + (blocked ? " (wall)" : ""));
            }
        }

        // no-fall: says it's on the ground with nothing under it
        if (!g.skip(p, d, "groundspoof") && !moveGrace(p, d, now)) {
            @SuppressWarnings("deprecation") boolean claims = p.isOnGround();
            Location l = p.getLocation();
            if (claims && !realGround(p.getWorld(), l, p) && !special(l, p)) {
                d.groundSpoofs++;
                if (d.groundSpoofs >= 3 && p.getFallDistance() == 0 && d.maxFall > 1.5) {
                    g.alerts.flag(d, "groundspoof", "on ground with nothing under it, " + f2(d.maxFall) + " blocks of fall ignored", 1);
                    d.groundSpoofs = 0;
                }
            } else d.groundSpoofs = 0;
        } else d.groundSpoofs = 0;
    }

    // ================================================================ movement

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null) return;
        Location from = e.getFrom(), to = e.getTo();
        if (!from.getWorld().equals(to.getWorld())) return;
        long now = System.currentTimeMillis();
        d.prevDir = from.getDirection();
        d.mvFresh = false;
        double dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        if (d.jrAt != 0) jumpReset(p, d, now, dy);
        double h = Math.hypot(dx, dz);
        if (h == 0 && dy == 0) return; // only turned the head
        boolean ground = realGround(to.getWorld(), to, p);
        boolean special = special(to, p) || special(from, p);
        d.mvGround = ground;
        d.mvSpecial = special;
        d.mvFromGround = realGround(from.getWorld(), from, p);
        d.mvFresh = true;
        if (!ground || special) d.lastAirAt = now;
        if (ground) {
            if (!special && !moveGrace(p, d, now)) d.safe = to.clone();
            d.groundAt = now;
            d.maxFall = 0;
        } else if (dy < 0) d.maxFall -= dy;
        if (special) d.groundAt = Math.max(d.groundAt, now - 400); // liquids etc. don't count as airtime for crits

        if (moveGrace(p, d, now)) {
            d.moves.clear();
            d.hoverMoves = d.airMoves = 0;
            d.lastDy = dy;
            return;
        }

        // ---- speed: average speed over the last 20 movement updates (one update = one client tick)
        if (!g.skip(p, d, "speed")) {
            d.moves.addLast(new double[]{now, h, special ? 1 : 0});
            while (d.moves.size() > 20) d.moves.pollFirst();
            if (h > 10) g.alerts.flag(d, "speed", "moved " + f2(h) + " blocks in one update", 2);
            else if (d.moves.size() == 20) {
                double sum = 0;
                boolean any = false;
                for (double[] m : d.moves) {
                    sum += m[1];
                    any |= m[2] > 0;
                }
                double avg = sum / 20;
                double limit = limitPerTick(p, any);
                if (avg > limit) {
                    g.alerts.flag(d, "speed", f2(avg * 20) + " blocks/s (limit " + f2(limit * 20) + ")", 1);
                    setback(p, d, "speed");
                    d.moves.clear();
                }
            }
        }

        // ---- fly: floating in the air without falling, or rising for too long
        if (!g.skip(p, d, "fly") && !special) {
            if (!ground && !realGround(from.getWorld(), from, p)) {
                d.airMoves++;
                if (Math.abs(dy) < 0.005 && Math.abs(d.lastDy) < 0.005) d.hoverMoves++;
                else d.hoverMoves = Math.max(0, d.hoverMoves - 1);
                int need = g.getConfig().getInt("checks.fly.hover-moves", 20);
                if (d.hoverMoves >= need) {
                    g.alerts.flag(d, "fly", "hovered for " + d.hoverMoves + " updates", 1);
                    setback(p, d, "fly");
                    d.hoverMoves = need / 2;
                }
                int jump = amp(p, PotionEffectType.JUMP_BOOST);
                // 2.0.0: movement prediction judges rising exactly; this rough count fired on fair players stepping
                // up slabs and stairs mid-jump (seen live on a fair player and on the real-client rig), so it now only
                // runs where prediction can't (Bedrock, prediction off, no packetevents)
                boolean predicted = g.motion != null && g.cb("checks.gravity.enabled", true) && !d.bedrock && g.motion.covers(d.id);
                if (!predicted && dy > 0 && d.airMoves > 14 + 4 * Math.max(0, jump + 1) && jump < 3) {
                    g.alerts.flag(d, "fly", "still rising after " + d.airMoves + " updates in the air", 1);
                    setback(p, d, "fly");
                    d.airMoves = 0;
                }
            } else {
                d.airMoves = 0;
                d.hoverMoves = 0;
            }
        }
        d.lastDy = dy;
    }

    private void judgeAim(Player a, PData d, Vector eye, java.util.List<Vector> dirs, java.util.List<BoundingBox> boxes, boolean sneak, String vName) {
        if (boxes.isEmpty()) return;
        long now = System.currentTimeMillis();
        double[] eyeY = sneak ? new double[]{0, 0.27, -0.08} : new double[]{0};
        boolean looked = false, real = false;
        double angle = 180;
        for (BoundingBox b : boxes) {
            for (Vector dir : dirs) {
                angle = Math.min(angle, Math.toDegrees(dir.angle(b.getCenter().subtract(eye))));
                for (double oy : eyeY) {
                    Vector o = eye.clone().add(new Vector(0, oy, 0));
                    BoundingBox wide = b.clone().expand(0.25);
                    if (wide.contains(o) || wide.rayTrace(o, dir, 7.0) != null) looked = true;
                    BoundingBox fair = b.clone().expand(g.getConfig().getDouble("checks.hitbox.allowance", 0.1));
                    if (fair.contains(o) || fair.rayTrace(o, dir, 7.0) != null) real = true;
                }
            }
        }
        if (!looked) {
            if (!g.skip(a, d, "aim") && d.buffer("aim", now) >= g.getConfig().getInt("checks.aim.buffer", 3))
            {
                g.alerts.flag(d, "aim", "hit " + vName + " while looking " + Math.round(angle) + "° away (before and after the hit)", 1);
                d.resetBuffer("aim"); // one flag per burst, not one per hit
            }
        } else if (!real && !g.skip(a, d, "hitbox") && !(g.sight != null && g.cb("checks.hitbox.exact", true) && !d.sightLoose && System.currentTimeMillis() - d.sightAt < 2500)) {
            int b = d.buffer("hitbox", now);
            if (b >= g.getConfig().getInt("checks.hitbox.buffer", 4))
            {
                g.alerts.flag(d, "hitbox", "hit " + vName + " outside their real hitbox " + b + " times in 20 s, before and after the hit (grown hitbox)", 1);
                d.resetBuffer("hitbox");
            }
        }
    }

    /** The first rise after ground knockback: a jump's 0.42 means they jumped on the very tick the hit arrived. */
    private void jumpReset(Player p, PData d, long now, double dy) {
        if (now - d.jrAt > 300 + Math.min(300, p.getPing())) {
            d.jrAt = 0;
            jrSample(p, d, now, false);
        } else if (dy > 0.05) {
            boolean jump = Math.abs(dy - 0.42) < 0.006 && Math.abs(dy - d.jrVy) > 0.02;
            d.jrAt = 0;
            jrSample(p, d, now, jump);
        }
    }

    private void jrSample(Player p, PData d, long now, boolean jumped) {
        if (g.skip(p, d, "jumpreset")) return;
        d.jrHits.addLast(jumped);
        int size = g.getConfig().getInt("checks.jumpreset.sample", 20);
        while (d.jrHits.size() > size) d.jrHits.pollFirst();
        if (d.jrHits.size() < size) return;
        int n = 0;
        for (boolean b : d.jrHits) if (b) n++;
        double pct = g.getConfig().getDouble("checks.jumpreset.ratio", 0.9);
        if (n >= size * pct) {
            g.alerts.flag(d, "jumpreset", "jumped on the exact tick of " + n + " of their last " + size
                    + " ground hits (cuts knockback; the best players land about half)", 1);
            d.jrHits.clear();
        }
    }

    /** Puts the player back on the last real ground they stood on (never on a ban, never on a freeze). */
    private void setback(Player p, PData d, String check) {
        String mode = String.valueOf(g.getConfig().get("checks." + check + ".setback", "false"));
        // auto: only when Matrix isn't running, because Matrix already sets movement back and two setbacks fight
        // 1.6.0: default is now false (EvadeAC never sets back). "auto" stays off whenever Matrix, Grim or another
        // anticheat that does its own setbacks is installed; "true" forces it on.
        boolean on = "auto".equalsIgnoreCase(mode) ? !Compat.otherSetbackAntiCheat() : "true".equalsIgnoreCase(mode);
        if (!on || d.safe == null) return;
        Location s = d.safe;
        if (!s.getWorld().equals(p.getWorld()) || s.distanceSquared(p.getLocation()) > 64 * 64) return;
        Location to = s.clone();
        to.setYaw(p.getLocation().getYaw());
        to.setPitch(p.getLocation().getPitch());
        p.teleport(to);
        d.moves.clear();
        d.hoverMoves = d.airMoves = 0;
    }

    /** Fastest honest average speed in blocks per tick: sprint-jumping, plus Speed, ice and Soul Speed. */
    private double limitPerTick(Player p, boolean special) {
        double base = 0.36; // sprint-jump on flat ground averages about 7.1 blocks/s
        int sp = amp(p, PotionEffectType.SPEED);
        if (sp >= 0) base *= 1 + 0.2 * (sp + 1);
        if (special) base *= 2.8; // ice, soul sand with Soul Speed, slime bounces
        float ws = p.getWalkSpeed();
        if (ws > 0.2f) base *= ws / 0.2f;
        // 3.1.0: custom items and plugins that give speed through the attribute
        double fast = attr(p, Attribute.MOVEMENT_SPEED, 0.1) / (p.isSprinting() ? 1.3 : 1) / 0.1 * (0.36 * (special ? 2.8 : 1));
        base = Math.max(base, fast);
        return base * g.getConfig().getDouble("checks.speed.tolerance", 1.25);
    }

    // ================================================================ combat

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player a)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        PData d = g.data(a);
        if (d == null || !g.ownHit(a, victim)) return;
        long now = System.currentTimeMillis();
        boolean cancel = false;

        // ---- multi aura: several different targets in a moment
        if (!g.skip(a, d, "multiaura")) {
            d.hits.addLast(new long[]{now, victim.getEntityId()});
            long win = g.getConfig().getLong("checks.multiaura.window-ms", 500);
            while (!d.hits.isEmpty() && now - d.hits.peekFirst()[0] > win) d.hits.pollFirst();
            Set<Long> t = new HashSet<>();
            for (long[] h : d.hits) t.add(h[1]);
            int need = g.getConfig().getInt("checks.multiaura.targets", 3);
            // 3.2.0: a crowd of mobs stands packed together, and a quick hand sweeps over three of them in that time
            for (long id : t) if (g.sight == null || !g.sight.isPlayer((int) id)) { need += 2; break; }
            if (t.size() >= need) {
                g.alerts.flag(d, "multiaura", "hit " + t.size() + " different targets in " + win + " ms", 1);
                d.hits.clear();
            }
        }

        if (!(victim instanceof Player v)) return; // the rest use the victim's hitbox history
        PData vd = g.data(v);
        if (vd == null || a.getGameMode() == GameMode.CREATIVE) return;
        if (a.getPing() > g.ci("lag.max-ping", 400)) return;
        // 1.6.0: no combat judgement right after either side was moved by the server (teleport, pearl, respawn, world change)
        if (now - d.lastDisplacement() < 1000 || now - vd.lastDisplacement() < 1000) return;

        Location eyeL = a.getEyeLocation();
        Vector eye = eyeL.toVector();
        Vector look = eyeL.getDirection();
        // 1.6.0: the window uses the worst ping of the last 5 s (Bukkit's ping is an average and hides spikes)
        int lagPing = Math.max(a.getPing(), Math.min(d.pingMax, g.ci("lag.max-ping", 400)));
        long since = now - lagPing - 150 - (d.unstable(now, 3000) ? 150 : 0);
        double best = Double.MAX_VALUE;
        BoundingBox bestBox = null;
        boolean looked = false;
        int n = 0;
        for (Iterator<PData.Snap> it = vd.history.descendingIterator(); it.hasNext(); ) {
            PData.Snap s = it.next();
            if (n >= 3 && s.at() < since) break;
            n++;
            if (!s.world().equals(a.getWorld().getName())) continue;
            BoundingBox b = s.box().clone().expand(0.1);
            double dist = distance(eye, b);
            if (dist < best) {
                best = dist;
                bestBox = b;
            }
            if (!looked) looked = b.clone().expand(0.25).rayTrace(eye, look, 7.0) != null || b.contains(eye);
        }
        if (bestBox == null) return;

        // ---- reach
        if (!g.skip(a, d, "reach")) {
            AttributeInstance ai = a.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
            double range = ai == null ? 3.0 : ai.getValue();
            // 1.5.0: a little extra room for slow connections; the hit window already covers their latency
            double limit = range + g.getConfig().getDouble("checks.reach.margin", 0.2) + Math.min(0.15, lagPing / 2000.0);
            // 1.6.0: a sneaking 1.8 client's eye sits 0.27 higher on its own screen than on the server (1.54 vs 1.27),
            // and its attack is sent before that tick's movement, so the server-side eye can be one move off
            if (d.legacyOrUnknown() && a.isSneaking()) limit += g.cd("checks.reach.legacy-sneak-margin", 0.27);
            limit += Math.min(g.cd("checks.reach.move-allowance", 0.3), lastMove(d));
            if (d.bedrock) limit += g.cd("bedrock.reach-margin", 0.3);
            double blatant = Math.max(limit + 0.3, range + g.getConfig().getDouble("checks.reach.blatant", 0.8));
            boolean calm = a.getPing() <= g.getConfig().getInt("checks.reach.cancel-max-ping", 250);
            boolean exact = sightCovered(d, v);
            // the client view judges this hit itself (a moment later, with the look that aimed it)
            if (best > limit) {
                int rb = d.buffer("reach", now);
                boolean proof = best > blatant && calm;
                if (proof) g.alerts.markProof(d, "reach");
                if (!exact && (rb >= g.getConfig().getInt("checks.reach.buffer", 2) || proof)) {
                    g.alerts.flag(d, "reach", "hit " + v.getName() + " from " + f2(best) + " blocks (limit " + f2(limit) + ", " + a.getPing() + " ms)", 1);
                }
                // 1.5.0: a hit is only dropped when it is clearly impossible, or a repeat of one that was
                if (calm && g.getConfig().getBoolean("checks.reach.cancel", true)
                        && (proof || (best > range + g.getConfig().getDouble("checks.reach.cancel-margin", 0.5) && rb >= 2))) cancel = true;
            } else g.alerts.debug(d, "&7reach " + f2(best) + " eye " + f2(eye.getX()) + "," + f2(eye.getY()) + "," + f2(eye.getZ()) + " box " + bestBox + " now " + v.getLocation().toVector() + " snaps " + n);
        }

        // ---- aim + hitbox. The game aims a hit with the rotation it sends in the movement packet AFTER the attack,
        // so the server's rotation at this moment is one tick old. A fast flick in a fight turns 30-60 degrees in that
        // tick (live Dec 16: 11 false Aim and 5 false HitBox on a 1.8 player). So both are judged a moment later, with
        // the rotation at the hit and the next two as well, and only count when every one of them misses. They can't cancel
        // the hit any more (it has landed by then), except a hit far behind their back (cancel-angle, off by default).
        if (best > 0.8 && (!g.skip(a, d, "aim") || !g.skip(a, d, "hitbox"))) {
            java.util.List<BoundingBox> boxes = new java.util.ArrayList<>();
            int m = 0;
            for (Iterator<PData.Snap> it = vd.history.descendingIterator(); it.hasNext(); ) {
                PData.Snap s = it.next();
                if (m >= 3 && s.at() < since) break;
                m++;
                if (s.world().equals(a.getWorld().getName())) boxes.add(s.box().clone().expand(0.1));
            }
            Vector[] dirs = {look.clone(), null};
            boolean sneak = a.isSneaking();
            String vName = v.getName();
            Vector eyeAt = eye.clone();
            if (!looked && g.getConfig().getBoolean("checks.aim.cancel", false)
                    && Math.toDegrees(look.angle(bestBox.getCenter().subtract(eye))) >= g.getConfig().getDouble("checks.aim.cancel-angle", 100)) cancel = true;
            java.util.UUID aid = a.getUniqueId();
            org.bukkit.Bukkit.getScheduler().runTaskLater(g, () -> {
                Player p1 = org.bukkit.Bukkit.getPlayer(aid);
                if (p1 != null) dirs[1] = p1.getEyeLocation().getDirection();
            }, 1L);
            org.bukkit.Bukkit.getScheduler().runTaskLater(g, () -> {
                Player p2 = org.bukkit.Bukkit.getPlayer(aid);
                if (p2 == null) return;
                java.util.List<Vector> ds = new java.util.ArrayList<>();
                for (Vector x : dirs) if (x != null) ds.add(x);
                ds.add(p2.getEyeLocation().getDirection());
                judgeAim(p2, d, eyeAt, ds, boxes, sneak, vName);
            }, 2L);
        }

        // ---- through walls
        if (!g.skip(a, d, "wallhit") && best > 0.5) {
            if (blocked(a.getWorld(), eye, bestBox)) {
                if (d.buffer("wallhit", now) >= g.getConfig().getInt("checks.wallhit.buffer", 2)) {
                    g.alerts.flag(d, "wallhit", "hit " + v.getName() + " through a block", 1);
                    cancel |= g.getConfig().getBoolean("checks.wallhit.cancel", true) && a.getPing() <= 250;
                }
            }
        }

        // ---- criticals without leaving the ground
        // 1.4.3: not for 1.8 clients through ViaRewind: their jumps reach the server reshaped (soak test false alarm)
        if (!d.legacyOrUnknown() && !g.skip(a, d, "criticals") && e.isCritical() && airFree(a, d, now)) {
            if (d.buffer("criticals", now) >= g.getConfig().getInt("checks.criticals.buffer", 3))
                g.alerts.flag(d, "criticals", "critical hit on " + v.getName() + " without jumping", 1);
        }

        if (cancel) e.setCancelled(true);
    }

    /** The attacker's last horizontal move this tick (they may have attacked from where they stood before it). */
    private static double lastMove(PData d) {
        double[] m = d.moves.peekLast();
        return m == null ? 0 : m[1];
    }

    /** True if the attacker has been on real ground for the last 0.6 s (so no jump, no fall, no crit). */
    private boolean airFree(Player a, PData d, long now) {
        return realGround(a.getWorld(), a.getLocation(), a) && !special(a.getLocation(), a) && now - d.joinAt > 3000 && d.airFreeSince(now) > 600;
    }

    static double distance(Vector p, BoundingBox b) {
        double x = Math.max(b.getMinX(), Math.min(p.getX(), b.getMaxX()));
        double y = Math.max(b.getMinY(), Math.min(p.getY(), b.getMaxY()));
        double z = Math.max(b.getMinZ(), Math.min(p.getZ(), b.getMaxZ()));
        return p.distance(new Vector(x, y, z));
    }

    /** Is every line from the eye to the target (closest point, centre, top) blocked by a full block? */
    private static boolean blocked(World w, Vector eye, BoundingBox b) {
        Vector[] pts = {
                new Vector(Math.max(b.getMinX(), Math.min(eye.getX(), b.getMaxX())), Math.max(b.getMinY(), Math.min(eye.getY(), b.getMaxY())),
                        Math.max(b.getMinZ(), Math.min(eye.getZ(), b.getMaxZ()))),
                b.getCenter(),
                new Vector(b.getCenterX(), b.getMaxY() - 0.1, b.getCenterZ())};
        for (Vector t : pts) {
            Vector dir = t.clone().subtract(eye);
            double len = dir.length();
            if (len < 0.01) return false;
            RayTraceResult r = w.rayTraceBlocks(eye.toLocation(w), dir.normalize(), len, FluidCollisionMode.NEVER, true);
            if (r == null || r.getHitPosition().distance(eye) > len - 0.15) return false;
            Block hit = r.getHitBlock();
            if (hit != null && !hit.getType().isOccluding()) return false; // fences, glass panes, slabs: lag can explain those
        }
        return true;
    }

    // ================================================================ clicks

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        PData d = g.data(e.getPlayer());
        if (d == null) return;
        long now = System.currentTimeMillis();
        if (d.digging || now - d.digAt < 350 || now - d.placeAt < 150 || now - d.interactAt < 150) return;
        d.cpsTick++;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        PData d = g.data(e.getPlayer());
        if (d == null) return;
        long now = System.currentTimeMillis();
        switch (e.getAction()) {
            case LEFT_CLICK_BLOCK -> {
                d.digAt = now;
                d.digging = true;
            }
            case RIGHT_CLICK_BLOCK, RIGHT_CLICK_AIR -> d.interactAt = now;
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDropItem(PlayerDropItemEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null) d.interactAt = System.currentTimeMillis(); // dropping swings the arm too
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDigAbort(BlockDamageAbortEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null) {
            d.digging = false;
            d.digAt = System.currentTimeMillis();
        }
    }

    // ================================================================ blocks

    private static long key(Block b) {
        return ((long) b.getX() & 0x3FFFFFF) << 38 | ((long) b.getZ() & 0x3FFFFFF) << 12 | ((long) b.getY() & 0xFFF);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageBlock(BlockDamageEvent e) {
        PData d = g.data(e.getPlayer());
        if (d == null) return;
        long now = System.currentTimeMillis();
        d.digAt = now;
        d.digging = !e.getInstaBreak();
        if (d.digStart.size() > 64) d.digStart.clear();
        d.digStart.put(key(e.getBlock()), now);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || !g.ownBreak(p, e.getBlock())) return;
        long now = System.currentTimeMillis();
        d.digging = false;
        d.digAt = now;
        if (p.getGameMode() == GameMode.CREATIVE) return;
        Block b = e.getBlock();
        float speed = b.getBreakSpeed(p);
        Long start = d.digStart.remove(key(b));
        if (speed <= 0f) return; // can't be broken by hand: the server handles that

        // ---- nuker: more blocks in one tick than a player can break (instant-break blocks count too)
        if (!g.skip(p, d, "nuker")) {
            long tick = Bukkit.getCurrentTick();
            if (d.breakTick != tick) {
                d.breakTick = tick;
                d.breaksThisTick = 0;
            }
            d.breaksThisTick++;
            int max = g.getConfig().getInt("checks.nuker.max-per-tick", 3);
            if (d.breaksThisTick > max) {
                if (d.breaksThisTick == max + 1 || d.breaksThisTick % 5 == 0)
                    g.alerts.flag(d, "nuker", d.breaksThisTick + " blocks broken in one tick", 1);
                if (g.getConfig().getBoolean("checks.nuker.cancel", true)) e.setCancelled(true);
                return;
            }
        }
        if (speed >= 1f) return; // breaks instantly: no break time to check

        // ---- fast break
        if (!g.skip(p, d, "fastbreak") && start != null) {
            long need = (long) Math.ceil(1.0 / speed) * 50L;
            long took = now - start;
            double share = g.getConfig().getDouble("checks.fastbreak.min-share", 0.7);
            if (took + 100 < need * share) {
                g.alerts.flag(d, "fastbreak", b.getType().name().toLowerCase(Locale.ROOT) + " broken in " + took + " ms (needs " + need + " ms)", 1);
                if (g.getConfig().getBoolean("checks.fastbreak.cancel", true)) e.setCancelled(true);
            } else g.alerts.debug(d, "&7break " + took + "/" + need + " ms");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || !g.ownPlace(p)) return;
        long now = System.currentTimeMillis();
        d.placeAt = now;
        if (p.getGameMode() == GameMode.CREATIVE) return;

        // ---- fast place
        if (!g.skip(p, d, "fastplace")) {
            d.places.addLast(now);
            while (!d.places.isEmpty() && now - d.places.peekFirst() > 1000) d.places.pollFirst();
            int max = g.getConfig().getInt("checks.fastplace.max-per-second", 20);
            if (d.places.size() > max) {
                g.alerts.flag(d, "fastplace", d.places.size() + " blocks placed in one second", 1);
                d.places.clear();
                if (g.getConfig().getBoolean("checks.fastplace.cancel", false)) e.setCancelled(true);
            }
        }

        // ---- scaffold: clicked a face of the block that the eye is behind
        if (!g.skip(p, d, "scaffold")) {
            Block placed = e.getBlockPlaced(), against = e.getBlockAgainst();
            if (placed.equals(against)) return; // replaced grass, snow etc.
            BlockFace face = against.getFace(placed);
            if (face == null || !face.isCartesian()) return;
            Vector eye = p.getEyeLocation().toVector();
            double plane, pos;
            switch (face) {
                case UP -> {
                    plane = against.getY() + 1;
                    pos = eye.getY() - plane;
                }
                case DOWN -> {
                    plane = against.getY();
                    pos = plane - eye.getY();
                }
                case EAST -> {
                    plane = against.getX() + 1;
                    pos = eye.getX() - plane;
                }
                case WEST -> {
                    plane = against.getX();
                    pos = plane - eye.getX();
                }
                case SOUTH -> {
                    plane = against.getZ() + 1;
                    pos = eye.getZ() - plane;
                }
                default -> { // NORTH
                    plane = against.getZ();
                    pos = plane - eye.getZ();
                }
            }
            // against blocks that aren't full cubes (slabs, stairs, fences...) the clicked face can be elsewhere
            g.alerts.debug(d, "&7place " + face + " eye " + f2(pos));
            if (pos < -0.1 && against.getType().isOccluding()) {
                if (d.buffer("scaffold", now) >= g.getConfig().getInt("checks.scaffold.buffer", 2))
                    g.alerts.flag(d, "scaffold", "placed against the " + face.name().toLowerCase(Locale.ROOT) + " face of " + against.getType().name().toLowerCase(Locale.ROOT)
                            + " from " + f2(-pos) + " blocks behind it", 1);
                if (g.getConfig().getBoolean("checks.scaffold.cancel", false)) e.setCancelled(true);
            }
        }
    }

    // ================================================================ chest stealer

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        InventoryType t = e.getView().getTopInventory().getType();
        if (t != InventoryType.CHEST && t != InventoryType.BARREL && t != InventoryType.SHULKER_BOX) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) return;
        InventoryAction act = e.getAction();
        if (act != InventoryAction.MOVE_TO_OTHER_INVENTORY && act != InventoryAction.PICKUP_ALL) return;
        if (e.getView().getTopInventory().getHolder(false) == null) return; // plugin menus (shops, kits) aren't real chests
        PData d = g.data(p);
        if (d == null || g.skip(p, d, "cheststeal")) return;
        long now = System.currentTimeMillis();
        long gap = now - d.lastStealAt;
        d.lastStealAt = now;
        Material type = e.getCurrentItem() == null ? Material.AIR : e.getCurrentItem().getType();
        // 3.0.0: many different items gone within a few ticks (more than one row of slots, so no quick drag either)
        synchronized (d.stealTimes) {
            d.stealTimes.addLast(new Object[]{now, type});
            while (!d.stealTimes.isEmpty() && now - (long) d.stealTimes.peekFirst()[0] > 200) d.stealTimes.pollFirst();
            if (d.stealTimes.size() >= 10 && d.stealTimes.stream().map(x -> x[1]).distinct().count() >= 3) {
                int n = d.stealTimes.size();
                d.stealTimes.clear();
                d.stealStreak = 0;
                g.alerts.flag(d, "cheststeal", n + " different items taken out of a container within 0.2 s", 2);
                return;
            }
        }
        // shift + double click takes every stack of one item in one go: that is the game, not a stealer
        if (type == d.lastStealType && gap < 5) return;
        d.lastStealType = type;
        // 1.8.3: shift-dragging the mouse over neighbouring slots (Mouse Tweaks, Inventory Tweaks, Lunar/Feather drag)
        // moves an item each time the cursor crosses a slot, which a fast hand does in 15-35 ms. Neighbouring slots only
        // count when they come quicker than a mouse can cross a slot (drag-gap-ms); jumps across the chest always count.
        int slot = e.getRawSlot(), prev = d.lastStealSlot;
        d.lastStealSlot = slot;
        boolean neighbour = prev >= 0 && Math.abs(slot % 9 - prev % 9) <= 1 && Math.abs(slot / 9 - prev / 9) <= 1;
        long limit = neighbour ? g.getConfig().getLong("checks.cheststeal.drag-gap-ms", 12) : g.getConfig().getLong("checks.cheststeal.min-gap-ms", 35);
        if (gap < limit) d.stealStreak++;
        else d.stealStreak = 0;
        if (d.stealStreak >= g.getConfig().getInt("checks.cheststeal.streak", 8)) {
            g.alerts.flag(d, "cheststeal", (d.stealStreak + 1) + " items taken with under " + g.getConfig().getLong("checks.cheststeal.min-gap-ms", 35) + " ms between clicks", 1);
            d.stealStreak = 0;
        }
    }

    /** 1.9.0: true when the client view judged this very hit (same target, just now, exact ticks). */
    private boolean sightCovered(PData d, org.bukkit.entity.Entity victim) {
        return g.sight != null && g.cb("checks.reach.exact", true) && d.sightTarget == victim.getEntityId()
                && !d.sightLoose && System.currentTimeMillis() - d.sightAt < 1500;
    }
}
