package net.evadeclient.mixin;

import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The same for the pictures blocks, items and the like share (see {@link ReloadedTextureMixin}). */
@Mixin(TextureAtlas.class)
public abstract class ReloadedAtlasMixin {
    @Inject(method = "upload", at = @At("HEAD"))
    private void evade$freeOld(SpriteLoader.Preparations made, CallbackInfo ci) {
        ((AbstractTexture) (Object) this).close();
    }
}
