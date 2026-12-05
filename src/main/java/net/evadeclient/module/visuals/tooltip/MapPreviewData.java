package net.evadeclient.module.visuals.tooltip;

import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.level.saveddata.maps.MapId;

/**
 * BetterTooltips' "Map Preview": a filled map's picture, from the map data your game already has (maps you've held or
 * seen in an item frame). Drawn by {@link MapPreviewComponent}.
 */
public record MapPreviewData(MapId id, int size) implements TooltipComponent {
}
