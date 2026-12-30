package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.evadeclient.gui.kit.Button;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The background of other vanilla pressable widgets (cycling buttons, icon buttons) on Evade's own screens: the kit
 * Secondary surface instead of grey stone. Their labels stay vanilla's. Vanilla screens and Classic are unchanged.
 */
@Mixin(AbstractButton.class)
public abstract class PressableWidgetKitMixin {
    @WrapOperation(method = "renderWidget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/ResourceLocation;IIIII)V"))
    private void evade$kitBackground(GuiGraphics context, RenderPipeline pipeline, ResourceLocation sprite, int x, int y, int w, int h, int color,
                                     Operation<Void> original) {
        if (!Button.evadeScreen()) {
            original.call(context, pipeline, sprite, x, y, w, h, color);
            return;
        }
        AbstractButton self = (AbstractButton) (Object) this;
        Button.vanilla(context, x, y, w, h, null, self.active, self.isHoveredOrFocused(), ((ClickableWidgetAlphaAccessor) self).evade$alpha());
    }
}
