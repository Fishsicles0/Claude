package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.ui.EvadeMenu;
import net.evadeclient.legacy.ui.HudEditor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.AchievementNotification;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The achievement pop-up is drawn over every screen: keep it off the Evade menu's search box and close button. */
@Mixin(AchievementNotification.class)
public class AchievementNotificationMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void evade$behindMenu(CallbackInfo ci) {
        Object s = MinecraftClient.getInstance().currentScreen;
        if (s instanceof EvadeMenu || s instanceof HudEditor) ci.cancel();
    }
}
