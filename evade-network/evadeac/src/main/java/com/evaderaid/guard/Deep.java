package com.evaderaid.guard;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * 1.1.0 checks (John's list, Dec 15):
 *  bait ores (anti X-ray), trigger bot, knockback verified with a ping, scaffold pitch snap, inventory move,
 *  auto totem / auto armour, and the aim assist cross-check (stats only make a player a suspect; the side
 *  "lure" ghost is what confirms it).
 */
final class Deep implements Listener {
    private final EvadeGuard g;
    private int tick;

    /** Bait ores: block key -> bait. Only the miner's game shows the ore; the server keeps the real stone. */
    record Bait(UUID owner, String world, int x, int y, int z, long at, double startDist, BlockData real) {}

    private final Map<String, Bait> baits = new HashMap<>();

    Deep(EvadeGuard g) {
        this.g = g;
        Bukkit.getScheduler().runTaskTimer(g, this::tick, 1L, 1L);
    }

    private static String f2(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    private org.bukkit.configuration.ConfigurationSection c(String check) {
        var s = g.getConfig().getConfigurationSection("checks." + check);
        return s != null ? s : new org.bukkit.configuration.file.YamlConfiguration();
    }

    // ================================================================ per tick

    private void tick() {
        tick++;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = g.data(p);
            if (d == null) continue;
            // in a fight = hit someone or got hit in the last 6 s; the network thread uses this to watch aim
            long last = d.attackedAt;
            for (long[] h : d.hits) last = Math.max(last, h[0]);
            d.fightUntil = last + 6000;
            d.pitchTicks.addLast(new float[]{tick, p.getLocation().getPitch()});
            while (d.pitchTicks.size() > 12) d.pitchTicks.pollFirst();
            if (now < d.fightUntil) crosshair(p, d);
            scaffoldLater(p, d);
            inventoryMove(p, d, now);
        }
        if (tick % 100 == 0) expireBaits(now);
    }

    // ================================================================ 2. trigger bot

    /** Who is under their crosshair right now, and since which tick. */
    private void crosshair(Player p, PData d) {
        if (g.skip(p, d, "triggerbot")) return;
        Location eye = p.getEyeLocation();
        RayTraceResult r = p.getWorld().rayTraceEntities(eye, eye.getDirection(), 4.5, 0.0,
                e -> e instanceof Player && e != p && !((Player) e).isDead());
        int id = r == null || r.getHitEntity() == null ? -1 : r.getHitEntity().getEntityId();
        if (id != -1) {
            RayTraceResult b = p.getWorld().rayTraceBlocks(eye, eye.getDirection(), eye.distance(r.getHitPosition().toLocation(p.getWorld())), FluidCollisionMode.NEVER, true);
            if (b != null) id = -1; // behind a wall
        }
        if (id != d.lookTarget) {
            d.lookTarget = id;
            d.lookEnterTick = tick;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        PData d = g.data(e.getPlayer());
        if (d == null) return;
        long now = System.currentTimeMillis();
        if (d.digging || now - d.digAt < 350 || now - d.placeAt < 150 || now - d.interactAt < 150) return;
        d.swings.addLast(now);
        while (d.swings.size() > 80) d.swings.pollFirst();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player a) || !(e.getEntity() instanceof LivingEntity victim)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        PData d = g.data(a);
        if (d == null || !g.ownHit(a, victim)) return;
        long now = System.currentTimeMillis();
        if (victim instanceof Player && !g.skip(a, d, "triggerbot") && !exemptClicks(d)) triggerBot(a, d, victim, now);
        if (victim instanceof Player && !g.skip(a, d, "aimassist")) hitboxEdge(a, d, victim);
    }

    private boolean exemptClicks(PData d) {
        for (String n : g.getConfig().getStringList("exempt.clicks")) if (n.equalsIgnoreCase(d.name)) return true;
        return false;
    }

    private void triggerBot(Player a, PData d, LivingEntity victim, long now) {
        boolean entered = d.lookTarget == victim.getEntityId() && tick - d.lookEnterTick <= 1;
        d.attacks.addLast(new long[]{now, entered ? 1 : 0});
        while (!d.attacks.isEmpty() && now - d.attacks.peekFirst()[0] > 30_000) d.attacks.pollFirst();
        int need = c("triggerbot").getInt("attacks", 10);
        if (d.attacks.size() < need) return;
        int ent = 0;
        for (long[] x : d.attacks) ent += (int) x[1];
        long from = d.attacks.peekFirst()[0];
        int sw = 0;
        for (long s : d.swings) if (s >= from) sw++;
        double share = ent / (double) d.attacks.size();
        double miss = sw <= d.attacks.size() ? 0 : (sw - d.attacks.size()) / (double) sw;
        if (share >= c("triggerbot").getDouble("entry-share", 0.6) && miss <= c("triggerbot").getDouble("max-miss", 0.1)) {
            g.alerts.flag(d, "triggerbot", String.format(Locale.ROOT, "%d of %d hits landed on the exact tick the target slid under the crosshair, %.0f%% missed swings (people spam, miss and hit late)",
                    ent, d.attacks.size(), miss * 100), 1);
            for (int i = 0; i < need / 2 && !d.attacks.isEmpty(); i++) d.attacks.pollFirst(); // keep watching the rest of the fight
        } else g.alerts.debug(d, "&7trigger " + ent + "/" + d.attacks.size() + " on entry, miss " + Math.round(miss * 100) + "%");
        if (d.attacks.size() >= need) d.attacks.pollFirst();
    }

    // ================================================================ 6. aim assist

    /** Where on the hitbox the crosshair was: 0 = dead centre, 1 = the edge. Aim assist "glues" to the edge. */
    private void hitboxEdge(Player a, PData d, LivingEntity v) {
        Location eye = a.getEyeLocation();
        BoundingBox box = v.getBoundingBox();
        RayTraceResult r = box.clone().expand(0.1).rayTrace(eye.toVector(), eye.getDirection(), 6);
        if (r == null) return;
        Vector h = r.getHitPosition();
        double half = box.getWidthX() / 2;
        Vector look = eye.getDirection().setY(0);
        if (look.lengthSquared() < 1e-6) return;
        look.normalize();
        Vector side = new Vector(-look.getZ(), 0, look.getX()); // sideways across the target, from our view
        double off = (h.getX() - box.getCenterX()) * side.getX() + (h.getZ() - box.getCenterZ()) * side.getZ();
        double e = Math.min(1.5, Math.abs(off) / half);
        d.edge.addLast(e);
        while (d.edge.size() > 12) d.edge.pollFirst();
        if (d.edge.size() < 12) return;
        double mean = 0, var = 0;
        for (double x : d.edge) mean += x;
        mean /= d.edge.size();
        for (double x : d.edge) var += (x - mean) * (x - mean);
        double sd = Math.sqrt(var / d.edge.size());
        if (mean > 0.8 && sd < 0.12) {
            d.aimSus += 1.5;
            aimSuspect(d, String.format(Locale.ROOT, "12 hits in a row on the very edge of the hitbox (%.0f%% out, ±%.0f%%)", mean * 100, sd * 100));
            d.edge.clear();
        }
    }

    /** Aim stats say "maybe". Nothing is flagged: a lure ghost is sent to make sure. */
    void aimSuspect(PData d, String why) {
        Player p = Bukkit.getPlayer(d.id);
        if (p == null) return;
        g.alerts.debug(d, "&6aim suspect &7" + why + " &8(" + f2(d.aimSus) + ")");
        if (c("aimassist").getBoolean("log", false)) g.getLogger().info("aim suspect " + d.name + " (" + f2(d.aimSus) + "): " + why);
        long now = System.currentTimeMillis();
        if (g.ghost == null || d.aimSus < c("aimassist").getDouble("suspicion", 2) || now - d.lureAt < c("aimassist").getLong("lure-every-seconds", 8) * 1000L) return;
        if (now > d.fightUntil || g.skip(p, d, "aimassist")) return;
        d.lureAt = now;
        d.aimSus = 0;
        var lu = g.ghost.lure(p, c("aimassist").getLong("lure-ms", 2500));
        if (lu != null) g.alerts.debug(d, "&6lure ghost sent &7(" + why + ")");
    }

    void lureResult(Player p, PData d, double start, double min, int toward, int ticks, boolean realThere) {
        double pulled = start - min;
        // pulled = the crosshair came over from where it was AND sat on the lure (not on any real player) for a while
        boolean yes = pulled >= c("aimassist").getDouble("pull-degrees", 20) && toward >= c("aimassist").getInt("lock-ticks", 4);
        g.alerts.debug(d, "&6lure result &7started " + Math.round(start) + "°, closest " + Math.round(min) + "°, " + toward + "/" + ticks + " ticks locked on it" + (realThere ? " &8(real player that way, ignored)" : "") + (yes ? " &cPULLED" : " &aclean"));
        if (c("aimassist").getBoolean("log", false))
            g.getLogger().info("lure " + d.name + ": start " + Math.round(start) + "°, closest " + Math.round(min) + "°, toward " + toward + "/" + ticks + (realThere ? ", real player that way" : "") + (yes ? " PULLED" : " clean"));
        if (!yes) return;
        long now = System.currentTimeMillis();
        d.lurePulls.addLast(now);
        while (!d.lurePulls.isEmpty() && now - d.lurePulls.peekFirst() > 120_000) d.lurePulls.pollFirst();
        g.alerts.flag(d, "aimassist", String.format(Locale.ROOT, "aim was pulled onto an invisible lure nobody can see (%d° to %d°, locked on it %d of %d ticks; %d pulls in 2 min). Why it was tested: %s",
                Math.round(start), Math.round(min), toward, ticks, d.lurePulls.size(), d.aimWhy), 1);
    }

    // ================================================================ 3. knockback, verified with a ping

    /** got = {vx, vy, vz, dx, dy, dz}: the velocity we sent and the client's first movement after it had it. */
    void knockback(PData d, double[] got) {
        Player p = Bukkit.getPlayer(d.id);
        if (p == null || g.skip(p, d, "kbverify")) return;
        if (d.legacyOrUnknown() || d.fakePong()) return; // 1.6.0: unknown versions count as 1.8 too. 1.4.1: 1.8 knockback physics through ViaRewind differ (live false alarm Dec 16)
        long now = System.currentTimeMillis();
        double vx = got[0], vy = got[1], vz = got[2], dx = got[3], dy = got[4], dz = got[5];
        double vh = Math.hypot(vx, vz);
        if (c("kbverify").getBoolean("log", false))
            g.getLogger().info(String.format(Locale.ROOT, "kb %s: sent %.3f %.3f %.3f, first move %.3f %.3f %.3f, tp %d ms ago, own hit %d ticks ago", d.name, vx, vy, vz, dx, dy, dz, now - d.teleportAt, d.mTick - d.ksResetTick));
        if (now - d.teleportAt < 400 || now - d.respawnAt < 2000 || p.isInsideVehicle() || p.isGliding() || p.isFlying() || p.isSwimming()
                || Checks.special(p.getLocation(), p) || p.hasPotionEffect(PotionEffectType.LEVITATION) || p.hasPotionEffect(PotionEffectType.SLOW_FALLING)) return;
        String why = null;
        boolean jump = Math.abs(dy - 0.42) < 0.02 || Math.abs(dy - 0.52) < 0.03; // jump reset (jump boost ~)
        // horizontal: input can only take ~0.13 blocks/tick off it, so legit is never far below 60% of a real hit
        if (vh > 0.3 && !(d.nativeClient && d.mTick - d.ksResetTick <= 2)) { // 3.0.0: their own sprint hit in that tick takes another 40% off
            double ratio = (dx * vx + dz * vz) / (vh * vh);
            if (jump) ratio += 0.2 / vh; // 3.4.4: a sprinter who jumps in that very tick leaps 0.2 forward, straight against the hit
            Vector dir = new Vector(vx, 0, vz).normalize().multiply(0.5);
            boolean wall = p.getWorld().hasCollisionsIn(p.getBoundingBox().shift(dir.getX(), 0.02, dir.getZ()));
            if (!wall) {
                if (!jump) {
                    d.kbRatios.addLast(ratio);
                    d.kbSizes.addLast(vh);
                }
                while (d.kbRatios.size() > 6) d.kbRatios.pollFirst();
                while (d.kbSizes.size() > 6) d.kbSizes.pollFirst();
                if (ratio < c("kbverify").getDouble("min-horizontal", 0.4)) why = "moved " + Math.round(ratio * 100) + "% of the knockback the tick after it arrived (" + f2(Math.hypot(dx, dz)) + " of " + f2(vh) + " blocks)";
                else if (!jump && d.kbRatios.size() == 6) {
                    double m = 0, s = 0, lo = 9, hi = 0;
                    for (double r : d.kbRatios) m += r;
                    m /= 6;
                    for (double r : d.kbRatios) s += (r - m) * (r - m);
                    s = Math.sqrt(s / 6);
                    for (double v : d.kbSizes) {
                        lo = Math.min(lo, v);
                        hi = Math.max(hi, v);
                    }
                    // Holding a key takes a FIXED amount off (at most ~0.13 blocks), so the share changes with how
                    // hard the hit was. A velocity cheat scales every hit by the same share. Only hits of clearly
                    // different strength can tell the two apart, so that's required.
                    if (m < 0.85 && s < c("kbverify").getDouble("static-spread", 0.02) && hi / lo > 1.3) {
                        why = "took the same " + Math.round(m * 100) + "% of knockback 6 hits in a row, light and heavy hits alike (±" + Math.round(s * 100) + "%)";
                        d.kbRatios.clear();
                        d.kbSizes.clear();
                    }
                }
            } else g.alerts.debug(d, "&7kb into a wall, skipped");
        }
        // vertical: nothing but a jump or a ceiling changes the first tick of upward knockback
        if (why == null && vy > 0.2) {
            boolean roof = p.getWorld().hasCollisionsIn(p.getBoundingBox().shift(0, vy + 0.05, 0));
            double r = dy / vy;
            if (!jump && !roof && r < c("kbverify").getDouble("min-vertical", 0.9) && r > -0.5)
                why = "rose " + Math.round(r * 100) + "% of the upward knockback (" + f2(dy) + " of " + f2(vy) + ")";
        }
        if (why == null) {
            g.alerts.debug(d, "&7kb ok h " + (vh > 0 ? Math.round((dx * vx + dz * vz) / (vh * vh) * 100) : 0) + "% v " + (vy > 0 ? Math.round(dy / vy * 100) : 0) + "%");
            return;
        }
        if (d.buffer("kbverify", now) >= c("kbverify").getInt("buffer", 3)) {
            g.alerts.flag(d, "kbverify", why + ", ping-timed", 1);
            d.resetBuffer("kbverify");
        } else g.alerts.debug(d, "&ekb " + why);
    }

    // ================================================================ 4. scaffold: pitch snaps down for one tick

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || !g.ownPlace(p) || g.skip(p, d, "scaffold")) return;
        Block b = e.getBlockPlaced();
        Location l = p.getLocation();
        if (b.getY() >= l.getBlockY()) return; // only bridging (block under the feet)
        if (p.getLocation().getPitch() < c("scaffold").getDouble("snap-pitch", 70)) {
            g.alerts.debug(d, "&7bridge place at " + Math.round(p.getLocation().getPitch()) + "° pitch");
            return;
        }
        d.snapPlaces.addLast(new long[]{tick, Math.round(p.getLocation().getPitch() * 100)}); // pitch the place packet came with
    }

    private void scaffoldLater(Player p, PData d) {
        while (!d.snapPlaces.isEmpty() && tick - d.snapPlaces.peekFirst()[0] >= 2) {
            long[] sp = d.snapPlaces.pollFirst();
            long at = sp[0];
            float before = Float.NaN, after = Float.NaN, then = sp[1] / 100f;
            for (float[] t : d.pitchTicks) {
                if (t[0] == at - 2) before = t[1];
                if (t[0] == at + 1 || t[0] == at + 2) after = Float.isNaN(after) ? t[1] : Math.min(after, t[1]); // back within 1-2 ticks
            }
            if (Float.isNaN(before) || Float.isNaN(after) || Float.isNaN(then)) continue;
            double flat = c("scaffold").getDouble("snap-around", 40);
            g.alerts.debug(d, "&7place pitch " + Math.round(then) + "°, " + Math.round(before) + "° before, " + Math.round(after) + "° after");
            if (before <= flat && after <= flat && then - before >= 30) {
                long now = System.currentTimeMillis();
                if (d.buffer("scaffold-snap", now) >= c("scaffold").getInt("snap-buffer", 3)) {
                    g.alerts.flag(d, "scaffold", String.format(Locale.ROOT, "looked %.0f° down only for the moment it placed, %.0f° before and %.0f° after (a silent rotation)", then, before, after), 1);
                    d.resetBuffer("scaffold-snap");
                }
            }
        }
    }

    // ================================================================ 5. inventory move + auto totem / armour

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        PData d = g.data(p);
        if (d == null) return;
        InventoryType t = e.getInventory().getType();
        // the server only knows about container windows; the player's own inventory isn't announced
        if (t == InventoryType.CRAFTING || t == InventoryType.CREATIVE || t == InventoryType.PLAYER) return;
        d.containerOpenAt = System.currentTimeMillis();
        d.invMoves = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        PData d = g.data(p);
        if (d != null) d.containerOpenAt = 0;
    }

    private void inventoryMove(Player p, PData d, long now) {
        if (d.containerOpenAt == 0) return;
        if (p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
            d.containerOpenAt = 0;
            return;
        }
        if (now - d.containerOpenAt < 500 || g.skip(p, d, "inventorymove")) {
            d.invLast = p.getLocation();
            return;
        }
        if (now - d.velocityAt < 1500 || now - d.teleportAt < 1000 || Checks.special(p.getLocation(), p) || p.isInsideVehicle()
                || p.isGliding() || p.getLocation().getBlock().getRelative(BlockFace.DOWN).getType().name().contains("ICE")) {
            d.invMoves = 0;
            return;
        }
        Location l = p.getLocation();
        double moved = d.invLast == null || !d.invLast.getWorld().equals(l.getWorld()) ? 0 : Math.hypot(l.getX() - d.invLast.getX(), l.getZ() - d.invLast.getZ());
        d.invLast = l;
        if (moved > 0.15 && moved < 2) d.invMoves++;
        if (tick % 10 == 0) g.alerts.debug(d, "&7container open, moved " + f2(moved) + " this tick, " + d.invMoves + " walking ticks");
        else if (moved < 0.02) d.invMoves = Math.max(0, d.invMoves - 2);
        if (d.invMoves >= c("inventorymove").getInt("ticks", 10)) {
            g.alerts.flag(d, "inventorymove", "kept walking " + f2(moved) + " blocks a tick with a chest/container open for " + (now - d.containerOpenAt) / 100 / 10.0 + " s", 1);
            d.invMoves = 0;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        PData d = g.data(p);
        if (d != null) d.totemPopAt = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemBreak(PlayerItemBreakEvent e) {
        String n = e.getBrokenItem().getType().name();
        if (!(n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS"))) return;
        PData d = g.data(e.getPlayer());
        if (d != null) d.armorBreakAt = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        PData d = g.data(p);
        if (d == null) return;
        long now = System.currentTimeMillis();
        // a totem going to the off hand: clicking the off-hand slot, the swap key on it, or shift/number keys
        if (d.totemPopAt > 0 && now - d.totemPopAt < 1000 && !g.skip(p, d, "autototem")) {
            boolean totem = isTotem(e.getCursor()) || isTotem(e.getCurrentItem())
                    || (e.getClick() == ClickType.SWAP_OFFHAND && isTotem(e.getCurrentItem()))
                    || (e.getHotbarButton() >= 0 && isTotem(p.getInventory().getItem(e.getHotbarButton())));
            boolean offhand = e.getSlot() == 40 || e.getClick() == ClickType.SWAP_OFFHAND;
            if (totem && offhand) {
                long ms = now - d.totemPopAt;
                d.totemPopAt = 0;
                quick(d, "autototem", ms, "put a new totem in the off hand " + ms + " ms after the last one popped (a person needs 300+ ms to open the inventory and click)");
            }
        }
        if (d.armorBreakAt > 0 && now - d.armorBreakAt < 1000 && !g.skip(p, d, "autototem")) {
            boolean armour = e.getSlotType() == InventoryType.SlotType.ARMOR || (e.isShiftClick() && isArmour(e.getCurrentItem()));
            if (armour) {
                long ms = now - d.armorBreakAt;
                d.armorBreakAt = 0;
                quick(d, "autototem", ms, "put on new armour " + ms + " ms after a piece broke");
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwapHands(PlayerSwapHandItemsEvent e) {
        PData d = g.data(e.getPlayer());
        if (d == null || d.totemPopAt == 0) return;
        long now = System.currentTimeMillis();
        if (now - d.totemPopAt < 1000 && isTotem(e.getOffHandItem()) && !g.skip(e.getPlayer(), d, "autototem")) {
            long ms = now - d.totemPopAt;
            d.totemPopAt = 0;
            quick(d, "autototem", ms, "swapped a totem into the off hand " + ms + " ms after the last one popped");
        }
    }

    private void quick(PData d, String check, long ms, String text) {
        long max = c(check).getLong("max-ms", 150);
        if (ms > max) {
            g.alerts.debug(d, "&7" + check + " " + ms + " ms (human)");
            return;
        }
        if (d.buffer(check, System.currentTimeMillis()) >= c(check).getInt("buffer", 2)) g.alerts.flag(d, check, text, 1);
        else g.alerts.debug(d, "&e" + text);
    }

    private static boolean isTotem(ItemStack i) {
        return i != null && i.getType() == Material.TOTEM_OF_UNDYING;
    }

    private static boolean isArmour(ItemStack i) {
        if (i == null) return false;
        String n = i.getType().name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    // ================================================================ 1. bait ores (anti X-ray)

    private static String key(String w, int x, int y, int z) {
        return w + ":" + x + ":" + y + ":" + z;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        PData d = g.data(p);
        if (d == null) return;
        String w = b.getWorld().getName();
        // mining a bait, or the block next to one (that's how a tunnel reaches it)
        Bait hit = baits.remove(key(w, b.getX(), b.getY(), b.getZ()));
        if (hit == null) for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Block n = b.getRelative(f);
            Bait x = baits.get(key(w, n.getX(), n.getY(), n.getZ()));
            if (x != null && x.owner().equals(p.getUniqueId())) {
                hit = x;
                baits.remove(key(w, n.getX(), n.getY(), n.getZ()));
                break;
            }
        }
        if (hit != null && hit.owner().equals(p.getUniqueId())) found(p, d, hit, b);
        else if (hit != null) reveal(hit); // someone else's: put the real block back for its owner
        // place a new bait every so often while they mine underground
        if (g.skip(p, d, "baitore") || p.getGameMode() != GameMode.SURVIVAL) return;
        if (!ore(b.getWorld(), b.getY()).isPresent()) return;
        if (++d.baitMined < c("baitore").getInt("every-blocks", 48)) return;
        long mine = baits.values().stream().filter(x -> x.owner().equals(p.getUniqueId())).count();
        if (mine >= c("baitore").getInt("max-per-player", 3)) return;
        d.baitMined = 0;
        Bukkit.getScheduler().runTaskLater(g, () -> placeBait(p), 2L);
    }

    /** What ore a bait should be at this height, or none if it's not a mining height. */
    private static Optional<Material> ore(World w, int y) {
        if (w.getEnvironment() == World.Environment.NETHER) return y >= 8 && y <= 22 ? Optional.of(Material.ANCIENT_DEBRIS) : Optional.empty();
        if (w.getEnvironment() != World.Environment.NORMAL) return Optional.empty();
        if (y < -8 && y > -60) return Optional.of(Material.DEEPSLATE_DIAMOND_ORE);
        if (y >= -8 && y <= 14) return Optional.of(Material.DIAMOND_ORE);
        return Optional.empty();
    }

    private void placeBait(Player p) {
        if (!p.isOnline()) return;
        Location l = p.getLocation();
        World w = l.getWorld();
        Random r = new Random();
        Vector look = l.getDirection().setY(0);
        if (look.lengthSquared() < 1e-6) look = new Vector(1, 0, 0);
        look.normalize();
        for (int attempt = 0; attempt < 30; attempt++) {
            double ang = Math.toRadians(70 + r.nextDouble() * 220); // never ahead of them: 70°-290° off their heading
            double dist = 8 + r.nextDouble() * 6;
            Vector dir = look.clone().rotateAroundY(ang);
            int x = (int) Math.floor(l.getX() + dir.getX() * dist), z = (int) Math.floor(l.getZ() + dir.getZ() * dist);
            int y = l.getBlockY() + r.nextInt(5) - 2;
            Optional<Material> o = ore(w, y);
            if (o.isEmpty() || !w.isChunkLoaded(x >> 4, z >> 4)) continue;
            Block b = w.getBlockAt(x, y, z);
            if (!sealed(b)) continue;
            Bait bait = new Bait(p.getUniqueId(), w.getName(), x, y, z, System.currentTimeMillis(), b.getLocation().distance(l), b.getBlockData());
            baits.put(key(w.getName(), x, y, z), bait);
            p.sendBlockChange(b.getLocation(), o.get().createBlockData());
            PData d = g.data(p);
            if (d != null) g.alerts.debug(d, "&8bait " + o.get().name().toLowerCase(Locale.ROOT) + " at " + x + " " + y + " " + z + " (" + Math.round(dist) + " blocks, off their heading)");
            return;
        }
    }

    /** Stone all round: nothing a normal player could see without X-ray. */
    private static boolean sealed(Block b) {
        if (!stone(b.getType())) return false;
        for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Block n = b.getRelative(f);
            if (!n.getType().isOccluding()) return false;
            for (BlockFace f2 : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST})
                if (!n.getRelative(f2).getType().isOccluding() && !n.getRelative(f2).equals(b)) return false; // two deep
        }
        return true;
    }

    private static boolean stone(Material m) {
        return switch (m) {
            case STONE, DEEPSLATE, TUFF, NETHERRACK, BASALT, BLACKSTONE, ANDESITE, DIORITE, GRANITE -> true;
            default -> false;
        };
    }

    private void found(Player p, PData d, Bait b, Block broken) {
        reveal(b);
        // they must have come for it: their tunnel got a lot closer than where they stood when it was placed
        double now = broken.getLocation().distance(new Location(broken.getWorld(), b.x(), b.y(), b.z()));
        boolean came = b.startDist() - now >= c("baitore").getDouble("min-approach", 5);
        long t = System.currentTimeMillis();
        g.alerts.debug(d, "&ebait reached &7(" + Math.round(b.startDist()) + " -> " + Math.round(now) + " blocks" + (came ? ", tunnelled to it" : ", by chance") + ")");
        if (!came) return;
        d.baitFound.addLast(t);
        while (!d.baitFound.isEmpty() && t - d.baitFound.peekFirst() > c("baitore").getLong("window-minutes", 30) * 60_000L) d.baitFound.pollFirst();
        int need = c("baitore").getInt("found", 2);
        if (d.baitFound.size() >= need)
            g.alerts.flag(d, "baitore", "dug straight to " + d.baitFound.size() + " fake ores that only exist in their own game, sealed in stone and placed behind them (X-ray)", 1);
    }

    private void reveal(Bait b) {
        Player o = Bukkit.getPlayer(b.owner());
        World w = Bukkit.getWorld(b.world());
        if (o != null && w != null && o.getWorld().equals(w)) {
            Block real = w.getBlockAt(b.x(), b.y(), b.z());
            o.sendBlockChange(real.getLocation(), real.getBlockData());
        }
    }

    private void expireBaits(long now) {
        long life = c("baitore").getLong("minutes", 5) * 60_000L;
        for (Iterator<Bait> it = baits.values().iterator(); it.hasNext(); ) {
            Bait b = it.next();
            if (now - b.at() > life || Bukkit.getPlayer(b.owner()) == null) {
                it.remove();
                reveal(b);
            }
        }
    }

    void forget(UUID id) {
        baits.values().removeIf(b -> b.owner().equals(id));
    }

    int baitCount() {
        return baits.size();
    }
}

