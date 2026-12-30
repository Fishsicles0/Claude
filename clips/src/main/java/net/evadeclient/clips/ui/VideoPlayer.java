package net.evadeclient.clips.ui;

import net.evadeclient.clips.core.Ffmpeg;
import net.evadeclient.clips.core.Library;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Plays a video by streaming decoded frames and PCM audio out of ffmpeg. Audio drives the clock (so A/V stay in
 * sync); without audio the wall clock does. Playback speed is applied to both, so slow-motion segments can be
 * previewed as they'll export.
 */
public final class VideoPlayer {
    public interface Listener { void frame(BufferedImage img, double time); default void ended() {} }

    private static final int RATE = 48000;

    private Path file;
    private double duration, fps = 30;
    private boolean hasAudio;
    private int audioTracks = 1;
    /** Extra video filter for the preview (the clip's color effect), so what you see is what exports. */
    private volatile String videoFilter = "";
    private int w = 960, h = 540;
    private int srcW = 1920, srcH = 1080;
    /** The screen area (in real screen pixels) the picture is shown in, or 0 = not known yet. */
    private int boxW, boxH;
    /** Most pixels decoded per frame: frames come through a pipe, so a 4K screen doesn't get 4K frames. */
    private static final int MAX_PIXELS = 2560 * 1440;
    private final Listener listener;

    private final AtomicInteger generation = new AtomicInteger();
    private volatile boolean playing;
    private volatile double time;
    private volatile double speed = 1;
    private volatile float volume = 1;
    private volatile boolean muted;
    /** The edit's own sound settings (its Volume and Mute), on top of the preview's monitor volume and mute. */
    private volatile float editGain = 1;
    private volatile boolean editMute;
    /** Level of each audio track (game, mic, voice chat), as the export mixes them; null = all at 1. */
    private volatile double[] trackGains;
    /** Extra gain at a source time (the edit's fades), or null. */
    private volatile java.util.function.DoubleUnaryOperator gainAt;
    private final List<Process> procs = new ArrayList<>();
    /** Restarts playback a moment after rapid changes (track levels, seeks while playing) instead of on every one. */
    private final javax.swing.Timer restart = new javax.swing.Timer(250, e -> resume());
    private final javax.swing.Timer seekLater = new javax.swing.Timer(120, e -> resume());
    private long lastStart;
    /** Where a debounced seek will restart playback (-1 = none). */
    private volatile double pendingSeek = -1;

    // still-frame requests while paused (only the newest one runs)
    private final Object stillLock = new Object();
    private Double pendingStill;
    private boolean stillBusy;

    public VideoPlayer(Listener listener) {
        this.listener = listener;
        restart.setRepeats(false);
        seekLater.setRepeats(false);
    }

    private void resume() {
        double t = pendingSeek >= 0 ? pendingSeek : time;
        if (playing) play(t, speed);
        pendingSeek = -1;
    }

    public void open(Path file, double duration, double fps, boolean hasAudio, int srcW, int srcH) {
        restart.stop();
        seekLater.stop();
        pendingSeek = -1;
        stop();
        this.file = file;
        this.duration = duration;
        this.fps = Math.min(60, fps > 0 ? fps : 30);
        this.hasAudio = hasAudio;
        this.srcW = Math.max(1, srcW);
        this.srcH = Math.max(1, srcH);
        fitSize();
        time = 0;
        showFrame(0);
    }

    /**
     * Decodes frames at exactly the size they are shown on screen (in real pixels, so display scaling counts), so
     * painting a frame is a plain copy. Scaling a 1280x720 frame on the Swing thread took ~13 ms a frame on the
     * software pipeline Clips uses on Windows, most of a 60 FPS frame's time, which made playback stutter.
     */
    private void fitSize() {
        double k = boxW > 0 && boxH > 0 ? Math.min(boxW / (double) srcW, boxH / (double) srcH)
                : Math.min(1, Math.min(1280.0 / srcW, 720.0 / srcH));
        double cap = Math.sqrt(MAX_PIXELS / (srcW * k * srcH * k));
        if (cap < 1) k *= cap;
        w = Math.max(2, (int) (srcW * k) & ~1);
        h = Math.max(2, (int) (srcH * k) & ~1);
    }

    /**
     * The screen area the picture fits in, in real screen pixels. A new size takes effect a moment later (a window
     * being resized restarts playback once, not on every step); until then the old frames are scaled to fit.
     */
    public void setDisplayBox(int bw, int bh) {
        if (bw <= 0 || bh <= 0 || (bw == boxW && bh == boxH)) return;
        int ow = w, oh = h;
        boxW = bw;
        boxH = bh;
        if (file == null) { fitSize(); return; }
        fitSize();
        if (w == ow && h == oh) return;
        if (playing) restart.restart(); else showFrame(time);
    }

