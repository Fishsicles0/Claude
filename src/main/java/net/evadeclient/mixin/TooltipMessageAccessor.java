package net.evadeclient.mixin;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Pause menu: the words of a button's tooltip, drawn in Evade's own font and card. */
@Mixin(Tooltip.class)
public interface TooltipMessageAccessor {
    @Accessor("message")
    Component evade$message();
}
