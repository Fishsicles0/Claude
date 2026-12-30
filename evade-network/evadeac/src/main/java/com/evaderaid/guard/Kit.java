package com.evaderaid.guard;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.*;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;

import java.util.*;

/**
 * 1.2.0 "EvadeKit pack". EvadeKit (a hack client, checked Dec 15 2026) loads its cheat code into memory from the
 * owner's PC, so nothing on the server can see the client itself: it hides its brand, its mod channels and the usual
 * mod-detection tricks (signs, anvils, translation keys, resource-pack probes). What it can't hide is what its
 * cheats do. Its jar names the cheats it patches in; these checks cover the ones EvadeAC didn't already:
 *  keepsprint    (KeepSprint)        no slow-down after a sprint hit
 *  omnisprint    (BlatantSprint)     sprinting sideways or backwards
 *  noclose       (NoScreenClosing)   still clicking in / closing a container the server already closed
 *  placewhiledig (PlaceWhileBreak)   using or placing while holding a block break (vanilla can't)
 *  webspeed      (WebBounce)         walking at normal speed through cobwebs
 *  fakelag       (NetworkLag)        movement held back then dumped in bursts during fights (alert only)
 *  clientspoof   (BrandMixin)        "vanilla" brand but mod channels (alert only)
 * Everything only alerts; alerts freeze for 5 s like every other check. Nothing bans.
 */
final class Kit implements Listener {
    private final EvadeGuard g;
    private int tick;

    Kit(EvadeGuard g) {
        this.g = g;
        Bukkit.getScheduler().runTaskTimer(g, this::tick, 1L, 1L);
    }

    private org.bukkit.configuration.ConfigurationSection c(String check) {
        return g.section("checks." + check); // 1.6.0: thread-safe copy (read on the network thread)
    }

