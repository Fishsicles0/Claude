package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.command.ChatCompletion;
import net.evadeclient.util.ChatCoordinates;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Evade's chat extras, all local: a grey ghost suggestion and Tab / Shift+Tab completion for dot commands (vanilla
 * keeps Tab for everything else), and clickable coordinates in chat lines that save a waypoint. Nothing is sent.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenEvadeMixin extends Screen {
    @Shadow protected EditBox input;

    /** The text Tab last put in the field, the options it came from, and which one it is. */
    @Unique private String evade$applied;
    @Unique private ChatCompletion.Result evade$result;
    @Unique private int evade$index;

    protected ChatScreenEvadeMixin(Component title) { super(title); }

    @Inject(method = "onEdited", at = @At("TAIL"))
    private void evade$ghost(String text, CallbackInfo ci) {
        if (input == null || text == null || !text.startsWith(".")) return;
        if (text.equals(evade$applied)) { input.setSuggestion(null); return; }
        input.setSuggestion(ChatCompletion.complete(text).ghost());
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void evade$tab(KeyEvent key, CallbackInfoReturnable<Boolean> cir) {
        if (key.key() != InputConstants.KEY_TAB || input == null) return;
        String text = input.getValue();
        if (!text.startsWith(".") || text.startsWith("..")) return;
        boolean back = (key.modifiers() & InputConstants.MOD_SHIFT) != 0;
        if (evade$result != null && text.equals(evade$applied)) {
            evade$index += back ? -1 : 1;
        } else {
            evade$result = ChatCompletion.complete(text);
            if (evade$result.options().isEmpty()) { evade$result = null; cir.setReturnValue(true); return; }
            evade$index = back ? -1 : 0;
            // A word already typed in full moves straight on to the next option.
            if (evade$result.apply(text, evade$index).equals(text) && evade$result.options().size() > 1) evade$index += back ? -1 : 1;
        }
        String next = evade$result.apply(text, evade$index);
        evade$applied = next;
        input.setValue(next);
        input.moveCursorToEnd(false);
        cir.setReturnValue(true);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void evade$coordsClick(MouseButtonEvent click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT || minecraft == null) return;
        ChatCoordinates.Hit hit = ChatCoordinates.at(minecraft, font, click.x(), click.y());
        if (hit != null && ChatCoordinates.save(hit)) cir.setReturnValue(true);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void evade$coordsHover(GuiGraphics ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (minecraft == null) return;
        ChatCoordinates.renderHover(ctx, minecraft, font, mouseX, mouseY);
    }
}
