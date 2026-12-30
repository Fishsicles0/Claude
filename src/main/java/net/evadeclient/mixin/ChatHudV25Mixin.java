package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.EvadeClient;
import net.evadeclient.chat.ChatLines;
import net.evadeclient.module.misc.ChatTabs;
import net.evadeclient.module.misc.SmoothChat;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Chat Heads, Chat Tabs and Smooth Chat in the chat HUD: records each message and puts the head's space in front of
 * it, shows only the selected tab's lines, slides new lines in and sets the line background's opacity. Everything
 * is on screen only; with the three modules off each hook leaves vanilla's behaviour as it is.
 */
@Mixin(ChatComponent.class)
public abstract class ChatHudV25Mixin {
    @Unique
    private static final String ADD_MESSAGE =
    //#if MC26
    //$$         "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V";
    //#else
            "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V";
    //#endif
    @Unique
    private static final String ADD_VISIBLE = "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/GuiMessage;)V";
    @Unique
    private static boolean evade$warned;

    @Shadow @Final Minecraft minecraft;
    @Shadow private int chatScrollbarPos;

    /** The text as it was before Chat Heads put its space in front (what latest.log should record). */
    @Unique
    private Component evade$beforeHead;
    /** The text with the head's space, as stored. */
    @Unique
    private Component evade$headed;

    /** Records the message for Chat Heads and Chat Tabs; with a head, the stored text gets its space in front. */
    @ModifyVariable(method = ADD_MESSAGE, at = @At("HEAD"), argsOnly = true)
    private Component evade$record(Component message) {
        try {
            Component out = ChatLines.onAdd(message);
            evade$beforeHead = out != message ? message : null;
            evade$headed = out != message ? out : null;
            return out;
        } catch (RuntimeException e) {
            if (!evade$warned) EvadeClient.LOG.error("Chat Heads / Chat Tabs could not read a chat line", e);
            evade$warned = true;
            evade$beforeHead = null;
            evade$headed = null;
            return message;
        }
    }

    /** latest.log keeps the line without the head's space. */
    @WrapOperation(method = ADD_MESSAGE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;logChatMessage(Lnet/minecraft/client/GuiMessage;)V"))
    private void evade$logWithoutHead(ChatComponent self, GuiMessage line, Operation<Void> original) {
        Component before = evade$beforeHead, headed = evade$headed;
        evade$beforeHead = null;
        evade$headed = null;
        // Only the stored line itself: BetterChat may already have swapped in the undecorated message.
        boolean ours = before != null && line.content() == headed;
        original.call(self, ours ? new GuiMessage(line.addedTime(), before, line.signature(), line.tag()) : line);
    }

    /** A new message: shown only if the selected chat tab has it; its lines may slide in. */
    @WrapOperation(method = ADD_MESSAGE, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/GuiMessage;)V"))
    private void evade$tabNew(ChatComponent self, GuiMessage line, Operation<Void> original) {
        if (!ChatTabs.shows(line)) return;
        ChatLines.setFresh(chatScrollbarPos == 0);
        try {
            original.call(self, line);
        } finally {
            ChatLines.setFresh(false);
        }
    }

    /** Re-wrapping every line (resize, tab switch, deleted message): only the selected tab's. */
    @WrapOperation(method = "refreshTrimmedMessages", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/GuiMessage;)V"))
    private void evade$tabRefresh(ChatComponent self, GuiMessage line, Operation<Void> original) {
        if (ChatTabs.shows(line)) original.call(self, line);
    }

    /** The screen lines a message was wrapped into: the first one carries the head. */
    //#if MC12110
    //$$ @WrapOperation(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
    //$$         target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"))
    //$$ private List<FormattedCharSequence> evade$rows(net.minecraft.network.chat.FormattedText text, int width, Font tr, Operation<List<FormattedCharSequence>> original,
    //$$                                                @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) GuiMessage line) {
    //$$     List<FormattedCharSequence> rows = original.call(text, width, tr);
    //#else
    @WrapOperation(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
    private List<FormattedCharSequence> evade$rows(GuiMessage line, Font tr, int width, Operation<List<FormattedCharSequence>> original) {
        List<FormattedCharSequence> rows = original.call(line, tr, width);
    //#endif
        try {
            ChatLines.rows(line, rows);
        } catch (RuntimeException e) {
            if (!evade$warned) EvadeClient.LOG.error("Chat Heads could not mark a chat line", e);
            evade$warned = true;
        }
        return rows;
    }

    /** Smooth Chat: new lines slide up into place (the whole chat is drawn a little lower, easing back to 0). */
    //#if MC26
    //$$ @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
    //$$         at = @At(value = "INVOKE", target = "Lorg/joml/Matrix3x2fStack;pushMatrix()Lorg/joml/Matrix3x2fStack;", shift = At.Shift.AFTER))
    //$$ private void evade$slide(net.minecraft.client.gui.GuiGraphicsExtractor ctx, Font tr, int tick, int mx, int my,
    //$$                          net.minecraft.client.gui.components.ChatComponent.DisplayMode mode, boolean shift, CallbackInfo ci) {
    //#else
    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;IIIZZ)V",
            at = @At(value = "INVOKE", target = "Lorg/joml/Matrix3x2fStack;pushMatrix()Lorg/joml/Matrix3x2fStack;", shift = At.Shift.AFTER))
    private void evade$slide(GuiGraphics ctx, Font tr, int tick, int mx, int my, boolean interactable, boolean shift, CallbackInfo ci) {
    //#endif
        if (chatScrollbarPos != 0) return;
        double spacing = minecraft.options.chatLineSpacing().get();
        double lineHeight = (int) (9.0 * (spacing + 1.0)) * minecraft.options.chatScale().get();
        float dy = SmoothChat.slideOffset(lineHeight);
        if (dy > 0.01f) ctx.pose().translate(0, dy);
    }

    /** Smooth Chat: Background Opacity % for the lines' background (vanilla's Text Background Opacity otherwise). */
    //#if MC26
    //$$ @ModifyExpressionValue(method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
    //#else
    @ModifyExpressionValue(method = "render(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IIZ)V",
    //#endif
            at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", ordinal = 1))
    private float evade$background(float original) {
        return SmoothChat.backgroundOpacity(original);
    }
}
