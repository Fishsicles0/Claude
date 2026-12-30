package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.ShinyPots;
import net.evadeclient.older.DrawnMob;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ShinyPots "Show On": the glint is decided while an item is drawn (hasFoil is asked inside render), so this tells
 * ShinyPots where the item is being drawn (inventory, a hand, the ground...) and whose hand holds it, for the duration
 * of that call. Nested calls restore the outer values.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemModelManagerMixin {
    @Unique private static final String RENDER = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V";

    @Inject(method = RENDER, at = @At("HEAD"))
    private void evade$shinyPotsEnter(ItemStack stack, ItemDisplayContext ctx, boolean left, PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        LivingEntity holder = DrawnMob.now != null && DrawnMob.now.entity instanceof LivingEntity l ? l
                : ctx.firstPerson() ? net.minecraft.client.Minecraft.getInstance().player : null;
        ShinyPots.enterRender(ctx, holder);
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void evade$shinyPotsExit(ItemStack stack, ItemDisplayContext ctx, boolean left, PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        ShinyPots.exitRender();
    }
}
