package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.module.misc.HypixelStats;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hypixel Stats: appends the player's stat to the name the tab list draws. Wraps the single
 * {@code getPlayerName} call in {@code render} (checked against 1.21.11) rather than the method itself, so it
 * stacks with the Evade Icons hook on {@code getPlayerName} and the tab list measures the longer name itself.
 * Draws nothing over names above heads; only the tab list changes.
 */
@Mixin(PlayerTabOverlay.class)
public abstract class HypixelStatsTabMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;getNameForDisplay(Lnet/minecraft/client/multiplayer/PlayerInfo;)Lnet/minecraft/network/chat/Component;"))
    private Component evade$hypixelStats(PlayerTabOverlay self, PlayerInfo entry, Operation<Component> original) {
        return HypixelStats.decorate(entry, original.call(self, entry));
    }
}
