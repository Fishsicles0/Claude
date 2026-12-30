package net.evadeclient.older.data;

import java.util.function.Function;
import net.minecraft.world.item.ItemStack;

/** One kind of item data; this version keeps it all in the item's NBT, so each kind knows how to read its own. */
public record DataComponentType<T>(Function<ItemStack, T> read) {}
