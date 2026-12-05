package net.evadeclient.mixin;

import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The text of a plain text tooltip line (the kit tooltip draws it in the smooth font). */
@Mixin(ClientTextTooltip.class)
public interface OrderedTextTooltipComponentAccessor {
    @Accessor("text")
    FormattedCharSequence evade$text();
}
