package net.evadeclient.mixin;

import net.evadeclient.older.gpu.GpuDevice;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Evade's own shaders are compiled again after a resource reload, like the game's. */
@Mixin(ShaderManager.class)
public abstract class ShaderReloadMixin {
    @Inject(method = "apply(Lnet/minecraft/client/renderer/ShaderManager$Configs;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("TAIL"))
    private void evade$reload(ShaderManager.Configs configs, ResourceManager resources, ProfilerFiller profiler, CallbackInfo ci) { GpuDevice.reload(); }
}
