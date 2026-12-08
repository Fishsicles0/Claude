package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.evadeclient.command.CommandManager;
import net.evadeclient.gui.BenchmarkResultScreen;
import net.evadeclient.module.mods.Performance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

/**
 * {@code .bench scene}: a benchmark anyone can repeat. Evade makes a new world with a fixed seed (always the same
 * landscape), waits for it to load, then flies the camera on a fixed path for 60 seconds: one slow circle around the
 * spawn, 30 blocks up, looking along the way, with a gentle rise and fall. Then the world is closed and deleted, and a
 * result card shows the average FPS, 1% and 0.1% lows, the graphics, processor and settings, and a share code.
 *
 * <p>It only runs in its own temporary singleplayer world (in spectator mode, at noon, with clear weather), so the
 * camera path never touches a server. The flight part can also run where you are (tests, {@link #flyHere}).
 * Render thread only.
 */
public final class BenchmarkScene {
    private BenchmarkScene() {}

    public static final int DEFAULT_SECONDS = 60;
    /** The world's name and the fixed seed. */
    public static final String WORLD_NAME = "Evade Benchmark";
    public static final long SEED = 2_511_240_025L;
    /** Seconds spent at the start of the path before measuring (chunks load and build, the JIT warms up). */
    static final int WARMUP_TICKS = 60;
    static final double RADIUS = 48, HEIGHT = 30, BOB = 6;
    /**
     * In the scene's own world, the warm-up first flies the whole path once (so every chunk along it is generated and
     * built), then waits until no chunk is loading and every section is built (at most {@link #SETTLE_MAX_TICKS}).
     * Without this the measured flight included world generation, which showed up as very low 1% and 0.1% lows on
     * laptops and integrated graphics.
     */
    static final int SCOUT_TICKS = 300, SETTLE_TICKS = 40, SETTLE_MAX_TICKS = 20 * 45;

    private enum Phase { IDLE, LOADING, WARMUP, FLYING }

    private static Phase phase = Phase.IDLE;
    private static int seconds = DEFAULT_SECONDS, ticks;
    /** The scene's own world (closed and deleted at the end) or the current one ({@link #flyHere}). */
    private static boolean ownWorld;
    private static String worldDir;
    private static double cx, cy, cz;
    private static long flightStart;
    private static Result last;
    private static int scout, settled, settleLeft, lastChunks;
    /** Benchmark's last result before the flight (a cancelled flight leaves it unchanged). */
    private static Benchmark.Result before;
    /** Null: nothing this session (the label then shows the last run from bench.txt, or "Run (60 s)"). */
    private static String status;
    /** The last line of bench.txt, read once (the history survives restarts; the status line didn't). */
    private static String history;
    private static boolean historyRead;
    /** Until when a click from the menu in a world is armed ("Click again to leave and run"). */
    private static long armedUntil;
    /** A world of ours that couldn't be deleted yet (its save was still closing): retried each tick. */
    private static String pendingDelete;
    private static int deleteTries;
    /** Old scene worlds are looked for once a session. */
    private static boolean swept;
    /** Marks a world as the scene's own, so it can be deleted later if the game closed mid-run. */
    static final String MARKER = "evade-benchmark-scene.txt";

