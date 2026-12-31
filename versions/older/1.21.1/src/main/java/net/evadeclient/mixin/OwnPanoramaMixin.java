package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.io.InputStream;
import net.evadeclient.gui.title.OwnPanorama;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Title Screen's My Panorama: your own pictures where the game loads its panorama. */
@Mixin(targets = "net.minecraft.client.renderer.texture.SimpleTexture$TextureImage")
public abstract class OwnPanoramaMixin {
    @WrapOperation(method = "load", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/resources/Resource;open()Ljava/io/InputStream;"))
    private static InputStream evade$ownPanorama(Resource file, Operation<InputStream> original, @Local(argsOnly = true) ResourceLocation id) {
        InputStream own = OwnPanorama.open(id.getPath());
        return own != null ? own : original.call(file);
    }
}
