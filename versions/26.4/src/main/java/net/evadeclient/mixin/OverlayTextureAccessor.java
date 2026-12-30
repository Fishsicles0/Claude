package net.evadeclient.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** See {@link net.evadeclient.util.OverlayPixels}. */
@Mixin(OverlayTexture.class)
public interface OverlayTextureAccessor {
    @Accessor("textureView") GpuTextureView evade$view();
    @Mutable @Accessor("textureView") void evade$setView(GpuTextureView view);
}
