package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Particles;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particles "Hide Mining Particles": no cracks fly off the block you're breaking (the crack overlay stays). */
@Mixin(ParticleEngine.class)
public abstract class BlockCrackMixin {
    @Inject(method = "crack", at = @At("HEAD"), cancellable = true)
    private void evade$hideMiningParticles(CallbackInfo ci) {
        if (Particles.hidesMining()) ci.cancel();
    }
}
