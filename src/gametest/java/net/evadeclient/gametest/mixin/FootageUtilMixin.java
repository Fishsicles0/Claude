package net.evadeclient.gametest.mixin;

import net.evadeclient.gametest.FootageClock;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: the game's own animations (enchant glint, skies) step by film time, only while a film frame is drawn. */
@Mixin(Util.class)
public abstract class FootageUtilMixin {
    @Inject(method = "getMillis", at = @At("HEAD"), cancellable = true)
    private static void evade$filmMillis(CallbackInfoReturnable<Long> cir) {
        if (FootageClock.drawing && Thread.currentThread() == FootageClock.thread) cir.setReturnValue(FootageClock.nanos / 1_000_000L);
    }
}
