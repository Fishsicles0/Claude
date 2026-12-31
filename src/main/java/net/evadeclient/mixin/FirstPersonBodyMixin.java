package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.evadeclient.module.visuals.FirstPersonBody;
import net.evadeclient.util.Guard;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** First-Person Body: the world draws you too while you look through your own eyes, without what would cover the view. */
@Mixin(LevelRenderer.class)
public abstract class FirstPersonBodyMixin {
    //#if MC1218
    //$$ @WrapOperation(method = "collectVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    //$$ private boolean evade$drawSelf(Camera camera, Operation<Boolean> original) {
    //$$     return original.call(camera) || Guard.test(FirstPersonBody.class, "own body", () -> FirstPersonBody.shows(camera), false);
    //$$ }
    //$$
    //$$ /** Players' states are made while they're drawn here; CosmeticsPlayerRendererMixin leaves things out while this is set. */
    //$$ @org.spongepowered.asm.mixin.injection.Inject(method = "renderEntities", at = @At("HEAD"))
    //$$ private void evade$worldStarts(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci, @Local(argsOnly = true) Camera camera) { FirstPersonBody.world = camera; }
    //$$
    //$$ @org.spongepowered.asm.mixin.injection.Inject(method = "renderEntities", at = @At("RETURN"))
    //$$ private void evade$worldEnds(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) { FirstPersonBody.world = null; }
    //#else
    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean evade$drawSelf(Camera camera, Operation<Boolean> original) {
        return original.call(camera) || Guard.test(FirstPersonBody.class, "own body", () -> FirstPersonBody.shows(camera), false);
    }

    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private EntityRenderState evade$bodyOnly(LevelRenderer self, Entity entity, float partial, Operation<EntityRenderState> original, @Local(argsOnly = true) Camera camera) {
        EntityRenderState state = original.call(self, entity, partial);
        Guard.run(FirstPersonBody.class, "own body", () -> FirstPersonBody.prepare(entity, state, camera));
        return state;
    }
    //#endif
}
