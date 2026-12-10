package net.evadeclient.gametest.mixin;

import net.evadeclient.gametest.FootageClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: the cosmetic animation clock follows {@link FootageClock} while filming. */
@Mixin(value = net.evadeclient.cosmetics.AnimatedTexture.class, remap = false)
public abstract class FootageClockMixin {
    @Inject(method = "clockTicks", at = @At("HEAD"), cancellable = true, remap = false)
    private static void evade$filmClock(CallbackInfoReturnable<Double> cir) {
        if (FootageClock.on) cir.setReturnValue(FootageClock.nanos / 50_000_000.0);
    }
}
