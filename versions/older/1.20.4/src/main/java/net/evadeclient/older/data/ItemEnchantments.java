package net.evadeclient.older.data;

import java.util.Map;
import java.util.Set;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** The enchantments on an item, or the ones an enchanted book holds. */
public record ItemEnchantments(Map<Enchantment, Integer> levels) {
    public static final ItemEnchantments EMPTY = new ItemEnchantments(Map.of());

    public static ItemEnchantments of(ItemStack stack) {
        return stack.isEnchanted() ? new ItemEnchantments(EnchantmentHelper.deserializeEnchantments(stack.getEnchantmentTags())) : EMPTY;
    }

    static ItemEnchantments stored(ItemStack stack) {
        return stack.getItem() instanceof EnchantedBookItem ? new ItemEnchantments(EnchantmentHelper.deserializeEnchantments(EnchantedBookItem.getEnchantments(stack))) : null;
    }

    public boolean isEmpty() { return levels.isEmpty(); }
    public int size() { return levels.size(); }
    public Set<Map.Entry<Enchantment, Integer>> entrySet() { return levels.entrySet(); }
}
