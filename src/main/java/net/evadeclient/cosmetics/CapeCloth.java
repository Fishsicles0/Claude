package net.evadeclient.cosmetics;

import net.minecraft.util.Mth;

/**
 * The cape as cloth: a chain of panels hanging from the shoulders, each one a sprung hinge on the panel above. Air
 * pushes it (your speed over the ground and through the fall), the panel above drags it, and a wave runs down it, slow
 * standing still and quick at a sprint. Only with Cape Motion on Cloth; Rigid keeps the one-piece vanilla swing.
 *
 * <p>State is two small arrays per player, stepped in place at 120 Hz: no objects are made while it runs.
 */
final class CapeCloth {
    /** Hinges below the shoulder one (capes ship as four panels). */
    static final int HINGES = 3;
    /** Bend limits in degrees: a cape curls back a lot further than it can fold into your legs. */
    private static final float IN = -8f, OUT = 24f;

    final float[] bend = new float[HINGES], speed = new float[HINGES];

    /**
     * @param run    ground speed, 1 = sprinting
     * @param fall   blocks per tick downwards (negative while rising)
     * @param swingV how fast the whole cape is swinging, degrees per second
     * @param clock  the wave's clock, in cycles
     * @param stiff  the item's stiffness, 0 silk to 1 board
     */
    void step(float dt, float run, float fall, float swingV, float clock, float stiff) {
        float soft = 1.25f - 0.75f * stiff;
        float wind = Math.min(1.3f, run) * 15f + Mth.clamp(fall * 14f, -5f, 14f);
        for (float left = Math.min(dt, 0.05f); left > 1e-5f; ) {
            float h = Math.min(left, 1 / 120f);
            left -= h;
            float above = Mth.clamp(swingV, -160f, 160f) * -0.02f;
            for (int i = 0; i < HINGES; i++) {
                float down = (i + 1f) / HINGES;                       // the hem catches the most air
                float wave = (float) Math.sin((clock - 0.17f * i) * Math.PI * 2) * (0.8f + 4.2f * Math.min(1.2f, run)) * down;
                float target = Mth.clamp((wind * down + wave + above) * soft, IN, OUT);
                float k = 90f + 140f * stiff - 18f * i, c = 2f * (float) Math.sqrt(k) * 0.45f;
                speed[i] += (k * (target - bend[i]) - c * speed[i]) * h;
                bend[i] += speed[i] * h;
                if (bend[i] < IN || bend[i] > OUT) { bend[i] = Mth.clamp(bend[i], IN, OUT); speed[i] = 0; }
                above = speed[i] * -0.05f;                            // the panel below lags this one
            }
        }
    }
}