    /** A finished run, with what it ran on. */
    public record Result(double avgFps, double low1, double low01, int frames, double seconds, String gpu, String cpu,
                         String mode, String resolution, int renderDistance, String renderScale, String version) {
        /** A short code to share: "EVB1-" then the result, URL-safe Base64. */
        public String shareCode() {
            String raw = String.join("|", "1", fmt(avgFps), fmt(low1), fmt(low01), Integer.toString(frames), fmt(seconds),
                    clean(gpu), clean(cpu), clean(mode), clean(resolution), Integer.toString(renderDistance), clean(renderScale), clean(version));
            return "EVB1-" + Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        private static String fmt(double d) { return String.format(Locale.ROOT, "%.1f", d); }

        private static String clean(String s) { return s == null ? "" : s.replace('|', '/'); }

        /** A share code read back, or null when it isn't one. */
        public static Result decode(String code) {
            if (code == null || !code.strip().startsWith("EVB1-")) return null;
            try {
                String raw = new String(Base64.getUrlDecoder().decode(code.strip().substring(5)), StandardCharsets.UTF_8);
                String[] p = raw.split("\\|", -1);
                if (p.length != 13 || !p[0].equals("1")) return null;
                return new Result(Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Integer.parseInt(p[4]), Double.parseDouble(p[5]), p[6], p[7], p[8], p[9], Integer.parseInt(p[10]), p[11], p[12]);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    public static boolean running() { return phase != Phase.IDLE; }

    public static Result last() { return last; }

    public static String status() {
        return switch (phase) {
            case LOADING -> "Making the world…";
            case WARMUP -> "Loading the scene…";
            case FLYING -> String.format(Locale.ROOT, "Flying... %d s left", Math.max(0, seconds - (System.nanoTime() - flightStart) / 1_000_000_000L));
            default -> {
                if (System.currentTimeMillis() < armedUntil) yield "Click again: leave this world and run";
                if (status != null) yield status;
                String h = lastFromHistory();
                yield h != null ? h + " (click to run again)" : "Run it (60 s)";
            }
        };
    }

    /** "Last run: 152 FPS average, 88 1% low" from the newest bench.txt line, or null. */
    static String lastFromHistory() {
        if (!historyRead) {
            historyRead = true;
            try {
                java.nio.file.Path f = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("bench.txt");
                if (java.nio.file.Files.isRegularFile(f)) {
                    java.util.List<String> lines = java.nio.file.Files.readAllLines(f, StandardCharsets.UTF_8);
                    for (int i = lines.size() - 1; i >= 0 && history == null; i--) history = parseHistory(lines.get(i));
                }
            } catch (Exception e) {
                EvadeClient.LOG.debug("Benchmark scene: couldn't read bench.txt", e);
            }
        }
        return history;
    }

    /** One bench.txt line ("2026-12-07 18:02  avg 94.3  1%low 61.0 ...") as a status, or null. */
    public static String parseHistory(String line) {
        var m = java.util.regex.Pattern.compile("^(\\d{4}-\\d{2}-\\d{2}) \\d{2}:\\d{2}\\s+avg ([0-9.]+)\\s+1%low ([0-9.]+)").matcher(line.strip());
        if (!m.find()) return null;
        try {
            return String.format(Locale.ROOT, "Last run %s: %.0f FPS average, %.0f 1%% low", m.group(1).substring(5),
                    Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The Benchmark Scene row's button in the Evade menu. Before, a click in a world did nothing visible (it was
     * refused because the menu was open). Now the first click in a world arms it ("Click again..."), the second
     * closes the menu and runs it; on the title screen one click runs it; while it runs, a click stops it.
     */
    public static void clickFromMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (running()) { cancel(); return; }
        if (mc.level != null && System.currentTimeMillis() >= armedUntil) { armedUntil = System.currentTimeMillis() + 5000; return; }
        armedUntil = 0;
        if (mc.level != null) mc.setScreen(null);
        start(DEFAULT_SECONDS);
    }

    // ------------------------------------------------------------------ start

    /** {@code .bench scene [seconds] [confirm]}. In a world it asks for "confirm" first, since the world is left. */
    public static void command(String[] a) {
        Minecraft mc = Minecraft.getInstance();
        int secs = DEFAULT_SECONDS;
        boolean confirm = false;
        for (int i = 2; i < a.length; i++) {
            if (a[i].equalsIgnoreCase("confirm")) confirm = true;
            else try { secs = Integer.parseInt(a[i]); } catch (NumberFormatException ignored) {}
        }
        if (running()) { CommandManager.print("§cThe benchmark scene is already running (.bench stop to end it)."); return; }
        if (mc.level != null && !confirm) {
            CommandManager.print("§7The benchmark scene runs in a new temporary world, so this " + (mc.isLocalServer() ? "world is saved and closed" : "leaves the server") + ".");
            CommandManager.print("§7Type §d.bench scene confirm§7 to go ahead.");
            return;
        }
        start(secs);
    }

    /** Leaves the current world (if any), makes the scene's world and runs it for {@code secs} seconds. */
    public static boolean start(int secs) {
        Minecraft mc = Minecraft.getInstance();
        if (running() || Benchmark.running()) return false;
        if (mc.level != null && mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            Notifications.push("Benchmark scene", "Leave your world first, then run it from the menu, or type .bench scene confirm", false);
            return false;
        }
        seconds = Math.max(10, Math.min(120, secs));
        ownWorld = true;
        status = null;
        phase = Phase.LOADING;
        ticks = 0;
        if (mc.level != null) mc.disconnectFromWorld(Component.literal("Starting the Evade benchmark scene"));
        mc.schedule(BenchmarkScene::createWorld);
        return true;
    }

    private static void createWorld() {
        Minecraft mc = Minecraft.getInstance();
        try {
            //#if MC26
            //$$ LevelSettings info = new LevelSettings(WORLD_NAME, GameType.SPECTATOR,
            //$$         new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            //#else
            LevelSettings info = new LevelSettings(WORLD_NAME, GameType.SPECTATOR, false, Difficulty.PEACEFUL, true,
                    new GameRules(FeatureFlags.DEFAULT_FLAGS), WorldDataConfiguration.DEFAULT);
            //#endif
            sweepOldWorlds(mc);
            worldDir = net.minecraft.util.FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), WORLD_NAME, "");
            mc.createWorldOpenFlows().createFreshLevel(worldDir, info, new WorldOptions(SEED, true, false),
                    WorldPresets::createNormalWorldDimensions, new TitleScreen());
        } catch (Exception e) {
            EvadeClient.LOG.error("Benchmark scene: couldn't create the world", e);
            fail("Couldn't create the benchmark world");
        }
    }

    /** Runs only the flight, where you are now (tests; a world you're in with nothing open). */
    public static boolean flyHere(int secs) {
        Minecraft mc = Minecraft.getInstance();
        if (running() || Benchmark.running() || mc.player == null || mc.level == null) return false;
        seconds = Math.max(3, Math.min(120, secs));
        ownWorld = false;
        worldDir = null;
        beginWarmup(mc, 20);
        return true;
    }

    public static void cancel() {
        if (!running()) return;
        if (Benchmark.running()) Benchmark.cancel();
        Benchmark.setQuiet(false);
        boolean own = ownWorld;
        phase = Phase.IDLE;
        status = "Stopped";
        if (own) leaveAndDelete();
    }

    private static void fail(String why) {
        phase = Phase.IDLE;
        status = why;
        Benchmark.setQuiet(false);
        Notifications.push("Benchmark scene", why, false);
    }

    // ------------------------------------------------------------------ every client tick and frame

    /** From the client tick (registered once). */
    public static void tick(Minecraft mc) {
        if (pendingDelete != null && mc.level == null && mc.getSingleplayerServer() == null && tryDelete(mc, pendingDelete)) pendingDelete = null;
        switch (phase) {
            case LOADING -> {
                if (++ticks > 20 * 120) { fail("The world took too long to load"); return; }
                if (mc.player == null || mc.level == null || mc.screen != null || mc.getSingleplayerServer() == null) return;
                markOwn(mc);
                beginWarmup(mc, WARMUP_TICKS);
            }
            case WARMUP -> {
                if (mc.player == null || mc.level == null) { fail("Stopped: the world closed"); return; }
                if (ownWorld) holdNoonAndClear(mc.getSingleplayerServer());
                if (ownWorld && scout > 0) {
                    // One unmeasured lap: every chunk on the path loads before the clock starts.
                    scout--;
                    pose(mc, 1.0 - scout / (double) SCOUT_TICKS);
                    return;
                }
                pose(mc, 0);
                if (ownWorld && settleLeft > 0) {
                    settleLeft--;
                    int chunks = mc.level.getChunkSource().getLoadedChunksCount();
                    boolean quiet = chunks == lastChunks && mc.levelRenderer.hasRenderedAllSections();
                    lastChunks = chunks;
                    settled = quiet ? settled + 1 : 0;
                    if (settled < SETTLE_TICKS) return;
                    settleLeft = 0;
                }
                if (--ticks > 0) return;
                Benchmark.setQuiet(true);
                before = Benchmark.last();
                if (!Benchmark.start(seconds, false)) { fail("Couldn't start measuring"); return; }
                flightStart = System.nanoTime();
                phase = Phase.FLYING;
            }
            case FLYING -> {
                if (ownWorld) holdNoonAndClear(mc.getSingleplayerServer());
                if (Benchmark.running()) {
                    if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
                        cancel();
                        Notifications.push("Benchmark scene", "Stopped: a menu opened during the flight", false);
                    }
                    return;
                }
                finish(mc);
            }
            default -> { }
        }
    }

    /** From {@link Benchmark}'s frame hook while the flight is measured: the camera follows the path. */
    static void onFrame(long elapsedNanos, long durationNanos) {
        if (phase != Phase.FLYING) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) pose(mc, Math.min(1.0, elapsedNanos / (double) durationNanos));
    }

    private static void beginWarmup(Minecraft mc, int warmupTicks) {
        cx = Math.floor(mc.player.getX()) + 0.5;
        cz = Math.floor(mc.player.getZ()) + 0.5;
        int ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(cx), (int) Math.floor(cz));
        cy = Math.max(ground, mc.level.getSeaLevel()) + HEIGHT;
        ticks = warmupTicks;
        scout = SCOUT_TICKS;
        settled = 0;
        settleLeft = SETTLE_MAX_TICKS;
        lastChunks = -1;
        phase = Phase.WARMUP;
        pose(mc, 0);
    }

