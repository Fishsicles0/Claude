package net.evadeclient.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Zoom's Spyglass overlay: vanilla's own spyglass scope drawing (texture, sizing and black borders). */
@Mixin(Gui.class)
public interface InGameHudInvoker {
    @Invoker("renderSpyglassOverlay")
    void evade$renderSpyglassOverlay(GuiGraphics context, float scale);
}
