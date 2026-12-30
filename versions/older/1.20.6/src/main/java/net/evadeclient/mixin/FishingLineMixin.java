package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.renderer.entity.FishingHookRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Pack Tweaks: the colour of the fishing line. */
@Mixin(FishingHookRenderer.class)
public abstract class FishingLineMixin {
    @WrapOperation(method = "stringVertex", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;color(IIII)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private static VertexConsumer evade$lineColor(VertexConsumer v, int r, int g, int b, int a, Operation<VertexConsumer> original) {
        int c = PackTweaks.fishingLineColor(a << 24 | r << 16 | g << 8 | b);
        return original.call(v, c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24);
    }
}
