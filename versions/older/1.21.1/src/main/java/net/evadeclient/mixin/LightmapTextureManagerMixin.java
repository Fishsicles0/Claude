package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Fullbright;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.LightTexture;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fullbright. This version works the lightmap out itself, one light level after the other; Fullbright raises one of
 * its inputs, depending on its mode: the Brightness option (minus the Darkness fade) for Gamma, the night vision share
 * for Night Vision, the dimension's own light for Full Light. Nothing is written to the game's options and no status
 * effect is faked, so options.txt keeps your Brightness and vanilla's own Darkness pulse still plays on top.
 *
 * <p>The lightmap is only rebuilt when it is marked dirty (once a tick), so while Fullbright fades, or right after it
 * was switched or its settings changed, it marks the lightmap dirty itself and the change shows on the next frame.
 */
@Mixin(LightTexture.class)
public abstract class LightmapTextureManagerMixin {

    @Shadow private boolean updateLightTexture;

    /** Every frame (the update is called each frame and returns early unless dirty): step the fade first. */
    @Inject(method = "updateLightTexture(F)V", at = @At("HEAD"))
    private void evade$fullbrightFrame(float tickProgress, CallbackInfo ci) {
        Guard.run(Fullbright.class, "fade", () -> {
            if (Fullbright.frame(tickProgress)) updateLightTexture = true;
            if (updateLightTexture) Fullbright.building();
        });
    }

    /** Full Light: a dimension's own light lifts every level towards full; vanilla's share of that is taken out first. */
    @ModifyExpressionValue(method = "updateLightTexture(F)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LightTexture;getBrightness(Lnet/minecraft/world/level/dimension/DimensionType;I)F"))
    private float evade$fullLight(float v) {
        float own = Minecraft.getInstance().level.dimensionType().ambientLight();
        if (own >= 1f) return v;
        float light = Guard.getFloat(Fullbright.class, "ambient light", () -> Fullbright.ambientLight(own), own);
        return light == own ? v : 1f - (1f - v) * (1f - light) / (1f - own);
    }

    @ModifyVariable(method = "updateLightTexture(F)V", at = @At("STORE"), ordinal = 7)
    private float evade$nightVision(float v) {
        return Guard.getFloat(Fullbright.class, "night vision", () -> Fullbright.nightVision(v), v);
    }

    /** The last of the three: Brightness minus the Darkness fade, never below 0. */
    @ModifyExpressionValue(method = "updateLightTexture(F)V", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F", ordinal = 2))
    private float evade$gamma(float v) {
        return Guard.getFloat(Fullbright.class, "gamma", () -> Fullbright.brightness(v), v);
    }
}
