package net.evadeclient.mixin;

import net.evadeclient.util.Notifications;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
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
    @Shadow private Text title;
    @Shadow private List<OrderedText> lines;
    @Shadow public abstract void hide();

    @Unique private boolean evade$routed;

    @Override
    public void evade$route() {
        if (evade$routed) return;
        evade$routed = true;
        StringBuilder body = new StringBuilder();
        if (lines != null) for (OrderedText line : lines) {
            if (!body.isEmpty()) body.append(' ');
            line.accept((index, style, codePoint) -> { body.appendCodePoint(codePoint); return true; });
        }
        Notifications.push(title == null ? "" : title.getString(), body.toString(), Notifications.Level.INFO, 5000);
        hide();
    }

    @Inject(method = "draw", at = @At("HEAD"), cancellable = true)
    private void evade$hideRouted(DrawContext context, TextRenderer textRenderer, long startTime, CallbackInfo ci) {
        if (evade$routed) ci.cancel();
    }
}
