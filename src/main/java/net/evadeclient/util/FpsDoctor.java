package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.mods.Performance;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ParticleStatus;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * FPS Doctor (Performance > FPS Doctor, or {@code .fps doctor}): looks at this PC's frame rate and the settings that
 * cost the most, and lists what to change, each with a Fix button. Two kinds of finding, and it says which is which:
 * <ul>
 *   <li><b>Measured</b>: "Check my mods" turns each costly visual mod that is on (Motion Blur, Color Grading, 3D Skin
 *   Layers, Light Overlay, Item Physics) off for two seconds and back on, and compares the median frame time with it
 *   off against the time with it on just before and after. Only a mod that measurably costs frames is listed, with the
 *   number. Java's garbage-collection pauses during the check are measured too.</li>
 *   <li><b>Known</b>: settings that are well known to cost frames (shaders, a long render distance, clouds and
 *   shadows), listed only while the frame rate is below the monitor's refresh rate.</li>
 * </ul>
 * Every fix is an ordinary Evade setting (never a hidden one), so it shows in Settings history and Undo puts it back.
 * Nothing changes until you press Fix. Client thread only.
 */
public final class FpsDoctor {
    /** One thing to look at. {@code fix} is null for advice the game can't change itself (memory). */
    public record Finding(String id, String title, String detail, boolean measured, String fixLabel, Runnable fix) {}

    /** The costly visual mods the check measures, by module name. */
    public static final List<String> SUSPECTS = List.of("Motion Blur", "Color Grading", "3D Skin Layers", "Light Overlay", "Item Physics");
    /** Ticks after a toggle before measuring (the frame after a toggle can rebuild buffers), and ticks measured. */
    static final int SETTLE = 20, MEASURE = 40;
    /** A mod is listed when turning it off saves at least this much of a frame, both absolute and relative. */
    static final double MIN_MS = 0.25, MIN_SHARE = 0.04;

    private enum Phase { IDLE, SETTLE, MEASURE }

    private static Phase phase = Phase.IDLE;
    private static int wait;
    /** The plan: suspects being checked, and the step (even = all on, odd = suspect step/2 off). */
    private static final List<Module> plan = new ArrayList<>();
    private static int step;
    private static long frameMark;
    private static double[] medians = new double[0];
    private static long gcCount0, gcMs0;
    private static final List<Finding> measured = new ArrayList<>();
    private static long checkedAt;
    /** Tests: shorten the check. */
    public static int settleTicks = SETTLE, measureTicks = MEASURE;

    private FpsDoctor() {}

    public static boolean running() { return phase != Phase.IDLE; }

    /** Whether the check has {@code m} switched off for the moment: the player still has it on, so it's saved as on. */
    public static boolean pausedForCheck(Module m) {
        return running() && step % 2 == 1 && step / 2 < plan.size() && plan.get(step / 2) == m;
    }

    /** The status line in Performance: what the last look found. */
    public static String status() {
        if (running()) return Lang.fmt("Checking {0} of {1}…", Math.min(plan.size(), step / 2 + 1), plan.size());
        int n = findings().size();
        return n == 0 ? "Nothing to fix" : n == 1 ? "1 thing to look at" : Lang.fmt("{0} things to look at", n);
    }

    // ------------------------------------------------------------------ findings

    /** Everything to look at right now: the measured results of the last check, then the known costs. */
    public static List<Finding> findings() {
        List<Finding> out = new ArrayList<>();
        for (Finding f : measured) if (stillApplies(f)) out.add(f);
        long now = System.currentTimeMillis();
        // The known costs read the frame rate: twice a second is plenty for a status line and a card.
        if (knownCache == null || now - knownAt > 500 || now < knownAt) { knownCache = known(); knownAt = now; }
        out.addAll(knownCache);
        return out;
    }

    private static List<Finding> knownCache;
    private static long knownAt;

    /** Forget the cached known costs (after a fix, so its row goes at once). */
    public static void refresh() { knownCache = null; }

    /** A measured mod is only listed while it is still on. */
    private static boolean stillApplies(Finding f) {
        if (!f.id().startsWith("mod:")) return true;
        Module m = EvadeClient.modules.get(f.id().substring(4));
        return m != null && m.isEnabled();
    }

