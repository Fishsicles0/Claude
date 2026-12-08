package net.evadeclient.util;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.sdl.SDLMouse;

/**
 * Key codes as Evade stores them, and the few questions about keys that differ between Minecraft versions: the 26.x
 * copy. Minecraft 26 reads the keyboard through SDL, so a key here is an SDL scancode ({@link InputConstants}'s KEY_
 * names) and a mouse button is SDL's (1 left, 2 middle, 3 right, 4 and 5 side). Configs and share codes keep the
 * GLFW codes 1.21.11 uses, so they move between versions: {@link #fromStored} and {@link #toStored} convert.
 */
public final class Keys {
    private Keys() {}

    /** "No key". */
    public static final int NONE = -1;
    /** Lowest and highest keyboard code a key can have. */
    public static final int FIRST = InputConstants.KEY_A, LAST = 511;
    /** Highest mouse button. */
    public static final int LAST_MOUSE_BUTTON = InputConstants.MOUSE_BUTTON_8;
    /** The type of {@code InputConstants.Key} a keyboard code makes. */
    public static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYBOARD;

    /** Whether keyboard key {@code key} is held now. */
    public static boolean keyDown(int key) {
        return key >= FIRST && key <= LAST && InputConstants.isKeyDown(key);
    }

    /** Whether mouse button {@code button} is held now. */
    public static boolean mouseDown(int button) {
        if (button < 1 || button > 32) return false;
        return (SDLMouse.SDL_GetMouseState(null, null) & (1 << (button - 1))) != 0;
    }

    /**
     * Control held, for shortcuts: from an input's SDL modifier bits (Ctrl 0x00C0, or GUI 0x0C00 = Cmd on a Mac), or
     * from the keys themselves when the event's modifiers are missing.
     */
    public static boolean ctrl(int mods) {
        if ((mods & (0x00C0 | 0x0C00)) != 0) return true;
        try {
            return keyDown(InputConstants.KEY_LCONTROL) || keyDown(InputConstants.KEY_RCONTROL)
                    || (net.minecraft.util.Util.getPlatform() == net.minecraft.util.Util.OS.OSX && (keyDown(InputConstants.KEY_LGUI) || keyDown(InputConstants.KEY_RGUI)));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Shift, Control, Alt or Super (GUI), left or right. */
    public static boolean isModifier(int key) {
        return key >= InputConstants.KEY_LCONTROL && key <= InputConstants.KEY_RGUI;
    }

    /** A key that types a character: letters, digits, space and punctuation, and the keypad's digits and signs. */
    public static boolean isPrintable(int key) {
        return key >= InputConstants.KEY_A && key <= InputConstants.KEY_SLASH && (key < InputConstants.KEY_RETURN || key > InputConstants.KEY_TAB)
                || key >= 84 && key <= 99 && key != InputConstants.KEY_NUMPADENTER;
    }

    // GLFW key code -> SDL scancode, for every key both know. Mouse codes (MOUSE_BASE - button) convert their button.
    private static final int[] GLFW_SDL = {
            32, 44, 39, 52, 44, 54, 45, 45, 46, 55, 47, 56, 48, 39, 59, 51, 61, 46, 91, 47, 92, 49, 93, 48, 96, 53,
            256, 41, 257, 40, 258, 43, 259, 42, 260, 73, 261, 76, 262, 79, 263, 80, 264, 81, 265, 82, 266, 75, 267, 78,
            268, 74, 269, 77, 280, 57, 281, 71, 282, 83, 283, 70, 284, 72, 330, 99, 331, 84, 332, 85, 333, 86, 334, 87,
            335, 88, 336, 103, 340, 225, 341, 224, 342, 226, 343, 227, 344, 229, 345, 228, 346, 230, 347, 231, 348, 118,
    };
    private static final int[] TO_SDL = new int[512], TO_GLFW = new int[512];
    static {
        java.util.Arrays.fill(TO_SDL, NONE);
        java.util.Arrays.fill(TO_GLFW, NONE);
        for (int i = 0; i < GLFW_SDL.length; i += 2) put(GLFW_SDL[i], GLFW_SDL[i + 1]);
        for (int i = 0; i < 9; i++) put(49 + i, 30 + i);       // 1..9
        for (int i = 0; i < 26; i++) put(65 + i, 4 + i);       // A..Z
        for (int i = 0; i < 12; i++) put(290 + i, 58 + i);     // F1..F12
        for (int i = 0; i < 12; i++) put(302 + i, 104 + i);    // F13..F24
        put(320, 98);                                          // keypad 0
        for (int i = 0; i < 9; i++) put(321 + i, 89 + i);      // keypad 1..9
    }
    private static void put(int glfw, int sdl) { TO_SDL[glfw] = sdl; TO_GLFW[sdl] = glfw; }

    private static final int MOUSE_BASE = -100;

    /** A stored (GLFW) code as this version's code. */
    public static int fromStored(int code) {
        if (code <= MOUSE_BASE) {
            int b = MOUSE_BASE - code; // GLFW: 0 left, 1 right, 2 middle, 3+ side
            return MOUSE_BASE - (b == 0 ? 1 : b == 1 ? 3 : b == 2 ? 2 : b + 1);
        }
        return code >= 0 && code < TO_SDL.length ? TO_SDL[code] : NONE;
    }

    /** This version's code as a stored (GLFW) code. */
    public static int toStored(int code) {
        if (code <= MOUSE_BASE) {
            int b = MOUSE_BASE - code; // SDL: 1 left, 2 middle, 3 right, 4+ side
            return MOUSE_BASE - (b == 1 ? 0 : b == 3 ? 1 : b == 2 ? 2 : b - 1);
        }
        return code >= 0 && code < TO_GLFW.length ? TO_GLFW[code] : NONE;
    }
}
