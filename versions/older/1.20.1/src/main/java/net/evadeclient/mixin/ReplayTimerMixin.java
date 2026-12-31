package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.older.TickRate;
import net.minecraft.client.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replay: slow motion and fast forward (later versions can change a world's tick rate, this one can't). */
@Mixin(Timer.class)
public abstract class ReplayTimerMixin {
    @ModifyExpressionValue(method = "advanceTime", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Timer;msPerTick:F"))
    private float evade$replaySpeed(float ms) { return TickRate.msPerTick(ms); }
}
