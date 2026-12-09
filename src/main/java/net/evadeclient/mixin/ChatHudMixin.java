package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.misc.BetterChat;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ChatComponent.class)
public abstract class ChatHudMixin {
    @Unique
    private static final String ADD_MESSAGE =
    //#if MC26
    //$$         "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V";
    //#else
            "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V";
    //#endif

    @Shadow @Final Minecraft minecraft;
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow private void refreshTrimmedMessages() {}

    /** The message as received, before BetterChat decorated it (null when it didn't): what latest.log records. */
    @Unique
    private Component evade$undecorated;
    /** Its indicator as received (BetterChat may swap in a mention bar): what latest.log tags the line with. */
    @Unique
    private GuiMessageTag evade$rawIndicator;
    @Unique
    private static boolean evade$warned;

    /**
     * BetterChat: stack repeats (the stored copy is removed and the new line carries the counter), add the timestamp,
     * copy button, mention colours and bar, or collapse a filtered line. Off, or on any error, the message is added
     * exactly as vanilla would.
     */
    //#if MC26
    //$$ /** 26.x: where the message came from (player, server, client), passed back unchanged. */
    //$$ @Unique private net.minecraft.client.multiplayer.chat.GuiMessageSource evade$source;
    //$$
    //$$ @WrapMethod(method = ADD_MESSAGE)
    //$$ private void evade$betterChat(Component received, MessageSignature signature, net.minecraft.client.multiplayer.chat.GuiMessageSource source,
    //$$                               GuiMessageTag indicator, Operation<Void> original) {
    //$$     if (evade$offThread(() -> evade$betterChat(received, signature, source, indicator, original))) return;
    //$$     net.minecraft.client.multiplayer.chat.GuiMessageSource prev = evade$source;
    //$$     evade$source = source;
    //$$     try {
    //$$         evade$betterChat0(received, signature, indicator, original);
    //$$     } finally {
    //$$         evade$source = prev;
    //$$     }
    //$$ }
    //$$
    //$$ @Unique
    //$$ private void evade$call(Operation<Void> original, Component m, MessageSignature s, GuiMessageTag t) {
    //$$     original.call(m, s, evade$source, t);
    //$$ }
    //#else
    @WrapMethod(method = ADD_MESSAGE)
    private void evade$betterChat(Component received, MessageSignature signature, GuiMessageTag indicator, Operation<Void> original) {
        if (evade$offThread(() -> evade$betterChat(received, signature, indicator, original))) return;
        evade$betterChat0(received, signature, indicator, original);
    }

    @Unique
    private void evade$call(Operation<Void> original, Component m, MessageSignature s, GuiMessageTag t) {
        original.call(m, s, t);
    }
    //#endif