    /**
     * The camera at fraction {@code t} (0..1) of the flight: one circle of {@link #RADIUS} blocks around the start,
     * rising and falling {@link #BOB} blocks twice per lap, looking along the path and a little down.
     */
    static void pose(Minecraft mc, double t) {
        double a = 2 * Math.PI * t;
        double x = cx + RADIUS * Math.cos(a) - RADIUS, z = cz + RADIUS * Math.sin(a), y = cy + BOB * Math.sin(2 * a);
        // Direction of travel (-sin a, cos a); Minecraft's yaw 0 looks along +Z, 90 along -X.
        float yaw = (float) Math.toDegrees(Math.atan2(Math.sin(a), Math.cos(a)));
        float pitch = (float) (12 + 6 * Math.cos(2 * a));
        var p = mc.player;
        p.setDeltaMovement(0, 0, 0);
        p.getAbilities().flying = true;
        p.snapTo(x, y, z, yaw, pitch);
        p.setYHeadRot(yaw);
        p.setYBodyRot(yaw);
    }

    private static void holdNoonAndClear(IntegratedServer server) {
        if (server == null) return;
        server.execute(() -> {
            var w = server.overworld();
            if (w == null) return;
            //#if MC26
            //$$ w.dimensionType().defaultClock().ifPresent(clock -> {
            //$$     if (w.getDefaultClockTime() % 24000 != 6000) server.clockManager().setTotalTicks(clock, 6000);
            //$$ });
            //$$ if (w.isRaining() || w.isThundering()) server.setWeatherParameters(1_000_000, 0, false, false);
            //#else
            if (w.getDayTime() % 24000 != 6000) w.setDayTime(6000);
            if (w.isRaining() || w.isThundering()) w.setWeatherParameters(1_000_000, 0, false, false);
            //#endif
        });
    }

