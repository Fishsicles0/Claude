package com.evaderaid.guard.ai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Turns one fight window (about 2 seconds of ticks) into numbers that tell a hand from a program (EvadeAC 1.7.0).
 * <p>
 * Kill auras correct the whole aim error in one tick and react to the target with no delay. Trigger bots click the
 * very tick the crosshair slides onto the target and never swing at air. Aim assists pull the aim with no human
 * reaction lag and keep the vertical error unnaturally still. Each number below measures one of those habits; the
 * {@link Model}s weigh them.
 */
public final class Features {
    private Features() {}

    public static final String[] NAMES = {
            "err_median", "err_at_attack", "pitch_err_sd", "yaw_err_sd", "react_lead", "correction_gain",
            "correction_gain_sd", "jerk", "miss_ratio", "enter_hit", "enter_latency_sd", "attack_interval_cv",
            "off_box_attacks", "in_box", "attack_snap", "cps", "distance", "pitch_lock", "react_lag", "react_fast", "pull_now"};
    public static final int N = NAMES.length;

    /** Minimum the window needs to be judged at all. */
    public static boolean usable(List<FightTick> w) {
        int tgt = 0, atk = 0;
        for (FightTick k : w) {
            if (k.hasTarget() && Geo.distance(k) <= 6.5) tgt++;
            if (k.attack) atk++;
        }
        return w.size() >= 20 && tgt >= w.size() * 0.6 && atk >= 3;
    }

    public static double[] compute(List<FightTick> w) {
        double[] f = new double[N];
        int n = w.size();
        double[] err = new double[n], yerr = new double[n], perr = new double[n], wy = new double[n], wp = new double[n], bear = new double[n];
        boolean[] has = new boolean[n], box = new boolean[n];
        for (int i = 0; i < n; i++) {
            FightTick k = w.get(i);
            has[i] = k.hasTarget();
            if (i > 0) {
                wy[i] = Geo.wrap(k.yaw - w.get(i - 1).yaw);
                wp[i] = k.pitch - w.get(i - 1).pitch;
            }
            if (!has[i]) continue;
            err[i] = Geo.error(k);
            yerr[i] = Geo.yawError(k);
            perr[i] = Geo.pitchError(k);
            bear[i] = Geo.yawTo(k.cx - k.ex, k.cz - k.ez);
            box[i] = Geo.inBox(k, 0.1, 6.0);
        }
        List<Double> e = new ArrayList<>(), ea = new ArrayList<>(), pe = new ArrayList<>(), ye = new ArrayList<>(), dist = new ArrayList<>();
        int atk = 0, swings = 0, offBox = 0, inBox = 0, tgt = 0;
        List<Integer> atkIdx = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            FightTick k = w.get(i);
            swings += Math.max(k.swings, k.attack ? 1 : 0);
            if (k.attack) {
                atk++;
                atkIdx.add(i);
            }
            if (!has[i]) continue;
            tgt++;
            e.add(err[i]);
            pe.add(perr[i]);
            ye.add(yerr[i]);
            dist.add(Geo.distance(k));
            if (box[i]) inBox++;
            if (k.attack) {
                ea.add(err[i]);
                if (!Geo.inBox(k, 0.3, 6.5)) offBox++;
            }
        }
        f[0] = median(e);
        f[1] = ea.isEmpty() ? f[0] : median(ea);
        f[2] = sd(pe);
        f[3] = sd(ye);

        // reaction: does the turn follow the target's movement with no delay (programs) or a few ticks late (hands)?
        double[] phi = new double[n];
        for (int i = 1; i < n; i++) if (has[i] && has[i - 1]) phi[i] = Geo.wrap(bear[i] - bear[i - 1]);
        double c0 = corr(wy, phi, 0), cl = -1;
        for (int lag = 2; lag <= 4; lag++) cl = Math.max(cl, corr(wy, phi, lag));
        f[4] = c0 - cl;

