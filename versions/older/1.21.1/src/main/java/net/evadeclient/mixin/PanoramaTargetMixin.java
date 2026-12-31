package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.evadeclient.older.PanoramaTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** See {@link PanoramaTarget}: without this the six pictures come out empty with Iris installed. */
@Mixin(Minecraft.class)
public abstract class PanoramaTargetMixin {
    private static final String WORLD = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V";

    @Inject(method = "grabPanoramixScreenshot", at = @At(value = "INVOKE", target = WORLD))
    private void evade$picture(CallbackInfoReturnable<Component> ci, @Local RenderTarget picture) { PanoramaTarget.now = picture; }

    @Inject(method = "grabPanoramixScreenshot", at = @At(value = "INVOKE", target = WORLD, shift = At.Shift.AFTER))
    private void evade$pictureTaken(CallbackInfoReturnable<Component> ci) { PanoramaTarget.now = null; }

    @ModifyReturnValue(method = "getMainRenderTarget", at = @At("RETURN"))
    private RenderTarget evade$panorama(RenderTarget main) { return PanoramaTarget.instead(main); }
}
