package com.evaderaid.guard.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * A small neural network (one hidden layer) that scores one fight window from 0 (a hand) to 1 (a program) for one
 * kind of cheat (EvadeAC 1.7.0). Inputs are {@link Features}, scaled with the training set's mean and spread.
 * Runs in microseconds, on the server, with no cloud.
 */
public final class Model {
    public final String name;
    final int n, h;
    final double[] mean, sd, b1, w2;
    final double[][] w1;
    double b2;
    /** Added to the output before the sigmoid; set by {@link #calibrate} so 0.9 means "rarer than 1 in N fair windows". */
    double shift;
    /** Free text about how it was trained (shown in the menu). */
    public String note = "";

    public Model(String name, int n, int h) {
        this.name = name;
        this.n = n;
        this.h = h;
        mean = new double[n];
        sd = new double[n];
        java.util.Arrays.fill(sd, 1);
        w1 = new double[h][n];
        b1 = new double[h];
        w2 = new double[h];
    }

    public double score(double[] f) {
        double[] a = hidden(f);
        double z = b2 + shift;
        for (int j = 0; j < h; j++) z += w2[j] * a[j];
        return 1 / (1 + Math.exp(-z));
    }

    /**
     * Makes the model stricter (never looser) until no more than maxShare of the given fair windows reach the
     * threshold. Returns the shift used.
     */
    public double calibrate(List<double[]> fair, double threshold, double maxShare) {
        if (fair.isEmpty()) return shift;
        double[] z = new double[fair.size()];
        double old = shift;
        shift = 0;
        for (int i = 0; i < z.length; i++) {
            double p = score(fair.get(i));
            p = Math.min(1 - 1e-12, Math.max(1e-12, p));
            z[i] = Math.log(p / (1 - p));
        }
        java.util.Arrays.sort(z);
        double q = z[Math.min(z.length - 1, (int) Math.floor(z.length * (1 - maxShare)))];
        double want = Math.log(threshold / (1 - threshold));
        shift = Math.min(0, want - q - 1e-6);
        return shift - old;
    }
    double[] hidden(double[] f) {
        double[] a = new double[h];
        for (int j = 0; j < h; j++) {
            double z = b1[j];
            for (int i = 0; i < n; i++) z += w1[j][i] * (f[i] - mean[i]) / sd[i];
            a[j] = Math.tanh(z);
        }
        return a;
    }

    // ---------------------------------------------------------------- training (Adam, L2, class-balanced)

