package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.world.World;
import net.minecraft.world.level.LevelProperties;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Looks only: the client world's sky and rain, never the (single player) server's. */
@Mixin(World.class)
public class WorldMixin {
    @Shadow @Final public boolean isClient;

    @Redirect(method = "getSkyAngle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelProperties;getTimeOfDay()J"))
    private long evade$time(LevelProperties p) { return isClient && Evade.on(Evade.time) ? Evade.time.time() : p.getTimeOfDay(); }

    @Inject(method = "getRainGradient", at = @At("HEAD"), cancellable = true)
    private void evade$rain(float d, CallbackInfoReturnable<Float> cir) { if (isClient && Evade.on(Evade.weather)) cir.setReturnValue(Evade.weather.rain()); }

    @Inject(method = "getThunderGradient", at = @At("HEAD"), cancellable = true)
    private void evade$thunder(float d, CallbackInfoReturnable<Float> cir) { if (isClient && Evade.on(Evade.weather)) cir.setReturnValue(Evade.weather.thunder()); }
}
