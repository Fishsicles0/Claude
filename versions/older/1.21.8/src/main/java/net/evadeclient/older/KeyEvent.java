package net.evadeclient.older;

/** A key press as 1.21.9 and newer pass it on. */
public record KeyEvent(int key, int scancode, int modifiers) implements InputWithModifiers {
    @Override public int input() { return key; }
}