    /**
     * A chat line added from another thread (some mods report errors from their own threads) is moved to the render
     * thread: laying it out bakes font glyphs on the GPU, which crashes or corrupts a frame when done mid-render.
     */
    @Unique
    private static boolean evade$offThread(Runnable again) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc == null || mc.isSameThread()) return false;
        mc.execute(again);
        return true;
    }

    @Unique
    private void evade$betterChat0(Component received, MessageSignature signature, GuiMessageTag indicator, Operation<Void> original) {
        net.evadeclient.chat.ChatLines.received(received); // Chat Heads / Chat Tabs read the line as received
        try {
            net.evadeclient.module.misc.ChatRequests.received(received); // Request Popups: friend / party / tp requests
        } catch (RuntimeException e) {
            if (!evade$warned) EvadeClient.LOG.error("Request Popups could not read a chat line", e);
            evade$warned = true;
        }
        // Friend Colours and Hypixel Stats' chat stat first (display only), then BetterChat.
        Component message = received;
        try {
            message = net.evadeclient.module.misc.HypixelStats.chatDecorate(net.evadeclient.social.FriendColors.chat(received));
        } catch (RuntimeException e) {
            if (!evade$warned) EvadeClient.LOG.error("Could not colour friends in a chat line", e);
            evade$warned = true;
        }
        BetterChat bc = message == null ? null : BetterChat.active();
        BetterChat.Prepared p = null;
        if (bc != null) {
            try {
                p = bc.prepare(message, signature, indicator, allMessages);
            } catch (RuntimeException e) {
                if (!evade$warned) EvadeClient.LOG.error("BetterChat could not decorate a chat line", e);
                evade$warned = true;
            }
        }
        if (p == null) {
            if (message == received) {
                evade$call(original, message, signature, indicator);
                return;
            }
            Component prevRaw = evade$undecorated;
            GuiMessageTag prevIndicator = evade$rawIndicator;
            evade$undecorated = received;
            evade$rawIndicator = indicator;
            try {
                evade$call(original, message, signature, indicator);
            } finally {
                evade$undecorated = prevRaw;
                evade$rawIndicator = prevIndicator;
            }
            return;
        }
        if (p.stackIndex() >= 0 && p.stackIndex() < allMessages.size() && allMessages.get(p.stackIndex()) == p.replaces()) {
            evade$removeEntry(p.stackIndex());
        }
        GuiMessage before = allMessages.isEmpty() ? null : allMessages.getFirst();
        Component prevRaw = evade$undecorated;
        GuiMessageTag prevIndicator = evade$rawIndicator;
        evade$undecorated = received;
        evade$rawIndicator = indicator;
        try {
            evade$call(original, p.text(), signature, p.indicator());
        } finally {
            evade$undecorated = prevRaw;
            evade$rawIndicator = prevIndicator;
        }
        // Remember the stored line (unless something else stopped it being added), so only it is ever stacked onto.
        if (!allMessages.isEmpty() && allMessages.getFirst() != before) bc.added(allMessages.getFirst(), p);
    }

    /** BetterChat: latest.log keeps the message as received, without our timestamp, counter, buttons or bar. */
    @WrapOperation(method = ADD_MESSAGE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;logChatMessage(Lnet/minecraft/client/GuiMessage;)V"))
    private void evade$logUndecorated(ChatComponent self, GuiMessage line, Operation<Void> original) {
        Component raw = evade$undecorated;
        original.call(self, raw == null ? line : new GuiMessage(line.addedTime(), raw, line.signature(), evade$rawIndicator));
    }

    /**
     * Removes stored message {@code index} (newest first) and its wrapped lines. Each message's lines sit together
     * in the visible list, its last line (marked endOfEntry) first, so message i is the i-th group starting at such a
     * line. A scrolled-up view stays on the same lines instead of jumping.
     */
    @Unique
    private void evade$removeEntry(int index) {
        allMessages.remove(index);
        // A Chat Tabs tab shows only some messages, so the screen lines no longer line up with them: re-wrap.
        if (net.evadeclient.module.misc.ChatTabs.filtering()) { refreshTrimmedMessages(); return; }
        int group = -1, start = -1, end = trimmedMessages.size();
        for (int i = 0; i < trimmedMessages.size(); i++) {
            if (!trimmedMessages.get(i).endOfEntry()) continue;
            group++;
            if (group == index) {
                start = i;
            } else if (group == index + 1) {
                end = i;
                break;
            }
        }
        if (start < 0) return; // already scrolled out of the visible lines
        int removed = end - start;
        trimmedMessages.subList(start, end).clear();
        if (chatScrollbarPos >= end) chatScrollbarPos -= removed;
        else if (chatScrollbarPos > start) chatScrollbarPos = start;
        chatScrollbarPos = Math.max(0, chatScrollbarPos);
    }

    /**
     * Chat is being cleared: forget BetterChat's lines (even while it's off), or keep everything when it's a server
     * switch and Keep Chat On Server Switch is on. (The InGameHud mixin keeps chat before it gets here on a
     * disconnect; this covers the switch on its own.)
     */
    @Inject(method = "clearMessages(Z)V", at = @At("HEAD"), cancellable = true)
    private void evade$clear(boolean clearHistory, CallbackInfo ci) {
        if (BetterChat.keepsChatNow()) {
            minecraft.getChatListener().flushQueue(); // what vanilla would do first: show messages still queued
            ci.cancel();
            return;
        }
        BetterChat.onChatCleared();
    }

    /** BetterChat: History Lines (vanilla keeps 100 messages). Optional so another chat mod changing it can't crash. */
    @ModifyConstant(method = "addMessageToQueue(Lnet/minecraft/client/GuiMessage;)V", constant = @Constant(intValue = 100), require = 0)
    private int evade$messageLimit(int limit) {
        return BetterChat.historyLimit(limit);
    }

    /** BetterChat: History Lines for the wrapped lines chat can scroll through. */
    @ModifyConstant(method = "addMessageToDisplayQueue(Lnet/minecraft/client/GuiMessage;)V", constant = @Constant(intValue = 100), require = 0)
    private int evade$visibleLimit(int limit) {
        return BetterChat.historyLimit(limit);
    }
}
