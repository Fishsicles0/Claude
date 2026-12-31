package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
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
    private void evade$start(GuiGraphics ctx, int mx, int my, float delta, CallbackInfo ci) {
        evade$ctx = ctx;
        if (evade$own()) ((Screen) (Object) this).renderBackground(ctx, mx, my, delta);
    }

    @Inject(method = "renderWithTooltip", at = @At("RETURN"))
    private void evade$end(GuiGraphics ctx, int mx, int my, float delta, CallbackInfo ci) { evade$ctx = null; }

    /**
     * From 1.21.6 the background is drawn before a screen's own render. Here it comes with super.render, which Evade's
     * screens call after their first drawings, so for them it moves to the place the newer versions have it.
     */
    @WrapWithCondition(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;renderBackground(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private boolean evade$backgroundOnce(Screen self, GuiGraphics ctx, int mx, int my, float delta) { return !evade$own(); }

    @Unique private boolean evade$own() { return getClass().getName().startsWith("net.evadeclient."); }

    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void evade$menuBlur(CallbackInfo ci) {
        if (evade$ctx == null) return;
        Guard.run(MenuBlur.class, "blur", () -> {
            if (MenuBlur.applyBlur((Screen) (Object) this, evade$ctx)) ci.cancel();
        });
    }
}
