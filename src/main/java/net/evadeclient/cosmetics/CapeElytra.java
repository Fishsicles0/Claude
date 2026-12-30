package net.evadeclient.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * An elytra that carries the art of the cape you wear: each wing is cut to Minecraft's own elytra outline and shows the
 * whole picture, the right way round, on the cape's own (animated, glowing) texture. The wings stand exactly where the
 * game's would and move with them; the game's plain elytra is left out while these are drawn.
 */
final class CapeElytra {
    /** Minecraft's left wing seen from behind, ten pixels wide: the first and the last-but-one column filled, per row. */
    private static final int[][] OUTLINE = {{0, 6}, {0, 7}, {0, 8}, {0, 8}, {0, 8}, {0, 9}, {0, 9}, {0, 9}, {0, 9}, {0, 10},
            {0, 10}, {0, 10}, {0, 10}, {0, 10}, {1, 10}, {1, 10}, {1, 10}, {2, 10}, {2, 10}, {3, 10}};
    /** The art's size in cape pixels, and the wing's: the game's 10 x 20 box, one pixel bigger on every side. */
    private static final int COLS = 10, ROWS = 16;
    private static final float WING_W = 12, WING_H = 22, TOP = -1, THICK = 1.5f;
    /** The wings cross behind your back at rest: one sits a hair further out, so their pictures never flicker. */
    private static final float APART = 0.35f;
    private static final Quaternionf Q = new Quaternionf();

    private CapeElytra() {}

    /** Whether {@code s} wears the game's elytra (one with a look of its own, from a pack or server, keeps it). */
    static boolean worn(AvatarRenderState s) {
        if (!s.chestEquipment.has(DataComponents.GLIDER)) return false;
        Equippable e = s.chestEquipment.get(DataComponents.EQUIPPABLE);
        return e != null && e.assetId().isPresent() && e.assetId().get().equals(EquipmentAssets.ELYTRA);
    }

    /** The left and right wing for this cape (built once), or null when it isn't loaded or isn't laid out like a cape. */
    static ModelPart[] wings(CosmeticItem cape) { return cape == null ? null : wings(CosmeticAssets.model(cape)); }

    private static ModelPart[] wings(CosmeticModel cm) {
        if (cm == null || cm.tex == null) return null;
        if (cm.elytra == null) cm.elytra = build(cm);
        return cm.elytra.length == 0 ? null : cm.elytra;
    }

    private static ModelPart[] build(CosmeticModel cm) {
        // the cape's panels from the shoulders down: which part of the texture each art row is on
        float[][][] row = new float[ROWS][][];   // per art row: {outer face u1 v1 u2 v2, lining u1 v1 u2 v2, {turns, turns, first row, rows}}
        for (CosmeticModel.Bone b : cm.bones) {
            if (b.anim == null || !b.anim.type().startsWith("cape")) continue;
            for (int i = 0; i < b.cubes.size(); i++) {
                float[] c = b.cubes.get(i);
                CosmeticModel.Faces f = b.faces.get(i);
                if (f == null || c[0] != -5 || c[3] != COLS || c[1] < 0 || c[1] + c[4] > ROWS || f.uv()[NORTH] == null || f.uv()[SOUTH] == null) continue;
                for (int r = Math.round(c[1]); r < Math.round(c[1] + c[4]); r++)
                    row[r] = new float[][]{f.uv()[NORTH], f.uv()[SOUTH], {f.rotation()[NORTH], f.rotation()[SOUTH], c[1], c[4]}};
            }
        }
        for (float[][] r : row) if (r == null) return new ModelPart[0];
        return new ModelPart[]{wing(cm, row, false), wing(cm, row, true)};
    }

