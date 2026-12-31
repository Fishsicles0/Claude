package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.older.DrawnMob;
import net.evadeclient.older.state.PlayerRenderState;
import net.evadeclient.util.Guard;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7 Animations "Red Armour": worn armour gets the same red hurt overlay as the body under it while the wearer is
 * hurt. It reads only the hurt flash vanilla already shows on the body, so nothing new is revealed. And Cosmetics: a worn
 * outfit is the armour you see, so the pieces under it are left out.
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class RedArmorMixin {
    @ModifyArg(method = "renderModel", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/HumanoidModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private int evade$redArmor(int overlay) { return evade$hurt(overlay); }

    @ModifyArg(method = "renderTrim", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/HumanoidModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private int evade$redTrim(int overlay) { return evade$hurt(overlay); }

    @Unique
    private static int evade$hurt(int overlay) {
        return Guard.getInt(OldAnimations.class, "red armor", () -> {
            if (DrawnMob.now == null || !DrawnMob.now.hasRedOverlay) return overlay;
            if (OldAnimations.with(o -> o.redArmor) == null) return overlay;
            return OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(true));
        }, overlay);
    }

    @WrapOperation(method = "renderArmorPiece", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack evade$shownArmour(LivingEntity who, EquipmentSlot slot, Operation<ItemStack> original) {
        if (!(DrawnMob.of(who) instanceof PlayerRenderState s)) return original.call(who, slot);
        return switch (slot) {
            case HEAD -> s.headEquipment;
            case CHEST -> s.chestEquipment;
            case LEGS -> s.legsEquipment;
            case FEET -> s.feetEquipment;
            default -> original.call(who, slot);
        };
    }

    /** First-Person Body: a chestplate without its arms. */
    @Inject(method = "setPartVisibility", at = @At("TAIL"))
    private void evade$bodyOnly(HumanoidModel<?> model, EquipmentSlot slot, CallbackInfo ci) {
        if (DrawnMob.now != null && DrawnMob.now.evade$bodyOnly())
            model.head.visible = model.hat.visible = model.rightArm.visible = model.leftArm.visible = false;
    }
}
