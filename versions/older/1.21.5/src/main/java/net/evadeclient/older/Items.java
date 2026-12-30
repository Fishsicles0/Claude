package net.evadeclient.older;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.phys.AABB;

public final class Items {
    private Items() {}

    /** The box around an item's model. */
    public static AABB box(ItemStackRenderState item) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        item.visitExtents(v -> {
            for (int i = 0; i < 3; i++) {
                b[i] = Math.min(b[i], v.get(i));
                b[i + 3] = Math.max(b[i + 3], v.get(i));
            }
        });
        return b[0] > b[3] ? new AABB(0, 0, 0, 0, 0, 0) : new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
    }
}
