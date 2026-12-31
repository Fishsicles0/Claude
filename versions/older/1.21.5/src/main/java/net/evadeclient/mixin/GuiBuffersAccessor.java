package net.evadeclient.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The buffers the GUI draws into, for Evade's own shapes in the right order between text and items. */
@Mixin(GuiGraphics.class)
public interface GuiBuffersAccessor {
    @Accessor("bufferSource") MultiBufferSource.BufferSource evade$buffers();
}
