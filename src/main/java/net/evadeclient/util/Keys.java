package net.evadeclient.util;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Key codes as Evade stores them, and the few questions about keys that differ between Minecraft versions. Evade's
 * codes are GLFW key codes ({@link InputConstants}'s KEY_ names on 1.21.11), {@link #NONE} for "no key", and mouse
 * buttons below {@code KeySetting.MOUSE_BASE}. The 26.x build has its own copy of this class (its keys are SDL
 * scancodes); configs and share codes always hold GLFW codes, converted with {@link #fromStored}/{@link #toStored}.
 */
public final class Keys {
    private Keys() {}

    /** "No key". */
    public static final int NONE = -1;
    /** Lowest and highest keyboard code a key can have. */
    public static final int FIRST = GLFW.GLFW_KEY_SPACE, LAST = GLFW.GLFW_KEY_LAST;
    /** Highest mouse button. */
    public static final int LAST_MOUSE_BUTTON = GLFW.GLFW_MOUSE_BUTTON_LAST;
    /** The type of {@code InputConstants.Key} a keyboard code makes. */
    public static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYSYM;

    /** Whether keyboard key {@code key} is held now. */
    public static boolean keyDown(int key) {
        Minecraft mc = Minecraft.getInstance();
        return key != NONE && mc.getWindow() != null && InputConstants.isKeyDown(mc.getWindow(), key);
    }

    /** Whether mouse button {@code button} is held now. */
    public static boolean mouseDown(int button) {
        Minecraft mc = Minecraft.getInstance();
        return mc.getWindow() != null && GLFW.glfwGetMouseButton(mc.getWindow().handle(), button) == GLFW.GLFW_PRESS;
    }

    /** Shift, Control, Alt or Super, left or right. */
    /**
     * Whether a key event came with Ctrl (Cmd on macOS): its modifier bits, or the Ctrl keys held right now (some
     * input paths, such as automation, deliver the key without the modifier bits).
     */
    public static boolean ctrl(int mods) {
        if ((mods & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0) return true;
        try {
            return keyDown(GLFW.GLFW_KEY_LEFT_CONTROL) || keyDown(GLFW.GLFW_KEY_RIGHT_CONTROL)
                    || (net.minecraft.util.Util.getPlatform() == net.minecraft.util.Util.OS.OSX && (keyDown(GLFW.GLFW_KEY_LEFT_SUPER) || keyDown(GLFW.GLFW_KEY_RIGHT_SUPER)));
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean isModifier(int key) {
        return key >= GLFW.GLFW_KEY_LEFT_SHIFT && key <= GLFW.GLFW_KEY_RIGHT_SUPER;
    }

    /** A key that types a character (the character itself arrives separately, as charTyped). */
    public static boolean isPrintable(int key) {
        return key >= GLFW.GLFW_KEY_SPACE && key <= GLFW.GLFW_KEY_WORLD_2;
    }

    /** A stored (GLFW) code as this version's code. */
    public static int fromStored(int code) { return code; }

    /** This version's code as a stored (GLFW) code. */
    public static int toStored(int code) { return code; }
}
