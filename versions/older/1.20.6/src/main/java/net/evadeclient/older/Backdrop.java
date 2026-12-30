package net.evadeclient.older;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;

/** Text on the background the player chose in the game's accessibility settings; from 1.21 on the game has this itself. */
public final class Backdrop {
    private Backdrop() {}

    public static void text(GuiGraphics ctx, Font font, Component text, int x, int y, int width, int color) {
        int back = Minecraft.getInstance().options.getBackgroundColor(0f);
        if (back != 0) ctx.fill(x - 2, y - 2, x + width + 2, y + 11, FastColor.ARGB32.multiply(back, color));
        ctx.drawString(font, text, x, y, color, true);
    }
}
