package net.evadeclient.module.visuals.tooltip;

import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

/**
 * BetterTooltips' "Banner Preview": a banner (or what a banner pattern item looks like on a white banner) as a large
 * flag. Drawn by {@link BannerPreviewComponent}.
 */
public record BannerPreviewData(DyeColor base, BannerPatternLayers patterns) implements TooltipComponent {
}
