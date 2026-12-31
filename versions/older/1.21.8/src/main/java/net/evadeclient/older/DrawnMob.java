package net.evadeclient.older;

import net.minecraft.client.renderer.entity.state.EntityRenderState;

/** The mob or player whose armour, held items and other layers are being drawn right now. Render thread only. */
public final class DrawnMob {
    private DrawnMob() {}

    public static EntityRenderState now;
}
