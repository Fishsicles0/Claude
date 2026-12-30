package net.evadeclient.older;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;

/** A tooltip part that draws its text with the GUI's own context, which vanilla only hands to the picture here. */
public interface TextTooltip extends ClientTooltipComponent {
    default void renderText(GuiGraphics ctx, Font font, int x, int y) {}

    /** Parts that also draw a picture call {@link #renderText} themselves first. */
    @Override
    default void renderImage(Font font, int x, int y, int width, int height, GuiGraphics ctx) { renderText(ctx, font, x, y); }
}
