package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.misc.StreamerMode;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Streamer Mode's "Hide F3 Coordinates": while it is on, F3 shows the game's own reduced version, which leaves out your
 * position, chunk, and the block, fluid or entity you look at.
 */
@Mixin(DebugScreenOverlay.class)
public abstract class DebugEntriesStreamerMixin {
    @ModifyExpressionValue(method = {"getGameInformation", "getSystemInformation"}, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;showOnlyReducedInfo()Z"))
    private boolean evade$hideCoordinates(boolean reduced) { return reduced || StreamerMode.hidesF3Coordinates(); }
}
