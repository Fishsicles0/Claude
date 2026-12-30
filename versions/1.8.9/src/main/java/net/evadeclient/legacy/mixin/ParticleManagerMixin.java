package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.particle.ParticleType;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
public abstract class ParticleManagerMixin {
    @Shadow public abstract void addEmitter(Entity e, ParticleType t);
    @Unique private boolean evade$repeating;

    @Inject(method = "addEmitter", at = @At("HEAD"), cancellable = true)
    private void evade$hits(Entity e, ParticleType t, CallbackInfo ci) {
        if (evade$repeating || !Evade.on(Evade.particles)) return;
        ci.cancel();
        evade$repeating = true;
        for (int i = 0; i < Evade.particles.hits.i(); i++) addEmitter(e, t);
        evade$repeating = false;
    }

    @Inject(method = {"addBlockBreakParticles", "addBlockBreakingParticles"}, at = @At("HEAD"), cancellable = true)
    private void evade$blocks(CallbackInfo ci) { if (Evade.on(Evade.particles) && Evade.particles.blocks.on()) ci.cancel(); }
}
