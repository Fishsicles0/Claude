package net.evadeclient.util;

import java.lang.reflect.Field;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;

/**
 * An entity's arm swing, the same on every version: the 26.x copy. Minecraft 26 keeps the swing in a private
 * {@code LivingEntity.SwingState}; its field names are stable (26.x isn't obfuscated), so they are read directly.
 */
public final class Swing {
    private Swing() {}

    private static Field state, current, ticks, oldAnimation, animation, hand;
    private static boolean broken;

    private static boolean ready() {
        if (state != null) return true;
        if (broken) return false;
        try {
            state = LivingEntity.class.getDeclaredField("swingState");
            Class<?> s = state.getType();
            current = s.getDeclaredField("currentSwing");
            ticks = s.getDeclaredField("ticks");
            oldAnimation = s.getDeclaredField("oldAnimation");
            animation = s.getDeclaredField("animation");
            hand = current.getType().getDeclaredField("hand");
            for (Field f : new Field[]{state, current, ticks, oldAnimation, animation, hand}) f.setAccessible(true);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            state = null;
            return false;
        }
    }

    private static Object stateOf(LivingEntity e) throws IllegalAccessException { return state.get(e); }

    /** Whether {@code e} is swinging its arm now. */
    public static boolean active(LivingEntity e) {
        try { return ready() && current.get(stateOf(e)) != null; } catch (IllegalAccessException ex) { return false; }
    }

    /** Ticks into the current swing. */
    public static int ticks(LivingEntity e) {
        try { return ready() ? ticks.getInt(stateOf(e)) : 0; } catch (IllegalAccessException ex) { return 0; }
    }

    /** Whether the current swing is the off hand's. */
    public static boolean offHand(LivingEntity e) {
        try {
            if (!ready()) return false;
            Object c = current.get(stateOf(e));
            return c != null && hand.get(c) == InteractionHand.OFF_HAND;
        } catch (IllegalAccessException ex) {
            return false;
        }
    }

    /** Starts a swing of {@code hand} on this client only (nothing is sent to the server). */
    public static void start(LivingEntity e, InteractionHand hand) {
        net.minecraft.world.item.component.SwingAnimation anim = e.getItemInHand(hand).get(net.minecraft.core.component.DataComponents.ATTACK_ANIMATION);
        e.swing(hand, anim != null ? anim : net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
    }

    /** Makes {@code to}'s swing exactly {@code from}'s (replays put the recorded player's swing on the camera). */
    public static void copy(LivingEntity from, LivingEntity to) {
        try {
            if (!ready()) return;
            Object a = stateOf(from), b = stateOf(to);
            current.set(b, current.get(a));
            ticks.setInt(b, ticks.getInt(a));
            oldAnimation.setFloat(b, oldAnimation.getFloat(a));
            animation.setFloat(b, animation.getFloat(a));
        } catch (IllegalAccessException ex) {
            // leave it
        }
    }
}
