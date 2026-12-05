package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.module.visuals.HitColor;
import net.evadeclient.util.EntityVisualsDuck;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hit Color's choice of overlay texel for hurt and dying entities: which row (mob or player colour) and which fade
 * step. Every living entity's body and feature layers ask {@link LivingEntityRenderer#getOverlayCoords}, so one hook covers
 * them all. Not hurt, or the module off: vanilla's value, untouched.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    /** The render state can't see the entity's hurt timer, so the fade is worked out here and carried on the state. */
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("RETURN"))
    private void evade$hurtFade(LivingEntity entity, LivingEntityRenderState state, float tickDelta, CallbackInfo ci) {
        Guard.run(HitColor.class, "hurt fade", () -> {
            if (entity.hurtTime > 0 && HitColor.active() && state instanceof EntityVisualsDuck duck) {
                duck.evade$setHurtFade(HitColor.hurtFade(entity.hurtTime, entity.hurtDuration, tickDelta));
            }
        });
    }

    /** Runs for every living entity and feature layer each frame: a return-value hook, so nothing is allocated. */
    @ModifyReturnValue(method = "getOverlayCoords(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)I",
            at = @At("RETURN"))
    private static int evade$hitColorOverlay(int original, LivingEntityRenderState state, float whiteOverlayProgress) {
        try {
            int uv = HitColor.overlay(state, whiteOverlayProgress);
            return uv == -1 ? original : uv;
        } catch (Exception e) {
            Guard.failed(HitColor.class, "overlay", e);
            return original;
        }
    }
}
