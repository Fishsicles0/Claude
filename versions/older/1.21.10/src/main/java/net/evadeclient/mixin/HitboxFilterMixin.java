package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Hitboxes;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes module, the type filters: Players, Items, Projectiles, Other Entities. */
@Mixin(EntityRenderer.class)
public abstract class HitboxFilterMixin {
    @Inject(method = "extractHitboxes(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
            at = @At("HEAD"), cancellable = true)
    private void evade$filter(Entity entity, EntityRenderState state, float tickProgress, CallbackInfo ci) {
        Guard.run(Hitboxes.class, "type filter", () -> {
            Hitboxes h = Hitboxes.active();
            if (h == null || h.shows(entity)) return;
            state.hitboxesRenderState = null;
            state.serverHitboxesRenderState = null;
            ci.cancel();
        });
    }
}
