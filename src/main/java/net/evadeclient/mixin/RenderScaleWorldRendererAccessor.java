package net.evadeclient.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Render Scale: the entity-outline framebuffer follows the scaled world pass's size. */
@Mixin(LevelRenderer.class)
public interface RenderScaleWorldRendererAccessor {
    @Accessor("entityOutlineTarget") RenderTarget evade$entityOutlineFramebuffer();
}
