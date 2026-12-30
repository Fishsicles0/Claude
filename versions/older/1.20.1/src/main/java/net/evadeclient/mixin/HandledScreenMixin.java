package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;

/** Nothing to hook here: every screen draws its background through Screen, so MenuBlurScreenMixin does the inventories too. */
@Mixin(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class)
public abstract class HandledScreenMixin {}
