package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft 1.21.5 makes a new picture for every texture when packs reload and never frees the old one, so each reload
 * keeps all of them on the graphics card. Later versions free it first, as this does.
 */
@Mixin(ReloadableTexture.class)
public abstract class ReloadedTextureMixin {
    @Inject(method = "doLoad", at = @At("HEAD"))
    private void evade$freeOld(NativeImage image, boolean blur, boolean clamp, CallbackInfo ci) {
        ((AbstractTexture) (Object) this).close();
    }
}
