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
            return List.of("-f", "f32le", "-ar", String.valueOf(rate), "-ch_layout", "stereo", "-i", "tcp://127.0.0.1:" + port);
        }
    }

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
     * (about two seconds). A reader that falls further behind is dropped. Before, every reader was written to in
     * turn on the one sound thread, so a single ffmpeg that stopped reading (a stuck or ending capture) froze the
     * sound for every other capture too, and a recorder waiting on that sound piled up video frames in memory.
     */
    private final class Client {
        final Socket socket;
        final OutputStream out;
        final java.util.concurrent.ArrayBlockingQueue<byte[]> queue = new java.util.concurrent.ArrayBlockingQueue<>(CLIENT_QUEUE);
        volatile boolean open = true;

        Client(Socket socket) throws IOException {
            this.socket = socket;
            this.out = new BufferedOutputStream(socket.getOutputStream(), 1 << 14);
            Thread t = new Thread(this::run, "speaker audio writer");
            t.setDaemon(true);
            t.start();
        }

        void offer(byte[] chunk) { if (open && !queue.offer(chunk)) close("fell more than two seconds behind"); }

        private void run() {
            try {
                while (open) {
                    byte[] b = queue.poll(500, TimeUnit.MILLISECONDS);
                    if (b == null) continue;
                    out.write(b);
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
    private volatile boolean running = true;
    private volatile int rate;
    private volatile String error;
    /** Frames sent since the stream started, and when that was (for the real-time pacing). */
    private long sent, startNanos;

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
        float[] buf = new float[MAX_FRAMES * 2];
        try {
            while (running) {
                if (src == null) {
                    try {
                        src = factory.get();
                        if (rate == 0) {
                            rate = src.rate();
                            startNanos = System.nanoTime();
                        } else if (src.rate() != rate) {
                            // a different device with another rate: keep the stream's rate (ffmpeg is told it once)
                            System.err.println("[clips] speakers changed to " + src.rate() + " Hz; recording silence until capture restarts");
                            src.close();
                            src = null;
                        }
                    } catch (RuntimeException e) {
                        error = e.getMessage();
                        if (rate == 0) return; // the first open failed: start() reports it
                    } finally {
                        opened.countDown();
                    }
                }
                int n = 0;
                if (src != null) {
                    try {
                        n = src.read(buf);
                    } catch (Exception e) {
                        n = -1;
                    }
                    if (n < 0) { // device unplugged or switched: reopen the default one shortly
                        src.close();
                        src = null;
                        n = 0;
                    }
                }
                pace(buf, n);
                Thread.sleep(10);
            }
        } catch (InterruptedException ignored) {
        } finally {
            if (src != null) src.close();
            opened.countDown();
        }
    }

    /** Sends {@code n} frames, keeping the stream at real time: silence for gaps, nothing past 250 ms ahead. */
    void pace(float[] buf, int n) {
        long expected = (System.nanoTime() - startNanos) * rate / 1_000_000_000L;
        if (n > 0 && sent + n > expected + rate / 4) n = (int) Math.max(0, expected + rate / 4 - sent);
        if (n > 0) send(buf, n);
        long behind = expected - sent;
        if (behind > rate / 20) { // more than 50 ms with nothing played: fill with silence
            long fill = Math.min(behind, MAX_FRAMES);
            java.util.Arrays.fill(buf, 0, (int) fill * 2, 0f);
            send(buf, (int) fill);
        }
    }

    private void send(float[] buf, int frames) {
        sent += frames;
        if (clients.isEmpty()) return;
        ByteBuffer b = ByteBuffer.allocate(frames * 8).order(ByteOrder.LITTLE_ENDIAN);
        b.asFloatBuffer().put(buf, 0, frames * 2);
        byte[] bytes = b.array();
        for (Client c : clients) c.offer(bytes);
    }

    /** Frames streamed so far (for tests). */
    public long sentFrames() { return sent; }
}
