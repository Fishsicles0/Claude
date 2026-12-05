package net.evadeclient.mixin;

import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import java.util.Optional;

/** Pack Tweaks Clear Glass: plain glass's texture loses the streaks inside its frame as it is loaded into the atlas. */
@Mixin(SpriteContents.class)
public abstract class ClearGlassMixin {
    @Inject(method = "<init>(Lnet/minecraft/resources/Identifier;Lnet/minecraft/client/resources/metadata/animation/FrameSize;Lcom/mojang/blaze3d/platform/NativeImage;Ljava/util/Optional;Ljava/util/List;Ljava/util/Optional;)V",
            at = @At("TAIL"))
    private void evade$clearGlass(Identifier id, FrameSize dimensions, NativeImage image, Optional<?> animation,
                                  List<?> metadata, Optional<?> textureMetadata, CallbackInfo ci) {
        try {
            PackTweaks.onSpriteLoaded(id, image);
        } catch (RuntimeException ignored) {
            // never break texture loading over a visual tweak
        }
    }
}
