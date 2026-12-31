package net.evadeclient.older.state;

import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

public class LivingEntityRenderState extends EntityRenderState {
    public float bodyRot, yRot, xRot, deathTime, walkAnimationPos, walkAnimationSpeed, scale = 1f;
    public boolean hasRedOverlay, appearsGlowing;
    public Pose pose = Pose.STANDING;
    public ItemStack headEquipment = ItemStack.EMPTY, chestEquipment = ItemStack.EMPTY, legsEquipment = ItemStack.EMPTY, feetEquipment = ItemStack.EMPTY;
}
