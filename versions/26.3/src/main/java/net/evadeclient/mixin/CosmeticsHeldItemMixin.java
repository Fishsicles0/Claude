package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Cosmetics: your item skin in place of your own sword in first person (your screen only). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class CosmeticsHeldItemMixin {
    @WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void evade$itemSkin(ItemStackRenderState state, PoseStack matrices, SubmitNodeCollector queue, int light, int overlay,
                                int outline, Operation<Void> original,
                                @Local(argsOnly = true) InteractionHand hand, @Local(argsOnly = true) ItemStack stack) {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            HumanoidArm main = player.getMainArm();
            boolean right = (hand == InteractionHand.MAIN_HAND ? main : main.getOpposite()) == HumanoidArm.RIGHT;
            ItemDisplayContext ctx = right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
            if (CosmeticsEngine.drawItemSkin(player, stack, ctx, matrices, queue, light)) return;
        }
        original.call(state, matrices, queue, light, overlay, outline);
    }
}
