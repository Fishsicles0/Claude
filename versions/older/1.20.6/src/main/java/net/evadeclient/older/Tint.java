package net.evadeclient.older;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;

/** Colours as one ARGB number, where this version still wants four floats. */
public final class Tint {
    private Tint() {}

    public static void part(ModelPart part, PoseStack m, VertexConsumer v, int light, int overlay, int argb) {
        part.render(m, v, light, overlay, (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
    }

    public static int of(float[] rgb) {
        return 0xFF000000 | Math.round(rgb[0] * 255f) << 16 | Math.round(rgb[1] * 255f) << 8 | Math.round(rgb[2] * 255f);
    }
}
