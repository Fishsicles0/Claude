package net.evadeclient.mixin;

import net.evadeclient.chat.ChatLines;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chat Heads in the open chat box: see {@link ChatLineDrawMixin} (the HUD drawer) for why this is its own mixin. */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$DrawingFocusedGraphicsAccess")
public abstract class ChatLineDrawFocusedMixin {
    @Shadow @Final private GuiGraphics graphics;

    @Inject(method = "handleMessage(IFLnet/minecraft/util/FormattedCharSequence;)Z", at = @At("HEAD"))
    private void evade$head(int y, float opacity, FormattedCharSequence text, CallbackInfoReturnable<Boolean> cir) {
        ChatLines.drawHeadSafely(graphics, y, opacity, text);
    }
}
