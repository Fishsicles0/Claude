package net.evadeclient.gametest.mixin;

import net.evadeclient.gametest.FootageClock;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Test-only: cape and wing motion step by {@link FootageClock} while filming. */
@Mixin(value = net.evadeclient.cosmetics.CosmeticMotion.class)
public abstract class FootageMotionMixin {
    @Redirect(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;getNanos()J"))
    private static long evade$filmNanos() {
        return FootageClock.on ? FootageClock.nanos : Util.getNanos();
    }
}
