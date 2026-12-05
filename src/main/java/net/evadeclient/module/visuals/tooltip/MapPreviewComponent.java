package net.evadeclient.module.visuals.tooltip;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * A filled map's picture in its tooltip, drawn the way the cartography table draws it (the map texture and its
 * always-shown markers), scaled to {@link MapPreviewData#size()}. Nothing is drawn once the map data is gone (the
 * world changed), so the tooltip never shows a stale or wrong picture.
 */
public final class MapPreviewComponent implements ClientTooltipComponent {
    private final MapPreviewData data;
    private final MapRenderState state = new MapRenderState();

    public MapPreviewComponent(MapPreviewData data) {
        this.data = data;
    }

    @Override
    public int getHeight(Font textRenderer) {
        return data.size() + 4;
    }

    @Override
    public int getWidth(Font textRenderer) {
        return data.size();
    }

    @Override
    public void renderImage(Font textRenderer, int x, int y, int width, int height, GuiGraphics ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        MapItemSavedData map = mc.level.getMapData(data.id());
        if (map == null) return;
        mc.getMapRenderer().extractRenderState(data.id(), map, state);
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x, y + 2);
        m.scale(data.size() / 128f, data.size() / 128f);
        ctx.submitMapRenderState(state);
        m.popMatrix();
    }
}
