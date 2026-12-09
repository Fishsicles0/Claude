package net.evadeclient.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

/**
 * Overlay layers with depth testing disabled, for chunk borders, waypoints and block outlines, so the overlay is
 * never hidden by terrain. The {@code *_DEPTH} twins are depth-tested like ordinary world geometry (terrain in
 * front hides them) and never write depth, so they can't hide anything drawn after them either.
 */
public final class EvadeRenderLayers {
    private EvadeRenderLayers() {}

    private static final RenderPipeline LINES_PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_lines"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    private static final RenderPipeline QUADS_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_quads"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    private static final RenderPipeline LINES_DEPTH_PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_lines_depth"))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    /** Culled: only the faces turned towards the camera are drawn, so a translucent box isn't tinted twice. */
    private static final RenderPipeline QUADS_DEPTH_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_quads_depth"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    public static final RenderType LINES = RenderType.create("evade_overlay_lines",
            RenderSetup.builder(LINES_PIPELINE).sortOnUpload().createRenderSetup());

    public static final RenderType QUADS = RenderType.create("evade_overlay_quads",
            RenderSetup.builder(QUADS_PIPELINE).sortOnUpload().createRenderSetup());

    public static final RenderType LINES_DEPTH = RenderType.create("evade_overlay_lines_depth",
            RenderSetup.builder(LINES_DEPTH_PIPELINE).sortOnUpload().createRenderSetup());

    /** Nudged a hair towards the camera (like vanilla's debug boxes) so a fill flush with a block face never flickers. */
    public static final RenderType QUADS_DEPTH = RenderType.create("evade_overlay_quads_depth",
            RenderSetup.builder(QUADS_DEPTH_PIPELINE).sortOnUpload()
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());

    /** {@link #QUADS_DEPTH} without the per-frame back-to-front sort: for very big see-through meshes (schematic ghosts). */
    public static final RenderType QUADS_DEPTH_UNSORTED = RenderType.create("evade_overlay_quads_depth_unsorted",
            RenderSetup.builder(QUADS_DEPTH_PIPELINE)
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());
}
