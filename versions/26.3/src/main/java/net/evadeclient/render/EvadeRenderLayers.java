package net.evadeclient.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

/**
 * Evade's world overlay layers, the 26.x copy: the same four layers on the new renderer. Minecraft 26 uses reversed
 * depth (nearer is greater), so the depth-tested layers test GREATER_THAN_OR_EQUAL; the overlay layers have no depth
 * state at all, so terrain never hides them.
 */
public final class EvadeRenderLayers {
    private EvadeRenderLayers() {}

    private static final DepthStencilState TEST_NO_WRITE = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false);

    private static final RenderPipeline LINES_PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_lines"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(Optional.empty())
            .build();

    private static final RenderPipeline QUADS_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_quads"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .withDepthStencilState(Optional.empty())
            .build();

    private static final RenderPipeline LINES_DEPTH_PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_lines_depth"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(TEST_NO_WRITE)
            .build();

    /** Culled: only the faces turned towards the camera are drawn, so a translucent box isn't tinted twice. */
    private static final RenderPipeline QUADS_DEPTH_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/overlay_quads_depth"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(true)
            .withDepthStencilState(TEST_NO_WRITE)
            .build();

    public static final RenderType LINES = RenderType.create("evade_overlay_lines",
            RenderSetup.builder(LINES_PIPELINE).createRenderSetup());

    public static final RenderType QUADS = RenderType.create("evade_overlay_quads",
            RenderSetup.builder(QUADS_PIPELINE).sortOnUpload().createRenderSetup());

    public static final RenderType LINES_DEPTH = RenderType.create("evade_overlay_lines_depth",
            RenderSetup.builder(LINES_DEPTH_PIPELINE).createRenderSetup());

    /** Nudged a hair towards the camera (like vanilla's debug boxes) so a fill flush with a block face never flickers. */
    public static final RenderType QUADS_DEPTH = RenderType.create("evade_overlay_quads_depth",
            RenderSetup.builder(QUADS_DEPTH_PIPELINE).sortOnUpload()
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());

    /** {@link #QUADS_DEPTH} without the per-frame back-to-front sort: for very big see-through meshes (schematic ghosts). */
    public static final RenderType QUADS_DEPTH_UNSORTED = RenderType.create("evade_overlay_quads_depth_unsorted",
            RenderSetup.builder(QUADS_DEPTH_PIPELINE)
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());
}
