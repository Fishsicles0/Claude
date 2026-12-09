package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.chat.ChatScreenExtras;
import net.evadeclient.chat.ChatSearch;
import net.evadeclient.chat.Emoji;
import net.evadeclient.module.misc.ChatEmoji;
import net.evadeclient.module.misc.ChatTabs;
import net.evadeclient.module.misc.SmoothChat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chat Tabs, Emoji and Smooth Chat in the open chat box: the tab bar, the emoji button and grid, shortcodes turned
 * into emoji in chat messages (never in commands), Keep Open After Sending and the input box's opacity. All local.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenV25Mixin extends Screen {
    @Shadow protected EditBox input;
    @Shadow private int historyPos;

    /** What was in the box when Enter was pressed (Keep Open only keeps a box that sent something). */
    @Unique private String evade$typed = "";
    /** Set while Emoji rewrites the box, so the change it makes doesn't start another. */
    @Unique private boolean evade$converting;

    protected ChatScreenV25Mixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void evade$init(CallbackInfo ci) {
        ChatScreenExtras.onOpen();
        ChatScreenExtras.input = input;
        ChatSearch.reset();
        ChatEmoji e = ChatEmoji.active();
        // Leave room at the end of the box for the emoji button.
        if (e != null && e.showsPicker() && input != null) input.setWidth(Math.max(40, width - 4 - 16));
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/CommandSuggestions;render(Lnet/minecraft/client/gui/GuiGraphics;II)V"))
    private void evade$tabs(GuiGraphics ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ChatScreenExtras.renderTabs(ctx, font, height, mouseX, mouseY);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void evade$emoji(GuiGraphics ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ChatScreenExtras.renderEmoji(ctx, font, width, height, mouseX, mouseY);
        ChatSearch.render(ctx, font, width, height);
    }

    /** Smooth Chat: Input Opacity % for the box you type in. */
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Options;getBackgroundColor(I)I"))
    private int evade$inputOpacity(int original) {
        return SmoothChat.inputColor(original);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void evade$click(MouseButtonEvent click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (ChatScreenExtras.rightClick(width, height, click.x(), click.y())) cir.setReturnValue(true);
            return;
        }
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return;
        if (ChatScreenExtras.click(font, input, width, height, click.x(), click.y())) cir.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void evade$keyHead(KeyEvent key, CallbackInfoReturnable<Boolean> cir) {
        if (key.key() == InputConstants.KEY_ESCAPE && ChatScreenExtras.escape()) {
            cir.setReturnValue(true);
            return;
        }
        // Chat search: Ctrl+F starts / stops it; while searching, Esc goes back to the message, Enter never sends,
        // and Up / Down don't pull sent messages into the search.
        if (key.key() == InputConstants.KEY_F && (key.modifiers() & InputConstants.MOD_CONTROL) != 0) {
            ChatSearch.toggle(input);
            cir.setReturnValue(true);
            return;
        }
        if (ChatSearch.active()) {
            int k = key.key();
            if (k == InputConstants.KEY_ESCAPE) { ChatSearch.stop(input); cir.setReturnValue(true); return; }
            if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER || k == InputConstants.KEY_UP
                    || k == InputConstants.KEY_DOWN) { cir.setReturnValue(true); return; }
        }
        evade$typed = input == null ? "" : input.getValue();
    }

    /** Smooth Chat Keep Open After Sending: Enter sends and empties the box instead of closing it. */
    @WrapOperation(method = "keyPressed", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    //#if MC26
    //$$ private void evade$keepOpen(net.minecraft.client.gui.Gui mc, Screen screen, Operation<Void> original) {
    //$$     if (screen == null && SmoothChat.keepsOpen() && !evade$typed.isBlank() && mc.screen() == (Object) this && input != null) {
    //$$         input.setValue("");
    //$$         historyPos = mc.hud.getChat().getRecentChat().size();
    //$$         return;
    //$$     }
    //$$     original.call(mc, screen);
    //$$ }
    //#else
    private void evade$keepOpen(Minecraft mc, Screen screen, Operation<Void> original) {
        // Only while this box is still the screen: a command that opened another one wins.
        if (screen == null && SmoothChat.keepsOpen() && !evade$typed.isBlank() && mc.screen == (Object) this && input != null) {
            input.setValue("");
            historyPos = mc.gui.getChat().getRecentChat().size();
            return;
        }
        original.call(mc, screen);
    }
    //#endif

    /** Emoji: a shortcode becomes its emoji the moment its closing colon is typed (chat messages only). */
    @Inject(method = "onEdited", at = @At("TAIL"))
    private void evade$liveEmoji(String text, CallbackInfo ci) {
        if (ChatSearch.active()) { ChatSearch.onEdited(text); return; }
        if (evade$converting || input == null) return;
        ChatEmoji e = ChatEmoji.active();
        if (e == null || !e.converts() || !ChatEmoji.isMessage(text)) return;
        Emoji.Edit edit = Emoji.atCursor(text, input.getCursorPosition());
        if (edit == null) return;
        evade$converting = true;
        try {
            input.setValue(edit.text());
            input.moveCursorTo(edit.cursor(), false);
        } finally {
            evade$converting = false;
        }
    }

    /** Emoji: any shortcode still in a chat message is converted as it is sent; nothing else changes. */
    @ModifyVariable(method = "handleChatInput", at = @At("HEAD"), argsOnly = true)
    private String evade$sendEmoji(String chatText) {
        return ChatEmoji.onSend(chatText);
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void evade$closed(CallbackInfo ci) {
        ChatSearch.reset();
        ChatScreenExtras.input = null;
        ChatTabs t = ChatTabs.active();
        if (t != null) t.onChatClosed();
    }
}
