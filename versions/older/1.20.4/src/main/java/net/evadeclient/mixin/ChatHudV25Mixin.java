package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.evadeclient.EvadeClient;
import net.evadeclient.chat.ChatLines;
import net.evadeclient.module.misc.BetterChat;
import net.evadeclient.module.misc.ChatTabs;
import net.evadeclient.module.misc.SmoothChat;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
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
            "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V";
    @Unique
    private static final String ADD_LINES = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;ILnet/minecraft/client/GuiMessageTag;Z)V";
    @Unique
    private static boolean evade$warned;

    @Shadow @Final Minecraft minecraft;
    @Shadow private int chatScrollbarPos;
    @Shadow @Final private List<GuiMessage> allMessages;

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
            target = "Lnet/minecraft/client/gui/components/ChatComponent;logChatMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/client/GuiMessageTag;)V"))
    private void evade$logWithoutHead(ChatComponent self, Component text, GuiMessageTag tag, Operation<Void> original) {
        Component before = evade$beforeHead, headed = evade$headed;
        evade$beforeHead = null;
        evade$headed = null;
        // Only the stored line itself: BetterChat may already have swapped in the undecorated message.
        original.call(self, before != null && text == headed ? before : text, tag);
    }

    /** A new message, or an old one wrapped again: shown only if the selected chat tab has it; a new one's lines may slide in. */
    @WrapMethod(method = ADD_LINES)
    private void evade$tab(Component text, MessageSignature signature, int tick, GuiMessageTag tag, boolean again, Operation<Void> original) {
        boolean shown = ChatTabs.shows(new GuiMessage(tick, text, signature, tag));
        if (again) {
            if (shown) original.call(text, signature, tick, tag, true);
            return;
        }
        if (!shown) { // kept for its own tab, without lines on the screen
            allMessages.add(0, new GuiMessage(tick, text, signature, tag));
            int limit = BetterChat.historyLimit(100);
            while (allMessages.size() > limit) allMessages.remove(allMessages.size() - 1);
            return;
        }
        ChatLines.setFresh(chatScrollbarPos == 0);
        try {
            original.call(text, signature, tick, tag, false);
        } finally {
            ChatLines.setFresh(false);
        }
    }

    /** The screen lines a message was wrapped into: the first one carries the head. */
    @WrapOperation(method = ADD_LINES, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"))
    private List<FormattedCharSequence> evade$rows(net.minecraft.network.chat.FormattedText text, int width, Font tr, Operation<List<FormattedCharSequence>> original,
                                                   @Local(argsOnly = true) Component content, @Local(argsOnly = true) int tick, @Local(argsOnly = true) GuiMessageTag tag) {
        List<FormattedCharSequence> rows = original.call(text, width, tr);
        GuiMessage line = new GuiMessage(tick, content, null, tag);
        try {
            ChatLines.rows(line, rows);
        } catch (RuntimeException e) {
            if (!evade$warned) EvadeClient.LOG.error("Chat Heads could not mark a chat line", e);
            evade$warned = true;
        }
        return rows;
    }

    /** Smooth Chat: new lines slide up into place (the whole chat is drawn a little lower, easing back to 0). */
    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;III)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 0, shift = At.Shift.AFTER))
    private void evade$slide(GuiGraphics ctx, int tick, int mx, int my, CallbackInfo ci) {
        if (chatScrollbarPos != 0) return;
        double spacing = minecraft.options.chatLineSpacing().get();
        double lineHeight = (int) (9.0 * (spacing + 1.0)) * minecraft.options.chatScale().get();
        float dy = SmoothChat.slideOffset(lineHeight);
        if (dy > 0.01f) net.evadeclient.older.GuiPose.of(ctx).translate(0, dy);
    }

    /** Smooth Chat: Background Opacity % for the lines' background (vanilla's Text Background Opacity otherwise). */
    @ModifyExpressionValue(method = "render(Lnet/minecraft/client/gui/GuiGraphics;III)V",
            at = @At(value = "INVOKE", target = "Ljava/lang/Double;doubleValue()D", ordinal = 1))
    private double evade$background(double original) {
        return SmoothChat.backgroundOpacity((float) original);
    }
}
