package net.evadeclient.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/** Draws a small dark label on the HUD at a world position (used by Waypoints). */
public final class Label {
    private Label() {}

    public static void draw(GuiGraphics ctx, Vec3 world, String text, int color) {
        draw(ctx, world, text, color, 1f);
    }

    /** As {@link #draw(GuiGraphics, Vec3, String, int)}, {@code scale} times the size, grown about its anchor. */
    public static void draw(GuiGraphics ctx, Vec3 world, String text, int color, float scale) {
        double[] s = Projection.toScreen(world);
        if (s == null) return;
        drawAt(ctx, s[0], s[1], text, color, scale);
    }

    /**
     * The label centred on a screen position (scaled GUI pixels) the caller has already projected, so a position
     * that is also tested for being on screen is projected once. {@code color} is the underline; the text is white
     * (section codes in {@code text} colour parts of it).
     */
    public static void drawAt(GuiGraphics ctx, double sx, double sy, String text, int color, float scale) {
        var tr = Minecraft.getInstance().font;
        int ax = (int) sx, ay = (int) sy;
        if (!(scale > 0f) || Math.abs(scale - 1f) < 0.001f) {
            box(ctx, tr, ax, ay, text, color);
            return;
        }
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(ax, ay);
            m.scale(scale, scale);
            box(ctx, tr, 0, 0, text, color);
        } finally {
            m.popMatrix();
        }
    }

    private static void box(GuiGraphics ctx, Font tr, int cx, int cy, String text, int color) {
        int w = tr.width(text);
        int x = cx - w / 2, y = cy - 5;
        ctx.fill(x - 3, y - 2, x + w + 3, y + 10, 0xA0000000);
        ctx.fill(x - 3, y + 10, x + w + 3, y + 11, color);
        ctx.drawString(tr, text, x, y, 0xFFFFFFFF);
    }
}
