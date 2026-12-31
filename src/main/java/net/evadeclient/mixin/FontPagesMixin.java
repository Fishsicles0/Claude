package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.util.FontPages;
import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.GlyphStitcher;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Supplier;

/** Evade's many fonts start with a small page each, also with ImmediatelyFast (see {@link FontPages}). */
@Mixin(GlyphStitcher.class)
public abstract class FontPagesMixin {
    @Shadow @Final private Identifier texturePrefix;
    @Shadow @Final private List<FontTexture> textures;

    @WrapOperation(method = "stitch", at = @At(value = "NEW", target = "net/minecraft/client/gui/font/FontTexture"))
    private FontTexture evade$firstPageSmall(Supplier<String> label, GlyphRenderTypes layers, boolean colored, Operation<FontTexture> original) {
        return FontPages.open(textures.isEmpty() && texturePrefix.getNamespace().equals("evade"), () -> original.call(label, layers, colored));
    }
}
