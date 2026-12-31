package net.evadeclient.older;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;

public final class Worlds {
    private Worlds() {}

    /** Leaves the world or server the way the pause screen's button does. */
    public static void leave(Minecraft mc, Component why) { PauseScreen.disconnectFromWorld(mc, why); }
}
