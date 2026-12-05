package net.evadeclient.mixin;

import net.evadeclient.gui.kit.Button;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Plain vanilla buttons ({@code ButtonWidget.builder}) on Evade's own screens are painted as kit Secondary buttons
 * with the smooth font, instead of grey stone with pixel text. Vanilla screens and the Classic theme keep vanilla's
 * look. Only the painting changes: size, focus, narration and clicks are vanilla's.
 */
@Mixin(net.minecraft.client.gui.components.Button.Plain.class)
public abstract class ButtonWidgetKitMixin extends net.minecraft.client.gui.components.Button {
    protected ButtonWidgetKitMixin(int x, int y, int w, int h, net.minecraft.network.chat.Component message, OnPress onPress, CreateNarration narration) {
        super(x, y, w, h, message, onPress, narration);
    }

    @Inject(method = "renderContents", at = @At("HEAD"), cancellable = true)
    private void evade$kitButton(GuiGraphics context, int mouseX, int mouseY, float deltaTicks, CallbackInfo ci) {
        if (!Button.evadeScreen()) return;
        Button.vanilla(context, getX(), getY(), getWidth(), getHeight(), getMessage().getString(), active, isHoveredOrFocused(), alpha);
        ci.cancel();
    }
}
