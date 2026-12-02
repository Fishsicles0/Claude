package net.evadeclient.mixin;

import net.evadeclient.module.mods.AutoClicker;
import net.evadeclient.util.Guard;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Auto Clicker: adds its clicks to the Attack / Use key bindings right before the game reads them each tick, so
 * vanilla handles every click exactly as a real one (see {@link AutoClicker}).
 */
@Mixin(MinecraftClient.class)
public abstract class AutoClickerInputMixin {
    @Inject(method = "handleInputEvents", at = @At("HEAD"))
    private void evade$autoClick(CallbackInfo ci) {
        Guard.run(AutoClicker.class, "auto click", AutoClicker::beforeInput);
    }
}
