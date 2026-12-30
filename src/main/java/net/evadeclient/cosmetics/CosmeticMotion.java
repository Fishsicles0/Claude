package net.evadeclient.cosmetics;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;

/**
 * Per-player motion for cosmetics, stepped once per rendered frame from the render-state extraction (so it costs
 * nothing for players without cosmetics): a spring on the vanilla cape values (capes lift when you run or fall, swing
 * with turns and settle with a little overshoot when you stop), the wing beat rate (faster when sprinting, falling or
 * flying) and fold (sneaking, eased), and a pet that trails your turns and looks where you look.
 */
public final class CosmeticMotion {
    /** The most a pet trails your head's turn, in degrees: small enough that it never swings into your head. */
    public static final float PET_LAG = 6f;

    private CosmeticMotion() {}

    public static void update(RenderData d, Player p, AvatarRenderState s, CosmeticItem cape) {
        long now = Util.getNanos();
        float dt = d.lastNanos == 0 ? 0 : Math.min(0.1f, (now - d.lastNanos) / 1e9f);
        d.lastNanos = now;
        d.motion = true;
        if (dt <= 0) {
            d.capeLift = s.capeFlap; d.capeSwing = s.capeLean; d.capeSide = s.capeLean2;
            d.petYaw = s.bodyRot + s.yRot;
            return;
        }

        // ---- cape: damped spring toward vanilla's own (already smoothed) cape values
        float stiff = cape == null ? 0.5f : cape.stiffness, lift = cape == null ? 1f : cape.lift, sway = cape == null ? 1f : cape.sway;
        float k = 60f + 200f * stiff, c = 2f * (float) Math.sqrt(k) * 0.55f;   // a little under-damped: settles with one soft overshoot
        float tLift = s.capeFlap * lift, tSwing = s.capeLean * lift, tSide = s.capeLean2 * sway;
        // fast running makes the hem flutter a little (it never changes how far the cape reaches)
        float flutter = s.capeLean > 15 ? (float) Math.sin(d.time * 11.0) * s.capeLean * 0.035f * (1.2f - stiff) : 0;
        for (float left = dt; left > 1e-5f; ) {
            float h = Math.min(left, 1 / 120f);
            left -= h;
            d.capeLiftV += (k * (tLift - d.capeLift) - c * d.capeLiftV) * h;
            d.capeSwingV += (k * (tSwing + flutter - d.capeSwing) - c * d.capeSwingV) * h;
            d.capeSideV += (k * (tSide - d.capeSide) - c * d.capeSideV) * h;
            d.capeLift += d.capeLiftV * h;
            d.capeSwing += d.capeSwingV * h;
            d.capeSide += d.capeSideV * h;
        }
        d.capeLift = Mth.clamp(d.capeLift, -12f, 40f);
        d.capeSwing = Mth.clamp(d.capeSwing, -10f, 160f);
        d.capeSide = Mth.clamp(d.capeSide, -30f, 30f);

        // ---- wings: beat faster when sprinting, falling or flying; fold while sneaking
        boolean falling = !p.onGround() && p.getDeltaMovement().y < -0.25 && !p.isInWater();
        boolean flying = p.getAbilities().flying;
        float rate = 1f + (p.isSprinting() ? 0.8f : 0f) + (falling || flying ? 1.4f : 0f);
        float amp = 1f + (p.isSprinting() || falling || flying ? 0.3f : 0f);
        float ease = 1f - (float) Math.exp(-dt * 5f);
        d.wingRate += (Math.min(2.4f, rate) - d.wingRate) * ease;
        d.wingAmp += (amp - d.wingAmp) * ease;
        d.wingClock += dt * d.wingRate;
        if (d.wingClock > 10_000f) d.wingClock -= 10_000f;
        d.fold = Mth.clamp(d.fold + (s.isDiscrete ? dt : -dt) / 0.25f, 0f, 1f);

        // ---- movement: horizontal speed (from the position change, so it works for other players too) and the ripple
        // clock a cape's lower panels wave on: a slow breathing sway standing still, a quick flutter when sprinting
        double mx = p.getX() - p.xo, mz = p.getZ() - p.zo, my = p.getY() - p.yo;
        float hs = (float) Math.min(1.6, Math.sqrt(mx * mx + mz * mz) / 0.28);
        if (p.isInWater()) hs *= 0.5f;
        d.speed += (hs - d.speed) * (1f - (float) Math.exp(-dt * 6f));
        d.rippleClock += dt * (0.45f + 2.4f * d.speed);
        if (d.rippleClock > 10_000f) d.rippleClock -= 10_000f;

        if (CosmeticsEngine.clothCapes()) {
            if (d.cloth == null) d.cloth = new CapeCloth();
            d.cloth.step(dt, d.speed, (float) -my, d.capeSwingV, d.rippleClock, stiff);
        } else d.cloth = null;

        // ---- dangling parts: a bouncy pendulum. Running swings them back, jumping and landing kick them up and down,
        // turning your head flings them sideways; they always settle back to hanging straight
        float headYawNow = s.bodyRot + s.yRot;
        if (!d.dangleInit) { d.lastHeadYaw = headYawNow; d.dangleInit = true; }
        float turnV = Mth.wrapDegrees(headYawNow - d.lastHeadYaw) / dt;
        d.lastHeadYaw = headYawNow;
        float tPitch = d.speed * 22f + Mth.clamp((float) my * 90f, -20f, 20f);
        float tRoll = Mth.clamp(turnV * 0.06f, -28f, 28f);
        float dk = 110f, dc = 2f * (float) Math.sqrt(dk) * 0.3f;   // under-damped: a swing and a couple of bounces
        for (float left = dt; left > 1e-5f; ) {
            float h = Math.min(left, 1 / 120f);
            left -= h;
            d.danglePitchV += (dk * (tPitch - d.danglePitch) - dc * d.danglePitchV) * h;
            d.dangleRollV += (dk * (tRoll - d.dangleRoll) - dc * d.dangleRollV) * h;
            d.danglePitch += d.danglePitchV * h;
            d.dangleRoll += d.dangleRollV * h;
        }
        d.danglePitch = Mth.clamp(d.danglePitch, -35f, 35f);
        d.dangleRoll = Mth.clamp(d.dangleRoll, -35f, 35f);

        // ---- pet float: a lagging copy of your height; when you drop it trails above you and settles back (it never
        // sinks below its seat, so it can't reach into your shoulder)
        double y = p.getY();
        if (!d.petInit || Math.abs(d.petY - y) > 3) { d.petY = (float) y; d.petYV = 0; }
        float pk2 = 70f, pc2 = 2f * (float) Math.sqrt(pk2) * 0.5f;
        for (float left = dt; left > 1e-5f; ) {
            float h = Math.min(left, 1 / 120f);
            left -= h;
            d.petYV += (pk2 * ((float) y - d.petY) - pc2 * d.petYV) * h;
            d.petY += d.petYV * h;
        }
        d.petFloat = Mth.clamp((d.petY - (float) y) * 16f, 0f, 4f);

        // ---- pet: rides beside your head (it turns with it, so it can never end up inside it), trailing your turns by
        // a few degrees like a follower, and looks where you look
        float headYaw = s.bodyRot + s.yRot;
        if (!d.petInit) { d.petYaw = headYaw; d.petInit = true; }
        float diff = Mth.wrapDegrees(headYaw - d.petYaw);
        float pk = 28f, pc = 2f * (float) Math.sqrt(pk) * 0.85f;
        d.petYawV += (pk * diff - pc * d.petYawV) * dt;
        d.petYaw += d.petYawV * dt;
        d.petLag = Mth.clamp(Mth.wrapDegrees(headYaw - d.petYaw), -PET_LAG, PET_LAG);
        d.petYaw = headYaw - d.petLag;
        float look = 1f - (float) Math.exp(-dt * 7f);
        d.petLookYaw += (Mth.clamp(s.yRot, -50f, 50f) - d.petLookYaw) * look;
        d.petLookPitch += (Mth.clamp(s.xRot, -40f, 40f) - d.petLookPitch) * look;
    }
}
