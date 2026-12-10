package net.evadeclient.gametest;

/**
 * Filming clock for {@link Footage}: when on, cosmetic animation and cape motion read this instead of the wall clock,
 * so frames rendered slowly (headless, one by one) still show the art moving at real speed.
 */
public final class FootageClock {
    public static volatile boolean on;
    /** Filmed time in nanoseconds. */
    public static volatile long nanos;

    private FootageClock() {}
}
