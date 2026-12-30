package net.evadeclient.cosmetics;

import net.minecraft.client.renderer.texture.AbstractTexture;

/** Blending animated textures on the graphics card is 1.21.11 only: here {@link AnimatedTexture} blends and uploads them. */
final class FrameBlender extends AbstractTexture {
    static boolean ready(int stripHeight) { return false; }

    FrameBlender(String name, int[] pixels, int width, int rows, int frames) { throw new UnsupportedOperationException(); }

    void show(int a, int b, float f) {}

    void showForTest(int[] argb) {}
}
