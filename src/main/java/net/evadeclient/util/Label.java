package net.evadeclient.util;

import net.evadeclient.hud.HudDraw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.MutableComponent;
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
     * that is also tested for being on screen is projected once. {@code color} is the dot before the name; the text is white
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

    /** The HUD's plate: dark, rounded and soft-edged, with the waypoint's colour as a dot before the name. */
    private static void box(GuiGraphics ctx, Font tr, int cx, int cy, String text, int color) {
        MutableComponent t = HudDraw.styled(text, true);
        int w = tr.width(t) + DOT + GAP;
        int x = cx - w / 2, y = cy - 5;
        float a = (color >>> 24) / 255f;
        Theme.round(ctx, x - 5, y - 3, x + w + 5, y + 11, Theme.alpha(0xFF121215, 0.78f), 4);
        HudDraw.obsidianRim(ctx, x - 5, y - 3, x + w + 5, y + 11, 4, 1f);
        Theme.disc(ctx, x, cy - DOT / 2 - 1, DOT, color);
        HudDraw.text(ctx, tr, t, x + DOT + GAP, y, Theme.alpha(0xFFFFFFFF, Math.max(0.75f, a)), false);
    }

    private static final int DOT = 4, GAP = 4;
}
