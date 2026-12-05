package net.evadeclient.util;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;

/**
 * The time of day, the same on every version (Minecraft 26 replaced the day time with world clocks; that build has its
 * own copy of this class). Ticks, 24000 per day.
 */
public final class WorldTime {
    private WorldTime() {}

    /** The time of day {@code w} shows now. */
    public static long dayTime(net.minecraft.world.level.Level w) { return w.getDayTime(); }

    /** Sets the time of day {@code w} shows (client side only; the server's next update sets it back). */
    public static void setDayTime(ClientLevel w, long time) { w.getLevelData().setDayTime(time); }

    /** The server's time of day in a time update, or -1 when the update has none for this world. */
    public static long dayTime(ClientboundSetTimePacket p) { return p.dayTime(); }

    /** Whether a time update carries this world's time of day (always, on this version). */
    public static boolean hasDayTime(ClientboundSetTimePacket p) { return true; }

    /** How long the client may run on the server's last time of day: {@code usual}, as the server resends it every second here. */
    public static long maxRunOn(long usual) { return usual; }

    /** Whether the server's clock is running (false with the daylight cycle off). */
    public static boolean ticking(ClientboundSetTimePacket p) { return p.tickDayTime(); }
}
