package net.evadeclient.mixin;

import net.evadeclient.module.mods.ToggleSprint;
import net.evadeclient.util.Guard;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 
 * Toggle Sprint: once the game has read the movement keys for this tick, a toggled sneak counts as held, exactly as if
 * the key were down (the sprint key: ToggleSprintKeyMixin). The key bindings themselves are never pressed.
  */
@Mixin(KeyboardInput.class)
public abstract class ToggleSprintInputMixin extends Input {
    @Inject(method = "tick", at = @At("TAIL"))
    private void evade$toggleSneak(CallbackInfo ci) {
        Guard.run(ToggleSprint.class, "input", () -> this.shiftKeyDown = ToggleSprint.sneakInput(this.shiftKeyDown));
    }
}
