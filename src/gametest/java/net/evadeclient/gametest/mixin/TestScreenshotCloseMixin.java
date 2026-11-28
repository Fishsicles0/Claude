package net.evadeclient.gametest.mixin;

import net.fabricmc.fabric.impl.client.gametest.screenshot.TestScreenshotOptionsImpl;
import net.minecraft.client.texture.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;

/**
 * Test harness fix: Fabric API's client gametest {@code takeScreenshot} (fabric-client-gametest-api-v1 4.3.5) saves
 * the captured {@link NativeImage} and never closes it, so every screenshot leaks one frame of native memory
 * (8.3 MB at 1920 x 1080, 33 MB at 3840 x 2160). A full run takes over a thousand screenshots, which the container's
 * OOM killer ended at 13 GB RSS. The image is closed here once it has been written (closing is idempotent, so a
 * future Fabric version that closes it too is harmless). Test-only: the game's own screenshot path closes its image.
 */
@Mixin(targets = "net.fabricmc.fabric.impl.client.gametest.context.ClientGameTestContextImpl", remap = false)
public abstract class TestScreenshotCloseMixin {
    @Inject(method = "lambda$takeScreenshot$7", at = @At("RETURN"), require = 0, remap = false)
    private static void evade$closeImage(TestScreenshotOptionsImpl options, NativeImage image, CallbackInfoReturnable<Path> cir) {
        image.close();
    }
}
