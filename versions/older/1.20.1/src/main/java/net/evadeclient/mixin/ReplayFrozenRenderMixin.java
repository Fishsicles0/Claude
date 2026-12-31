package net.evadeclient.mixin;

import net.evadeclient.older.TickRate;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import com.llamalad7.mixinextras.sugar.Local;

/** A paused replay: what stands still is drawn where it stands, not swinging between its last two places. */
@Mixin(LevelRenderer.class)
public abstract class ReplayFrozenRenderMixin {
    @ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true)
    private float evade$still(float tickDelta, @Local(argsOnly = true) Entity entity) {
        return !(entity instanceof Player) && TickRate.isFrozen() ? 1f : tickDelta;
    }
}
