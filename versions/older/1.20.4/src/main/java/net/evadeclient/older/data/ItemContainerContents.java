package net.evadeclient.older.data;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

/** What a container item (a shulker box) holds, by slot. */
public final class ItemContainerContents {
    public static final ItemContainerContents EMPTY = new ItemContainerContents(List.of());
    private final List<ItemStack> slots;

    private ItemContainerContents(List<ItemStack> slots) { this.slots = slots; }

    static ItemContainerContents read(ListTag items) {
        int size = 0;
        for (int i = 0; i < items.size(); i++) size = Math.max(size, (items.getCompound(i).getByte("Slot") & 255) + 1);
        NonNullList<ItemStack> slots = NonNullList.withSize(size, ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag t = items.getCompound(i);
            slots.set(t.getByte("Slot") & 255, ItemStack.of(t));
        }
        return new ItemContainerContents(slots);
    }

    public static ItemContainerContents fromItems(List<ItemStack> stacks) {
        return new ItemContainerContents(stacks.stream().map(ItemStack::copy).toList());
    }

    public Stream<ItemStack> stream() { return slots.stream().map(ItemStack::copy); }

    public Stream<ItemStack> nonEmptyStream() { return slots.stream().filter(s -> !s.isEmpty()).map(ItemStack::copy); }

    public Iterable<ItemStack> nonEmptyItems() { return slots.stream().filter(s -> !s.isEmpty()).toList(); }

    public void copyInto(NonNullList<ItemStack> to) {
        for (int i = 0; i < to.size(); i++) to.set(i, i < slots.size() ? slots.get(i).copy() : ItemStack.EMPTY);
    }
}
