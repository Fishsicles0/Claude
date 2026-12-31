package net.evadeclient.mixin;

import net.evadeclient.older.CrispGlyphs;
import net.minecraft.client.gui.font.FontManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While fonts load, the game asks every font for every letter only to see that it is there: no need to fit those to the pixels. */
@Mixin(FontManager.class)
public abstract class FontFinishMixin {
    @Inject(method = "finalizeProviderLoading", at = @At("HEAD"))
    private void evade$asking(CallbackInfo ci) { CrispGlyphs.ASKING.set(true); }

    @Inject(method = "finalizeProviderLoading", at = @At("RETURN"))
    private void evade$asked(CallbackInfo ci) { CrispGlyphs.ASKING.remove(); }
}
