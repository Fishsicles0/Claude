package net.evadeclient.util;

import java.lang.reflect.Field;
import java.util.Optional;
import net.minecraft.client.ClientClockManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;

/**
 * The time of day, the same on every version: the 26.x copy. Minecraft 26 keeps time in world clocks; the time of day
 * is the dimension's default clock (the overworld clock in the overworld). Ticks, 24000 per day.
 */
public final class WorldTime {
    private WorldTime() {}

    private static Field totalTicks;

    /** The time of day {@code w} shows now. */
    public static long dayTime(net.minecraft.world.level.Level w) { return w.getDefaultClockTime(); }

    /** Sets the time of day {@code w} shows (client side only; the server's next update sets it back). */
    public static void setDayTime(ClientLevel w, long time) {
        Optional<Holder<WorldClock>> clock = w.dimensionType().defaultClock();
        if (clock.isEmpty()) return;
        ClientClockManager.ClientClockInstance instance = w.clockManager().getInstance(clock.get());
        try {
            if (totalTicks == null) {
                totalTicks = ClientClockManager.ClientClockInstance.class.getDeclaredField("totalTicks");
                totalTicks.setAccessible(true);
            }
            totalTicks.setLong(instance, time);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // leave the clock alone
        }
    }

    private static ClockNetworkState state(ClientboundSetTimePacket p) {
        ClientLevel w = Minecraft.getInstance().level;
        if (w != null) {
            Optional<Holder<WorldClock>> clock = w.dimensionType().defaultClock();
            if (clock.isPresent()) return p.clockUpdates().get(clock.get());
        }
        return null;
    }

    /** The server's time of day in a time update, or -1 when the update has none for this world. */
    public static long dayTime(ClientboundSetTimePacket p) {
        ClockNetworkState s = state(p);
        return s == null ? -1 : s.totalTicks();
    }

    /** Whether a time update carries this world's clock (most only carry the game time). */
    public static boolean hasDayTime(ClientboundSetTimePacket p) { return state(p) != null; }

    /** The server sends a clock only when it joins or changes, so the client runs on it for as long as it takes. */
    public static long maxRunOn(long usual) { return Long.MAX_VALUE; }

    /** Whether the server's clock is running (false with the daylight cycle off). */
    public static boolean ticking(ClientboundSetTimePacket p) {
        ClockNetworkState s = state(p);
        return s != null && s.rate() != 0f;
    }
}
