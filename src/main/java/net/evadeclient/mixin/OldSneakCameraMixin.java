package net.evadeclient.mixin;

import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.util.Guard;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7 Animations "1.7 Sneak Camera": when you sneak or stand up, the camera goes straight to your eye height instead
 * of gliding there over a few ticks. Only the camera moves; your real eye height (what the server and your
 * crosshair target use) is untouched, and vanilla already reaches the same height a moment later.
 */
@Mixin(Camera.class)
public abstract class OldSneakCameraMixin {
    @Shadow private float eyeHeight;
    @Shadow private float eyeHeightOld;
    @Shadow private Entity entity;

    @Inject(method = "tick", at = @At("TAIL"))
    private void evade$instantSneak(CallbackInfo ci) {
        Guard.run(OldAnimations.class, "sneak camera", () -> {
            Entity e = this.entity;
            if (e == null || e != Minecraft.getInstance().player || OldAnimations.with(o -> o.oldSneak) == null) return;
            this.eyeHeight = this.eyeHeightOld = e.getEyeHeight();
        });
    }
}
