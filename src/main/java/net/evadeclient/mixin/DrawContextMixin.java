package net.evadeclient.mixin;

import net.evadeclient.module.visuals.ShinyPots;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ShinyPots "Badge": level and time-left badges drawn over a potion after its count and bars, wherever a slot is
 * drawn (inventories, hotbar, container previews). The four-argument overload calls this one.
 */
@Mixin(GuiGraphics.class)
public abstract class DrawContextMixin {
    @Inject(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
            at = @At("TAIL"))
    private void evade$shinyPotsBadge(Font textRenderer, ItemStack stack, int x, int y, @Nullable String countText,
                                      CallbackInfo ci) {
        ShinyPots.drawBadge((GuiGraphics) (Object) this, textRenderer, stack, x, y);
    }
}
