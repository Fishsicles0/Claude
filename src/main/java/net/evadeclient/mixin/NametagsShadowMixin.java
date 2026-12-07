package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Nametags;
//#if MC26
//$$ import net.minecraft.client.renderer.SubmitNodeCollection;
//#else
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Nametags: a drop shadow on the name (on 1.21.11 the solid pass only; the see-through pass behind walls stays flat). */
//#if MC26
//$$ @Mixin(SubmitNodeCollection.class)
//#else
@Mixin(NameTagFeatureRenderer.class)
//#endif
public abstract class NametagsShadowMixin {
    //#if MC26
    //$$ /** 26.x: the static nameTag helper makes each part's text with shadow = false (4th argument). */
    //$$ @ModifyArg(method = "nameTag", at = @At(value = "INVOKE",
    //$$         target = "Lnet/minecraft/client/renderer/feature/TextFeatureRenderer$Content$Text;<init>"), index = 3, require = 0)
    //$$ private static boolean evade$shadow(boolean vanilla) { return vanilla || Nametags.textShadow(); }
    //#else
    @ModifyArg(method = "render", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/gui/Font;drawInBatch(Lnet/minecraft/network/chat/Component;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)V"),
            index = 4, require = 0)
    private boolean evade$shadow(boolean vanilla) { return vanilla || Nametags.textShadow(); }
    //#endif
}
