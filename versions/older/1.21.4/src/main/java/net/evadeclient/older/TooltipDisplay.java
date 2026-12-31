package net.evadeclient.older;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

/** What a server hid from an item's tooltip. */
public record TooltipDisplay(boolean hideTooltip, boolean hideDetails, boolean hideEnchantments) {
    public static TooltipDisplay of(ItemStack stack) {
        return new TooltipDisplay(stack.has(DataComponents.HIDE_TOOLTIP), stack.has(DataComponents.HIDE_ADDITIONAL_TOOLTIP),
                !stack.getEnchantments().equals(stack.getEnchantments().withTooltip(true)));
    }

    /** Durability and repair cost aren't part of what "hide additional tooltip" covers. */
    public boolean shows(DataComponentType<?> type) {
        if (type == DataComponents.ENCHANTMENTS) return !hideTooltip && !hideEnchantments;
        return !hideTooltip && (!hideDetails || type == DataComponents.DAMAGE || type == DataComponents.REPAIR_COST);
    }
}
