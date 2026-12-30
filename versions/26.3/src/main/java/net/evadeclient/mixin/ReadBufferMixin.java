package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Minecraft 26.3 only (fixed in 26.4): copying a depth picture tells its shared read framebuffer to read no colour, and
 * never takes that back. After one replay render with a depth map every later video was black. The framebuffer is still
 * bound right after the read, so that is where it goes back to reading colour.
 */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
public class ReadBufferMixin {
    @WrapOperation(method = "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;_readPixels(IIIIIIJ)V"))
    private void evade$readColourAgain(int x, int y, int width, int height, int format, int type, long offset, Operation<Void> original) {
        original.call(x, y, width, height, format, type, offset);
        GL30.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
    }
}
