package net.evadeclient.mixin;

import com.mojang.blaze3d.opengl.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game remembers which framebuffer is bound to skip binding it again, but not that deleting one unbinds it. OpenGL
 * hands the freed number out again, so the next picture could be skipped and drawn into the window instead.
 */
@Mixin(GlStateManager.class)
public abstract class FramebufferCacheMixin {
    @Shadow private static int readFbo;
    @Shadow private static int writeFbo;

    @Inject(method = "_glDeleteFramebuffers", at = @At("RETURN"))
    private static void evade$unbound(int id, CallbackInfo ci) {
        if (readFbo == id) readFbo = 0;
        if (writeFbo == id) writeFbo = 0;
    }
}
