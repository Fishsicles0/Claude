package net.evadeclient.clips.core;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * "What you hear": game and desktop sound recorded straight from the speakers, with no Stereo Mix or virtual cable.
 *
 * <p>A {@link Source} (on Windows, {@link WasapiLoopback}) hands over whatever the speakers played; this streams it to
 * ffmpeg as 32-bit float stereo over a local connection ({@code -f f32le -i tcp://127.0.0.1:port}), to every capture
 * ffmpeg that connects (the replay buffer, and a recording with its own bitrate). The output always runs at exactly
 * real time: when nothing is playing the speakers deliver nothing, so silence is filled in, and if the device
 * delivers in a burst after a pause the stream never runs more than a fraction of a second ahead. That keeps the
 * sound in step with the video however long the quiet stretches are.
 */
public final class LoopbackAudio {
    /** Somewhere sound comes from. Everything is called on the pump thread. */
    public interface Source {
        int rate();
        /** Copies what has been played since the last call, as interleaved stereo frames; returns frames, or -1 if the device went away. */
        int read(float[] stereo) throws Exception;
        void close();
    }

    /** What ffmpeg needs to read the stream. */
    public record Stream(int port, int rate) {
        public List<String> ffmpegInput() {
            return input(rate, port);
        }
    }

    /**
     * ffmpeg's options to read a sound stream on {@code port}. Its format is given in full, so ffmpeg has nothing to
     * find out by listening first: newer versions otherwise listen for five seconds per source before anything is
     * recorded, and never start when the source goes quiet meanwhile.
     */
    static List<String> input(int rate, int port) {
        return List.of("-f", "f32le", "-ar", String.valueOf(rate), "-ch_layout", "stereo", "-probesize", "32", "-i", "tcp://127.0.0.1:" + port);
    }

    /** Self-test only: {@link #input}. */
    public static List<String> testInput(int port) { return input(48_000, port); }

    private static final int MAX_FRAMES = 48_000; // one second per read, at most
    /** Running Windows streams by what they record ("speakers", or one program's sound), and when one last failed. */
    private static final java.util.Map<String, LoopbackAudio> streams = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> failedAt = new java.util.HashMap<>();

    /** Opens a source; may fail. */
    public interface Opener { Source open() throws Exception; }

    private final Supplier<Source> factory;
    private final ServerSocket server;
    private final List<Client> clients = new CopyOnWriteArrayList<>();

    /**
     * One ffmpeg reading the stream, with its own writer thread and a queue of at most {@link #CLIENT_QUEUE} chunks
     * (about two seconds), so one that stops reading never holds up the others. What a reader misses while its queue
     * is full comes to it as silence of the same length, so its sound stays in step with its picture; hanging up on
     * it instead ended the sound and then the whole capture. Only one that takes nothing at all for
     * {@link #GONE_MS} is let go.
     */
    private final class Client {
        final Socket socket;
        final OutputStream out;
        final java.util.concurrent.ArrayBlockingQueue<Chunk> queue = new java.util.concurrent.ArrayBlockingQueue<>(CLIENT_QUEUE);
        volatile boolean open = true;
        /** When it last took something. */
        volatile long tookAt = System.nanoTime();
        /** Frames it missed since its queue filled up (pump thread only). */
        long missed;

        Client(Socket socket) throws IOException {
            this.socket = socket;
            this.out = new BufferedOutputStream(socket.getOutputStream(), 1 << 14);
            Thread t = new Thread(this::run, "speaker audio writer");
            t.setDaemon(true);
            t.start();
        }

        void offer(byte[] chunk) {
            if (!open) return;
            if (queue.offer(new Chunk(missed, chunk))) {
                if (missed > 0) System.err.println("[clips] a sound reader was stuck; " + missed * 1000 / Math.max(1, rate) + " ms of its sound is silent");
                missed = 0;
                return;
            }
            missed += chunk.length / 8;
            if (System.nanoTime() - tookAt > GONE_MS * 1_000_000L) close("took nothing for " + GONE_MS / 1000 + " seconds");
        }

        private void run() {
            try {
                while (open) {
                    Chunk c = queue.poll(500, TimeUnit.MILLISECONDS);
                    if (c == null) { tookAt = System.nanoTime(); continue; }
                    for (long left = c.silentFrames * 8; left > 0; left -= SILENCE.length) {
                        out.write(SILENCE, 0, (int) Math.min(left, SILENCE.length));
                        tookAt = System.nanoTime();
                    }
                    out.write(c.sound);
                    tookAt = System.nanoTime();
                    if (queue.isEmpty()) out.flush();
                }
            } catch (IOException | InterruptedException e) {
                // that capture stopped
            } finally {
                close(null);
            }
        }

        void close(String why) {
            if (!open) return;
            open = false;
            if (why != null) System.err.println("[clips] dropped a sound reader that " + why);
            clients.remove(this);
            queue.clear();
            // The socket, not the stream: closing the stream would first flush into a reader that isn't reading,
            // and block. Closing the socket also wakes the writer thread if it's stuck in a write.
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    /** Chunks a reader may have waiting: the pump sends one about every 10 ms, so this is about two seconds. */
    static final int CLIENT_QUEUE = 200;
    static final int GONE_MS = 30_000;
    private static final byte[] SILENCE = new byte[1 << 14];
    /** Sound for a reader, after {@code silentFrames} frames it missed. */
    private record Chunk(long silentFrames, byte[] sound) {}
    private volatile boolean running = true;
    private volatile int rate;
    private volatile String error;
    /** Frames sent since the stream started, and when that was (for the real-time pacing). */
    private volatile long sent;
    private long startNanos;
    /** Silence sent since the device last delivered: what a late delivery overlaps with. */
    private long filled;

    private LoopbackAudio(Supplier<Source> factory) throws IOException {
        this.factory = factory;
        this.server = new ServerSocket(0, 8, InetAddress.getLoopbackAddress());
    }

    /**
     * The Windows speakers as a stream, started on first use and kept running (opening the device takes a moment,
     * and capture restarts often). Null when it isn't available: not Windows, or the device couldn't be opened
     * (tried again after a minute).
     */
    public static synchronized Stream windows() {
        return Ffmpeg.WINDOWS ? windowsStream("speakers", WasapiLoopback::open) : null;
    }

    /**
     * One program's sound (Windows 10 2022 builds and Windows 11): with {@code include}, only what {@code pid}
     * plays; without, everything else. Null where Windows can't do that. Streams for an earlier game are stopped.
     */
    public static synchronized Stream windowsApp(long pid, boolean include) {
        if (!Ffmpeg.WINDOWS) return null;
        String prefix = "app:" + pid + ":";
        streams.entrySet().removeIf(e -> {
            boolean stale = e.getKey().startsWith("app:") && !e.getKey().startsWith(prefix);
            if (stale) e.getValue().stop();
            return stale;
        });
        return windowsStream(prefix + include, () -> WasapiLoopback.openProcess(pid, include));
    }

    /**
     * A voice chat app's sound (its whole process tree), for the Voice chat track: no virtual cable needed. Windows 10
     * (2022 builds) and 11 only; null elsewhere. Streams for an earlier run of the app are stopped.
     */
    public static synchronized Stream windowsVoice(long pid) {
        if (!Ffmpeg.WINDOWS) return null;
        String key = "voice:" + pid;
        streams.entrySet().removeIf(e -> {
            boolean stale = e.getKey().startsWith("voice:") && !e.getKey().equals(key);
            if (stale) e.getValue().stop();
            return stale;
        });
        return windowsStream(key, () -> WasapiLoopback.openProcess(pid, true));
    }

    private static Stream windowsStream(String key, Opener opener) {
        LoopbackAudio l = streams.get(key);
        if (l != null && l.running) return l.stream();
        Long failed = failedAt.get(key);
        if (failed != null && System.currentTimeMillis() - failed < 60_000) return null;
        try {
            l = start(() -> {
                try { return opener.open(); } catch (Throwable t) { throw new IllegalStateException(t.getMessage(), t); }
            });
            streams.put(key, l);
            return l.stream();
        } catch (Exception e) {
            System.err.println("[clips] " + key + " sound recording unavailable: " + e.getMessage());
            failedAt.put(key, System.currentTimeMillis());
            streams.remove(key);
            return null;
        }
    }

    /** Whether "what you hear" works on this PC (opens the device once if it isn't running yet). */
    public static boolean windowsAvailable() { return windows() != null; }

    /** Starts streaming from {@code factory}'s source; throws if the first open fails. */
    public static LoopbackAudio start(Supplier<Source> factory) throws Exception {
        LoopbackAudio l = new LoopbackAudio(factory);
        CountDownLatch opened = new CountDownLatch(1);
        Thread pump = new Thread(() -> l.pump(opened), "speaker audio");
        pump.setDaemon(true);
        pump.start();
        if (!opened.await(5, TimeUnit.SECONDS) || l.rate == 0) {
            l.stop();
            throw new IOException(l.error != null ? l.error : "the speakers didn't open in time");
        }
        Thread accept = new Thread(l::acceptLoop, "speaker audio clients");
        accept.setDaemon(true);
        accept.start();
        return l;
    }

    public Stream stream() { return new Stream(server.getLocalPort(), rate); }

    public void stop() {
        running = false;
        try { server.close(); } catch (IOException ignored) {}
        for (Client c : clients) c.close(null);
        clients.clear();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = server.accept();
                s.setTcpNoDelay(true);
                s.setSendBufferSize(1 << 18);
                clients.add(new Client(s));
            } catch (IOException e) {
                if (!running) return;
            }
        }
    }

    private void pump(CountDownLatch opened) {
        Source src = null;
        Resampler resampler = null;
        float[] buf = new float[MAX_FRAMES * 2];
        long retryAt = 0, retryMs = 0;
        try {
            while (running) {
                if (src == null && System.nanoTime() >= retryAt) {
                    try {
                        src = factory.get();
                        if (rate == 0) {
                            rate = src.rate();
                            startNanos = System.nanoTime();
                        }
                        // ffmpeg is told the stream's rate once, so a device with another rate is converted to it
                        resampler = src.rate() == rate ? null : new Resampler(src.rate(), rate);
                        if (resampler != null) System.err.println("[clips] speakers changed to " + src.rate() + " Hz; converting to " + rate + " Hz");
                    } catch (RuntimeException e) {
                        error = e.getMessage();
                        if (rate == 0) return; // the first open failed: start() reports it
                    } finally {
                        opened.countDown();
                    }
                }
                int n = 0;
                float[] sound = buf;
                long before = System.nanoTime();
                if (src != null) {
                    try {
                        n = src.read(buf);
                    } catch (Exception e) {
                        n = -1;
                    }
                    if (n > 0) {
                        retryMs = 0;
                        if (resampler != null) {
                            sound = resampler.convert(buf, n);
                            n = sound.length / 2;
                        }
                    }
                }
                if (n < 0) { // unplugged, or another device became the default: open that one
                    src.close();
                    src = null;
                    n = 0;
                }
                if (src == null && System.nanoTime() >= retryAt) {
                    // At once the first time, then at longer and longer intervals while there's nothing to open.
                    retryAt = System.nanoTime() + retryMs * 1_000_000L;
                    retryMs = Math.min(2000, retryMs == 0 ? 250 : retryMs * 2);
                }
                pace(sound, n, before);
                Thread.sleep(10);
            }
        } catch (InterruptedException ignored) {
        } finally {
            if (src != null) src.close();
            opened.countDown();
        }
    }

    /**
     * Sends {@code n} frames, keeping the stream at real time: silence for gaps, and when a delivery comes late, only
     * what silence hasn't already stood in for. (Sending all of it left the sound trailing the picture from then on.)
     * Only what was missing by {@code before}, when the device was asked, is a gap: sound that played since then (a busy
     * PC can hold this thread up in between) is still waiting in the device, and silence would take its place.
     */
    void pace(float[] buf, int n, long before) {
        long expected = (System.nanoTime() - startNanos) * rate / 1_000_000_000L;
        if (expected - sent > 10L * rate) {
            // The PC slept. Captures start over after that, so carry on from here instead of sending hours of silence.
            startNanos += (expected - sent) * 1_000_000_000L / rate;
            expected = sent;
        }
        long due = Math.min(expected, (before - startNanos) * rate / 1_000_000_000L);
        int from = 0;
        if (n > 0) {
            long ahead = sent + n - expected;
            from = (int) Math.max(0, Math.min(n, Math.min(filled, ahead)));
            // Nothing past 100 ms ahead (a device whose clock runs fast).
            n = (int) Math.max(from, Math.min(n, from + expected + rate / 10 - sent));
            filled = 0;
        }
        if (n > from) send(buf, from, n - from);
        long behind = due - sent;
        if (behind > rate / 20) { // more than 50 ms with nothing played: fill with silence
            int fill = (int) Math.min(behind, MAX_FRAMES);
            send(new float[fill * 2], 0, fill);
            filled += fill;
        }
    }

    private void send(float[] buf, int from, int frames) {
        sent += frames;
        if (clients.isEmpty()) return;
        ByteBuffer b = ByteBuffer.allocate(frames * 8).order(ByteOrder.LITTLE_ENDIAN);
        b.asFloatBuffer().put(buf, from * 2, frames * 2);
        byte[] bytes = b.array();
        for (Client c : clients) c.offer(bytes);
    }

    /** Frames streamed so far (for tests). */
    public long sentFrames() { return sent; }
}
