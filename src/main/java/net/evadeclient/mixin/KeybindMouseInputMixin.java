package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.setting.KeySetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the middle and side mouse buttons toggle modules, like keys do (see {@link KeybindInputMixin}).
 * Left and right click are never used for binds. Nothing is cancelled.
 */
@Mixin(MouseHandler.class)
public abstract class KeybindMouseInputMixin {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void evade$queueBind(long window, MouseButtonInfo input, int action, CallbackInfo ci) {
        if (action != InputConstants.PRESS || EvadeClient.modules == null) return;
        int button = input.button();
        if (button < KeySetting.FIRST_MOUSE_BUTTON || button > KeySetting.LAST_MOUSE_BUTTON) return;
        Minecraft mc = Minecraft.getInstance();
        if (window != mc.getWindow().handle() || mc.screen != null || mc.getOverlay() != null) return;
        if (mc.options.keyDebugModifier.isDown()) return;
        EvadeClient.modules.queueBindPress(KeySetting.mouseCode(button));
    }
}
