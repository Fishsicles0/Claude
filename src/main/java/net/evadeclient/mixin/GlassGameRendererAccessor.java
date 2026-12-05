package net.evadeclient.mixin;

import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The game's own GUI renderer (Evade Glass ends its frame bookkeeping only there, not in the HUD cache's renderer). */
@Mixin(GameRenderer.class)
public interface GlassGameRendererAccessor {
    @Accessor("guiRenderer")
    GuiRenderer evade$guiRenderer();
}
