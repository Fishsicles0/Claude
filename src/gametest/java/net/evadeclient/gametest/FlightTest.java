package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.FrameStats;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Stutter and memory: a straight flight over real terrain with a fixed seed, with new chunks arriving all the way (what
 * running, riding or flying across a server does). The path is flown once unmeasured, so the terrain exists, then
 * measured on the way back. Reports average FPS, 1% and 0.1% lows, the worst frames, garbage collections and memory.
 *
 * <p>{@code JAVA_TOOL_OPTIONS=-Devade.flightonly=true}, with {@code -PgameArgs="-Xms2G -Xmx4G -XX:+UseZGC -Xlog:gc*:file=gc.log"}
 * to compare Java settings. {@code -Devade.flightsecs=N} sets the length of one way (default 45),
 * {@code -Devade.flightjfr=true} records the measured lap to {@code evade-flight.jfr}. "[gametest] FLIGHT" lines in the log.
 */
public final class FlightTest {
    private FlightTest() {}

    private static final String SEED = "2511240025";
    /** Blocks per tick: 24 blocks a second, an elytra glide. */
    private static final double SPEED = 1.2;
    private static final double HEIGHT = 130;

    private static void log(String fmt, Object... args) {
        EvadeClient.LOG.info("[gametest] FLIGHT " + String.format(Locale.ROOT, fmt, args));
    }

