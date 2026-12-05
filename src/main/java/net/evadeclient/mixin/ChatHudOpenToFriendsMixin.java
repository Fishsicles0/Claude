package net.evadeclient.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Open to Friends: e4mc announces the world's address only as a chat line ("Local game hosted on domain [...]"), so
 * lines the client adds are shown to {@link net.evadeclient.social.OpenToFriends#onChat} first. Read only: the line
 * itself is never changed.
 */
@Mixin(ChatComponent.class)
public abstract class ChatHudOpenToFriendsMixin {
    //#if MC26
    //$$ @Inject(method = {"addClientSystemMessage", "addServerSystemMessage"}, at = @At("HEAD"))
    //#else
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"))
    //#endif
    private void evade$openToFriends(Component message, CallbackInfo ci) {
        try {
            net.evadeclient.social.OpenToFriends.onChat(message);
        } catch (RuntimeException ignored) {
            // never in the way of chat
        }
    }
}
