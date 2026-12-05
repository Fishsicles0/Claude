package net.evadeclient.mixin;

import net.evadeclient.module.client.CooldownHud;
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

/** Cooldowns "Hotbar Timer": the time left written over hotbar (and off-hand) items on cooldown. Draws only. */
@Mixin(Gui.class)
public abstract class CooldownHotbarMixin {
    @Inject(method = "renderSlot", at = @At("TAIL"))
    private void evade$cooldownHotbarTimer(GuiGraphics ctx, int x, int y, DeltaTracker tickCounter, Player player,
                                           ItemStack stack, int seed, CallbackInfo ci) {
        Guard.run(CooldownHud.class, "hotbar timer", () -> {
            if (stack.isEmpty()) return;
            CooldownHud.drawHotbarTimer(ctx, player, stack, x, y);
        });
    }
}
