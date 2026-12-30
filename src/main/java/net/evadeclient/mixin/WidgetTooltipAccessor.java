package net.evadeclient.mixin;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Pause menu: reads a button's tooltip, so the button that stands in for it keeps it. */
@Mixin(AbstractWidget.class)
public interface WidgetTooltipAccessor {
    @Accessor("tooltip")
    WidgetTooltipHolder evade$tooltip();
}
