package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.mods.TimeChanger;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Time Changer's Moon Phase and Bright Stars. */
@Mixin(LevelRenderer.class)
public abstract class SkyRenderingMixin {
    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMoonPhase()I"))
    private int evade$moonPhase(int phase) {
        TimeChanger tc = TimeChanger.active();
        Integer own = tc == null ? null : tc.moonPhase();
        return own == null ? phase : own;
    }

    /** Stars fade in at dusk (brightness 0 by day): brighten only stars the game already shows, never daytime ones. */
    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getStarBrightness(F)F"))
    private float evade$brightStars(float brightness) {
        TimeChanger tc = TimeChanger.active();
        return tc != null && tc.brightStars() && brightness > 0f ? Math.min(1f, brightness * 4f) : brightness;
    }
}
