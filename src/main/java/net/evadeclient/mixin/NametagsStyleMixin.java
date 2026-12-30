package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.visuals.Nametags;
//#if MC26
//$$ import net.minecraft.client.renderer.SubmitNodeCollection;
//$$ import org.spongepowered.asm.mixin.injection.ModifyArg;
//#else
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Nametags: size and background box of every name tag, set where the tag is queued. */
//#if MC26
//$$ @Mixin(SubmitNodeCollection.class)
//#else
@Mixin(NameTagFeatureRenderer.Storage.class)
//#endif
public abstract class NametagsStyleMixin {
    //#if MC26
    //$$ @ModifyExpressionValue(method = "submitNameTag", at = @At(value = "CONSTANT", args = "floatValue=0.025"), require = 0)
    //$$ private float evade$scale(float vanilla) { return vanilla * Nametags.scale(); }
    //$$
    //$$ @ModifyExpressionValue(method = "submitNameTag", at = @At(value = "CONSTANT", args = "floatValue=-0.025"), require = 0)
    //$$ private float evade$scaleY(float vanilla) { return vanilla * Nametags.scale(); }
    //$$
    //$$ /** 26.x builds the tag's parts in a static helper; its 7th argument is the packed background colour. */
    //$$ @ModifyArg(method = "submitNameTag", at = @At(value = "INVOKE",
    //$$         target = "Lnet/minecraft/client/renderer/SubmitNodeCollection;nameTag"), index = 6, require = 0)
    //$$ private int evade$background(int vanilla) { return Nametags.backgroundColor(vanilla); }
    //#else
    @ModifyExpressionValue(method = "add", at = @At(value = "CONSTANT", args = "floatValue=0.025"), require = 0)
    private float evade$scale(float vanilla) { return vanilla * Nametags.scale(); }

    @ModifyExpressionValue(method = "add", at = @At(value = "CONSTANT", args = "floatValue=-0.025"), require = 0)
    private float evade$scaleY(float vanilla) { return vanilla * Nametags.scale(); }

    @ModifyExpressionValue(method = "add", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getBackgroundOpacity(F)F"), require = 0)
    private float evade$background(float vanilla) {
        return Nametags.backgroundOpacity(vanilla);
    }
    //#endif
}
