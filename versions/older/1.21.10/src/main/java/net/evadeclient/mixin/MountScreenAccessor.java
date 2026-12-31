package net.evadeclient.mixin;

import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Mount HUD: the mount whose inventory is open, for the stats card beside it. */
@Mixin(HorseInventoryScreen.class)
public interface MountScreenAccessor {
    @Accessor("horse")
    AbstractHorse evade$mount();
}
