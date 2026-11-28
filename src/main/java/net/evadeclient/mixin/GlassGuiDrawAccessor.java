package net.evadeclient.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The pipeline of one prepared GUI draw (Evade Glass finds the first draw that needs its backdrop). */
@Mixin(targets = "net.minecraft.client.gui.render.GuiRenderer$Draw")
public interface GlassGuiDrawAccessor {
    @Accessor("pipeline")
    RenderPipeline evade$pipeline();
}
