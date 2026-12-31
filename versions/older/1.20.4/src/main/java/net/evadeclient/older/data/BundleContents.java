package net.evadeclient.older.data;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

/** What a bundle holds. */
public record BundleContents(List<ItemStack> items) {
    public static final BundleContents EMPTY = new BundleContents(List.of());

    static BundleContents read(ListTag items) {
        return new BundleContents(IntStream.range(0, items.size()).mapToObj(i -> ItemStack.of(items.getCompound(i))).toList());
    }
}
