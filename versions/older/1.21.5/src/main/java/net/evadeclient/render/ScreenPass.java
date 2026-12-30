package net.evadeclient.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.older.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Full-screen passes: one quad over the target, sampling one texture ("InSampler") with vanilla's screen-quad
 * vertex shader. Glass, Render Scale and the upscaler draw this way; the GPU API differs between Minecraft versions,
 * so it lives here.
 */
public final class ScreenPass {
    private ScreenPass() {}

    /** A pipeline builder with the screen-quad vertex shader and one sampler: add a location and a fragment shader. */
    public static RenderPipeline.Builder builder() {
        return RenderPipeline.builder()
                .withVertexShader("core/blit_screen")
                .withSampler("InSampler")
                .withDepthWrite(false)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withVertexFormat(DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS);
    }

    /** Whether {@code p} compiled (it's compiled on first use; false if its shader failed or isn't loaded yet). */
    public static boolean compiled(RenderPipeline p) {
        if (!sourcesReady()) return false;
        return RenderSystem.getDevice().precompilePipeline(p).isValid();
    }

    private static final net.minecraft.resources.ResourceLocation PROBE = net.minecraft.resources.ResourceLocation.withDefaultNamespace("core/blit_screen");
    private static boolean sourcesSeen;

    /**
     * Whether the game has loaded its shader sources (the first resource load sets them; until then every pipeline
     * compile fails and logs "Couldn't find source for ... shader"). Anything Evade compiles or draws through a
     * pipeline during the loading screen checks this first.
     */
    public static boolean sourcesReady() {
        if (sourcesSeen) return true;
        var mc = net.minecraft.client.Minecraft.getInstance();
        var shaders = mc == null ? null : mc.getShaderManager();
        sourcesSeen = shaders != null && shaders.getShader(PROBE, com.mojang.blaze3d.shaders.ShaderType.VERTEX) != null;
        return sourcesSeen;
    }

    /** Draws {@code src} through {@code p} over all of {@code dst}, keeping what {@code dst} had (no clear). */
    public static void draw(Supplier<String> label, RenderPipeline p, GpuTexture src, GpuSampler sampler, GpuTexture dst) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(dst, OptionalInt.empty())) {
            pass.setPipeline(p);
            pass.setVertexBuffer(0, RenderSystem.getQuadVertexBuffer());
            var shared = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            pass.setIndexBuffer(shared.getBuffer(6), shared.type());
            net.evadeclient.older.Samplers.bind(pass,"InSampler", src, sampler);
            pass.drawIndexed(0, 6); net.evadeclient.older.Samplers.restore();
        }
    }

    /** An offscreen colour target (with depth when asked). */
    public static TextureTarget target(String label, int w, int h, boolean depth) {
        return new TextureTarget(label, w, h, depth);
    }
}
