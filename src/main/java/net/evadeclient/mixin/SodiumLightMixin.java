package net.evadeclient.mixin;

import net.evadeclient.module.visuals.DynamicLights;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dynamic Lights with Sodium, whose chunk builder reads light from its own copy of the world. Optional: without
 * Sodium, or if a future Sodium moves this, nothing is hooked. Both names of the method are listed because Sodium
 * itself isn't remapped with Evade (the first is a finished game's, the second a development or newer game's).
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
public abstract class SodiumLightMixin {
    @Inject(method = {"method_8314", "getBrightness"}, at = @At("RETURN"), cancellable = true, require = 0, expect = 0, remap = false)
    private void evade$dynamicLight(LightLayer layer, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (layer != LightLayer.BLOCK) return;
        int extra = DynamicLights.at(pos);
        if (extra > cir.getReturnValueI()) cir.setReturnValue(extra);
    }
}
