package net.evadeclient.mixin;

import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import net.evadeclient.older.EmSized;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** See {@link EmSized}: the baseline is 7 below the line's top (this version draws 3 higher than it is told). */
@Mixin(targets = "com.mojang.blaze3d.font.TrueTypeGlyphProvider$Glyph")
public abstract class FontPlaceMixin {
    @Shadow @Final @Mutable float bearingX;
    @Shadow @Final @Mutable float bearingY;
    @Shadow @Final @Mutable private float advance;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void evade$place(TrueTypeGlyphProvider font, int left, int right, int top, int bottom, float width, float side, int index, CallbackInfo ci) {
        if (!((EmSized) font).evade$byEm()) return;
        float pixels = ((FontOversampleAccessor) font).evade$oversample();
        advance = Math.round(width) / pixels; // whole pixels, so the next letter isn't drawn between two of them
        bearingX = left / pixels;
        bearingY = 10f - top / pixels;
    }
}
