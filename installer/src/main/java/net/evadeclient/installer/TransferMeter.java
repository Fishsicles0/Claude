package net.evadeclient.installer;

import java.util.ArrayDeque;

/**
 * Counts the bytes an install or update downloads, for the "34.2 MB · 4.1 MB/s · about 10 s left" line under its
 * progress. Download threads {@link #add} as data arrives; the UI reads {@link #total} and {@link #speed} (the rate
 * over the last two seconds, so it follows real changes without jittering). Thread-safe.
 */
final class TransferMeter {
    private static final long WINDOW_MS = 2000;
    private long total;
    private long startedAt;
    /** {time ms, total at that time}, about every 100 ms, covering the last {@link #WINDOW_MS}. */
    private final ArrayDeque<long[]> samples = new ArrayDeque<>();
    /** Progress fraction samples for the time-left estimate: {time ms, fraction × 1e6}. */
    private final ArrayDeque<long[]> fractions = new ArrayDeque<>();
    private double etaSmooth = -1;
    /** Fixed readings for the screenshot renderer (negative: measure). */
    private double fixedSpeed = -1, fixedEta = -1;

    /** Screenshots: show these numbers instead of measuring. */
    synchronized void fix(long bytes, double speed, double eta) {
        total = bytes;
        fixedSpeed = speed;
        fixedEta = eta;
    }

    synchronized void reset() {
        total = 0;
        fixedSpeed = fixedEta = -1;
        startedAt = System.currentTimeMillis();
        samples.clear();
        fractions.clear();
        etaSmooth = -1;
    }

    synchronized void add(long n) {
        if (n <= 0) return;
        total += n;
        long now = System.currentTimeMillis();
        long[] last = samples.peekLast();
        if (last == null || now - last[0] >= 100) samples.addLast(new long[]{now, total});
        else last[1] = total;
        while (samples.size() > 2 && now - samples.peekFirst()[0] > WINDOW_MS) samples.removeFirst();
    }

    synchronized long total() { return total; }

    /** Bytes per second over the last two seconds; 0 once nothing has arrived for that long. */
    synchronized double speed() {
        if (fixedSpeed >= 0) return fixedSpeed;
        long now = System.currentTimeMillis();
        long[] first = samples.peekFirst(), last = samples.peekLast();
        if (first == null || now - last[0] > WINDOW_MS) return 0;
        long span = now - first[0];
        if (span < 300) return 0;
        return (last[1] - first[1]) * 1000.0 / span;
    }

    /**
     * Seconds left, judged from how fast the progress fraction moved over the last few seconds (the install's
     * steps aren't all downloads, so bytes alone can't say). Smoothed; negative while it can't tell yet.
     */
    synchronized double etaSeconds(double fraction) {
        if (fixedEta >= 0) return fixedEta;
        long now = System.currentTimeMillis();
        long f = Math.round(fraction * 1e6);
        long[] last = fractions.peekLast();
        if (last == null || now - last[0] >= 200) fractions.addLast(new long[]{now, f});
        while (fractions.size() > 2 && now - fractions.peekFirst()[0] > 6000) fractions.removeFirst();
        long[] first = fractions.peekFirst();
        if (now - startedAt < 1500 || fraction < 0.04 || fraction >= 0.999 || first == null) return -1;
        double rate = (f - first[1]) / 1e6 / Math.max(0.001, (now - first[0]) / 1000.0);
        if (rate <= 1e-4) return etaSmooth;
        double eta = (1 - fraction) / rate;
        etaSmooth = etaSmooth < 0 ? eta : etaSmooth + (eta - etaSmooth) * 0.08;
        return etaSmooth;
    }
}
