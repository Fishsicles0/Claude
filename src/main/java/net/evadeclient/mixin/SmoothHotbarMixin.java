package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.evadeclient.module.hud.SmoothHotbar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Smooth Hotbar: the selection box (the second picture the hotbar draws) glides, and the item name says more. */
@Mixin(Gui.class)
public abstract class SmoothHotbarMixin {
    @Shadow private ItemStack lastToolHighlight;

    @WrapOperation(method = "renderItemHotbar", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void evade$glide(GuiGraphics g, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h, Operation<Void> original) {
        var player = Minecraft.getInstance().getCameraEntity() instanceof net.minecraft.world.entity.player.Player p ? p : null;
        float off = player == null ? 0 : SmoothHotbar.offset(player.getInventory().getSelectedSlot()) * 20;
        if (Math.abs(off) < 0.05f) {
            original.call(g, pipeline, sprite, x, y, w, h);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(off, 0);
        original.call(g, pipeline, sprite, x, y, w, h);
        g.pose().popMatrix();
    }

    @ModifyExpressionValue(method = "renderSelectedItemName", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/chat/MutableComponent;append(Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"))
    private MutableComponent evade$itemDetails(MutableComponent name) {
        return SmoothHotbar.describe(name, lastToolHighlight);
    }
}
