package net.evadeclient.gui;

import net.evadeclient.util.UiFont;
import net.minecraft.client.MinecraftClient;

/**
 * How the panels, dialogs and the HUD editor's chrome fit the window: the same rule as the Evade menu. They are laid
 * out in design px and drawn at the largest whole number of device px per design px that fits a 900 x 532 design
 * (at most the GUI scale), so they look the same at GUI 2 and 3 and stay crisp at 4K. Small windows (under 1.5 device
 * px per design px) get the compact tier: 1 device px per design px, measured against a 660 x 400 design, instead of
 * 2 device px per design px overflowing the window (854 x 480 at GUI 2 lays out on 854 x 480 design px, not 427 x 240).
 *
 * @param vs      GUI px per design px (multiply design coordinates by this to draw; divide the mouse by it)
 * @param px      device px per design px
 * @param compact whether the window is in the kit's {@link net.evadeclient.gui.kit.Tier#COMPACT} tier (screens drop
 *                descriptions, columns and labels)
 */
public record PanelFit(double vs, double px, boolean compact) {
    public static final int DESIGN_W = 900, DESIGN_H = 532, COMPACT_W = 660, COMPACT_H = 400;
    private static final PanelFit ONE = new PanelFit(1, 2, false);

    public static PanelFit of(MinecraftClient client) {
        if (client == null || client.getWindow() == null) return ONE;
        var win = client.getWindow();
        double gs = Math.max(1, win.getScaleFactor());
        double fw = win.getFramebufferWidth(), fh = win.getFramebufferHeight();
        if (fw <= 0 || fh <= 0) return ONE;
        double fit = Math.min(fw / DESIGN_W, fh / DESIGN_H);
        boolean compact = fit < 1.5;
        if (compact) fit = Math.min(fw / COMPACT_W, fh / COMPACT_H);
        double k = fit >= 1 ? Math.min(gs, Math.floor(fit)) : fit;
        // The layout tier is the kit's (one answer for every screen); the scale above is the menu's.
        return new PanelFit(k / gs, k, net.evadeclient.gui.kit.Tier.compact());
    }

    /** The smooth-font atlas scale for text drawn in these design px ({@link UiFont#designG}). */
    public int fontG() {
        return Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, (int) Math.ceil(px - 0.01)));
    }
}
