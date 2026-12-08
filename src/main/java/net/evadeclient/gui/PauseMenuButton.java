package net.evadeclient.gui;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.setting.KeySetting;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;

/**
 * An "Evade Menu" button in the pause menu's top-left corner, under the replay buttons (one place for Evade's buttons). Before, the menu key (Right Shift) was the only way into
 * the Evade menu in a world, and a player who didn't know it (or whose keyboard tools can't send it) had no way in.
 * Escape there comes back to the pause menu.
 */
public final class PauseMenuButton {
    private PauseMenuButton() {}

    private static boolean registered;

    public static synchronized void init() {
        if (registered) return;
        registered = true;
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof PauseScreen) || EvadeClient.modules == null || net.evadeclient.replay.ReplayPlayer.active()) return;
            Screens.getButtons(screen).add(Button.builder(Component.literal("Evade Menu"),
                            b -> client.setScreen(EvadeMenu.open(null, screen)))
                    .bounds(6, top(screen), 110, 20) // top left, under the replay buttons: Evade's buttons in one corner
                    .tooltip(Tooltip.create(Component.literal("Mods, HUD and settings. Shortcut: " + keyName()))).build());
        });
    }

    /** Under the replay buttons (Start recording / Save replay) when they're there, else the top row. */
    private static int top(net.minecraft.client.gui.screens.Screen screen) {
        int y = 6;
        for (var b : Screens.getButtons(screen))
            if (b.getX() < 200 && b.getY() < 40 && b.getY() + b.getHeight() + 4 > y) y = b.getY() + b.getHeight() + 4;
        return y;
    }

    private static String keyName() {
        try {
            ClientSettings cs = EvadeClient.modules.get(ClientSettings.class);
            return KeySetting.keyName(cs.menuKey.get());
        } catch (RuntimeException e) {
            return "Right Shift";
        }
    }
}
