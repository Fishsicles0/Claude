package net.evadeclient.older;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects a cosmetic's parts and draws them one texture at a time, the way 1.21.9 and up do it by themselves. Before
 * that, every change of texture is a draw call: a glowing model that takes turns between its picture and its glow would
 * cost two for every bone. Render thread only.
 */
public final class PartQueue {
    private record Kind(RenderType layer, boolean glint) {}

    private static final class Entry {
        final PoseStack pose = new PoseStack();
        ModelPart part;
        int light, color;
    }

    private static final Map<Kind, List<Entry>> QUEUE = new LinkedHashMap<>();
    /** Used entries, to be filled again: a frame makes no garbage once this has grown. */
    private static final List<Entry> SPARE = new ArrayList<>();

    private PartQueue() {}

    public static void add(ModelPart part, PoseStack m, RenderType layer, int light, int color, boolean glint) {
        Entry e = SPARE.isEmpty() ? new Entry() : SPARE.remove(SPARE.size() - 1);
        e.pose.setIdentity();
        e.pose.mulPose(m.last().pose());
        e.part = part;
        e.light = light;
        e.color = color;
        QUEUE.computeIfAbsent(new Kind(layer, glint), k -> new ArrayList<>()).add(e);
    }

    /** Draws everything collected since the last call. */
    public static void flush(MultiBufferSource queue) {
        if (QUEUE.isEmpty()) return;
        try {
            for (var k : QUEUE.entrySet()) for (Entry e : k.getValue()) {
                e.part.render(e.pose, ItemRenderer.getFoilBuffer(queue, k.getKey().layer, true, k.getKey().glint), e.light, OverlayTexture.NO_OVERLAY, e.color);
            }
        } finally {
            for (List<Entry> l : QUEUE.values()) SPARE.addAll(l);
            QUEUE.clear();
        }
    }
}