    private static String f2(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    private void flagLater(PData d, String check, String text) {
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p != null && !g.skip(p, d, check)) g.alerts.flag(d, check, text, 1);
        });
    }

    // ================================================================ network thread

    void receive(PacketReceiveEvent e, PData d, long now) {
        var t = e.getPacketType();
        var cv = e.getUser().getClientVersion();
        if (cv != null && cv != com.github.retrooper.packetevents.protocol.player.ClientVersion.UNKNOWN && !d.peKnown) {
            d.peKnown = true;
            // 1.6.0: set once (was every packet), and versionKnown tells the 1.8-sensitive checks the answer is real
            d.clientVersion = cv.getReleaseName();
            d.legacyClient = cv.isOlderThan(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_9);
            d.pre117 = cv.isOlderThan(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_17);
            d.itemMove = !d.pre117 && cv.isOlderThan(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_21);
            // "native" = same protocol as the server. Newer clients (26.x through ViaBackwards) stay "translated"
            // on purpose: their physics through Via are untested, so the native-only checks stay off for them.
            d.nativeClient = cv == com.github.retrooper.packetevents.PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
            d.midClient = !d.nativeClient && cv.isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_21)
                    && cv.isOlderThan(com.github.retrooper.packetevents.PacketEvents.getAPI().getServerManager().getVersion().toClientVersion());
            d.olderClient = !d.nativeClient && !d.legacyClient && cv.isOlderThan(com.github.retrooper.packetevents.PacketEvents.getAPI().getServerManager().getVersion().toClientVersion());
            d.flyEnds = d.olderClient && cv.isOlderThan(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_21_2);
            d.versionKnown = true;
        }
        missCooldown(e, d, t);
        postOrder(e, d, t, now);
        if (g.pvp != null) g.pvp.receive(e, d, t);
        if (t == PacketType.Play.Client.ENTITY_ACTION) {
            var a = new WrapperPlayClientEntityAction(e).getAction();
            if (a == WrapperPlayClientEntityAction.Action.START_SPRINTING) d.kSprint = true;
            else if (a == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) d.kSprint = false;
        } else if (t == PacketType.Play.Client.INTERACT_ENTITY || t == PacketType.Play.Client.ATTACK) {
            boolean attack = t == PacketType.Play.Client.ATTACK
                    || new WrapperPlayClientInteractEntity(e).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK;
            // keep sprint: the client slows itself to 60% in the same tick it lands a sprint hit, before it moves.
            // Only steady sprinting counts (the last two moves alike) and never right after their own knockback.
            if (attack && d.kSprint && d.kKsArm == 0
                    && d.kLastH >= 0.25 && Math.abs(d.kLastH - d.kPrevH) < 0.04 && now - d.kVelPkt > 400_000_000L
                    && g.sight != null && g.sight.isPlayer(t == PacketType.Play.Client.ATTACK
                            ? new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack(e).getEntityId()
                            : new WrapperPlayClientInteractEntity(e).getEntityId()) // 3.3.0: hitting a mob never slows the hitter on their own screen
                    && charged(d) // 3.0.0: only a charged hit slows a sprinter (real client, 1.9+ cooldown: fair players alerted)
                    && d.nativeClient // 1.4.1: 1.8 clients through ViaRewind kept ~99% (live Dec 16): other physics, not a cheat
                    && g.packetCheck(d, "keepsprint")) d.kKsArm = d.kLastH;
            if (attack) {
                d.ksSince = d.mTick - d.ksResetTick;
                d.ksResetTick = d.mTick;
            }
        } else if (t == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            d.ksResetTick = d.mTick;
        } else if (t == PacketType.Play.Client.CLICK_WINDOW || t == PacketType.Play.Client.CLOSE_WINDOW) {
            int id = t == PacketType.Play.Client.CLICK_WINDOW ? new WrapperPlayClientClickWindow(e).getWindowId() : new WrapperPlayClientCloseWindow(e).getWindowId();
            if (id != 0 && id == d.kWinClosed && id != d.kWinOpen) {
                // vanilla closes the screen the moment the server says so; it never sends this window id again
                long late = (now - d.kWinClosedAt) / 1_000_000L;
                long margin = Math.max(c("noclose").getLong("margin-ms", 500), d.ping * 3L);
                if (late > margin && g.packetCheck(d, "noclose")) {
                    boolean click = t == PacketType.Play.Client.CLICK_WINDOW;
                    if (!click) d.kWinClosed = -1;
                    flagLater(d, "noclose", (click ? "clicked in" : "closed") + " a container " + (late / 100) / 10.0 + " s after the server closed it (screen kept open)");
                }
            }
            if (t == PacketType.Play.Client.CLOSE_WINDOW && id == d.kWinOpen) d.kWinOpen = 0;
        } else if (t == PacketType.Play.Client.PLAYER_DIGGING) {
            var a = new WrapperPlayClientPlayerDigging(e).getAction();
            if (a == DiggingAction.START_DIGGING) {
                d.kDig = true;
                d.kDigAt = System.currentTimeMillis();
                var bp = new WrapperPlayClientPlayerDigging(e).getBlockPosition();
                if (bp != null) d.kDigPos = new int[]{bp.getX(), bp.getY(), bp.getZ()};
            } else if (a == DiggingAction.CANCELLED_DIGGING || a == DiggingAction.FINISHED_DIGGING) d.kDig = false;
        }
    }

    /**
     * 3.0.0: the game only slows a sprinter whose hit was more than 90% charged. On servers with the 1.9+ hit cooldown,
     * fast clicking lands uncharged hits that keep full speed, so those say nothing about Keep Sprint.
     */
    private static boolean charged(PData d) {
        return (d.mTick - d.ksResetTick - 1) * d.attackSpeed / 20.0 > 0.95;
    }

    void send(PacketSendEvent e) {
        var t = e.getPacketType();
        if (t != PacketType.Play.Server.OPEN_WINDOW && t != PacketType.Play.Server.CLOSE_WINDOW && t != PacketType.Play.Server.ENTITY_VELOCITY) return;
        UUID id = e.getUser().getUUID();
        PData d = id == null ? null : g.dataAsync(id);
        if (d == null) return;
        if (t == PacketType.Play.Server.ENTITY_VELOCITY) {
            if (new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity(e).getEntityId() == e.getUser().getEntityId())
                d.kVelPkt = System.nanoTime();
        } else if (t == PacketType.Play.Server.OPEN_WINDOW) {
            int w = new WrapperPlayServerOpenWindow(e).getContainerId();
            d.kWinOpen = w;
            if (w == d.kWinClosed) d.kWinClosed = -1;
        } else {
            int w = new WrapperPlayServerCloseWindow(e).getWindowId();
            if (w != 0) {
                d.kWinClosed = w;
                d.kWinClosedAt = System.nanoTime();
            }
            d.kWinOpen = 0;
        }
    }

    /**
     * 1.3.0 (VER 132 / Poseidon client): a swing that hits nothing (air) puts a 10-tick attack cooldown on every
     * normal 1.21 client: for the next 9 of its ticks it can't swing, hit or start breaking. Auto clickers that
     * click in the air (Poseidon's Left Clicker clears that cooldown on purpose, EvadeKit has MissDelay) break it
     * on every click. Ticks are the client's own (CLIENT_TICK_END), so lag can't fake it.
     */
    private void missCooldown(PacketReceiveEvent e, PData d, com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon t) {
        if (t == PacketType.Play.Client.ANIMATION) {
            if (new WrapperPlayClientAnimation(e).getHand() == com.github.retrooper.packetevents.protocol.player.InteractionHand.MAIN_HAND) {
                d.mSwing = true;
                if (!d.mAttack && !d.mUse) d.airSwings++;
                if (!d.mAttack) d.ksResetTick = d.mTick; // a miss resets the hit cooldown too
                d.mSwingLook = new double[]{d.lastX, d.lastY, d.lastZ, d.lastYaw, d.lastPitch};
            }
        } else if (t == PacketType.Play.Client.ATTACK) d.mAttack = true;
        else if (t == PacketType.Play.Client.INTERACT_ENTITY) {
            if (new WrapperPlayClientInteractEntity(e).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) d.mAttack = true;
            else d.mUse = true;
        } else if (t == PacketType.Play.Client.USE_ITEM || t == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) d.mUse = true;
        else if (t == PacketType.Play.Client.PLAYER_DIGGING) {
            var a = new WrapperPlayClientPlayerDigging(e).getAction();
            if (a == DiggingAction.START_DIGGING || a == DiggingAction.CANCELLED_DIGGING || a == DiggingAction.FINISHED_DIGGING) {
                d.mDigTick = d.mTick;
                if (a == DiggingAction.START_DIGGING) d.mDigStart = true;
            } else d.mUse = true; // drop, swap hands, release use, spear stab: they swing too
        } else if (t == PacketType.Play.Client.CLIENT_TICK_END) {
            boolean swing = d.mSwing, attack = d.mAttack, use = d.mUse, dig = d.mDigStart;
            d.mSwing = d.mAttack = d.mUse = d.mDigStart = false;
            int tick = d.mTick++;
            if ((swing || attack || use || dig) && g.cb("checks.misscooldown.debug", false))
                g.getLogger().info("[miss] " + d.name + " tick " + tick + " swing " + swing + " attack " + attack + " use " + use + " dig " + dig + " kDig " + d.kDig + " sinceMiss " + (tick - d.mMissTick));
            var v = e.getUser().getClientVersion();
            if (v == null || !v.isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_21_2)
                    || !v.isOlderThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_21_11)
                    || !d.mSurvival || d.bedrock || !g.packetCheck(d, "misscooldown")) {
                d.mMissTick = -100;
                return;
            }
            int since = tick - d.mMissTick;
            if (since >= 1 && since <= 9 && (attack || dig || (swing && !use))) {
                // 2.0.0: only if that first swing really hit nothing. A swing at a block the client counts as still
                // being broken sends no dig packet and sets no cooldown, so it looked like an air swing (seen on the
                // real 1.21.11 client in PvP: fair players clicking near the ground). Ray-traced on the main thread.
                double[] look = d.mMissLook;
                String what0 = attack ? "hit" : dig ? "started breaking" : "swung";
                int since0 = since;
                org.bukkit.Bukkit.getScheduler().runTask(g, () -> missViolation(d, look, what0, since0));
            }
            // a swing on its own, with nothing being broken = a swing at the air
            if (swing && !attack && !use && !dig && !d.kDig && tick - d.mDigTick > 10) {
                d.mMissTick = tick;
                d.mMissLook = d.mSwingLook;
            }
        }
    }

    /** Main thread: a swing inside the miss cooldown counts only when the swing that started it looked at no block. */
    private void missViolation(PData d, double[] look, String what, int since) {
        org.bukkit.entity.Player p = org.bukkit.Bukkit.getPlayer(d.id);
        if (p == null) return;
        if (look != null && lookedAtSomething(p, look)) return;
        {
            {
                long wall = System.currentTimeMillis();
                synchronized (d.mViol) {
                    d.mViol.addLast(wall);
                    while (!d.mViol.isEmpty() && wall - d.mViol.peekFirst() > 10_000) d.mViol.pollFirst();
                    if (d.mViol.size() >= c("misscooldown").getInt("buffer", 4)) {
                        int n = d.mViol.size();
                        d.mViol.clear();
                        g.alerts.flag(d, "misscooldown", what + " " + since + " ticks after a swing at the air (" + n
                                + " times in 10 s). The game blocks attacks for 10 ticks after a miss; auto clickers skip that", 1);
                    }
                }
            }
        }
    }

    private static boolean lookedAtSomething(org.bukkit.entity.Player p, double[] l) {
        double range = Motion.attr(p, org.bukkit.attribute.Attribute.BLOCK_INTERACTION_RANGE, 4.5) + 0.5;
        org.bukkit.util.Vector eye = new org.bukkit.util.Vector(l[0], l[1] + (p.isSneaking() ? 1.27 : 1.62), l[2]);
        for (double dyaw : new double[]{0}) {
            double yaw = Math.toRadians(l[3] + dyaw), pitch = Math.toRadians(l[4]);
            org.bukkit.util.Vector dir = new org.bukkit.util.Vector(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
            // blocks, and other entities the crosshair could have been on
            if (p.getWorld().rayTraceBlocks(eye.toLocation(p.getWorld()), dir, range, org.bukkit.FluidCollisionMode.NEVER, false) != null) return true;
            double er = Motion.attr(p, org.bukkit.attribute.Attribute.ENTITY_INTERACTION_RANGE, 3.0) + 0.1;
            if (p.getWorld().rayTraceEntities(eye.toLocation(p.getWorld()), dir, er, 0.05, en -> en != p) != null) return true;
        }
        return false;
    }

    /**
     * 1.3.1 kill aura order: a normal 1.21 client reads mouse clicks at the start of its tick, so its attack packet
     * always comes BEFORE that tick's movement packet. Kill auras rotate to the target in the movement packet and
     * attack after it ("post"), so the attack lands after the movement packet in the same client tick.
     */
    private void postOrder(PacketReceiveEvent e, PData d, com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon t, long now) {
        var v = e.getUser().getClientVersion();
        boolean legacy = v != null && v.isOlderThan(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_9);
        if (WrapperPlayClientPlayerFlying.isFlying(t)) {
            d.pFlying = true;
            if (legacy) {
                // 1.8 clients send a movement packet every tick. An attack that came right after the last one,
                // followed by a normal tick gap, was sent after that tick's movement: a kill aura rotating first.
                if (d.pLegacyPending) {
                    d.pLegacyPending = false;
                    if (now - d.pLastFly > 40_000_000L && g.packetCheck(d, "killaura")) postViolation(d, "1.8 client");
                }
                d.pLastFly = now;
            }
        } else if (t == PacketType.Play.Client.TELEPORT_CONFIRM || t == PacketType.Play.Client.VEHICLE_MOVE) {
            d.pTeleport = true;
            d.pLegacyPending = false;
        } else if (t == PacketType.Play.Client.CLIENT_TICK_END) {
            d.pFlying = false;
            d.pTeleport = false;
            d.pSprintPkt = false;
        } else if (t == PacketType.Play.Client.ENTITY_ACTION) {
            var a = new WrapperPlayClientEntityAction(e).getAction();
            if (a == WrapperPlayClientEntityAction.Action.START_SPRINTING || a == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) d.pSprintPkt = true;
        } else if (t == PacketType.Play.Client.ATTACK || (t == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(e).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK)) {
            if (d.bedrock || d.inVehicle) return;
            if (legacy) {
                if (now - d.pLastFly < 10_000_000L) {
                    d.pLegacyPending = true;
                    // once the pattern is proven (2+ in 30 s), the next post-movement hits are dropped as they come
                    int seen;
                    synchronized (d.pViol) { seen = d.pViol.size(); }
                    if ((seen >= 2 || System.currentTimeMillis() < d.pProvenUntil) && c("killaura").getBoolean("cancel", true) && g.packetCheck(d, "killaura")) e.setCancelled(true);
                }
                return;
            }
            // 1.4.3 superkb: the game sends its sprint change with the movement, AFTER that tick's attack. A sprint
            // packet and then a hit in the same tick = Super Knockback / packet W-tap (extra knockback on every hit).
            // Native 1.21.11 clients only (translated clients can be reordered by ViaVersion).
            if (d.pSprintPkt && d.nativeClient && !d.pTeleport && g.packetCheck(d, "superkb")) {
                if (c("superkb").getBoolean("cancel", false)) e.setCancelled(true);
                long wall = System.currentTimeMillis();
                synchronized (d.sViol) {
                    d.sViol.addLast(wall);
                    while (!d.sViol.isEmpty() && wall - d.sViol.peekFirst() > 30_000) d.sViol.pollFirst();
                    if (d.sViol.size() >= c("superkb").getInt("buffer", 3)) {
                        int n = d.sViol.size();
                        d.sViol.clear();
                        flagLater(d, "superkb", "sent a sprint packet before the hit in the same tick, " + n
                                + " times in 30 s (Super Knockback / packet W-tap; the game sends sprint changes after the hit)");
                    }
                }
            }
            if (!d.pFlying || d.pTeleport) return;
            if (v == null || !v.isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_21_2) || !g.packetCheck(d, "killaura")) return;
            // the game can never send this order, so the hit itself is dropped before it lands
            if (c("killaura").getBoolean("cancel", true)) e.setCancelled(true);
            postViolation(d, "hit blocked");
        }
    }

    private void postViolation(PData d, String how) {
        long wall = System.currentTimeMillis();
        synchronized (d.pViol) {
            d.pViol.addLast(wall);
            while (!d.pViol.isEmpty() && wall - d.pViol.peekFirst() > 30_000) d.pViol.pollFirst();
            if (d.pViol.size() >= c("killaura").getInt("buffer", 3)) {
                int n = d.pViol.size();
                d.pViol.clear();
                d.pProvenUntil = wall + 60_000;
                flagLater(d, "killaura", "attacked after its own movement packet in the same tick, " + n
                        + " times in 30 s (" + how + "; the game always attacks first, kill auras rotate then hit)");
            }
        }
    }

    /** Every movement packet with a position. */
    void moved(PData d, double dx, double dy, double dz) {
        double h = Math.hypot(dx, dz);
        double arm = d.kKsArm;
        if (arm > 0) {
            d.kKsArm = 0;
            // a jump in the hit tick adds sprint-jump speed on top, so those don't count
            if (dy < 0.3 && dy > -0.6 && h < 1.5) {
                double ratio = h / arm;
                synchronized (d.kSprintHits) {
                    d.kSprintHits.addLast(new double[]{ratio});
                    while (d.kSprintHits.size() > 8) d.kSprintHits.pollFirst();
                    int kept = 0;
                    for (double[] r : d.kSprintHits) if (r[0] >= c("keepsprint").getDouble("ratio", 0.92)) kept++;
                    if (d.kSprintHits.size() >= 6 && kept >= c("keepsprint").getInt("hits", 5)) {
                        int n = d.kSprintHits.size();
                        d.kSprintHits.clear();
                        flagLater(d, "keepsprint", "kept " + Math.round(ratio * 100) + "% of their speed after sprint hits (" + kept + " of " + n
                                + "; the game always slows to about 60-75%)");
                    }
                }
                { String t = "&7sprint hit: speed after/before " + f2(ratio); Bukkit.getScheduler().runTask(g, () -> g.alerts.debug(d, t)); }
            }
        }
        d.kPrevH = d.kLastH;
        d.kLastH = h;
    }

    /** Time between two movement packets (network thread). Fake lag holds them back, then lets them all go at once. */
    void gap(PData d, double ms, long now) {
        if (!g.packetCheck(d, "fakelag")) return;
        long wall = System.currentTimeMillis();
        if (wall > d.fightUntil) {
            d.kBurstStart = 0;
            return;
        }
        if (ms >= c("fakelag").getDouble("gap-ms", 250)) {
            d.kBurstStart = now;
            d.kBurstCount = 0;
            d.kBurstLast = (long) ms;
            return;
        }
        if (d.kBurstStart == 0) return;
        if (ms < 4) {
            d.kBurstCount++;
            return;
        }
        int count = d.kBurstCount;
        long held = d.kBurstLast;
        d.kBurstStart = 0;
        if (count < c("fakelag").getInt("burst", 4)) return;
        synchronized (d.kBursts) {
            d.kBursts.addLast(wall);
            while (!d.kBursts.isEmpty() && wall - d.kBursts.peekFirst() > 30_000) d.kBursts.pollFirst();
            if (d.kBursts.size() >= c("fakelag").getInt("bursts", 4) && d.ping < c("fakelag").getInt("max-ping", 180)) {
                int n = d.kBursts.size();
                d.kBursts.clear();
                flagLater(d, "fakelag", n + " times in a fight, movement stopped for " + held + "+ ms and then " + (count + 1)
                        + " moves arrived at once (fake lag / blink), ping " + d.ping + " ms");
            }
        }
    }

    // ================================================================ main thread

    private void tick() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = g.data(p);
            if (d == null) continue;
            d.mSurvival = p.getGameMode() == GameMode.SURVIVAL;
            d.attackSpeed = Motion.attr(p, org.bukkit.attribute.Attribute.ATTACK_SPEED, 4);
            omni(p, d);
            randomLure(p, d);
            web(p, d);
            if (!d.kBrandChecked && System.currentTimeMillis() - d.joinAt > 6000) {
                d.kBrandChecked = true;
                brand(p, d);
            }
        }
    }

    /**
     * 1.3.0: Poseidon's aim assist is "humanised" (mouse-step rounding, wobble, pauses), so its aim stats can look
     * normal and it may never become a suspect. So every fighter also gets a lure test now and then, timed for a
     * moment when no real player is close in front of them (a sticky aim assist then grabs the lure).
     */
    private void randomLure(Player p, PData d) {
        if (g.ghost == null || tick % 10 != 0) return;
        long now = System.currentTimeMillis();
        long every = c("aimassist").getLong("random-lure-seconds", 40) * 1000L;
        if (every <= 0 || now > d.fightUntil || now - d.randomLureAt < every || now - d.lureAt < 8000 || g.skip(p, d, "aimassist")) return;
        Location eye = p.getEyeLocation();
        org.bukkit.util.Vector look = eye.getDirection();
        for (Player o : p.getWorld().getPlayers()) {
            if (o == p || o.getGameMode() == GameMode.SPECTATOR) continue;
            org.bukkit.util.Vector to = o.getLocation().add(0, 1.0, 0).toVector().subtract(eye.toVector());
            if (to.length() < 4.6 && Math.toDegrees(look.angle(to)) < 50) return; // they're on someone; try again soon
        }
        d.randomLureAt = now;
        d.lureAt = now;
        if (g.ghost.lure(p, c("aimassist").getLong("lure-ms", 2500)) != null) {
            d.aimWhy = "routine lure test for fighters";
            g.alerts.debug(d, "&6routine lure test sent");
        }
    }

    private boolean moving(Player p, PData d, long now) {
        return now - d.velocityAt > 1500 && now - d.teleportAt > 1500 && now - d.respawnAt > 2000 && !p.isInsideVehicle()
                && !p.isGliding() && !p.isSwimming() && !p.isRiptiding() && !p.isFlying();
    }

    /** Sprinting needs the forward key. Sprinting while the body moves sideways or backwards is omni sprint. */
    private void omni(Player p, PData d) {
        long now = System.currentTimeMillis();
        Location l = p.getLocation();
        Location last = d.kWebLast; // shared "last tick" position (set in web())
        if (last == null || !last.getWorld().equals(l.getWorld()) || !p.isSprinting() || g.motion != null && g.motion.sprintDoubt(p.getUniqueId()) || g.skip(p, d, "omnisprint") || !moving(p, d, now)) {
            d.kOmni = Math.max(0, d.kOmni - 1);
            return;
        }
        double dx = l.getX() - last.getX(), dz = l.getZ() - last.getZ();
        double h = Math.hypot(dx, dz);
        if (h < 0.15 || h > 1.5) return;
        Block below = l.getBlock().getRelative(BlockFace.DOWN);
        if (below.getType().name().contains("ICE")) return; // sliding on ice keeps going while you turn
        double moveYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double diff = Math.abs(((moveYaw - l.getYaw()) % 360 + 540) % 360 - 180);
        if (diff >= c("omnisprint").getDouble("angle", 110)) d.kOmni++;
        else d.kOmni = Math.max(0, d.kOmni - 2);
        if (tick % 10 == 0 && d.kOmni > 0) g.alerts.debug(d, "&7sprinting " + Math.round(diff) + "° away from where they look (" + d.kOmni + ")");
        if (d.kOmni >= c("omnisprint").getInt("ticks", 10)) {
            d.kOmni = 0;
            g.alerts.flag(d, "omnisprint", "sprinted " + Math.round(diff) + "° away from where they were looking (sideways/backwards)", 1);
        }
    }

    /** Cobwebs cut speed to a quarter. Walking through them at normal speed is "web bounce" / no-web. */
    private void web(Player p, PData d) {
        Location l = p.getLocation();
        Location last = d.kWebLast;
        d.kWebLast = l;
        long now = System.currentTimeMillis();
        boolean inWeb = l.getBlock().getType() == Material.COBWEB || l.clone().add(0, 1, 0).getBlock().getType() == Material.COBWEB;
        if (!inWeb || last == null || !last.getWorld().equals(l.getWorld()) || g.skip(p, d, "webspeed") || !moving(p, d, now)) {
            d.kWeb.clear();
            return;
        }
        d.kWeb.addLast(new double[]{Math.hypot(l.getX() - last.getX(), l.getZ() - last.getZ())});
        while (d.kWeb.size() > 10) d.kWeb.pollFirst();
        if (d.kWeb.size() < 10) return;
        double sum = 0;
        for (double[] v : d.kWeb) sum += v[0];
        double avg = sum / d.kWeb.size();
        if (avg > c("webspeed").getDouble("max-speed", 0.14)) {
            d.kWeb.clear();
            g.alerts.flag(d, "webspeed", "moved " + f2(avg * 20) + " blocks/s through cobwebs (the game allows about 1)", 1);
        }
    }

    /** Vanilla can't use or place anything while it holds a block break (its use key is ignored then). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || !d.kDig || d.bedrock || p.getGameMode() == GameMode.CREATIVE) return;
        long held = System.currentTimeMillis() - d.kDigAt;
        if (held < 150 || g.skip(p, d, "placewhiledig")) return;
        // 1.8.1: when the client broke the block at once on its side but the server didn't (Haste/Efficiency rounding,
        // ViaRewind), the client never sends "stop digging", so we kept thinking it was still digging. A client that
        // really holds a break keeps its crosshair on that block, so only count it while it still looks at it.
        int[] dp = d.kDigPos;
        Block aim = p.getTargetBlockExact(6);
        if (dp == null || aim == null || aim.getX() != dp[0] || aim.getY() != dp[1] || aim.getZ() != dp[2] || aim.getType().isAir()) return;
        if (d.buffer("placewhiledig", System.currentTimeMillis()) >= c("placewhiledig").getInt("buffer", 3)) {
            d.resetBuffer("placewhiledig");
            g.alerts.flag(d, "placewhiledig", (e.getAction() == Action.RIGHT_CLICK_BLOCK ? "placed/used on a block" : "used an item")
                    + " while still breaking a block for " + held + " ms (the game blocks that)", 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDamageBlock(BlockDamageEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null && e.getInstaBreak()) d.kDig = false; // broke at once: the client isn't holding a break
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAbort(BlockDamageAbortEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null) d.kDig = false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(BlockBreakEvent e) {
        PData d = g.data(e.getPlayer());
        if (d != null) d.kDig = false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onReset(PlayerTeleportEvent e) {
        reset(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGameMode(PlayerGameModeChangeEvent e) {
        reset(e.getPlayer());
    }

    private void reset(Player p) {
        PData d = g.data(p);
        if (d != null) d.kDig = false;
    }

    /** EvadeKit (and other hacks) say "vanilla". Fabric still registers its own mod channels. Alert only. */
    private void brand(Player p, PData d) {
        if (g.skip(p, d, "clientspoof")) return;
        String brand = p.getClientBrandName();
        if (brand == null) return;
        Set<String> channels = p.getListeningPluginChannels();
        List<String> mods = new ArrayList<>();
        // 1.4.2: ignore channels that the server's own proxies/translators register for the player (live Dec 16:
        // every real player through ViaVersion showed "vv:server_details" while their own client was vanilla)
        List<String> ignore = c("clientspoof").getStringList("ignore-channels");
        if (ignore.isEmpty()) ignore = List.of("minecraft:", "bungeecord:", "velocity:", "vv:", "viaversion:", "viarewind:", "viabackwards:", "floodgate:", "geyser:");
        outer:
        for (String ch : channels) {
            for (String pre : ignore) if (ch.startsWith(pre)) continue outer;
            mods.add(ch);
        }
        g.alerts.debug(d, "&7client brand &f" + brand + "&7, " + channels.size() + " channels");
        if (brand.equalsIgnoreCase("vanilla") && !mods.isEmpty()) {
            g.alerts.flag(d, "clientspoof", "client says \"vanilla\" but registered mod channels: "
                    + String.join(", ", mods.subList(0, Math.min(4, mods.size()))) + (mods.size() > 4 ? " +" + (mods.size() - 4) : ""), 1);
        }
    }

    /** For /guard info and the player page. */
    static String client(Player p) {
        String b = p.getClientBrandName();
        return (b == null ? "unknown" : b) + ", " + p.getListeningPluginChannels().size() + " channels";
    }
}