    private static void finish(Minecraft mc) {
        Benchmark.setQuiet(false);
        Benchmark.Result r = Benchmark.last();
        boolean own = ownWorld;
        phase = Phase.IDLE;
        if (r == null || r == before || r.frames() < 10) {
            status = r == before ? "Stopped" : "Too few frames to measure";
            if (own) leaveAndDelete();
            return;
        }
        Performance p = Performance.active();
        String scale = p == null || p.renderScale.get() >= 100 ? "100%"
                : p.renderScale.getInt() + "% " + Upscaler.Mode.of(p.upscale.get()).label;
        var fb = mc.getWindow();
        last = new Result(r.avgFps(), r.low1(), r.low01(), r.frames(), r.seconds(), GpuInfo.shortName(), GpuInfo.cpuName(),
                p == null ? "Performance off" : p.fpsMode.get(), fb.getWidth() + "x" + fb.getHeight(),
                mc.options.renderDistance().get(), scale, EvadeClient.VERSION);
        status = String.format(Locale.ROOT, "%.0f FPS average, %.0f 1%% low (click to run again)", last.avgFps(), last.low1());
        EvadeClient.LOG.info("Benchmark scene: {}", last);
        Benchmark.Stutter st = Benchmark.lastStutter();
        if (st != null) {
            CommandManager.print(st.describe());
            EvadeClient.LOG.info("Benchmark scene stutter: {}", st);
        }
        if (own) {
            leaveAndDelete();
            mc.setScreen(new BenchmarkResultScreen(mc.screen, last));
        }
    }

