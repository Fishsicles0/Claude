package net.evadeclient.mixin;

import net.evadeclient.module.visuals.ItemHighlight;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Highlight: a tint behind slots holding one of your chosen items, in any open inventory or container. */
@Mixin(AbstractContainerScreen.class)
public abstract class ItemHighlightSlotMixin {
    @Inject(method = "renderSlot(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/inventory/Slot;II)V", at = @At("HEAD"))
    private void evade$highlight(GuiGraphics ctx, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        ItemHighlight.drawSlot(ctx, slot.getItem(), slot.x, slot.y);
    }
}
