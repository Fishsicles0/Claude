package net.evadeclient.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.RenderPassLayouts;
import java.util.function.Supplier;

/**
 * Full-screen passes: one triangle over the target, sampling one texture ("InSampler") with vanilla's screen-quad
 * vertex shader. 26.4 version: pipelines are compiled for the kind of pass (layout) they are drawn in.
 */
public final class ScreenPass {
    private ScreenPass() {}

    private static final RenderPassLayout.Subpass SUBPASS = RenderPassLayouts.COLOR_ONLY.subpass(0);

    public static RenderPipeline.Builder builder() {
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withVertexShader("core/screentriangle")
                .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(ColorTargetState.DEFAULT);
    }

    public static boolean compiled(RenderPipeline p) {
        return RenderSystem.getCompiledPipelineNullable(p, SUBPASS) != null;
    }

    private static boolean sourcesSeen;

    /**
     * Whether the first resource load has finished. Until then 26.x compiles pipelines through its loading-screen
     * cache, which only has vanilla's shaders: compiling Evade's there fails and logs "Couldn't find source".
     */
    public static boolean sourcesReady() {
        if (sourcesSeen) return true;
        var mc = net.minecraft.client.Minecraft.getInstance();
        sourcesSeen = mc != null && mc.gui != null && mc.gui.overlay() == null && mc.getResourceManager() != null;
        return sourcesSeen;
    }

    public static void draw(Supplier<String> label, RenderPipeline p, GpuTextureView src, GpuSampler sampler, GpuTextureView dst) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(label, RenderPassLayouts.COLOR_ONLY, dst)) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(p, SUBPASS));
            pass.setUniform("InSampler", src, sampler);
            pass.draw(3, 1, 0, 0);
        }
    }

    public static TextureTarget target(String label, int w, int h, boolean depth) {
        return new TextureTarget(label, w, h, GpuFormat.RGBA8_UNORM, depth ? GpuFormat.D32_FLOAT : null);
    }
}
