package net.evadeclient.mixin;

import net.evadeclient.module.mods.TimeChanger;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Time Changer's Moon Phase and Bright Stars. The game draws its sun, moon and stars in the Overworld's sky only. */
@Mixin(SkyRenderer.class)
public abstract class SkyRenderingMixin {
    @ModifyVariable(method = "renderSunMoonAndStars", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int evade$moonPhase(int phase) {
        TimeChanger tc = TimeChanger.active();
        Integer own = tc == null ? null : tc.moonPhase();
        return own == null ? phase : own;
    }

    /** Stars fade in at dusk (brightness 0 by day): brighten only stars the game already shows, never daytime ones. */
    @ModifyVariable(method = "renderSunMoonAndStars", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private float evade$brightStars(float brightness) {
        TimeChanger tc = TimeChanger.active();
        return tc != null && tc.brightStars() && brightness > 0f ? Math.min(1f, brightness * 4f) : brightness;
    }
}
