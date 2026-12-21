package rb;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * Test driver for the REAL game client: plays like a person through the normal key bindings and mouse steps, so the
 * server sees exactly what vanilla physics and the vanilla network code send. Modes: walk (wander over a course),
 * fight (PvP the nearest player), idle.
 */
public class RealBot implements ClientModInitializer {
    final String mode = System.getProperty("rb.mode", "walk");
    final Random r = new Random(Long.getLong("rb.seed", System.nanoTime()));
    int t, strafe, strafeLeft, jumpIn, sneakLeft, stopLeft, wtap, cps = 0;
    double yawGoal, pitchGoal = 10, turnRate = 6;
    final ArrayDeque<Vec3d> seen = new ArrayDeque<>();
    long nextClickAt;
    int reactTicks;
    boolean sprintOn = true;

    @Override
    public void onInitializeClient() {
        reactTicks = Integer.getInteger("rb.react", 4);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    void press(GameOptions o, boolean f, boolean b, boolean l, boolean rt, boolean jump, boolean sneak, boolean sprint) {
        o.forwardKey.setPressed(f);
        o.backKey.setPressed(b);
        o.leftKey.setPressed(l);
        o.rightKey.setPressed(rt);
        o.jumpKey.setPressed(jump);
        o.sneakKey.setPressed(sneak);
        o.sprintKey.setPressed(sprint);
    }

    /** Turns like a mouse: whole pixel counts times the sensitivity step, never an exact angle. */
    void mouseTo(ClientPlayerEntity p, double yaw, double pitch, double maxStep) {
        MinecraftClient mc = MinecraftClient.getInstance();
        double s = mc.options.getMouseSensitivity().getValue() * 0.6 + 0.2;
        double f = s * s * s * 8.0;
        double dy = MathHelper.wrapDegrees(yaw - p.getYaw());
        double dp = pitch - p.getPitch();
        dy = Math.max(-maxStep, Math.min(maxStep, dy));
        dp = Math.max(-maxStep, Math.min(maxStep, dp));
        // changeLookDirection multiplies by 0.15
        double px = Math.round(dy / (f * 0.15)), py = Math.round(dp / (f * 0.15));
        if (px != 0 || py != 0) p.changeLookDirection(px * f, py * f);
    }

    void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.interactionManager == null) return;
        t++;
        GameOptions o = mc.options;
        if (p.isDead()) { // a person takes a second or two to click Respawn
            if (++deadTicks > 30) { p.requestRespawn(); deadTicks = 0; }
            return;
        }
        if (mc.currentScreen != null && !(mode.equals("chores") && mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>)) mc.setScreen(null);
        cheat(mc, p, o);
        switch (mode) {
            case "walk" -> walk(mc, p, o);
            case "fight" -> fight(mc, p, o);
            case "chores" -> chores(mc, p, o);
            default -> press(o, false, false, false, false, false, false, false);
        }
    }

    final String cheat = System.getProperty("rb.cheat", "");
    final double mult = Double.parseDouble(System.getProperty("rb.mult", "1.1"));

    /** Test cheats, the way hack clients do them: change the player's velocity at the end of a tick. */
    void cheat(MinecraftClient mc, ClientPlayerEntity p, GameOptions o) {
        if (cheat.isEmpty() || p.isDead()) return;
        Vec3d v = p.getVelocity();
        switch (cheat) {
            case "speed" -> { if (p.isOnGround()) p.setVelocity(v.x * mult, v.y, v.z * mult); }
            case "airspeed" -> { if (!p.isOnGround()) p.setVelocity(v.x * mult, v.y, v.z * mult); }
            case "glide" -> { if (!p.isOnGround() && v.y < -0.05) p.setVelocity(v.x, -0.05, v.z); }
            case "fly" -> { if (!p.isOnGround()) p.setVelocity(v.x, o.jumpKey.isPressed() ? 0.2 : 0.0, v.z); }
            case "highjump" -> { if (wasGround && !p.isOnGround() && v.y > 0.25) p.setVelocity(v.x, v.y + 0.42 * (mult - 1), v.z); }
            case "airjump" -> { if (!p.isOnGround() && v.y < 0 && t % 20 == 0) p.setVelocity(v.x, 0.42, v.z); }
            case "spider" -> { if (p.horizontalCollision) p.setVelocity(v.x, 0.2, v.z); }
            case "strafe" -> {
                if (!p.isOnGround()) {
                    double sp = Math.hypot(v.x, v.z);
                    float yaw = p.getYaw() * MathHelper.RADIANS_PER_DEGREE;
                    p.setVelocity(-MathHelper.sin(yaw) * sp, v.y, MathHelper.cos(yaw) * sp);
                }
            }
            case "fastfall" -> { if (!p.isOnGround() && v.y < 0) p.setVelocity(v.x, v.y - 0.1, v.z); }
            default -> {
            }
        }
        wasGround = p.isOnGround();
    }
    boolean wasGround;
    int deadTicks;

    void walk(MinecraftClient mc, ClientPlayerEntity p, GameOptions o) {
        if (t % (40 + r.nextInt(60)) == 0) yawGoal = p.getYaw() + (r.nextDouble() - 0.5) * 220;
        if (t % 50 == 0) pitchGoal = r.nextDouble() * 50 - 10;
        if (stopLeft > 0) {
            stopLeft--;
            press(o, false, false, false, false, false, false, false);
            mouseTo(p, yawGoal, pitchGoal, 4);
            return;
        }
        if (r.nextInt(300) == 0) stopLeft = 10 + r.nextInt(30);
        if (strafeLeft-- <= 0) {
            strafe = r.nextInt(5) - 2; // -2..2 : mostly none
            strafeLeft = 10 + r.nextInt(40);
        }
        if (sneakLeft > 0) sneakLeft--;
        else if (r.nextInt(250) == 0) sneakLeft = 20 + r.nextInt(40);
        boolean back = r.nextInt(400) == 0;
        boolean jump = r.nextInt(12) == 0 || (p.horizontalCollision && p.isOnGround());
        boolean sprint = sneakLeft == 0 && r.nextInt(5) != 0;
        press(o, !back, back, strafe == -1, strafe == 1, jump, sneakLeft > 0, sprint);
        mouseTo(p, yawGoal, pitchGoal, 2 + r.nextDouble() * 8);
        // stay in the course: walk back to the middle when far out
        String c = System.getProperty("rb.center");
        if (c != null) {
            String[] xs = c.split(",");
            double cx = Double.parseDouble(xs[0]), cz = Double.parseDouble(xs[1]);
            if (Math.hypot(p.getX() - cx, p.getZ() - cz) > Double.parseDouble(xs[2]))
                yawGoal = Math.toDegrees(Math.atan2(-(cx - p.getX()), cz - p.getZ()));
        }
    }

    int phase, phaseT, clickGap;

    /** Building, mining, eating, bow, chest looting: everyday actions, at human speed, through the real key bindings. */
    void chores(MinecraftClient mc, ClientPlayerEntity p, GameOptions o) {
        if (++phaseT > 200) { phaseT = 0; phase = (phase + 1) % 5; o.useKey.setPressed(false); o.attackKey.setPressed(false); if (mc.currentScreen != null) p.closeHandledScreen(); }
        boolean walk = phaseT % 60 < 30;
        switch (phase) {
            case 0 -> { // build: dirt, look down in front, hold right click while stepping back
                p.getInventory().setSelectedSlot(1);
                mouseTo(p, yawGoal, 75, 6);
                press(o, false, walk, false, false, false, phaseT % 80 > 60, false);
                o.useKey.setPressed(phaseT % 50 < 35);
            }
            case 1 -> { // mine what is in front
                p.getInventory().setSelectedSlot(0);
                mouseTo(p, yawGoal, 55, 6);
                press(o, phaseT % 70 > 60, false, false, false, false, false, false);
                o.attackKey.setPressed(phaseT % 40 < 32);
                o.useKey.setPressed(false);
            }
            case 2 -> { // eat while walking
                p.getInventory().setSelectedSlot(2);
                mouseTo(p, yawGoal + 30 * Math.sin(phaseT * 0.05), 5, 4);
                press(o, true, false, false, false, false, false, false);
                o.attackKey.setPressed(false);
                o.useKey.setPressed(phaseT % 60 < 45);
            }
            case 3 -> { // bow
                p.getInventory().setSelectedSlot(3);
                mouseTo(p, yawGoal + 90, -5, 4);
                press(o, false, false, phaseT % 40 < 20, phaseT % 40 >= 20, false, false, false);
                o.useKey.setPressed(phaseT % 40 < 28);
            }
            default -> { // open the chest at rb.chest, take items out at human speed
                String c = System.getProperty("rb.chest");
                o.useKey.setPressed(false);
                press(o, false, false, false, false, false, false, false);
                if (c == null) return;
                String[] xs = c.split(",");
                double cx = Double.parseDouble(xs[0]) + 0.5, cy = Double.parseDouble(xs[1]) + 0.5, cz = Double.parseDouble(xs[2]) + 0.5;
                Vec3d eye = p.getEyePos();
                double dx = cx - eye.x, dy = cy - eye.y, dz = cz - eye.z;
                mouseTo(p, Math.toDegrees(Math.atan2(-dx, dz)), -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))), 8);
                if (mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?> hs) {
                    if (--clickGap <= 0) {
                        clickGap = 3 + r.nextInt(4); // 150-300 ms a slot
                        var h = hs.getScreenHandler();
                        for (int i = 0; i < 27; i++) if (h.getSlot(i).hasStack()) {
                            mc.interactionManager.clickSlot(h.syncId, i, 0, net.minecraft.screen.slot.SlotActionType.QUICK_MOVE, p);
                            break;
                        }
                    }
                    if (phaseT > 180) p.closeHandledScreen();
                } else if (phaseT % 40 == 10 && mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult) {
                    net.minecraft.client.option.KeyBinding.onKeyPressed(net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(o.useKey));
                }
            }
        }
    }

    PlayerEntity target(MinecraftClient mc, ClientPlayerEntity p) {
        PlayerEntity best = null;
        double bd = 64;
        for (PlayerEntity e : mc.world.getPlayers()) {
            if (e == p || e.isSpectator() || e.isDead() || e.isInvisible()) continue; // a person can't see the invisible lure
            double d = e.squaredDistanceTo(p);
            if (d < bd * bd) { bd = Math.sqrt(d); best = e; }
        }
        return best;
    }

    void fight(MinecraftClient mc, ClientPlayerEntity p, GameOptions o) {
        PlayerEntity e = target(mc, p);
        if (e == null || p.isDead()) { press(o, false, false, false, false, false, false, false); seen.clear(); return; }
        // humans react to where the enemy WAS a few ticks ago (rb.react, default 4 = 200 ms)
        seen.addLast(e.getEntityPos().add(0, e.getHeight() * (0.55 + 0.25 * Math.sin(t * 0.05)), 0));
        while (seen.size() > reactTicks + 1) seen.removeFirst();
        Vec3d aim = seen.peekFirst();
        Vec3d eye = p.getEyePos();
        double dx = aim.x - eye.x, dy = aim.y - eye.y, dz = aim.z - eye.z;
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        double pitch = -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        if (t % 7 == 0) { yawGoal = (r.nextDouble() - 0.5) * 6; pitchGoal = (r.nextDouble() - 0.5) * 4; }
        mouseTo(p, yaw + yawGoal, pitch + pitchGoal, 9 + r.nextDouble() * 14);
        double dist = p.distanceTo(e);
        if (strafeLeft-- <= 0) { strafe = r.nextInt(3) - 1; strafeLeft = 8 + r.nextInt(25); }
        double keep = Double.parseDouble(System.getProperty("rb.reach", "0"));
        boolean fwd = keep > 0 ? dist > keep - 0.1 : dist > 2.2 && wtap <= 0;
        boolean back = keep > 0 ? dist < keep - 0.35 : dist < 1.2;
        if (wtap > 0) wtap--;
        boolean jump = r.nextInt(25) == 0 || (p.horizontalCollision && p.isOnGround());
        press(o, fwd, back, strafe == -1, strafe == 1, jump, false, fwd);
        // click like a person: 7-11 CPS with jitter, hit only what the crosshair is on
        long now = System.currentTimeMillis();
        if (now >= nextClickAt && dist < 6) {
            nextClickAt = now + 85 + r.nextInt(60);
            double reach = Double.parseDouble(System.getProperty("rb.reach", "0"));
            if (reach > 0 && !(mc.crosshairTarget instanceof EntityHitResult)) {
                // reach cheat: hit along the look out to rb.reach blocks, past the game's 3
                Vec3d look = p.getRotationVec(1f);
                var hit = e.getBoundingBox().raycast(p.getEyePos(), p.getEyePos().add(look.multiply(reach)));
                if (hit.isPresent()) {
                    mc.interactionManager.attackEntity(p, e);
                    p.swingHand(Hand.MAIN_HAND);
                    return;
                }
            }
            if (Boolean.getBoolean("rb.log")) {
                int cd = -1;
                try { var f = MinecraftClient.class.getDeclaredField("attackCooldown"); f.setAccessible(true); cd = f.getInt(mc); } catch (Throwable x) {
                    try { var f = MinecraftClient.class.getDeclaredField("field_1771"); f.setAccessible(true); cd = f.getInt(mc); } catch (Throwable y) { }
                }
                System.out.println("[rb] t " + t + " click target " + (mc.crosshairTarget == null ? "null" : mc.crosshairTarget.getType()) + " cooldown " + cd + " gm " + mc.interactionManager.getCurrentGameMode());
            }
            // a real left click: the game's own doAttack runs next tick (hit, miss swing, cooldown)
            net.minecraft.client.option.KeyBinding.onKeyPressed(net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(o.attackKey));
            if (mc.crosshairTarget instanceof EntityHitResult && r.nextInt(3) == 0) wtap = 2 + r.nextInt(3);
        }
    }
}
