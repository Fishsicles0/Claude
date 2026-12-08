package net.evadeclient.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Mount HUD: vanilla's count of a mount's heart slots. */
@Mixin(Gui.class)
public interface GuiVehicleInvoker {
    @Invoker("getVehicleMaxHearts")
    int evade$vehicleMaxHearts(LivingEntity vehicle);
}
