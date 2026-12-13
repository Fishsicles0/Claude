package net.evadeclient.mixin;

import net.evadeclient.module.mods.AutoClicker;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Auto Clicker: adds its clicks to the Attack / Use key bindings right before the game reads them each tick, so
 * vanilla handles every click exactly as a real one (see {@link AutoClicker}).
 */
@Mixin(Minecraft.class)
public abstract class AutoClickerInputMixin {
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void evade$autoClick(CallbackInfo ci) {
        Guard.run(AutoClicker.class, "auto click", AutoClicker::beforeInput);
    }

    /**
     * While it auto clicks left, the attack button counts as let go between clicks, as it is when you click by hand:
     * vanilla only keeps a swing-at-air lockout (and keeps mining) while the button is held down.
     */
    @ModifyArg(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;continueAttack(Z)V"))
    private boolean evade$releaseBetweenClicks(boolean breaking) {
        return breaking && !AutoClicker.clickingLeft();
    }
}
