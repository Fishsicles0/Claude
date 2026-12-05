package net.evadeclient.mixin;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.mods.BreakGuard;
import net.evadeclient.module.mods.PlacementLock;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Placement Lock and Break Guard: both only hold back your own clicks before anything is sent to the server, so a
 * held-back placement or break simply never happens. Nothing here places, breaks, turns or speeds anything up.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class PlacementGuardMixin {
    @Unique private BlockPos evade$pendingPlace;

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void evade$lockPlacement(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        evade$pendingPlace = null;
        if (EvadeClient.modules == null) return;
        PlacementLock lock = EvadeClient.modules.get(PlacementLock.class);
        if (lock == null || !lock.isEnabled()) return;
        if (!lock.allows(player, hand, hit)) {
            cir.setReturnValue(InteractionResult.FAIL);
            return;
        }
        evade$pendingPlace = PlacementLock.placementTarget(player, hand, hit);
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void evade$placed(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        BlockPos target = evade$pendingPlace;
        evade$pendingPlace = null;
        if (target == null || EvadeClient.modules == null || !cir.getReturnValue().consumesAction()) return;
        PlacementLock lock = EvadeClient.modules.get(PlacementLock.class);
        if (lock != null) lock.placed(target, hit.getDirection(), player.getDirection());
    }

    @Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void evade$guardAttack(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (!evade$breakAllowed(pos)) cir.setReturnValue(false);
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void evade$guardProgress(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (!evade$breakAllowed(pos)) cir.setReturnValue(false);
    }

    @Unique
    private static boolean evade$breakAllowed(BlockPos pos) {
        if (EvadeClient.modules == null) return true;
        BreakGuard guard = EvadeClient.modules.get(BreakGuard.class);
        return guard == null || guard.allows(net.minecraft.client.Minecraft.getInstance().player, pos);
    }
}
