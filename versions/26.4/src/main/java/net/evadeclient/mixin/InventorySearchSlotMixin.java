package net.evadeclient.mixin;

import net.evadeclient.module.mods.InventorySearch;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Inventory Search: darkens the slots that don't match (26.4 draws each slot as its own widget). */
@Mixin(SlotWidget.class)
public abstract class InventorySearchSlotMixin {
    @Inject(method = "extractWidgetRenderState", at = @At("RETURN"))
    private void evade$searchDim(GuiGraphicsExtractor g, CallbackInfo ci) {
        SlotWidget w = (SlotWidget) (Object) this;
        Slot slot = w.slot();
        if (!slot.isActive()) return;
        int x = w.getX() + 1, y = w.getY() + 1;
        if (Guard.test(InventorySearch.class, "dim", () -> InventorySearch.dims(slot.getItem()), false))
            g.fill(x, y, x + 16, y + 16, 0xC8101014);
    }
}
