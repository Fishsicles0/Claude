package net.evadeclient.older;

import net.minecraft.network.chat.MutableComponent;

/** How a score's number is written; servers can't choose it in this version. */
public interface NumberFormat { MutableComponent format(int number); }
