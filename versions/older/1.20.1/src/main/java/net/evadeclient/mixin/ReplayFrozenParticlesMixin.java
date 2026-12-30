package net.evadeclient.mixin;

import net.evadeclient.older.TickRate;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A paused replay: particles hang in the air. */
@Mixin(ParticleEngine.class)
public abstract class ReplayFrozenParticlesMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void evade$hang(CallbackInfo ci) { if (TickRate.isFrozen()) ci.cancel(); }

    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private float evade$still(float tickDelta) { return TickRate.isFrozen() ? 1f : tickDelta; }
}
