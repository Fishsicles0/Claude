package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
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
    @ModifyExpressionValue(method = "render(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/EntityRenderer;)V",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/state/EntityRenderState;displayFireAnimation:Z"))
    private boolean evade$mobFire(boolean fire, @Local(argsOnly = true) Entity entity) {
        if (!fire || entity instanceof Player) return fire;
        return Guard.get(Performance.class, "mob fire", () -> {
            Performance p = Performance.active();
            return p == null || !p.hideMobFire();
        }, true);
    }
}
