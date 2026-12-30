package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.AmbientScan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Performance: every game tick the client picks about 1,300 random blocks around the player for ambient effects
 * (dripping water, nether ash, spore blossoms...). For each one vanilla finds the block, then its fluid, then asks the
 * environment system which ambient particles that spot's biome has, which makes a new position and a list walker every
 * time. {@link AmbientScan} finds each chunk section once per tick, the fluid comes from the block already found, and
 * the particle list is kept per biome (the only per-position layer; the time can't change within one tick). The
 * effects are identical (checked against vanilla in AllContentTest).
 */
// priority 500: another mod that takes over the same call wins, instead of failing to start.
@Mixin(value = ClientLevel.class, priority = 500)
public abstract class AmbientParticleCacheMixin {
    /** The block at the position being looked at; null outside a round this mixin handles. */
    @Unique private BlockState evade$state;
    @Unique private boolean evade$scanning;

    @Inject(method = "animateTick", at = @At("HEAD"), require = 0)
    private void evade$newTick(int x, int y, int z, CallbackInfo ci) {
        evade$scanning = Performance.active() != null && Minecraft.getInstance().isSameThread();
        if (evade$scanning) AmbientScan.begin();
    }

    @Inject(method = "animateTick", at = @At("RETURN"), require = 0)
    private void evade$endTick(int x, int y, int z, CallbackInfo ci) {
        if (evade$scanning) AmbientScan.end();
        evade$scanning = false;
        evade$state = null;
    }

    @Redirect(method = "doAnimateTick", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            require = 0)
    private BlockState evade$block(ClientLevel level, BlockPos pos) {
        if (!evade$scanning) return level.getBlockState(pos);
        return evade$state = AmbientScan.block(level, pos);
    }

    @Redirect(method = "doAnimateTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            require = 0)
    private FluidState evade$fluid(ClientLevel level, BlockPos pos) {
        BlockState state = evade$state;
        return state == null || !AmbientScan.enabled ? level.getFluidState(pos) : state.getFluidState();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "doAnimateTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/core/BlockPos;)Ljava/lang/Object;"),
            require = 0)
    private Object evade$ambient(EnvironmentAttributeSystem system, EnvironmentAttribute attribute, BlockPos pos) {
        if (!evade$scanning) return system.getValue(attribute, pos);
        Performance.ambientLookupsReused++;
        return AmbientScan.ambient((ClientLevel) (Object) this, system, attribute, pos);
    }
}
