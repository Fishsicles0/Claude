package net.evadeclient.mixin;

import net.evadeclient.util.Fast;
import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Text in left-to-right letters skips the bidirectional reordering, which is most of what making a name tag costs. */
@Mixin(FormattedBidiReorder.class)
public abstract class PlainTextOrderMixin {
    @Inject(method = "reorder", at = @At("HEAD"), cancellable = true)
    private static void evade$plain(FormattedText text, boolean rightToLeft, CallbackInfoReturnable<FormattedCharSequence> cir) {
        if (rightToLeft) return;
        FormattedCharSequence plain = Fast.plainOrder(text);
        if (plain != null) cir.setReturnValue(plain);
    }
}
