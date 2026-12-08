package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Performance: every game tick the client picks about 1,300 random blocks around the player for ambient effects
 * (dripping water, nether ash, spore blossoms...). For each one vanilla asks the environment system which ambient
 * particles that spot's biome has, which makes a new position and a list walker every time, although the answer only
 * depends on the biome (the only per-position layer) and the time, which can't change within one tick. Within a tick
 * the answer is kept per biome. Positions in an unseen biome still take the vanilla path, so the result is identical
 * (checked against vanilla in AllContentTest).
 */
@Mixin(ClientLevel.class)
public abstract class AmbientParticleCacheMixin {
    @Unique private final Holder<?>[] evade$biomes = new Holder<?>[16];
    @Unique private final Object[] evade$values = new Object[16];
    @Unique private EnvironmentAttribute<?> evade$attribute;
    @Unique private int evade$size;

    @Inject(method = "animateTick", at = @At("HEAD"), require = 0)
    private void evade$newTick(int x, int y, int z, CallbackInfo ci) {
        evade$size = 0;
        evade$attribute = null;
        java.util.Arrays.fill(evade$values, null);
        java.util.Arrays.fill(evade$biomes, null);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "doAnimateTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/core/BlockPos;)Ljava/lang/Object;"),
            require = 0)
    private Object evade$ambient(EnvironmentAttributeSystem system, EnvironmentAttribute attribute, BlockPos pos) {
        if (Performance.active() == null || !Minecraft.getInstance().isSameThread()) return system.getValue(attribute, pos);
        if (attribute != evade$attribute) { evade$size = 0; evade$attribute = attribute; }
        Holder<Biome> biome = ((ClientLevel) (Object) this).getBiomeManager()
                .getNoiseBiomeAtQuart(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2);
        for (int i = 0; i < evade$size; i++) {
            if (evade$biomes[i] == biome) { Performance.ambientLookupsReused++; return evade$values[i]; }
        }
        Object value = system.getValue(attribute, pos);
        if (evade$size < evade$biomes.length) {
            evade$biomes[evade$size] = biome;
            evade$values[evade$size] = value;
            evade$size++;
        }
        return value;
    }
}
