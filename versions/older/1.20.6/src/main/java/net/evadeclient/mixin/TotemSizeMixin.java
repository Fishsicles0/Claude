package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.NoRender;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** NoRender Totem Size %: shrinks the totem pop in place along its flight. */
@Mixin(GameRenderer.class)
public abstract class TotemSizeMixin {
    @WrapOperation(method = "renderItemActivationAnimation", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
    private void evade$totemSize(PoseStack pose, float x, float y, float z, Operation<Void> original) {
        float k = Math.min(1f, NoRender.totemScale());
        original.call(pose, x * k, y * k, z * k);
    }
}
