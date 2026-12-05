package net.evadeclient.util;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;

/** Uploads part of an image to the same spot of a texture (map tiles update a 16x16 chunk at a time). */
public final class TexUpload {
    private TexUpload() {}

    public static void region(GpuTexture tex, NativeImage img, int x, int y, int w, int h) {
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(tex, img, 0, 0, x, y, w, h, x, y);
    }
}
