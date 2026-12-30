package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.concurrent.CompletableFuture;
import net.evadeclient.util.SkinPixels;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps a copy of downloaded skins' pixels for 3D Skin Layers: 26.4 drops them after the upload. */
@Mixin(SkinTextureDownloader.class)
public abstract class SkinPixelsMixin {
    @Inject(method = "registerTextureInManager", at = @At("HEAD"))
    private void evade$keepPixels(ClientAsset.Texture texture, NativeImage contents, CallbackInfoReturnable<CompletableFuture<ClientAsset.Texture>> cir) {
        SkinPixels.keep(texture.texturePath(), contents);
    }
}
