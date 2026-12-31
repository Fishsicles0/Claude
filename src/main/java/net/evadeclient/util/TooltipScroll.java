package net.evadeclient.util;

import net.evadeclient.module.visuals.BetterTooltips;
import net.minecraft.util.Util;
import org.joml.Vector2i;
import org.joml.Vector2ic;

/**
 * Tooltips taller than the screen (Better Tooltips, Scroll Long Tooltips): the game pushes them up until the item's
 * name is off the screen. They start at the top instead, and the mouse wheel scrolls through them.
 */
public final class TooltipScroll {
    private TooltipScroll() {}

    /** Kept free above and below, so the tooltip's own border shows. */
    private static final int MARGIN = 6;
    private static final int STEP = 20;
    /** A tooltip drawn this recently is still the one under the mouse. Long enough that a stutter doesn't scroll it back up. */
    private static final long SHOWN_MS = 400;

    private static int width, height, scroll, max;
    private static long drawnAt;

    /** Where to draw a tooltip of {@code w} by {@code h} that the game wants at {@code pos}. */
    public static Vector2ic place(Vector2ic pos, int screenHeight, int w, int h) {
        if (h + 2 * MARGIN <= screenHeight || !BetterTooltips.scrolls()) return pos;
        long now = Util.getMillis();
        if (w != width || h != height || now - drawnAt > SHOWN_MS) scroll = 0; // another item, or a new look at it
        width = w;
        height = h;
        drawnAt = now;
        max = h + 2 * MARGIN - screenHeight;
        scroll = Math.max(0, Math.min(max, scroll));
        return new Vector2i(pos.x(), MARGIN - scroll);
    }

    /** The mouse wheel; true when a long tooltip used it. */
    public static boolean wheel(double amount) {
        if (Util.getMillis() - drawnAt > SHOWN_MS || net.minecraft.client.Minecraft.getInstance().screen == null) return false;
        scroll = (int) Math.max(0, Math.min(max, scroll - amount * STEP));
        return true;
    }

    /** Tests: how far the tooltip on screen is scrolled, and how far it can be. */
    public static int[] forTest() { return new int[]{scroll, max}; }
}
