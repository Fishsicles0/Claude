package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.module.visuals.Particles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Where the world spawns particles: the safe place to filter them (Particles mod and Performance). Nothing here
 * hands a particle back to anyone, so skipping one is just one fewer particle, and it is never even created.
 */
@Mixin(ClientLevel.class)
public abstract class ClientWorldParticlesMixin {
    /**
     * Every particle the world spawns by type goes through here (addParticleClient / addImportantParticleClient,
     * particles sent by the server, entity and block effects): type filters, then Performance's distance and budget.
     */
    @Inject(method = "doAddParticle(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)V", at = @At("HEAD"), cancellable = true)
    private void evade$filterParticle(ParticleOptions effect, boolean force, boolean canSpawnOnMinimal, double x, double y, double z,
                                      double vx, double vy, double vz, CallbackInfo ci) {
        if (Particles.blocks(effect)) {
            ci.cancel();
            return;
        }
        Performance perf = Performance.active();
        if (perf != null && perf.skipParticle(effect, x, y, z)) ci.cancel();
    }

    //#if MC1218
    //#else
    /** Particles "Hide Explosions": also skip the debris cloud an explosion throws out (hundreds of puffs a tick). */
    @Inject(method = "trackExplosionEffects", at = @At("HEAD"), cancellable = true)
    private void evade$hideExplosionDebris(Vec3 center, float radius, int blockCount, WeightedList<ExplosionParticleInfo> particles,
                                           CallbackInfo ci) {
        if (Particles.hidesExplosions()) ci.cancel();
    }
    //#endif

    /** Particles "Hide Mining Particles": no cracks fly off the block you're breaking (the crack overlay stays). */
    //#if MC26
    //$$ @Inject(method = "addBreakingParticles", at = @At("HEAD"), cancellable = true)
    //#else
    @Inject(method = "addBreakingBlockEffect", at = @At("HEAD"), cancellable = true)
    //#endif
    private void evade$hideMiningParticles(CallbackInfo ci) {
        if (Particles.hidesMining()) ci.cancel();
    }
}
