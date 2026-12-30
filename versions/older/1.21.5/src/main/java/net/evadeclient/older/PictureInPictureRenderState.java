package net.evadeclient.older;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.Nullable;

/** What a picture drawn off screen and shown in the GUI needs (1.21.6 and newer have this in the game). */
public interface PictureInPictureRenderState {
    int x0();
    int x1();
    int y0();
    int y1();
    float scale();
    @Nullable ScreenRectangle scissorArea();
    @Nullable ScreenRectangle bounds();

    @Nullable
    static ScreenRectangle getBounds(int x0, int y0, int x1, int y1, @Nullable ScreenRectangle scissor) {
        ScreenRectangle r = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
        return scissor != null ? scissor.intersection(r) : r;
    }
}
