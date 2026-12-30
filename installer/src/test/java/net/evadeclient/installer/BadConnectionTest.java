package net.evadeclient.installer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Pages that stop halfway, a connection that's gone for a moment, a full drive and damaged downloads. */
class BadConnectionTest {
    private ServerSocket server;
    private final byte[] file = new byte[1 << 20];
    private final AtomicInteger asked = new AtomicInteger();
    private long stall;
    private long[] waits;
    private volatile int refuse;

    @TempDir Path dir;

    @BeforeEach
    void start() throws Exception {
        new Random(3).nextBytes(file);
        stall = InstallerCore.PAGE_STALL_MS;
        waits = InstallerCore.RESUME_WAITS;
        System.setProperty("evade.test.loopbackDownloads", "true");
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try { Socket s = server.accept(); Thread w = new Thread(() -> serve(s)); w.setDaemon(true); w.start(); } catch (IOException e) { return; }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void serve(Socket s) {
        try (s) {
            StringBuilder head = new StringBuilder();
            while (head.indexOf("\r\n\r\n") < 0) { int c = s.getInputStream().read(); if (c < 0) return; head.append((char) c); }
            OutputStream out = s.getOutputStream();
            if (head.indexOf("GET /page") == 0) {
                // the headers and half the page, then nothing more
                out.write("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n{\"half\":".getBytes(StandardCharsets.US_ASCII));
                out.flush();
                Thread.sleep(30_000);
                return;
            }
            int n = asked.incrementAndGet();
            if (n > 1 && n <= 1 + refuse) return; // the network is away: closed without an answer
            int from = 0;
            var m = java.util.regex.Pattern.compile("(?i)range: bytes=(\\d+)-").matcher(head);
            if (m.find()) from = Integer.parseInt(m.group(1));
            out.write(((from > 0 ? "HTTP/1.1 206 Partial Content" : "HTTP/1.1 200 OK") + "\r\nContent-Length: " + (file.length - from) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(file, from, n == 1 && refuse >= 0 ? file.length / 2 : file.length - from);
            out.flush();
        } catch (IOException | InterruptedException ignored) { }
    }

    @AfterEach
    void stop() throws Exception { server.close(); InstallerCore.PAGE_STALL_MS = stall; InstallerCore.RESUME_WAITS = waits; }

    private String url(String p) { return "http://127.0.0.1:" + server.getLocalPort() + p; }

    private String sha() throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file)); }

    @Test
    void aPageThatStopsHalfwayIsGivenUpOn() {
        InstallerCore.PAGE_STALL_MS = 500;
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertThrows(IOException.class, () -> new InstallerCore().getJson(url("/page"))));
    }

    @Test
    void aShortDropCarriesOn() throws Exception {
        InstallerCore.RESUME_WAITS = new long[]{0, 50, 100, 150};
        refuse = 2;
        Path to = dir.resolve("f.jar");
        new InstallerCore().download(url("/f"), to, sha(), "SHA-256", 0, 1, (f, m) -> { });
        assertArrayEquals(file, Files.readAllBytes(to));
        assertTrue(asked.get() >= 4);
    }

    @Test
    void aLongDropStopsWithNothingLeftBehind() throws Exception {
        InstallerCore.RESUME_WAITS = new long[]{0, 20};
        refuse = 1000;
        Path to = dir.resolve("f.jar");
        IOException e = assertThrows(IOException.class, () -> new InstallerCore().download(url("/f"), to, sha(), "SHA-256", 0, 1, (f, m) -> { }));
        assertTrue(e.getMessage().contains("Check your connection"), e.getMessage());
        try (var s = Files.list(dir)) { assertEquals(0, s.count()); }
    }

    @Test
    void aDamagedDownloadNeverReplacesTheGoodFile() throws Exception {
        refuse = -1;
        Path to = Files.writeString(dir.resolve("f.jar"), "good");
        assertThrows(InstallerCore.ChecksumMismatch.class, () -> new InstallerCore().download(url("/f"), to, "0".repeat(64), "SHA-256", 0, 1, (f, m) -> { }));
        assertEquals("good", Files.readString(to));
        try (var s = Files.list(dir)) { assertEquals(1, s.count()); }
    }

    @Test
    void aFullDriveIsNamed() {
        assertTrue(InstallerCore.diskFull(dir.resolve("x"), new IOException("There is not enough space on the disk")));
        assertTrue(InstallerCore.diskFull(dir.resolve("x"), new IOException("No space left on device")));
        assertFalse(InstallerCore.diskFull(dir.resolve("x"), new IOException("Connection reset")));
    }
}
