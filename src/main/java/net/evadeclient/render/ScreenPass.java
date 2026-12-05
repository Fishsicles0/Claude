package net.evadeclient.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Full-screen passes: one triangle over the target, sampling one texture ("InSampler") with vanilla's screen-quad
 * vertex shader. Glass, Render Scale and the upscaler draw this way; the GPU API differs between Minecraft versions,
 * so it lives here.
 */
public final class ScreenPass {
    private ScreenPass() {}

    /** A pipeline builder with the screen-quad vertex shader and one sampler: add a location and a fragment shader. */
    public static RenderPipeline.Builder builder() {
        return RenderPipeline.builder()
                .withVertexShader("core/screenquad")
                .withSampler("InSampler")
                .withDepthWrite(false)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
    }

    /** Whether {@code p} compiled (it's compiled on first use; false only if its shader failed). */
    public static boolean compiled(RenderPipeline p) {
        return RenderSystem.getDevice().precompilePipeline(p).isValid();
    }

    /** Draws {@code src} through {@code p} over all of {@code dst}, keeping what {@code dst} had (no clear). */
    public static void draw(Supplier<String> label, RenderPipeline p, GpuTextureView src, GpuSampler sampler, GpuTextureView dst) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(label, dst, OptionalInt.empty())) {
            pass.setPipeline(p);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", src, sampler);
            pass.draw(0, 3);
        }
    }

    /** An offscreen colour target (with depth when asked). */
    public static TextureTarget target(String label, int w, int h, boolean depth) {
        return new TextureTarget(label, w, h, depth);
    }
}
