package net.evadeclient.mixin;

import net.evadeclient.module.visuals.ShinyPots;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ShinyPots "Slot Tint": the potion colour behind a potion's slot in any inventory, drawn before the item. */
@Mixin(SlotWidget.class)
public abstract class ShinyPotsSlotMixin {
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
    private void evade$shinyPotsTint(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        SlotWidget w = (SlotWidget) (Object) this;
        Slot slot = w.slot();
        if (!slot.isActive()) return;
        Guard.run(ShinyPots.class, "slot", () -> {
            ShinyPots.drawSlotTint(ctx, slot.getItem(), w.getX() + 1, w.getY() + 1);
        });
    }
}
