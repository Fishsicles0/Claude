package net.evadeclient.older;

import net.evadeclient.older.data.DataComponentType;
import net.evadeclient.older.data.DataComponents;
import net.minecraft.world.item.ItemStack;

/** What a server hid from an item's tooltip. */
public record TooltipDisplay(boolean hideTooltip, boolean hideDetails, boolean hideEnchantments) {
    public static TooltipDisplay of(ItemStack stack) {
        return new TooltipDisplay(DataComponents.has(stack, DataComponents.HIDE_TOOLTIP), DataComponents.has(stack, DataComponents.HIDE_ADDITIONAL_TOOLTIP),
                stack.hasTag() && (stack.getTag().getInt("HideFlags") & ItemStack.TooltipPart.ENCHANTMENTS.getMask()) != 0);
    }

    /** Durability and repair cost aren't part of what "hide additional tooltip" covers. */
    public boolean shows(DataComponentType<?> type) {
        if (type == DataComponents.ENCHANTMENTS) return !hideTooltip && !hideEnchantments;
        return !hideTooltip && (!hideDetails || type == DataComponents.DAMAGE || type == DataComponents.REPAIR_COST);
    }
}
