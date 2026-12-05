package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.evadeclient.util.RenderScale;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Render Scale: while the world pass runs, the game's main framebuffer is the smaller scaled one. Outside it (and
 * always at 100%) this is one static boolean read and the real framebuffer is returned.
 */
//#if MC26
//$$ @Mixin(net.minecraft.client.renderer.GameRenderer.class)
//#else
@Mixin(Minecraft.class)
//#endif
public abstract class RenderScaleClientMixin {
    //#if MC26
    //$$ @ModifyReturnValue(method = "mainRenderTarget", at = @At("RETURN"))
    //#else
    @ModifyReturnValue(method = "getMainRenderTarget", at = @At("RETURN"))
    //#endif
    private RenderTarget evade$renderScale(RenderTarget main) {
        return RenderScale.redirect(main);
    }
}
