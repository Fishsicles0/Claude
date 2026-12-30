package com.evaderaid.guard;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAnimation;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.8.0 protocol rules, our own versions of ideas studied in Grim, aGrim, Hawk, Arc, Arctic and TruthfulAC (no code
 * copied). All of them read packets on the network thread, in the order the client sent them, and only alert:
 * <ul>
 *   <li><b>noswing</b>: an attack with no arm swing in the same client tick.</li>
 *   <li><b>badpackets</b> (more reasons): hitting yourself, a hotbar slot out of range, the same slot twice, the same
 *   sprint state twice, a block-click cursor outside the block, our pings answered out of order.</li>
 *   <li><b>aimdup</b>: a rotation packet that doesn't rotate. The game only sends one when the look changed.</li>
 *   <li><b>aimwrap</b>: the yaw jumps by a full turn in one tick (cheats that "normalise" the yaw to -180..180).</li>
 *   <li><b>blockaim</b>: placing on or breaking a block the player wasn't looking at (scaffold, ghost hand, nuker).</li>
 *   <li><b>aimgrid</b>: aim that follows the mouse's sensitivity steps outside fights but leaves them in fights.
 *   That is something only software turning the head in fights does (aim assist).</li>
 * </ul>
 * Rules that rely on vanilla packet order only run for native clients (same version as the server), because
 * ViaVersion/ViaRewind rewrite packets for other versions. Bedrock players skip all of them.
 */
final class Proto {
    private final EvadeGuard g;
    private final Map<UUID, S> state = new ConcurrentHashMap<>();

    Proto(EvadeGuard g) {
        this.g = g;
    }

    /** Per-player state. Only the player's own network thread touches it. */
    static final class S {
        // no swing
        boolean swungSinceFly, swingBanked;
        int atkPending; // tick boundaries left for the swing that goes with a hit
        long lookExemptUntil;
        boolean tickEnds; // 1.21.2+ clients end each tick with a packet
        // bad packets
        int lastSlot = -1;
        int sprint = -1; // -1 unknown, 0 off, 1 on
        int lastPong = -1;
        // look
        boolean hasRot;
        float yaw, pitch, lastDYaw;
        double x, y, z;
        boolean hasPos;
        int sinceTeleport = 99;
        // block aim
        double[] pendingBlock; // bx, by, bz, eyeX, eyeY, eyeZ, yaw, pitch, kind(0 place, 1 break)
        // aim grid
        final double[] base = new double[48];
        int baseN, baseFill;
        double step; // the mouse step learnt outside fights (0 = not known yet)
        double baseOff = 1;
        final double[] fight = new double[40];
        int fightN, fightFill;
        // buffers (wall clock ms of recent violations)
        final Map<String, ArrayDeque<Long>> viol = new ConcurrentHashMap<>();
    }

    S s(PData d) {
        return state.computeIfAbsent(d.id, k -> new S());
    }

    /** 3.1.0: a packet still on its way when somebody leaves makes their entry again; those are cleared now and then. */
    void prune(java.util.function.Predicate<UUID> gone) {
        state.keySet().removeIf(gone);
    }

    void quit(UUID id) {
        state.remove(id);
    }

    // ================================================================ receive

