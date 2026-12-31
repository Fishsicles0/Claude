package net.evadeclient.older;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;

public final class Worlds {
    private Worlds() {}

    /** Leaves the world or server the way the pause screen's button does. */
    public static void leave(Minecraft mc, Component why) {
        boolean local = mc.isLocalServer();
        if (mc.level != null) mc.level.disconnect();
        close(mc, local);
        mc.setScreen(local ? new TitleScreen() : new JoinMultiplayerScreen(new TitleScreen()));
    }

    /** Closes the world behind a "Saving world" screen, or the connection behind a progress screen. */
    public static void close(Minecraft mc, boolean local) {
        if (local) mc.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        else mc.disconnect();
    }
}
