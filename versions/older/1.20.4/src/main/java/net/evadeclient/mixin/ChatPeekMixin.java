package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.misc.BetterChat;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** BetterChat's peek key: the HUD draws chat as if it were open (every line, no fading). */
@Mixin(ChatComponent.class)
public abstract class ChatPeekMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;isChatFocused()Z"))
    private boolean evade$chatPeek(boolean open) {
        return open || Guard.test(BetterChat.class, "peek", BetterChat::peeking, false);
    }
}
