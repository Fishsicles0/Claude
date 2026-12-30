package net.evadeclient.gametest.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;

/** Test harness fix: frees each screenshot's picture once it is written (this Fabric API version saves it elsewhere). */
@Mixin(targets = "net.fabricmc.fabric.impl.client.gametest.context.ClientGameTestContextImpl", remap = false)
public abstract class TestScreenshotCloseMixin {
    @Inject(method = "saveScreenshot", at = @At("RETURN"), require = 0, remap = false)
    private static void evade$closeImage(NativeImage image, String name, @Coerce Object options, CallbackInfoReturnable<Path> cir) {
        image.close();
    }
}
