package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds key presses to Evade's module keybinds as they happen, so a tap shorter than a game tick still toggles.
 * Only presses made in game (no screen open) count, and never while F3 is held (F3 + key are debug shortcuts).
 * Nothing is cancelled: the game sees every key as usual.
 */
@Mixin(KeyboardHandler.class)
public abstract class KeybindInputMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void evade$queueBind(long window, int action, KeyEvent input, CallbackInfo ci) {
        if (action != InputConstants.PRESS || EvadeClient.modules == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (window != mc.getWindow().handle() || mc.screen != null || mc.getOverlay() != null) return;
        if (mc.options.keyDebugModifier.isDown()) return;
        EvadeClient.modules.queueBindPress(input.key());
    }
}
