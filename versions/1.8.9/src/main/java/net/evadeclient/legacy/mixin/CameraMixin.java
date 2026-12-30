package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Particles face the freelook camera, not where the player aims. */
@Mixin(Camera.class)
public class CameraMixin {
    @Redirect(method = "update", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/player/PlayerEntity;yaw:F"))
    private static float evade$yaw(PlayerEntity p) { return Evade.config != null && Evade.freelook.active() ? Evade.freelook.yaw : p.yaw; }
    @Redirect(method = "update", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/player/PlayerEntity;pitch:F"))
    private static float evade$pitch(PlayerEntity p) { return Evade.config != null && Evade.freelook.active() ? Evade.freelook.pitch : p.pitch; }
}
