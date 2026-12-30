package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.CameraView;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    @Shadow private boolean renderHitboxes;
    @Shadow public float yaw;
    @Shadow public float pitch;

    @Redirect(method = "method_6913", at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/entity/EntityRenderDispatcher;renderHitboxes:Z"))
    private boolean evade$show(EntityRenderDispatcher d) { return renderHitboxes || Evade.on(Evade.hitboxes); }

    @Inject(method = "renderHitbox", at = @At("HEAD"), cancellable = true)
    private void evade$hitbox(Entity e, double x, double y, double z, float a, float delta, CallbackInfo ci) {
        if (!Evade.on(Evade.hitboxes)) return;
        ci.cancel();
        Evade.hitboxes.draw(e, x, y, z, delta);
    }

    /** Name tags face the freelook camera. */
    @Inject(method = "updateCamera", at = @At("TAIL"))
    private void evade$camera(CallbackInfo ci) { if (Evade.config != null && Evade.freelook.active()) { yaw = Evade.freelook.yaw; pitch = Evade.freelook.pitch; } }

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void evade$far(Entity e, CameraView view, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Evade.on(Evade.performance) || mc.player == null || e instanceof PlayerEntity || e == mc.player.vehicle || e.rider != null) return;
        double d2 = e.squaredDistanceTo(x, y, z), size = Math.max(e.width, e.height);
        double keep = Math.max(size, 0.5) * 64 * Evade.performance.entities.get() / 100;
        if (Evade.performance.entities.get() < 100 && d2 > keep * keep) cir.setReturnValue(false);
        else if (e instanceof ArmorStandEntity && !e.hasCustomName() && Evade.performance.hideStands.on() && d2 > 48 * 48) cir.setReturnValue(false);
    }
}
