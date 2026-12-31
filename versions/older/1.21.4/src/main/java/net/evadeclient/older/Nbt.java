package net.evadeclient.older;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** The saved-data getters of 1.21.5 and newer: a missing entry, or one of another kind, reads as empty or as the given value. */
public final class Nbt {
    private Nbt() {}

    public static int intOr(CompoundTag t, String key, int or) { return t.contains(key, Tag.TAG_ANY_NUMERIC) ? t.getInt(key) : or; }
    public static int intOr(ListTag t, int i, int or) { return i < t.size() && t.getElementType() == Tag.TAG_INT ? t.getInt(i) : or; }
    public static ListTag list(CompoundTag t, String key) { return t.get(key) instanceof ListTag l ? l : new ListTag(); }
    public static ListTag list(ListTag t, int i) { return t.getList(i); }
    public static byte[] bytes(CompoundTag t, String key) { return t.contains(key, Tag.TAG_BYTE_ARRAY) ? t.getByteArray(key) : null; }
    public static int[] ints(CompoundTag t, String key) { return t.contains(key, Tag.TAG_INT_ARRAY) ? t.getIntArray(key) : null; }
}
