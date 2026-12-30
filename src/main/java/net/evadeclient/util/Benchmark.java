package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.evadeclient.command.CommandManager;
import net.evadeclient.module.mods.Performance;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;

/**
 * {@code /evade bench}: measures the frame rate for a fixed time and reports average FPS, 1% and 0.1% lows. In
 * singleplayer the camera turns one full circle so every run sees the same scene; on a server you stand still and
 * nothing is sent (the camera isn't moved). Each result is compared with the previous one and appended to
 * config/evade/bench.txt, so presets can be compared on the same PC. Render thread only.
 */
public final class Benchmark {
    private static final int MAX_FRAMES = 200_000;
    private static float[] frames;
    private static int count;
    private static long startNanos, durationNanos;
    private static boolean spin;
    private static float startYaw;
    private static Result last;
    private static Stutter lastStutter;
    private static boolean[] gcFrame;
    private static long pauseMs, pauseStart, allocStart;

    // ---- the parts of a frame (FramePhasesMixin); DRAW is everything else
    public static final int SERVER = 0, TICK = 1, DISPLAY = 2, DRAW = 3, MEMORY = 4;
    private static final String[] CAUSES = {"new chunks and server updates", "the 20-a-second game tick",
            "waiting for the graphics card", "drawing the world", "memory clean-up"};
    private static final String[] TIPS = {
            "a lower Render Distance gives the game less to load at once.",
            "many mobs, players or effects nearby; fewer particles help.",
            "a lower Render Scale or Max FPS mode gives it less to do.",
            "a lower Render Distance or Max FPS mode gives it less to draw.",
            "give the game more memory, or pick another memory preset in the launcher."};
    /** Milliseconds of each frame spent in SERVER, TICK and DISPLAY; {@link #open} is the frame being measured. */
    private static float[][] phases;
    private static final float[] open = new float[3];
    /** A clean-up shorter than this can't be what made a frame slow (ZGC finishes one every few frames in 0.1 ms). */
    private static final int PAUSE_MS = 2;

    /** The time now while a benchmark runs, else 0. */
    public static long phaseStart() { return frames == null ? 0 : System.nanoTime(); }

    public static void phaseEnd(int phase, long start) {
        if (start != 0) open[phase] += (System.nanoTime() - start) / 1e6f;
    }
    /** Set by {@link BenchmarkAll}: results go to bench.txt but not to chat (it reports them all at the end). */
    private static boolean quiet;

    public record Result(double avgFps, double low1, double low01, double minFps, int frames, double seconds, String setup) {}

    /**
     * Where the slow frames came from: {@code spikes} frames took over twice the median frame time, {@code inGc} of
     * them while Java stopped the game to clean up memory. {@code gcMs} is how long those stops took over the run,
     * {@code allocMbPerSec} what the render thread allocated. {@code causes}: how many of the slow frames went to each
     * part of the frame (SERVER, TICK, DISPLAY, DRAW, MEMORY), or null when the parts weren't timed.
     */
    public record Stutter(int spikes, int inGc, double gcMs, double allocMbPerSec, String gcName, int[] causes) {
        /** One chat line, with what to try when the cause is clear. */
        public String describe() {
            if (spikes == 0) return "§7Stutter: none (no frame took twice the normal time).";
            if (causes != null) return "§7Stutter: §e" + spikes + "§7 slow frames, from " + shares(true) + ". §fMost: " + TIPS[top()]
                    + String.format(Locale.ROOT, " §7(%s paused the game %.0f ms; %.0f MB/s used)", gcName, gcMs, allocMbPerSec);
            int pct = Math.round(100f * inGc / spikes);
            String why = pct >= 50 ? " §fMostly Java memory clean-up: the launcher's ZGC memory preset smooths this out."
                    : " §fMostly not memory: usually new chunks or busy servers; a lower Render Distance helps.";
            return String.format(Locale.ROOT, "§7Stutter: §e%d§7 slow frames, §e%d%%§7 during memory clean-up (%s, %.0f ms paused); render thread allocates %.0f MB/s.%s",
                    spikes, pct, gcName, gcMs, allocMbPerSec, why);
        }

        private int top() {
            int t = 0;
            for (int i = 1; i < causes.length; i++) if (causes[i] > causes[t]) t = i;
            return t;
        }

        /** "drawing the world 60%, memory clean-up 40%", biggest first. */
        private String shares(boolean colour) {
            StringBuilder b = new StringBuilder();
            int[] left = causes.clone();
            for (int n = 0; n < left.length; n++) {
                int t = 0;
                for (int i = 1; i < left.length; i++) if (left[i] > left[t]) t = i;
                if (left[t] <= 0) break;
                if (n > 0) b.append(", ");
                b.append(CAUSES[t]).append(colour ? " §e" : " ").append(Math.round(100f * left[t] / Math.max(1, spikes))).append(colour ? "%§7" : "%");
                left[t] = 0;
            }
            return b.toString();
        }

