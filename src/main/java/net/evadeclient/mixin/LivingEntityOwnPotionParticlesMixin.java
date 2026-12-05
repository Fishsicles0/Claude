package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.evadeclient.module.visuals.Particles;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Particles "Hide Own Potion Particles": while you look through your own eyes, your own status-effect swirls are
 * not spawned (they drift right past the camera). Only the local player's own spawn is skipped, everyone else's
 * swirls and your own in third person are untouched.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityOwnPotionParticlesMixin {
    @WrapWithCondition(method = "tickEffects", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private boolean evade$ownPotionParticles(Level world, ParticleOptions effect, double x, double y, double z,
                                             double vx, double vy, double vz) {
        return Guard.test(Particles.class, "own potion particles", () -> {
            Minecraft mc = Minecraft.getInstance();
            if ((Object) this != mc.player || mc.getCameraEntity() != mc.player
                    || mc.options == null || !mc.options.getCameraType().isFirstPerson()) return true;
            return !Particles.hidesOwnPotions();
        }, true);
    }
}
