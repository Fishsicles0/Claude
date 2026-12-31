package net.evadeclient.util;

import net.evadeclient.mixin.LivingEntitySwingInvoker;
import net.evadeclient.module.mods.Performance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;

/**
 * Performance's Low Latency and Instant Swing: less time between your hand and your screen. Both only change what you
 * see and when; every click still reaches the server on the game's own tick, exactly as without them.
 */
public final class InputDelay {
    private InputDelay() {}

    // ------------------------------------------------------------------ frames waiting at the graphics card

    //#if MC26
    //#else
    /** The fence of the frame handed over last. */
    private static long fence;

    /**
     * Right after a frame is handed over, before input is read for the next one: waits until the frame before it is
     * done. The graphics card always has one frame to work on, but never a queue of old ones that yours has to wait
     * behind (drivers and Sodium let up to three pile up).
     */
    public static void afterSwap() {
        Performance p = Performance.active();
        if (p == null || !p.lowLatency.get()) {
            if (fence != 0) org.lwjgl.opengl.GL32C.glDeleteSync(fence);
            fence = 0;
            return;
        }
        long before = fence;
        fence = org.lwjgl.opengl.GL32C.glFenceSync(org.lwjgl.opengl.GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (before == 0) return;
        // At most 50 ms: a driver that never answers must not stop the game.
        org.lwjgl.opengl.GL32C.glClientWaitSync(before, org.lwjgl.opengl.GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, 50_000_000L);
        org.lwjgl.opengl.GL32C.glDeleteSync(before);
    }
    //#endif

    // ------------------------------------------------------------------ the swing you see

    /** When the swing on screen started, or 0; how long it lasts; whether the game has started its own since. */
    private static long started, length;
    private static boolean followed;
    /** Swings shown early, and when the arm was last first seen moving: the game's own swing, and the one drawn (tests). */
    public static int shown;
    public static volatile long gameMoved, drawnMoved;

    /** Attack was pressed. The game looks at clicks 20 times a second and moves your arm a tick after that. */
    public static void attackPressed() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = ready(mc);
        // Only where the game is about to swing for certain. Digging swings over and over: left to the game.
        if (p == null || mc.missTime > 0 || mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.BLOCK) return;
        //#if MC12110
        //#else
        if (p.cannotAttackWithItem(p.getMainHandItem(), 0)) return;
        //#endif
        start(p);
    }

    /** Use was pressed: pearls, potions and the like in the main hand swing your arm on every throw. */
    public static void usePressed() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = ready(mc);
        if (p == null || mc.gameMode == null || mc.gameMode.isDestroying()) return;
        ItemStack held = p.getMainHandItem();
        Item i = held.getItem();
        if (i != Items.ENDER_PEARL && i != Items.SPLASH_POTION && i != Items.LINGERING_POTION && i != Items.SNOWBALL
                && i != Items.EGG && i != Items.EXPERIENCE_BOTTLE && i != Items.WIND_CHARGE) return;
        if (p.getCooldowns().isOnCooldown(held)) return;
        start(p);
    }

    /** The player, when a click now belongs to them and their arm is free. */
    private static LocalPlayer ready(Minecraft mc) {
        Performance perf = Performance.active();
        LocalPlayer p = mc.player;
        if (perf == null || !perf.instantSwing.get() || p == null || mc.screen != null || mc.getCameraEntity() != p) return null;
        return p.isHandsBusy() || p.isUsingItem() || p.isSpectator() ? null : p;
    }

    private static void start(LocalPlayer p) {
        //#if MC26
        //$$ var anim = p.getMainHandItem().get(net.minecraft.core.component.DataComponents.ATTACK_ANIMATION);
        //$$ int ticks = ((LivingEntitySwingInvoker) p).evade$swingDuration(anim != null ? anim : net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        //#else
        int ticks = ((LivingEntitySwingInvoker) p).evade$swingDuration();
        //#endif
        long now = System.nanoTime(), dur = Math.max(1, ticks) * 50_000_000L;
        // As the game: a swing that isn't half over yet carries on.
        if (started != 0 ? now - started < dur / 2 : Swing.active(p) && Swing.ticks(p) >= 0 && Swing.ticks(p) < ticks / 2) return;
        started = now;
        length = dur;
        followed = false;
        shown++;
    }

    /** The first-person swing, 0 to 1: from the moment of the click instead of {@code game}'s. */
    public static float swing(float game) {
        float drawn = onScreen(game);
        long now = System.nanoTime();
        if (game > 0f && gameMoved == 0) gameMoved = now;
        if (drawn > 0f && drawnMoved == 0) drawnMoved = now;
        return drawn;
    }

    private static float onScreen(float game) {
        if (started == 0) return game;
        LocalPlayer p = Minecraft.getInstance().player;
        long t = System.nanoTime() - started;
        boolean swinging = p != null && Swing.active(p);
        if (swinging) followed = true;
        // The game didn't swing after all (the server took the item away, a menu opened), or its swing is over too.
        if (p == null || !followed && t > 120_000_000L || followed && !swinging && t >= length || t > length + 250_000_000L
                || swinging && Swing.offHand(p)) {
            started = 0;
            return game;
        }
        return t < length ? (float) ((double) t / length) : 0f;
    }
}
