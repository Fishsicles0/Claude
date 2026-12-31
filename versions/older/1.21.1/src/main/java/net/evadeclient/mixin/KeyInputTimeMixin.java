package net.evadeclient.mixin;

import net.evadeclient.older.FrameLimit;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When a key was last pressed (Performance's cap while you are away). */
@Mixin(KeyboardHandler.class)
public abstract class KeyInputTimeMixin {
    @Inject(method = {"keyPress", "charTyped"}, at = @At("HEAD"))
    private void evade$used(CallbackInfo ci) { FrameLimit.used(); }
}
