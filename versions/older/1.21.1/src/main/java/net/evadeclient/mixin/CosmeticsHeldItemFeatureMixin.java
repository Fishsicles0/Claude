package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

/** Cosmetics: your item skin on your own player model in third person and in the inventory (your screen only). */
@Mixin(ItemInHandLayer.class)
public abstract class CosmeticsHeldItemFeatureMixin {
    @WrapOperation(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void evade$itemSkin(ItemInHandRenderer items, LivingEntity who, ItemStack stack, ItemDisplayContext ctx, boolean left, PoseStack matrices,
                                MultiBufferSource buffers, int light, Operation<Void> original) {
        if (who == Minecraft.getInstance().player && CosmeticsEngine.drawItemSkin(who, stack, ctx, matrices, buffers, light)) return;
        original.call(items, who, stack, ctx, left, matrices, buffers, light);
    }
}