        // correction gain: how much of the yaw it needed this tick did it turn?
        List<Double> gains = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            if (!has[i] || !has[i - 1]) continue;
            double need = Geo.wrap(bear[i] - w.get(i - 1).yaw);
            if (Math.abs(need) < 2.5) continue;
            gains.add(Math.max(-1, Math.min(2, wy[i] / need)));
        }
        f[5] = gains.size() < 3 ? 0.4 : median(gains);
        f[6] = gains.size() < 3 ? 0.4 : sd(gains);

        double sumW = 0, sumJ = 0;
        int jn = 0;
        for (int i = 2; i < n; i++) {
            double a = Math.hypot(wy[i], wp[i]);
            sumW += a;
            sumJ += Math.hypot(wy[i] - wy[i - 1], wp[i] - wp[i - 1]);
            jn++;
        }
        f[7] = jn == 0 ? 0 : (sumJ / jn) / (sumW / jn + 0.5);
        f[8] = swings == 0 ? 0 : Math.max(0, swings - atk) / (double) swings;

        // trigger: what happens the tick the crosshair slides onto them
        int entries = 0, quick = 0;
        List<Double> lat = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            if (!(has[i] && has[i - 1] && box[i] && !box[i - 1])) continue;
            entries++;
            int first = -1;
            for (int j = i; j < Math.min(n, i + 10); j++) {
                if (w.get(j).attack) {
                    first = j - i;
                    break;
                }
                if (!box[j] && j > i) break;
            }
            if (first >= 0 && first <= 1) quick++;
            if (first >= 0) lat.add((double) first);
        }
        f[9] = entries < 2 ? 0.3 : quick / (double) entries;
        f[10] = lat.size() < 3 ? 1.5 : sd(lat);

        List<Double> gaps = new ArrayList<>();
        for (int i = 1; i < atkIdx.size(); i++) gaps.add((double) (atkIdx.get(i) - atkIdx.get(i - 1)));
        f[11] = gaps.size() < 2 ? 0.5 : sd(gaps) / Math.max(0.5, mean(gaps));
        f[12] = atk == 0 ? 0 : offBox / (double) atk;
        f[13] = tgt == 0 ? 0 : inBox / (double) tgt;

        List<Double> turn = new ArrayList<>(), atTurn = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            double a = Math.hypot(wy[i], wp[i]);
            turn.add(a);
            if (w.get(i).attack) atTurn.add(a);
        }
        f[14] = atTurn.isEmpty() ? 1 : median(atTurn) / (median(turn) + 1);
        double secs = Math.max(0.05, (w.get(n - 1).t - w.get(0).t) / 1000.0);
        f[15] = atk / secs;
        f[16] = dist.isEmpty() ? 3 : median(dist);
        int yawOnly = 0, moving = 0;
        for (int i = 1; i < n; i++) {
            if (Math.abs(wy[i]) > 1) {
                moving++;
                if (Math.abs(wp[i]) < 0.01) yawOnly++;
            }
        }
        f[17] = moving < 5 ? 0 : yawOnly / (double) moving;
        // reaction: when the target changes direction (server truth, only ping removed), how many ticks until the
        // aim changes too? Programs answer in the entity-interpolation delay (1-3 ticks), hands 2-5 ticks later.
        double[] bph = new double[n], acc = new double[n], wacc = new double[n];
        boolean[] bt = new boolean[n];
        for (int i = 0; i < n; i++) {
            FightTick k = w.get(i);
            bt[i] = k.hasTruth();
            if (bt[i]) bph[i] = Geo.yawTo(k.bx - k.ex, k.bz - k.ez);
        }
        double[] bv = new double[n];
        for (int i = 1; i < n; i++) if (bt[i] && bt[i - 1]) bv[i] = Geo.wrap(bph[i] - bph[i - 1]);
        for (int i = 2; i < n; i++) {
            acc[i] = bv[i] - bv[i - 1];
            wacc[i] = wy[i] - wy[i - 1];
        }
        double best = -1, sumC = 0, sumL = 0, fast = -1, slow = -1;
        int bestL = 4;
        for (int lag = 0; lag <= 8; lag++) {
            double c = corr(wacc, acc, lag);
            if (c > best) { best = c; bestL = lag; }
            if (c > 0) { sumC += c; sumL += c * lag; }
            if (lag <= 2) fast = Math.max(fast, c);
            else if (lag <= 7) slow = Math.max(slow, c);
        }
        f[18] = sumC < 0.05 ? 4 : sumL / sumC;
        f[19] = fast - slow;
        // pull: regress this tick's turn on the yaw it needed 1 tick ago vs 4 ticks ago (true target, ping removed).
        // A hand turns for what it saw a reaction ago; an assist adds a pull for what is there now.
        double[] need = new double[n];
        boolean[] hn = new boolean[n];
        for (int i = 1; i < n; i++) {
            if (!bt[i]) continue;
            need[i] = Geo.wrap(bph[i] - w.get(i - 1).yaw);
            hn[i] = Math.abs(need[i]) < 45;
        }
        double s11 = 0, s22 = 0, s12 = 0, s1y = 0, s2y = 0;
        int m = 0;
        for (int i = 5; i < n; i++) {
            if (!hn[i - 1] || !hn[i - 4]) continue;
            double x1 = need[i - 1], x2 = need[i - 4], yv = wy[i];
            s11 += x1 * x1; s22 += x2 * x2; s12 += x1 * x2; s1y += x1 * yv; s2y += x2 * yv;
            m++;
        }
        double det = s11 * s22 - s12 * s12;
        if (m >= 10 && det > 1e-6 * Math.max(1, s11 * s22)) {
            double a = (s1y * s22 - s2y * s12) / det, b = (s2y * s11 - s1y * s12) / det;
            f[20] = Math.max(-1, Math.min(2, a / (Math.abs(a) + Math.abs(b) + 0.05)));
        } else f[20] = 0.3;
        for (int i = 0; i < N; i++) if (Double.isNaN(f[i]) || Double.isInfinite(f[i])) f[i] = 0;
        return f;
    }

    static double mean(List<Double> l) {
        double s = 0;
        for (double v : l) s += v;
        return l.isEmpty() ? 0 : s / l.size();
    }

    static double sd(List<Double> l) {
        if (l.size() < 2) return 0;
        double m = mean(l), s = 0;
        for (double v : l) s += (v - m) * (v - m);
        return Math.sqrt(s / l.size());
    }

    static double median(List<Double> l) {
        if (l.isEmpty()) return 0;
        double[] a = new double[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        Arrays.sort(a);
        return a.length % 2 == 1 ? a[a.length / 2] : (a[a.length / 2 - 1] + a[a.length / 2]) / 2;
    }

    /** Correlation of a[t] with b[t - lag]. */
    static double corr(double[] a, double[] b, int lag) {
        int n = a.length;
        double sa = 0, sb = 0, saa = 0, sbb = 0, sab = 0;
        int m = 0;
        for (int t = Math.max(1, lag + 1); t < n; t++) {
            double x = a[t], y = b[t - lag];
            sa += x; sb += y; saa += x * x; sbb += y * y; sab += x * y;
            m++;
        }
        if (m < 5) return 0;
        double va = saa / m - (sa / m) * (sa / m), vb = sbb / m - (sb / m) * (sb / m);
        if (va < 1e-6 || vb < 1e-6) return 0;
        return (sab / m - (sa / m) * (sb / m)) / Math.sqrt(va * vb);
    }
}
