package net.evadeclient.mixin;

import net.evadeclient.module.visuals.DynamicLights;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dynamic Lights: blocks, block entities and particles are drawn with the moving lights around them. Solid blocks keep
 * their own value (always 0), which smooth lighting relies on. Runs on chunk builder threads.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelLightColorMixin {
    @Inject(method = "getLightColor(Lnet/minecraft/client/renderer/LevelRenderer$BrightnessGetter;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"), cancellable = true)
    private static void evade$dynamicLight(LevelRenderer.BrightnessGetter getter, BlockAndTintGetter level, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int light = cir.getReturnValueI(), lit = DynamicLights.brighten(light, pos);
        // Asked of the place, not of the state: without smooth lighting a floor asks with its own state for the air above it.
        if (lit != light && !level.getBlockState(pos).isSolidRender()) cir.setReturnValue(lit);
    }
}
