package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Pack Tweaks No Map Bobbing: while you hold a filled map, the hand (and so the map) skips view bobbing. The world's
 * own bobbing is a separate call and is left alone.
 */
@Mixin(GameRenderer.class)
public abstract class MapBobbingMixin {
    //#if MC26
    //$$ @WrapWithCondition(method = "renderItemInHand", at = @At(value = "INVOKE",
    //$$         target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    //$$ private boolean evade$stillMap(GameRenderer self, net.minecraft.client.renderer.state.level.CameraRenderState state, PoseStack matrices) {
    //$$     return !PackTweaks.stillMap();
    //$$ }
    //#else
    @WrapWithCondition(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"))
    private boolean evade$stillMap(GameRenderer self, PoseStack matrices, float tickProgress) {
        return !PackTweaks.stillMap();
    }
    //#endif
}
