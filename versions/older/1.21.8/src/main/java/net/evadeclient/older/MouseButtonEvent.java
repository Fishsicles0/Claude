package net.evadeclient.older;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** A mouse click as 1.21.9 and newer pass it on. */
public record MouseButtonEvent(double x, double y, MouseButtonInfo buttonInfo) implements InputWithModifiers {
    private static final long DOUBLE_CLICK_MS = 250;
    private static long lastAt;
    private static int lastButton = -1;
    private static Object lastScreen;

    /** The click the game hands a screen as plain numbers; the modifier keys are read from the keyboard. */
    public static MouseButtonEvent of(double x, double y, int button) {
        int mods = (Screen.hasShiftDown() ? 1 : 0) | (Screen.hasControlDown() ? (Minecraft.ON_OSX ? 8 : 2) : 0) | (Screen.hasAltDown() ? 4 : 0); // GLFW's bits
        return new MouseButtonEvent(x, y, new MouseButtonInfo(button, mods));
    }

    /** Whether this press is the second one with the same button on the same screen within a quarter second. */
    public boolean doubled(Object screen) {
        long now = Util.getMillis();
        boolean twice = button() == lastButton && screen == lastScreen && now - lastAt < DOUBLE_CLICK_MS;
        lastAt = now;
        lastButton = button();
        lastScreen = screen;
        return twice;
    }

    public int button() { return buttonInfo.button(); }
    @Override public int input() { return button(); }
    @Override public int modifiers() { return buttonInfo.modifiers(); }
}
