package net.evadeclient.gui;

import net.evadeclient.util.UiFont;
import net.minecraft.client.Minecraft;

/**
 * How the panels, dialogs and the HUD editor's chrome fit the window. They are laid out in design px and drawn at the
 * largest whole number of device px per design px that fits a 900 x 532 design (at most the GUI scale), so they look the
 * same at GUI 2 and 3 and stay crisp at 4K. Windows too small for 2 device px get a smaller canvas (700 x 420) in
 * quarter steps, as the Wardrobe does: 1280 x 720 draws at 1.5 and 1600 x 900 at 2, instead of both falling back to 1
 * with text too small to read. 854 x 480 draws at 1.
 *
 * @param vs      GUI px per design px (multiply design coordinates by this to draw; divide the mouse by it)
 * @param px      device px per design px
 * @param compact whether the window is in the kit's {@link net.evadeclient.gui.kit.Tier#COMPACT} tier (screens drop
 *                descriptions, columns and labels)
 */
public record PanelFit(double vs, double px, boolean compact) {
    public static final int DESIGN_W = 900, DESIGN_H = 532, SMALL_W = 700, SMALL_H = 420, MIN_W = 660, MIN_H = 400;
    private static final PanelFit ONE = new PanelFit(1, 2, false);

    public static PanelFit of(Minecraft client) {
        if (client == null || client.getWindow() == null) return ONE;
        var win = client.getWindow();
        double gs = Math.max(1, win.getGuiScale());
        double fw = win.getWidth(), fh = win.getHeight();
        if (fw <= 0 || fh <= 0) return ONE;
        double fit = Math.min(fw / DESIGN_W, fh / DESIGN_H);
        if (fit < 2) fit = Math.min(2, Math.min(fw / SMALL_W, fh / SMALL_H));
        if (fit < 1) fit = Math.min(1, Math.min(fw / MIN_W, fh / MIN_H)); // every layout still fits at 1 down to here
        double k = Math.min(gs, step(fit));
        // The layout tier is the kit's (one answer for every screen); the scale above is the menu's.
        return new PanelFit(k / gs, k, net.evadeclient.gui.kit.Tier.compact());
    }

    /**
     * Device px per design px for a design that would fit {@code fit} times: whole numbers from 2, quarter steps between
     * 1 and 2 (the font has an atlas for each, so text stays sharp), and whatever fits below 1.
     */
    public static double step(double fit) {
        return fit >= 2 ? Math.floor(fit) : fit >= 1 ? Math.floor(fit * 4) / 4 : fit;
    }

    /** The smooth-font atlas scale for text drawn in these design px ({@link UiFont#designG}). */
    public int fontG() {
        return Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, (int) Math.ceil(px - 0.01)));
    }
}
