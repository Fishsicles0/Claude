package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.FirstPersonBody;
import net.evadeclient.util.Guard;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** First-Person Body: the world draws you too while you look through your own eyes, without what would cover the view. */
@Mixin(LevelRenderer.class)
public abstract class FirstPersonBodyMixin {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean evade$drawSelf(Camera camera, Operation<Boolean> original) {
        return original.call(camera) || Guard.test(FirstPersonBody.class, "own body", () -> FirstPersonBody.shows(camera), false);
    }

    /** CosmeticsPlayerRendererMixin leaves things out while this is set: only for you, only in the world. */
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"))
    private void evade$bodyOnly(LevelRenderer self, Entity entity, double x, double y, double z, float tick, PoseStack pose, MultiBufferSource buffers,
                                Operation<Void> original, @Local(argsOnly = true) Camera camera) {
        if (camera.isDetached() || entity != camera.getEntity()) {
            original.call(self, entity, x, y, z, tick, pose, buffers);
            return;
        }
        FirstPersonBody.world = camera;
        try {
            original.call(self, entity, x, y, z, tick, pose, buffers);
        } finally {
            FirstPersonBody.world = null;
        }
    }
}
