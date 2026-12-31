package net.evadeclient.older;

import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** How much of the sky's light the night and the weather take away, 0 to 11. */
public final class Night {
    private Night() {}

    /** The game works this out only once on the client here (when a world opens), so it is worked out from the time instead. */
    public static int darken(Level level) {
        double rain = 1 - level.getRainLevel(1f) * 5 / 16.0, thunder = 1 - level.getThunderLevel(1f) * 5 / 16.0;
        double sun = 0.5 + 2 * Mth.clamp(Mth.cos(level.getTimeOfDay(1f) * Mth.TWO_PI), -0.25, 0.25);
        return (int) ((1 - sun * rain * thunder) * 11);
    }
}
