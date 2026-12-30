package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.minecraft.client.particle.SingleQuadParticle;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Performance: vanilla makes a new rotation (Quaternionf) for every particle on every frame just to turn it toward the
 * camera, then throws it away; in a busy fight or near fire that was about nine tenths of everything the render
 * thread allocates. One reused rotation per thread does the same job (it is reset each time and never kept).
 */
// priority 500: another mod that takes over the same call wins, instead of failing to start.
@Mixin(value = SingleQuadParticle.class, priority = 500)
public abstract class ParticleQuatMixin {
    @Unique private static final ThreadLocal<Quaternionf> EVADE$SCRATCH = ThreadLocal.withInitial(Quaternionf::new);

    @Redirect(method = "extract", at = @At(value = "NEW", target = "org/joml/Quaternionf"), require = 0)
    private Quaternionf evade$rotation() {
        if (Performance.active() == null) return new Quaternionf();
        Performance.particleRotationsReused++;
        return EVADE$SCRATCH.get().identity();
    }
}
