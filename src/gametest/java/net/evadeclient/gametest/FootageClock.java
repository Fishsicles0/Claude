package net.evadeclient.gametest;

/**
 * Filming clock for {@link Footage}: when on, cosmetic animation and cape motion read this instead of the wall clock,
 * so frames rendered slowly (headless, one by one) still show the art moving at real speed.
 */
public final class FootageClock {
    public static volatile boolean on;
    /** Set while a film frame is being drawn: the game's own Util.getMillis follows the film too. */
    public static volatile boolean drawing;
    public static volatile Thread thread;
    /** Filmed time in nanoseconds. */
    public static volatile long nanos;
    private static final long WALL = System.currentTimeMillis();

    public static long nanoTime() { return on ? nanos : System.nanoTime(); }
    public static long millis() { return on ? WALL + nanos / 1_000_000L : System.currentTimeMillis(); }

    private FootageClock() {}
}
