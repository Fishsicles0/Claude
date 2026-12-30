package net.evadeclient.mixin;

import net.evadeclient.module.visuals.MenuBlur;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Menu Blur: vanilla only blurs behind a menu while the game's Menu Background Blur is at least 1. For the menus Menu
 * Blur covers, the blur is asked for directly (its strength comes from GameRendererBlurMixin); everything else, and
 * every menu while the module is off, keeps vanilla's behaviour. This version's blur isn't told which context the
 * screen draws with, so it is remembered when the screen starts drawing.
 */
@Mixin(Screen.class)
public abstract class MenuBlurScreenMixin {
    @Unique private GuiGraphics evade$ctx;

    @Inject(method = "renderWithTooltip", at = @At("HEAD"))
    private void evade$start(GuiGraphics ctx, int mx, int my, float delta, CallbackInfo ci) { evade$ctx = ctx; }

    @Inject(method = "renderWithTooltip", at = @At("RETURN"))
    private void evade$end(GuiGraphics ctx, int mx, int my, float delta, CallbackInfo ci) { evade$ctx = null; }

    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void evade$menuBlur(CallbackInfo ci) {
        if (evade$ctx == null) return;
        Guard.run(MenuBlur.class, "blur", () -> {
            if (MenuBlur.applyBlur((Screen) (Object) this, evade$ctx)) ci.cancel();
        });
    }
}