    /** The well-known costs, from the live settings and the frame rate of the last ten seconds. */
    static List<Finding> known() {
        List<Finding> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        Performance p = EvadeClient.modules.get(Performance.class);
        if (p == null || mc.options == null) return out;
        int hz = Math.max(30, FrameStats.refreshRate());
        float[] s = FrameStats.summary((int) FrameStats.framesWithin(10_000)[0]);
        float fps = s[0];
        boolean shortOfMonitor = FrameStats.count() > 0 && fps < hz * 0.95f;
        String fpsText = Math.round(fps) + " FPS";

        if (!p.isEnabled()) {
            out.add(new Finding("perf", "Performance is off",
                    "Culling, particle limits and the FPS presets all live in Performance. With it off none of them run.",
                    false, "Turn on", () -> p.setEnabled(true)));
            return out;
        }
        if (shortOfMonitor && ShaderSwitch.inUse()) {
            out.add(new Finding("shaders", "A shader pack is on",
                    Lang.fmt("Shader packs usually cost a third to two thirds of the frame rate. You get {0} on a {1} Hz monitor.", fpsText, hz),
                    false, "Shaders off", () -> p.shaders.set("Off")));
        }
        int rd = mc.options.renderDistance().get();
        int cap = (int) Math.round(p.renderCap.get());
        if (shortOfMonitor && rd > 12 && (cap == 0 || cap > 12)) {
            out.add(new Finding("distance", Lang.fmt("Render distance {0}", rd),
                    Lang.fmt("Each step past 12 adds a ring of chunks to draw. Capping it at 12 draws about {0}% fewer.", Math.round(100 - 100.0 * 25 * 25 / ((2 * rd + 1) * (2 * rd + 1)))),
                    false, "Cap at 12", () -> p.renderCap.set(12.0)));
        }
        if (shortOfMonitor && !p.lighterOptions.get()
                && (mc.options.cloudStatus().get() != CloudStatus.OFF || mc.options.entityShadows().get() || mc.options.particles().get() == ParticleStatus.ALL)) {
            out.add(new Finding("lighter", "Clouds, shadows and all particles are on",
                    "Lighter Video Settings turns off clouds and mob shadows and draws fewer particles; your own values come back when it's off.",
                    false, "Turn on Lighter Video Settings", () -> p.lighterOptions.set(true)));
        }
        if (shortOfMonitor && fps < hz * 0.6f && !p.dynamicResolution.get() && p.renderScale.get() >= 100) {
            out.add(new Finding("dynres", "The world is always drawn at full resolution",
                    "Dynamic Resolution draws the world a little smaller only while the frame rate dips, and sharpens it back up.",
                    false, "Turn on Dynamic Resolution", () -> p.dynamicResolution.set(true)));
        }
        if (!p.unlockFps.get() && !mc.options.enableVsync().get() && mc.options.framerateLimit().get() < hz) {
            int lim = mc.options.framerateLimit().get();
            out.add(new Finding("cap", Lang.fmt("Frame rate capped at {0}", lim),
                    Lang.fmt("Your monitor shows {0} frames a second, but the game stops at {1}.", hz, lim),
                    false, "Unlock FPS", () -> p.unlockFps.set(true)));
        }
        if ("Every Frame".equals(p.hudRefresh.get())) {
            double hudMs = FrameStats.takeHudMicros() / 1000.0;
            if (hudMs > 0.5) out.add(new Finding("hud", Lang.fmt("The HUD takes {0} ms a frame", String.format(Locale.ROOT, "%.1f", hudMs)),
                    "HUD Refresh Auto redraws the widgets only when they change (at least 60 times a second).",
                    true, "HUD Refresh: Auto", () -> p.hudRefresh.set("Auto")));
        }
        long maxMb = Runtime.getRuntime().maxMemory() >> 20;
        if (maxMb < 2000) {
            out.add(new Finding("memory", Lang.fmt("Minecraft has {0} MB of memory", maxMb),
                    "Under 2 GB, Java has to stop and clear memory often (short freezes). Give it 4 GB in the Evade Launcher: Settings, Memory.",
                    false, null, null));
        }
        return out;
    }

    // ------------------------------------------------------------------ the check

    /** The suspects that are on, in order. */
    public static List<Module> suspects() {
        List<Module> out = new ArrayList<>();
        for (String name : SUSPECTS) {
            Module m = EvadeClient.modules.get(name);
            if (m != null && m.isEnabled()) out.add(m);
        }
        return out;
    }

