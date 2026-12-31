package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.evadeclient.older.TickRate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A paused replay: the world stands still, you still fly around. */
@Mixin(ClientLevel.class)
public abstract class ReplayFrozenLevelMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void evade$stand(Entity entity, CallbackInfo ci) {
        if (!(entity instanceof Player) && TickRate.isFrozen()) ci.cancel();
    }

    @WrapWithCondition(method = "tickEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;tickBlockEntities()V"))
    private boolean evade$blocks(ClientLevel level) { return !TickRate.isFrozen(); }

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;tickTime()V"))
    private boolean evade$time(ClientLevel level) { return !TickRate.isFrozen(); }

    @Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
    private void evade$sparks(int x, int y, int z, CallbackInfo ci) { if (TickRate.isFrozen()) ci.cancel(); }
}
