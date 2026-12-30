package net.evadeclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import net.evadeclient.legacy.Evade;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Shadow private MinecraftClient client;
    @Shadow private boolean renderingPanorama;
    @Unique private float evade$eye = -1;
    @Unique private long evade$eyeAt;

    @Inject(method = "render(FJ)V", at = @At("HEAD"))
    private void evade$frame(float delta, long time, CallbackInfo ci) {
        if (Evade.config == null) return;
        Evade.zoom.frame();
        Evade.freelook.frame();
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void evade$zoom(float delta, boolean changing, CallbackInfoReturnable<Float> cir) {
        if (Evade.config != null && changing && !renderingPanorama && Evade.zoom.amount() > 1.001) cir.setReturnValue((float) (cir.getReturnValue() / Evade.zoom.amount()));
    }

    @Redirect(method = "render(FJ)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;sensitivity:F"))
    private float evade$sensitivity(GameOptions o) { return Evade.config == null ? o.sensitivity : Evade.zoom.sensitivity(o.sensitivity); }

    @Redirect(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/ClientPlayerEntity;increaseTransforms(FF)V"))
    private void evade$look(ClientPlayerEntity player, float dx, float dy) {
        if (Evade.config != null && Evade.freelook.active()) Evade.freelook.turn(dx, dy); else player.increaseTransforms(dx, dy);
    }

    // The camera turns with freelook; the player does not.
    @Redirect(method = "transformCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;yaw:F"))
    private float evade$yaw(Entity e) { return evade$free() ? Evade.freelook.yaw : e.yaw; }
    @Redirect(method = "transformCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;prevYaw:F"))
    private float evade$prevYaw(Entity e) { return evade$free() ? Evade.freelook.yaw : e.prevYaw; }
    @Redirect(method = "transformCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;pitch:F"))
    private float evade$pitch(Entity e) { return evade$free() ? Evade.freelook.pitch : e.pitch; }
    @Redirect(method = "transformCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;prevPitch:F"))
    private float evade$prevPitch(Entity e) { return evade$free() ? Evade.freelook.pitch : e.prevPitch; }
    @Unique private static boolean evade$free() { return Evade.config != null && Evade.freelook.active(); }

    /** 1.7's sneak: the camera glides down instead of jumping. Aim is untouched, it uses the real eye height. */
    @Redirect(method = "transformCamera", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getEyeHeight()F"))
    private float evade$sneak(Entity e) {
        float h = e.getEyeHeight();
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - evade$eyeAt) / 1e9f);
        evade$eyeAt = now;
        if (!Evade.on(Evade.animations) || !Evade.animations.sneak.on() || e != client.player || evade$eye < 0 || Math.abs(h - evade$eye) > 0.2f) return evade$eye = h;
        evade$eye += (h - evade$eye) * (1 - (float) Math.exp(-dt * 22));
        return evade$eye;
    }

    @Inject(method = "bobViewWhenHurt", at = @At("HEAD"), cancellable = true)
    private void evade$hurt(float delta, CallbackInfo ci) {
        if (!Evade.on(Evade.hurtCam) || !(client.getCameraEntity() instanceof LivingEntity)) return;
        LivingEntity e = (LivingEntity) client.getCameraEntity();
        if (e.getHealth() <= 0) return; // the death tilt stays
        ci.cancel();
        float s = Evade.hurtCam.shake.f() / 100, f = e.hurtTime - delta;
        if (s <= 0 || f < 0 || e.maxHurtTime == 0) return;
        f /= e.maxHurtTime;
        f = (float) Math.sin(f * f * f * f * Math.PI) * s;
        GlStateManager.rotate(-e.knockbackVelocity, 0, 1, 0);
        GlStateManager.rotate(-f * 14, 0, 0, 1);
        GlStateManager.rotate(e.knockbackVelocity, 0, 1, 0);
    }

    @Redirect(method = "updateLightmap", at = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;gamma:F"))
    private float evade$bright(GameOptions o) { return Evade.on(Evade.fullbright) ? 100 : o.gamma; }

    @Inject(method = "renderFog", at = @At("TAIL"))
    private void evade$fog(int start, float delta, CallbackInfo ci) {
        if (!Evade.on(Evade.noFog) || GL11.glGetInteger(GL11.GL_FOG_MODE) != GL11.GL_LINEAR) return;
        if (client.player != null && client.player.hasStatusEffect(net.minecraft.entity.effect.StatusEffect.BLINDNESS)) return;
        GlStateManager.fogStart(1e6f);
        GlStateManager.fogEnd(2e6f);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;renderWorld(FJ)V", shift = At.Shift.AFTER))
    private void evade$blur(float delta, long time, CallbackInfo ci) { if (Evade.on(Evade.motionBlur)) Evade.motionBlur.afterWorld(); }

    /** How much speed, sprinting and items change the FOV. */
    @Redirect(method = "updateMovementFovMultiplier", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/network/AbstractClientPlayerEntity;getSpeed()F"))
    private float evade$fov(net.minecraft.client.network.AbstractClientPlayerEntity p) { return Evade.on(Evade.fov) ? Evade.fov.adjust(p.getSpeed()) : p.getSpeed(); }
}
