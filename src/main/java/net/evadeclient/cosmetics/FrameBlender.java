package net.evadeclient.cosmetics;

//#if MC26
//#else
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.evadeclient.render.ScreenPass;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.OptionalInt;

/**
 * An animated texture whose frames live on the graphics card: the strip is uploaded once, and a small draw into the
 * frame-sized texture everyone samples blends two of its frames. The result is an ordinary texture, so every render
 * type and every shader pack uses it as before.
 */
final class FrameBlender extends AbstractTexture {
    private static final RenderPipeline PIPELINE = ScreenPass.builder()
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/cosmetic_frames"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("evade", "core/cosmetic_frames"))
            .withUniform("Frames", UniformType.UNIFORM_BUFFER)
            .withoutBlend()
            .build();

    private final int width, rows;
    private final GpuTexture strip;
    private final GpuTextureView stripView;
    private final GpuBuffer step;
    private final ByteBuffer scratch = MemoryUtil.memAlloc(16);

    /** Whether the blending shader is ready (not before the game has loaded its shaders). */
    static boolean ready(int stripHeight) {
        return ScreenPass.compiled(PIPELINE) && stripHeight <= RenderSystem.getDevice().getMaxTextureSize();
    }

    /** {@code pixels}: {@code frames} frames of {@code width} x {@code rows}, one under another, ABGR. */
    FrameBlender(String name, int[] pixels, int width, int rows, int frames) {
        this.width = width;
        this.rows = rows;
        GpuDevice gpu = RenderSystem.getDevice();
        int use = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
        strip = gpu.createTexture(name + " frames", use, TextureFormat.RGBA8, width, rows * frames, 1, 1);
        stripView = gpu.createTextureView(strip);
        try (NativeImage img = new NativeImage(width, rows * frames, false)) {
            MemoryUtil.memIntBuffer(img.getPointer(), pixels.length).put(pixels);
            gpu.createCommandEncoder().writeToTexture(strip, img);
        }
        texture = gpu.createTexture(name, use | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_RENDER_ATTACHMENT, TextureFormat.RGBA8, width, rows, 1, 1);
        textureView = gpu.createTextureView(texture);
        sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
        step = gpu.createBuffer(() -> name + " step", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16);
    }

    void show(int a, int b, float f) {
        scratch.clear();
        scratch.putFloat(a).putFloat(b).putFloat(f).putFloat(rows).flip();
        var enc = RenderSystem.getDevice().createCommandEncoder();
        enc.writeToBuffer(step.slice(), scratch);
        try (RenderPass pass = enc.createRenderPass(() -> "Evade cosmetic frame", textureView, OptionalInt.empty())) {
            pass.setPipeline(PIPELINE);
            pass.bindTexture("InSampler", stripView, sampler);
            pass.setUniform("Frames", step);
            pass.draw(0, 3);
        }
    }

    /** Tests: shows these pixels (one frame, ARGB) until the next {@link #show}. */
    void showForTest(int[] argb) {
        try (NativeImage img = new NativeImage(width, rows, false)) {
            for (int y = 0; y < rows; y++) for (int x = 0; x < width; x++) img.setPixel(x, y, argb[y * width + x]);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, img);
        }
    }

    @Override
    public void close() {
        super.close();
        stripView.close();
        strip.close();
        step.close();
        MemoryUtil.memFree(scratch);
    }
}
//#endif
