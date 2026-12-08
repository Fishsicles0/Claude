package net.evadeclient.module.hud;

import net.evadeclient.mixin.InGameHudTextAccessor;
import net.evadeclient.mixin.SubtitleEntryAccessor;
import net.evadeclient.mixin.SubtitlesHudAccessor;
import net.minecraft.client.gui.GuiGraphics;
import java.util.List;

/**
 * Vanilla's sound subtitles (switched on with the widget, or in Accessibility settings), movable and scalable in the HUD editor. Off, they
 * stay in the bottom-right corner where vanilla puts them. Shows exactly what vanilla lists, nothing more.
 */
public class SoundSubtitlesHud extends VanillaTextHud {
    /** Vanilla's list ends 30 GUI pixels above the bottom, 1 from the right; each line is 10 tall. */
    private static final int BOTTOM_GAP = 30, LINE = 10;
    private static final String[] SAMPLE = {"Footsteps", "Door creaks"};

    private final net.evadeclient.setting.BooleanSetting turnOn = add(new net.evadeclient.setting.BooleanSetting("Turn On Subtitles", true)
            .describe("Switch the game's subtitles on with this widget (and off again after, if they were off)."));
    /**
     * Whether this widget switched vanilla's subtitles on (so it switches them off again). Saved, because the game
     * keeps the option on across restarts once anything saves options.txt.
     */
    private final net.evadeclient.setting.BooleanSetting turnedOnSaved = add(new net.evadeclient.setting.BooleanSetting("Turned Subtitles On", false).hidden());

    public SoundSubtitlesHud() {
        super("Subtitles", "Move and resize the sound subtitles. Turns the game's subtitles on for you.", -1, -13);
    }

    @Override
    protected void onEnable() {
        super.onEnable();
        if (turnOn.get() && mc.options != null && !mc.options.showSubtitles().get()) {
            mc.options.showSubtitles().set(true);
            turnedOnSaved.set(true);
        }
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        if (turnedOnSaved.get() && mc.options != null) mc.options.showSubtitles().set(false);
        turnedOnSaved.set(false);
    }

    private int arrows() {
        var tr = mc.font;
        return tr.width("<") + tr.width(" ") + tr.width(">") + tr.width(" ");
    }

    @Override
    protected int[] guiSize(boolean sample) {
        var tr = mc.font;
        int max = 0, n;
        if (sample) {
            for (String s : SAMPLE) max = Math.max(max, tr.width(s));
            n = SAMPLE.length;
        } else {
            if (!mc.options.showSubtitles().get()) return null;
            if (!(mc.gui instanceof InGameHudTextAccessor a)) return null;
            List<Object> entries = ((SubtitlesHudAccessor) a.evade$subtitlesHud()).evade$entries();
            if (entries.isEmpty()) return null;
            n = entries.size();
            for (Object e : entries) max = Math.max(max, tr.width(((SubtitleEntryAccessor) e).evade$text()));
        }
        int half = (max + arrows()) / 2;
        return new int[]{half * 2 + 2, n * LINE};
    }

    @Override protected float vanillaX(int sw, int sh, int w, int h) { return sw - 1 - w; }

    @Override protected float vanillaY(int sw, int sh, int w, int h) { return sh - BOTTOM_GAP - h; }

    @Override
    protected void drawSample(GuiGraphics ctx, int w, int h) {
        var tr = mc.font;
        int bg = mc.options.getBackgroundColor(0.8F);
        for (int i = 0; i < SAMPLE.length; i++) {
            // Bottom line first, as vanilla stacks them upwards.
            int top = h - (i + 1) * LINE;
            ctx.fill(0, top, w, top + LINE, bg);
            String s = SAMPLE[i];
            ctx.drawString(tr, s, (w - tr.width(s)) / 2, top + 1, 0xFFFFFFFF);
            if (i == 0) ctx.drawString(tr, ">", w - 1 - tr.width(">"), top + 1, 0xFFFFFFFF);
        }
    }
}
