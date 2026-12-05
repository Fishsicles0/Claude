package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Cosmetics: your item skin on your own player model in third person and in the inventory (your screen only). */
@Mixin(ItemInHandLayer.class)
public abstract class CosmeticsHeldItemFeatureMixin {
    @WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void evade$itemSkin(ItemStackRenderState itemState, PoseStack matrices, SubmitNodeCollector queue, int light, int overlay,
                                int outline, Operation<Void> original, @Local(argsOnly = true) ArmedEntityRenderState state,
                                @Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) HumanoidArm arm) {
        var mc = Minecraft.getInstance();
        if (state instanceof AvatarRenderState ps && mc.player != null && ps.id == mc.player.getId()) {
            ItemDisplayContext ctx = arm == HumanoidArm.LEFT ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            if (CosmeticsEngine.drawItemSkin(mc.player, stack, ctx, matrices, queue, light)) return;
        }
        original.call(itemState, matrices, queue, light, overlay, outline);
    }
}
