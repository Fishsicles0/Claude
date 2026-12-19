package com.evaderaid.guard.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * Puts the target where the attacker saw it (EvadeAC 1.7.0). The server knows where the target really was each
 * tick; the attacker's screen showed it about (ping + entity interpolation) earlier. That delay changes with the
 * connection, so the builder tries a few delays and keeps the one their aim fits best. This only ever makes a
 * fair player look better (less aim error), never worse.
 */
public final class WindowBuilder {
    private WindowBuilder() {}

    /** Where a target was at a server time: {cx, cy, cz, halfWidth, halfHeight}, or null if unknown. */
    public interface Track {
        double[] at(long t);
    }

    public static final int[] EXTRA_MS = {0, 50, 100, 150, 200};

    /** Also stores the target at (receipt - ping) with no fitted delay, so reaction timing can't be fitted away. */

    public static List<FightTick> build(List<FightTick> raw, Track track, int pingMs) {
        List<FightTick> best = null;
        double bestErr = Double.MAX_VALUE;
        for (int extra : EXTRA_MS) {
            List<FightTick> w = fill(raw, track, pingMs + extra);
            double s = 0;
            int c = 0;
            for (FightTick k : w) {
                if (!k.hasTarget()) continue;
                s += Math.min(30, Geo.error(k));
                c++;
            }
            double m = c == 0 ? Double.MAX_VALUE : s / c;
            if (best == null || m < bestErr) {
                bestErr = m;
                best = w;
            }
        }
        List<FightTick> truth = fill(raw, track, pingMs);
        for (int i = 0; i < best.size(); i++) {
            FightTick k = best.get(i), u = truth.get(i);
            k.bx = u.cx; k.by = u.cy; k.bz = u.cz;
        }
        return best;
    }

    static List<FightTick> fill(List<FightTick> raw, Track track, int delayMs) {
        List<FightTick> out = new ArrayList<>(raw.size());
        for (FightTick r : raw) {
            FightTick k = r.copy();
            k.bx = k.by = k.bz = Double.NaN;
            double[] b = track.at(r.t - delayMs);
            if (b == null) {
                k.cx = k.cy = k.cz = Double.NaN;
            } else {
                k.cx = b[0]; k.cy = b[1]; k.cz = b[2]; k.hw = b[3]; k.hh = b[4];
            }
            out.add(k);
        }
        return out;
    }

    /** Linear interpolation over a time-sorted list of {t, cx, cy, cz, hw, hh}. */
    public static Track of(List<double[]> samples) {
        return t -> {
            int n = samples.size();
            if (n == 0) return null;
            if (t <= samples.get(0)[0]) return t < samples.get(0)[0] - 120 ? null : slice(samples.get(0));
            if (t >= samples.get(n - 1)[0]) return t > samples.get(n - 1)[0] + 120 ? null : slice(samples.get(n - 1));
            int lo = 0, hi = n - 1;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (samples.get(mid)[0] <= t) lo = mid;
                else hi = mid;
            }
            double[] a = samples.get(lo), b = samples.get(hi);
            double f = (t - a[0]) / Math.max(1, b[0] - a[0]);
            if (b[0] - a[0] > 400) return null; // a gap (teleport, other world)
            return new double[]{a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f, a[3] + (b[3] - a[3]) * f, a[4], a[5]};
        };
    }

    private static double[] slice(double[] s) {
        return new double[]{s[1], s[2], s[3], s[4], s[5]};
    }
}
