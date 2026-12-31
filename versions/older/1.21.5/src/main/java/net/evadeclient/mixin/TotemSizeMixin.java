package net.evadeclient.mixin;

import net.evadeclient.module.visuals.NoRender;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NoRender Totem Size %: shrinks the totem pop in place along its flight (this version draws it with the HUD). */
@Mixin(GameRenderer.class)
public abstract class TotemSizeMixin {
    @Inject(method = "renderItemActivationAnimation", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V", shift = At.Shift.AFTER))
    private void evade$totemSize(GuiGraphics ctx, float tickProgress, CallbackInfo ci) {
        float k = NoRender.totemScale();
        if (k < 0.999f) ctx.pose().scale(k, k, k);
    }
}
