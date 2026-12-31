package net.evadeclient.mixin;

import net.evadeclient.cosmetics.CosmeticsEngine;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmetics and 3D Skin Layers: work out what each player shows this frame and carry it on their render state. */
@Mixin(AvatarRenderer.class)
public abstract class CosmeticsPlayerRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void evade$cosmetics(Avatar entity, AvatarRenderState state, float tickDelta, CallbackInfo ci) {
        ((net.evadeclient.util.EntityVisualsDuck) state).evade$setBodyOnly(false);
        net.evadeclient.module.visuals.PlayerAnimations.extract(entity, state, tickDelta);
        CosmeticsEngine.extract(entity, state);
        // after Cosmetics: layers a worn outfit turned off stay off
        net.evadeclient.module.visuals.SkinLayers3D.extract(entity, state);
        //#if MC1218
        //$$ var world = net.evadeclient.module.visuals.FirstPersonBody.world;
        //$$ if (world != null) net.evadeclient.util.Guard.run(net.evadeclient.module.visuals.FirstPersonBody.class, "own body", () -> net.evadeclient.module.visuals.FirstPersonBody.prepare(entity, state, world));
        //#endif
    }

    /** First-Person Body stands a little behind the camera. */
    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getRenderOffset(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"))
    private net.minecraft.world.phys.Vec3 evade$behindCamera(net.minecraft.world.phys.Vec3 offset, AvatarRenderState state) {
        return net.evadeclient.module.visuals.FirstPersonBody.offset(state, offset);
    }
}
