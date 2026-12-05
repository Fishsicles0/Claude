package net.evadeclient.mixin;

import net.evadeclient.util.Notifications;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Evade Toasts (Client Settings): system toasts from the game and other mods ("World saved", "FastQuit done!") are
 * shown as Evade toasts, so one dialect is on screen. The vanilla toast is still added (and can be found by code that
 * looks for it) but hides at once and never draws.
 */
@Mixin(SystemToast.class)
public abstract class SystemToastMixin implements Notifications.SystemToastRoute {
    //#if MC26
    //$$ @Shadow private List<FormattedCharSequence> titleLines;
    //#else
    @Shadow private Component title;
    //#endif
    @Shadow private List<FormattedCharSequence> messageLines;
    @Shadow public abstract void forceHide();

    @Unique private boolean evade$routed;

    @Override
    public void evade$route() {
        if (evade$routed) return;
        evade$routed = true;
        StringBuilder body = new StringBuilder();
        if (messageLines != null) for (FormattedCharSequence line : messageLines) {
            if (!body.isEmpty()) body.append(' ');
            line.accept((index, style, codePoint) -> { body.appendCodePoint(codePoint); return true; });
        }
        //#if MC26
        //$$ StringBuilder head = new StringBuilder();
        //$$ if (titleLines != null) for (FormattedCharSequence line : titleLines) {
        //$$     if (!head.isEmpty()) head.append(' ');
        //$$     line.accept((index, style, codePoint) -> { head.appendCodePoint(codePoint); return true; });
        //$$ }
        //$$ Notifications.push(head.toString(), body.toString(), Notifications.Level.INFO, 5000);
        //#else
        Notifications.push(title == null ? "" : title.getString(), body.toString(), Notifications.Level.INFO, 5000);
        //#endif
        forceHide();
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void evade$hideRouted(GuiGraphics context, Font textRenderer, long startTime, CallbackInfo ci) {
        if (evade$routed) ci.cancel();
    }
}
