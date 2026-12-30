package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import net.evadeclient.older.EmSized;
import net.minecraft.client.gui.font.providers.TrueTypeGlyphProviderDefinition;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Evade's fonts are sized as in later versions (see {@link EmSized}); resource packs' fonts stay as this version has them. */
@Mixin(TrueTypeGlyphProviderDefinition.class)
public abstract class FontSizeLoadMixin {
    @Shadow @Final private ResourceLocation location;
    @Shadow @Final private float size, oversample;

    @ModifyExpressionValue(method = "load", at = @At(value = "NEW", target = "com/mojang/blaze3d/font/TrueTypeGlyphProvider"))
    private TrueTypeGlyphProvider evade$size(TrueTypeGlyphProvider font) {
        if (location.getNamespace().equals("evade")) ((EmSized) font).evade$sizeByEm(Math.round(size * oversample));
        return font;
    }
}
