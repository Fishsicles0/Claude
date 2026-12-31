package net.evadeclient.older.data;

import java.util.List;
import net.minecraft.nbt.Tag;

/** The effects in a suspicious stew (only whether there are any is read). */
public record SuspiciousStewEffects(List<Tag> effects) {}
