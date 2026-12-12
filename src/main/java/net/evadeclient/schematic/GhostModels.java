package net.evadeclient.schematic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ghost blocks near you drawn with the block's real model and textures, see-through, so you can tell a stair from a
 * slab or redstone from a repeater at a glance (further out they stay flat colours). The quads of each block kind are
 * looked up once and reused; a frame only copies them into the buffer. Full brightness, so ghosts read in the dark.
 */
public final class GhostModels {
    private GhostModels() {}

    /** Quads per block state: index 0-5 the faces against each direction, 6 the rest. */
    private static final Map<BlockState, List<?>[]> CACHE = new IdentityHashMap<>();
    private static Object cacheFor;
    private static final Direction[] DIRS = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final int[] DIR_BIT = {GhostMesh.DOWN, GhostMesh.UP, GhostMesh.NORTH, GhostMesh.SOUTH, GhostMesh.WEST, GhostMesh.EAST};

    /** Forget cached models (another placement, or the resource packs changed). */
    public static void clear() { CACHE.clear(); }

    /** The render type the ghosts go in: the game's own see-through block layer. */
    public static net.minecraft.client.renderer.rendertype.RenderType type() {
        return net.minecraft.client.renderer.rendertype.RenderTypes.translucentMovingBlock();
    }

    /**
     * Draws the mesh's textured ghosts. {@code ox/oy/oz}: the placement origin minus the camera. {@code alpha}: 0-1.
     * Returns how many quads it wrote.
     */
    public static int draw(GhostMesh mesh, BlockState[] palette, VertexConsumer vc, PoseStack ps, float ox, float oy, float oz, float alpha) {
        if (mesh.texturedCount == 0) return 0;
        Minecraft mc = Minecraft.getInstance();
        Object models = mc.getModelManager();
        if (cacheFor != models) { CACHE.clear(); cacheFor = models; }
        int written = 0;
        for (int i = 0; i < mesh.texturedCount; i++) {
            long t = mesh.textured[i];
            int dx = (int) (t & 0xFFF), dy = (int) ((t >>> 12) & 0xFFF), dz = (int) ((t >>> 24) & 0xFFF);
            int pi = (int) ((t >>> 36) & 0x7FFF), hide = (int) ((t >>> 51) & 0x3F);
            if (pi >= palette.length || palette[pi] == null) continue;
            BlockState state = palette[pi];
            List<?>[] q = CACHE.computeIfAbsent(state, GhostModels::quads);
            ps.pushPose();
            ps.translate(ox + dx, oy + dy, oz + dz);
            PoseStack.Pose pose = ps.last();
            for (int f = 0; f < 7; f++) {
                if (f < 6 && (hide & DIR_BIT[f]) != 0) continue;
                for (Object o : q[f]) { put(vc, pose, o, state, alpha); written++; }
            }
            ps.popPose();
        }
        return written;
    }

    private static List<?>[] quads(BlockState state) {
        List<?>[] out = new List<?>[7];
        for (int i = 0; i < 7; i++) out[i] = new ArrayList<>();
        try {
            Minecraft mc = Minecraft.getInstance();
            //#if MC26
            //$$ var model = mc.getModelManager().getBlockStateModelSet().get(state);
            //$$ List<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart> parts = new ArrayList<>();
            //$$ model.collectParts(RandomSource.create(42L), parts);
            //$$ for (var part : parts) {
            //#else
            var model = mc.getBlockRenderer().getBlockModel(state);
            for (var part : model.collectParts(RandomSource.create(42L))) {
            //#endif
                for (int i = 0; i < 6; i++) addAll(out[i], part.getQuads(DIRS[i]));
                addAll(out[6], part.getQuads(null));
            }
        } catch (RuntimeException ignored) {
            // A model that can't be read: that block stays without a textured ghost.
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void addAll(List<?> to, List<?> from) { ((List<Object>) to).addAll(from); }

    private static void put(VertexConsumer vc, PoseStack.Pose pose, Object o, BlockState state, float alpha) {
        int light = 0xF000F0, overlay = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        //#if MC26
        //$$ var quad = (net.minecraft.client.resources.model.geometry.BakedQuad) o;
        //$$ int rgb = 0xFFFFFF;
        //$$ if (quad.materialInfo().isTinted()) {
        //$$     try {
        //$$         var src = Minecraft.getInstance().getBlockColors().getTintSource(state, quad.materialInfo().tintIndex());
        //$$         if (src != null) rgb = src.color(state) & 0xFFFFFF;
        //$$     } catch (RuntimeException ignored) {}
        //$$ }
        //$$ com.mojang.blaze3d.vertex.QuadInstance qi = new com.mojang.blaze3d.vertex.QuadInstance();
        //$$ qi.setColor(((int) (alpha * 255) << 24) | rgb);
        //$$ qi.setLightCoords(light);
        //$$ qi.setOverlayCoords(overlay);
        //$$ vc.putBakedQuad(pose, quad, qi);
        //#else
        var quad = (net.minecraft.client.renderer.block.model.BakedQuad) o;
        float r = 1, g = 1, b = 1;
        if (quad.isTinted()) {
            int c = Minecraft.getInstance().getBlockColors().getColor(state, Minecraft.getInstance().level, BlockPos.ZERO, quad.tintIndex());
            if (c != -1) { r = ((c >> 16) & 0xFF) / 255f; g = ((c >> 8) & 0xFF) / 255f; b = (c & 0xFF) / 255f; }
        }
        vc.putBulkData(pose, quad, r, g, b, alpha, light, overlay);
        //#endif
    }
}
