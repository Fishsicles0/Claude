package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.visuals.FirstPersonBody;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** First-Person Body: no flames around your own body (the game already shows them on your screen). */
@Mixin(EntityRenderDispatcher.class)
public abstract class OwnBodyFireMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;displayFireAnimation()Z"))
    private boolean evade$noFlames(boolean burning) { return burning && FirstPersonBody.world == null; }
}