        /** For bench.txt. */
        String line() {
            return spikes == 0 ? "slow frames 0" : causes == null ? "slow frames " + spikes : "slow frames " + spikes + ": " + shares(false);
        }

        @Override public String toString() {
            return line() + String.format(Locale.ROOT, "; %d in memory pauses, %s %.0f ms, %.0f MB/s", inGc, gcName, gcMs, allocMbPerSec);
        }
    }

    private Benchmark() {}

    public static boolean running() { return frames != null; }

    /** Starts a run of {@code seconds}. False if one is already running or there's no world. */
    public static boolean start(int seconds) {
        return start(seconds, Minecraft.getInstance().isLocalServer());
    }

    /** Like {@link #start(int)}; {@code turn} turns the camera one full circle (singleplayer only). */
    public static boolean start(int seconds, boolean turn) {
        Minecraft mc = Minecraft.getInstance();
        if (running() || mc.player == null || mc.level == null) return false;
        frames = new float[MAX_FRAMES];
        gcFrame = new boolean[MAX_FRAMES];
        count = 0;
        phases = new float[3][MAX_FRAMES];
        Arrays.fill(open, 0);
        pauseMs = pauseStart = pauseTime();
        allocStart = allocated();
        durationNanos = Math.max(5, Math.min(120, seconds)) * 1_000_000_000L;
        startNanos = System.nanoTime();
        spin = turn && mc.isLocalServer();
        startYaw = mc.player.getYRot();
        return true;
    }

    public static void cancel() { frames = null; phases = null; gcFrame = null; }

    /** Results are saved but not printed (one summary is printed for several runs instead). */
    public static void setQuiet(boolean q) { quiet = q; }

    /** From {@link FrameStats#frameEnd}: one frame of {@code ms}. */
    static void onFrame(float ms) {
        if (frames == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) { cancel(); CommandManager.print("§cBenchmark stopped: you left the world."); return; }
        long elapsed = System.nanoTime() - startNanos;
        long gc = pauseTime();
        if (count < MAX_FRAMES) {
            gcFrame[count] = gc - pauseMs >= PAUSE_MS;
            for (int i = 0; i < 3; i++) phases[i][count] = open[i];
            frames[count++] = ms;
        }
        Arrays.fill(open, 0);
        pauseMs = gc;
        if (spin) mc.player.setYRot(startYaw + 360f * (float) Math.min(1.0, elapsed / (double) durationNanos));
        BenchmarkScene.onFrame(elapsed, durationNanos);
        if (elapsed >= durationNanos) finish(elapsed / 1e9);
    }

    private static void finish(double seconds) {
        float[] f = Arrays.copyOf(frames, count);
        boolean[] g = Arrays.copyOf(gcFrame, count);
        frames = null;
        gcFrame = null;
        float[][] ph = phases;
        phases = null;
        if (f.length < 10) { CommandManager.print("§cBenchmark: too few frames to measure."); return; }
        Result r = compute(f, seconds, setup());
        long alloc = allocated();
        lastStutter = stutter(f, g, ph, pauseTime() - pauseStart, alloc < 0 || allocStart < 0 ? 0 : (alloc - allocStart) / 1048576.0 / seconds);
        if (!quiet) { report(r, last); CommandManager.print(lastStutter.describe()); }
        save(r);
        last = r;
    }

    /** Average FPS over the run and the "1% low": the FPS of the slowest 1% of frames, averaged. */
    public static Result compute(float[] ms, double seconds, String setup) {
        float[] sorted = ms.clone();
        Arrays.sort(sorted);
        double total = 0;
        for (float v : ms) total += v;
        double avg = ms.length / (total / 1000.0);
        return new Result(avg, lowFps(sorted, 0.01), lowFps(sorted, 0.001), 1000.0 / sorted[sorted.length - 1], ms.length, seconds, setup);
    }

    /** Counts frames over twice the median and how many of them were stopped for a memory clean-up. */
    public static Stutter stutter(float[] ms, boolean[] gc, double gcMs, double allocMbPerSec) {
        return stutter(ms, gc, null, gcMs, allocMbPerSec);
    }

