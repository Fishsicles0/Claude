package net.evadeclient.mixin;

import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.renderer.entity.FishingHookRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Pack Tweaks Fishing Line Color: the colour each fishing line segment is drawn in (vanilla: black). */
@Mixin(FishingHookRenderer.class)
public abstract class FishingLineMixin {
    @ModifyArg(method = "stringVertex", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setColor(I)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private static int evade$lineColor(int color) {
        return PackTweaks.fishingLineColor(color);
    }
}