    /** Size frames are decoded at. */
    public int frameWidth() { return w; }
    public int frameHeight() { return h; }

    public boolean isPlaying() { return playing; }
    /** Whether a file is loaded (false after {@link #close()}). */
    public boolean isOpen() { return file != null; }
    public double time() { double p = pendingSeek; return p >= 0 ? p : time; }
    public double duration() { return duration; }
    public double speed() { return speed; }
    public void setVolume(float v) { volume = v; }
    /** With 2 tracks (game + mic) the preview plays both mixed. */
    public void setAudioTracks(int n) { audioTracks = Math.max(1, n); }

    public void setVideoFilter(String f) {
        String nf = f == null ? "" : f;
        if (nf.equals(videoFilter)) return;
        videoFilter = nf;
        if (playing) play(time, speed); else showFrame(time);
    }
    public void setMuted(boolean m) { muted = m; }

    /** The edit's Volume (1 = as recorded) and Mute, so the preview sounds like the export. */
    public void setEditGain(float master, boolean mute) { editGain = Math.max(0, master); editMute = mute; }

    /** The edit's fades as a gain at each source time (null = none). */
    public void setGainAt(java.util.function.DoubleUnaryOperator f) { gainAt = f; }

    /**
     * Each audio track's level (game, mic, voice chat), as the export mixes them. Changing them while playing
     * restarts the sound a moment later, so dragging a slider doesn't restart it on every step.
     */
    public void setTrackGains(double[] g) {
        double[] old = trackGains;
        if (java.util.Arrays.equals(old, g)) return;
        trackGains = g == null ? null : g.clone();
        if (playing && audioTracks >= 2) restart.restart();
    }

    /** Starts playing from {@code from} at {@code speed} (0.25 .. 4). */
    public void play(double from, double speed) {
        if (file == null) return;
        restart.stop();
        seekLater.stop();
        pendingSeek = -1;
        lastStart = System.nanoTime();
        stop();
        this.speed = speed;
        time = Math.max(0, Math.min(from, duration - 0.02));
        playing = true;
        int gen = generation.incrementAndGet();
        double start = time;
        long wallStart = System.nanoTime();
        SourceDataLine[] line = new SourceDataLine[1];

        // Audio.
        if (hasAudio) {
            Thread at = new Thread(() -> runAudio(gen, start, speed, line), "player-audio");
            at.setDaemon(true);
            at.start();
        }
        SmoothClock sc = new SmoothClock(start, speed, wallStart);
        Thread vt = new Thread(() -> runVideo(gen, start, speed, sc, line), "player-video");
        vt.setDaemon(true);
        vt.start();
    }

    public void pause() {
        restart.stop();
        seekLater.stop();
        double p = pendingSeek;
        pendingSeek = -1;
        stop();
        if (p >= 0) { time = p; showFrame(p); }
    }

    private void stop() {
        playing = false;
        generation.incrementAndGet();
        synchronized (procs) {
            for (Process p : procs) p.destroyForcibly();
            procs.clear();
        }
    }

    public void close() { restart.stop(); seekLater.stop(); pendingSeek = -1; stop(); file = null; }

    /**
     * Seeks; keeps playing if it was playing, otherwise shows the frame at {@code t}. While playing, seeks that
     * come faster than every 120 ms (dragging) restart playback once they settle instead of each time.
     */
    public void seek(double t) {
        t = Math.max(0, Math.min(t, Math.max(0, duration - 0.02)));
        if (playing) {
            if (System.nanoTime() - lastStart < 120_000_000L) {
                pendingSeek = t;
                seekLater.restart();
            } else play(t, speed);
        }
        else { time = t; showFrame(t); }
    }

    // ------------------------------------------------------------------ decoding

    private Process spawn(List<String> args) throws IOException {
        Process p = Ffmpeg.builder(args).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        synchronized (procs) { procs.add(p); }
        return p;
    }

