package net.evadeclient.module.visuals.tooltip;

import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/**
 * BetterTooltips' "Book Preview": the first page of a written book or a book and quill, and how many pages there
 * are. Drawn by {@link BookPreviewComponent}.
 */
public record BookPreviewData(Component firstPage, int pages) implements TooltipComponent {
}
