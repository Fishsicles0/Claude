package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.module.misc.BetterChat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * BetterChat's Keep Chat On Server Switch: marks the HUD clear that happens when a network (proxy) moves you to
 * another of its servers, or the server transfers you, so the chat mixin can keep chat through it. The flag only
 * lives for the duration of that one call.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftClientReconfigMixin {
    @WrapOperation(method = "clearClientLevel",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;onDisconnected()V"))
    private void evade$keepChatOnSwitch(Gui hud, Operation<Void> original) {
        evade$clearSwitching(hud, original);
    }

    @Unique
    private static void evade$clearSwitching(Gui hud, Operation<Void> original) {
        BetterChat.setSwitchingServer(true);
        try {
            original.call(hud);
        } finally {
            BetterChat.setSwitchingServer(false);
        }
    }
}
