package com.evaderaid.guard.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The benchmark (EvadeAC 1.7.0), done the way mlsac.net/benchmark does it: cut recordings into fight windows,
 * score each window 0..1, count a window as caught at 0.9 or more, and measure fair players as the share of their
 * windows that reach 0.9. On top of that it measures what really matters on Evade Network: how many fair players
 * would ever get an alert, after the buffer (several confident windows close together).
 */
public final class Bench {
    public double threshold = 0.9;
    /** Buffer rule used live: this many windows at or above the threshold within bufferSeconds. */
    public int bufferWindows = 4;
    public int bufferSeconds = 60;

    public record Row(String label, int sessions, int windows, int caught, double windowRate, double medianCoverage,
                      int sessionsAlerted, double perModel0, double perModel1, double perModel2) {}

    public final Map<String, Row> rows = new LinkedHashMap<>();

    public void run(Ensemble e, List<Recording> recs) {
        Map<String, List<Recording>> byLabel = new LinkedHashMap<>();
        for (Recording r : recs) byLabel.computeIfAbsent(r.label, k -> new ArrayList<>()).add(r);
        for (var en : byLabel.entrySet()) {
            Map<String, List<double[]>> sessions = new LinkedHashMap<>(); // session -> {startMs, max score, s0, s1, s2}
            int windows = 0, caught = 0;
            int[] per = new int[3];
            for (Recording r : en.getValue()) {
                double[] s = e.score(r.ticks);
                if (s == null) continue;
                windows++;
                double mx = Math.max(s[0], Math.max(s[1], s[2]));
                if (mx >= threshold) caught++;
                for (int i = 0; i < 3; i++) if (s[i] >= threshold) per[i]++;
                sessions.computeIfAbsent(r.session.isEmpty() ? r.player : r.session, k -> new ArrayList<>()).add(new double[]{r.start, mx});
            }
            List<Double> cov = new ArrayList<>();
            int alerted = 0;
            for (List<double[]> l : sessions.values()) {
                int c = 0;
                for (double[] w : l) if (w[1] >= threshold) c++;
                cov.add(l.isEmpty() ? 0 : c / (double) l.size());
                if (buffered(l)) alerted++;
            }
            double w = Math.max(1, windows);
            rows.put(en.getKey(), new Row(en.getKey(), sessions.size(), windows, caught, caught / w, Features.median(cov), alerted,
                    per[0] / w, per[1] / w, per[2] / w));
        }
    }

    boolean buffered(List<double[]> l) {
        List<Double> hits = new ArrayList<>();
        for (double[] w : l) if (w[1] >= threshold) hits.add(w[0]);
        hits.sort(Double::compare);
        // overlapping windows of one moment count once: keep hits at least 2 s apart
        List<Double> apart = new ArrayList<>();
        for (double h : hits) if (apart.isEmpty() || h - apart.get(apart.size() - 1) >= 2000) apart.add(h);
        hits = apart;
        for (int i = 0; i + bufferWindows - 1 < hits.size(); i++)
            if (hits.get(i + bufferWindows - 1) - hits.get(i) <= bufferSeconds * 1000L) return true;
        return false;
    }

    public String table() {
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "threshold %.2f, alert after %d confident windows within %d s%n", threshold, bufferWindows, bufferSeconds));
        s.append(String.format(Locale.ROOT, "%-22s %8s %8s %9s %9s %9s %8s %8s %8s%n", "label", "sessions", "windows", ">=thr", "coverage", "alerted",
                "aura", "trigger", "assist"));
        for (Row r : rows.values())
            s.append(String.format(Locale.ROOT, "%-22s %8d %8d %8.2f%% %8.1f%% %4d/%-4d %7.2f%% %7.2f%% %7.2f%%%n", r.label(), r.sessions(), r.windows(),
                    r.windowRate() * 100, r.medianCoverage() * 100, r.sessionsAlerted(), r.sessions(), r.perModel0() * 100, r.perModel1() * 100, r.perModel2() * 100));
        return s.toString();
    }

    /** Groups labels: everything that isn't "legit*" is a cheat. */
    public static boolean legit(String label) {
        return label.toLowerCase(Locale.ROOT).startsWith("legit");
    }

    static Map<String, Integer> count(List<Recording> l) {
        Map<String, Integer> m = new HashMap<>();
        for (Recording r : l) m.merge(r.label, 1, Integer::sum);
        return m;
    }
}
