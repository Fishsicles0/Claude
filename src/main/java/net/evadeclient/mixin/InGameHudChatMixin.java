package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.evadeclient.module.misc.BetterChat;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * BetterChat's Keep On Disconnect (and Keep Chat On Server Switch): {@code InGameHud.clear()} runs when you leave a
 * server or world and when a network moves you between its servers; this skips only its chat clear, so the player
 * list, boss bars, titles and toasts still reset. Clearing chat yourself (F3 + D) is untouched.
 */
@Mixin(Gui.class)
public abstract class InGameHudChatMixin {
    @WrapWithCondition(method = "onDisconnected()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;clearMessages(Z)V"))
    private boolean evade$keepChat(ChatComponent chat, boolean clearHistory) {
        return !BetterChat.keepChatOnHudClear(chat);
    }
}
