package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;

/** Nothing to hook here: MenuBlurScreenMixin does Inventory Blur's background in this version. */
@Mixin(net.minecraft.client.gui.screens.Screen.class)
public abstract class ScreenMixin {}
