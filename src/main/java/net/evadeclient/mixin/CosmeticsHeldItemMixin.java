package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmetics: your item skin in place of your own sword in first person (your screen only). */
@Mixin(ItemInHandRenderer.class)
public abstract class CosmeticsHeldItemMixin {
    @Inject(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at = @At("HEAD"), cancellable = true)
    private void evade$itemSkin(LivingEntity entity, ItemStack stack, ItemDisplayContext ctx, PoseStack matrices,
                                SubmitNodeCollector queue, int light, CallbackInfo ci) {
        if (CosmeticsEngine.drawItemSkin(entity, stack, ctx, matrices, queue, light)) ci.cancel();
    }
}
