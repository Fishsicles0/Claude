package com.evaderaid.guard.ai;

/** Minecraft rotation maths (degrees; yaw 0 = +Z, 90 = -X; pitch down positive). */
public final class Geo {
    private Geo() {}

    public static double wrap(double a) {
        a %= 360;
        if (a >= 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    public static double yawTo(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    public static double pitchTo(double dx, double dy, double dz) {
        return -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }

    public static double[] dir(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[]{-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
    }

    /** Angle in degrees between where they look and the target centre. */
    public static double error(FightTick k) {
        double dx = k.cx - k.ex, dy = k.cy - k.ey, dz = k.cz - k.ez;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return 0;
        double[] d = dir(k.yaw, k.pitch);
        double cos = (d[0] * dx + d[1] * dy + d[2] * dz) / len;
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cos))));
    }

    public static double yawError(FightTick k) {
        return wrap(yawTo(k.cx - k.ex, k.cz - k.ez) - k.yaw);
    }

    public static double pitchError(FightTick k) {
        return pitchTo(k.cx - k.ex, k.cy - k.ey, k.cz - k.ez) - k.pitch;
    }

    public static double distance(FightTick k) {
        double dx = k.cx - k.ex, dy = k.cy - k.ey, dz = k.cz - k.ez;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Does the look ray hit the target box (grown by grow on each side) within range? */
    public static boolean inBox(FightTick k, double grow, double range) {
        double[] d = dir(k.yaw, k.pitch);
        double[] o = {k.ex, k.ey, k.ez};
        double[] lo = {k.cx - k.hw - grow, k.cy - k.hh - grow, k.cz - k.hw - grow};
        double[] hi = {k.cx + k.hw + grow, k.cy + k.hh + grow, k.cz + k.hw + grow};
        double tmin = 0, tmax = range;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-9) {
                if (o[i] < lo[i] || o[i] > hi[i]) return false;
            } else {
                double a = (lo[i] - o[i]) / d[i], b = (hi[i] - o[i]) / d[i];
                if (a > b) { double t = a; a = b; b = t; }
                tmin = Math.max(tmin, a);
                tmax = Math.min(tmax, b);
                if (tmin > tmax) return false;
            }
        }
        return true;
    }
}
