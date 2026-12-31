package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.evadeclient.gui.PauseMenu;
import net.evadeclient.module.visuals.MenuBlur;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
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
    @Shadow public int width;
    @Shadow public int height;

    @Inject(method = "renderWithTooltip", at = @At("HEAD"))
    private void evade$start(GuiGraphics ctx, int mx, int my, float delta, CallbackInfo ci) {
        if (evade$own()) ((Screen) (Object) this).renderBackground(ctx, mx, my, delta);
    }


    /**
     * From 1.21.6 the background is drawn before a screen's own render. Here it comes with super.render, which Evade's
     * screens call after their first drawings, so for them it moves to the place the newer versions have it.
     */
    @WrapWithCondition(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;renderBackground(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private boolean evade$backgroundOnce(Screen self, GuiGraphics ctx, int mx, int my, float delta) { return !evade$own(); }

    @Unique private boolean evade$own() { return getClass().getName().startsWith("net.evadeclient."); }

    /**
     * This version has no blur of its own: it goes under the dark layer the game puts over the world. That layer is
     * 75 to 82 % black here and 25 % on later versions, so Evade's menus, with their own shade on top, take the later one.
     */
    @Inject(method = "renderTransparentBackground", at = @At("HEAD"), cancellable = true)
    private void evade$menuBlur(GuiGraphics ctx, CallbackInfo ci) {
        boolean pause = (Object) this instanceof PauseScreen && PauseMenu.styled(); // the pause menu in Evade's look
        if (evade$own() || pause) {
            net.evadeclient.older.GuiDraw.blur(ctx); // Evade's menus always have it, as on later versions
            ctx.fill(0, 0, width, height, 0x40000000);
            ci.cancel();
        } else Guard.run(MenuBlur.class, "blur", () -> MenuBlur.applyBlur((Screen) (Object) this, ctx));
    }

    /** Outside a world the game shows dirt here; Evade's screens keep the panorama. */
    @Inject(method = "renderDirtBackground", at = @At("HEAD"), cancellable = true)
    private void evade$panorama(GuiGraphics ctx, CallbackInfo ci) {
        if (!evade$own()) return;
        net.evadeclient.older.Panorama.behindMenu(ctx, width, height, Minecraft.getInstance().getDeltaFrameTime());
        ci.cancel();
    }
}