    private void runVideo(int gen, double start, double speed, SmoothClock sc, SourceDataLine[] line) {
        Process p = null;
        int fw = w, fh = h;
        FineTimer.acquire();
        try {
            p = spawn(List.of("-loglevel", "error", "-ss", Library.fmt(start), "-i", file.toString(), "-an",
                    "-vf", "fps=" + Library.fmt(fps) + ",scale=" + fw + ":" + fh + ":flags=bicubic" + (videoFilter.isEmpty() ? "" : "," + videoFilter),
                    "-f", "rawvideo", "-pix_fmt", "bgr24", "-"));
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(p.getInputStream(), 1 << 20));
            int frameBytes = fw * fh * 3;
            // Four frames, reused in turn: the UI paints one while the next ones are decoded into the others.
            BufferedImage[] ring = new BufferedImage[4];
            for (int i = 0; i < ring.length; i++) ring[i] = new BufferedImage(fw, fh, BufferedImage.TYPE_3BYTE_BGR);
            int slot = 0;
            long n = 0;
            // Start the picture with the sound (it takes a moment to open), not ahead of it.
            if (hasAudio) {
                long t0 = System.nanoTime();
                while (line[0] == null && generation.get() == gen && System.nanoTime() - t0 < 400_000_000L) Thread.sleep(2);
            }
            sc.restart(start, System.nanoTime());
            while (generation.get() == gen) {
                BufferedImage img = ring[slot];
                slot = (slot + 1) % ring.length;
                byte[] dst = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
                try { in.readFully(dst, 0, frameBytes); } catch (EOFException eof) { break; }
                double ft = start + n / fps;
                n++;
                // Wait until the clock reaches this frame: sleep until just before it (with Windows' 1 ms timer on,
                // see FineTimer), then wait the last moment out exactly, so frames come out evenly spaced.
                while (generation.get() == gen) {
                    double clock = sc.now(audioPos(start, speed, line[0]), System.nanoTime());
                    double ahead = (ft - clock) / speed;
                    if (ahead <= 0.0005) break;
                    if (ahead > 0.003) Thread.sleep(Math.min(20, (long) (ahead * 1000) - 2));
                    else Thread.yield();
                }
                if (generation.get() != gen) break;
                double clock = sc.now(audioPos(start, speed, line[0]), System.nanoTime());
                if (clock - ft > 0.25) continue; // way behind: drop the frame
                time = ft;
                listener.frame(img, ft);
            }
            if (generation.get() == gen) {
                // Let the audio drain, then report the end.
                playing = false;
                time = Math.min(duration, time);
                listener.ended();
            }
        } catch (Exception e) {
            if (generation.get() == gen) playing = false;
        } finally {
            FineTimer.release();
            if (p != null) p.destroyForcibly();
        }
    }

    /**
     * Windows wakes sleeping threads on a ~15.6 ms tick unless an app asks for a finer one, so a 16 ms wait for the
     * next frame could last 31 ms and frames came out unevenly (the same cause as the old choppy capture). While a
     * clip plays, Clips asks for 1 ms ticks (timeBeginPeriod, what video players do) and gives them back after.
     */
    static final class FineTimer {
        private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
        private static int users;

        static synchronized void acquire() {
            if (WINDOWS && users++ == 0) call("timeBeginPeriod");
        }

        static synchronized void release() {
            if (WINDOWS && users > 0 && --users == 0) call("timeEndPeriod");
        }

        private static void call(String fn) {
            try {
                com.sun.jna.Function.getFunction("winmm", fn, com.sun.jna.Function.ALT_CONVENTION).invokeInt(new Object[]{1});
            } catch (Throwable ignored) {
                // no JNA or winmm: playback still works, just with coarser timing
            }
        }
    }

    /** Where the sound card is in the clip, or NaN when there's no sound playing. */
    private static double audioPos(double start, double speed, SourceDataLine line) {
        if (line == null) return Double.NaN;
        try { return start + line.getMicrosecondPosition() / 1e6 * speed; } catch (Exception e) { return Double.NaN; }
    }

    /**
     * The playback clock. It runs on the computer's own steady clock and follows the sound gently: a sound card's
     * position moves in steps (10-30 ms on Windows) and starts a moment after the picture, and timing frames straight
     * off it released them in bunches, so video looked choppy even when the file was smooth. Only a real gap (a stall
     * of over 120 ms) is jumped at once.
     */
    public static final class SmoothClock {
        private final double speed;
        private double base;
        private long baseWall;
        private boolean synced;

        public SmoothClock(double start, double speed, long wallStart) { this.speed = speed; base = start; baseWall = wallStart; }

        public synchronized void restart(double at, long nowNs) { base = at; baseWall = nowNs; synced = false; }

        public synchronized double now(double audio, long nowNs) {
            double est = base + (nowNs - baseWall) / 1e9 * speed;
            if (Double.isNaN(audio)) return est;
            double err = audio - est;
            if (!synced || Math.abs(err) > 0.12) {
                synced = true;
                base = audio;
                baseWall = nowNs;
                return audio;
            }
            base += err * 0.02;
            return est;
        }
    }

    private void runAudio(int gen, double start, double speed, SourceDataLine[] lineOut) {
        Process p = null;
        SourceDataLine line = null;
        try {
            StringBuilder af = new StringBuilder("aresample=" + RATE);
            double s = speed;
            while (s < 0.5) { af.append(",atempo=0.5"); s /= 0.5; }
            if (Math.abs(s - 1) > 1e-6) af.append(",atempo=").append(Library.fmt(s));
            List<String> args = new ArrayList<>(List.of("-loglevel", "error", "-ss", Library.fmt(start), "-i", file.toString(), "-vn"));
            if (audioTracks >= 2) {
                // every track at the edit's level for it, mixed the way the export mixes them
                double[] g = trackGains;
                StringBuilder graph = new StringBuilder(), in = new StringBuilder();
                for (int i = 0; i < audioTracks; i++) {
                    double v = g != null && i < g.length ? Math.max(0, g[i]) : 1;
                    graph.append("[0:a:").append(i).append("]volume=").append(Library.fmt(v)).append("[t").append(i).append("];");
                    in.append("[t").append(i).append("]");
                }
                args.addAll(List.of("-filter_complex", graph + in.toString() + "amix=inputs=" + audioTracks + ":normalize=0," + af + "[pa]", "-map", "[pa]"));
            }
            else args.addAll(List.of("-af", af.toString()));
            args.addAll(List.of("-f", "s16le", "-ac", "2", "-ar", String.valueOf(RATE), "-"));
            p = spawn(args);
            AudioFormat fmt = new AudioFormat(RATE, 16, 2, true, false);
            line = AudioSystem.getSourceDataLine(fmt);
            line.open(fmt, RATE / 5 * 4); // ~200 ms buffer
            InputStream in = p.getInputStream();
            byte[] buf = new byte[4096];
            boolean started = false;
            long frames = 0;
            int r;
            while (generation.get() == gen && (r = in.readNBytes(buf, 0, buf.length)) > 0) {
                r -= r % 4;
                // monitor volume x the edit's volume, mute and fades (at this buffer's moment of the source)
                float v = muted || editMute ? 0 : volume * editGain;
                java.util.function.DoubleUnaryOperator env = gainAt;
                if (env != null && v > 0) v *= (float) Math.max(0, Math.min(1, env.applyAsDouble(start + frames / (double) RATE * speed)));
                frames += r / 4;
                if (v != 1f) {
                    for (int i = 0; i + 1 < r; i += 2) {
                        int sample = (short) ((buf[i] & 0xff) | (buf[i + 1] << 8));
                        sample = Math.max(-32768, Math.min(32767, Math.round(sample * v)));
                        buf[i] = (byte) sample;
                        buf[i + 1] = (byte) (sample >> 8);
                    }
                }
                line.write(buf, 0, r);
                if (!started) {
                    line.start();
                    lineOut[0] = line;
                    started = true;
                }
            }
            if (generation.get() == gen) line.drain();
        } catch (Exception e) {
            // No audio device (e.g. headless): the video falls back to the wall clock.
        } finally {
            lineOut[0] = null;
            if (line != null) { line.stop(); line.close(); }
            if (p != null) p.destroyForcibly();
        }
    }

    /** Decodes a single frame (paused / scrubbing). Rapid requests collapse to the newest. */
    public void showFrame(double t) {
        if (file == null) return;
        synchronized (stillLock) {
            pendingStill = t;
            if (stillBusy) return;
            stillBusy = true;
        }
        Thread th = new Thread(() -> {
            while (true) {
                double want;
                synchronized (stillLock) {
                    if (pendingStill == null) { stillBusy = false; return; }
                    want = pendingStill;
                    pendingStill = null;
                }
                if (playing) continue;
                BufferedImage img = null;
                // Past the last picture (the sound can go on a little longer) the last one is shown.
                for (double back : Library.LOOK_BACK) {
                    img = decodeStill(want, back);
                    if (img != null || playing || file == null || want - back <= 0) break;
                }
                if (img != null && !playing) listener.frame(img, want);
            }
        }, "player-still");
        th.setDaemon(true);
        th.start();
    }

    /** The frame at {@code t}, or with {@code back} > 0 the last one there is from that much earlier on; null for none. */
    private BufferedImage decodeStill(double t, double back) {
        Process p = null;
        int fw = w, fh = h;
        try {
            double at = Math.max(0, Math.min(t, duration - 0.05) - back);
            p = Ffmpeg.builder(List.of("-loglevel", "error", "-ss", Library.fmt(at), "-i", file.toString(), "-an", "-frames:v", back > 0 ? "100000" : "1",
                    "-vf", "scale=" + fw + ":" + fh + ":flags=lanczos" + (videoFilter.isEmpty() ? "" : "," + videoFilter), "-f", "rawvideo", "-pix_fmt", "bgr24", "-"))
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            BufferedImage img = new BufferedImage(fw, fh, BufferedImage.TYPE_3BYTE_BGR);
            byte[] dst = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
            InputStream in = p.getInputStream();
            byte[] next = back > 0 ? new byte[dst.length] : dst;
            boolean any = false;
            while (in.readNBytes(next, 0, next.length) == next.length) {
                any = true;
                if (back == 0) break;
                System.arraycopy(next, 0, dst, 0, dst.length);
                if (playing) break;
            }
            return any ? img : null;
        } catch (Exception e) {
            return null;
        } finally {
            if (p != null) p.destroyForcibly();
        }
    }
}
