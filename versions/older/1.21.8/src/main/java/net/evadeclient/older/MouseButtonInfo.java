package net.evadeclient.older;

/** A mouse button and the modifier keys held with it, as 1.21.9 and newer pass it on. */
public record MouseButtonInfo(int button, int modifiers) implements InputWithModifiers {
    @Override public int input() { return button; }
}
