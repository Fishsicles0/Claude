package net.evadeclient.cosmetics;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** The material finishes are drawn from 1.21.11 on (render types are built differently here): items keep their standard one. */
final class CosmeticLayers {
    private CosmeticLayers() {}

    static RenderType of(CosmeticFinish finish, ResourceLocation texture) { return null; }

    static boolean plainGlass(CosmeticFinish finish) { return false; }
}
