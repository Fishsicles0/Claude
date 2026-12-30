package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.gui.title.OwnPanorama;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.io.IOException;
import java.io.InputStream;

/** Title Screen's My Panorama: your own pictures where the game loads its panorama. */
@Mixin(TextureContents.class)
public abstract class OwnPanoramaMixin {
    @Inject(method = "load", at = @At("HEAD"), cancellable = true)
    private static void evade$ownPanorama(ResourceManager resources, Identifier id, CallbackInfoReturnable<TextureContents> cir) {
        try (InputStream in = OwnPanorama.open(id.getPath())) {
            if (in != null) cir.setReturnValue(new TextureContents(NativeImage.read(in), null));
        } catch (IOException e) {
            net.evadeclient.EvadeClient.LOG.warn("My Panorama: {} can’t be read, showing the game’s", id, e);
        }
    }
}
