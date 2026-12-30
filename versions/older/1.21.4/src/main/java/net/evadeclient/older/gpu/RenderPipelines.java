package net.evadeclient.older.gpu;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.ResourceLocation;

/** The game's pipelines Evade asks for by name. GuiDraw turns the GUI ones into this version's own layers where it can. */
public final class RenderPipelines {
    private RenderPipelines() {}

    public static RenderPipeline.Builder flatSnippet() {
        return RenderPipeline.builder().withVertexShader(id("core/flat")).withFragmentShader(id("core/flat")).withBlend(BlendFunction.TRANSLUCENT)
                .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS);
    }

    public static RenderPipeline.Builder texturedSnippet() {
        return RenderPipeline.builder().withVertexShader(id("core/textured")).withFragmentShader(id("core/textured")).withSampler("Sampler0")
                .withBlend(BlendFunction.TRANSLUCENT).withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS);
    }

    public static final RenderPipeline GUI = flatSnippet().withLocation(id("pipeline/gui")).build();
    public static final RenderPipeline GUI_TEXTURED = texturedSnippet().withLocation(id("pipeline/gui_textured")).build();
    public static final RenderPipeline VIGNETTE = texturedSnippet().withLocation(id("pipeline/vignette")).build();
    public static final RenderPipeline CROSSHAIR = texturedSnippet().withLocation(id("pipeline/crosshair")).withBlend(BlendFunction.INVERT).build();
    /** A plain full-screen copy: no blending, writes colour and alpha. */
    public static final RenderPipeline TRACY_BLIT = RenderPipeline.builder().withLocation(id("pipeline/copy")).withVertexShader(id("core/screen"))
            .withFragmentShader(id("core/copy")).withSampler("InSampler").withDepthWrite(false).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withVertexFormat(DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS).build();

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("evade", path); }
}
