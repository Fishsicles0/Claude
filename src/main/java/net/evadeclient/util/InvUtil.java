package net.evadeclient.util;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Read-only inventory helpers for HUD readouts. */
public final class InvUtil {
    private static final Minecraft mc = Minecraft.getInstance();

    private InvUtil() {}

    /** Total count of matching items in the main inventory, hotbar and offhand. */
    public static int count(Predicate<ItemStack> p) {
        if (mc.player == null) return 0;
        Inventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (p.test(s)) n += s.getCount();
        }
        ItemStack off = mc.player.getOffhandItem();
        if (p.test(off)) n += off.getCount();
        return n;
    }
}
