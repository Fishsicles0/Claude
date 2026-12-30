package net.evadeclient.module.visuals;

import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Fades a coloured vignette in around the screen edges as your health drops, so low health is hard to miss.
 * Drawn by its own HUD layer just under the hotbar (see EvadeClient), so hearts and hotbar stay readable.
 */
public class DamageTint extends Module {
    public final NumberSetting threshold = add(new NumberSetting("Hearts", 5, 1, 10, 1)
            .describe("The tint starts once your health drops below this many hearts, and gets stronger as it falls."));
    public final NumberSetting strength = add(new NumberSetting("Strength %", 55, 10, 100, 5)
            .describe("How strong the tint is at its strongest, when your health is almost gone."));
    public final ColorSetting color = add(new ColorSetting("Color", 0xFFE11D2E)
            .describe("Colour of the tint around the screen edges."));
    public final BooleanSetting pulse = add(new BooleanSetting("Heartbeat Pulse", true)
            .describe("Below two hearts the tint beats like a heart, so it catches your eye mid-fight."));
    public final BooleanSetting absorption = add(new BooleanSetting("Count Absorption", true)
            .describe("Golden hearts count as health, so a gapple's absorption holds the tint back."));

    /** The strongest alpha the last frame drew (0: nothing), for the tests. */
    private int lastAlpha;

    public int lastAlphaForTest() { return lastAlpha; }

    /** Side bands are drawn in this many steps; each step is a solid band, so the fade has no gaps. */
    private static final int STEPS = 48;

    public DamageTint() {
        super("Damage Tint", "A red screen vignette when your health gets low.", Category.VISUALS);
    }

    /** Draws the vignette for the current health (nothing above the threshold). */
    public void draw(GuiGraphics ctx) {
        lastAlpha = 0;
        if (mc.player == null || mc.player.isDeadOrDying() || mc.player.isSpectator()) return;
        float hp = mc.player.getHealth() + (absorption.get() ? mc.player.getAbsorptionAmount() : 0f);
        float limit = threshold.get().floatValue() * 2f; // hearts -> half-hearts
        if (previewing()) hp = Math.min(hp, limit * 0.15f); // the menu's live preview: as at a heart or so left
        if (hp >= limit || limit <= 0) return;
        float intensity = (limit - hp) / limit; // 0 at threshold, 1 at empty
        if (pulse.get() && hp < 4f) {
            // A heartbeat: a quick double beat about once a second, between 65% and 100% of the tint.
            double t = (System.currentTimeMillis() % 900L) / 900.0;
            double beat = Math.max(Math.exp(-Math.pow((t - 0.10) / 0.05, 2)), 0.7 * Math.exp(-Math.pow((t - 0.32) / 0.05, 2)));
            intensity *= (float) (0.65 + 0.35 * beat);
        }
        int maxA = (int) (255 * (strength.get() / 100.0) * intensity);
        lastAlpha = maxA;
        if (maxA <= 2) return;

        int w = ctx.guiWidth(), h = ctx.guiHeight();
        int rgb = color.get() & 0xFFFFFF;
        int edge = (maxA << 24) | rgb;
        int clear = rgb; // alpha 0
        int bx = Math.max(24, w / 6), by = Math.max(18, h / 6);
        // top and bottom: vertical gradients across the full width
        ctx.fillGradient(0, 0, w, by, edge, clear);
        ctx.fillGradient(0, h - by, w, h, clear, edge);
        // left and right over the full height, so the corners blend into the top and bottom instead of stopping at a line
        for (int i = 0; i < STEPS; i++) {
            int a = (int) (maxA * (1f - i / (float) STEPS));
            if (a <= 0) continue;
            int col = (a << 24) | rgb;
            int x0 = i * bx / STEPS, x1 = (i + 1) * bx / STEPS;
            if (x1 <= x0) continue;
            ctx.fill(x0, 0, x1, h, col);
            ctx.fill(w - x1, 0, w - x0, h, col);
        }
    }
}
