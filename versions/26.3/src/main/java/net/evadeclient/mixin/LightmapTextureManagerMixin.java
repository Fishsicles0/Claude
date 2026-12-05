package net.evadeclient.mixin;

import net.evadeclient.module.visuals.Fullbright;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fullbright on 26.x: the lightmap is rebuilt from a render state when it's marked for update. While Fullbright fades,
 * or right after it changed, it marks the lightmap for update itself. Full Light lifts the ambient colour towards
 * white (26.x has an ambient colour where 1.21 had an ambient factor); Night Vision and Gamma as on 1.21.
 */
@Mixin(Lightmap.class)
public abstract class LightmapTextureManagerMixin {
    private static final String PUT_FLOAT = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;";
    private static final String PUT_VEC3 = "Lcom/mojang/blaze3d/buffers/Std140Builder;putVec3(Lorg/joml/Vector3fc;)Lcom/mojang/blaze3d/buffers/Std140Builder;";

    @Inject(method = "render", at = @At("HEAD"))
    private void evade$fullbrightFrame(LightmapRenderState state, CallbackInfo ci) {
        Guard.run(Fullbright.class, "fade", () -> {
            float tick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
            if (Fullbright.frame(tick)) state.needsUpdate = true;
            if (state.needsUpdate) Fullbright.building();
        });
    }

    /** Order: sky, block, night vision, darkness, boss darkening, brightness; then block tint, sky, ambient, night vision colours. */
    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = PUT_VEC3, ordinal = 2))
    private Vector3fc evade$fullLight(Vector3fc ambient) {
        return Guard.get(Fullbright.class, "ambient light", () -> {
            float k = Fullbright.ambientLight(0f);
            return k <= 0f ? ambient : new Vector3f(ambient).lerp(new Vector3f(1f, 1f, 1f), k);
        }, ambient);
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = PUT_FLOAT, ordinal = 2))
    private float evade$nightVision(float nightVision) {
        return Guard.getFloat(Fullbright.class, "night vision", () -> Fullbright.nightVision(nightVision), nightVision);
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = PUT_FLOAT, ordinal = 5))
    private float evade$gamma(float brightness) {
        return Guard.getFloat(Fullbright.class, "gamma", () -> Fullbright.brightness(brightness), brightness);
    }
}