    public static Model train(String name, List<double[]> x, List<Integer> y, int hidden, int epochs, long seed) {
        int n = x.get(0).length;
        Model m = new Model(name, n, hidden);
        for (int i = 0; i < n; i++) {
            double s = 0, ss = 0;
            for (double[] r : x) { s += r[i]; ss += r[i] * r[i]; }
            m.mean[i] = s / x.size();
            m.sd[i] = Math.max(1e-3, Math.sqrt(Math.max(0, ss / x.size() - m.mean[i] * m.mean[i])));
        }
        Random r = new Random(seed);
        for (int j = 0; j < hidden; j++) {
            for (int i = 0; i < n; i++) m.w1[j][i] = r.nextGaussian() * Math.sqrt(1.0 / n);
            m.w2[j] = r.nextGaussian() * Math.sqrt(1.0 / hidden);
        }
        int pos = 0;
        for (int v : y) pos += v;
        double wPos = x.size() / (2.0 * Math.max(1, pos)), wNeg = x.size() / (2.0 * Math.max(1, x.size() - pos));
        int P = hidden * n + hidden + hidden + 1;
        double[] mo = new double[P], ve = new double[P];
        double lr = 0.01, b1m = 0.9, b2m = 0.999, l2 = 1e-4;
        int t = 0, batch = 64;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < x.size(); i++) order.add(i);
        for (int ep = 0; ep < epochs; ep++) {
            java.util.Collections.shuffle(order, r);
            for (int s = 0; s < order.size(); s += batch) {
                double[] gr = new double[P];
                int e = Math.min(order.size(), s + batch);
                for (int q = s; q < e; q++) {
                    int idx = order.get(q);
                    double[] f = x.get(idx);
                    double[] a = m.hidden(f);
                    double z = m.b2;
                    for (int j = 0; j < hidden; j++) z += m.w2[j] * a[j];
                    double p = 1 / (1 + Math.exp(-z));
                    double wt = y.get(idx) == 1 ? wPos : wNeg;
                    double dz = (p - y.get(idx)) * wt;
                    int k = 0;
                    for (int j = 0; j < hidden; j++) {
                        double da = dz * m.w2[j] * (1 - a[j] * a[j]);
                        for (int i = 0; i < n; i++) gr[k++] += da * (f[i] - m.mean[i]) / m.sd[i];
                    }
                    for (int j = 0; j < hidden; j++) gr[k++] += dz * m.w2[j] * (1 - a[j] * a[j]);
                    for (int j = 0; j < hidden; j++) gr[k++] += dz * a[j];
                    gr[k] += dz;
                }
                t++;
                int k = 0;
                double bs = e - s;
                for (int j = 0; j < hidden; j++) for (int i = 0; i < n; i++, k++) m.w1[j][i] -= step(gr[k] / bs + l2 * m.w1[j][i], mo, ve, k, t, lr, b1m, b2m);
                for (int j = 0; j < hidden; j++, k++) m.b1[j] -= step(gr[k] / bs, mo, ve, k, t, lr, b1m, b2m);
                for (int j = 0; j < hidden; j++, k++) m.w2[j] -= step(gr[k] / bs + l2 * m.w2[j], mo, ve, k, t, lr, b1m, b2m);
                m.b2 -= step(gr[k] / bs, mo, ve, k, t, lr, b1m, b2m);
            }
        }
        return m;
    }

    private static double step(double g, double[] mo, double[] ve, int k, int t, double lr, double b1, double b2) {
        mo[k] = b1 * mo[k] + (1 - b1) * g;
        ve[k] = b2 * ve[k] + (1 - b2) * g * g;
        double mh = mo[k] / (1 - Math.pow(b1, t)), vh = ve[k] / (1 - Math.pow(b2, t));
        return lr * mh / (Math.sqrt(vh) + 1e-8);
    }

    // ---------------------------------------------------------------- text form (resource ai/models.txt or plugins/EvadeAC/ai/models.txt)

    public String toText() {
        StringBuilder s = new StringBuilder();
        s.append("model ").append(name).append(' ').append(n).append(' ').append(h).append('\n');
        s.append("note ").append(note.replace('\n', ' ')).append('\n');
        s.append("mean").append(join(mean)).append('\n');
        s.append("sd").append(join(sd)).append('\n');
        for (int j = 0; j < h; j++) s.append("w1").append(join(w1[j])).append('\n');
        s.append("b1").append(join(b1)).append('\n');
        s.append("w2").append(join(w2)).append('\n');
        s.append("b2 ").append(fmt(b2)).append('\n');
        s.append("shift ").append(fmt(shift)).append('\n');
        s.append("end\n");
        return s.toString();
    }

    private static String join(double[] a) {
        StringBuilder s = new StringBuilder();
        for (double v : a) s.append(' ').append(fmt(v));
        return s.toString();
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6g", v);
    }

    /** Reads every model in the text. */
    public static List<Model> parse(String text) {
        List<Model> out = new ArrayList<>();
        Model m = null;
        int row = 0;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");
            switch (p[0]) {
                case "model" -> {
                    m = new Model(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]));
                    row = 0;
                }
                case "note" -> m.note = line.length() > 5 ? line.substring(5) : "";
                case "mean" -> fill(m.mean, p);
                case "sd" -> fill(m.sd, p);
                case "w1" -> fill(m.w1[row++], p);
                case "b1" -> fill(m.b1, p);
                case "w2" -> fill(m.w2, p);
                case "b2" -> m.b2 = Double.parseDouble(p[1]);
                case "shift" -> m.shift = Double.parseDouble(p[1]);
                case "end" -> {
                    if (m != null) out.add(m);
                    m = null;
                }
                default -> {}
            }
        }
        return out;
    }

    private static void fill(double[] a, String[] p) {
        for (int i = 0; i < a.length; i++) a[i] = Double.parseDouble(p[i + 1]);
    }
}
