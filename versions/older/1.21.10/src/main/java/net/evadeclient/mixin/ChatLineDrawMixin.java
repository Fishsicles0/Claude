package net.evadeclient.mixin;

import net.evadeclient.chat.ChatLines;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chat Heads: the sender's face, drawn in the space in front of a message's first line, as chat draws that line. */
@Mixin(ChatComponent.class)
public abstract class ChatLineDrawMixin {
    /** The part of {@code render} that draws one line's text. */
    @Inject(method = "method_71991", at = @At("HEAD"))
    private void evade$head(int textOffset, GuiGraphics graphics, float opacity, int x, int top, int bottom, GuiMessage.Line line, int index,
                            float fade, CallbackInfo ci) {
        ChatLines.drawHeadSafely(graphics, bottom + textOffset, fade * opacity, line.content());
    }
}
