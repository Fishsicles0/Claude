package net.evadeclient.older;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Draws a player in other armour than they wear. The game reads it from the player itself on this version, so the
 * inventory's lists show the other pieces for the length of that one picture (no sound, no packet) and are put back.
 */
public final class Dressed {
    private Dressed() {}

    /** {@code armour}: helmet, chestplate, leggings, boots. */
    public static void draw(LivingEntity who, ItemStack[] armour, ItemStack hand, Runnable picture) {
        if (!(who instanceof Player p)) { picture.run(); return; }
        Inventory inv = p.getInventory();
        List<ItemStack> worn = List.copyOf(inv.armor);
        int slot = inv.selected;
        ItemStack held = inv.items.get(slot), other = inv.offhand.get(0);
        try {
            for (int i = 0; i < 4; i++) inv.armor.set(3 - i, armour[i]);
            inv.items.set(slot, hand);
            inv.offhand.set(0, ItemStack.EMPTY);
            picture.run();
        } finally {
            for (int i = 0; i < 4; i++) inv.armor.set(i, worn.get(i));
            inv.items.set(slot, held);
            inv.offhand.set(0, other);
        }
    }
}
