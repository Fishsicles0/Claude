package net.evadeclient.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractMountInventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Mount HUD: the mount whose inventory is open, for the stats card beside it. */
@Mixin(AbstractMountInventoryScreen.class)
public interface MountScreenAccessor {
    @Accessor("mount")
    LivingEntity evade$mount();
}
