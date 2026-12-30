package net.evadeclient.util;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;

/** Copies a texture into a buffer and calls back once the graphics card has finished (26.4 split the two). */
public final class Readback {
    private Readback() {}

    public static void copy(CommandEncoder encoder, GpuTexture from, GpuBuffer to, long offset, Runnable done, int mip) {
        encoder.copyTextureToBuffer(from, to, offset, mip);
        RenderSystem.queueFencedTask(done);
    }
}
