package net.evadeclient.module.hud;

import net.evadeclient.mixin.InGameHudTextAccessor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Vanilla's action bar message (the line above the hotbar: "Now playing", server messages), movable and scalable in
 * the HUD editor. Off, it stays where vanilla puts it.
 */
public class ActionBarHud extends VanillaTextHud {
    /** Vanilla centres the message on 68 GUI pixels above the bottom. */
    private static final int FROM_BOTTOM = 68, HEIGHT = 16;
    private static final String SAMPLE = "Action bar message";

    public ActionBarHud() {
        super("Action Bar", "Move and resize the action bar message above the hotbar.", CENTER, 13);
    }

    @Override
    protected int[] guiSize(boolean sample) {
        Component t;
        if (sample) {
            t = Component.literal(SAMPLE);
        } else {
            if (!(mc.gui instanceof InGameHudTextAccessor a) || a.evade$overlayMessage() == null || a.evade$overlayRemaining() <= 0) return null;
            t = a.evade$overlayMessage();
        }
        return new int[]{mc.font.width(t) + 8, HEIGHT};
    }

    @Override protected float vanillaX(int sw, int sh, int w, int h) { return sw / 2 - w / 2f; }

    @Override protected float vanillaY(int sw, int sh, int w, int h) { return sh - FROM_BOTTOM - HEIGHT / 2f; }

    @Override
    protected void drawSample(GuiGraphics ctx, int w, int h) {
        var tr = mc.font;
        int tw = tr.width(SAMPLE);
        ctx.drawStringWithBackdrop(tr, Component.literal(SAMPLE), (w - tw) / 2, h / 2 - 4, tw, 0xFFFFFFFF);
    }
}
