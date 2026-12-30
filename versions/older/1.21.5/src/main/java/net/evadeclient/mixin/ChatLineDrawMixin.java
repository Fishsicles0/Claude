package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.chat.ChatLines;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Chat Heads: the sender's face, drawn in the space in front of a message's first line, as chat draws that line. */
@Mixin(ChatComponent.class)
public abstract class ChatLineDrawMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)I"))
    private int evade$head(GuiGraphics graphics, Font font, FormattedCharSequence line, int x, int y, int color, Operation<Integer> original) {
        ChatLines.drawHeadSafely(graphics, y, (color >>> 24) / 255f, line);
        return original.call(graphics, font, line, x, y, color);
    }
}
