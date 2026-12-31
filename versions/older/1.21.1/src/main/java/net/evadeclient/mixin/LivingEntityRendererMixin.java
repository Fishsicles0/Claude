package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.evadeclient.module.visuals.HitColor;
import net.evadeclient.older.DrawnMob;
import net.evadeclient.older.state.HumanoidRenderState;
import net.evadeclient.older.state.LivingEntityRenderState;
import net.evadeclient.older.state.States;
import net.evadeclient.util.FarDetail;
import net.evadeclient.util.Guard;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.Deadmau5EarsLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.ParrotOnShoulderLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.SpinAttackEffectLayer;
import net.minecraft.client.renderer.entity.layers.StuckInBodyLayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What each mob is drawn from this frame ({@link DrawnMob}), Hit Color's choice of overlay texel for hurt and dying
 * ones, Far Mob Details, and the pose Paper Doll asks for.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Unique private static final String RENDER = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @Inject(method = RENDER, at = @At("HEAD"))
    private void evade$begin(LivingEntity who, float yaw, float tick, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (DrawnMob.of(who) == null) DrawnMob.now = States.of(who, tick); // a player's is made a moment earlier
        DrawnMob.resetRoot();
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void evade$end(LivingEntity who, float yaw, float tick, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        DrawnMob.now = null;
        DrawnMob.resetRoot();
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V"))
    private void evade$pose(EntityModel<?> model, Entity who, float walk, float speed, float age, float yRot, float xRot, Operation<Void> original,
                            @Local(argsOnly = true) PoseStack pose) {
        LivingEntityRenderState s = DrawnMob.posed;
        if (s == null || s.entity != who) {
            original.call(model, who, walk, speed, age, yRot, xRot);
        } else {
            if (model instanceof HumanoidModel<?> h && s instanceof HumanoidRenderState hs) {
                h.attackTime = hs.attackTime;
                h.crouching = hs.isCrouching;
                h.swimAmount = hs.swimAmount;
                if (!hs.isUsingItem && who instanceof LivingEntity l && l.isUsingItem()) {
                    h.rightArmPose = evade$holding(l, HumanoidArm.RIGHT);
                    h.leftArmPose = evade$holding(l, HumanoidArm.LEFT);
                }
            }
            original.call(model, who, s.walkAnimationSpeed == 0f ? 0f : walk, s.walkAnimationSpeed == 0f ? 0f : speed, age, s.yRot, s.xRot);
        }
        DrawnMob.ROOT.translateAndRotate(pose);
    }

    @Unique
    private static HumanoidModel.ArmPose evade$holding(LivingEntity who, HumanoidArm arm) {
        return (who.getMainArm() == arm ? who.getMainHandItem() : who.getOffhandItem()).isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V"))
    private void evade$turn(LivingEntityRenderer<?, ?> self, LivingEntity who, PoseStack pose, float age, float body, float tick, float scale, Operation<Void> original) {
        LivingEntityRenderState s = DrawnMob.posed;
        if (s == null || s.entity != who) original.call(self, who, pose, age, body, tick, scale);
        else if (s.pose == Pose.STANDING && s.walkAnimationSpeed == 0f) pose.mulPose(Axis.YP.rotationDegrees(180f - s.bodyRot));
        else original.call(self, who, pose, age, s.bodyRot, tick, scale);
    }

    /** Runs for every living entity and feature layer each frame: a return-value hook, so nothing is allocated. */
    @ModifyReturnValue(method = "getOverlayCoords(Lnet/minecraft/world/entity/LivingEntity;F)I", at = @At("RETURN"))
    private static int evade$hitColorOverlay(int original, LivingEntity who, float whiteOverlayProgress) {
        LivingEntityRenderState s = DrawnMob.of(who);
        if (s == null || !s.hasRedOverlay) return original;
        try {
            int uv = HitColor.overlay(s, whiteOverlayProgress);
            return uv == -1 ? original : uv;
        } catch (Exception e) {
            Guard.failed(HitColor.class, "overlay", e);
            return original;
        }
    }

    /**
     * Performance "Far Mob Details": far mobs and armor stands skip their small extras (armor, held items, worn heads,
     * elytra, stuck arrows and stingers). Their body, eyes, wool, clothing and the rest are still drawn.
     */
    @WrapOperation(method = RENDER, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void evade$farDetail(RenderLayer<?, ?> layer, PoseStack pose, MultiBufferSource buffers, int light, Entity who, float walk, float speed,
                                 float tick, float age, float yRot, float xRot, Operation<Void> original) {
        LivingEntityRenderState s = DrawnMob.of(who);
        if (s != null && FarDetail.skip(layer, s)) return;
        if (s != null && layer instanceof net.minecraft.client.renderer.entity.layers.ElytraLayer
                && net.evadeclient.cosmetics.CosmeticsEngine.drawsElytra(s)) return;   // the wings carry your cape's art
        if (s != null && s.evade$bodyOnly() && (layer instanceof ItemInHandLayer || layer instanceof CustomHeadLayer || layer instanceof ParrotOnShoulderLayer
                || layer instanceof Deadmau5EarsLayer || layer instanceof StuckInBodyLayer || layer instanceof SpinAttackEffectLayer)) return;   // First-Person Body
        original.call(layer, pose, buffers, light, who, walk, speed, tick, age, yRot, xRot);
    }
}
