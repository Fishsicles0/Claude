package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.module.visuals.DynamicLights;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Dynamic Lights: entities, and your own hand and what it holds, are drawn with the moving lights around them. */
@Mixin(EntityRenderer.class)
public abstract class EntityLightMixin {
    @ModifyReturnValue(method = "getPackedLightCoords", at = @At("RETURN"))
    private int evade$dynamicLight(int light, Entity entity, float partialTick) {
        return DynamicLights.brighten(light, BlockPos.containing(entity.getLightProbePosition(partialTick)));
    }
}
