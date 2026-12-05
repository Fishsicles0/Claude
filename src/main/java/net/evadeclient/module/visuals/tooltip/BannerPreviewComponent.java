package net.evadeclient.module.visuals.tooltip;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.banner.BannerFlagModel;

/**
 * A banner's flag drawn large in its tooltip, the way the loom shows its result: every pattern layer in its colour.
 */
public final class BannerPreviewComponent implements ClientTooltipComponent {
    static final int W = 20, H = 40;

    private final BannerPreviewData data;
    private BannerFlagModel model;

    public BannerPreviewComponent(BannerPreviewData data) {
        this.data = data;
    }

    @Override
    public int getHeight(Font textRenderer) {
        return H + 4;
    }

    @Override
    public int getWidth(Font textRenderer) {
        return W + 2;
    }

    @Override
    public void renderImage(Font textRenderer, int x, int y, int width, int height, GuiGraphics ctx) {
        if (model == null) {
            model = new BannerFlagModel(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.STANDING_BANNER_FLAG));
        }
        ctx.submitBannerPatternRenderState(model, data.base(), data.patterns(), x + 1, y + 2, x + 1 + W, y + 2 + H);
    }
}
