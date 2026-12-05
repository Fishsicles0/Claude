package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.evadeclient.module.visuals.Particles;
import net.evadeclient.util.Guard;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Particles "Potion Swirls: Hide All": no living entity spawns its status-effect swirls on this client. (Hide Own,
 * your own swirls in first person only, is {@link LivingEntityOwnPotionParticlesMixin}.) Only the client-side spawn
 * in tickStatusEffects is skipped; the effects themselves, splash potions, lingering clouds and tipped-arrow trails
 * are untouched.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityPotionSwirlsMixin {
    @WrapWithCondition(method = "tickEffects", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private boolean evade$allPotionSwirls(Level world, ParticleOptions effect, double x, double y, double z,
                                          double vx, double vy, double vz) {
        return Guard.test(Particles.class, "potion swirls", () -> !Particles.hidesAllPotionSwirls(), true);
    }
}
