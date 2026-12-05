package net.evadeclient.mixin;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The focused widget a keyboard-focus tooltip belongs to (the kit tooltip is placed above it, never over it). */
@Mixin(BelowOrAboveWidgetTooltipPositioner.class)
public interface FocusedTooltipPositionerAccessor {
    @Accessor("screenRectangle")
    ScreenRectangle evade$focus();
}
