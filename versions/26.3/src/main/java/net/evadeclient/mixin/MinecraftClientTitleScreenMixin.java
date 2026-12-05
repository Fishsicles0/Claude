package net.evadeclient.mixin;

import net.evadeclient.module.misc.TitleScreenModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Evade's title screen in place of vanilla's (26.x: screens are set on Minecraft.gui). */
@Mixin(Gui.class)
public abstract class MinecraftClientTitleScreenMixin {
    @Shadow private boolean clientLevelTeardownInProgress;

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen evade$evadeTitleScreen(Screen screen) {
        TitleScreenModule.applyPending();
        if (screen == null && Minecraft.getInstance().level == null && !clientLevelTeardownInProgress
                && TitleScreenModule.active() != null) {
            screen = new TitleScreen();
        }
        return TitleScreenModule.replace(screen);
    }
}
