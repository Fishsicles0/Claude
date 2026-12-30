package net.evadeclient.cosmetics;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** The material finishes are drawn on 1.21.11 only (its render types are built differently): items keep their standard one. */
final class CosmeticLayers {
    private CosmeticLayers() {}

    static RenderType of(CosmeticFinish finish, ResourceLocation texture) { return null; }
}
