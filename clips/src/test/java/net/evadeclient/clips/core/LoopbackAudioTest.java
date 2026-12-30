package net.evadeclient.clips.core;

import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The speaker sound stream when things go wrong: another device, a reader that stalls, a device that's gone. */
class LoopbackAudioTest {
    /** A speaker device playing a 1 kHz tone; {@code dieAfter} seconds in, it goes away. */
    private static class Tone implements LoopbackAudio.Source {
        final int rate;
        final double dieAfter;
        final long t0 = System.nanoTime();
        /** From this second, nothing is delivered for this long; then all of it comes at once. */
        double lateAt = -1, lateFor;
        long given;

        Tone(int rate, double dieAfter) { this.rate = rate; this.dieAfter = dieAfter; }

        @Override public int rate() { return rate; }

        @Override public int read(float[] st) {
            double now = (System.nanoTime() - t0) / 1e9;
            if (now > dieAfter) return -1;
            if (lateAt >= 0 && now > lateAt && now < lateAt + lateFor) return 0;
            int n = (int) Math.min((long) (now * rate) - given, st.length / 2);
            for (int i = 0; i < n; i++) st[i * 2] = st[i * 2 + 1] = (float) (0.5 * Math.sin(2 * Math.PI * 1000 * (given + i) / rate));
            given += n;
            return n;
        }

        @Override public void close() {}
    }

    private static float[] left(InputStream in, int frames) throws Exception {
        byte[] b = new byte[frames * 8];
        new DataInputStream(in).readFully(b);
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        float[] out = new float[frames];
        for (int i = 0; i < frames; i++) out[i] = bb.getFloat(i * 8);
        return out;
    }

    private static double loudness(float[] f, int from, int to) {
        double s = 0;
        for (int i = from; i < to; i++) s += f[i] * f[i];
        return Math.sqrt(s / (to - from));
    }

    private static int risingEdges(float[] f, int from, int to) {
        int n = 0;
        for (int i = from + 1; i < to; i++) if (f[i - 1] < 0 && f[i] >= 0) n++;
        return n;
    }

    @Test void anotherDeviceAtAnotherRateKeepsItsSound() throws Exception {
        for (int other : new int[]{48_000, 96_000, 32_000}) {
            AtomicInteger opened = new AtomicInteger();
            LoopbackAudio l = LoopbackAudio.start(() -> opened.getAndIncrement() == 0 ? new Tone(44_100, 0.5) : new Tone(other, 99));
            try (Socket s = new Socket(InetAddress.getLoopbackAddress(), l.stream().port())) {
                s.setSoTimeout(5000);
                float[] f = left(s.getInputStream(), 44_100 * 2);
                assertEquals(2, opened.get(), "the new device is opened once, not over and over");
                assertEquals(0.3535, loudness(f, 44_100, 88_200), 0.02, other + " Hz: as loud as it was played");
                assertEquals(1000, risingEdges(f, 44_100, 88_200), 15, other + " Hz: at the right pitch");
            } finally { l.stop(); }
        }
    }

    @Test void aReaderThatStallsCatchesUpInStep() throws Exception {
        LoopbackAudio l = LoopbackAudio.start(() -> new Tone(48_000, 99));
        try (Socket s = new Socket()) {
            s.setReceiveBufferSize(4096);
            s.connect(new java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), l.stream().port()));
            s.setSoTimeout(1000);
            long t0 = System.nanoTime();
            Thread.sleep(6000); // ffmpeg busy: well past the two seconds that are kept for it
            float[] f = left(s.getInputStream(), 48_000 * 7);
            double took = (System.nanoTime() - t0) / 1e9;
            assertEquals(7, took, 0.4, "seven seconds of stream after seven seconds: nothing lost from the timeline");
            assertTrue(loudness(f, 48_000 * 13 / 2, 48_000 * 7) > 0.3, "the sound is back after the stall");
        } finally { l.stop(); }
    }

    @Test void aMissingDeviceIsNotHammered() throws Exception {
        AtomicInteger tries = new AtomicInteger();
        LoopbackAudio l = LoopbackAudio.start(() -> {
            if (tries.getAndIncrement() == 0) return new Tone(48_000, 0.1);
            throw new IllegalStateException("no speakers");
        });
        try {
            Thread.sleep(2100);
            assertTrue(tries.get() >= 3 && tries.get() <= 8, "tried now and then, not every 10 ms: " + tries.get());
            assertEquals(2.1, l.sentFrames() / 48_000.0, 0.2, "silence meanwhile, in real time");
        } finally { l.stop(); }
    }

    /** A busy PC holds the sound thread up for a moment, before or just after it read from the device. */
    @Test void aHeldUpPumpKeepsTheSoundThatWaited() throws Exception {
        for (boolean after : new boolean[]{false, true}) {
            Tone tone = new Tone(48_000, 99) {
                boolean held;
                @Override public int read(float[] st) {
                    boolean hold = !held && System.nanoTime() - t0 > 500_000_000L;
                    held |= hold;
                    if (hold && !after) hold();
                    int n = super.read(st);
                    if (hold && after) hold();
                    return n;
                }
                private void hold() {
                    try { Thread.sleep(450); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                }
            };
            LoopbackAudio l = LoopbackAudio.start(() -> tone);
            try (Socket s = new Socket(InetAddress.getLoopbackAddress(), l.stream().port())) {
                s.setSoTimeout(5000);
                float[] f = left(s.getInputStream(), 48_000 * 3 / 2);
                String when = after ? "held up after the read" : "held up before the read";
                assertEquals(0.3535, loudness(f, 9_600, 72_000), 0.01, when + ": no silence where the device had sound");
                assertEquals(1300, risingEdges(f, 9_600, 72_000), 5, when);
            } finally { l.stop(); }
        }
    }

    @Test void aLateDeliveryDoesNotPushTheSoundBehindThePicture() throws Exception {
        Tone tone = new Tone(48_000, 99);
        tone.lateAt = 0.5;
        tone.lateFor = 0.2;
        LoopbackAudio l = LoopbackAudio.start(() -> tone);
        long t0 = System.nanoTime();
        try {
            Thread.sleep(1500);
            double ahead = l.sentFrames() / 48_000.0 - (System.nanoTime() - t0) / 1e9;
            assertTrue(Math.abs(ahead) < 0.06, String.format("sound is %.0f ms off", ahead * 1000));
        } finally { l.stop(); }
    }
}
