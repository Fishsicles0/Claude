package net.evadeclient.mixin;

import net.evadeclient.module.visuals.ShinyPots;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ShinyPots "Slot Tint": the potion colour behind a potion's slot in any inventory, drawn before the item. */
@Mixin(AbstractContainerScreen.class)
public abstract class ShinyPotsSlotMixin {
    @Inject(method = "renderSlot(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/inventory/Slot;II)V", at = @At("HEAD"))
    private void evade$shinyPotsTint(GuiGraphics ctx, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        Guard.run(ShinyPots.class, "slot", () -> {
            ShinyPots.drawSlotTint(ctx, slot.getItem(), slot.x, slot.y);
        });
    }
}
