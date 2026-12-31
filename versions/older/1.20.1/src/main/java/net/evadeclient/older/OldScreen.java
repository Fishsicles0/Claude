package net.evadeclient.older;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The base of Evade's screens: the background and the wheel in the shape later versions have. */
public abstract class OldScreen extends Screen {
    protected OldScreen(Component title) { super(title); }

    /** The world blurred and darkened, or the panorama outside of one. Drawn before the screen itself (MenuBlurScreenMixin). */
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        if (minecraft.level == null) Panorama.behindMenu(ctx, width, height, minecraft.getDeltaFrameTime());
        else super.renderBackground(ctx);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        return super.mouseScrolled(mouseX, mouseY, vertical);
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double vertical) { return mouseScrolled(mouseX, mouseY, 0, vertical); }
}
