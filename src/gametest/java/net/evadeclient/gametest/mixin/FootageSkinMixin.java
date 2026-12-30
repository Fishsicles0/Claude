package net.evadeclient.gametest.mixin;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: the filmed player wears our own drawn skin (-Devade.footage.skin=evade_ace). */
@Mixin(AbstractClientPlayer.class)
public abstract class FootageSkinMixin {
    @Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
    private void evade$filmSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        String s = System.getProperty("evade.footage.skin", "");
        if (s.isEmpty() || !((Object) this instanceof LocalPlayer)) return;
        cir.setReturnValue(PlayerSkin.insecure(new ClientAsset.ResourceTexture(Identifier.withDefaultNamespace("entity/player/wide/" + s)), null, null, PlayerModelType.WIDE));
    }
}
