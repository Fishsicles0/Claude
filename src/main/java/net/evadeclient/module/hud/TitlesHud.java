package net.evadeclient.module.hud;

import net.evadeclient.mixin.InGameHudTextAccessor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Vanilla's big title and subtitle, movable and scalable in the HUD editor. Off, they stay where vanilla puts them. */
public class TitlesHud extends VanillaTextHud {
    /** Vanilla's title box: from 48 GUI pixels above the screen's middle to 32 below (title at 4x, subtitle at 2x). */
    private static final int ABOVE = 48, HEIGHT = 80;

    public TitlesHud() {
        super("Titles", "Move and resize the big title and subtitle text servers show.", CENTER, 13);
    }

    @Override
    protected int[] guiSize(boolean sample) {
        var tr = mc.font;
        Component title, sub;
        if (sample) {
            title = Component.literal("Title");
            sub = Component.literal("Subtitle");
        } else {
            if (!(mc.gui instanceof InGameHudTextAccessor a) || a.evade$title() == null || a.evade$titleRemainTicks() <= 0) return null;
            title = a.evade$title();
            sub = a.evade$subtitle();
        }
        int w = (tr.width(title) + 4) * 4;
        if (sub != null) w = Math.max(w, (tr.width(sub) + 4) * 2);
        return new int[]{w, HEIGHT};
    }

    @Override protected float vanillaX(int sw, int sh, int w, int h) { return sw / 2 - w / 2f; }

    @Override protected float vanillaY(int sw, int sh, int w, int h) { return sh / 2 - ABOVE; }

    @Override
    protected void drawSample(GuiGraphics ctx, int w, int h) {
        var tr = mc.font;
        var m = ctx.pose();
        int cx = w / 2;
        m.pushMatrix();
        m.translate(cx, ABOVE);
        m.pushMatrix();
        m.scale(4f, 4f);
        int tw = tr.width("Title");
        ctx.drawStringWithBackdrop(tr, Component.literal("Title"), -tw / 2, -10, tw, 0xFFFFFFFF);
        m.popMatrix();
        m.scale(2f, 2f);
        int sw = tr.width("Subtitle");
        ctx.drawStringWithBackdrop(tr, Component.literal("Subtitle"), -sw / 2, 5, sw, 0xFFFFFFFF);
        m.popMatrix();
    }
}
