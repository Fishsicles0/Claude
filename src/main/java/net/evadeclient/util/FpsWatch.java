package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.evadeclient.config.SettingsHistory;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * FPS drop watch (Performance > Warn On FPS Drop): notices when the frame rate stays well under what this PC was
 * doing earlier in the same world, and says so once, with the likely cause when there is one: a setting changed in
 * the minutes before the drop (from Settings history). FPS Doctor then lists it with a Fix that undoes that change.
 *
 * <p>One sample a second. The usual frame rate is the median of the samples from 1 to 10 minutes ago; a drop is the
 * last 20 seconds averaging under 60% of it, with at least two minutes in the world (chunks loading at the start
 * are not a drop) and no screen open. At most once every 30 minutes, and never for a frame rate that is still at
 * or above the monitor's.
 */
public final class FpsWatch {
    static final int USUAL_FROM = 60, USUAL_TO = 600, RECENT = 20, WARMUP = 120;
    static final float DROP = 0.6f;
    static final long COOLDOWN_MS = 30 * 60_000L;
    /** A setting changed this long before the drop counts as its likely cause. */
    static final long CAUSE_MS = 10 * 60_000L;

    private static final float[] samples = new float[USUAL_TO + 1];
    private static int count, ticks;
    private static Object world;
    private static long lastWarned = -COOLDOWN_MS;
    private static long frameMark;
    private static long secondStart;

    private FpsWatch() {}

    /** Every client tick. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        var p = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
        if (mc.level != world) { world = mc.level; reset(); }
        if (mc.level == null || p == null || !p.isEnabled() || !p.warnOnDrop.get()) return;
        if (++ticks < 20) return;
        ticks = 0;
        long now = System.nanoTime();
        long frames = FrameStats.totalFrames() - frameMark;
        double secs = (now - secondStart) / 1e9;
        frameMark = FrameStats.totalFrames();
        secondStart = now;
        // A screen open (menus cap or change the frame rate) or a hitch in the tick clock: not a sample.
        if (mc.screen != null || secs <= 0.2 || secs > 3) return;
        add((float) (frames / secs));
        check(System.currentTimeMillis(), FrameStats.refreshRate());
    }

    static void add(float fps) {
        System.arraycopy(samples, 0, samples, 1, samples.length - 1);
        samples[0] = fps;
        count = Math.min(samples.length, count + 1);
    }

    static void reset() {
        count = 0;
        ticks = 0;
        frameMark = FrameStats.totalFrames();
        secondStart = System.nanoTime();
    }

    /** The usual frame rate (median of 1 to 10 minutes ago), or 0 with too little history. */
    static float usual() {
        if (count < WARMUP) return 0;
        int to = Math.min(count, USUAL_TO);
        float[] s = Arrays.copyOfRange(samples, USUAL_FROM, to);
        Arrays.sort(s);
        return s.length == 0 ? 0 : s[s.length / 2];
    }

    static float recent() {
        float t = 0;
        int n = Math.min(count, RECENT);
        for (int i = 0; i < n; i++) t += samples[i];
        return n == 0 ? 0 : t / n;
    }

    /** Warns once if the last 20 s are a drop. Returns whether it warned (tests). */
    static boolean check(long nowMs, int hz) {
        float usual = usual(), now = recent();
        if (usual < 30 || now >= usual * DROP || now >= hz || nowMs - lastWarned < COOLDOWN_MS) return false;
        lastWarned = nowMs;
        SettingsHistory.Change cause = cause(nowMs);
        String head = Lang.fmt("FPS fell from {0} to {1}", Math.round(usual), Math.round(now));
        String text;
        List<Notifications.Action> acts = new ArrayList<>();
        if (cause != null) {
            text = Lang.fmt("{0} changed {1}. FPS Doctor can undo it.", Lang.tr(cause.module()) + " · " + Lang.tr(cause.label()), SettingsHistory.ago(cause.at()));
            FpsDoctor.addFinding(new FpsDoctor.Finding("drop", head,
                    Lang.fmt("It fell a few minutes after {0} went from {1} to {2}.", Lang.tr(cause.module()) + " · " + Lang.tr(cause.label()), cause.beforeText(), cause.afterText()),
                    true, "Undo that change", () -> EvadeClient.config.undo(cause)));
        } else {
            text = "Nothing in your settings changed. FPS Doctor can check your mods.";
        }
        acts.add(new Notifications.Action("FPS Doctor", () -> Minecraft.getInstance().setScreen(new net.evadeclient.gui.FpsDoctorScreen(Minecraft.getInstance().screen))));
        Notifications.push(head, text, Notifications.Level.WARN, 9000, acts);
        return true;
    }

    /** The newest change in Settings history in the ten minutes before {@code nowMs}, or null. */
    static SettingsHistory.Change cause(long nowMs) {
        if (EvadeClient.config == null || EvadeClient.profiles == null) return null;
        for (SettingsHistory.Change c : EvadeClient.config.history.changes(EvadeClient.profiles.active())) {
            if (nowMs - c.at() <= CAUSE_MS && EvadeClient.config.history.latest(c)) return c;
            if (nowMs - c.at() > CAUSE_MS) break;
        }
        return null;
    }

    /** Tests: feed samples (oldest first) and check at {@code nowMs}. */
    public static boolean simulateForTest(float usualFps, int usualSeconds, float dropFps, int dropSeconds, long nowMs, int hz) {
        count = 0;
        for (int i = 0; i < usualSeconds; i++) add(usualFps);
        for (int i = 0; i < dropSeconds; i++) add(dropFps);
        return check(nowMs, hz);
    }

    /** Tests: allow the next warning at once. */
    public static void resetCooldownForTest() { lastWarned = -COOLDOWN_MS; }
}
