package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderManagerMixin {
    /**
     * Performance: skip entities beyond the culling distance. Asked only about entities the game was about to draw
     * (in range and on screen), so it can only ever shorten vanilla's own limit, and its counter only counts real
     * savings.
     */
    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private <E extends Entity> void evade$cull(E entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        Guard.run(Performance.class, "entity culling", () -> {
            if (!cir.getReturnValueZ()) return;
            Performance p = Performance.active();
            if (p != null && p.cullEntity(entity, x, y, z)) cir.setReturnValue(false);
        });
    }

    /** Performance "Hide Fire On Mobs": burning mobs skip their fire layer (players still show theirs). */
    @Inject(method = "submit", at = @At("HEAD"))
    private void evade$mobFire(net.minecraft.client.renderer.entity.state.EntityRenderState state,
                               net.minecraft.client.renderer.state.CameraRenderState camera, double x, double y, double z,
                               com.mojang.blaze3d.vertex.PoseStack matrices,
                               net.minecraft.client.renderer.SubmitNodeCollector queue,
                               org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        Guard.run(Performance.class, "mob fire", () -> {
            if (!state.displayFireAnimation || state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState) return;
            Performance p = Performance.active();
            if (p != null && p.hideMobFire()) state.displayFireAnimation = false;
        });
    }
}
