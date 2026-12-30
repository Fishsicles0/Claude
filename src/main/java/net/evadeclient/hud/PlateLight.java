package net.evadeclient.hud;

/**
 * One HUD plate's Adaptive Background: follows the brightness of the world behind it ({@link SceneLight}) in
 * {@value #STEPS} small steps, one every 70 ms, so the plate never pops and the HUD cache is redrawn only a few times
 * while the light changes.
 */
public final class PlateLight {
    private static final int STEPS = 12;
    private static final long STEP_NS = 70_000_000L;

    /** The step shown now (-1: not known, a fixed plate), the one it is heading for, and the reading that chose it. */
    private int step = -1, target = -1, version = Integer.MIN_VALUE;
    private long at;

    public int step() { return step; }

    /** The brightness to draw with ({@link net.evadeclient.util.Theme#hudLight}). */
    public float value() { return step < 0 ? -1f : step / (float) STEPS; }

    public void off() { step = target = -1; }

    /** Every frame, with the plate's box in fractions of the screen; free between readings. */
    public void follow(float x1, float y1, float x2, float y2) {
        SceneLight.want();
        int v = SceneLight.version();
        if (v != version) {
            version = v;
            float b = SceneLight.behind(x1, y1, x2, y2);
            if (b < 0f) target = -1;
            // A little slack, so a scene that sits between two steps doesn't flicker.
            else if (target < 0 || Math.abs(b * STEPS - target) > 0.75f) target = Math.round(b * STEPS);
        }
        if (step == target) return;
        long now = System.nanoTime();
        if (step < 0 || target < 0) { step = target; at = now; return; }
        if (now - at < STEP_NS) return;
        at = now;
        step += Integer.signum(target - step);
    }
}
