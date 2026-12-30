package net.evadeclient.older;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.resources.ResourceLocation;

/** The menus' panorama: here only the game's title screen has one, so Evade's screens share their own. */
public final class Panorama {
    private Panorama() {}

    public static final ResourceLocation OVERLAY = new ResourceLocation("textures/gui/title/background/panorama_overlay.png");
    private static final PanoramaRenderer PANORAMA = new PanoramaRenderer(TitleScreen.CUBE_MAP);

    public static PanoramaRenderer get() { return PANORAMA; }

    /** What later versions put behind a menu outside a world: the panorama, blurred and darkened. */
    public static void behindMenu(GuiGraphics ctx, int w, int h, float delta) {
        ctx.flush();
        PANORAMA.render(delta, 1f);
        GuiDraw.blur(ctx);
        ctx.fill(0, 0, w, h, 0x80101010);
    }
}
