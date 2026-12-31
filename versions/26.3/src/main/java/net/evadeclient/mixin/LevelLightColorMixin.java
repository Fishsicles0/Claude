package net.evadeclient.mixin;

import net.evadeclient.module.visuals.DynamicLights;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dynamic Lights: blocks, block entities and particles are drawn with the moving lights around them. Solid blocks keep
 * their own value (always 0), which smooth lighting relies on. Runs on chunk builder threads.
 */
@Mixin(LightCoordsUtil.class)
public abstract class LevelLightColorMixin {
    @Inject(method = "getLightCoords(Lnet/minecraft/util/LightCoordsUtil$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"), cancellable = true)
    private static void evade$dynamicLight(LightCoordsUtil.BrightnessGetter getter, BlockAndLightGetter level, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int light = cir.getReturnValueI(), lit = DynamicLights.brighten(light, pos);
        if (lit != light && !state.isSolidRender()) cir.setReturnValue(lit);
    }
}
