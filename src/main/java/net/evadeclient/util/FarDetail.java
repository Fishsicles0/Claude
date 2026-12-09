package net.evadeclient.util;

import net.evadeclient.module.mods.Performance;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.StuckInBodyLayer;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * Performance "Far Mob Details": which entity layers are small extras that can be left off far away. Only equipment
 * and stuck-in details: never a layer that changes a mob's colour or shape (wool, clothing, eyes, markings, saddles).
 * Render thread, once per layer per drawn mob, so no allocation and the cheap checks first.
 */
public final class FarDetail {
    private FarDetail() {}

    /** Extras dropped this frame (for the test and "Culled Right Now"). */
    public static int dropped;

    public static boolean skip(RenderLayer<?, ?> layer, EntityRenderState state) {
        if (!(state instanceof LivingEntityRenderState living) || !extra(layer)) return false;
        try {
            Performance p = Performance.active();
            if (p == null || !p.dropFarDetail(living)) return false;
        } catch (RuntimeException e) {
            Guard.failed(Performance.class, "far mob details", e);
            return false;
        }
        dropped++;
        return true;
    }

    static boolean extra(RenderLayer<?, ?> layer) {
        return layer instanceof HumanoidArmorLayer || layer instanceof ItemInHandLayer || layer instanceof CustomHeadLayer
                || layer instanceof WingsLayer || layer instanceof StuckInBodyLayer || layer instanceof CrossedArmsItemLayer;
    }
}
