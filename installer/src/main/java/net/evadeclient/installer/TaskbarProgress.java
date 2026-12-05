package net.evadeclient.installer;

import java.awt.Taskbar;
import java.awt.Window;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/**
 * Mirrors an install or update on the Windows taskbar button (the green fill behind the icon, red on an error), so
 * it's visible while the player is in another window, and flashes the button when it finishes in the background.
 * Does nothing where the taskbar can't show progress (macOS shows it on the Dock icon instead, Linux usually not at all).
 */
final class TaskbarProgress {
    private TaskbarProgress() {}

    private static int shown = Integer.MIN_VALUE;
    private static boolean failed, supported = true;

    /**
     * {@code fraction}: 0..1 while working, negative for "working, amount unknown", NaN when idle. Cheap to call every
     * frame: it only talks to the taskbar when what it shows changes.
     */
    static void sync(JComponent c, double fraction, boolean error) {
        if (!supported) return;
        Window w = SwingUtilities.getWindowAncestor(c);
        if (w == null || !w.isDisplayable()) return;
        int want = Double.isNaN(fraction) ? Integer.MIN_VALUE : fraction < 0 ? -1 : (int) Math.round(fraction * 100);
        if (want == shown && error == failed) return;
        try {
            if (!Taskbar.isTaskbarSupported()) { supported = false; return; }
            Taskbar tb = Taskbar.getTaskbar();
            boolean wasWorking = shown != Integer.MIN_VALUE;
            if (want == Integer.MIN_VALUE) {
                if (tb.isSupported(Taskbar.Feature.PROGRESS_STATE_WINDOW))
                    tb.setWindowProgressState(w, error ? Taskbar.State.ERROR : Taskbar.State.OFF);
                // finished (or failed) while the player was elsewhere: ask for their attention once; the red stays
                // until the error is dismissed
                if (wasWorking && !w.isFocused() && tb.isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) tb.requestWindowUserAttention(w);
            } else if (want < 0) {
                if (tb.isSupported(Taskbar.Feature.PROGRESS_STATE_WINDOW)) tb.setWindowProgressState(w, Taskbar.State.INDETERMINATE);
            } else {
                if (tb.isSupported(Taskbar.Feature.PROGRESS_STATE_WINDOW)) tb.setWindowProgressState(w, Taskbar.State.NORMAL);
                if (tb.isSupported(Taskbar.Feature.PROGRESS_VALUE_WINDOW)) tb.setWindowProgressValue(w, want);
            }
        } catch (RuntimeException | Error e) {
            supported = false;
        }
        shown = want;
        failed = error;
    }
}
