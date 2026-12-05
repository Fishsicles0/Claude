package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;

/**
 * Performance "Max Particles": the live particles, one renderer (queue) per texture sheet, so the cap can count
 * them once a tick without building the F3 debug string. Read-only; render thread only.
 */
@Mixin(ParticleEngine.class)
public interface ParticleManagerAccessor {
    @Accessor("particles")
    Map<ParticleRenderType, ParticleGroup<?>> evade$particles();
}
