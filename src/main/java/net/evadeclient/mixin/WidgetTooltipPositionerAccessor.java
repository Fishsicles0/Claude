package net.evadeclient.mixin;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.MenuTooltipPositioner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The widget a widget tooltip belongs to (the kit tooltip is placed above it, never over it). */
@Mixin(MenuTooltipPositioner.class)
public interface WidgetTooltipPositionerAccessor {
    @Accessor("screenRectangle")
    ScreenRectangle evade$focus();
}
