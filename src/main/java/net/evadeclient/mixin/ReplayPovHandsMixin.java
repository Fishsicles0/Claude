package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.replay.ReplayOverrides;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replay player POV: the first-person hand is drawn although the replay camera is a spectator. */
@Mixin(GameRenderer.class)
public abstract class ReplayPovHandsMixin {
    @WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;"))
    private GameType evade$povHands(MultiPlayerGameMode manager, Operation<GameType> original) {
        return ReplayOverrides.povPlayer() != null ? GameType.SURVIVAL : original.call(manager);
    }
}
