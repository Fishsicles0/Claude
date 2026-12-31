package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.util.TooltipScroll;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Better Tooltips: a tooltip taller than the screen starts at its top and scrolls ({@link TooltipScroll}). */
@Mixin(GuiGraphics.class)
public abstract class TooltipScrollMixin {
    //#if MC26
    //$$ @WrapOperation(method = "tooltip", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
    //#else
    @WrapOperation(method = "renderTooltip", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
    //#endif
    private Vector2ic evade$scrollLongTooltip(ClientTooltipPositioner positioner, int screenW, int screenH, int x, int y, int w, int h, Operation<Vector2ic> original) {
        return TooltipScroll.place(original.call(positioner, screenW, screenH, x, y, w, h), screenH, w, h);
    }
}
