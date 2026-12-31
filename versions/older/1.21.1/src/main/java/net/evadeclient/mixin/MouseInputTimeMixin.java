package net.evadeclient.mixin;

import net.evadeclient.older.FrameLimit;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When the mouse was last used (Performance's cap while you are away). */
@Mixin(MouseHandler.class)
public abstract class MouseInputTimeMixin {
    @Inject(method = {"onMove", "onPress", "onScroll"}, at = @At("HEAD"))
    private void evade$used(CallbackInfo ci) { FrameLimit.used(); }
}
