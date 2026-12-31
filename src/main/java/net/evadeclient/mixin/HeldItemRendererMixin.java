package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.ItemView;
import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow protected abstract void applyItemArmAttackTransform(PoseStack matrices, HumanoidArm arm, float swingProgress);

    private static final String RENDER_FIRST_PERSON =
            "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V";

    /**
     * Applied right after vanilla's own push, so each only moves this hand's item (the main and off hand share the
     * matrix stack) and is undone by vanilla's pop.
     * <ul>
     *   <li>1.7 item position: hold items a little lower, like older versions. Maps keep their own position: they're
     *       drawn big and centred, and lowering them hides the bottom of the map.</li>
     *   <li>Pack Tweaks Low Shield: a shield (either hand, idle or blocking) sits lower, so it covers less of the view.</li>
     * </ul>
     */
    @Inject(method = RENDER_FIRST_PERSON, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 0, shift = At.Shift.AFTER))
    private void evade$oldPosition(AbstractClientPlayer player, float tickDelta, float pitch, InteractionHand hand, float swingProgress,
                                   ItemStack item, float equipProgress, PoseStack matrices, SubmitNodeCollector queue, int light,
                                   CallbackInfo ci) {
        OldAnimations o = OldAnimations.active();
        if (o != null && o.oldPosition.get() && !item.isEmpty() && !item.has(DataComponents.MAP_ID))
            matrices.translate(0, -o.lower.getFloat(), 0);
        PackTweaks pt = PackTweaks.active();
        if (pt != null && pt.lowShield.get() && item.getItem() instanceof ShieldItem)
            matrices.translate(0, -pt.shieldLower.getFloat(), 0);
        ItemView iv = ItemView.active();
        if (iv != null && !item.has(DataComponents.MAP_ID)) iv.applyOffset(matrices, hand, evade$rightArm(player, hand));
    }

    private static boolean evade$rightArm(AbstractClientPlayer player, InteractionHand hand) {
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        return arm == HumanoidArm.RIGHT;
    }

    /**
     * Skips a hand's item before anything is pushed: Item View's Shield (Hide / Hide When Idle), and the off-hand shield
     * while 1.7 Sword Block draws the sword blocking instead. Drawing only; the shield still blocks.
     */
    @Inject(method = RENDER_FIRST_PERSON, at = @At("HEAD"), cancellable = true)
    private void evade$hideHand(AbstractClientPlayer player, float tickDelta, float pitch, InteractionHand hand, float swingProgress,
                                ItemStack item, float equipProgress, PoseStack matrices, SubmitNodeCollector queue, int light,
                                CallbackInfo ci) {
        if (item.isEmpty() || !(player instanceof LocalPlayer cp)) return;
        ItemView iv = ItemView.active();
        if (iv != null && iv.hides(cp, hand, item)) { ci.cancel(); return; }
        if (hand == InteractionHand.OFF_HAND && item.getItem() instanceof ShieldItem && OldAnimations.swordBlocking(cp)) ci.cancel();
    }

    /** Item View Equip Animation off: held items never dip (switching items or after an attack). Drawing only. */
    @ModifyVariable(method = RENDER_FIRST_PERSON, at = @At("HEAD"), argsOnly = true, ordinal = 3)
    private float evade$noEquipDip(float equipProgress) {
        ItemView iv = ItemView.active();
        return iv != null && !iv.equipAnimation.get() ? 0f : equipProgress;
    }

    /** Item View Swing Speed: the first-person swing drawn on its own clock; the game's swing is left alone. */
    @ModifyExpressionValue(method = "renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getAttackAnim(F)F"))
    private float evade$visualSwing(float real) {
        real = net.evadeclient.util.InputDelay.swing(real);
        ItemView iv = ItemView.active();
        LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        if (iv == null || player == null) return real;
        return iv.visualSwing(real, ((LivingEntitySwingInvoker) player).evade$swingDuration());
    }

    /**
     * Right before the item is drawn (after every pose and swing transform; vanilla's pop undoes all of it): the 1.7
     * sword-block, rod and bow poses, Item View's rotation and size, then Pack Tweaks Off-Hand Totem Size % (a totem
     * in the off hand drawn smaller, scaled around the hand).
     */
    @Inject(method = RENDER_FIRST_PERSON, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
    private void evade$smallOffhandTotem(AbstractClientPlayer player, float tickDelta, float pitch, InteractionHand hand, float swingProgress,
                                         ItemStack item, float equipProgress, PoseStack matrices, SubmitNodeCollector queue, int light,
                                         CallbackInfo ci) {
        boolean right = evade$rightArm(player, hand);
        net.evadeclient.module.visuals.OldPoses.apply(matrices, player, hand, item, right, tickDelta);
        ItemView iv = ItemView.active();
        if (iv != null) iv.applyItemTransform(matrices, hand, right);
        if (hand != InteractionHand.OFF_HAND || !item.is(Items.TOTEM_OF_UNDYING)) return;
        PackTweaks pt = PackTweaks.active();
        if (pt == null) return;
        float k = pt.offhandTotem.getFloat() / 100f;
        if (k < 0.999f) matrices.scale(k, k, k);
    }

    /**
     * 1.7 swing while eating/drinking: the swing's rotations on top of the eat/drink pose. In 1.7 they came after the
     * hand's equip offset; vanilla applies that offset right after this call, so the swing is wrapped in the same
     * offset and its inverse (equip, swing, un-equip, then vanilla's equip) to pivot around the hand, not the camera.
     */
    @WrapOperation(method = RENDER_FIRST_PERSON, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyEatTransform(Lcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/world/entity/HumanoidArm;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;)V"))
    private void evade$swingWhileEating(ItemInHandRenderer self, PoseStack matrices, float tickDelta, HumanoidArm arm, ItemStack stack, Player p, Operation<Void> original,
                                        AbstractClientPlayer player, float td, float pitch, InteractionHand hand, float swingProgress,
                                        ItemStack item, float equipProgress, PoseStack m2, SubmitNodeCollector queue, int light) {
        original.call(self, matrices, tickDelta, arm, stack, p);
        OldAnimations o = OldAnimations.active();
        if (o == null || !o.swingWhileUsing.get() || swingProgress <= 0) return;
        // Same numbers as HeldItemRenderer.applyEquipOffset.
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float x = side * 0.56f, y = -0.52f + equipProgress * -0.6f, z = -0.72f;
        matrices.translate(x, y, z);
        applyItemArmAttackTransform(matrices, arm, swingProgress);
        matrices.translate(-x, -y, -z);
    }
}
