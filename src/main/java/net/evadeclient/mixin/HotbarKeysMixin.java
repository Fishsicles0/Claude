package net.evadeclient.mixin;

import net.evadeclient.module.hud.HotbarKeys;
import net.evadeclient.util.Guard;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hotbar Keys: key labels drawn over the hotbar after its items. */
@Mixin(Gui.class)
public abstract class HotbarKeysMixin {
    @Inject(method = "renderItemHotbar", at = @At("TAIL"))
    private void evade$hotbarKeys(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        Guard.run(HotbarKeys.class, "draw", () -> HotbarKeys.draw(g));
    }
}
