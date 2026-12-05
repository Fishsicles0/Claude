package net.evadeclient.util;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * Uploads part of an image to the same spot of a texture. 26.x only takes whole images or a packed buffer, so the
 * region's rows are copied into a small buffer first (RGBA bytes, as NativeImage keeps them).
 */
public final class TexUpload {
    private TexUpload() {}

    public static void region(GpuTexture tex, NativeImage img, int x, int y, int w, int h) {
        ByteBuffer buf = MemoryUtil.memAlloc(w * h * 4);
        try {
            long src = img.getPointer(), dst = MemoryUtil.memAddress(buf);
            int stride = img.getWidth() * 4;
            for (int row = 0; row < h; row++)
                MemoryUtil.memCopy(src + (long) (y + row) * stride + x * 4L, dst + (long) row * w * 4, w * 4L);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(tex, buf, 0, 0, x, y, w, h);
        } finally {
            MemoryUtil.memFree(buf);
        }
    }
}
