package net.evadeclient.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;

/** Nothing to do here: this version draws the open chat box and the HUD's chat with the same code (ChatLineDrawMixin). */
@Mixin(ChatComponent.class)
public abstract class ChatLineDrawFocusedMixin {
}
