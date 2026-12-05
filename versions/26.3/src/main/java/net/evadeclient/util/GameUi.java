package net.evadeclient.util;

import net.minecraft.client.Minecraft;

/** Bits of Minecraft's own UI state that moved between versions: the 26.x copy (F1 is now the HUD's own switch). */
public final class GameUi {
    private GameUi() {}

    /** Whether the HUD is hidden (F1). */
    public static boolean hudHidden() {
        Minecraft mc = Minecraft.getInstance();
        return mc.gui != null && mc.gui.hud.isHidden();
    }

    /** Hides or shows the HUD, as F1 does. */
    public static void setHudHidden(boolean hidden) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null && mc.gui.hud.isHidden() != hidden) mc.gui.hud.toggle();
    }
}
