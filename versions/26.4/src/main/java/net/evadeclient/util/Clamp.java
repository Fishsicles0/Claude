package net.evadeclient.util;

/** Mth.clamp left Minecraft in 26.4. Math.clamp throws when min is above max or a value is NaN; these never do. */
public final class Clamp {
    private Clamp() {}

    public static int clamp(int v, int min, int max) { return Math.min(Math.max(v, min), max); }
    public static long clamp(long v, long min, long max) { return Math.min(Math.max(v, min), max); }
    public static float clamp(float v, float min, float max) { return v < min ? min : Math.min(v, max); }
    public static double clamp(double v, double min, double max) { return v < min ? min : Math.min(v, max); }
}
