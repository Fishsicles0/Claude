package com.evaderaid.guard.ai;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Offline: trains the three models on simulated fights, then benchmarks them on fresh fights they never saw,
 * including four cheat kinds that were left out of training on purpose.
 * <pre>java ... BenchMain train out/models.txt [sessions]   |   java ... BenchMain bench models.txt [sessions]</pre>
 */
public final class BenchMain {
    public static void main(String[] a) throws Exception {
        String mode = a.length > 0 ? a[0] : "both";
        Path models = Path.of(a.length > 1 ? a[1] : "models.txt");
        int sessions = a.length > 2 ? Integer.parseInt(a[2]) : 120;
        if (mode.equals("train") || mode.equals("both")) {
            Ensemble e = train(sessions);
            Files.writeString(models, e.toText());
            System.out.println("wrote " + models);
        }
        if (mode.equals("bench") || mode.equals("both")) {
            Ensemble e = Ensemble.of(Files.readString(models));
            List<Recording> test = data(sessions / 2, 900_000L, true);
            Bench b = new Bench();
            b.run(e, test);
            System.out.print(b.table());
            // the legit score spread, to see the margin under the threshold
            List<Double> mx = new ArrayList<>();
            for (Recording r : test) {
                if (!Bench.legit(r.label)) continue;
                double[] s = e.score(r.ticks);
                if (s != null) mx.add(Math.max(s[0], Math.max(s[1], s[2])));
            }
            double[] v = mx.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            if (v.length > 0)
                System.out.printf(Locale.ROOT, "legit max-score percentiles: p50 %.3f p90 %.3f p99 %.3f p99.9 %.3f max %.3f (n=%d)%n",
                        v[v.length / 2], v[(int) (v.length * 0.9)], v[(int) (v.length * 0.99)], v[Math.min(v.length - 1, (int) (v.length * 0.999))], v[v.length - 1], v.length);
            if (a.length > 3) {
                StringBuilder s = new StringBuilder();
                for (Recording r : test) s.append(r.encode()).append('\n');
                Files.writeString(Path.of(a[3]), s.toString());
            }
        }
    }

    static List<Recording> data(int sessions, long seedBase, boolean test) {
        List<Recording> out = new ArrayList<>();
        int k = 0;
        for (Sim.Kind kind : Sim.Kind.values()) {
            if (!test && kind.testOnly()) continue;
            int n = kind.legit() ? sessions : sessions / 2;
            for (int i = 0; i < n; i++) {
                Sim s = new Sim(kind, seedBase + (k++) * 7919L);
                String label = kind.legit() ? "legit" + (test ? "" : "") : kind.family() + (kind.testOnly() ? "-unseen" : "");
                if (test) label = kind.legit() ? "legit" : kind.name().toLowerCase(Locale.ROOT) + (kind.testOnly() ? " (unseen)" : "");
                out.addAll(s.fight(600, kind.name() + "-" + i, label));
            }
        }
        return out;
    }

    static Ensemble train(int sessions) {
        List<Recording> tr = data(sessions, 1_000L, false);
        List<double[]> fx = new ArrayList<>();
        List<String> fam = new ArrayList<>();
        for (Recording r : tr) {
            if (!Features.usable(r.ticks)) continue;
            fx.add(Features.compute(r.ticks));
            fam.add(r.label);
        }
        // a separate set of fair players, only for calibration
        List<double[]> cal = new ArrayList<>();
        for (Recording r : data(sessions / 2, 50_000_000L, false)) if (Bench.legit(r.label) && Features.usable(r.ticks)) cal.add(Features.compute(r.ticks));
        Ensemble e = new Ensemble();
        for (String kind : Ensemble.KINDS) {
            List<double[]> x = new ArrayList<>();
            List<Integer> y = new ArrayList<>();
            for (int i = 0; i < fx.size(); i++) {
                if (fam.get(i).equals("legit")) { x.add(fx.get(i)); y.add(0); }
                else if (fam.get(i).equals(kind)) { x.add(fx.get(i)); y.add(1); }
            }
            Model m = Model.train(kind, x, y, 20, 80, 42);
            int pos = 0;
            for (int v : y) pos += v;
 double sh = m.calibrate(cal, 0.9, 0.002);
            m.note = String.format(Locale.ROOT, "calibrated %+.2f on %d fair windows; ", sh, cal.size()) + "trained on " + (x.size() - pos) + " fair and " + pos + " " + kind + " simulated windows";
            e.models.put(kind, m);
            System.out.println(kind + ": " + m.note);
        }
        return e;
    }
}
