package net.evadeclient.legacy.module;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Key codes the way the 1.8 game stores them: keyboard codes, and mouse buttons as {@code button - 100}. */
public final class Keys {
    private Keys() {}

    public static boolean down(int code) {
        if (code == 0) return false;
        if (code < 0) return code + 100 < Mouse.getButtonCount() && Mouse.isButtonDown(code + 100);
        return code < Keyboard.KEYBOARD_SIZE && Keyboard.isKeyDown(code);
    }

    public static String name(int code) {
        if (code == 0) return "None";
        if (code == -100) return "Left Click";
        if (code == -99) return "Right Click";
        if (code == -98) return "Middle Click";
        if (code < 0) return "Mouse " + (code + 101);
        switch (code) {
            case Keyboard.KEY_RSHIFT: return "Right Shift";
            case Keyboard.KEY_LSHIFT: return "Left Shift";
            case Keyboard.KEY_LCONTROL: return "Left Ctrl";
            case Keyboard.KEY_RCONTROL: return "Right Ctrl";
            case Keyboard.KEY_LMENU: return "Left Alt";
            case Keyboard.KEY_RMENU: return "Right Alt";
            case Keyboard.KEY_CAPITAL: return "Caps Lock";
            case Keyboard.KEY_RETURN: return "Enter";
        }
        String n = code < Keyboard.KEYBOARD_SIZE ? Keyboard.getKeyName(code) : null;
        if (n == null) return "Key " + code;
        return n.length() == 1 ? n : n.charAt(0) + n.substring(1).toLowerCase(java.util.Locale.ROOT);
    }
}
