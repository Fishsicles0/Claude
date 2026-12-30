package net.evadeclient.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * Overlay layers with depth testing disabled, for chunk borders, waypoints and block outlines, so the overlay is
 * never hidden by terrain. The {@code *_DEPTH} twins are depth-tested like ordinary world geometry (terrain in
 * front hides them) and never write depth, so they can't hide anything drawn after them either.
 */
public final class EvadeRenderLayers {
    private EvadeRenderLayers() {}

    private static final RenderPipeline LINES_PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(ResourceLocation.fromNamespaceAndPath("evade", "pipeline/overlay_lines"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    private static final RenderPipeline QUADS_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(ResourceLocation.fromNamespaceAndPath("evade", "pipeline/overlay_quads"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    private static final RenderPipeline LINES_DEPTH_PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(ResourceLocation.fromNamespaceAndPath("evade", "pipeline/overlay_lines_depth"))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    /** Culled: only the faces turned towards the camera are drawn, so a translucent box isn't tinted twice. */
    private static final RenderPipeline QUADS_DEPTH_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(ResourceLocation.fromNamespaceAndPath("evade", "pipeline/overlay_quads_depth"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    // This version sets the line width per draw layer, not per vertex: one layer per width (in steps of 0.25).
    private static final java.util.Map<Integer, RenderType> LINES = new java.util.HashMap<>(), LINES_DEPTH = new java.util.HashMap<>(),
            VANILLA_LINES = new java.util.HashMap<>();
    /** Line layers handed out since the last flush. */
    private static final java.util.Set<RenderType> used = new java.util.LinkedHashSet<>(), usedDepth = new java.util.LinkedHashSet<>();

    private static int step(float width) { return Math.max(1, Math.round(width * 4f)); }

    private static RenderType.CompositeState lineState(int step, RenderStateShard.LayeringStateShard layering, RenderStateShard.OutputStateShard output) {
        return RenderType.CompositeState.builder()
                .setLineState(new RenderStateShard.LineStateShard(java.util.OptionalDouble.of(step == 4 ? 1.0001 : step / 4.0)))
                .setLayeringState(layering).setOutputState(output).createCompositeState(false);
    }

    /** Overlay lines (never hidden by terrain) of this width. */
    public static RenderType lines(float width) {
        RenderType t = LINES.computeIfAbsent(step(width), s -> RenderType.create("evade_overlay_lines_" + s, 1536, false, true, LINES_PIPELINE,
                lineState(s, RenderStateShard.NO_LAYERING, RenderStateShard.MAIN_TARGET)));
        used.add(t);
        return t;
    }

    /** Depth-tested lines of this width. */
    public static RenderType linesDepth(float width) {
        RenderType t = LINES_DEPTH.computeIfAbsent(step(width), s -> RenderType.create("evade_overlay_lines_depth_" + s, 1536, false, true, LINES_DEPTH_PIPELINE,
                lineState(s, RenderStateShard.NO_LAYERING, RenderStateShard.MAIN_TARGET)));
        usedDepth.add(t);
        return t;
    }

    /** The game's own line layer (block outline, hitboxes) with this width. */
    public static RenderType vanillaLines(float width) {
        return VANILLA_LINES.computeIfAbsent(step(width), s -> RenderType.create("evade_lines_" + s, 1536, RenderPipelines.LINES,
                lineState(s, RenderStateShard.VIEW_OFFSET_Z_LAYERING, RenderStateShard.ITEM_ENTITY_TARGET)));
    }

    public static void endLines(Buffers buffers) {
        for (RenderType t : used) buffers.endBatch(t);
        used.clear();
    }

    public static void endLinesDepth(Buffers buffers) {
        for (RenderType t : usedDepth) buffers.endBatch(t);
        usedDepth.clear();
    }

    private static RenderType quads(String name, RenderPipeline pipeline, boolean sorted, RenderStateShard.LayeringStateShard layering) {
        return RenderType.create(name, 1536, false, sorted, pipeline, RenderType.CompositeState.builder().setLayeringState(layering).createCompositeState(false));
    }

    public static final RenderType QUADS = quads("evade_overlay_quads", QUADS_PIPELINE, true, RenderStateShard.NO_LAYERING);

    /** Nudged a hair towards the camera (like vanilla's debug boxes) so a fill flush with a block face never flickers. */
    public static final RenderType QUADS_DEPTH = quads("evade_overlay_quads_depth", QUADS_DEPTH_PIPELINE, true, RenderStateShard.VIEW_OFFSET_Z_LAYERING);

    /** {@link #QUADS_DEPTH} without the per-frame back-to-front sort: for very big see-through meshes (schematic ghosts). */
    public static final RenderType QUADS_DEPTH_UNSORTED = quads("evade_overlay_quads_depth_unsorted", QUADS_DEPTH_PIPELINE, false, RenderStateShard.VIEW_OFFSET_Z_LAYERING);
}
