package net.evadeclient.clips.core;

/**
 * Streaming sample-rate converter for interleaved stereo sound (a 16-point windowed sinc, so music stays clean):
 * used when the speakers switch to a device that runs at another rate than the stream ffmpeg was told about.
 */
final class Resampler {
    private static final int HALF = 8, TAPS = HALF * 2, PHASES = 512;
    /** Input frames per output frame. */
    private final double step;
    private final float[][] kernel = new float[PHASES + 1][TAPS];
    /** The last {@link #TAPS} input frames, before the ones handed over next. */
    private float[] held = new float[TAPS * 2];
    /** Where the next output frame lies, in input frames from the start of {@link #held}. */
    private double pos = HALF;

    Resampler(int from, int to) {
        step = from / (double) to;
        double cutoff = 0.94 * Math.min(1, to / (double) from);
        for (int p = 0; p <= PHASES; p++) {
            double sum = 0;
            for (int k = 0; k < TAPS; k++) {
                double x = k - (HALF - 1) - p / (double) PHASES, a = Math.PI * x * cutoff;
                double window = 0.5 + 0.5 * Math.cos(Math.PI * Math.max(-1, Math.min(1, x / HALF)));
                double v = (Math.abs(a) < 1e-9 ? 1 : Math.sin(a) / a) * window;
                kernel[p][k] = (float) v;
                sum += v;
            }
            for (int k = 0; k < TAPS; k++) kernel[p][k] /= (float) sum;
        }
    }

    /** Converts {@code frames} frames; returns the output frames, as interleaved stereo of exactly the right length. */
    float[] convert(float[] in, int frames) {
        int have = held.length / 2, total = have + frames;
        float[] all = java.util.Arrays.copyOf(held, total * 2);
        System.arraycopy(in, 0, all, have * 2, frames * 2);
        int n = (int) Math.max(0, Math.ceil((total - HALF - pos) / step));
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            int base = (int) pos;
            float[] k = kernel[(int) Math.round((pos - base) * PHASES)];
            float l = 0, r = 0;
            for (int j = 0, at = (base - (HALF - 1)) * 2; j < TAPS; j++, at += 2) {
                l += all[at] * k[j];
                r += all[at + 1] * k[j];
            }
            out[i * 2] = l;
            out[i * 2 + 1] = r;
            pos += step;
        }
        int drop = Math.max(0, Math.min(total, (int) pos - HALF));
        held = java.util.Arrays.copyOfRange(all, drop * 2, total * 2);
        pos -= drop;
        return out;
    }
}
