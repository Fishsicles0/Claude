package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.evadeclient.legacy.ui.EvadeMenu;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An "Evade" button on the title and pause screens. */
@Mixin({GameMenuScreen.class, TitleScreen.class})
public abstract class ScreenButtonsMixin extends Screen {
    @Inject(method = "init", at = @At("TAIL"))
    private void evade$add(CallbackInfo ci) { buttons.add(new ButtonWidget(7189, width - 86, 6, 80, 20, "Evade Mods")); }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void evade$click(ButtonWidget b, CallbackInfo ci) {
        if (b.id != 7189 || Evade.config == null) return;
        client.setScreen(new EvadeMenu(this));
        ci.cancel();
    }
}
