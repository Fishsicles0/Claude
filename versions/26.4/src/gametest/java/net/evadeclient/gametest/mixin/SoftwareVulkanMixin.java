package net.evadeclient.gametest.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tests only: 26.4 skips graphics cards made of software, which is all a test computer has, and then can't start. */
@Mixin(VulkanBackend.class)
public class SoftwareVulkanMixin {
    @Inject(method = "isDeviceCpu", at = @At("HEAD"), cancellable = true)
    private static void evade$allow(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
