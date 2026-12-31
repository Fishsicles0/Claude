package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.older.CrispGlyphs;
import org.lwjgl.stb.STBTTFontinfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** See {@link CrispGlyphs}. */
@Mixin(NativeImage.class)
public abstract class CrispGlyphImageMixin {
    @Shadow private long pixels;
    @Shadow public abstract int getWidth();

    @ModifyVariable(method = "copyFromFont", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private float evade$shift(float shiftX, STBTTFontinfo font, int glyph, int w, int h, float sx, float sy, float shiftX2, float shiftY, int x, int y) {
        return CrispGlyphs.shift(font, glyph, shiftX);
    }

    @Inject(method = "copyFromFont", at = @At("RETURN"))
    private void evade$strengthen(STBTTFontinfo font, int glyph, int w, int h, float sx, float sy, float shiftX, float shiftY, int x, int y, CallbackInfo ci) {
        CrispGlyphs.strengthen(font, pixels + x + (long) y * getWidth(), getWidth(), w, h);
    }
}
