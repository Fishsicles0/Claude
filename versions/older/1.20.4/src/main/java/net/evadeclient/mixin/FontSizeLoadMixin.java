package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import net.evadeclient.older.EmSized;
import net.evadeclient.older.WholeFont;
import net.minecraft.client.gui.font.providers.TrueTypeGlyphProviderDefinition;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.stb.STBTTFontinfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.nio.ByteBuffer;

/** Evade's fonts are sized as in later versions (see {@link EmSized}); resource packs' fonts stay as this version has them. */
@Mixin(TrueTypeGlyphProviderDefinition.class)
public abstract class FontSizeLoadMixin {
    @Shadow @Final private ResourceLocation location;
    @Shadow @Final private float size, oversample;

    /** A cut-off file counts as "not a font", for which the game has an answer (see {@link WholeFont}). */
    @WrapOperation(method = "load", at = @At(value = "INVOKE", remap = false,
            target = "Lorg/lwjgl/stb/STBTruetype;stbtt_InitFont(Lorg/lwjgl/stb/STBTTFontinfo;Ljava/nio/ByteBuffer;)Z"))
    private boolean evade$whole(STBTTFontinfo font, ByteBuffer file, Operation<Boolean> read) {
        return WholeFont.check(file) && read.call(font, file);
    }

    @ModifyExpressionValue(method = "load", at = @At(value = "NEW", target = "com/mojang/blaze3d/font/TrueTypeGlyphProvider"))
    private TrueTypeGlyphProvider evade$size(TrueTypeGlyphProvider font) {
        if (location.getNamespace().equals("evade")) ((EmSized) font).evade$sizeByEm(Math.round(size * oversample));
        return font;
    }
}
