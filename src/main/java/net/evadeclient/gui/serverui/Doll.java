package net.evadeclient.gui.serverui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Your own player standing still in a set of armour you don't have yet, turned by {@code turn} degrees. */
final class Doll {
    private Doll() {}

    /** armour: helmet, chestplate, leggings, boots. The real player is never changed, only this picture of them. */
    static void draw(GuiGraphics ctx, int left, int top, int right, int bottom, float size, float turn, ItemStack[] armour, ItemStack hand) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity player = mc.player;
        if (player == null) return;
        // The model is drawn into its own picture on screen, outside the menu's matrix: map the box to screen pixels.
        Matrix3x2f m = new Matrix3x2f(ctx.pose());
        Vector2f a = m.transformPosition(new Vector2f(left, top)), b = m.transformPosition(new Vector2f(right, bottom));
        float k = (float) Math.sqrt(Math.abs(m.m00() * m.m11() - m.m01() * m.m10()));
        int x1 = Math.round(Math.min(a.x, b.x)), y1 = Math.round(Math.min(a.y, b.y)), x2 = Math.round(Math.max(a.x, b.x)), y2 = Math.round(Math.max(a.y, b.y));
        if (x2 - x1 < 2 || y2 - y1 < 2) return;
        EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, 1f);
        state.lightCoords = 0xF000F0;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (state instanceof HumanoidRenderState s) {
            s.bodyRot = 180f + turn;
            s.yRot = 0;
            s.xRot = 0;
            s.boundingBoxWidth /= s.scale;
            s.boundingBoxHeight = 1.8f;
            s.scale = 1f;
            s.pose = Pose.STANDING;
            s.walkAnimationSpeed = 0;
            s.walkAnimationPos = 0;
            s.hasRedOverlay = false;
            s.isCrouching = false;
            //#if MC26
            //$$ s.swingAnimation = 0;
            //#else
            s.attackTime = 0;
            //#endif
            s.isUsingItem = false;
            s.swimAmount = 0;
            s.isVisuallySwimming = false;
            s.isFallFlying = false;
            s.isPassenger = false;
            s.headEquipment = armour[0];
            s.chestEquipment = armour[1];
            s.legsEquipment = armour[2];
            s.feetEquipment = armour[3];
            s.mainArm = HumanoidArm.RIGHT;
            s.rightHandItemStack = hand;
            s.leftHandItemStack = ItemStack.EMPTY;
            mc.getItemModelResolver().updateForLiving(s.rightHandItemState, hand, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player);
            s.leftHandItemState.clear();
            s.rightArmPose = hand.isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
            s.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        }
        if (state instanceof AvatarRenderState p) {
            p.arrowCount = 0;
            p.stingerCount = 0;
            p.isSpectator = false;
        }
        ctx.submitEntityRenderState(state, size * k, new Vector3f(0, 0.96f, 0), new Quaternionf().rotateZ((float) Math.PI), null, x1, y1, x2, y2);
    }
}
