package net.evadeclient.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/**
 * Overlay layers with depth testing disabled, for chunk borders, waypoints and block outlines, so the overlay is
 * never hidden by terrain. The {@code *_DEPTH} twins are depth-tested like ordinary world geometry (terrain in
 * front hides them) and never write depth, so they can't hide anything drawn after them either.
 */
public final class EvadeRenderLayers {
    private EvadeRenderLayers() {}

    // This version sets the line width per draw layer, not per vertex: one layer per width (in steps of 0.25).
    private static final java.util.Map<Integer, RenderType> LINES = new java.util.HashMap<>(), LINES_DEPTH = new java.util.HashMap<>(),
            VANILLA_LINES = new java.util.HashMap<>();
    /** Line layers handed out since the last flush. */
    private static final java.util.Set<RenderType> used = new java.util.LinkedHashSet<>(), usedDepth = new java.util.LinkedHashSet<>();

    private static int step(float width) { return Math.max(1, Math.round(width * 4f)); }

    private static RenderType lineType(String name, int step, boolean sorted, RenderStateShard.LayeringStateShard layering, RenderStateShard.OutputStateShard output,
                                       RenderStateShard.DepthTestStateShard depth, boolean writeDepth) {
        return RenderType.create(name + step, DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536, false, sorted, RenderType.CompositeState.builder()
                .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                .setLineState(new RenderStateShard.LineStateShard(java.util.OptionalDouble.of(step == 4 ? 1.0001 : step / 4.0)))
                .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                .setLayeringState(layering).setOutputState(output).setDepthTestState(depth)
                .setWriteMaskState(writeDepth ? RenderStateShard.COLOR_DEPTH_WRITE : RenderStateShard.COLOR_WRITE)
                .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));
    }

    /** Overlay lines (never hidden by terrain) of this width. */
    public static RenderType lines(float width) {
        RenderType t = LINES.computeIfAbsent(step(width), s -> lineType("evade_overlay_lines_", s, true, RenderStateShard.NO_LAYERING,
                RenderStateShard.MAIN_TARGET, RenderStateShard.NO_DEPTH_TEST, false));
        used.add(t);
        return t;
    }

    /** Depth-tested lines of this width. */
    public static RenderType linesDepth(float width) {
        RenderType t = LINES_DEPTH.computeIfAbsent(step(width), s -> lineType("evade_overlay_lines_depth_", s, true, RenderStateShard.NO_LAYERING,
                RenderStateShard.MAIN_TARGET, RenderStateShard.LEQUAL_DEPTH_TEST, false));
        usedDepth.add(t);
        return t;
    }

    /** The game's own line layer (block outline, hitboxes) with this width. */
    public static RenderType vanillaLines(float width) {
        return VANILLA_LINES.computeIfAbsent(step(width), s -> lineType("evade_lines_", s, false, RenderStateShard.VIEW_OFFSET_Z_LAYERING,
                RenderStateShard.ITEM_ENTITY_TARGET, RenderStateShard.LEQUAL_DEPTH_TEST, true));
    }

    public static void endLines(Buffers buffers) {
        for (RenderType t : used) buffers.endBatch(t);
        used.clear();
    }

    public static void endLinesDepth(Buffers buffers) {
        for (RenderType t : usedDepth) buffers.endBatch(t);
        usedDepth.clear();
    }

    private static RenderType quads(String name, boolean depth, boolean sorted, RenderStateShard.LayeringStateShard layering) {
        return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, sorted, RenderType.CompositeState.builder()
                .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                .setLayeringState(layering)
                .setDepthTestState(depth ? RenderStateShard.LEQUAL_DEPTH_TEST : RenderStateShard.NO_DEPTH_TEST)
                .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                .setCullState(depth ? RenderStateShard.CULL : RenderStateShard.NO_CULL) // culled: a translucent box isn't tinted twice
                .createCompositeState(false));
    }

    public static final RenderType QUADS = quads("evade_overlay_quads", false, true, RenderStateShard.NO_LAYERING);

    /** Nudged a hair towards the camera (like vanilla's debug boxes) so a fill flush with a block face never flickers. */
    public static final RenderType QUADS_DEPTH = quads("evade_overlay_quads_depth", true, true, RenderStateShard.VIEW_OFFSET_Z_LAYERING);

    /** {@link #QUADS_DEPTH} without the per-frame back-to-front sort: for very big see-through meshes (schematic ghosts). */
    public static final RenderType QUADS_DEPTH_UNSORTED = quads("evade_overlay_quads_depth_unsorted", true, false, RenderStateShard.VIEW_OFFSET_Z_LAYERING);
}
