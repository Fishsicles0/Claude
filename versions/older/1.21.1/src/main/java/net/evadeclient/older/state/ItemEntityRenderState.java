package net.evadeclient.older.state;

import net.minecraft.world.item.ItemStack;

public class ItemEntityRenderState extends EntityRenderState {
    public ItemStack item = ItemStack.EMPTY;
    public float bobOffset;
    public int count, seed;
}
