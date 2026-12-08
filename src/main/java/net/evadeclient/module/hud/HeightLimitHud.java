package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.sounds.SoundEvents;

import java.util.List;

/**
 * Height Limit: a warning as you build near the top (or dig near the bottom) of the world, with how many blocks are
 * left before blocks can no longer be placed or broken there. Uses the world's own height limits, so it is right in
 * every dimension and on servers with custom heights.
 */
public class HeightLimitHud extends TextHudModule {
    public final NumberSetting within = add(new NumberSetting("Show Within", 10, 2, 64, 1)
            .describe("Show the warning when the limit is this many blocks away or closer."));
    public final BooleanSetting bottom = add(new BooleanSetting("Bottom Too", true)
            .describe("Also warn near the bottom of the world."));
    public final NumberSetting closeAt = add(new NumberSetting("Close At", 3, 0, 16, 1)
            .describe("The text turns Close Color at this many blocks or fewer."));
    public final ColorSetting closeColor = add(new ColorSetting("Close Color", 0xFFFF4D5E).describe("Colour when you're close."));
    public final BooleanSetting sound = add(new BooleanSetting("Sound At Limit", true)
            .describe("A short click when you reach the last block you can build at."));

    private int left = Integer.MAX_VALUE;
    private boolean atLimitBefore;

    public HeightLimitHud() {
        super("Height Limit", "Warns how many blocks you have left before the world's build limit.", -1, 40);
    }

    /** Blocks between your feet and the limit you're nearer to: positive above, negative below; MAX_VALUE if far. */
    public int blocksLeft() {
        if (mc.player == null || mc.level == null) return Integer.MAX_VALUE;
        int feet = mc.player.getBlockY();
        // the highest block you can place is maxY; standing on it puts your feet at maxY + 1
        int up = mc.level.getMaxY() - feet;
        int down = feet - (mc.level.getMinY() + 1);
        if (up <= within.getInt()) return Math.max(0, up);
        if (bottom.get() && down <= within.getInt()) return -Math.max(0, down);
        return Integer.MAX_VALUE;
    }

    @Override
    public void onTick() {
        int l = blocksLeft();
        boolean at = l == 0;
        if (at && !atLimitBefore && sound.get() && mc.player != null)
            mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, 1.6f);
        atLimitBefore = at;
    }

    @Override
    protected List<String> lines(boolean preview) {
        left = blocksLeft();
        if (left == Integer.MAX_VALUE) {
            if (!preview) return List.of();
            left = 6;
        }
        int n = Math.abs(left);
        String where = left < 0 ? "Bottom" : "Build limit";
        if (n == 0) return List.of(where + ": reached");
        return List.of(where + ": " + n + (n == 1 ? " block" : " blocks"));
    }

    @Override
    protected int lineColor(int index, int base) {
        return left != Integer.MAX_VALUE && Math.abs(left) <= closeAt.getInt() ? closeColor.get() : base;
    }
}