    static void run(ClientGameTestContext ctx) {
        int secs = Integer.getInteger("evade.flightsecs", 45);
        log("java: %s", String.join(" ", ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(a -> a.startsWith("-X")).toList()));
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed(SEED);
            w.setAllowCommands(true);
            w.setWorldType(new net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.WorldTypeEntry(
                    w.getSettings().worldgenLoadContext().lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            var s = sp.getServer();
            s.runCommand("gamemode spectator @a");
            s.runCommand("time set noon");
            s.runCommand("weather clear");
            s.runCommand("gamerule advance_time false");
            s.runCommand("tp @a 0 " + HEIGHT + " 0 -90 20");
            ctx.getInput().resizeWindow(854, 480);
            ctx.runOnClient(c -> {
                c.options.enableVsync().set(false);
                c.options.framerateLimit().set(260);
                c.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
                c.options.renderDistance().set(12);
                c.options.simulationDistance().set(8);
                Performance p = EvadeClient.modules.get(Performance.class);
                p.fpsMode.set(System.getProperty("evade.flightmode", "Balanced"));
                p.setEnabled(true);
            });
            ctx.waitTicks(200);
            passes(ctx);
            if (Boolean.getBoolean("evade.passesonly")) return;
            int ticks = secs * 20;
            fly(ctx, 0, ticks, 1, null);
            ctx.waitTicks(200);
            boolean jfr = Boolean.getBoolean("evade.flightjfr");
            Object rec = jfr ? FpsPassTest.startJfr() : null;
            float[] ms = new float[200_000];
            if (jfr) markFrames();
            long[] a = ctx.computeOnClient(c -> counters());
            int n = fly(ctx, ticks * SPEED, ticks, -1, ms);
            long[] b = ctx.computeOnClient(c -> counters());
            if (rec != null) FpsPassTest.stopJfr(rec, "evade-flight.jfr");
            float[] f = Arrays.copyOf(ms, n);
            float[] sorted = f.clone();
            Arrays.sort(sorted);
            double total = 0;
            for (float v : f) total += v;
            float median = sorted[n / 2];
            int over2 = 0, over50 = 0, over100 = 0;
            for (float v : f) { if (v > median * 2) over2++; if (v > 50) over50++; if (v > 100) over100++; }
            log("RESULT avg %.1f FPS  1%%low %.1f  0.1%%low %.1f  median %.2f ms  p99 %.1f ms  worst %s ms  frames %d", n / (total / 1000), low(sorted, 0.01), low(sorted, 0.001),
                    median, sorted[(int) (n * 0.99)], worst(sorted), n);
            log("RESULT slow frames: %d over 2x median, %d over 50 ms, %d over 100 ms", over2, over50, over100);
            log("RESULT render thread %.0f KB/frame, %.1f MB/s; collections %d (%d ms)", (b[0] - a[0]) / 1024.0 / n, (b[0] - a[0]) / 1048576.0 / (total / 1000), b[1] - a[1], b[2] - a[2]);
            log("RESULT memory: used %d MB, after last collection %s", used(), afterGc());
            ctx.runOnClient(c -> System.gc());
            ctx.waitTicks(20);
            log("RESULT memory still needed after a full clean-up: %d MB", used());
        }
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.waitTicks(3);
    }

    /** Logs what one frame draws, pass by pass. */
    static List<String> passes(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> PassLog.log = new java.util.ArrayList<>());
        long from = ctx.computeOnClient(c -> FrameStats.totalFrames());
        for (int i = 0; i < 40 && ctx.computeOnClient(c -> FrameStats.totalFrames()) - from < 3; i++) ctx.waitTicks(1);
        List<String> all = ctx.computeOnClient(c -> { var l = PassLog.log; PassLog.log = null; return l; });
        // The second frame is a whole one: from the first PRESENT to the second.
        int a = -1, b = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).startsWith("PRESENT")) { if (a < 0) a = i; else { b = i; break; } }
        List<String> one = a >= 0 && b > a ? PassLog.folded(all.subList(a + 1, b + 1)) : PassLog.folded(all);
        for (String l : one) log("PASSLOG %s", l);
        return one;
    }

    /** Flies {@code ticks} ticks along x from {@code from}; frame times go to {@code out} when given. Returns the frames. */
    private static int fly(ClientGameTestContext ctx, double from, int ticks, int dir, float[] out) {
        int n = 0;
        long seen = ctx.computeOnClient(c -> FrameStats.totalFrames());
        for (int t = 0; t < ticks; t++) {
            double x = from + dir * t * SPEED;
            final long had = seen;
            final int at = n;
            long now = ctx.computeOnClient(c -> {
                c.player.setDeltaMovement(0, 0, 0);
                c.player.setPos(x, HEIGHT, 0);
                c.player.setYRot(dir > 0 ? -90 : 90);
                c.player.setXRot(20);
                long total = FrameStats.totalFrames();
                if (out != null) for (int i = (int) (total - had) - 1, k = at; i >= 0 && k < out.length; i--, k++) out[k] = FrameStats.recent(i);
                return total;
            });
            n += (int) (now - seen);
            seen = now;
            ctx.waitTicks(1);
        }
        return n;
    }

    /** One frame in the flight recording (its duration), so samples can be matched to the slow frames. */
    @jdk.jfr.Name("evade.Frame") @jdk.jfr.StackTrace(false)
    static final class FrameEvent extends jdk.jfr.Event { }

    private static FrameEvent current;

    private static void markFrames() {
        //#if MC26
        //$$ net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
        //#else
        net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents
        //#endif
                .START_MAIN.register(w -> {
            if (current != null) current.commit();
            current = new FrameEvent();
            current.begin();
        });
    }

    private static double low(float[] sorted, double part) {
        int k = Math.max(1, (int) Math.round(sorted.length * part));
        double sum = 0;
        for (int i = sorted.length - k; i < sorted.length; i++) sum += sorted[i];
        return 1000.0 / (sum / k);
    }

    private static String worst(float[] sorted) {
        StringBuilder b = new StringBuilder();
        for (int i = 1; i <= Math.min(8, sorted.length); i++) b.append(i > 1 ? "/" : "").append(Math.round(sorted[sorted.length - i]));
        return b.toString();
    }

    private static long used() {
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() >> 20;
    }

    private static String afterGc() {
        StringBuilder b = new StringBuilder();
        for (MemoryPoolMXBean p : ManagementFactory.getMemoryPoolMXBeans())
            if (p.getCollectionUsage() != null) b.append(p.getName()).append(' ').append(p.getCollectionUsage().getUsed() >> 20).append(" MB, ");
        return b.toString();
    }

    private static long[] counters() {
        long bytes = ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
        long gcs = 0, gcMs = 0;
        List<GarbageCollectorMXBean> beans = ManagementFactory.getGarbageCollectorMXBeans();
        for (var gc : beans) { gcs += Math.max(0, gc.getCollectionCount()); gcMs += Math.max(0, gc.getCollectionTime()); }
        return new long[]{bytes, gcs, gcMs};
    }
}
