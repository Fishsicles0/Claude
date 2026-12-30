package net.evadeclient.legacy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Tells the Evade Launcher that the game is running, in the same files as the main client: {@code .evade/session.json}
 * (a beat every 5 seconds) and {@code .evade/playtime.json}. Everything stays on this computer.
 */
final class LauncherBridge {
    private LauncherBridge() {}

    private static final long STARTED = System.currentTimeMillis(), BEAT_MS = 5000;
    private static final long PID = pid();
    private static volatile String state = "menu", server, serverName, world, worldFolder;
    private static volatile boolean clean;
    private static long lastCount = STARTED;
    private static Path dir;

    static void start(File gameDir) {
        try {
            dir = gameDir.getAbsoluteFile().toPath().normalize().resolve(".evade");
            Files.createDirectories(dir);
        } catch (Exception e) {
            dir = null;
            return;
        }
        JsonObject p = read(dir.resolve("playtime.json"));
        p.addProperty("sessions", num(p, "sessions") + 1);
        write(dir.resolve("playtime.json"), p);
        Thread t = new Thread("evade-launcher-heartbeat") {
            @Override public void run() {
                while (true) {
                    beat(false);
                    try { Thread.sleep(BEAT_MS); } catch (InterruptedException e) { return; }
                }
            }
        };
        t.setDaemon(true);
        t.start();
        // A crash ends the game with System.exit: the session is marked ended but not clean.
        Runtime.getRuntime().addShutdownHook(new Thread("evade-launcher-bye") { @Override public void run() { beat(true); } });
    }

    static void closing() { clean = true; }

    /** On the client thread, once a second. */
    static void update(MinecraftClient mc) {
        if (mc.isIntegratedServerRunning() && mc.getServer() != null) {
            state = "singleplayer"; server = serverName = null;
            world = mc.getServer().getServerName(); worldFolder = mc.getServer().getLevelName();
        } else if (mc.getCurrentServerEntry() != null && mc.world != null) {
            state = "multiplayer"; server = mc.getCurrentServerEntry().address; serverName = mc.getCurrentServerEntry().name;
        } else state = "menu";
    }

    private static synchronized void beat(boolean ending) {
        if (dir == null) return;
        long now = System.currentTimeMillis();
        JsonObject o = new JsonObject();
        o.addProperty("v", 1);
        o.addProperty("pid", PID);
        o.addProperty("started", STARTED);
        o.addProperty("beat", now);
        o.addProperty("version", Evade.version);
        o.addProperty("gameDir", dir.getParent().toString());
        o.addProperty("state", state);
        if (server != null) o.addProperty("server", server);
        if (serverName != null) o.addProperty("serverName", serverName);
        if (world != null) o.addProperty("world", world);
        if (worldFolder != null) o.addProperty("worldFolder", worldFolder);
        o.addProperty("ended", ending ? now : 0);
        o.addProperty("clean", clean);
        write(dir.resolve("session.json"), o);
        JsonObject p = read(dir.resolve("playtime.json"));
        p.addProperty("totalMs", num(p, "totalMs") + Math.max(0, Math.min(now - lastCount, 2 * BEAT_MS)));
        lastCount = now;
        p.addProperty("lastPlayed", now);
        if (worldFolder != null) { p.addProperty("lastWorld", worldFolder); if (world != null) p.addProperty("lastWorldName", world); }
        if (server != null) p.addProperty("lastServer", server);
        write(dir.resolve("playtime.json"), p);
    }

    /** Java 8 has no ProcessHandle; the runtime's name is "pid@host". */
    private static long pid() {
        try { return Long.parseLong(ManagementFactory.getRuntimeMXBean().getName().split("@")[0]); } catch (RuntimeException e) { return 0; }
    }

    private static JsonObject read(Path f) {
        try { if (Files.isRegularFile(f)) return new JsonParser().parse(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject(); } catch (Exception ignored) { }
        return new JsonObject();
    }

    private static long num(JsonObject o, String k) { try { return o.has(k) ? o.get(k).getAsLong() : 0; } catch (RuntimeException e) { return 0; } }

    private static void write(Path f, JsonObject o) {
        try {
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.write(tmp, o.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) { /* the launcher just sees an older beat */ }
    }
}