    private static ModelPart wing(CosmeticModel cm, float[][][] row, boolean right) {
        List<ModelPart.Cube> cubes = new ArrayList<>();
        float px = WING_W / COLS, py = WING_H / ROWS, xMax = right ? 11 : 1;
        for (int r = 0; r < ROWS; ) {
            int[] cut = OUTLINE[(int) ((r + 0.5f) * OUTLINE.length / ROWS)];
            int end = r + 1;   // rows with the same outline on the same panel are one box
            while (end < ROWS && row[end][2][2] == row[r][2][2] && same(cut, OUTLINE[(int) ((end + 0.5f) * OUTLINE.length / ROWS)])) end++;
            int a = right ? COLS - cut[1] : cut[0], b = right ? COLS - cut[0] : cut[1];
            float first = (r - row[r][2][2]) / row[r][2][3], last = (end - row[r][2][2]) / row[r][2][3];
            float pixel = 1f / row[r][2][3];
            float[][] uv = new float[6][];
            int[] turns = new int[6];
            int t = (int) row[r][2][0];
            // from behind, a wing's outer face reads left to right from +x to -x
            put(uv, turns, SOUTH, row[r][0], t, a / 10f, b / 10f, first, last);
            put(uv, turns, NORTH, row[r][1], (int) row[r][2][1], 1 - b / 10f, 1 - a / 10f, first, last);
            // the edges take the art's nearest pixels
            put(uv, turns, WEST, row[r][0], t, (b - 1) / 10f, b / 10f, first, last);
            put(uv, turns, EAST, row[r][0], t, a / 10f, (a + 1) / 10f, first, last);
            put(uv, turns, DOWN, row[r][0], t, a / 10f, b / 10f, first, first + pixel);
            put(uv, turns, UP, row[r][0], t, a / 10f, b / 10f, last - pixel, last);
            float z = right ? APART : 0;
            cubes.add(cm.faceCuboid(new float[]{xMax - b * px, TOP + r * py, z, (b - a) * px, (end - r) * py, THICK, 0, 0, 0, 0},
                    new CosmeticModel.Faces(uv, turns)));
            r = end;
        }
        return new ModelPart(cubes, Map.of());
    }

    private static final int DOWN = 0, UP = 1, WEST = 2, NORTH = 3, EAST = 4, SOUTH = 5;

    private static boolean same(int[] a, int[] b) { return a[0] == b[0] && a[1] == b[1]; }

    /** The part of a face's picture from {@code x0..x1} and {@code y0..y1} (0..1, as it is seen), with the face's quarter turns. */
    private static void put(float[][] uv, int[] turns, int side, float[] f, int turn, float x0, float x1, float y0, float y1) {
        float u0, u1, v0, v1;
        switch (turn) {
            case 1 -> { u0 = y0; u1 = y1; v0 = 1 - x1; v1 = 1 - x0; }
            case 2 -> { u0 = 1 - x1; u1 = 1 - x0; v0 = 1 - y1; v1 = 1 - y0; }
            case 3 -> { u0 = 1 - y1; u1 = 1 - y0; v0 = x0; v1 = x1; }
            default -> { u0 = x0; u1 = x1; v0 = y0; v1 = y1; }
        }
        float w = f[2] - f[0], h = f[3] - f[1];
        uv[side] = new float[]{f[0] + w * u0, f[1] + h * v0, f[0] + w * u1, f[1] + h * v1};
        turns[side] = turn;
    }

    /** Both wings, posed like the game's own (WingsLayer and ElytraModel). */
    static void draw(RenderData d, AvatarRenderState s, PoseStack m, CosmeticDraw.Sink sink, int light) {
        Loadout.Worn worn = d.loadout.get(Slot.CAPE);
        CosmeticItem item = worn == null ? null : CosmeticsCatalog.get(worn.id());
        CosmeticModel cm = item == null ? null : CosmeticAssets.model(item);
        ModelPart[] wings = wings(cm);
        if (wings == null) return;
        boolean moving = d.lod != CosmeticLod.FROZEN;
        if (moving) cm.updateTextures(d.lod.textureRest(d.self));
        int a = Math.round(255 * Math.max(0, Math.min(1, d.alpha))), rgb = item.colorFor(worn);
        if (a <= 3) return;
        boolean tint = cm.bones.get(0).tint && rgb >= 0, clear = a < 255 || cm.tex.partialAlpha;
        int color = a << 24 | (tint ? rgb & 0xFFFFFF : 0xFFFFFF);
        if (d.light != 0xFFFFFF) color = CosmeticDraw.shade(color, d.light);
        RenderType made = clear ? null : CosmeticLayers.of(worn.finish(), cm.texture);
        boolean glint = s.chestEquipment.hasFoil();
        for (int i = 0; i < 2; i++) {
            float side = i == 0 ? 1 : -1;
            m.pushPose();
            m.translate(side * 5f / 16f, (s.isCrouching ? 3f : 0f) / 16f, 0.125f);
            m.mulPose(Q.rotationZYX(side * s.elytraRotZ, side * s.elytraRotY, s.elytraRotX));
            sink.part(wings[i], m, made != null ? made : clear ? cm.blendedLayer() : cm.solidLayer(), light, color, glint);
            if (cm.glow != null && moving) sink.part(wings[i], m, cm.glowLayer(), LightTexture.FULL_BRIGHT, 0xFF << 24 | a << 16 | a << 8 | a, false);
            m.popPose();
        }
    }
}
