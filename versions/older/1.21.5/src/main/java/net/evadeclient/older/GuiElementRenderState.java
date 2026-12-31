package net.evadeclient.older;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/** One piece of Evade's own GUI geometry, as 1.21.6 and newer record it; here it is drawn when it is submitted. */
public interface GuiElementRenderState {
    void buildVertices(VertexConsumer vertices, float depth);
    RenderPipeline pipeline();
    TextureSetup textureSetup();
    ScreenRectangle scissorArea();
    ScreenRectangle bounds();
}
