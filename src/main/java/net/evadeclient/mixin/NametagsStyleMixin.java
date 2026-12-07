package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Nametags;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Nametags: size and background box of every name tag, set where the tag is queued. */
@Mixin(NameTagFeatureRenderer.Storage.class)
public abstract class NametagsStyleMixin {
    @ModifyConstant(method = "add", constant = @Constant(floatValue = 0.025f), require = 0)
    private float evade$scale(float vanilla) { return vanilla * Nametags.scale(); }

    @ModifyConstant(method = "add", constant = @Constant(floatValue = -0.025f), require = 0)
    private float evade$scaleY(float vanilla) { return vanilla * Nametags.scale(); }

    @Redirect(method = "add", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getBackgroundOpacity(F)F"), require = 0)
    private float evade$background(Options options, float fallback) {
        return Nametags.backgroundOpacity(options.getBackgroundOpacity(fallback));
    }
}
