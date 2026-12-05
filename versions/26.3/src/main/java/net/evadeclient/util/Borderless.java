package net.evadeclient.util;

import net.minecraft.client.Minecraft;

/**
 * Borderless fullscreen (windowed fullscreen), the 26.x copy. Minecraft 26 has it built in: its fullscreen is
 * borderless unless "Exclusive Fullscreen" is on. So turning Evade's option on switches the game's fullscreen on with
 * exclusive off, and turning it off leaves fullscreen again (only if Evade switched it on). Render thread only.
 */
public final class Borderless {
    private Borderless() {}

    private static boolean applied;

    public static boolean applied() { return applied; }

    /** Called every client tick with whether borderless is wanted. */
    public static void follow(boolean want) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() == null || mc.options == null || want == applied) return;
        var fullscreen = mc.options.fullscreen();
        var exclusive = mc.options.exclusiveFullscreen();
        if (want) {
            if (exclusive.get()) exclusive.set(false);
            if (!fullscreen.get()) fullscreen.set(true);
            applied = true;
        } else {
            if (fullscreen.get() && !exclusive.get()) fullscreen.set(false);
            applied = false;
        }
    }
}
