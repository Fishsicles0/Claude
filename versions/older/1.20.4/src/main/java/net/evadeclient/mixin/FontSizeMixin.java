package net.evadeclient.mixin;

import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import net.evadeclient.older.CrispGlyphs;
import net.evadeclient.older.EmSized;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.IntBuffer;

/** See {@link EmSized}. */
@Mixin(TrueTypeGlyphProvider.class)
public abstract class FontSizeMixin implements EmSized {
    @Shadow private STBTTFontinfo font;
    @Shadow @Final @Mutable float pointScale;
    @Unique private boolean evade$byEm;

    @Override public void evade$sizeByEm(int pixels) {
        pointScale = STBTruetype.stbtt_ScaleForMappingEmToPixels(font, pixels);
        evade$byEm = true;
        CrispGlyphs.add(font, pointScale, pixels);
    }

    @ModifyArg(method = "getGlyph", index = 4, at = @At(value = "INVOKE", remap = false,
            target = "Lorg/lwjgl/stb/STBTruetype;stbtt_GetGlyphBitmapBoxSubpixel(Lorg/lwjgl/stb/STBTTFontinfo;IFFFFLjava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;)V"))
    private float evade$shift(STBTTFontinfo font, int glyph, float sx, float sy, float shiftX, float shiftY, IntBuffer x0, IntBuffer y0, IntBuffer x1, IntBuffer y1) {
        return CrispGlyphs.shift(font, glyph, shiftX);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void evade$forget(CallbackInfo ci) { CrispGlyphs.remove(font); }

    @Override public boolean evade$byEm() { return evade$byEm; }
}
