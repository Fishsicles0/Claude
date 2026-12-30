package net.evadeclient.mixin;

import net.evadeclient.gui.kit.Button;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Plain vanilla buttons on Evade's own screens are painted as kit Secondary buttons with the smooth font, instead of
 * grey stone with pixel text. Vanilla screens and the Classic theme keep vanilla's look. Only the painting changes:
 * size, focus, narration and clicks are vanilla's.
 */
@Mixin(AbstractButton.class)
public abstract class ButtonWidgetKitMixin extends AbstractWidget {
    protected ButtonWidgetKitMixin(int x, int y, int w, int h, net.minecraft.network.chat.Component message) {
        super(x, y, w, h, message);
    }

    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void evade$kitButton(GuiGraphics context, int mouseX, int mouseY, float deltaTicks, CallbackInfo ci) {
        if ((Class<?>) getClass() != net.minecraft.client.gui.components.Button.class || !Button.evadeScreen()) return;
        Button.vanilla(context, getX(), getY(), getWidth(), getHeight(), getMessage().getString(), active, isHoveredOrFocused(), alpha);
        ci.cancel();
    }
}