    void receive(PacketReceiveEvent e, PData d) {
        if (d.bedrock) return;
        S s = s(d);
        var t = e.getPacketType();
        if (t == PacketType.Play.Client.ANIMATION) {
            if (new WrapperPlayClientAnimation(e).getHand() == InteractionHand.MAIN_HAND) {
                if (s.atkPending > 0) s.atkPending = 0; // the swing that goes with the hit just sent
                else s.swingBanked = true;              // a swing that a hit can still follow
                s.swungSinceFly = true;
            }
            return;
        }
        if (t == PacketType.Play.Client.ATTACK) {
            attack(e, d, s, new WrapperPlayClientAttack(e).getEntityId());
            return;
        }
        if (t == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity w = new WrapperPlayClientInteractEntity(e);
            if (w.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) attack(e, d, s, w.getEntityId());
            else if (w.getEntityId() == e.getUser().getEntityId()) bad(d, "interacted with themselves");
            return;
        }
        if (WrapperPlayClientPlayerFlying.isFlying(t)) {
            flying(d, s, new WrapperPlayClientPlayerFlying(e));
            return;
        }
        if (t == PacketType.Play.Client.CLIENT_TICK_END) {
            s.tickEnds = true;
            tickEnd(d, s);
            return;
        }
        if (t == PacketType.Play.Client.TELEPORT_CONFIRM) {
            s.sinceTeleport = 0;
            s.pendingBlock = null;
            return;
        }
        if (t == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            int slot = new WrapperPlayClientHeldItemChange(e).getSlot();
            if (slot < 0 || slot > 8) bad(d, "picked hotbar slot " + slot + " (there are 9, 0 to 8)");
            else if (d.nativeClient && slot == s.lastSlot) strike(d, "badpackets", 2, 60_000, "picked the hotbar slot they were already holding (" + (slot + 1) + ") twice; the game only sends a change");
            s.lastSlot = slot;
            return;
        }
        if (t == PacketType.Play.Client.ENTITY_ACTION) {
            var a = new WrapperPlayClientEntityAction(e).getAction();
            if (a == WrapperPlayClientEntityAction.Action.START_SPRINTING || a == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
                int now = a == WrapperPlayClientEntityAction.Action.START_SPRINTING ? 1 : 0;
                if (d.nativeClient && s.sprint == now)
                    strike(d, "badpackets", 2, 60_000, "sent \"" + (now == 1 ? "start" : "stop") + " sprinting\" twice in a row; the game only sends a change");
                s.sprint = now;
            }
            return;
        }
        if (t == PacketType.Play.Client.CLIENT_STATUS) {
            if (new WrapperPlayClientClientStatus(e).getAction() == WrapperPlayClientClientStatus.Action.PERFORM_RESPAWN) { reset(s); d.respawnPacketAt = System.currentTimeMillis(); }
            return;
        }
        if (t == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            WrapperPlayClientPlayerBlockPlacement w = new WrapperPlayClientPlayerBlockPlacement(e);
            if (w.getFace() == BlockFace.OTHER || w.getBlockPosition() == null) return; // using an item in the air
            var c = w.getCursorPosition();
            if (d.nativeClient && c != null && (out(c.getX()) || out(c.getY()) || out(c.getZ())))
                bad(d, String.format(Locale.ROOT, "clicked a block at %.2f %.2f %.2f inside it (the game sends 0 to 1)", c.getX(), c.getY(), c.getZ()));
            var b = w.getBlockPosition();
            armBlock(d, s, b.getX(), b.getY(), b.getZ(), 0);
            return;
        }
        if (t == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging w = new WrapperPlayClientPlayerDigging(e);
            if (w.getAction() == DiggingAction.START_DIGGING && w.getBlockPosition() != null) {
                var b = w.getBlockPosition();
                armBlock(d, s, b.getX(), b.getY(), b.getZ(), 1);
            }
        }
    }

    private static boolean out(float v) {
        return Float.isNaN(v) || v < -0.001f || v > 1.001f;
    }

    private void reset(S s) {
        s.sprint = -1;
        s.lastSlot = -1;
        s.sinceTeleport = 0;
        s.pendingBlock = null;
        s.atkPending = 0;
    }

    // ================================================================ send

    /** Respawns and world changes reset what the client thinks it is doing (sprint off, a fresh look). */
    void send(PacketSendEvent e) {
        var t = e.getPacketType();
        if (t != PacketType.Play.Server.RESPAWN && t != PacketType.Play.Server.PLAYER_POSITION_AND_LOOK && t != PacketType.Play.Server.JOIN_GAME
                && t != PacketType.Play.Server.HELD_ITEM_CHANGE && t != PacketType.Play.Server.PLAYER_ROTATION) return;
        UUID id = e.getUser().getUUID();
        if (id == null) return;
        S s = state.get(id);
        if (s == null) return;
        if (t != PacketType.Play.Server.HELD_ITEM_CHANGE) {
            // the server set their look: it lands a ping later, so every look until then may jump (no confirm for rotation packets)
            PData d = g.dataAsync(id);
            s.lookExemptUntil = System.currentTimeMillis() + 2L * (d == null ? 200 : Math.max(50, d.ping)) + 300;
        }
        if (t == PacketType.Play.Server.HELD_ITEM_CHANGE) {
            // a plugin moved their hotbar selection: the client says that slot back once, which is no repeat (3.1.0)
            s.lastSlot = -1;
        } else if (t == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK || t == PacketType.Play.Server.PLAYER_ROTATION) {
            s.sinceTeleport = 0;
            s.pendingBlock = null;
            if (g.sight != null && t == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK) { PData pd = g.dataAsync(id); if (pd != null) g.sight.teleported(pd); }
        } else reset(s);
    }

