package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.ItemView;
import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person hands and items (26.x: drawn from a render state by FirstPersonHandsAndItemsRenderer). The same
 * features as on 1.21: 1.7 item position, Low Shield, Item View offsets, hiding, no equip dip, swing speed, the 1.7
 * poses, off-hand totem size and swinging while eating. The first-person player is always the local one.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow protected abstract void applyItemArmAttackTransform(PoseStack poseStack, HumanoidArm arm, float attackValue);

    private static final String ARM_WITH_ITEM =
            "submitArmWithItem(Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/level/FirstPersonHandsAndItemsRenderState;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V";
    private static final String ITEM_SUBMIT =
            "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V";

    /** Zoom Hide Hand: no first-person item or arm while zoomed. */
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void evade$zoomHideHand(CallbackInfo ci) {
        if (net.evadeclient.EvadeClient.modules == null) return;
        var zoom = net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
        if (zoom != null && zoom.hidesHand()) ci.cancel();
    }

    @Inject(method = ARM_WITH_ITEM, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 0, shift = At.Shift.AFTER))
    private void evade$oldPosition(PlayerRenderState ps, FirstPersonHandsAndItemsRenderState st, float partialTicks, float xRot,
                                   InteractionHand hand, float attack, ItemStack item, float inverseArmHeight, PoseStack matrices,
                                   SubmitNodeCollector queue, int light, CallbackInfo ci) {
        OldAnimations o = OldAnimations.active();
        if (o != null && o.oldPosition.get() && !item.isEmpty() && !item.has(DataComponents.MAP_ID))
            matrices.translate(0, -o.lower.getFloat(), 0);
        PackTweaks pt = PackTweaks.active();
        if (pt != null && pt.lowShield.get() && item.getItem() instanceof ShieldItem)
            matrices.translate(0, -pt.shieldLower.getFloat(), 0);
        ItemView iv = ItemView.active();
        if (iv != null && !item.has(DataComponents.MAP_ID)) iv.applyOffset(matrices, hand, evade$rightArm(hand));
    }

    private static boolean evade$rightArm(InteractionHand hand) {
        LocalPlayer p = Minecraft.getInstance().player;
        HumanoidArm main = p == null ? HumanoidArm.RIGHT : p.getMainArm();
        return (hand == InteractionHand.MAIN_HAND ? main : main.getOpposite()) == HumanoidArm.RIGHT;
    }

    @Inject(method = ARM_WITH_ITEM, at = @At("HEAD"), cancellable = true)
    private void evade$hideHand(PlayerRenderState ps, FirstPersonHandsAndItemsRenderState st, float partialTicks, float xRot,
                                InteractionHand hand, float attack, ItemStack item, float inverseArmHeight, PoseStack matrices,
                                SubmitNodeCollector queue, int light, CallbackInfo ci) {
        if (item.isEmpty() || !(Minecraft.getInstance().player instanceof LocalPlayer cp)) return;
        ItemView iv = ItemView.active();
        if (iv != null && iv.hides(cp, hand, item)) { ci.cancel(); return; }
        if (hand == InteractionHand.OFF_HAND && item.getItem() instanceof ShieldItem && OldAnimations.swordBlocking(cp)) ci.cancel();
    }

    /** Item View Equip Animation off: held items never dip. Floats in order: partialTicks, xRot, attack, inverseArmHeight. */
    @ModifyVariable(method = ARM_WITH_ITEM, at = @At("HEAD"), argsOnly = true, ordinal = 3)
    private float evade$noEquipDip(float inverseArmHeight) {
        ItemView iv = ItemView.active();
        return iv != null && !iv.equipAnimation.get() ? 0f : inverseArmHeight;
    }

    /** Item View Swing Speed: the first-person swing drawn on its own clock. */
    @ModifyExpressionValue(method = "submitHandsWithItems", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;swingAnimation:F"))
    private float evade$visualSwing(float real) {
        real = net.evadeclient.util.InputDelay.swing(real);
        ItemView iv = ItemView.active();
        LocalPlayer player = Minecraft.getInstance().player;
        if (iv == null || player == null) return real;
        var swing = player.getCurrentSwing();
        int duration = swing != null ? swing.durationTicks()
                : ((LivingEntitySwingInvoker) player).evade$swingDuration(net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        return iv.visualSwing(real, duration);
    }

    @Inject(method = ARM_WITH_ITEM, at = @At(value = "INVOKE", target = ITEM_SUBMIT))
    private void evade$smallOffhandTotem(PlayerRenderState ps, FirstPersonHandsAndItemsRenderState st, float partialTicks, float xRot,
                                         InteractionHand hand, float attack, ItemStack item, float inverseArmHeight, PoseStack matrices,
                                         SubmitNodeCollector queue, int light, CallbackInfo ci) {
        boolean right = evade$rightArm(hand);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) net.evadeclient.module.visuals.OldPoses.apply(matrices, player, hand, item, right, partialTicks);
        ItemView iv = ItemView.active();
        if (iv != null) iv.applyItemTransform(matrices, hand, right);
        if (hand != InteractionHand.OFF_HAND || !item.is(Items.TOTEM_OF_UNDYING)) return;
        PackTweaks pt = PackTweaks.active();
        if (pt == null) return;
        float k = pt.offhandTotem.getFloat() / 100f;
        if (k < 0.999f) matrices.scale(k, k, k);
    }

    /** 1.7 swing while eating/drinking (see the 1.21 version for the why of the equip offset wrap). */
    @WrapOperation(method = ARM_WITH_ITEM, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;applyEatTransform(Lcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/world/entity/HumanoidArm;FI)V"))
    private void evade$swingWhileEating(FirstPersonHandsAndItemsRenderer self, PoseStack matrices, float tickDelta, HumanoidArm arm,
                                        float remaining, int duration, Operation<Void> original,
                                        PlayerRenderState ps, FirstPersonHandsAndItemsRenderState st, float partialTicks, float xRot,
                                        InteractionHand hand, float attack, ItemStack item, float inverseArmHeight, PoseStack m2,
                                        SubmitNodeCollector queue, int light) {
        original.call(self, matrices, tickDelta, arm, remaining, duration);
        OldAnimations o = OldAnimations.active();
        if (o == null || !o.swingWhileUsing.get() || attack <= 0) return;
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float x = side * 0.56f, y = -0.52f + inverseArmHeight * -0.6f, z = -0.72f;
        matrices.translate(x, y, z);
        applyItemArmAttackTransform(matrices, arm, attack);
        matrices.translate(-x, -y, -z);
    }
}
