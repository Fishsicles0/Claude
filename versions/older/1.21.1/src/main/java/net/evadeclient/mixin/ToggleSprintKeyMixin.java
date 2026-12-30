package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.mods.ToggleSprint;
import net.evadeclient.util.Guard;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Toggle Sprint: the game asks the sprint key itself on this version (see ToggleSprintInputMixin for the rest). */
@Mixin(LocalPlayer.class)
public abstract class ToggleSprintKeyMixin {
    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean evade$sprintHeld(boolean down) {
        return Guard.get(ToggleSprint.class, "input", () -> ToggleSprint.sprintInput(down), down);
    }
}