    /**
     * Closes the scene's world and deletes it. Before, the delete ran while the world's save was still closing, failed
     * on its lock, and every run left another "Evade Benchmark (n)" world behind. Now a failed delete is retried each
     * tick for up to a minute once the world has fully closed.
     */
    private static void leaveAndDelete() {
        Minecraft mc = Minecraft.getInstance();
        String dir = worldDir;
        worldDir = null;
        if (mc.level != null) mc.disconnectFromWorld(Component.literal("Benchmark finished"));
        if (dir == null) return;
        if (mc.getSingleplayerServer() != null || !tryDelete(mc, dir)) { pendingDelete = dir; deleteTries = 0; }
    }

    /** Deletes the world folder {@code dir}; false while it can't be yet (gives up quietly after about a minute). */
    private static boolean tryDelete(Minecraft mc, String dir) {
        try (var session = mc.getLevelSource().createAccess(dir)) {
            session.deleteLevel();
            EvadeClient.LOG.info("Benchmark scene: deleted its world {}", dir);
            return true;
        } catch (Exception e) {
            if (++deleteTries < 1200) return false;
            EvadeClient.LOG.warn("Benchmark scene: couldn't delete the world {}", dir, e);
            return true;
        }
    }

    /** Leaves a marker in the scene's world folder, so a world left by a crash or a closed game is cleaned up later. */
    private static void markOwn(Minecraft mc) {
        if (!ownWorld || worldDir == null) return;
        try {
            java.nio.file.Files.writeString(mc.getLevelSource().getBaseDir().resolve(worldDir).resolve(MARKER),
                    "Made by Evade's benchmark scene; deleted after the run.\n");
        } catch (Exception e) {
            EvadeClient.LOG.debug("Benchmark scene: couldn't mark {}", worldDir, e);
        }
    }

    /**
     * Deletes scene worlds left behind (once a session, before making a new one): folders named "Evade Benchmark" or
     * "Evade Benchmark (n)" that carry the scene's marker, or (worlds from before the marker) whose level.dat names
     * the world "Evade Benchmark" and has the scene's fixed seed. Nothing else is touched.
     */
    static void sweepOldWorlds(Minecraft mc) {
        if (swept) return;
        swept = true;
        java.nio.file.Path base = mc.getLevelSource().getBaseDir();
        try (var dirs = java.nio.file.Files.list(base)) {
            for (java.nio.file.Path d : (Iterable<java.nio.file.Path>) dirs::iterator) {
                String name = d.getFileName().toString();
                if (!java.nio.file.Files.isDirectory(d) || !isSceneName(name) || !isSceneWorld(d)) continue;
                try (var session = mc.getLevelSource().createAccess(name)) {
                    session.deleteLevel();
                    EvadeClient.LOG.info("Benchmark scene: deleted a world left by an earlier run, {}", name);
                } catch (Exception e) {
                    EvadeClient.LOG.warn("Benchmark scene: couldn't delete the old world {}", name, e);
                }
            }
        } catch (Exception e) {
            EvadeClient.LOG.debug("Benchmark scene: couldn't look for old worlds", e);
        }
    }

    public static boolean isSceneName(String folder) {
        return folder.equals(WORLD_NAME) || folder.matches(java.util.regex.Pattern.quote(WORLD_NAME) + " \\(\\d+\\)");
    }

    private static boolean isSceneWorld(java.nio.file.Path dir) {
        if (java.nio.file.Files.isRegularFile(dir.resolve(MARKER))) return true;
        try {
            var tag = net.minecraft.nbt.NbtIo.readCompressed(dir.resolve("level.dat"), net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var data = tag.getCompoundOrEmpty("Data");
            long seed = data.getCompoundOrEmpty("WorldGenSettings").getLongOr("seed", 0L);
            return WORLD_NAME.equals(data.getStringOr("LevelName", "")) && seed == SEED;
        } catch (Exception e) {
            return false;
        }
    }
}
