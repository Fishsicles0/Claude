package net.evadeclient.mixin;

import net.evadeclient.module.visuals.ItemHighlight;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Highlight: a tint behind slots holding one of your chosen items, in any open inventory or container. */
@Mixin(SlotWidget.class)
public abstract class ItemHighlightSlotMixin {
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
    private void evade$highlight(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        SlotWidget w = (SlotWidget) (Object) this;
        Slot slot = w.slot();
        if (!slot.isActive()) return;
        ItemHighlight.drawSlot(ctx, slot.getItem(), w.getX() + 1, w.getY() + 1);
    }
}
