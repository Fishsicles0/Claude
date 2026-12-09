package net.evadeclient.installer;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Pause / Resume on the install screen, and a dropped connection carrying on from the same byte (HTTP Range). */
class PauseResumeTest {
    private HttpServer server;
    private final byte[] file = new byte[3 << 20];
    private final AtomicInteger ranged = new AtomicInteger(), whole = new AtomicInteger();
    /** Bytes the server sends before it drops the connection (only on the first whole-file request; -1: never). */
    private volatile int dropAfter = -1;
    private volatile boolean honourRange = true;

    @TempDir Path dir;

    @BeforeEach
    void start() throws Exception {
        new Random(7).nextBytes(file);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/f.bin", ex -> {
            String range = ex.getRequestHeaders().getFirst("Range");
            int from = 0;
            if (range != null && honourRange) {
                from = Integer.parseInt(range.replaceAll("[^0-9]", ""));
                ranged.incrementAndGet();
                ex.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + (file.length - 1) + "/" + file.length);
                ex.sendResponseHeaders(206, file.length - from);
            } else {
                whole.incrementAndGet();
                ex.sendResponseHeaders(200, file.length);
            }
            try (OutputStream out = ex.getResponseBody()) {
                int limit = from == 0 && dropAfter > 0 && whole.get() == 1 ? dropAfter : file.length;
                for (int i = from; i < limit; i += 16384) {
                    out.write(file, i, Math.min(16384, limit - i));
                    out.flush();
                }
                if (limit < file.length) { ex.close(); return; }
            } catch (Exception ignored) { }
        });
        server.start();
        System.setProperty("evade.test.loopbackDownloads", "true");
    }

    @AfterEach
    void stop() { server.stop(0); InstallerCore.paused = false; }

    private String url() { return "http://127.0.0.1:" + server.getAddress().getPort() + "/f.bin"; }

    private String sha() throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file)); }

    @Test
    void pauseThenResumeGivesTheSameFile() throws Exception {
        Path target = dir.resolve("f.bin");
        AtomicInteger got = new AtomicInteger();
        String[] last = new String[1];
        InstallerCore.Progress p = new InstallerCore.Progress() {
            @Override public void update(double f, String m) { if (m != null) last[0] = m; }
            @Override public void bytes(long n) {
                // Pause a third of the way in, then resume a moment later from another thread.
                if (got.addAndGet((int) n) > file.length / 3 && !InstallerCore.paused && ranged.get() == 0) {
                    InstallerCore.paused = true;
                    new Thread(() -> { try { Thread.sleep(600); } catch (InterruptedException ignored) { } InstallerCore.paused = false; }).start();
                }
            }
        };
        new InstallerCore().download(url(), target, sha(), "SHA-256", 0, 1, p, "Test file");
        assertArrayEquals(file, Files.readAllBytes(target));
        assertEquals(1, ranged.get(), "carried on with one ranged request");
        assertTrue(got.get() < file.length + 64 * 1024 * 2, "didn't download the file twice (" + got.get() + ")");
        assertFalse(Files.exists(dir.resolve("f.bin.part")));
    }

    @Test
    void droppedConnectionCarriesOn() throws Exception {
        dropAfter = 1 << 20;
        Path target = dir.resolve("g.bin");
        new InstallerCore().download(url(), target, sha(), "SHA-256", 0, 1, new InstallerCore.Progress() {
            @Override public void update(double f, String m) { }
        }, null);
        assertArrayEquals(file, Files.readAllBytes(target));
        assertTrue(ranged.get() >= 1);
    }

    @Test
    void serverIgnoringRangeStillGivesTheRightFile() throws Exception {
        dropAfter = 1 << 20;
        honourRange = false;
        Path target = dir.resolve("h.bin");
        new InstallerCore().download(url(), target, sha(), "SHA-256", 0, 1, new InstallerCore.Progress() {
            @Override public void update(double f, String m) { }
        }, null);
        assertArrayEquals(file, Files.readAllBytes(target));
        assertEquals(2, whole.get());
    }
}
