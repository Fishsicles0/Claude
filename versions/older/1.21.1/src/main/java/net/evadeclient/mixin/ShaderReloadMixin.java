package net.evadeclient.mixin;

import net.evadeclient.older.gpu.GpuDevice;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Evade's own shaders are compiled again after a resource reload, like the game's. */
@Mixin(GameRenderer.class)
public abstract class ShaderReloadMixin {
    @Inject(method = "reloadShaders", at = @At("TAIL"))
    private void evade$reload(CallbackInfo ci) { GpuDevice.reload(); }
}
