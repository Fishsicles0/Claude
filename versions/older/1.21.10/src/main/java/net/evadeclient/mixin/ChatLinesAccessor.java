package net.evadeclient.mixin;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** The chat's own "which line is under the mouse" (ChatCoordinates). */
@Mixin(ChatComponent.class)
public interface ChatLinesAccessor {
    @Accessor("trimmedMessages") List<GuiMessage.Line> evade$lines();
    @Accessor("chatScrollbarPos") int evade$scroll();
    @Invoker("screenToChatX") double evade$chatX(double x);
    @Invoker("screenToChatY") double evade$chatY(double y);
    @Invoker("getMessageLineIndexAt") int evade$lineAt(double x, double y);
    @Invoker("getLineHeight") int evade$lineHeight();
}
