package net.evadeclient.mixin;

import net.evadeclient.module.visuals.ShinyPots;
import net.evadeclient.util.Guard;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ShinyPots "Slot Tint" with "Tint Hotbar": the potion colour behind hotbar (and off-hand) potions. */
@Mixin(Gui.class)
public abstract class ShinyPotsHotbarMixin {
    @Inject(method = "renderSlot", at = @At("HEAD"))
    private void evade$shinyPotsTint(GuiGraphics ctx, int x, int y, DeltaTracker tickCounter, Player player,
                                     ItemStack stack, int seed, CallbackInfo ci) {
        Guard.run(ShinyPots.class, "hotbar", () -> {
            ShinyPots.drawHotbarTint(ctx, stack, x, y);
        });
    }
}