    /** Our own pings (knockback timing) must be answered in the order we sent them. */
    void pong(PData d, int pid) {
        if (d.bedrock) return;
        S s = s(d);
        int last = s.lastPong;
        s.lastPong = pid;
        if (last < 0) return;
        int diff = pid - last;
        if (diff < 0 && diff > -3000) // 4000 ids that wrap around: a big jump back is the wrap, not a reorder
            strike(d, "badpackets", 2, 60_000, "answered the server's pings out of order (" + (pid - PacketHook.PING_BASE) + " before " + (last - PacketHook.PING_BASE) + "); the game answers them in order");
    }

    // ================================================================ attacks

    private void attack(PacketReceiveEvent e, PData d, S s, int target) {
        if (target == e.getUser().getEntityId()) {
            bad(d, "attacked themselves");
            return;
        }
        if (g.sight != null) g.sight.attack(d, target);
        if (!d.versionKnown) return;
        // Either order counts (1.8 swings first, 1.9+ hits first; ViaRewind can move a 1.8 swing behind the hit),
        // as Grim does. Translated clients get one extra tick boundary for the swing to arrive.
        if (s.swingBanked) s.swingBanked = false;
        else s.atkPending = d.nativeClient ? 1 : 2;
    }

    private void tickEnd(PData d, S s) {
        if (g.sight != null) g.sight.tickPacket(d);
        if (s.atkPending > 0 && --s.atkPending == 0)
            strike(d, "noswing", g.ci("checks.noswing.buffer", 3), 60_000, "hit without swinging their arm (the game swings with every hit)");
    }

    // ================================================================ movement packets

    private void flying(PData d, S s, WrapperPlayClientPlayerFlying f) {
        if (!s.tickEnds) tickEnd(d, s); // clients before 1.21.2 have no tick-end packet: the movement packet ends the tick
        s.swungSinceFly = false;
        s.swingBanked = false;
        var l = f.getLocation();
        boolean rot = f.hasRotationChanged(), pos = f.hasPositionChanged();
        if (s.sinceTeleport < 99) s.sinceTeleport++;
        if (rot) {
            float yaw = l.getYaw(), pitch = l.getPitch();
            if (s.hasRot) look(d, s, yaw, pitch, pos, pos && s.hasPos && l.getX() == s.x && l.getY() == s.y && l.getZ() == s.z);
            s.yaw = yaw;
            s.pitch = pitch;
            s.hasRot = true;
        }
        if (s.pendingBlock != null) {
            double[] b = s.pendingBlock;
            s.pendingBlock = null;
            judgeBlock(d, b, s.yaw, s.pitch);
        }
        if (pos) {
            s.x = l.getX();
            s.y = l.getY();
            s.z = l.getZ();
            s.hasPos = true;
        }
        if (g.sight != null) g.sight.fly(d, pos, l.getX(), l.getY(), l.getZ(), rot, l.getYaw(), l.getPitch());
    }

    private void look(PData d, S s, float yaw, float pitch, boolean pos, boolean samePos) {
        float dy = yaw - s.yaw, dp = pitch - s.pitch;
        boolean fresh = s.sinceTeleport <= 2 || d.inVehicle || System.currentTimeMillis() < s.lookExemptUntil;
        // aim dup: a rotation packet with no rotation. A full duplicate (same place too) is the 1.17+ use-item resend.
        if (dy == 0 && dp == 0 && !fresh && !samePos && d.nativeClient && g.packetCheck(d, "aimdup"))
            strike(d, "aimdup", g.ci("checks.aimdup.buffer", 3), 60_000, "sent a look packet without turning (" + (pos ? "with a move" : "look only") + "); the game only sends one when the look changes");
        // aim wrap: the game never wraps the yaw, so a full-turn jump between two calm ticks is a cheat resetting it
        if (!fresh && Math.abs(s.yaw) < 360 && Math.abs(dy) > 320 && Math.abs(s.lastDYaw) < 30 && g.packetCheck(d, "aimwrap"))
            strike(d, "aimwrap", g.ci("checks.aimwrap.buffer", 1), 60_000, String.format(Locale.ROOT, "yaw jumped %.0f° in one tick (%.0f to %.0f); a mouse turn never wraps around like that", dy, s.yaw, yaw));
        s.lastDYaw = dy;
        if (!fresh) grid(d, s, Math.abs(dp), pitch);
    }

    // ================================================================ block aim

    private void armBlock(PData d, S s, int bx, int by, int bz, int kind) {
        if (!s.hasPos || !s.hasRot || s.sinceTeleport <= 2 || d.inVehicle) return;
        s.pendingBlock = new double[]{bx, by, bz, s.x, s.y, s.z, s.yaw, s.pitch, kind};
    }

