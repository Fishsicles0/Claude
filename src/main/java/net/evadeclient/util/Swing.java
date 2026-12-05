package net.evadeclient.util;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;

/** An entity's arm swing, the same on every version (26.x keeps it in a swing state; that build has its own copy). */
public final class Swing {
    private Swing() {}

    /** Whether {@code e} is swinging its arm now. */
    public static boolean active(LivingEntity e) { return e.swinging; }

    /** Ticks into the current swing. */
    public static int ticks(LivingEntity e) { return e.swingTime; }

    /** Whether the current swing is the off hand's. */
    public static boolean offHand(LivingEntity e) { return e.swingingArm == InteractionHand.OFF_HAND; }

    /** Starts a swing of {@code hand} on this client only (nothing is sent to the server). */
    public static void start(LivingEntity e, InteractionHand hand) { e.swing(hand, false); }

    /** Makes {@code to}'s swing exactly {@code from}'s (replays put the recorded player's swing on the camera). */
    public static void copy(LivingEntity from, LivingEntity to) {
        to.swinging = from.swinging;
        to.swingTime = from.swingTime;
        to.attackAnim = from.attackAnim;
        to.oAttackAnim = from.oAttackAnim;
        to.swingingArm = from.swingingArm;
    }
}
