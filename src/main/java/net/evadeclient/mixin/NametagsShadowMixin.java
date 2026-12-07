package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Nametags;
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Nametags: a drop shadow on the name (the solid pass only; the see-through pass behind walls stays flat). */
@Mixin(NameTagFeatureRenderer.class)
public abstract class NametagsShadowMixin {
    @ModifyArg(method = "render", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/gui/Font;drawInBatch(Lnet/minecraft/network/chat/Component;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)V"),
            index = 4, require = 0)
    private boolean evade$shadow(boolean vanilla) { return vanilla || Nametags.textShadow(); }
}
