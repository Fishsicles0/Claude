package net.evadeclient.mixin;

import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import net.evadeclient.older.EmSized;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** See {@link EmSized}. */
@Mixin(TrueTypeGlyphProvider.class)
public abstract class FontSizeMixin implements EmSized {
    @Shadow private STBTTFontinfo font;
    @Shadow @Final @Mutable float pointScale;
    @Unique private boolean evade$byEm;

    @Override public void evade$sizeByEm(int pixels) {
        pointScale = STBTruetype.stbtt_ScaleForMappingEmToPixels(font, pixels);
        evade$byEm = true;
    }

    @Override public boolean evade$byEm() { return evade$byEm; }
}
