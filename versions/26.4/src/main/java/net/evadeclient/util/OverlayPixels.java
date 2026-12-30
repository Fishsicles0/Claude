package net.evadeclient.util;

import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.mixin.OverlayTextureAccessor;
import net.evadeclient.render.tex.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * The entity overlay (hurt flash) as a texture whose pixels can be repainted. 26.4 uploads vanilla's once and keeps
 * only the view, so the first use swaps in an identical texture of Evade's.
 */
public final class OverlayPixels {
    private OverlayPixels() {}

    private static OverlayTexture owner;
    private static DynamicTexture texture;

    public static DynamicTexture of(OverlayTexture overlay) {
        if (owner == overlay) return texture;
        NativeImage img = new NativeImage(16, 16, false);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                img.setPixel(x, y, y < 8 ? 0xB2FF0000 : (int) ((1f - x / 15f * 0.75f) * 255f) << 24 | 0xFFFFFF);
            }
        }
        DynamicTexture t = new DynamicTexture(() -> "Evade entity overlay", img);
        var acc = (OverlayTextureAccessor) overlay;
        var old = acc.evade$view();
        acc.evade$setView(t.getTextureView());
        old.close();
        owner = overlay;
        texture = t;
        return t;
    }
}
