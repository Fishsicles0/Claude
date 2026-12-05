package net.evadeclient.util;

import net.minecraft.client.Minecraft;

/** Bits of Minecraft's own UI state that moved between versions (the 26.x build has its own copy of this class). */
public final class GameUi {
    private GameUi() {}

    /** Whether the HUD is hidden (F1). */
    public static boolean hudHidden() {
        Minecraft mc = Minecraft.getInstance();
        return mc.options != null && mc.options.hideGui;
    }

    /** Hides or shows the HUD, as F1 does. */
    public static void setHudHidden(boolean hidden) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options != null) mc.options.hideGui = hidden;
    }
}
