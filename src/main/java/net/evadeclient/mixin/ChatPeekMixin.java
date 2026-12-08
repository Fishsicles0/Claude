package net.evadeclient.mixin;

import net.evadeclient.module.misc.BetterChat;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Better Chat "Peek Key": while it is held in game, the HUD draws chat in its open form (every recent line, no fading)
 * though the chat screen stays closed, so movement keys keep working.
 */
@Mixin(Gui.class)
public abstract class ChatPeekMixin {
    //#if MC26
    //$$ /** 26.x: the HUD draws chat in BACKGROUND mode; FOREGROUND is the open chat's form (every line, no fading). */
    //$$ @ModifyArg(method = "extractChat", at = @At(value = "INVOKE",
    //$$         target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V"),
    //$$         index = 5)
    //$$ private net.minecraft.client.gui.components.ChatComponent.DisplayMode evade$chatPeek(net.minecraft.client.gui.components.ChatComponent.DisplayMode mode) {
    //$$     return Guard.test(BetterChat.class, "peek", BetterChat::peeking, false)
    //$$             ? net.minecraft.client.gui.components.ChatComponent.DisplayMode.FOREGROUND : mode;
    //$$ }
    //#else
    @ModifyArg(method = "renderChat", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;IIIZZ)V"),
            index = 5)
    private boolean evade$chatPeek(boolean expanded) {
        return expanded || Guard.test(BetterChat.class, "peek", BetterChat::peeking, false);
    }
    //#endif
}
