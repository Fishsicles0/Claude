package net.evadeclient.mixin;

import net.evadeclient.module.visuals.DynamicLights;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dynamic Lights without Sodium: up to 1.21.4 Fabric's own chunk renderer reads smooth light by itself, past
 * LevelLightColorMixin. Optional, like SodiumLightMixin.
 */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.indigo.renderer.aocalc.AoCalculator", remap = false)
public abstract class IndigoLightMixin {
    @Inject(method = "getLightmapCoordinates", at = @At("RETURN"), cancellable = true, require = 0, expect = 0, remap = false)
    private static void evade$dynamicLight(BlockAndTintGetter level, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int light = cir.getReturnValueI(), lit = DynamicLights.brighten(light, pos);
        if (lit != light && !state.isSolidRender()) cir.setReturnValue(lit);
    }
}