    /**
     * The block must be in sight with the look before the click, after it, or anywhere between the two. Judged on the
     * main thread a tick later, against the block's real shape (fences and walls are 1.5 tall) and the player's pose.
     */
    private void judgeBlock(PData d, double[] b, float yawAfter, float pitchAfter) {
        if (!g.packetCheck(d, "blockaim")) return;
        double cx = b[3], cy = b[4], cz = b[5];
        double dx = b[0] + 0.5 - cx, dz = b[2] + 0.5 - cz;
        if (dx * dx + dz * dz > 64) return; // far blocks are blockreach's job
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p == null || g.skip(p, d, "blockaim")) return;
            double grow = g.cd("checks.blockaim.grow", 0.15);
            org.bukkit.block.Block blk = p.getWorld().getBlockAt((int) b[0], (int) b[1], (int) b[2]);
            org.bukkit.util.BoundingBox box = blk.getBoundingBox();
            if (box.getVolume() < 1e-6) box = new org.bukkit.util.BoundingBox(b[0], b[1], b[2], b[0] + 1, b[1] + 1, b[2] + 1); // broken already
            box = box.clone().expand(grow);
            var pose = p.getPose();
            // 2.0.0: every eye height, always. The pose is read a tick later on the main thread, and a real client that
            // was swimming (eye 0.4) a moment before still broke blocks under water with a standing pose read here.
            double[] eyes = {1.62, 1.54, 1.27, 0.4};
            float y0 = (float) b[6], p0 = (float) b[7];
            float dyaw = wrap(yawAfter - y0), dpitch = pitchAfter - p0;
            for (int i = 0; i <= 8; i++) {
                double f = i / 8.0;
                double yaw = Math.toRadians(y0 + dyaw * f), pitch = Math.toRadians(p0 + dpitch * f);
                double vx = -Math.sin(yaw) * Math.cos(pitch), vy = -Math.sin(pitch), vz = Math.cos(yaw) * Math.cos(pitch);
                for (double eye : eyes)
                    if (hits(cx, cy + eye, cz, vx, vy, vz, 6.0, box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ())) return;
            }
            boolean place = b[8] == 0;
            strike(d, "blockaim", g.ci("checks.blockaim.buffer", 3), 30_000, String.format(Locale.ROOT,
                    "%s a block they weren't looking at (%s at %d %d %d; no look between the tick before and after points at it)",
                    place ? "clicked/placed on" : "started breaking", blk.getType().name().toLowerCase(Locale.ROOT), (int) b[0], (int) b[1], (int) b[2]));
        });
    }

    private static float wrap(float a) {
        a %= 360f;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    /** Ray against box (slab method). */
    private static boolean hits(double ox, double oy, double oz, double vx, double vy, double vz, double len,
                                double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double t0 = 0, t1 = len;
        double[] o = {ox, oy, oz}, v = {vx, vy, vz}, lo = {minX, minY, minZ}, hi = {maxX, maxY, maxZ};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(v[a]) < 1e-9) {
                if (o[a] < lo[a] || o[a] > hi[a]) return false;
                continue;
            }
            double ta = (lo[a] - o[a]) / v[a], tb = (hi[a] - o[a]) / v[a];
            if (ta > tb) {
                double x = ta;
                ta = tb;
                tb = x;
            }
            t0 = Math.max(t0, ta);
            t1 = Math.min(t1, tb);
            if (t0 > t1) return false;
        }
        return true;
    }

    // ================================================================ aim grid

    /** Smallest mouse step the game allows (sensitivity 0%): (0*0.6+0.2)^3 * 8 * 0.15. */
    private static final double MIN_STEP = 0.2 * 0.2 * 0.2 * 8 * 0.15;
    /** Biggest (the slider's top, shown as 200%, is 1.0). 3.3.0: was taken as 2.0, so somebody who only made big even turns could seem to have a 2 degree mouse step. */
    private static final double MAX_STEP = Math.pow(0.6 + 0.2, 3) * 8 * 0.15;

    private void grid(PData d, S s, double adp, float pitch) {
        if (adp < 0.0005 || adp > 12 || Math.abs(pitch) > 85) return;
        boolean fighting = System.currentTimeMillis() < d.fightUntil;
        if (!fighting) {
            s.base[s.baseN] = adp;
            s.baseN = (s.baseN + 1) % s.base.length;
            if (s.baseFill < s.base.length) s.baseFill++;
            if (s.baseFill == s.base.length && s.baseN % 8 == 0) learn(s);
            return;
        }
        if (s.step <= 0 || s.baseOff > 0.15) return; // no clean mouse grid known (cinematic camera, zoom mods, new player)
        s.fight[s.fightN] = adp;
        s.fightN = (s.fightN + 1) % s.fight.length;
        if (s.fightFill < s.fight.length) s.fightFill++;
        if (s.fightFill < s.fight.length || s.fightN != 0) return;
        double off = offGrid(s.fight, s.fight.length, s.step);
        s.fightFill = 0;
        if (g.cb("checks.aimgrid.debug", false)) g.getLogger().info(String.format(Locale.ROOT, "aimgrid %s: fight off-grid %.2f, step %.4f, outside off-grid %.2f", d.name, off, s.step, s.baseOff));
        if (!g.packetCheck(d, "aimgrid")) return;
        double max = g.cd("checks.aimgrid.fight-off-grid", 0.6);
        if (off >= max) {
            // 3.4.3: a fight that keeps cleanly to other steps is somebody who changed their mouse sensitivity, not a hack
            double[] other = steps(s.fight);
            if (other[0] > 0 && other[1] <= 0.15) {
                s.step = other[0];
                s.baseOff = other[1];
                s.baseFill = s.baseN = 0;
                return;
            }
        }
        if (off >= max)
            strike(d, "aimgrid", g.ci("checks.aimgrid.buffer", 2), 120_000, String.format(Locale.ROOT,
                    "aim left their mouse's steps in a fight: %.0f%% of 40 pitch moves off the %.4f° grid, while %.0f%% were off it outside fights (something else is turning their head)",
                    off * 100, s.step, s.baseOff * 100));
    }

    /** The mouse step: the biggest step that the calm, non-fight moves are (nearly) all whole multiples of. */
    private void learn(S s) {
        double[] l = steps(s.base);
        s.step = l[0];
        s.baseOff = l[1];
        if (g.cb("checks.aimgrid.debug", false)) g.getLogger().info(String.format(Locale.ROOT, "aimgrid learn: step %.4f, off-grid %.2f", l[0], l[1]));
    }

    /** {step, share of the moves that don't fit it} */
    static double[] steps(double[] moves) {
        double best = 0, bestOff = 1;
        double[] v = moves.clone();
        java.util.Arrays.sort(v);
        // candidates: each small move, and halves/thirds of it (one count of the mouse is the smallest move)
        for (int i = 0; i < Math.min(12, v.length); i++) {
            for (int k = 1; k <= 4; k++) {
                double c = v[i] / k;
                if (c < MIN_STEP * 0.8 || c > MAX_STEP * 1.05) continue;
                double off = offGrid(v, v.length, c);
                if (off < bestOff - 0.02 || (Math.abs(off - bestOff) <= 0.02 && c > best)) {
                    bestOff = off;
                    best = c;
                }
            }
        }
        return new double[]{best, bestOff};
    }

    private static double offGrid(double[] v, int n, double step) {
        int off = 0, used = 0;
        for (int i = 0; i < n; i++) {
            double q = v[i] / step;
            if (q > 400) continue; // float precision
            used++;
            double r = Math.abs(q - Math.rint(q));
            if (r > 0.12 || Math.rint(q) == 0) off++;
        }
        return used == 0 ? 0 : off / (double) used;
    }

    /** The mouse sensitivity this player's aim steps point to (0-200%), or -1 if not known. For the player profile. */
    int sensitivity(PData d) {
        S s = state.get(d.id);
        if (s == null || s.step <= 0 || s.baseOff > 0.15) return -1;
        double f = Math.cbrt(s.step / 1.2);
        return (int) Math.round((f - 0.2) / 0.6 * 100);
    }

    // ================================================================ flags

    private void bad(PData d, String why) {
        if (!g.packetCheck(d, "badpackets")) return;
        flag(d, "badpackets", "sent a packet no real client sends: " + why);
    }

    private void strike(PData d, String check, int need, long windowMs, String why) {
        if (!g.packetCheck(d, check)) return;
        S s = s(d);
        ArrayDeque<Long> q = s.viol.computeIfAbsent(check, k -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        q.addLast(now);
        while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
        if (q.size() < Math.max(1, need)) return;
        int c = q.size();
        q.clear();
        flag(d, check, why + (c > 1 ? " (" + c + " times)" : ""));
    }

    private void flag(PData d, String check, String text) {
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p != null && !g.skip(p, d, check)) g.alerts.flag(d, check, text, 1);
        });
    }
}
