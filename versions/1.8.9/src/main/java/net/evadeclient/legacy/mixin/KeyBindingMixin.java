package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyBinding.class)
public class KeyBindingMixin {
    @Inject(method = "onKeyPressed", at = @At("HEAD"))
    private static void evade$pressed(int code, CallbackInfo ci) {
        if (MinecraftClient.getInstance().currentScreen == null) Evade.pressed(code);
    }
}
