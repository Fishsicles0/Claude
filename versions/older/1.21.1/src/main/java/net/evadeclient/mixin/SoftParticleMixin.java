package net.evadeclient.mixin;

import net.evadeclient.cosmetics.SoftParticle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the soft particles that were collected while the game drew its own. */
@Mixin(ParticleEngine.class)
public abstract class SoftParticleMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void evade$soft(CallbackInfo ci) { SoftParticle.flush(); }
}
