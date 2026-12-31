package net.evadeclient.older;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;

/**
 * How the game is about to draw in the GUI (blending, depth, tint), followed by GuiStateMixin. Drawing what waits just
 * before a picture leaves blending off and depth on, so the picture's own way of drawing is put back afterwards.
 */
public final class GuiState {
    private GuiState() {}

    public static boolean blend, depth, depthMask = true;
    public static int src = 1, dst, srcAlpha = 1, dstAlpha;

    public static void flushKeeping(GuiGraphics ctx) {
        boolean b = blend, d = depth, m = depthMask;
        int s = src, t = dst, sa = srcAlpha, ta = dstAlpha;
        float[] c = RenderSystem.getShaderColor();
        float red = c[0], green = c[1], blue = c[2], alpha = c[3];
        boolean tint = red != 1f || green != 1f || blue != 1f || alpha != 1f;
        if (tint) RenderSystem.setShaderColor(1f, 1f, 1f, 1f); // the tint is the picture's, not what waits
        ctx.flush();
        if (tint) RenderSystem.setShaderColor(red, green, blue, alpha);
        if (b) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        RenderSystem.blendFuncSeparate(s, t, sa, ta);
        if (d) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        RenderSystem.depthMask(m);
    }
}
