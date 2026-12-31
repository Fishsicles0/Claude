package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.gui.kit.Button;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Vanilla-type buttons on Evade's screens are drawn in Evade's style. */
@Mixin(AbstractButton.class)
public abstract class PressableWidgetKitMixin {
    @WrapOperation(method = "renderWidget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blitNineSliced(Lnet/minecraft/resources/ResourceLocation;IIIIIIIIII)V"))
    private void evade$kitBackground(GuiGraphics context, ResourceLocation sheet, int x, int y, int w, int h, int sideX, int sideY, int sw, int sh, int u, int v,
                                     Operation<Void> original) {
        if (!Button.evadeScreen()) {
            original.call(context, sheet, x, y, w, h, sideX, sideY, sw, sh, u, v);
            return;
        }
        AbstractButton self = (AbstractButton) (Object) this;
        Button.vanilla(context, x, y, w, h, null, self.active, self.isHoveredOrFocused(), ((ClickableWidgetAlphaAccessor) self).evade$alpha());
    }
}
