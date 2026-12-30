package net.evadeclient.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Supplier;
import net.evadeclient.older.GpuSampler;
import net.evadeclient.older.Samplers;
import net.evadeclient.older.gpu.DepthTestFunction;
import net.evadeclient.older.gpu.GpuDevice;
import net.evadeclient.older.gpu.GpuTexture;
import net.evadeclient.older.gpu.RenderPipeline;
import net.minecraft.resources.ResourceLocation;

/**
 * Full-screen passes: one quad over the target, sampling one texture ("InSampler"). Glass, Render Scale and the
 * upscaler draw this way; the GPU API differs between Minecraft versions, so it lives here.
 */
public final class ScreenPass {
    private ScreenPass() {}

    /** A pipeline builder with the screen-quad vertex shader and one sampler: add a location and a fragment shader. */
    public static RenderPipeline.Builder builder() {
        return RenderPipeline.builder()
                .withVertexShader(ResourceLocation.fromNamespaceAndPath("evade", "core/screen"))
                .withSampler("InSampler")
                .withDepthWrite(false)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withVertexFormat(DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS);
    }

    /** Whether {@code p} compiled (it's compiled on first use; false if its shader failed or isn't loaded yet). */
    public static boolean compiled(RenderPipeline p) {
        return sourcesReady() && GpuDevice.get().precompilePipeline(p).isValid();
    }

    private static boolean sourcesSeen;

    /** Whether the game has loaded its resources, and with them the shaders. */
    public static boolean sourcesReady() {
        if (!sourcesSeen) sourcesSeen = GpuDevice.sourcesReady();
        return sourcesSeen;
    }

    /** Draws {@code src} through {@code p} over all of {@code dst}, keeping what {@code dst} had (no clear). */
    public static void draw(Supplier<String> label, RenderPipeline p, GpuTexture src, GpuSampler sampler, GpuTexture dst) {
        Samplers.bind(src, sampler);
        try {
            GpuDevice.get().screen(p, src, dst);
        } finally {
            Samplers.restore();
        }
    }

    /** An offscreen colour target (with depth when asked). */
    public static TextureTarget target(String label, int w, int h, boolean depth) { return new TextureTarget(w, h, depth); }
}
