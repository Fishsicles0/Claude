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

/**
 * Chat Heads: the sender's face, drawn in the space in front of a message's first line, by chat's HUD drawer (while
 * playing). {@link ChatLineDrawFocusedMixin} does the open chat box; the click-test drawer draws nothing.
 * <p>One mixin per drawer: Mixin refuses a remappable {@code @Shadow} on a mixin with more than one target, so a
 * shared mixin was dropped at start-up in the release jar ("Found a remappable @Shadow annotation") and no faces drew.
 */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$DrawingBackgroundGraphicsAccess")
public abstract class ChatLineDrawMixin {
    @Shadow @Final private GuiGraphics graphics;

    @Inject(method = "handleMessage(IFLnet/minecraft/util/FormattedCharSequence;)Z", at = @At("HEAD"))
    private void evade$head(int y, float opacity, FormattedCharSequence text, CallbackInfoReturnable<Boolean> cir) {
        ChatLines.drawHeadSafely(graphics, y, opacity, text);
    }
}