    /** Start the check (in a world, no screen open). Returns why it can't start, or null. */
    public static String start() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return "Join a world first: the check measures real frames.";
        if (running()) return null;
        plan.clear();
        plan.addAll(suspects());
        measured.clear();
        step = 0;
        medians = new double[plan.size() * 2 + 1];
        long[] gc = gc();
        gcCount0 = gc[0]; gcMs0 = gc[1];
        phase = Phase.SETTLE;
        wait = settleTicks;
        Notifications.push("FPS Doctor", plan.isEmpty() ? "Measuring for a few seconds. Keep still."
                : Lang.fmt(plan.size() == 1 ? "Checking 1 mod, about {1} s. Keep still; it blinks off for a moment." : "Checking {0} mods, about {1} s. Keep still; they blink off one at a time.",
                        plan.size(), Math.max(1, (plan.size() * 2 + 1) * (settleTicks + measureTicks) / 20)), true);
        return null;
    }

    public static void cancel() {
        if (!running()) return;
        if (step % 2 == 1 && step / 2 < plan.size()) plan.get(step / 2).setEnabled(true);
        phase = Phase.IDLE;
        Notifications.push("FPS Doctor", "Check stopped; nothing was changed", false);
    }

    /** Every client tick. */
    public static void tick() {
        if (phase == Phase.IDLE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen))) { cancel(); return; }
        if (--wait > 0) return;
        if (phase == Phase.SETTLE) {
            phase = Phase.MEASURE;
            wait = measureTicks;
            frameMark = FrameStats.totalFrames();
            return;
        }
        // Measured one step.
        int n = (int) Math.min(FrameStats.count(), FrameStats.totalFrames() - frameMark);
        medians[step] = n > 0 ? FrameStats.summary(n)[6] : 0;
        if (step % 2 == 1) plan.get(step / 2).setEnabled(true);
        step++;
        if (step >= medians.length) { finish(); return; }
        if (step % 2 == 1) plan.get(step / 2).setEnabled(false);
        phase = Phase.SETTLE;
        wait = settleTicks;
    }

    private static void finish() {
        phase = Phase.IDLE;
        checkedAt = System.currentTimeMillis();
        for (int i = 0; i < plan.size(); i++) {
            Module m = plan.get(i);
            double on = (medians[2 * i] + medians[2 * i + 2]) / 2, off = medians[2 * i + 1];
            double saved = on - off;
            if (on > 0 && off > 0 && saved >= MIN_MS && saved / on >= MIN_SHARE) {
                int fpsOn = (int) Math.round(1000 / on), fpsOff = (int) Math.round(1000 / off);
                measured.add(new Finding("mod:" + m.getName(), Lang.fmt("{0} costs {1} ms a frame", Lang.tr(m.getName()),
                        String.format(Locale.ROOT, "%.1f", saved)),
                        Lang.fmt("Measured on this PC: {0} FPS with it on, {1} FPS with it off.", fpsOn, fpsOff),
                        true, "Turn off", () -> m.setEnabled(false)));
            }
        }
        long[] gc = gc();
        long pauses = gc[0] - gcCount0, pauseMs = gc[1] - gcMs0;
        double seconds = medians.length * (settleTicks + measureTicks) / 20.0;
        if (pauseMs > 0 && pauseMs / seconds > 8) {
            measured.add(new Finding("gc", Lang.fmt("Java paused {0} times ({1} ms) in {2} s", pauses, pauseMs, Math.round(seconds)),
                    "These pauses are the short freezes you feel. More memory in the Evade Launcher (Settings, Memory) makes them rarer.",
                    true, null, null));
        }
        int n = findings().size();
        Notifications.push("FPS Doctor", n == 0 ? "All clear: nothing costs you frames" : Lang.fmt("Done: {0} to look at in Performance > FPS Doctor", n), true);
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) mc.setScreen(new net.evadeclient.gui.FpsDoctorScreen(null));
    }

    /** When the last check finished (0: never). */
    public static long checkedAt() { return checkedAt; }

    /** Apply one finding's fix and save, so it shows in Settings history with Undo. */
    public static void fix(Finding f) {
        if (f.fix() == null) return;
        f.fix().run();
        measured.remove(f);
        refresh();
        if (EvadeClient.config != null) EvadeClient.config.save();
    }

    private static long[] gc() {
        long count = 0, ms = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (b.getName().endsWith("Cycles")) continue;
            count += Math.max(0, b.getCollectionCount());
            ms += Math.max(0, b.getCollectionTime());
        }
        return new long[]{count, ms};
    }

    /** Tests: the medians of the last check (even = all on, odd = a suspect off). */
    public static double[] mediansForTest() { return medians.clone(); }
    /** Add a finding from elsewhere (the FPS drop watch); one per id. */
    public static void addFinding(Finding f) { measured.removeIf(x -> x.id().equals(f.id())); measured.add(0, f); }
    /** Tests: add a measured finding as if the check had found it. */
    public static void addMeasuredForTest(Finding f) { measured.add(f); }
    public static void clearForTest() { measured.clear(); refresh(); }
}
