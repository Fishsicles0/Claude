package net.evadeclient.older;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;

/** Stands in for 1.21.9's input events: Minecraft 1.21.8 and older hand screens bare numbers instead. */
public interface InputWithModifiers {
    int input();
    int modifiers();

    default boolean isEscape() { return input() == InputConstants.KEY_ESCAPE; }
    default boolean isConfirmation() { return input() == InputConstants.KEY_RETURN || input() == InputConstants.KEY_NUMPADENTER; }
    default boolean isSelection() { return isConfirmation() || input() == InputConstants.KEY_SPACE; }

    default boolean hasShiftDown() { return (modifiers() & 1) != 0; }
    default boolean hasAltDown() { return (modifiers() & 4) != 0; }
    /** Ctrl, or Command on a Mac. */
    default boolean hasControlDown() { return (modifiers() & (Minecraft.ON_OSX ? 8 : 2)) != 0; }

    private boolean shortcut(int key) { return input() == key && hasControlDown() && !hasShiftDown() && !hasAltDown(); }
    default boolean isSelectAll() { return shortcut(InputConstants.KEY_A); }
    default boolean isCopy() { return shortcut(InputConstants.KEY_C); }
    default boolean isPaste() { return shortcut(InputConstants.KEY_V); }
    default boolean isCut() { return shortcut(InputConstants.KEY_X); }
}
