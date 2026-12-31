package net.evadeclient.mixin;

import net.evadeclient.serverui.ServerUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A chest menu the server announced over evade:core opens as an Evade screen on top of the same container. */
@Mixin(MenuScreens.class)
public abstract class MenuScreensServerUiMixin {
    @Inject(method = "create", at = @At("HEAD"), cancellable = true)
    private static void evade$serverMenu(MenuType<?> type, Minecraft mc, int id, Component title, CallbackInfo ci) {
        if (ServerUi.chest(type, mc, id, title)) ci.cancel();
    }
}