    /**
     * Like the above, and puts every slow frame down to the part of it that took the most time over its usual (median)
     * time. {@code parts}: SERVER, TICK and DISPLAY milliseconds of each frame (longer arrays are fine), or null.
     */
    public static Stutter stutter(float[] ms, boolean[] gc, float[][] parts, double gcMs, double allocMbPerSec) {
        float median = median(ms), limit = median * 2f;
        boolean timed = false;
        float[][] all = null;
        float[] usual = new float[4];
        if (parts != null) {
            all = new float[4][];
            float[] draw = ms.clone();
            for (int p = 0; p < 3; p++) {
                all[p] = Arrays.copyOf(parts[p], ms.length);
                usual[p] = median(all[p]);
                for (int i = 0; i < ms.length; i++) { draw[i] -= all[p][i]; timed |= all[p][i] > 0; }
            }
            all[DRAW] = draw;
            usual[DRAW] = median(draw);
        }
        int spikes = 0, inGc = 0;
        int[] causes = new int[5];
        for (int i = 0; i < ms.length; i++) {
            if (ms[i] <= limit) continue;
            spikes++;
            // A collection that ends in the next frame paused this one too.
            if (gc[i] || (i + 1 < gc.length && gc[i + 1])) { inGc++; causes[MEMORY]++; continue; }
            if (!timed) continue;
            int most = DRAW;
            for (int p = 0; p < 3; p++) if (all[p][i] - usual[p] > all[most][i] - usual[most]) most = p;
            causes[most]++;
        }
        return new Stutter(spikes, inGc, gcMs, allocMbPerSec, gcName(), timed ? causes : null);
    }

    private static float median(float[] v) {
        float[] sorted = v.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    /** The collectors that stop the game. ZGC's "Cycles" run beside it, so their time is no stutter. */
    private static final java.util.List<java.lang.management.GarbageCollectorMXBean> PAUSING =
            java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().filter(b -> !b.getName().endsWith("Cycles")).toList();

    /** Milliseconds the game has been stopped for memory clean-ups since launch. */
    private static long pauseTime() {
        long n = 0;
        for (int i = 0; i < PAUSING.size(); i++) n += Math.max(0, PAUSING.get(i).getCollectionTime());
        return n;
    }

    private static String gcName() {
        var beans = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans();
        String n = beans.isEmpty() ? "?" : beans.get(0).getName();
        return n.startsWith("ZGC") ? "ZGC" : n.startsWith("G1") ? "G1" : n.startsWith("Shenandoah") ? "Shenandoah" : n;
    }

    /** Bytes the render thread has allocated so far, or -1 where the JVM can't say. */
    private static long allocated() {
        try {
            if (java.lang.management.ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t)
                return t.getCurrentThreadAllocatedBytes();
        } catch (Throwable ignored) { }
        return -1;
    }

    private static double lowFps(float[] sorted, double fraction) {
        int n = Math.max(1, (int) Math.round(sorted.length * fraction));
        double sum = 0;
        for (int i = sorted.length - n; i < sorted.length; i++) sum += sorted[i];
        return 1000.0 / (sum / n);
    }

    private static String setup() {
        Minecraft mc = Minecraft.getInstance();
        Performance p = Performance.active();
        String mode = p == null ? "Performance off" : p.fpsMode.get();
        String gpu = "";
        try { gpu = com.mojang.blaze3d.systems.RenderSystem.getDevice().getRenderer(); } catch (Throwable ignored) {}
        return String.format(Locale.ROOT, "%s, render distance %d, %s%s", mode, mc.options.renderDistance().get(),
                mc.options.enableVsync().get() ? "VSync on" : "VSync off",
                gpu == null || gpu.isBlank() ? "" : ", " + gpu);
    }

    private static void report(Result r, Result prev) {
        CommandManager.print(String.format(Locale.ROOT, "§fBenchmark (%.0f s, %d frames): §a%.0f FPS§7 average, §e%.0f§7 1%% low, §6%.0f§7 0.1%% low",
                r.seconds(), r.frames(), r.avgFps(), r.low1(), r.low01()));
        CommandManager.print("§7" + r.setup());
        if (prev != null) {
            double d = (r.avgFps() - prev.avgFps()) / prev.avgFps() * 100;
            CommandManager.print(String.format(Locale.ROOT, "§7vs last run: %s%+.0f%%§7 average (%.0f → %.0f FPS)",
                    d >= 0 ? "§a" : "§c", d, prev.avgFps(), r.avgFps()));
        }
        Notifications.push("Benchmark done", String.format(Locale.ROOT, "%.0f FPS average, %.0f 1%% low", r.avgFps(), r.low1()), true);
    }

    private static void save(Result r) {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("bench.txt");
        try {
            Files.createDirectories(file.getParent());
            String line = String.format(Locale.ROOT, "%s  avg %.1f  1%%low %.1f  0.1%%low %.1f  min %.1f  frames %d  (%s)  %s%n",
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")), r.avgFps(), r.low1(),
                    r.low01(), r.minFps(), r.frames(), r.setup(), lastStutter == null ? "" : lastStutter.line());
            Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            EvadeClient.LOG.warn("Benchmark: couldn't save {}", file, e);
        }
    }

    /** The last result this session (for tests and the profiler). */
    public static Result last() { return last; }

    /** Where the last run's slow frames came from. */
    public static Stutter lastStutter() { return lastStutter; }
}
