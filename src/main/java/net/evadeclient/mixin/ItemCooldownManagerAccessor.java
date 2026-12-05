package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemCooldowns;

@Mixin(ItemCooldowns.class)
public interface ItemCooldownManagerAccessor {
    /** Values are ItemCooldownManager.Entry records (package-private), read via {@link net.evadeclient.util.Cooldowns}. */
    @Accessor("cooldowns")
    Map<Identifier, ?> evade$getEntries();

    @Accessor("tickCount")
    int evade$getTick();
}
