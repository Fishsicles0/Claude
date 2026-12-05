package net.evadeclient.util;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;

/** Small shared item helper (kept for the HUD's weapon/cooldown readouts). */
public final class Targets {
    private Targets() {}

    public static boolean isWeapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.getItem() instanceof MaceItem
                || s.getItem() instanceof TridentItem || s.is(ItemTags.SPEARS);
    }
}
