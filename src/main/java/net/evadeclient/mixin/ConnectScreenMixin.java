package net.evadeclient.mixin;

import net.evadeclient.module.misc.AutoReconnect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AutoReconnect: remembers the server every connection attempt is for, the moment it starts, so a connection that
 * fails before you spawn is retried against the server you were trying to join, never the one before it.
 */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenMixin {
    @Inject(method = "startConnecting(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/resolver/ServerAddress;Lnet/minecraft/client/multiplayer/ServerData;ZLnet/minecraft/client/multiplayer/TransferState;)V",
            at = @At("HEAD"))
    private static void evade$rememberTarget(Screen screen, Minecraft client, ServerAddress address, ServerData info,
                                             boolean quickPlay, TransferState cookieStorage, CallbackInfo ci) {
        // Vanilla ignores a second connect while one is in progress, so that one isn't the target either.
        if (client.screen instanceof ConnectScreen) return;
        AutoReconnect.setTarget(info);
    }
}
