package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.evadeclient.module.visuals.Hitboxes;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes module, the type filters: Players, Items, Projectiles, Other Entities. */
@Mixin(EntityRenderDispatcher.class)
public abstract class HitboxFilterMixin {
    @Inject(method = "renderHitbox", at = @At("HEAD"), cancellable = true)
    private static void evade$filter(PoseStack matrices, VertexConsumer lines, Entity entity, float tickProgress, float r, float g, float b, CallbackInfo ci) {
        Guard.run(Hitboxes.class, "type filter", () -> {
            Hitboxes h = Hitboxes.active();
            if (h != null && !h.shows(entity)) ci.cancel();
        });
    }
}
